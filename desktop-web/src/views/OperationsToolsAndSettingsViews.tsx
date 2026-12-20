import React, { useEffect, useMemo, useState } from 'react';
import { Bot, Calculator, Download, ExternalLink, KeyRound, RefreshCw, Shield, Trash2, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { nextFyScopedDocNo } from '../lib/financialYear';
import {
  APP_BUILD_CODE,
  APP_VERSION,
  DESKTOP_RELEASE_TAG,
  detectPlatform,
  GITHUB_OWNER,
  GITHUB_REPO,
  openExternalUrl,
} from '../lib/updater';
import { clearStoredFirebaseConfig } from '../lib/firebase';
import { computeFyRolloverPreview, downloadTextFile, fmtInr } from '../lib/phase4Engines';
import {
  AI_LANGUAGE_OPTIONS,
  loadDostPrefs,
  saveDostPrefs,
  subscribeDostPrefs,
  type DostUserPrefs,
} from '../lib/aiVoiceAndPrefs';
import type { ScreenCopilotLanguage } from '../lib/geminiAi';
import { StorageHubSection } from './StorageHubSection';
import { HrPayrollPhase4Tab } from './HrPayrollPhase4Tab';
import { FIRESTORE_COLLECTIONS, type AccentPalette, type AuditLogRecord, type MachineDowntimeRecord, type ShiftAttendanceRecord, type ThemeMode } from '../types/erp';

// ---------------- SHIFT, DOWNTIME & AUDIT ----------------
export const OperationsLogView: React.FC = () => {
  const {
    shiftAttendance,
    machineDowntime,
    allMachineDowntime,
    auditLogs,
    payrollRecords,
    employees,
    configMasters,
    financialYear,
    canWrite,
    saveRecord,
    navigateToMasterCreator,
    notify,
  } = useErp();
  const [tab, setTab] = useState<'ATTENDANCE' | 'PAYROLL' | 'DOWNTIME' | 'AUDIT'>('ATTENDANCE');
  const [openAtt, setOpenAtt] = useState(false);
  const [savingAtt, setSavingAtt] = useState(false);
  const [attError, setAttError] = useState<string | null>(null);
  const [empName, setEmpName] = useState('');
  const [empCode, setEmpCode] = useState('');
  const [dept, setDept] = useState('Production');
  const [shift, setShift] = useState('Day Shift');
  const [attStatus, setAttStatus] = useState<ShiftAttendanceRecord['status']>('PRESENT');

  const [openDt, setOpenDt] = useState(false);
  const [savingDt, setSavingDt] = useState(false);
  const [dtError, setDtError] = useState<string | null>(null);
  const [machineName, setMachineName] = useState('');
  const [dtCat, setDtCat] = useState<MachineDowntimeRecord['category']>('MECHANICAL');
  const [dtMins, setDtMins] = useState('30');
  const [rootCause, setRootCause] = useState('');

  const attCols: ColumnDef<ShiftAttendanceRecord>[] = [
    { key: 'attendanceDate', label: 'Date', mono: true, accessor: (r) => r.attendanceDate },
    { key: 'empCode', label: 'Emp Code', mono: true, accessor: (r) => r.empCode },
    { key: 'employeeName', label: 'Employee', accessor: (r) => r.employeeName },
    { key: 'department', label: 'Department', accessor: (r) => r.department },
    { key: 'shift', label: 'Shift', accessor: (r) => r.shift },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  const dtCols: ColumnDef<MachineDowntimeRecord>[] = [
    { key: 'logNo', label: 'Log No.', mono: true, accessor: (r) => r.logNo },
    { key: 'logDate', label: 'Date', mono: true, accessor: (r) => r.logDate },
    { key: 'machineName', label: 'Machine', accessor: (r) => r.machineName },
    { key: 'category', label: 'Category', accessor: (r) => r.category },
    { key: 'downtimeMinutes', label: 'Minutes', align: 'right', accessor: (r) => r.downtimeMinutes },
    { key: 'rootCause', label: 'Root Cause', accessor: (r) => r.rootCause || '-' },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  const audCols: ColumnDef<AuditLogRecord>[] = [
    { key: 'logTime', label: 'Time', mono: true, accessor: (r) => r.logTime },
    { key: 'actorName', label: 'User', accessor: (r) => r.actorName },
    { key: 'module', label: 'Module', accessor: (r) => r.module },
    { key: 'action', label: 'Action', accessor: (r) => r.action, render: (r) => <StatusBadge label={r.action} /> },
    { key: 'docRef', label: 'Reference', mono: true, accessor: (r) => r.docRef },
    { key: 'summary', label: 'Summary', accessor: (r) => r.summary },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-2">
        {(
          [
            ['ATTENDANCE', `Shift Attendance (${shiftAttendance.length})`],
            ['PAYROLL', `HR Payroll & Leaves (${payrollRecords.length})`],
            ['DOWNTIME', `Machine Downtime (${machineDowntime.length})`],
            ['AUDIT', `Cloud Audit Trail (${auditLogs.length})`],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            onClick={() => setTab(id)}
            className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
              tab === id
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'ATTENDANCE' && (
        <DataGrid
          rows={shiftAttendance}
          columns={attCols}
          addLabel={canWrite ? 'Log Attendance' : undefined}
          onAdd={
            canWrite
              ? () => {
                  setAttError(null);
                  setOpenAtt(true);
                }
              : undefined
          }
          onExport={(f) => exportToCsv('GVPL_Attendance.csv', attCols.map((c) => c.label), f.map((r) => attCols.map((c) => c.accessor(r))))}
        />
      )}

      {tab === 'PAYROLL' && <HrPayrollPhase4Tab />}

      {tab === 'DOWNTIME' && (
        <DataGrid
          rows={machineDowntime}
          columns={dtCols}
          addLabel={canWrite ? 'Log Downtime' : undefined}
          onAdd={
            canWrite
              ? () => {
                  setDtError(null);
                  setOpenDt(true);
                }
              : undefined
          }
          onExport={(f) => exportToCsv('GVPL_Downtime.csv', dtCols.map((c) => c.label), f.map((r) => dtCols.map((c) => c.accessor(r))))}
        />
      )}

      {tab === 'AUDIT' && (
        <DataGrid
          rows={[...auditLogs].reverse()}
          columns={audCols}
          onExport={(f) => exportToCsv('GVPL_Audit_Trail.csv', audCols.map((c) => c.label), f.map((r) => audCols.map((c) => c.accessor(r))))}
        />
      )}

      <Modal
        open={openAtt}
        onClose={() => !savingAtt && setOpenAtt(false)}
        title="Log Shift Attendance"
        footer={
          <>
            <button type="button" disabled={savingAtt} onClick={() => setOpenAtt(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={savingAtt}
              label="Save Attendance"
              onClick={async () => {
                if (savingAtt) return;
                if (!empName.trim()) {
                  const msg = 'Employee name is required.';
                  setAttError(msg);
                  notify(msg, 'error');
                  return;
                }
                setAttError(null);
                setSavingAtt(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
                    null,
                    {
                      attendanceDate: todayIsoDate(),
                      empCode: empCode.trim() || 'EMP',
                      employeeName: empName.trim(),
                      department: dept.trim() || 'Production',
                      shift,
                      checkInTime: '08:00',
                      checkOutTime: '17:00',
                      overtimeHours: 0,
                      machineName: '',
                      status: attStatus,
                      remark: '',
                    },
                    'Operations',
                    empName.trim()
                  );
                  setOpenAtt(false);
                  setEmpName('');
                } catch (err) {
                  setAttError(err instanceof Error ? err.message : 'Failed to save attendance.');
                } finally {
                  setSavingAtt(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={attError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SearchableSelect
            label="Employee *"
            value={empName}
            options={employees.map((e) => ({
              value: e.name,
              label: `${e.name} (${e.empCode})`,
              meta: `${e.department} • ${e.shift || 'Day Shift'}`,
            }))}
            onChange={(val) => {
              setEmpName(val);
              const found = employees.find((e) => e.name === val);
              if (found) {
                setEmpCode(found.empCode);
                setDept(found.department);
                if (found.shift) setShift(found.shift);
              }
            }}
            allowCustom
            addNewLabel="+ Add Employee in User Master"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'USER_MASTER')}
          />
          <Field label="Employee Code" value={empCode} onChange={setEmpCode} mono />
          <SearchableSelect
            label="Department"
            value={dept}
            options={configMasters.filter((c) => c.masterType === 'DEPARTMENT').map((d) => ({ value: d.name, label: d.name }))}
            onChange={setDept}
            allowCustom
            addNewLabel="+ Add Department"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'DEPARTMENT')}
          />
          <SearchableSelect
            label="Shift"
            value={shift}
            options={['Day Shift', 'Night Shift', 'General', ...configMasters.filter((c) => c.masterType === 'SHIFT').map((s) => s.name)].filter((v, i, a) => a.indexOf(v) === i).map((s) => ({ value: s, label: s }))}
            onChange={setShift}
            allowCustom
            addNewLabel="+ Add Shift"
            onAddNew={() => navigateToMasterCreator('Shift Attendance', 'USER_MASTER', 'SHIFT')}
          />
          <SelectField label="Status" value={attStatus} options={['PRESENT', 'LATE', 'HALF_DAY', 'ABSENT', 'OVERTIME']} onChange={(v) => setAttStatus(v as ShiftAttendanceRecord['status'])} />
        </div>
      </Modal>

      <Modal
        open={openDt}
        onClose={() => !savingDt && setOpenDt(false)}
        title="Log Machine Downtime"
        footer={
          <>
            <button type="button" disabled={savingDt} onClick={() => setOpenDt(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={savingDt}
              label="Save Downtime"
              onClick={async () => {
                if (savingDt) return;
                if (!machineName.trim()) {
                  const msg = 'Machine name is required.';
                  setDtError(msg);
                  notify(msg, 'error');
                  return;
                }
                const logNo = nextFyScopedDocNo(
                  'DT',
                  financialYear,
                  allMachineDowntime.map((d) => d.logNo),
                  3
                );
                setDtError(null);
                setSavingDt(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
                    null,
                    {
                      recordType: 'BREAKDOWN',
                      logNo,
                      logDate: todayIsoDate(),
                      machineName: machineName.trim(),
                      department: 'Machining',
                      category: dtCat,
                      prcNo: '',
                      idleReason: rootCause.trim(),
                      startTime: '09:00',
                      endTime: '09:30',
                      downtimeMinutes: Math.max(0, parseInt(dtMins, 10) || 0),
                      reportedBy: 'Desktop ERP',
                      rootCause: rootCause.trim(),
                      actionTaken: '',
                      status: 'OPEN',
                    },
                    'Maintenance',
                    logNo
                  );
                  setOpenDt(false);
                  setMachineName('');
                  setRootCause('');
                } catch (err) {
                  setDtError(err instanceof Error ? err.message : 'Failed to save downtime log.');
                } finally {
                  setSavingDt(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={dtError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SearchableSelect
            label="Machine Name *"
            value={machineName}
            options={configMasters.filter((c) => c.masterType === 'MACHINE').map((m) => ({
              value: m.name,
              label: m.code ? `${m.name} (${m.code})` : m.name,
              meta: m.subtitle,
            }))}
            onChange={setMachineName}
            allowCustom
            addNewLabel="+ Add Machine in Item Master"
            onAddNew={() => navigateToMasterCreator('Machine Downtime', 'ITEM_MASTER', 'MACHINE')}
          />
          <SelectField label="Category" value={dtCat} options={['MECHANICAL', 'ELECTRICAL', 'TOOLING', 'POWER', 'PREVENTIVE']} onChange={(v) => setDtCat(v as MachineDowntimeRecord['category'])} />
          <Field label="Downtime Minutes" value={dtMins} onChange={setDtMins} type="number" />
          <Field label="Root Cause" value={rootCause} onChange={setRootCause} />
        </div>
      </Modal>
    </div>
  );
};

// ---------------- VALVE ENGINEERING TOOLS ----------------
const ASME_CLASSES: Record<string, { cwpBar: number; shellBar: number; seatBar: number }> = {
  'Class 150': { cwpBar: 19.6, shellBar: 30.0, seatBar: 22.0 },
  'Class 300': { cwpBar: 51.1, shellBar: 77.0, seatBar: 57.0 },
  'Class 600': { cwpBar: 102.1, shellBar: 154.0, seatBar: 113.0 },
  'Class 800': { cwpBar: 136.2, shellBar: 207.0, seatBar: 152.0 },
  'Class 1500': { cwpBar: 255.3, shellBar: 384.0, seatBar: 281.0 },
  'Class 2500': { cwpBar: 425.5, shellBar: 639.0, seatBar: 469.0 },
};

export const EngineeringToolsView: React.FC = () => {
  const [asmeClass, setAsmeClass] = useState('Class 800');
  const [barDiaMm, setBarDiaMm] = useState('50');
  const [barLengthMm, setBarLengthMm] = useState('200');
  const [density, setDensity] = useState('7.93');

  const pressure = ASME_CLASSES[asmeClass] || ASME_CLASSES['Class 800'];
  const barWeightKg = useMemo(() => {
    const d = Number(barDiaMm) || 0;
    const l = Number(barLengthMm) || 0;
    const rho = Number(density) || 7.93;
    const volCm3 = Math.PI * Math.pow(d / 20, 2) * (l / 10);
    return (volCm3 * rho) / 1000;
  }, [barDiaMm, barLengthMm, density]);

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex items-center gap-2">
          <Calculator className="w-4 h-4 text-[var(--gvpl-accent)]" />
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">API 598 Hydrostatic &amp; Pneumatic Pressure Reference</h3>
        </div>
        <SelectField label="ASME B16.34 Pressure Class (A105 / WCB)" value={asmeClass} options={Object.keys(ASME_CLASSES)} onChange={setAsmeClass} />
        <div className="grid grid-cols-3 gap-3 text-center">
          <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
            <div className="text-[11px] text-[var(--gvpl-text-meta)]">CWP Rating</div>
            <div className="text-lg font-bold font-mono text-[var(--gvpl-text)]">{pressure.cwpBar} Bar</div>
          </div>
          <div className="p-3 rounded-lg bg-blue-50 dark:bg-blue-950/50 border border-blue-200 dark:border-blue-800">
            <div className="text-[11px] text-blue-600 dark:text-blue-300">Hydro Shell (1.5x)</div>
            <div className="text-lg font-bold font-mono text-blue-700 dark:text-blue-200">{pressure.shellBar} Bar</div>
          </div>
          <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800">
            <div className="text-[11px] text-emerald-700 dark:text-emerald-300">Hydro Seat (1.1x)</div>
            <div className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-200">{pressure.seatBar} Bar</div>
          </div>
        </div>
        <div className="text-xs text-[var(--gvpl-text-sec)]">
          Pneumatic Seat Air Test (API 598): <span className="font-mono font-bold">5.5 – 7.0 Bar (80–100 PSI)</span>
        </div>
      </div>

      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex items-center gap-2">
          <Wrench className="w-4 h-4 text-[var(--gvpl-accent)]" />
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Round Bar Raw Material Weight Calculator</h3>
        </div>
        <div className="grid grid-cols-3 gap-3">
          <Field label="Diameter (mm)" value={barDiaMm} onChange={setBarDiaMm} type="number" />
          <Field label="Length (mm)" value={barLengthMm} onChange={setBarLengthMm} type="number" />
          <SelectField
            label="Material Density"
            value={density}
            options={['7.85', '7.93', '8.00']}
            onChange={setDensity}
          />
        </div>
        <div className="p-4 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)] flex items-center justify-between">
          <div>
            <div className="text-xs font-medium text-[var(--gvpl-text-sec)]">Estimated Piece Weight</div>
            <div className="text-[11px] text-[var(--gvpl-text-meta)]">7.85 = A105 Carbon Steel • 7.93 = SS 304 • 8.00 = SS 316</div>
          </div>
          <div className="text-2xl font-bold font-mono text-[var(--gvpl-accent)] tabular-nums">
            {barWeightKg.toFixed(3)} kg
          </div>
        </div>
      </div>
    </div>
  );
};

// ---------------- APP SETTINGS & DESKTOP UPDATES ----------------
export const AppSettingsView: React.FC<{ onCheckUpdate: () => void }> = ({ onCheckUpdate }) => {
  const {
    themeMode,
    setThemeMode,
    accentPalette,
    setAccentPalette,
    showSampleAndDefaultLoaders,
    setShowSampleAndDefaultLoaders,
    firebaseConfig,
    user,
    currentMember,
    syncStatus,
    syncErrors,
    pendingSyncCount,
    fromCacheCount,
    lastSyncedAt,
    lastServerSyncAt,
    isPrimaryCloudTarget,
    resetToPrimaryCloudConfig,
    resyncAll,
    clearLocalCacheAndReload,
    configMasters,
    parties,
    items,
    prcOrders,
    allPrcOrders,
    allSalesDocs,
    allFinanceVouchers,
    financialYear,
    isAdmin,
    storeTxns,
    teamMessages,
    members,
    resolvedAiKey,
    setDestination,
    setAutoFixOpen,
    buildWorkspaceBackupJson,
    restoreWorkspaceBackupJson,
    clearWorkspaceForGoLive,
    executeFyCarryForward,
    confirmAction,
    notify,
  } = useErp();

  const [goLiveModalOpen, setGoLiveModalOpen] = useState(false);
  const [goLiveIncludeMasters, setGoLiveIncludeMasters] = useState(false);
  const [goLiveConfirmText, setGoLiveConfirmText] = useState('');
  const [clearingGoLive, setClearingGoLive] = useState(false);
  const [dostPrefs, setDostPrefs] = useState<DostUserPrefs>(() => loadDostPrefs());

  useEffect(() => {
    return subscribeDostPrefs((next) => setDostPrefs(next));
  }, []);

  const fyPreview = useMemo(
    () => computeFyRolloverPreview(financialYear, items, allFinanceVouchers, allPrcOrders, allSalesDocs),
    [financialYear, items, allFinanceVouchers, allPrcOrders, allSalesDocs]
  );

  const liveWebUrl = `https://${GITHUB_OWNER}.github.io/${GITHUB_REPO}/`;
  const syncErrorEntries = Object.entries(syncErrors);

  return (
    <div className="space-y-4">
      <StorageHubSection />
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Appearance &amp; Theme</h3>
        <div className="space-y-2">
          <div className="text-xs font-medium text-[var(--gvpl-text-sec)]">Color Mode</div>
          <div className="flex gap-2">
            {(['LIGHT', 'DARK', 'SYSTEM'] as ThemeMode[]).map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => setThemeMode(m)}
                className={`px-3.5 py-2 text-xs font-semibold rounded-md border ${
                  themeMode === m
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                }`}
              >
                {m}
              </button>
            ))}
          </div>
        </div>
        <div className="space-y-2">
          <div className="text-xs font-medium text-[var(--gvpl-text-sec)]">GVPL Accent Palette</div>
          <div className="grid grid-cols-2 gap-2">
            {(
              [
                ['ROYAL_BLUE', 'GVPL Royal Blue'],
                ['STEEL_TEAL', 'Steel Teal'],
                ['FORGE_INDIGO', 'Forge Indigo'],
                ['AMBER_FORGE', 'Amber Forge'],
              ] as Array<[AccentPalette, string]>
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setAccentPalette(id)}
                className={`px-3 py-2 text-xs font-semibold rounded-md border text-left ${
                  accentPalette === id
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        {/* Sample & Default Loaders Preference */}
        <div className="pt-4 border-t border-[var(--gvpl-border)] flex items-center justify-between gap-3">
          <div>
            <div className="text-xs font-bold text-[var(--gvpl-text)]">Show Sample &amp; Default Data Loaders</div>
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              Show or hide &ldquo;Load GVPL Defaults&rdquo; and &ldquo;Load Sample&rdquo; buttons across Configuration, Masters, Purchase, Store, Production, and Maintenance. Off by default.
            </div>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={showSampleAndDefaultLoaders}
            onClick={() => {
              const next = !showSampleAndDefaultLoaders;
              setShowSampleAndDefaultLoaders(next);
              notify(
                next
                  ? 'Sample & GVPL Default Loaders enabled across modules.'
                  : 'Sample & GVPL Default Loaders hidden across modules.',
                'info'
              );
            }}
            className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors ${
              showSampleAndDefaultLoaders ? 'bg-[var(--gvpl-accent)]' : 'bg-slate-300 dark:bg-slate-700'
            }`}
          >
            <span
              className={`pointer-events-none inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform ${
                showSampleAndDefaultLoaders ? 'translate-x-5' : 'translate-x-0'
              }`}
            />
          </button>
        </div>

        {/* Live Cloud Sync Diagnostics */}
        <div className="pt-4 border-t border-[var(--gvpl-border)] space-y-3">
          <div className="flex items-center justify-between">
            <h4 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
              Live Cloud Sync Diagnostics
            </h4>
            <StatusBadge label={syncStatus === 'LIVE' ? 'ACTIVE' : syncStatus === 'ERROR' ? 'FAIL' : 'PENDING'} />
          </div>
          <div className="grid grid-cols-3 gap-2 text-center text-[11px]">
            {[
              ['Config/Masters', configMasters.length],
              ['Accounts', parties.length],
              ['Items', items.length],
              ['PRCs', prcOrders.length],
              ['Store Txns', storeTxns.length],
              ['Chat Msgs', teamMessages.length],
            ].map(([label, count]) => (
              <div key={String(label)} className="p-2 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] text-[var(--gvpl-text-meta)]">{label}</div>
                <div className="font-mono font-bold text-sm text-[var(--gvpl-text)]">{count}</div>
              </div>
            ))}
          </div>
          <div className="text-[11px] text-[var(--gvpl-text-sec)] flex flex-wrap items-center justify-between gap-2">
            <span>Workspace Members: <strong>{members.length}</strong></span>
            <span>
              Cache Mode:{' '}
              <strong className={fromCacheCount > 0 ? 'text-amber-600 dark:text-amber-400' : 'text-emerald-600 dark:text-emerald-400'}>
                {fromCacheCount > 0 ? `Offline Cache (${fromCacheCount} col)` : 'Server Live'}
              </strong>
            </span>
            <span>Pending Writes: <strong>{pendingSyncCount}</strong></span>
            <span>Last Sync: <span className="font-mono">{lastSyncedAt || 'Connecting...'}</span></span>
          </div>
          {syncErrorEntries.length > 0 && (
            <div className="p-2.5 rounded bg-rose-50 dark:bg-rose-950/60 border border-rose-300 dark:border-rose-800 text-[11px] text-rose-700 dark:text-rose-200 space-y-1">
              {syncErrorEntries.map(([col, err]) => (
                <div key={col} className="truncate">
                  <strong>{col}:</strong> {err}
                </div>
              ))}
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => void resyncAll()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-xs font-semibold hover:opacity-90"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              Force Re-Sync All Collections
            </button>
            <button
              type="button"
              onClick={() => void clearLocalCacheAndReload()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 text-xs font-semibold hover:bg-amber-500/20"
            >
              Clear Local Cache &amp; Reload Server
            </button>
          </div>
        </div>
      </div>

      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
            <Download className="w-4 h-4 text-[var(--gvpl-accent)]" />
            Desktop &amp; Web Updates
          </h3>
          <StatusBadge label={`v${APP_VERSION}`} />
        </div>
        <div className="text-xs space-y-1.5 text-[var(--gvpl-text-sec)]">
          <div>Build Code: <span className="font-mono text-[var(--gvpl-text)]">{APP_BUILD_CODE}</span></div>
          <div>Platform: <span className="font-mono uppercase text-[var(--gvpl-text)]">{detectPlatform()}</span></div>
          <div>
            Release Feed:{' '}
            <span className="font-mono text-[var(--gvpl-text)]">
              {GITHUB_OWNER}/{GITHUB_REPO} ({DESKTOP_RELEASE_TAG})
            </span>
          </div>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={onCheckUpdate}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Check GitHub for Latest .exe / .dmg / .AppImage
          </button>
          <button
            type="button"
            onClick={() => openExternalUrl(liveWebUrl)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <ExternalLink className="w-3.5 h-3.5" />
            Open Live Web ERP
          </button>
        </div>

        <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-2.5 text-xs">
          <div className="font-semibold text-[var(--gvpl-text)] flex items-center gap-1.5">
            <KeyRound className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
            AI Output Language, Shared Key &amp; Auto-Fix Controls
          </div>
          <div className="space-y-1">
            <label htmlFor="app-settings-ai-lang" className="text-[11px] font-medium text-[var(--gvpl-text-sec)]">
              Preferred AI Output Language (GVPL Dost &amp; Copilot)
            </label>
            <select
              id="app-settings-ai-lang"
              value={dostPrefs.language || 'AUTO'}
              onChange={(e) => {
                const language = e.target.value as ScreenCopilotLanguage;
                const next = { ...dostPrefs, language };
                setDostPrefs(next);
                saveDostPrefs(next);
                const opt = AI_LANGUAGE_OPTIONS.find((o) => o.value === language);
                notify(`AI Output Language set to ${opt?.label || language}.`, 'success');
              }}
              className="w-full rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-xs text-[var(--gvpl-text)]"
            >
              {AI_LANGUAGE_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">
            Active AI Key Source: <strong>{resolvedAiKey.source}</strong> • Model: <span className="font-mono">{resolvedAiKey.model}</span>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => setDestination('AI_SETTINGS')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
            >
              <KeyRound className="w-3.5 h-3.5" />
              Open AI Settings &amp; Legacy Flags
            </button>
            <button
              type="button"
              onClick={() => setDestination('AI_ASSISTANT')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
            >
              <Bot className="w-3.5 h-3.5" />
              Open AI Agent
            </button>
            <button
              type="button"
              onClick={() => setAutoFixOpen(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-amber-300 bg-amber-50 text-amber-800 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200 text-xs font-semibold"
            >
              <Wrench className="w-3.5 h-3.5" />
              Run Auto-Fix Scan
            </button>
          </div>
        </div>

        <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-1.5 text-xs">
          <div className="font-semibold text-[var(--gvpl-text)] flex items-center gap-1.5">
            <Shield className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
            Connected Cloud Workspace
          </div>
          <div className="text-[var(--gvpl-text-sec)]">
            Database Parity:{' '}
            <strong className={isPrimaryCloudTarget ? 'text-emerald-600 dark:text-emerald-400' : 'text-amber-600 dark:text-amber-400'}>
              {isPrimaryCloudTarget ? 'MATCHED WITH ANDROID (Primary GVPL)' : 'MISMATCH WARNING (Custom / Different DB)'}
            </strong>
          </div>
          <div className="text-[var(--gvpl-text-sec)] font-mono text-[11px]">
            Project: {firebaseConfig?.projectId || '-'}
          </div>
          <div className="text-[var(--gvpl-text-sec)] font-mono text-[11px] truncate">
            DB: {firebaseConfig?.databaseId || '-'}
          </div>
          <div className="text-[var(--gvpl-text-sec)]">
            Last Server Sync: <strong>{lastServerSyncAt || 'Not yet verified'}</strong>
          </div>
          <div className="text-[var(--gvpl-text-sec)]">
            Signed in as <strong>{user?.email || '-'}</strong> (Role: <strong>{currentMember?.role?.toUpperCase() || 'ACTIVE'}</strong>)
          </div>
          <div className="text-[var(--gvpl-text-sec)]">
            Cache Mode:{' '}
            <strong className={fromCacheCount > 0 ? 'text-amber-600 dark:text-amber-400' : 'text-emerald-600 dark:text-emerald-400'}>
              {fromCacheCount > 0 ? `Offline Cache (${fromCacheCount} collections)` : 'Server Live'}
            </strong>
          </div>
          <div className="flex flex-wrap gap-2 mt-2">
            {!isPrimaryCloudTarget && (
              <button
                type="button"
                onClick={() => void resetToPrimaryCloudConfig()}
                className="px-3 py-1.5 rounded bg-amber-600 hover:bg-amber-700 text-white text-xs font-semibold"
              >
                Switch to Primary GVPL Cloud
              </button>
            )}
            <button
              type="button"
              onClick={() => void clearLocalCacheAndReload()}
              className="px-3 py-1.5 rounded border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 text-xs font-medium"
            >
              Clear Local Cache &amp; Reload Server
            </button>
            <button
              type="button"
              onClick={() => {
                void (async () => {
                  const ok = await confirmAction({
                    title: 'Reset Local Firebase Config?',
                    message: 'Clear locally saved Firebase Web Config and reopen setup?',
                    confirmLabel: 'Yes, Reset',
                    cancelLabel: 'No, Cancel',
                    tone: 'danger',
                  });
                  if (ok) {
                    clearStoredFirebaseConfig();
                    window.location.reload();
                  }
                })();
              }}
              className="px-3 py-1.5 rounded border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-medium"
            >
              Reset Local Firebase Config
            </button>
          </div>
        </div>
      </div>

      {/* FULL WORKSPACE JSON BACKUP & RESTORE + FINANCIAL YEAR ROLLOVER */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-3 lg:col-span-2">
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Full Workspace JSON Backup &amp; Restore</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Download a complete JSON snapshot of all 27 Firestore ERP collections or restore a snapshot (Admin only).
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => {
                  const json = buildWorkspaceBackupJson();
                  downloadTextFile(`GVPL_Backup_FY${financialYear}_${todayIsoDate()}.json`, json, 'application/json');
                  notify('Downloaded complete GVPL workspace JSON backup.', 'success');
                }}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
              >
                <Download className="w-3.5 h-3.5" />
                Download Workspace Backup JSON
              </button>
              {isAdmin && (
                <label className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-amber-400 text-amber-700 dark:text-amber-300 bg-amber-50 dark:bg-amber-950/40 text-xs font-semibold cursor-pointer">
                  Restore JSON Backup (Admin)
                  <input
                    type="file"
                    accept=".json,application/json"
                    className="hidden"
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      e.target.value = '';
                      if (!file) return;
                      const reader = new FileReader();
                      reader.onload = () => {
                        const text = typeof reader.result === 'string' ? reader.result : '';
                        if (!text) return;
                        void (async () => {
                          const ok = await confirmAction({
                            title: 'Restore Cloud Backup?',
                            message: `Restore cloud workspace from "${file.name}"? This will upsert records across Firestore collections.`,
                            confirmLabel: 'Yes, Restore',
                            cancelLabel: 'No, Cancel',
                            tone: 'warning',
                          });
                          if (ok) void restoreWorkspaceBackupJson(text);
                        })();
                      };
                      reader.readAsText(file);
                    }}
                  />
                </label>
              )}
              {isAdmin && (
                <button
                  type="button"
                  onClick={() => {
                    setGoLiveIncludeMasters(false);
                    setGoLiveConfirmText('');
                    setGoLiveModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md border border-rose-400 text-rose-700 dark:text-rose-300 bg-rose-50 dark:bg-rose-950/40 text-xs font-semibold hover:opacity-95"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                  Company Go-Live: Clear Test &amp; Completed Data (Admin)
                </button>
              )}
            </div>
          </div>

          <div className="p-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Financial Year Closing &amp; Rollover</h3>
                <p className="text-xs text-[var(--gvpl-text-sec)]">
                  Carry forward stock valuation &amp; open balances to FY {fyPreview.nextFy}.
                </p>
              </div>
              <StatusBadge label={`FY ${fyPreview.currentFy}`} />
            </div>
            <div className="grid grid-cols-2 gap-2 text-xs font-mono">
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] text-[var(--gvpl-text-sec)]">Stock ({fyPreview.stockItemCount} items)</div>
                <div className="font-bold">INR {fmtInr(fyPreview.totalClosingStockValue)}</div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] text-[var(--gvpl-text-sec)]">Open WIP / SOs</div>
                <div className="font-bold">{fyPreview.openPrcCount} PRCs • {fyPreview.openSalesOrderCount} SOs</div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] text-[var(--gvpl-text-sec)]">Receivables ({fyPreview.receivablePartyCount})</div>
                <div className="font-bold text-emerald-600">INR {fmtInr(fyPreview.totalReceivableCarryForward)}</div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] text-[var(--gvpl-text-sec)]">Payables ({fyPreview.payablePartyCount})</div>
                <div className="font-bold text-amber-600">INR {fmtInr(fyPreview.totalPayableCarryForward)}</div>
              </div>
            </div>
            {isAdmin && (
              <button
                type="button"
                onClick={() => {
                  void (async () => {
                    const ok = await confirmAction({
                      title: 'Execute Financial Year Rollover?',
                      message: `Roll over from FY ${fyPreview.currentFy} to FY ${fyPreview.nextFy}?\nClosing stock INR ${fmtInr(fyPreview.totalClosingStockValue)} & open balances will carry forward.`,
                      confirmLabel: 'Yes, Roll Over FY',
                      cancelLabel: 'No, Cancel',
                      tone: 'warning',
                    });
                    if (ok) void executeFyCarryForward(fyPreview.nextFy);
                  })();
                }}
                className="w-full px-3.5 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold hover:opacity-95"
              >
                Roll Over FY {fyPreview.currentFy} → FY {fyPreview.nextFy} (Admin)
              </button>
            )}
          </div>
        </div>
      </div>
    </div>

      <Modal
        open={goLiveModalOpen}
        onClose={() => {
          if (!clearingGoLive) setGoLiveModalOpen(false);
        }}
        title="Company Go-Live: Clear Test & Completed Data"
        maxWidthClass="max-w-lg"
      >
        <div className="space-y-4">
          <p className="text-xs text-[var(--gvpl-text-sec)] leading-relaxed">
            This clears all test &amp; completed entries across Sales, Purchase, Store, Production, Quality, IBR, HR &amp; Finance,
            resets Item stock counters to <strong>0</strong>, and automatically hides sample loaders so your company can start live operations cleanly.
            Your <strong>Company Info &amp; Staff Logins</strong> remain 100% safe.
          </p>
          <div className="p-2.5 rounded border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 text-[11px] text-amber-800 dark:text-amber-200">
            Tip: Download a Workspace Backup JSON first if you want an archive copy of your test entries.
          </div>
          <label className="flex items-start gap-2.5 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] cursor-pointer text-xs text-[var(--gvpl-text)]">
            <input
              type="checkbox"
              checked={goLiveIncludeMasters}
              onChange={(e) => setGoLiveIncludeMasters(e.target.checked)}
              className="mt-0.5"
            />
            <span>
              <strong>Also delete Items, Parties, Employees &amp; Config Masters</strong> (Full Reset — leave unchecked to keep your real Item &amp; Party Masters)
            </span>
          </label>
          <Field
            label="Type CLEAR to confirm"
            value={goLiveConfirmText}
            onChange={setGoLiveConfirmText}
            placeholder="CLEAR"
          />
          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              disabled={clearingGoLive}
              onClick={() => setGoLiveModalOpen(false)}
              className="px-3.5 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={clearingGoLive || goLiveConfirmText.trim().toUpperCase() !== 'CLEAR'}
              onClick={() => {
                setClearingGoLive(true);
                void clearWorkspaceForGoLive(goLiveIncludeMasters).finally(() => {
                  setClearingGoLive(false);
                  setGoLiveModalOpen(false);
                });
              }}
              className="px-4 py-2 rounded-md bg-rose-600 text-white text-xs font-bold disabled:opacity-40"
            >
              {clearingGoLive ? 'Clearing Cloud Data...' : 'Clear Data for Go-Live'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
