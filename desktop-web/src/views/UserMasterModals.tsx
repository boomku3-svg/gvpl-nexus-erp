import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Clock, Copy, Link2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import {
  countGrantedPermissions,
  TOTAL_GENERAL_PAGES,
  TOTAL_REPORT_PAGES,
} from '../data/userMasterCatalog';
import {
  evaluateSyncDrift,
  findLinkedMember,
  hasMeaningfulPermissions,
  nextEmpCode,
  nextHrConfigCode,
  validateAndNormalizeEmployee,
  validateHrConfigMaster,
  validateShiftWindow,
} from '../lib/userValidation';
import { todayIsoDate } from '../lib/csv';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type EmployeeRecord,
  type WorkspaceMember,
} from '../types/erp';

export interface PermissionSubject {
  key: string;
  label: string;
  subtitle: string;
  employee: EmployeeRecord | null;
  member: WorkspaceMember | null;
  permissions: Record<string, string>;
}

// ===== 1. ADD / EDIT EMPLOYEE MODAL =====
export const EmployeeFormModal: React.FC<{
  open: boolean;
  editing: EmployeeRecord | null;
  onClose: () => void;
}> = ({ open, editing, onClose }) => {
  const { employees, configMasters, members, saveRecord, navigateToMasterCreator, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [empCode, setEmpCode] = useState('');
  const [name, setName] = useState('');
  const [category, setCategory] = useState('');
  const [department, setDepartment] = useState('');
  const [designation, setDesignation] = useState('');
  const [phone, setPhone] = useState('');
  const [emergencyContact, setEmergencyContact] = useState('');
  const [email, setEmail] = useState('');
  const [joiningDate, setJoiningDate] = useState('');
  const [gender, setGender] = useState('Male');
  const [shift, setShift] = useState('');
  const [address, setAddress] = useState('');
  const [linkedUid, setLinkedUid] = useState('');
  const [role, setRole] = useState('staff');
  const [active, setActive] = useState(true);
  const [pendingSyncChoice, setPendingSyncChoice] = useState<{
    normalized: ReturnType<typeof validateAndNormalizeEmployee>['normalized'];
    matchedMember: WorkspaceMember;
    driftSummary: string;
  } | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const initSessionRef = useRef<string | null>(null);
  const baselineRef = useRef<string | null>(null);
  const empSessionKey = open ? `employee:${editing?.id || 'new'}` : '';

  const categoryOptions = useMemo(() => {
    const names = configMasters.filter((c) => c.masterType === 'USER_CATEGORY').map((c) => c.name);
    const list = names.length ? names : ['Office Staff', 'Worker', 'Quality Inspector'];
    if (category && !list.includes(category)) list.unshift(category);
    return list.map((v) => ({ value: v, label: v }));
  }, [configMasters, category]);

  const departmentOptions = useMemo(() => {
    const names = configMasters.filter((c) => c.masterType === 'DEPARTMENT').map((c) => c.name);
    const list = names.length ? names : ['Administration', 'Production', 'Quality Control', 'Store', 'Purchase', 'Sales'];
    if (department && !list.includes(department)) list.unshift(department);
    return list.map((v) => ({ value: v, label: v }));
  }, [configMasters, department]);

  const designationOptions = useMemo(() => {
    const names = configMasters.filter((c) => c.masterType === 'DESIGNATION').map((c) => c.name);
    const list = names.length
      ? names
      : ['Managing Director', 'Production Supervisor', 'QC Manager', 'Sales Executive', 'Purchase Executive', 'Operator'];
    if (designation && !list.includes(designation)) list.unshift(designation);
    return list.map((v) => ({ value: v, label: v }));
  }, [configMasters, designation]);

  const shiftOptions = useMemo(() => {
    const names = configMasters.filter((c) => c.masterType === 'SHIFT').map((c) => c.name);
    const list = names.length ? names : ['Day Shift', 'Night Shift'];
    if (shift && !list.includes(shift)) list.unshift(shift);
    return list.map((v) => ({ value: v, label: v }));
  }, [configMasters, shift]);

  const memberOptions = useMemo(
    () =>
      members.map((m) => ({
        value: m.uid,
        label: m.displayName,
        sublabel: m.email,
        badge: m.role.toUpperCase(),
      })),
    [members]
  );

  const resetCleanEmpForm = useCallback(() => {
    const init = {
      empCode: editing?.empCode || nextEmpCode(employees.map((e) => e.empCode)),
      name: editing?.name || '',
      category: editing?.category || '',
      department: editing?.department || '',
      designation: editing?.designation || '',
      phone: editing?.phone || '',
      emergencyContact: editing?.emergencyContact || '',
      email: editing?.email || '',
      joiningDate: editing?.joiningDate || todayIsoDate(),
      gender: editing?.gender || 'Male',
      shift: editing?.shift || '',
      address: editing?.address || '',
      linkedUid: editing?.linkedUid || '',
      role: editing?.role || 'staff',
      active: editing?.active !== false,
    };
    setEmpCode(init.empCode);
    setName(init.name);
    setCategory(init.category);
    setDepartment(init.department);
    setDesignation(init.designation);
    setPhone(init.phone);
    setEmergencyContact(init.emergencyContact);
    setEmail(init.email);
    setJoiningDate(init.joiningDate);
    setGender(init.gender);
    setShift(init.shift);
    setAddress(init.address);
    setLinkedUid(init.linkedUid);
    setRole(init.role);
    setActive(init.active);
    setPendingSyncChoice(null);
    setDraftRestoredAt(null);
    baselineRef.current = JSON.stringify(init);
  }, [editing, employees]);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === empSessionKey) return;
    initSessionRef.current = empSessionKey;
    setError(null);
    resetCleanEmpForm();
    const stored = loadLocalDraft<Record<string, unknown>>(empSessionKey);
    if (stored?.data) {
      const d = stored.data;
      if (typeof d.empCode === 'string') setEmpCode(d.empCode);
      if (typeof d.name === 'string') setName(d.name);
      if (typeof d.category === 'string') setCategory(d.category);
      if (typeof d.department === 'string') setDepartment(d.department);
      if (typeof d.designation === 'string') setDesignation(d.designation);
      if (typeof d.phone === 'string') setPhone(d.phone);
      if (typeof d.emergencyContact === 'string') setEmergencyContact(d.emergencyContact);
      if (typeof d.email === 'string') setEmail(d.email);
      if (typeof d.joiningDate === 'string') setJoiningDate(d.joiningDate);
      if (typeof d.gender === 'string') setGender(d.gender);
      if (typeof d.shift === 'string') setShift(d.shift);
      if (typeof d.address === 'string') setAddress(d.address);
      if (typeof d.linkedUid === 'string') setLinkedUid(d.linkedUid);
      if (typeof d.role === 'string') setRole(d.role);
      if (typeof d.active === 'boolean') setActive(d.active);
      setDraftRestoredAt(stored.updatedAt);
    }
  }, [open, empSessionKey, resetCleanEmpForm]);

  const empSnapshot = useMemo(
    () => ({
      empCode, name, category, department, designation, phone,
      emergencyContact, email, joiningDate, gender, shift, address, linkedUid, role, active,
    }),
    [
      empCode, name, category, department, designation, phone,
      emergencyContact, email, joiningDate, gender, shift, address, linkedUid, role, active,
    ]
  );

  const liveCheck = useMemo(
    () =>
      validateAndNormalizeEmployee({
        raw: {
          empCode,
          name,
          category,
          department,
          designation,
          shift,
          phone,
          emergencyContact,
          email,
          joiningDate,
          gender,
          address,
          active,
          linkedUid,
          role,
          permissions: editing?.permissions || {},
        },
        editingId: editing?.id || null,
        existingEmployees: employees,
        members,
      }),
    [empCode, name, category, department, designation, shift, phone, emergencyContact, email, joiningDate, gender, address, active, linkedUid, role, editing, employees, members]
  );

  useDraftAutoSave({
    open,
    draftKey: empSessionKey,
    sessionKey: empSessionKey,
    snapshot: empSnapshot,
    baselineRef,
  });

  const commitEmployee = async (
    payload: ReturnType<typeof validateAndNormalizeEmployee>['normalized'],
    skipMemberSync: boolean
  ) => {
    setError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.EMPLOYEES,
        editing?.id || null,
        payload,
        'User Master',
        `${payload.empCode} - ${payload.name}`,
        { skipMemberSync }
      );
      clearLocalDraft(empSessionKey);
      setPendingSyncChoice(null);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save employee.';
      setError(msg);
      notify(msg, 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleSave = async () => {
    if (saving) return;
    if (!liveCheck.isValid) {
      setError(liveCheck.hardErrors[0]);
      return;
    }
    const matchedMember = findLinkedMember(liveCheck.normalized, members);
    if (matchedMember) {
      const drift = evaluateSyncDrift({
        emp: editing || ({
          ...liveCheck.normalized,
          id: '',
          memberUids: [],
          createdBy: '',
        } as EmployeeRecord),
        member: matchedMember,
        overrideEmpRole: liveCheck.normalized.role,
        overrideEmpActive: liveCheck.normalized.active,
        overrideEmpPerms: liveCheck.normalized.permissions,
      });
      if (drift.hasDrift) {
        setPendingSyncChoice({
          normalized: liveCheck.normalized,
          matchedMember,
          driftSummary: drift.summary,
        });
        return;
      }
    }
    await commitEmployee(liveCheck.normalized, false);
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={editing ? 'Update Employee' : 'Add Employee'}
      subtitle="Ghanshyam Valves Pvt. Ltd. — Employee Directory & Cloud Access Profile"
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs font-medium rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Close
          </button>
          <SaveActionButton saving={saving} label="Save" onClick={() => void handleSave()} />
        </>
      }
    >
      <DraftRestoredBanner
        restoredAt={draftRestoredAt}
        onDiscard={() => {
          clearLocalDraft(empSessionKey);
          resetCleanEmpForm();
        }}
      />
      <InlineFormError message={error || (!liveCheck.isValid ? liveCheck.hardErrors[0] : null)} />
      {liveCheck.softWarnings.length > 0 && (
        <div className="mb-2 px-3 py-2 rounded-md border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 text-[11px] text-amber-800 dark:text-amber-200">
          <strong>Warnings:</strong> {liveCheck.softWarnings.join(' • ')}
        </div>
      )}
      {pendingSyncChoice && (
        <div className="mb-2 p-3 rounded-lg border border-amber-400 bg-amber-50 dark:bg-amber-950/40 space-y-2 text-xs text-amber-900 dark:text-amber-100">
          <div className="font-bold">
            Overwrite Warning: Linked Google Account ({pendingSyncChoice.matchedMember.email}) differs
          </div>
          <div className="text-[11px]">{pendingSyncChoice.driftSummary}</div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={() => void commitEmployee(pendingSyncChoice.normalized, false)}
              className="px-3 py-1 rounded bg-amber-600 text-white font-semibold"
            >
              Sync to Cloud
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => void commitEmployee(pendingSyncChoice.normalized, true)}
              className="px-3 py-1 rounded border border-amber-500 text-amber-800 dark:text-amber-200 font-semibold"
            >
              Keep Cloud Rules
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => setPendingSyncChoice(null)}
              className="px-3 py-1 rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text)]"
            >
              Cancel
            </button>
          </div>
        </div>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
        <Field label="Emp. Code *" value={empCode} onChange={setEmpCode} placeholder="e.g. EMP-001" mono />
        <div className="sm:col-span-2">
          <Field label="Employee Name *" value={name} onChange={setName} placeholder="Full Name" />
        </div>

        <SearchableSelect
          label="Emp Category"
          value={category}
          options={categoryOptions}
          onChange={setCategory}
          placeholder="Select Emp Category..."
          allowCustom
          addNewLabel="+ Add User Category"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Employee Form', 'USER_MASTER', 'USER_CATEGORY');
          }}
        />
        <SearchableSelect
          label="Department *"
          value={department}
          options={departmentOptions}
          onChange={setDepartment}
          placeholder="Select Department..."
          allowCustom
          addNewLabel="+ Add Department"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Employee Form', 'USER_MASTER', 'DEPARTMENT');
          }}
        />
        <SearchableSelect
          label="Designation *"
          value={designation}
          options={designationOptions}
          onChange={setDesignation}
          placeholder="Select Designation..."
          allowCustom
          addNewLabel="+ Add Designation"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Employee Form', 'USER_MASTER', 'DESIGNATION');
          }}
        />

        <Field label="Phone No. (Login ID) *" value={phone} onChange={setPhone} placeholder="10-digit mobile" mono />
        <Field label="Emergency Contact" value={emergencyContact} onChange={setEmergencyContact} placeholder="Alternate contact" mono />
        <Field label="Email ID" value={email} onChange={setEmail} placeholder="name@gevalves.in" type="email" />

        <Field label="Emp Joining Date" value={joiningDate} onChange={setJoiningDate} type="date" />
        <SelectField label="Gender" value={gender} options={['Male', 'Female', 'Other']} onChange={setGender} />
        <SearchableSelect
          label="Shift"
          value={shift}
          options={shiftOptions}
          onChange={setShift}
          placeholder="Select Shift..."
          allowCustom
          addNewLabel="+ Add Shift"
          onAddNew={() => {
            onClose();
            navigateToMasterCreator('Employee Form', 'USER_MASTER', 'SHIFT');
          }}
        />

        <div className="sm:col-span-2 lg:col-span-3">
          <TextAreaField label="Address" value={address} onChange={setAddress} placeholder="Residential / Plant Address" rows={2} />
        </div>
      </div>

      <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2.5">
        <div className="flex items-center gap-1.5 text-xs font-bold text-[var(--gvpl-text)]">
          <Link2 className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
          Google Sign-In Cloud Sync (Optional)
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div className="sm:col-span-2">
            <SearchableSelect
              label="Link to Google Sign-In Member"
              value={linkedUid}
              options={memberOptions}
              onChange={(uid) => {
                setLinkedUid(uid);
                const m = members.find((x) => x.uid === uid);
                if (m && !email.trim()) setEmail(m.email);
                if (m && m.role !== 'pending') setRole(m.role);
              }}
              placeholder="Not linked (optional)"
              searchPlaceholder="Search Google account name or email..."
            />
          </div>
          <SelectField
            label="Default Cloud Role"
            value={role}
            options={['staff', 'operator', 'qc', 'manager', 'viewer', 'admin'].map((r) => ({
              value: r,
              label: r.toUpperCase(),
            }))}
            onChange={setRole}
          />
        </div>
        <label className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer select-none">
          <input
            type="checkbox"
            checked={active}
            onChange={(e) => setActive(e.target.checked)}
            className="w-4 h-4 rounded accent-[var(--gvpl-accent)]"
          />
          Employee Active
        </label>
      </div>
    </Modal>
  );
};

