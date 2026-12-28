import React, { useMemo, useState } from 'react';
import {
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Edit3,
  Eye,
  Filter,
  RotateCcw,
  Trash2,
  Users,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  AdaptiveRowActions,
  DataGrid,
  Field,
  InlineFormError,
  KpiCard,
  Modal,
  SaveActionButton,
  SelectField,
  StatusBadge,
  TextAreaField,
  type ColumnDef,
} from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { exportToCsv } from '../lib/csv';
import {
  BREAKDOWN_CATEGORIES,
  DEFAULT_IDLE_REASONS,
  computeDowntimeMinutes,
  nextMaintenanceDocNo,
  todayDmy,
} from '../lib/maintenanceHelpers';
import { validateBreakdownSave } from '../lib/maintenanceValidation';
import {
  buildBulkRosterRows,
  computeAttendanceHours,
  computeAuditKpis,
  filterAuditLogs,
  filterBreakdownsOnly,
  formatShiftLabelWithHours,
  normalizeErpDateToDmy,
  resolveShiftSchedule,
  sortAuditLogsNewestFirst,
  validateShiftAttendance,
  type BulkRosterRow,
} from '../lib/operationsLogEngine';
import {
  FIRESTORE_COLLECTIONS,
  type AuditLogRecord,
  type MachineDowntimeRecord,
  type ShiftAttendanceRecord,
} from '../types/erp';

type OpsTab = 'ATTENDANCE' | 'PAYROLL' | 'DOWNTIME' | 'AUDIT';

import { HrPayrollPhase4Tab } from './HrPayrollPhase4Tab';

export const OperationsLogView: React.FC = () => {
  const {
    shiftAttendance,
    allShiftAttendance,
    machineDowntime,
    allMachineDowntime,
    auditLogs,
    payrollRecords,
    employees,
    configMasters,
    prcOrders,
    financialYear,
    currentMember,
    user,
    isAdmin,
    canWrite,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    setDestination,
    navigateToMasterCreator,
    notify,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
  } = useErp();

  const canWriteAtt =
    isAdmin || (canWrite && (canWriteModule('Production') || canWriteModule('User Master')));
  const canModifyAtt =
    isAdmin || (canWrite && (canModifyModule('Production') || canModifyModule('User Master')));
  const canDeleteAtt = isAdmin;

  const canWriteDt =
    isAdmin || (canWrite && (canWriteModule('Maintenance') || canWriteModule('Production')));
  const canModifyDt =
    isAdmin || (canWrite && (canModifyModule('Maintenance') || canModifyModule('Production')));
  const canDeleteDt = isAdmin || canDeleteModule('Maintenance');

  const [tab, setTab] = useState<OpsTab>('ATTENDANCE');

  // Attendance single create/edit modal state
  const [openAtt, setOpenAtt] = useState(false);
  const [editingAtt, setEditingAtt] = useState<ShiftAttendanceRecord | null>(null);
  const [savingAtt, setSavingAtt] = useState(false);
  const [attError, setAttError] = useState<string | null>(null);
  const [attDate, setAttDate] = useState(todayDmy());
  const [empName, setEmpName] = useState('');
  const [empCode, setEmpCode] = useState('');
  const [dept, setDept] = useState('Production');
  const [shift, setShift] = useState('Day Shift');
  const [checkIn, setCheckIn] = useState('08:00');
  const [checkOut, setCheckOut] = useState('17:00');
  const [otHours, setOtHours] = useState('0');
  const [machineAtt, setMachineAtt] = useState('');
  const [attStatus, setAttStatus] = useState<ShiftAttendanceRecord['status']>('PRESENT');
  const [attRemark, setAttRemark] = useState('');

  // Attendance Bulk Roster modal state
  const [openRoster, setOpenRoster] = useState(false);
  const [rosterDate, setRosterDate] = useState(todayDmy());
  const [rosterShift, setRosterShift] = useState('Day Shift');
  const [rosterDept, setRosterDept] = useState('ALL');
  const [rosterRows, setRosterRows] = useState<BulkRosterRow[]>([]);
  const [savingRoster, setSavingRoster] = useState(false);
  const [rosterError, setRosterError] = useState<string | null>(null);

  // Machine Downtime modal state
  const [openDt, setOpenDt] = useState(false);
  const [editingDt, setEditingDt] = useState<MachineDowntimeRecord | null>(null);
  const [savingDt, setSavingDt] = useState(false);
  const [dtError, setDtError] = useState<string | null>(null);
  const [dtLogNo, setDtLogNo] = useState('');
  const [dtLogDate, setDtLogDate] = useState(todayDmy());
  const [machineName, setMachineName] = useState('');
  const [dtDept, setDtDept] = useState('Machining');
  const [dtCat, setDtCat] = useState<MachineDowntimeRecord['category']>('MECHANICAL');
  const [dtPrcNo, setDtPrcNo] = useState('');
  const [dtIdleReason, setDtIdleReason] = useState('');
  const [dtStartTime, setDtStartTime] = useState('09:00');
  const [dtEndTime, setDtEndTime] = useState('09:30');
  const [dtMins, setDtMins] = useState('30');
  const [dtStatus, setDtStatus] = useState<MachineDowntimeRecord['status']>('OPEN');
  const [rootCause, setRootCause] = useState('');
  const [actionTaken, setActionTaken] = useState('');

  // Audit filters & detail modal state
  const [audModule, setAudModule] = useState('ALL');
  const [audAction, setAudAction] = useState('ALL');
  const [audActor, setAudActor] = useState('ALL');
  const [audFromDate, setAudFromDate] = useState('');
  const [audToDate, setAudToDate] = useState('');
  const [selectedAudit, setSelectedAudit] = useState<AuditLogRecord | null>(null);

  const fyShort = financialYear.slice(-5) || '26-27';

  const shiftOptions = useMemo(() => {
    const defaults = ['Day Shift', 'Night Shift', 'General Shift'];
    const fromCfg = configMasters
      .filter((c) => c.masterType === 'SHIFT' && c.status !== 'INACTIVE' && c.name.trim())
      .map((c) => c.name.trim());
    return Array.from(new Set([...fromCfg, ...defaults]));
  }, [configMasters]);

  const deptOptions = useMemo(() => {
    const defaults = ['Production', 'Machining', 'Forging', 'Quality & NDT', 'Store', 'Dispatch', 'Maintenance'];
    const fromCfg = configMasters
      .filter((c) => c.masterType === 'DEPARTMENT' && c.status !== 'INACTIVE' && c.name.trim())
      .map((c) => c.name.trim());
    return Array.from(new Set([...fromCfg, ...defaults]));
  }, [configMasters]);

  const idleReasonOptions = useMemo(() => {
    const fromCfg = configMasters
      .filter((c) => c.masterType === 'IDLE_REASON' && c.status !== 'INACTIVE' && c.name.trim())
      .map((c) => c.name.trim());
    return Array.from(new Set([...fromCfg, ...DEFAULT_IDLE_REASONS]));
  }, [configMasters]);

  const breakdowns = useMemo(() => filterBreakdownsOnly(machineDowntime), [machineDowntime]);
  const sortedAudit = useMemo(() => sortAuditLogsNewestFirst(auditLogs), [auditLogs]);

  const filteredAudit = useMemo(
    () =>
      filterAuditLogs({
        logs: sortedAudit,
        moduleFilter: audModule,
        actionFilter: audAction,
        actorFilter: audActor,
        fromDate: audFromDate,
        toDate: audToDate,
      }),
    [sortedAudit, audModule, audAction, audActor, audFromDate, audToDate]
  );

  const auditModules = useMemo(
    () => ['ALL', ...Array.from(new Set(sortedAudit.map((a) => a.module).filter(Boolean))).sort()],
    [sortedAudit]
  );
  const auditActions = useMemo(
    () => ['ALL', ...Array.from(new Set(sortedAudit.map((a) => a.action).filter(Boolean))).sort()],
    [sortedAudit]
  );
  const auditActors = useMemo(
    () =>
      [
        'ALL',
        ...Array.from(new Set(sortedAudit.map((a) => (a.actorName || a.actorEmail).trim()).filter(Boolean))).sort(),
      ],
    [sortedAudit]
  );

  const attHoursPreview = useMemo(
    () =>
      computeAttendanceHours({
        checkInTime: checkIn,
        checkOutTime: checkOut,
        shiftName: shift,
        status: attStatus,
        configMasters,
      }),
    [checkIn, checkOut, shift, attStatus, configMasters]
  );

  const openAttModal = (rec: ShiftAttendanceRecord | null = null) => {
    setAttError(null);
    setEditingAtt(rec);
    if (rec) {
      setAttDate(normalizeErpDateToDmy(rec.attendanceDate) || rec.attendanceDate || todayDmy());
      setEmpName(rec.employeeName || '');
      setEmpCode(rec.empCode || '');
      setDept(rec.department || 'Production');
      setShift(rec.shift || 'Day Shift');
      setCheckIn(rec.checkInTime || '08:00');
      setCheckOut(rec.checkOutTime || '17:00');
      setOtHours(String(rec.overtimeHours ?? 0));
      setMachineAtt(rec.machineName || '');
      setAttStatus(rec.status || 'PRESENT');
      setAttRemark(rec.remark || '');
    } else {
      const defShift = shiftOptions[0] || 'Day Shift';
      const sched = resolveShiftSchedule(defShift, configMasters);
      setAttDate(todayDmy());
      setEmpName('');
      setEmpCode('');
      setDept('Production');
      setShift(defShift);
      setCheckIn(sched.startTime);
      setCheckOut(sched.endTime);
      setOtHours('0');
      setMachineAtt('');
      setAttStatus('PRESENT');
      setAttRemark('');
    }
    setOpenAtt(true);
  };

  const handleAttTimesOrShiftChange = (nextIn: string, nextOut: string, nextShift: string, nextStatus: ShiftAttendanceRecord['status']) => {
    if (nextStatus === 'ABSENT') {
      setOtHours('0');
      return;
    }
    const res = computeAttendanceHours({
      checkInTime: nextIn,
      checkOutTime: nextOut,
      shiftName: nextShift,
      status: nextStatus,
      configMasters,
    });
    if (res.valid) {
      setOtHours(String(res.suggestedOtHours));
    }
  };

  const openBulkRosterModal = () => {
    const defDate = todayDmy();
    const defShift = shiftOptions[0] || 'Day Shift';
    setRosterError(null);
    setRosterDate(defDate);
    setRosterShift(defShift);
    setRosterDept('ALL');
    setRosterRows(
      buildBulkRosterRows({
        attendanceDate: defDate,
        shiftName: defShift,
        departmentFilter: 'ALL',
        employees,
        existingAttendance: allShiftAttendance,
        configMasters,
      })
    );
    setOpenRoster(true);
  };

  const refreshRosterPreview = (nextDate: string, nextShift: string, nextDept: string) => {
    setRosterRows(
      buildBulkRosterRows({
        attendanceDate: nextDate,
        shiftName: nextShift,
        departmentFilter: nextDept,
        employees,
        existingAttendance: allShiftAttendance,
        configMasters,
      })
    );
  };

  const openDtModal = (rec: MachineDowntimeRecord | null = null, forceResolve = false) => {
    setDtError(null);
    setEditingDt(rec);
    if (rec) {
      setDtLogNo(rec.logNo || '');
      setDtLogDate(normalizeErpDateToDmy(rec.logDate) || rec.logDate || todayDmy());
      setMachineName(rec.machineName || '');
      setDtDept(rec.department || 'Machining');
      setDtCat(rec.category || 'MECHANICAL');
      setDtPrcNo(rec.prcNo || '');
      setDtIdleReason(rec.idleReason || rec.rootCause || '');
      setDtStartTime(rec.startTime || '09:00');
      setDtEndTime(rec.endTime || '09:30');
      setDtMins(String(rec.downtimeMinutes ?? 0));
      setDtStatus(forceResolve ? 'RESOLVED' : rec.status || 'OPEN');
      setRootCause(rec.rootCause || rec.idleReason || '');
      setActionTaken(
        forceResolve
          ? rec.actionTaken || 'Maintenance completed & machine verified'
          : rec.actionTaken || ''
      );
    } else {
      const nextNo = nextMaintenanceDocNo('BD', fyShort, allMachineDowntime);
      setDtLogNo(nextNo);
      setDtLogDate(todayDmy());
      setMachineName('');
      setDtDept('Machining');
      setDtCat('MECHANICAL');
      setDtPrcNo('');
      setDtIdleReason('');
      setDtStartTime('09:00');
      setDtEndTime('09:30');
      setDtMins('30');
      setDtStatus('OPEN');
      setRootCause('');
      setActionTaken('');
    }
    setOpenDt(true);
  };

  const handleSaveAttendance = async () => {
    if (savingAtt) return;
    const normDate = normalizeErpDateToDmy(attDate) || attDate.trim();
    const otNum = attStatus === 'ABSENT' ? 0 : Math.max(0, Number(otHours) || 0);
    const candidate: ShiftAttendanceRecord = {
      id: editingAtt?.id || '',
      attendanceDate: normDate,
      empCode: empCode.trim() || 'EMP',
      employeeName: empName.trim(),
      department: dept.trim() || 'Production',
      shift: shift.trim(),
      checkInTime: attStatus === 'ABSENT' ? '' : checkIn.trim(),
      checkOutTime: attStatus === 'ABSENT' ? '' : checkOut.trim(),
      overtimeHours: otNum,
      machineName: machineAtt.trim(),
      status: attStatus,
      remark: attRemark.trim(),
      memberUids: editingAtt?.memberUids || [],
      createdBy: editingAtt?.createdBy || '',
    };
    const check = validateShiftAttendance({
      record: candidate,
      existingRecords: allShiftAttendance,
      editingId: editingAtt?.id || null,
      configMasters,
    });
    if (!check.valid) {
      setAttError(check.errors[0]);
      notify(check.errors[0], 'error');
      return;
    }

    setAttError(null);
    setSavingAtt(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
        editingAtt?.id || null,
        {
          attendanceDate: candidate.attendanceDate,
          empCode: candidate.empCode,
          employeeName: candidate.employeeName,
          department: candidate.department,
          shift: candidate.shift,
          checkInTime: candidate.checkInTime,
          checkOutTime: candidate.checkOutTime,
          overtimeHours: candidate.overtimeHours,
          machineName: candidate.machineName,
          status: candidate.status,
          remark: candidate.remark,
        },
        'Shift Attendance',
        `${candidate.empCode} (${candidate.attendanceDate})`
      );
      setOpenAtt(false);
      setEditingAtt(null);
    } catch (err) {
      setAttError(err instanceof Error ? err.message : 'Failed to save attendance.');
    } finally {
      setSavingAtt(false);
    }
  };

  const handleSaveBulkRoster = async () => {
    if (savingRoster) return;
    const selected = rosterRows.filter((r) => r.selected && !r.alreadyLogged);
    if (selected.length === 0) {
      setRosterError('Select at least one employee who has not been logged yet.');
      return;
    }
    const normDate = normalizeErpDateToDmy(rosterDate) || rosterDate.trim();
    const workingExisting = [...allShiftAttendance];
    for (const row of selected) {
      const check = validateShiftAttendance({
        record: {
          id: '',
          attendanceDate: normDate,
          empCode: row.empCode || 'EMP',
          employeeName: row.employeeName,
          shift: rosterShift,
          checkInTime: row.status === 'ABSENT' ? '' : row.checkInTime,
          checkOutTime: row.status === 'ABSENT' ? '' : row.checkOutTime,
          overtimeHours: row.status === 'ABSENT' ? 0 : row.overtimeHours,
          status: row.status,
        },
        existingRecords: workingExisting,
        configMasters,
      });
      if (!check.valid) {
        const msg = `${row.employeeName}: ${check.errors[0]}`;
        setRosterError(msg);
        notify(msg, 'error');
        return;
      }
    }

    setRosterError(null);
    setSavingRoster(true);
    try {
      let savedCount = 0;
      for (const row of selected) {
        await saveRecord(
          FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
          null,
          {
            attendanceDate: normDate,
            empCode: row.empCode.trim() || 'EMP',
            employeeName: row.employeeName.trim(),
            department: row.department.trim() || 'Production',
            shift: rosterShift,
            checkInTime: row.status === 'ABSENT' ? '' : row.checkInTime.trim(),
            checkOutTime: row.status === 'ABSENT' ? '' : row.checkOutTime.trim(),
            overtimeHours: row.status === 'ABSENT' ? 0 : Math.max(0, Number(row.overtimeHours || 0)),
            machineName: row.machineName.trim(),
            status: row.status,
            remark: row.remark.trim() || 'Bulk Shift Roster',
          },
          'Shift Attendance',
          `${row.empCode || row.employeeName} (${normDate})`
        );
        savedCount++;
      }
      notify(`Saved ${savedCount} shift attendance log(s) for ${rosterShift}.`, 'success');
      setOpenRoster(false);
    } catch (err) {
      setRosterError(err instanceof Error ? err.message : 'Bulk roster save failed.');
    } finally {
      setSavingRoster(false);
    }
  };

  const handleSaveDowntime = async () => {
    if (savingDt) return;
    const normDate = normalizeErpDateToDmy(dtLogDate) || dtLogDate.trim() || todayDmy();
    const resolvedDocNo =
      dtLogNo.trim() || nextMaintenanceDocNo('BD', fyShort, allMachineDowntime);
    const parsedMins = Math.max(0, parseInt(dtMins, 10) || 0);
    const effectiveIdle = dtIdleReason.trim() || rootCause.trim();
    const effectiveCause = rootCause.trim() || dtIdleReason.trim();
    const actor = currentMember?.displayName || user?.displayName || 'Desktop ERP';

    const validation = validateBreakdownSave({
      record: {
        id: editingDt?.id || '',
        logNo: resolvedDocNo,
        machineName: machineName.trim(),
        startTime: dtStartTime.trim(),
        endTime: dtEndTime.trim(),
        downtimeMinutes: parsedMins,
        idleReason: effectiveIdle,
        category: dtCat,
        status: dtStatus,
      },
      existingRecords: allMachineDowntime,
      editingId: editingDt?.id || null,
    });
    if (!validation.valid) {
      setDtError(validation.errors[0]);
      notify(validation.errors[0], 'error');
      return;
    }
    if (dtStatus === 'RESOLVED' && !actionTaken.trim()) {
      const msg = 'Corrective Action Taken is required when resolving a breakdown.';
      setDtError(msg);
      notify(msg, 'error');
      return;
    }

    setDtError(null);
    setSavingDt(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        editingDt?.id || null,
        {
          ...(editingDt || {}),
          recordType: 'BREAKDOWN',
          logNo: resolvedDocNo,
          logDate: normDate,
          machineName: machineName.trim(),
          department: dtDept.trim() || 'Machining',
          category: dtCat,
          prcNo: dtPrcNo.trim(),
          idleReason: effectiveIdle,
          startTime: dtStartTime.trim(),
          endTime: dtEndTime.trim(),
          downtimeMinutes: parsedMins,
          reportedBy: editingDt?.reportedBy || actor,
          rootCause: effectiveCause,
          actionTaken: actionTaken.trim(),
          status: dtStatus,
        },
        'Maintenance',
        resolvedDocNo
      );
      setOpenDt(false);
      setEditingDt(null);
    } catch (err) {
      setDtError(err instanceof Error ? err.message : 'Failed to save downtime log.');
    } finally {
      setSavingDt(false);
    }
  };

  const attPresentCount = useMemo(
    () => shiftAttendance.filter((a) => ['PRESENT', 'OVERTIME', 'LATE'].includes(a.status)).length,
    [shiftAttendance]
  );
  const attOtTotal = useMemo(
    () => shiftAttendance.reduce((s, a) => s + Number(a.overtimeHours || 0), 0),
    [shiftAttendance]
  );
  const attAbsentHalf = useMemo(
    () => shiftAttendance.filter((a) => a.status === 'ABSENT' || a.status === 'HALF_DAY').length,
    [shiftAttendance]
  );

  const dtOpenCount = useMemo(
    () => breakdowns.filter((b) => b.status !== 'RESOLVED').length,
    [breakdowns]
  );
  const dtTotalMins = useMemo(
    () => breakdowns.reduce((s, b) => s + Number(b.downtimeMinutes || 0), 0),
    [breakdowns]
  );
  const dtResolvedCount = useMemo(
    () => breakdowns.filter((b) => b.status === 'RESOLVED').length,
    [breakdowns]
  );

  const audKpis = useMemo(() => computeAuditKpis(filteredAudit), [filteredAudit]);

  const attCols: ColumnDef<ShiftAttendanceRecord>[] = [
    {
      key: 'attendanceDate',
      label: 'Date',
      mono: true,
      accessor: (r) => normalizeErpDateToDmy(r.attendanceDate) || r.attendanceDate,
    },
    { key: 'empCode', label: 'Emp Code', mono: true, accessor: (r) => r.empCode },
    { key: 'employeeName', label: 'Employee', accessor: (r) => r.employeeName },
    { key: 'department', label: 'Department', accessor: (r) => r.department },
    { key: 'shift', label: 'Shift', accessor: (r) => r.shift },
    {
      key: 'timing',
      label: 'In - Out',
      mono: true,
      accessor: (r) =>
        r.status === 'ABSENT' ? '-' : `${r.checkInTime || '-'} - ${r.checkOutTime || '-'}`,
    },
    {
      key: 'overtimeHours',
      label: 'OT Hrs',
      align: 'right',
      mono: true,
      accessor: (r) => Number(r.overtimeHours || 0).toFixed(2),
    },
    { key: 'machineName', label: 'Machine', accessor: (r) => r.machineName || '-' },
    {
      key: 'status',
      label: 'Status',
      accessor: (r) => r.status,
      render: (r) => <StatusBadge label={r.status} />,
    },
  ];

  const dtCols: ColumnDef<MachineDowntimeRecord>[] = [
    { key: 'logNo', label: 'Log No.', mono: true, accessor: (r) => r.logNo },
    {
      key: 'logDate',
      label: 'Date',
      mono: true,
      accessor: (r) => normalizeErpDateToDmy(r.logDate) || r.logDate,
    },
    { key: 'machineName', label: 'Machine', accessor: (r) => r.machineName },
    { key: 'category', label: 'Category', accessor: (r) => r.category },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
    {
      key: 'window',
      label: 'Window',
      mono: true,
      accessor: (r) => `${r.startTime || '-'} → ${r.endTime || 'OPEN'}`,
    },
    { key: 'downtimeMinutes', label: 'Minutes', align: 'right', accessor: (r) => r.downtimeMinutes },
    {
      key: 'rootCause',
      label: 'Idle / Root Cause',
      accessor: (r) => r.rootCause || r.idleReason || '-',
    },
    {
      key: 'status',
      label: 'Status',
      accessor: (r) => r.status,
      render: (r) => <StatusBadge label={r.status} />,
    },
  ];

  const audCols: ColumnDef<AuditLogRecord>[] = [
    { key: 'logTime', label: 'Time', mono: true, accessor: (r) => r.logTime },
    { key: 'actorName', label: 'User', accessor: (r) => r.actorName || r.actorEmail },
    { key: 'module', label: 'Module', accessor: (r) => r.module },
    {
      key: 'action',
      label: 'Action',
      accessor: (r) => r.action,
      render: (r) => <StatusBadge label={r.action} />,
    },
    { key: 'docRef', label: 'Reference', mono: true, accessor: (r) => r.docRef || '-' },
    { key: 'summary', label: 'Summary', accessor: (r) => r.summary },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-2">
        {(
          [
            ['ATTENDANCE', `Shift Attendance (${shiftAttendance.length})`],
            ['PAYROLL', `HR Payroll & Leaves (${payrollRecords.length})`],
            ['DOWNTIME', `Machine Downtime (${breakdowns.length})`],
            ['AUDIT', `Cloud Audit Trail (${sortedAudit.length})`],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            onClick={() => setTab(id)}
            className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border transition ${
              tab === id
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'ATTENDANCE' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <KpiCard
              title="Present / Late / OT"
              value={attPresentCount}
              subtitle={`${shiftAttendance.length} total FY shift logs`}
              icon={<ClipboardCheck className="w-4 h-4" />}
            />
            <KpiCard
              title="Total Overtime Logged"
              value={`${attOtTotal.toFixed(1)} hrs`}
              subtitle="Auto-linked to Monthly Payroll 1.5x OT"
              icon={<Clock className="w-4 h-4" />}
            />
            <KpiCard
              title="Half-Day / Absent"
              value={attAbsentHalf}
              subtitle="Deductions & LWP impact tracked"
              icon={<Users className="w-4 h-4" />}
            />
          </div>

          {canWriteAtt && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-4 py-2.5">
              <div className="text-xs text-[var(--gvpl-text-sec)]">
                Mark daily shop-floor check-in/out with automatic Shift Master OT math or batch-mark an entire shift roster.
              </div>
              <button
                type="button"
                onClick={openBulkRosterModal}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] hover:opacity-90"
              >
                <Users className="w-3.5 h-3.5" /> Bulk Daily Shift Roster
              </button>
            </div>
          )}

          <DataGrid
            rows={shiftAttendance}
            columns={attCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE, q)}
            addLabel={canWriteAtt ? 'Log Attendance' : undefined}
            onAdd={canWriteAtt ? () => openAttModal(null) : undefined}
            onExport={(f) =>
              exportToCsv(
                'GVPL_Attendance.csv',
                attCols.map((c) => c.label),
                f.map((r) => attCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={
              canModifyAtt || canDeleteAtt
                ? (row) => (
                    <AdaptiveRowActions
                      align="right"
                      actions={[
                        {
                          id: 'att-edit',
                          label: `Edit attendance for ${row.employeeName}`,
                          shortLabel: 'Edit',
                          icon: <Edit3 className="w-3.5 h-3.5" />,
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)]',
                          hidden: !canModifyAtt,
                          onClick: () => openAttModal(row),
                        },
                        {
                          id: 'att-del',
                          label: `Delete attendance for ${row.employeeName}`,
                          shortLabel: 'Delete',
                          icon: <Trash2 className="w-3.5 h-3.5" />,
                          group: 'delete',
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded border border-rose-200 dark:border-rose-800 text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                          hidden: !canDeleteAtt,
                          onClick: () =>
                            void deleteRecord(
                              FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
                              row.id,
                              'Shift Attendance',
                              `${row.employeeName} (${row.attendanceDate})`
                            ),
                        },
                      ]}
                    />
                  )
                : undefined
            }
          />
        </div>
      )}

      {tab === 'PAYROLL' && <HrPayrollPhase4Tab />}

      {tab === 'DOWNTIME' && (
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <KpiCard
              title="Open / Active Breakdowns"
              value={dtOpenCount}
              subtitle="Breakdown records only (PM plans excluded)"
              icon={<Wrench className="w-4 h-4" />}
            />
            <KpiCard
              title="Total Breakdown Time"
              value={`${dtTotalMins} min`}
              subtitle={`${(dtTotalMins / 60).toFixed(1)} hrs machine downtime`}
              icon={<Clock className="w-4 h-4" />}
            />
            <KpiCard
              title="Resolved Breakdowns"
              value={dtResolvedCount}
              subtitle={`${breakdowns.length} total FY breakdown logs`}
              icon={<CheckCircle2 className="w-4 h-4" />}
            />
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-4 py-2.5">
            <div className="text-xs text-[var(--gvpl-text-sec)]">
              Synced with Maintenance Suite using FY-scoped BD breakdown numbers, PRC links, and auto-calculated downtime minutes.
            </div>
            <button
              type="button"
              onClick={() => setDestination('MAINTENANCE')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] text-[var(--gvpl-text)]"
            >
              <Wrench className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> Open Maintenance Suite
            </button>
          </div>

          <DataGrid
            rows={breakdowns}
            columns={dtCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME, q)}
            addLabel={canWriteDt ? 'Log Breakdown' : undefined}
            onAdd={canWriteDt ? () => openDtModal(null) : undefined}
            onExport={(f) =>
              exportToCsv(
                'GVPL_Machine_Breakdowns.csv',
                dtCols.map((c) => c.label),
                f.map((r) => dtCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={
              canModifyDt || canDeleteDt
                ? (row) => (
                    <AdaptiveRowActions
                      align="right"
                      actions={[
                        {
                          id: 'dt-resolve',
                          label: 'Resolve Breakdown',
                          shortLabel: 'Resolve',
                          tone: 'success',
                          inlineClassName: 'px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold hover:bg-emerald-700',
                          hidden: !(canModifyDt && row.status !== 'RESOLVED'),
                          onClick: () => openDtModal(row, true),
                        },
                        {
                          id: 'dt-reverse',
                          label: 'Reverse Stage (Reopen Breakdown)',
                          shortLabel: 'Reverse Stage',
                          icon: <RotateCcw className="w-3.5 h-3.5" />,
                          group: 'reverse',
                          tone: 'warning',
                          hidden: !(canModifyDt && row.status === 'RESOLVED'),
                          onClick: () =>
                            void reverseWorkflowRecord(
                              FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
                              row.id,
                              'Maintenance',
                              row.logNo || row.machineName
                            ),
                        },
                        {
                          id: 'dt-edit',
                          label: `Edit breakdown ${row.logNo}`,
                          shortLabel: 'Edit',
                          icon: <Edit3 className="w-3.5 h-3.5" />,
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)]',
                          hidden: !canModifyDt,
                          onClick: () => openDtModal(row, false),
                        },
                        {
                          id: 'dt-del',
                          label: `Delete breakdown ${row.logNo}`,
                          shortLabel: 'Delete',
                          icon: <Trash2 className="w-3.5 h-3.5" />,
                          group: 'delete',
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded border border-rose-200 dark:border-rose-800 text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                          hidden: !canDeleteDt,
                          onClick: () =>
                            void deleteRecord(
                              FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
                              row.id,
                              'Maintenance',
                              row.logNo || row.machineName
                            ),
                        },
                      ]}
                    />
                  )
                : undefined
            }
          />
        </div>
      )}

      {tab === 'AUDIT' && (
        <div className="space-y-4">
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
            <KpiCard title="Filtered Audit Events" value={audKpis.total} subtitle="Sorted newest first" icon={<Filter className="w-4 h-4" />} />
            <KpiCard title="Creates" value={audKpis.creates} subtitle="New records logged" icon={<ClipboardCheck className="w-4 h-4" />} />
            <KpiCard title="Updates & Settings" value={audKpis.updates} subtitle="Modifications & config" icon={<Edit3 className="w-4 h-4" />} />
            <KpiCard title="Deletes & Approvals" value={audKpis.deletesAndApprovals} subtitle="High-governance actions" icon={<CheckCircle2 className="w-4 h-4" />} />
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-2.5 items-end">
            <SelectField label="Module" value={audModule} options={auditModules} onChange={setAudModule} />
            <SelectField label="Action" value={audAction} options={auditActions} onChange={setAudAction} />
            <SelectField label="User / Actor" value={audActor} options={auditActors} onChange={setAudActor} />
            <Field label="From Date (dd-MM-yyyy)" value={audFromDate} onChange={setAudFromDate} placeholder="01-04-2026" />
            <Field label="To Date (dd-MM-yyyy)" value={audToDate} onChange={setAudToDate} placeholder="31-03-2027" />
            <button
              type="button"
              onClick={() => {
                setAudModule('ALL');
                setAudAction('ALL');
                setAudActor('ALL');
                setAudFromDate('');
                setAudToDate('');
              }}
              className="inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <RotateCcw className="w-3.5 h-3.5" /> Reset Filters
            </button>
          </div>

          <DataGrid
            rows={filteredAudit}
            columns={audCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.AUDIT_LOGS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.AUDIT_LOGS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.AUDIT_LOGS, q)}
            onRowClick={(row) => setSelectedAudit(row)}
            onExport={(f) =>
              exportToCsv(
                'GVPL_Audit_Trail.csv',
                audCols.map((c) => c.label),
                f.map((r) => audCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <button
                type="button"
                onClick={() => setSelectedAudit(row)}
                className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[var(--gvpl-border)] text-[11px] font-semibold text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-accent)]"
              >
                <Eye className="w-3 h-3" /> Detail
              </button>
            )}
          />
        </div>
      )}

      {/* Single / Edit Shift Attendance Modal */}
      <Modal
        open={openAtt}
        onClose={() => !savingAtt && setOpenAtt(false)}
        title={editingAtt ? `Edit Attendance — ${editingAtt.employeeName}` : 'Log Shift Attendance'}
        footer={
          <>
            <button
              type="button"
              disabled={savingAtt}
              onClick={() => setOpenAtt(false)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Cancel
            </button>
            <SaveActionButton
              saving={savingAtt}
              label={editingAtt ? 'Update Attendance' : 'Save Attendance'}
              onClick={() => void handleSaveAttendance()}
            />
          </>
        }
      >
        <InlineFormError message={attError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field
            label="Attendance Date (dd-MM-yyyy) *"
            value={attDate}
            onChange={setAttDate}
            placeholder="dd-MM-yyyy"
            mono
          />
          <Field label="Employee Code" value={empCode} onChange={setEmpCode} mono />
          <SearchableSelect
            label="Employee *"
            value={empName}
            options={employees
              .filter((e) => e.active)
              .map((e) => ({
                value: e.name,
                label: `${e.name} (${e.empCode})`,
                meta: `${e.department} • ${e.shift || 'Day Shift'}`,
              }))}
            onChange={(val) => {
              setEmpName(val);
              const found = employees.find((e) => e.name === val);
              if (found) {
                setEmpCode(found.empCode);
                setDept(found.department || 'Production');
                const nextShift = found.shift || shift;
                setShift(nextShift);
                const sched = resolveShiftSchedule(nextShift, configMasters);
                if (!editingAtt && attStatus !== 'ABSENT') {
                  setCheckIn(sched.startTime);
                  setCheckOut(sched.endTime);
                  handleAttTimesOrShiftChange(sched.startTime, sched.endTime, nextShift, attStatus);
                }
              }
            }}
            allowCustom
            addNewLabel="+ Add Employee in User Master"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'USER_MASTER')}
          />
          <SearchableSelect
            label="Department"
            value={dept}
            options={deptOptions.map((d) => ({ value: d, label: d }))}
            onChange={setDept}
            allowCustom
            addNewLabel="+ Add Department"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'DEPARTMENT')}
          />
          <SearchableSelect
            label="Shift *"
            value={shift}
            options={shiftOptions.map((s) => ({
              value: s,
              label: formatShiftLabelWithHours(s, configMasters),
            }))}
            onChange={(nextShift) => {
              setShift(nextShift);
              const sched = resolveShiftSchedule(nextShift, configMasters);
              if (attStatus !== 'ABSENT') {
                setCheckIn(sched.startTime);
                setCheckOut(sched.endTime);
                handleAttTimesOrShiftChange(sched.startTime, sched.endTime, nextShift, attStatus);
              }
            }}
            allowCustom
            addNewLabel="+ Add Shift"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'SHIFT')}
          />
          <SelectField
            label="Status"
            value={attStatus}
            options={['PRESENT', 'LATE', 'HALF_DAY', 'ABSENT', 'OVERTIME']}
            onChange={(v) => {
              const nextSt = v as ShiftAttendanceRecord['status'];
              setAttStatus(nextSt);
              handleAttTimesOrShiftChange(checkIn, checkOut, shift, nextSt);
            }}
          />
          <Field
            label="Check-In (HH:mm)"
            value={checkIn}
            disabled={attStatus === 'ABSENT'}
            onChange={(v) => {
              setCheckIn(v);
              handleAttTimesOrShiftChange(v, checkOut, shift, attStatus);
            }}
            placeholder="08:00"
            mono
          />
          <Field
            label="Check-Out (HH:mm)"
            value={checkOut}
            disabled={attStatus === 'ABSENT'}
            onChange={(v) => {
              setCheckOut(v);
              handleAttTimesOrShiftChange(checkIn, v, shift, attStatus);
            }}
            placeholder="17:00"
            mono
          />
          <Field
            label="Overtime Hours"
            value={otHours}
            disabled={attStatus === 'ABSENT'}
            onChange={setOtHours}
            type="number"
            mono
          />
          <SearchableSelect
            label="Assigned Machine"
            value={machineAtt}
            options={configMasters
              .filter((c) => c.masterType === 'MACHINE' && c.status !== 'INACTIVE')
              .map((m) => ({
                value: m.name,
                label: m.code ? `${m.name} (${m.code})` : m.name,
                meta: m.subtitle,
              }))}
            onChange={setMachineAtt}
            allowCustom
            addNewLabel="+ Add Machine"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'ITEM_MASTER', 'MACHINE')}
          />
        </div>
        <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-3 py-2 text-xs text-[var(--gvpl-text-sec)] flex flex-wrap justify-between gap-2">
          <span>
            Shift Rule: <strong className="text-[var(--gvpl-text)]">{formatShiftLabelWithHours(shift, configMasters)}</strong>
          </span>
          <span className="font-mono">
            {attStatus === 'ABSENT'
              ? 'Absent — 0.00 worked hrs'
              : attHoursPreview.valid
                ? `Net Worked: ${attHoursPreview.workedHours.toFixed(2)}h | Auto OT: ${attHoursPreview.suggestedOtHours.toFixed(2)}h`
                : attHoursPreview.error}
          </span>
        </div>
        <Field label="Remark" value={attRemark} onChange={setAttRemark} placeholder="Optional shift note" />
      </Modal>

      {/* Bulk Daily Shift Roster Modal */}
      <Modal
        open={openRoster}
        onClose={() => !savingRoster && setOpenRoster(false)}
        title="Bulk Daily Shift Roster"
        subtitle="Mark active shop-floor employees for a date and shift in one batch"
        maxWidthClass="max-w-4xl"
        footer={
          <>
            <button
              type="button"
              disabled={savingRoster}
              onClick={() => setOpenRoster(false)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Cancel
            </button>
            <SaveActionButton
              saving={savingRoster}
              label={`Save Selected (${rosterRows.filter((r) => r.selected && !r.alreadyLogged).length})`}
              onClick={() => void handleSaveBulkRoster()}
            />
          </>
        }
      >
        <InlineFormError message={rosterError} />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Field
            label="Attendance Date (dd-MM-yyyy)"
            value={rosterDate}
            onChange={(d) => {
              setRosterDate(d);
              refreshRosterPreview(d, rosterShift, rosterDept);
            }}
            mono
          />
          <SelectField
            label="Shift"
            value={rosterShift}
            options={shiftOptions}
            onChange={(s) => {
              setRosterShift(s);
              refreshRosterPreview(rosterDate, s, rosterDept);
            }}
          />
          <SelectField
            label="Department Filter"
            value={rosterDept}
            options={['ALL', ...deptOptions]}
            onChange={(d) => {
              setRosterDept(d);
              refreshRosterPreview(rosterDate, rosterShift, d);
            }}
          />
        </div>
        <div className="overflow-x-auto rounded-lg border border-[var(--gvpl-border)]">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
              <tr>
                <th className="p-2 text-center w-10">Pick</th>
                <th className="p-2 text-left">Employee</th>
                <th className="p-2 text-left">Status</th>
                <th className="p-2 text-left w-24">In</th>
                <th className="p-2 text-left w-24">Out</th>
                <th className="p-2 text-right w-20">OT Hrs</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {rosterRows.length === 0 ? (
                <tr>
                  <td colSpan={6} className="p-6 text-center text-[var(--gvpl-text-meta)]">
                    No active employees match the selected department.
                  </td>
                </tr>
              ) : (
                rosterRows.map((row, idx) => (
                  <tr key={`${row.empCode}_${row.employeeName}`} className={row.alreadyLogged ? 'opacity-50 bg-[var(--gvpl-header)]/40' : ''}>
                    <td className="p-2 text-center">
                      <input
                        type="checkbox"
                        disabled={row.alreadyLogged}
                        checked={row.selected}
                        onChange={(e) => {
                          const next = [...rosterRows];
                          next[idx] = { ...row, selected: e.target.checked };
                          setRosterRows(next);
                        }}
                      />
                    </td>
                    <td className="p-2">
                      <div className="font-semibold text-[var(--gvpl-text)]">{row.employeeName}</div>
                      <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                        {row.empCode} • {row.department} {row.alreadyLogged ? '• ALREADY LOGGED' : ''}
                      </div>
                    </td>
                    <td className="p-2">
                      <select
                        disabled={row.alreadyLogged}
                        value={row.status}
                        onChange={(e) => {
                          const nextSt = e.target.value as ShiftAttendanceRecord['status'];
                          const calc = computeAttendanceHours({
                            checkInTime: row.checkInTime,
                            checkOutTime: row.checkOutTime,
                            shiftName: rosterShift,
                            status: nextSt,
                            configMasters,
                          });
                          const next = [...rosterRows];
                          next[idx] = {
                            ...row,
                            status: nextSt,
                            overtimeHours: nextSt === 'ABSENT' ? 0 : calc.valid ? calc.suggestedOtHours : row.overtimeHours,
                          };
                          setRosterRows(next);
                        }}
                        className="px-2 py-1 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      >
                        {['PRESENT', 'LATE', 'HALF_DAY', 'ABSENT', 'OVERTIME'].map((st) => (
                          <option key={st} value={st}>
                            {st}
                          </option>
                        ))}
                      </select>
                    </td>
                    <td className="p-2">
                      <input
                        type="text"
                        disabled={row.alreadyLogged || row.status === 'ABSENT'}
                        value={row.checkInTime}
                        onChange={(e) => {
                          const v = e.target.value;
                          const calc = computeAttendanceHours({
                            checkInTime: v,
                            checkOutTime: row.checkOutTime,
                            shiftName: rosterShift,
                            status: row.status,
                            configMasters,
                          });
                          const next = [...rosterRows];
                          next[idx] = {
                            ...row,
                            checkInTime: v,
                            overtimeHours: calc.valid ? calc.suggestedOtHours : row.overtimeHours,
                          };
                          setRosterRows(next);
                        }}
                        className="w-20 px-2 py-1 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      />
                    </td>
                    <td className="p-2">
                      <input
                        type="text"
                        disabled={row.alreadyLogged || row.status === 'ABSENT'}
                        value={row.checkOutTime}
                        onChange={(e) => {
                          const v = e.target.value;
                          const calc = computeAttendanceHours({
                            checkInTime: row.checkInTime,
                            checkOutTime: v,
                            shiftName: rosterShift,
                            status: row.status,
                            configMasters,
                          });
                          const next = [...rosterRows];
                          next[idx] = {
                            ...row,
                            checkOutTime: v,
                            overtimeHours: calc.valid ? calc.suggestedOtHours : row.overtimeHours,
                          };
                          setRosterRows(next);
                        }}
                        className="w-20 px-2 py-1 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      />
                    </td>
                    <td className="p-2 text-right">
                      <input
                        type="number"
                        disabled={row.alreadyLogged || row.status === 'ABSENT'}
                        value={row.overtimeHours}
                        onChange={(e) => {
                          const next = [...rosterRows];
                          next[idx] = { ...row, overtimeHours: Math.max(0, Number(e.target.value) || 0) };
                          setRosterRows(next);
                        }}
                        className="w-16 px-2 py-1 text-xs font-mono text-right rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                      />
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </Modal>

      {/* Log / Edit / Resolve Machine Breakdown Modal */}
      <Modal
        open={openDt}
        onClose={() => !savingDt && setOpenDt(false)}
        title={editingDt ? `Edit Breakdown — ${editingDt.logNo}` : 'Log Machine Breakdown'}
        footer={
          <>
            <button
              type="button"
              disabled={savingDt}
              onClick={() => setOpenDt(false)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Cancel
            </button>
            <SaveActionButton
              saving={savingDt}
              label={editingDt ? 'Update Breakdown' : 'Save Breakdown'}
              onClick={() => void handleSaveDowntime()}
            />
          </>
        }
      >
        <InlineFormError message={dtError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Breakdown No." value={dtLogNo} onChange={setDtLogNo} disabled={Boolean(editingDt)} mono />
          <Field label="Date (dd-MM-yyyy) *" value={dtLogDate} onChange={setDtLogDate} mono />
          <SearchableSelect
            label="Machine Name *"
            value={machineName}
            options={configMasters
              .filter((c) => c.masterType === 'MACHINE' && c.status !== 'INACTIVE')
              .map((m) => ({
                value: m.name,
                label: m.code ? `${m.name} (${m.code})` : m.name,
                meta: m.subtitle,
              }))}
            onChange={setMachineName}
            allowCustom
            addNewLabel="+ Add Machine in Item Master"
            onAddNew={() => navigateToMasterCreator('Machine Downtime', 'ITEM_MASTER', 'MACHINE')}
          />
          <SearchableSelect
            label="Department"
            value={dtDept}
            options={deptOptions.map((d) => ({ value: d, label: d }))}
            onChange={setDtDept}
            allowCustom
          />
          <SelectField
            label="Category"
            value={dtCat}
            options={BREAKDOWN_CATEGORIES}
            onChange={(v) => setDtCat(v as MachineDowntimeRecord['category'])}
          />
          <SelectField
            label="Status"
            value={dtStatus}
            options={['OPEN', 'IN_REPAIR', 'RESOLVED']}
            onChange={(v) => setDtStatus(v as MachineDowntimeRecord['status'])}
          />
          <SearchableSelect
            label="PRC No. (Optional)"
            value={dtPrcNo}
            options={prcOrders
              .filter((p) => p.status !== 'SHORT_CLOSED')
              .map((p) => ({
                value: p.prcNo,
                label: `${p.prcNo} — ${p.productName}`,
                meta: p.status,
              }))}
            onChange={setDtPrcNo}
            allowCustom
          />
          <SearchableSelect
            label="Idle / Breakdown Reason"
            value={dtIdleReason}
            options={idleReasonOptions.map((r) => ({ value: r, label: r }))}
            onChange={(val) => {
              setDtIdleReason(val);
              if (!rootCause.trim()) setRootCause(val);
            }}
            allowCustom
          />
          <Field
            label="Start Time *"
            value={dtStartTime}
            onChange={(v) => {
              setDtStartTime(v);
              const m = computeDowntimeMinutes(v, dtEndTime);
              if (m > 0) setDtMins(String(m));
            }}
            placeholder="09:00 or dd-MM-yyyy hh:mm:ss AM/PM"
            mono
          />
          <Field
            label="End Time"
            value={dtEndTime}
            onChange={(v) => {
              setDtEndTime(v);
              const m = computeDowntimeMinutes(dtStartTime, v);
              if (m > 0) setDtMins(String(m));
            }}
            placeholder="09:30 or dd-MM-yyyy hh:mm:ss AM/PM"
            mono
          />
          <Field label="Downtime Minutes" value={dtMins} onChange={setDtMins} type="number" mono />
        </div>
        <TextAreaField
          label="Root Cause / Breakdown Issue *"
          value={rootCause}
          onChange={setRootCause}
          rows={2}
        />
        <TextAreaField
          label="Corrective Action Taken"
          value={actionTaken}
          onChange={setActionTaken}
          rows={2}
        />
      </Modal>

      {/* Audit Detail Modal */}
      <Modal
        open={Boolean(selectedAudit)}
        onClose={() => setSelectedAudit(null)}
        title="Audit Event Details"
        footer={
          <button
            type="button"
            onClick={() => setSelectedAudit(null)}
            className="px-4 py-2 text-xs font-semibold rounded bg-[var(--gvpl-accent)] text-white"
          >
            Close
          </button>
        }
      >
        {selectedAudit && (
          <div className="space-y-3 text-xs">
            <div className="flex items-center justify-between gap-2 pb-2 border-b border-[var(--gvpl-border)]">
              <div>
                <div className="font-mono font-bold text-[var(--gvpl-accent)]">{selectedAudit.docRef || 'SYSTEM EVENT'}</div>
                <div className="text-[11px] text-[var(--gvpl-text-meta)]">{selectedAudit.logTime}</div>
              </div>
              <StatusBadge label={selectedAudit.action} />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <div className="text-[var(--gvpl-text-meta)]">Module</div>
                <div className="font-semibold text-[var(--gvpl-text)]">{selectedAudit.module}</div>
              </div>
              <div>
                <div className="text-[var(--gvpl-text-meta)]">Actor</div>
                <div className="font-semibold text-[var(--gvpl-text)]">{selectedAudit.actorName || '-'}</div>
                <div className="font-mono text-[11px] text-[var(--gvpl-text-meta)]">{selectedAudit.actorEmail}</div>
              </div>
            </div>
            <div>
              <div className="text-[var(--gvpl-text-meta)] mb-1">Event Summary</div>
              <div className="p-3 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[var(--gvpl-text)] leading-relaxed">
                {selectedAudit.summary}
              </div>
            </div>
            <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
              Record ID: {selectedAudit.id}
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};