// ===== 2. ADD / EDIT HR CONFIG MASTER MODAL (USER_CATEGORY, DEPARTMENT, DESIGNATION, SHIFT) =====
export const HrConfigMasterModal: React.FC<{
  open: boolean;
  masterType: 'USER_CATEGORY' | 'DEPARTMENT' | 'DESIGNATION' | 'SHIFT';
  editing: ConfigMasterRecord | null;
  onClose: () => void;
}> = ({ open, masterType, editing, onClose }) => {
  const { configMasters, saveRecord, notify } = useErp();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [name, setName] = useState('');
  const [overTime, setOverTime] = useState('No');
  const [remark, setRemark] = useState('');
  const [startTime, setStartTime] = useState('08:00');
  const [endTime, setEndTime] = useState('20:00');
  const [lunchStart, setLunchStart] = useState('13:00');
  const [lunchEnd, setLunchEnd] = useState('14:00');

  const initHrSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initHrSessionRef.current = null;
      return;
    }
    const sessionKey = `${masterType}:${editing?.id || 'new'}`;
    if (initHrSessionRef.current === sessionKey) return;
    initHrSessionRef.current = sessionKey;
    setError(null);
    setName(editing?.name || '');
    setOverTime(editing?.flagA ? 'Yes' : 'No');
    setRemark(editing?.details || '');
    setStartTime(editing?.entryType || '08:00');
    setEndTime(editing?.calcType || '20:00');
    setLunchStart(editing?.calcOn || '13:00');
    setLunchEnd(editing?.amountEffect || '14:00');
  }, [open, editing, masterType]);

  const shiftCheck = useMemo(
    () => validateShiftWindow(startTime, endTime, lunchStart, lunchEnd),
    [startTime, endTime, lunchStart, lunchEnd]
  );
  const shiftMetrics = shiftCheck.metrics;

  const titleLabel =
    masterType === 'USER_CATEGORY'
      ? 'User Category'
      : masterType === 'DEPARTMENT'
      ? 'Department'
      : masterType === 'DESIGNATION'
      ? 'Designation'
      : 'Shift';

  const sameTypeCodes = useMemo(
    () => configMasters.filter((c) => c.masterType === masterType).map((c) => c.code),
    [configMasters, masterType]
  );

  const hrValidation = useMemo(
    () =>
      validateHrConfigMaster({
        raw: {
          masterType,
          code: editing?.code || nextHrConfigCode(masterType, sameTypeCodes),
          name,
          subtitle: masterType === 'SHIFT' ? shiftMetrics.shiftHourText : '',
          category: '',
          status: 'ACTIVE',
          numericA: masterType === 'SHIFT' ? shiftMetrics.shiftMinutes : 0,
          numericB: masterType === 'SHIFT' ? shiftMetrics.lunchMinutes : 0,
          numericC: masterType === 'SHIFT' ? shiftMetrics.productionMinutes : 0,
          flagA: masterType === 'USER_CATEGORY' ? overTime === 'Yes' : false,
          flagB: false,
          colorCode: '',
          refCode: masterType === 'SHIFT' ? shiftMetrics.productionTimeText : '',
          details: remark,
          entryType: masterType === 'SHIFT' ? startTime : '',
          calcType: masterType === 'SHIFT' ? endTime : '',
          calcOn: masterType === 'SHIFT' ? lunchStart : '',
          amountEffect: masterType === 'SHIFT' ? lunchEnd : '',
          position: '',
          ledgerName: masterType === 'SHIFT' ? shiftMetrics.lunchTimeText : '',
          parentGroup: '',
          nature: '',
          effectIn: '',
          taxNames: '',
          expenseNames: '',
          symbol: '',
        },
        editingId: editing?.id || null,
        existingConfigs: configMasters,
        lunchStart,
        lunchEnd,
      }),
    [masterType, editing, sameTypeCodes, name, overTime, remark, startTime, endTime, lunchStart, lunchEnd, shiftMetrics, configMasters]
  );

  const handleSave = async () => {
    if (saving) return;
    if (!hrValidation.isValid) {
      setError(hrValidation.hardErrors[0]);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        hrValidation.normalized,
        titleLabel,
        hrValidation.normalized.name
      );
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : `Failed to save ${titleLabel}.`;
      setError(msg);
      notify(msg, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Edit' : 'Add'} ${titleLabel}`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs font-medium rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Close
          </button>
          <SaveActionButton saving={saving} label="Save" onClick={() => void handleSave()} />
        </>
      }
    >
      <InlineFormError message={error || (!hrValidation.isValid ? hrValidation.hardErrors[0] : null)} />
      {hrValidation.softWarnings.length > 0 && (
        <div className="mb-2 px-3 py-2 rounded-md border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 text-[11px] text-amber-800 dark:text-amber-200">
          <strong>Warnings:</strong> {hrValidation.softWarnings.join(' • ')}
        </div>
      )}

      {masterType === 'USER_CATEGORY' && (
        <div className="space-y-3">
          <Field label="Category Name *" value={name} onChange={setName} placeholder="e.g. Office Staff, Worker" />
          <SelectField label="Over Time" value={overTime} options={['No', 'Yes']} onChange={setOverTime} />
        </div>
      )}

      {(masterType === 'DEPARTMENT' || masterType === 'DESIGNATION') && (
        <div className="space-y-3">
          <Field
            label={`${titleLabel} Name *`}
            value={name}
            onChange={setName}
            placeholder={masterType === 'DEPARTMENT' ? 'e.g. Administration, Production' : 'e.g. QC Manager, Operator'}
          />
          <TextAreaField label="Remark" value={remark} onChange={setRemark} placeholder="Optional notes or scope" rows={2} />
        </div>
      )}

      {masterType === 'SHIFT' && (
        <div className="space-y-3.5">
          <Field label="Shift Name *" value={name} onChange={setName} placeholder="e.g. Day Shift, Night Shift" />
          <div className="grid grid-cols-2 gap-3">
            <Field label="Shift Start Time *" value={startTime} onChange={setStartTime} type="time" mono />
            <Field label="Shift End Time *" value={endTime} onChange={setEndTime} type="time" mono />
            <Field label="Lunch Start Time *" value={lunchStart} onChange={setLunchStart} type="time" mono />
            <Field label="Lunch End Time *" value={lunchEnd} onChange={setLunchEnd} type="time" mono />
          </div>

          <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
            <div className="flex items-center gap-1.5 text-xs font-semibold text-[var(--gvpl-text)]">
              <Clock className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
              Auto-Calculated Shift Durations (24-Hour Accurate)
            </div>
            <div className="grid grid-cols-3 gap-2 text-center">
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] uppercase text-[var(--gvpl-text-meta)]">Shift Hour</div>
                <div className="font-mono text-sm font-bold text-[var(--gvpl-text)]">{shiftMetrics.shiftHourText}</div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] uppercase text-[var(--gvpl-text-meta)]">Lunch Time</div>
                <div className="font-mono text-sm font-bold text-amber-600 dark:text-amber-400">{shiftMetrics.lunchTimeText}</div>
              </div>
              <div className="p-2 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)]">
                <div className="text-[10px] uppercase text-[var(--gvpl-text-meta)]">Production Time</div>
                <div className="font-mono text-sm font-bold text-emerald-600 dark:text-emerald-400">{shiftMetrics.productionTimeText}</div>
              </div>
            </div>
            {!shiftCheck.isValid && shiftCheck.hardError && (
              <div className="text-[11px] text-rose-600 dark:text-rose-400">{shiftCheck.hardError}</div>
            )}
          </div>
        </div>
      )}
    </Modal>
  );
};

// ===== 3. COPY PERMISSION MODAL =====
export const CopyPermissionModal: React.FC<{
  open: boolean;
  subjects: PermissionSubject[];
  defaultFromKey?: string;
  onClose: () => void;
  onCopied: (targetKey: string) => void;
}> = ({ open, subjects, defaultFromKey, onClose, onCopied }) => {
  const { saveUserPermissions } = useErp();
  const [fromKey, setFromKey] = useState('');
  const [toKey, setToKey] = useState('');
  const [confirmOverwrite, setConfirmOverwrite] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const initCopySessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initCopySessionRef.current = null;
      return;
    }
    const sessionKey = defaultFromKey || 'open';
    if (initCopySessionRef.current === sessionKey) return;
    initCopySessionRef.current = sessionKey;
    setError(null);
    setFromKey(defaultFromKey || subjects[0]?.key || '');
    setToKey('');
    setConfirmOverwrite(false);
  }, [open, defaultFromKey, subjects]);

  const fromSubject = subjects.find((s) => s.key === fromKey) || null;
  const toSubject = subjects.find((s) => s.key === toKey) || null;
  const fromCounts = countGrantedPermissions(fromSubject?.permissions);
  const toCounts = countGrantedPermissions(toSubject?.permissions);
  const targetHasExisting = Boolean(toSubject && hasMeaningfulPermissions(toSubject.permissions));

  const options = subjects.map((s) => ({ value: s.key, label: s.label, sublabel: s.subtitle }));

  const handleCopy = async () => {
    if (saving) return;
    if (!fromSubject || !toSubject) {
      setError('Select both From User and To User.');
      return;
    }
    if (fromSubject.key === toSubject.key) {
      setError('From User and To User must be different.');
      return;
    }
    if (targetHasExisting && !confirmOverwrite) {
      setError(`Confirm overwriting ${toSubject.label}'s existing permissions first.`);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      await saveUserPermissions(
        { employee: toSubject.employee, member: toSubject.member },
        { ...(fromSubject.permissions || {}) }
      );
      onCopied(toSubject.key);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to copy permissions.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title="Copy Permission"
      subtitle={`Clone General (${TOTAL_GENERAL_PAGES} pages) and Report (${TOTAL_REPORT_PAGES} reports) permissions to another user`}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs font-medium rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Close
          </button>
          <SaveActionButton
            saving={saving}
            label={targetHasExisting ? 'Confirm Overwrite' : 'Copy & Save'}
            onClick={() => void handleCopy()}
          />
        </>
      }
    >
      <InlineFormError message={error} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <SearchableSelect label="From User *" value={fromKey} options={options} onChange={setFromKey} placeholder="Search source user..." />
        <SearchableSelect
          label="To User *"
          value={toKey}
          options={options}
          onChange={(val) => {
            setToKey(val);
            setConfirmOverwrite(false);
          }}
          placeholder="Search target user..."
        />
      </div>

      {fromSubject && (
        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] flex items-center gap-2.5 text-xs text-[var(--gvpl-text-sec)]">
          <Copy className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0" />
          <span>
            Source <strong>{fromSubject.label}</strong> has{' '}
            <strong>{fromCounts.general}</strong> General page permissions and{' '}
            <strong>{fromCounts.reports}</strong> Report permissions configured.
          </span>
        </div>
      )}
      {targetHasExisting && toSubject && (
        <div className="p-3 rounded-lg border border-amber-400 bg-amber-50 dark:bg-amber-950/40 space-y-2 text-xs text-amber-900 dark:text-amber-100">
          <div>
            <strong>Overwrite Warning:</strong> {toSubject.label} already has{' '}
            <strong>{toCounts.general}P / {toCounts.reports}R</strong> configured. Copying will replace them.
          </div>
          <label className="inline-flex items-center gap-2 font-semibold cursor-pointer">
            <input
              type="checkbox"
              checked={confirmOverwrite}
              onChange={(e) => setConfirmOverwrite(e.target.checked)}
              className="w-4 h-4 rounded accent-amber-600"
            />
            Yes, overwrite {toSubject.label}&apos;s existing permissions
          </label>
        </div>
      )}
    </Modal>
  );
};
