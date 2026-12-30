import React, { useMemo, useState } from 'react';
import {
  CheckCircle2,
  Database,
  Edit2,
  Globe,
  KeyRound,
  Monitor,
  Shield,
  ShieldAlert,
  Smartphone,
  Trash2,
  UserCheck,
  Users,
  UserX,
  XCircle,
} from 'lucide-react';
import { formatPlatformBadgeLabel } from '../lib/presenceEngine';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, DataGrid, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv } from '../lib/csv';
import {
  FIRESTORE_COLLECTIONS,
  USER_MASTER_SECTIONS,
  type ConfigMasterRecord,
  type EmployeeRecord,
  type UserMasterSection,
  type WorkspaceMember,
} from '../types/erp';
import { EmployeeFormModal, HrConfigMasterModal } from './UserMasterModals';
import { UserPermissionMatrix } from './UserPermissionMatrix';
import {
  authenticUserMasterDefaults,
  effectiveAccessMode,
} from '../data/userMasterCatalog';
import {
  deterministicHrDefaultId,
  evaluateSyncDrift,
  findLinkedEmployee,
  findLinkedMember,
} from '../lib/userValidation';
import { resolveStepUpDecision } from '../lib/enterpriseSecurityGuards';

export const UserMasterView: React.FC = () => {
  const {
    user,
    employees,
    members,
    onlineUsers,
    configMasters,
    isAdmin,
    userSubSection,
    setUserSubSection,
    setPermissionTargetKey,
    saveRecord,
    deleteRecord,
    approveOrUpdateMember,
    isProtectedOwnerMember,
    seedUserMasterDefaults,
    showSampleAndDefaultLoaders,
    resyncAll,
    webAppSettings,
    verifyPinOrRun,
    reauthenticateCurrentUser,
    notify,
  } = useErp();

  const [activeFilter, setActiveFilter] = useState<'ACTIVE' | 'INACTIVE'>('ACTIVE');
  const [linkFilter, setLinkFilter] = useState<'ALL' | 'LINKED' | 'UNLINKED' | 'DRIFT'>('ALL');
  const [showCloudPanel, setShowCloudPanel] = useState(false);
  const [empModalOpen, setEmpModalOpen] = useState(false);
  const [editingEmp, setEditingEmp] = useState<EmployeeRecord | null>(null);
  const [adminConfirm, setAdminConfirm] = useState<{ member: WorkspaceMember; makeAdmin: boolean } | null>(null);
  const [memberSyncConfirm, setMemberSyncConfirm] = useState<{
    member: WorkspaceMember;
    nextRole: WorkspaceMember['role'];
    nextActive: boolean;
    linkedEmp: EmployeeRecord;
  } | null>(null);

  const [cfgModalOpen, setCfgModalOpen] = useState(false);
  const [editingCfg, setEditingCfg] = useState<ConfigMasterRecord | null>(null);
  const [seedingDefaults, setSeedingDefaults] = useState(false);

  const categories = useMemo(
    () => configMasters.filter((c) => c.masterType === 'USER_CATEGORY'),
    [configMasters]
  );
  const departments = useMemo(
    () => configMasters.filter((c) => c.masterType === 'DEPARTMENT'),
    [configMasters]
  );
  const designations = useMemo(
    () => configMasters.filter((c) => c.masterType === 'DESIGNATION'),
    [configMasters]
  );
  const shifts = useMemo(
    () => configMasters.filter((c) => c.masterType === 'SHIFT'),
    [configMasters]
  );

  const activeEmployees = useMemo(() => employees.filter((e) => e.active !== false), [employees]);
  const inactiveEmployees = useMemo(() => employees.filter((e) => e.active === false), [employees]);
  const baseEmployees = activeFilter === 'ACTIVE' ? activeEmployees : inactiveEmployees;

  const employeeLinkMeta = useMemo(() => {
    const map = new Map<string, { member: WorkspaceMember | null; drift: ReturnType<typeof evaluateSyncDrift> }>();
    employees.forEach((emp) => {
      const m = findLinkedMember(emp, members);
      map.set(emp.id, { member: m, drift: evaluateSyncDrift({ emp, member: m }) });
    });
    return map;
  }, [employees, members]);

  const linkedCount = useMemo(
    () => baseEmployees.filter((e) => Boolean(employeeLinkMeta.get(e.id)?.member)).length,
    [baseEmployees, employeeLinkMeta]
  );
  const unlinkedCount = useMemo(
    () => baseEmployees.filter((e) => !employeeLinkMeta.get(e.id)?.member).length,
    [baseEmployees, employeeLinkMeta]
  );
  const driftCount = useMemo(
    () => baseEmployees.filter((e) => Boolean(employeeLinkMeta.get(e.id)?.drift.hasDrift)).length,
    [baseEmployees, employeeLinkMeta]
  );

  const displayedEmployees = useMemo(() => {
    if (linkFilter === 'LINKED') return baseEmployees.filter((e) => Boolean(employeeLinkMeta.get(e.id)?.member));
    if (linkFilter === 'UNLINKED') return baseEmployees.filter((e) => !employeeLinkMeta.get(e.id)?.member);
    if (linkFilter === 'DRIFT') return baseEmployees.filter((e) => Boolean(employeeLinkMeta.get(e.id)?.drift.hasDrift));
    return baseEmployees;
  }, [baseEmployees, employeeLinkMeta, linkFilter]);

  const missingDefaultsCount = useMemo(() => {
    const defaults = authenticUserMasterDefaults();
    const existingIds = new Set(configMasters.map((c) => c.id));
    const existingKeys = new Set(
      configMasters.map((c) => `${c.masterType.toUpperCase()}::${c.name.trim().toLowerCase()}`)
    );
    return defaults.filter((item) => {
      const docId = deterministicHrDefaultId(item.masterType, item.code);
      const k = `${item.masterType.toUpperCase()}::${item.name.trim().toLowerCase()}`;
      return !existingIds.has(docId) && !existingKeys.has(k);
    }).length;
  }, [configMasters]);

  const pendingMembers = useMemo(
    () => members.filter((m) => !m.active || m.role === 'pending'),
    [members]
  );
  const sortedMembers = useMemo(
    () => [...members].sort((a, b) => Number(a.active) - Number(b.active)),
    [members]
  );

  const sectionCount = (id: UserMasterSection): number | null => {
    switch (id) {
      case 'USER_MASTER':
        return employees.length;
      case 'USER_PERMISSION':
        return null;
      case 'USER_CATEGORY':
        return categories.length;
      case 'DEPARTMENT':
        return departments.length;
      case 'DESIGNATION':
        return designations.length;
      case 'SHIFT':
        return shifts.length;
    }
  };

  const toggleEmployeeActive = async (emp: EmployeeRecord) => {
    if (!isAdmin) return;
    await saveRecord(
      FIRESTORE_COLLECTIONS.EMPLOYEES,
      emp.id,
      {
        empCode: emp.empCode,
        name: emp.name,
        category: emp.category || '',
        department: emp.department || '',
        designation: emp.designation || '',
        shift: emp.shift || '',
        phone: emp.phone || '',
        emergencyContact: emp.emergencyContact || '',
        email: emp.email || '',
        joiningDate: emp.joiningDate || '',
        gender: emp.gender || 'Male',
        address: emp.address || '',
        active: emp.active === false,
        linkedUid: emp.linkedUid || '',
        role: emp.role || 'staff',
        permissions: emp.permissions || {},
      },
      'User Master',
      emp.name
    );
  };

  const jumpToPermission = (key: string) => {
    setPermissionTargetKey(key);
    setUserSubSection('USER_PERMISSION');
  };

  const handleLoadDefaults = async () => {
    if (seedingDefaults) return;
    setSeedingDefaults(true);
    try {
      await seedUserMasterDefaults();
    } finally {
      setSeedingDefaults(false);
    }
  };

  // Column definitions matching user screenshots + Cloud Link / Access / Drift visibility
  const employeeColumns: ColumnDef<EmployeeRecord>[] = [
    {
      key: 'name',
      label: 'Employee Name',
      accessor: (r) => r.name,
      render: (r) => {
        const meta = employeeLinkMeta.get(r.id);
        return (
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="font-semibold text-[var(--gvpl-text)]">{r.name}</span>
              {meta?.drift.hasDrift && (
                <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-amber-500/20 text-amber-800 dark:text-amber-300">
                  DRIFT
                </span>
              )}
            </div>
            {r.email && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{r.email}</div>}
          </div>
        );
      },
    },
    { key: 'empCode', label: 'Emp Code', mono: true, accessor: (r) => r.empCode || '-' },
    { key: 'department', label: 'Department', accessor: (r) => r.department || '-' },
    { key: 'designation', label: 'Designation', accessor: (r) => r.designation || '-' },
    { key: 'category', label: 'Category', accessor: (r) => r.category || '-' },
    { key: 'shift', label: 'Shift', accessor: (r) => r.shift || '-' },
    { key: 'phone', label: 'Contact No.', mono: true, accessor: (r) => r.phone || '-' },
    {
      key: 'cloud',
      label: 'Cloud Access',
      accessor: (r) => {
        const m = employeeLinkMeta.get(r.id)?.member;
        return m ? `Linked (${m.role.toUpperCase()})` : 'Unlinked';
      },
      render: (r) => {
        const m = employeeLinkMeta.get(r.id)?.member;
        if (!m) return <span className="text-[11px] text-[var(--gvpl-text-meta)]">Unlinked</span>;
        return (
          <div className="flex flex-wrap items-center gap-1">
            <StatusBadge label={m.role} />
            <span className="text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">
              {effectiveAccessMode(r.permissions, m.role)}
            </span>
          </div>
        );
      },
    },
  ];

  const categoryColumns: ColumnDef<ConfigMasterRecord>[] = [
    { key: 'name', label: 'Category Name', accessor: (r) => r.name },
    {
      key: 'overTime',
      label: 'Over Time',
      accessor: (r) => (r.flagA ? 'Yes' : 'No'),
      render: (r) => <StatusBadge label={r.flagA ? 'YES' : 'NO'} />,
    },
  ];

  const deptDesigColumns = (label: string): ColumnDef<ConfigMasterRecord>[] => [
    { key: 'name', label, accessor: (r) => r.name },
    { key: 'details', label: 'Remark', accessor: (r) => r.details || '-' },
  ];

  const shiftColumns: ColumnDef<ConfigMasterRecord>[] = [
    { key: 'name', label: 'Shift Name', accessor: (r) => r.name },
    { key: 'start', label: 'Start Time', mono: true, accessor: (r) => r.entryType || '-' },
    { key: 'end', label: 'End Time', mono: true, accessor: (r) => r.calcType || '-' },
    {
      key: 'productionTime',
      label: 'Production Time',
      mono: true,
      accessor: (r) => r.refCode || '-',
      render: (r) => (
        <span className="px-2 py-0.5 rounded font-mono text-[11px] font-bold bg-emerald-500/15 text-emerald-700 dark:text-emerald-300">
          {r.refCode || '-'}
        </span>
      ),
    },
    { key: 'lunchTime', label: 'Lunch Time', mono: true, accessor: (r) => r.ledgerName || '-' },
    { key: 'shiftHour', label: 'Shift Hour', mono: true, accessor: (r) => r.subtitle || '-' },
  ];

  const isHrConfigSection =
    userSubSection === 'USER_CATEGORY' ||
    userSubSection === 'DEPARTMENT' ||
    userSubSection === 'DESIGNATION' ||
    userSubSection === 'SHIFT';

  const currentHrRows =
    userSubSection === 'USER_CATEGORY'
      ? categories
      : userSubSection === 'DEPARTMENT'
      ? departments
      : userSubSection === 'DESIGNATION'
      ? designations
      : shifts;

  const currentHrCols =
    userSubSection === 'USER_CATEGORY'
      ? categoryColumns
      : userSubSection === 'DEPARTMENT'
      ? deptDesigColumns('Department Name')
      : userSubSection === 'DESIGNATION'
      ? deptDesigColumns('Designation Name')
      : shiftColumns;

  const currentHrAddLabel =
    userSubSection === 'USER_CATEGORY'
      ? 'Add Category'
      : userSubSection === 'DEPARTMENT'
      ? 'Add Department'
      : userSubSection === 'DESIGNATION'
      ? 'Add Designation'
      : 'Add Shift';

  return (
    <div className="space-y-4">
      {/* 6 Sub-Module Quick Tabs + Load GVPL Defaults Button */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {USER_MASTER_SECTIONS.map((sec) => {
            const active = userSubSection === sec.id;
            const count = sectionCount(sec.id);
            return (
              <button
                key={sec.id}
                type="button"
                onClick={() => setUserSubSection(sec.id)}
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border transition ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                <span>{sec.label}</span>
                {count !== null && (
                  <span
                    className={`px-1.5 py-0.2 rounded text-[10px] font-mono ${
                      active ? 'bg-white/20 text-white' : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-meta)]'
                    }`}
                  >
                    {count}
                  </span>
                )}
              </button>
            );
          })}
        </div>

        {isAdmin && showSampleAndDefaultLoaders && isHrConfigSection && missingDefaultsCount > 0 && (
          <button
            type="button"
            disabled={seedingDefaults}
            onClick={() => void handleLoadDefaults()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] hover:opacity-90 disabled:opacity-60"
          >
            <Database className="w-3.5 h-3.5" />
            {seedingDefaults ? 'Loading GVPL Defaults...' : `Load ${missingDefaultsCount} Missing GVPL Defaults`}
          </button>
        )}
      </div>

      {/* 1. USER MASTER (Employees + Active/Inactive + Cloud Access & Approvals) */}
      {userSubSection === 'USER_MASTER' && (
        <div className="space-y-3.5">
          {/* Pending Approvals Banner */}
          {isAdmin && pendingMembers.length > 0 && (
            <div className="p-3.5 rounded-lg border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 text-xs text-amber-900 dark:text-amber-200">
                <ShieldAlert className="w-4 h-4 shrink-0 text-amber-600" />
                <span>
                  <strong>{pendingMembers.length}</strong> Google Sign-In access request
                  {pendingMembers.length > 1 ? 's' : ''} waiting for admin approval.
                </span>
              </div>
              <button
                type="button"
                onClick={() => setShowCloudPanel(true)}
                className="px-3 py-1.5 rounded bg-amber-600 hover:bg-amber-700 text-white text-xs font-semibold"
              >
                Review Requests
              </button>
            </div>
          )}

          {/* Active / Inactive Pill Bar + Cloud Access Drawer Toggle */}
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setActiveFilter('ACTIVE')}
                className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-bold rounded-md border transition ${
                  activeFilter === 'ACTIVE'
                    ? 'bg-emerald-600 text-white border-emerald-600 shadow-sm'
                    : 'bg-[var(--gvpl-card)] text-emerald-700 dark:text-emerald-400 border-emerald-300 dark:border-emerald-800 hover:bg-emerald-500/10'
                }`}
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                Active ({activeEmployees.length})
              </button>
              <button
                type="button"
                onClick={() => setActiveFilter('INACTIVE')}
                className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-bold rounded-md border transition ${
                  activeFilter === 'INACTIVE'
                    ? 'bg-rose-600 text-white border-rose-600 shadow-sm'
                    : 'bg-[var(--gvpl-card)] text-rose-700 dark:text-rose-400 border-rose-300 dark:border-rose-800 hover:bg-rose-500/10'
                }`}
              >
                <XCircle className="w-3.5 h-3.5" />
                Inactive ({inactiveEmployees.length})
              </button>
              <div className="flex flex-wrap items-center gap-1 ml-1">
                {(
                  [
                    ['ALL', `All (${baseEmployees.length})`],
                    ['LINKED', `Cloud Linked (${linkedCount})`],
                    ['UNLINKED', `Unlinked (${unlinkedCount})`],
                    ['DRIFT', `Drift (${driftCount})`],
                  ] as const
                ).map(([id, lbl]) => (
                  <button
                    key={id}
                    type="button"
                    onClick={() => setLinkFilter(id)}
                    className={`px-2.5 py-1 rounded-full text-[11px] font-semibold border transition ${
                      linkFilter === id
                        ? id === 'DRIFT' && driftCount > 0
                          ? 'bg-amber-600 text-white border-amber-600'
                          : 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                        : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
                    }`}
                  >
                    {lbl}
                  </button>
                ))}
              </div>
            </div>

            <button
              type="button"
              onClick={() => setShowCloudPanel((prev) => !prev)}
              className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 text-xs font-semibold rounded-md border transition ${
                showCloudPanel
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              <Users className="w-3.5 h-3.5" />
              Cloud Access &amp; Approvals ({members.length})
              {pendingMembers.length > 0 && (
                <span className="px-1.5 py-0.2 rounded-full bg-amber-500 text-white text-[10px] font-bold">
                  {pendingMembers.length}
                </span>
              )}
            </button>
          </div>

          {/* Integrated Google Sign-In Workspace Members Panel */}
          {showCloudPanel && (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/50 p-4 space-y-3">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                    Google Sign-In Cloud Workspace Accounts
                  </h3>
                  <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                    Approve new Google Sign-In members, assign roles, and link granular permissions.
                  </p>
                </div>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {sortedMembers.map((m) => {
                  const isOwner = isProtectedOwnerMember(m);
                  const live = onlineUsers.find((u) => u.uid === (m.uid || m.id));
                  const isOnline = Boolean(live);
                  const preAssignedAdmin =
                    !m.active &&
                    employees.some(
                      (e) =>
                        (e.linkedUid === m.uid || (e.email && e.email.toLowerCase() === m.email.toLowerCase())) &&
                        e.role === 'admin'
                    );
                  return (
                  <div
                    key={m.id}
                    className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5 space-y-2.5"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span
                            className={`w-2.5 h-2.5 rounded-full ${
                              isOnline ? 'bg-emerald-500' : 'bg-slate-400'
                            }`}
                          />
                          <span className="font-bold text-sm text-[var(--gvpl-text)] truncate">
                            {m.displayName}
                          </span>
                          {live?.platforms.map((plat) => (
                            <span
                              key={plat}
                              className="inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 text-[10px] font-semibold"
                            >
                              {plat === 'android' ? (
                                <Smartphone className="w-2.5 h-2.5" />
                              ) : plat === 'desktop' ? (
                                <Monitor className="w-2.5 h-2.5" />
                              ) : (
                                <Globe className="w-2.5 h-2.5" />
                              )}
                              {formatPlatformBadgeLabel(plat)}
                            </span>
                          ))}
                        </div>
                        <div className="font-mono text-xs text-[var(--gvpl-text-sec)] truncate">{m.email}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                          Last seen: {isOnline ? 'Active now' : m.lastSeenText || '-'}
                        </div>
                      </div>
                      <div className="flex flex-col items-end gap-1">
                        <StatusBadge label={m.active ? 'ACTIVE' : 'PENDING'} />
                        <StatusBadge label={m.role} />
                        {isOwner ? (
                          <StatusBadge label="PRIMARY OWNER" />
                        ) : (
                          <>
                            {preAssignedAdmin && <StatusBadge label="PRE-ASSIGNED ADMIN" />}
                            {m.active && (
                              <StatusBadge label={effectiveAccessMode(m.permissions, m.role)} />
                            )}
                          </>
                        )}
                      </div>
                    </div>

                    {isAdmin && !isOwner ? (
                      <div className="pt-2 border-t border-[var(--gvpl-border)] flex flex-wrap items-center gap-2">
                        {(() => {
                          const isSelf = Boolean(user?.uid && m.uid === user.uid);
                          const linkedEmp = findLinkedEmployee(m, employees);
                          const requestChange = (nextRole: WorkspaceMember['role'], nextActive: boolean) => {
                            if (linkedEmp && evaluateSyncDrift({ emp: linkedEmp, member: m }).hasDrift) {
                              setMemberSyncConfirm({ member: m, nextRole, nextActive, linkedEmp });
                            } else {
                              void approveOrUpdateMember(m, nextRole, nextActive);
                            }
                          };
                          return (
                            <>
                              <select
                                value={m.role}
                                disabled={isSelf && m.role === 'admin'}
                                onChange={(e) => {
                                  const nextRole = e.target.value as WorkspaceMember['role'];
                                  if (nextRole === 'admin' && m.role !== 'admin') {
                                    setAdminConfirm({ member: m, makeAdmin: true });
                                  } else if (m.role === 'admin' && nextRole !== 'admin') {
                                    setAdminConfirm({ member: m, makeAdmin: false });
                                  } else {
                                    requestChange(nextRole, nextRole !== 'pending');
                                  }
                                }}
                                className="px-2.5 py-1 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] disabled:opacity-50"
                              >
                                {['pending', 'viewer', 'operator', 'qc', 'staff', 'manager', 'admin'].map((r) => (
                                  <option key={r} value={r}>
                                    Role: {r.toUpperCase()}
                                  </option>
                                ))}
                              </select>
                              <button
                                type="button"
                                disabled={isSelf && m.role === 'admin'}
                                onClick={() => setAdminConfirm({ member: m, makeAdmin: m.role !== 'admin' })}
                                className={`inline-flex items-center gap-1 px-2.5 py-1 rounded text-xs font-semibold disabled:opacity-50 ${
                                  m.role === 'admin'
                                    ? 'border border-amber-400 text-amber-700 dark:text-amber-300 hover:bg-amber-500/10'
                                    : 'bg-[var(--gvpl-accent)] text-white hover:opacity-90'
                                }`}
                              >
                                <Shield className="w-3.5 h-3.5" />
                                {m.role === 'admin' ? 'Remove Admin' : 'Make Admin'}
                              </button>
                              {!m.active ? (
                                <button
                                  type="button"
                                  onClick={() => requestChange(m.role === 'pending' ? 'staff' : m.role, true)}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-700"
                                >
                                  <UserCheck className="w-3.5 h-3.5" /> Approve
                                </button>
                              ) : (
                                <button
                                  type="button"
                                  disabled={isSelf}
                                  onClick={() => requestChange('pending', false)}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-semibold disabled:opacity-50"
                                >
                                  <UserX className="w-3.5 h-3.5" /> Suspend
                                </button>
                              )}
                              <button
                                type="button"
                                onClick={() => {
                                  jumpToPermission(linkedEmp ? `emp:${linkedEmp.id}` : `mem:${m.id}`);
                                }}
                                className="ml-auto inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-accent)]/40 text-[var(--gvpl-accent)] text-xs font-semibold hover:bg-[var(--gvpl-accent-soft)]"
                              >
                                <KeyRound className="w-3.5 h-3.5" /> Permissions
                              </button>
                            </>
                          );
                        })()}
                      </div>
                    ) : (
                      isOwner && (
                        <div className="pt-2 border-t border-[var(--gvpl-border)] text-[11px] text-[var(--gvpl-accent)] font-medium flex items-center gap-1.5">
                          <Shield className="w-3.5 h-3.5" /> Primary Protected Workspace Owner (Cannot be demoted or deleted)
                        </div>
                      )
                    )}
                  </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Employee Directory Table */}
          <DataGrid
            rows={displayedEmployees}
            columns={employeeColumns}
            addLabel={isAdmin ? 'Add Employee' : undefined}
            onAdd={
              isAdmin
                ? () => {
                    setEditingEmp(null);
                    setEmpModalOpen(true);
                  }
                : undefined
            }
            onRefresh={() => void resyncAll()}
            onExport={(rows) =>
              exportToCsv(
                `GVPL_Employees_${activeFilter}.csv`,
                [
                  'Emp Code',
                  'Employee Name',
                  'Department',
                  'Designation',
                  'Category',
                  'Shift',
                  'Contact No.',
                  'Emergency Contact',
                  'Email',
                  'Joining Date',
                  'Gender',
                  'Status',
                  'Cloud Linked',
                  'Role',
                  'Access Mode',
                ],
                rows.map((r) => {
                  const m = employeeLinkMeta.get(r.id)?.member || null;
                  return [
                    r.empCode,
                    r.name,
                    r.department,
                    r.designation,
                    r.category,
                    r.shift,
                    r.phone,
                    r.emergencyContact || '',
                    r.email || '',
                    r.joiningDate || '',
                    r.gender || '',
                    r.active === false ? 'INACTIVE' : 'ACTIVE',
                    m ? m.email : 'Unlinked',
                    (m?.role || r.role || 'staff').toUpperCase(),
                    effectiveAccessMode(r.permissions, m?.role || r.role),
                  ];
                })
              )
            }
            emptyTitle={`No ${activeFilter.toLowerCase()} employees found`}
            emptyHint={
              activeFilter === 'ACTIVE'
                ? 'Click Add Employee to register GVPL staff members.'
                : 'Deactivated employees appear here and can be reactivated anytime.'
            }
            renderActions={(row) => {
              const linkedMem = employeeLinkMeta.get(row.id)?.member || null;
              const isOwnerEmp = Boolean(linkedMem && isProtectedOwnerMember(linkedMem));
              return (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'emp-perms',
                      label: 'Manage User Permissions',
                      icon: <KeyRound className="w-3.5 h-3.5" />,
                      iconOnlyInline: true,
                      inlineClassName: 'p-1.5 rounded-full bg-teal-500/15 text-teal-700 dark:text-teal-300 hover:bg-teal-500/25',
                      onClick: () => jumpToPermission(`emp:${row.id}`),
                    },
                    {
                      id: 'emp-toggle',
                      label: row.active === false ? 'Activate Employee' : 'Deactivate Employee',
                      icon: row.active === false ? <UserCheck className="w-3.5 h-3.5" /> : <UserX className="w-3.5 h-3.5" />,
                      iconOnlyInline: true,
                      inlineClassName: `p-1.5 rounded-full ${
                        row.active === false
                          ? 'bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25'
                          : 'bg-slate-500/15 text-slate-600 dark:text-slate-300 hover:bg-slate-500/25'
                      }`,
                      hidden: !(isAdmin && !isOwnerEmp),
                      onClick: () => void toggleEmployeeActive(row),
                    },
                    {
                      id: 'emp-edit',
                      label: `Edit ${row.name}`,
                      icon: <Edit2 className="w-3.5 h-3.5" />,
                      iconOnlyInline: true,
                      inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                      hidden: !isAdmin,
                      onClick: () => {
                        setEditingEmp(row);
                        setEmpModalOpen(true);
                      },
                    },
                    {
                      id: 'emp-delete',
                      label: `Delete ${row.name}`,
                      icon: <Trash2 className="w-3.5 h-3.5" />,
                      group: 'delete',
                      iconOnlyInline: true,
                      inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                      hidden: !(isAdmin && !isOwnerEmp),
                      onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.EMPLOYEES, row.id, 'User Master', row.name),
                    },
                  ]}
                />
              );
            }}
          />
        </div>
      )}

      {/* 2. USER PERMISSION MATRIX */}
      {userSubSection === 'USER_PERMISSION' && <UserPermissionMatrix />}

      {/* 3-6. USER CATEGORY, DEPARTMENTS, DESIGNATIONS, SHIFT */}
      {isHrConfigSection && (
        <DataGrid
          rows={currentHrRows}
          columns={currentHrCols}
          addLabel={isAdmin ? currentHrAddLabel : undefined}
          onAdd={
            isAdmin
              ? () => {
                  setEditingCfg(null);
                  setCfgModalOpen(true);
                }
              : undefined
          }
          onRefresh={() => void resyncAll()}
          onExport={(rows) =>
            exportToCsv(
              `GVPL_${userSubSection}.csv`,
              currentHrCols.map((c) => c.label),
              rows.map((r) => currentHrCols.map((c) => c.accessor(r)))
            )
          }
          emptyTitle={`No ${USER_MASTER_SECTIONS.find((s) => s.id === userSubSection)?.label || 'records'} found`}
          emptyHint={
            showSampleAndDefaultLoaders
              ? 'Use Add button or Load GVPL Defaults to populate authentic GVPL HR masters.'
              : 'Use the Add button to create HR master records.'
          }
          renderActions={
            isAdmin
              ? (row) => (
                  <AdaptiveRowActions
                    actions={[
                      {
                        id: 'edit-hr',
                        label: `Edit ${row.name}`,
                        icon: <Edit2 className="w-3.5 h-3.5" />,
                        iconOnlyInline: true,
                        inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                        onClick: () => {
                          setEditingCfg(row);
                          setCfgModalOpen(true);
                        },
                      },
                      {
                        id: 'del-hr',
                        label: `Delete ${row.name}`,
                        icon: <Trash2 className="w-3.5 h-3.5" />,
                        group: 'delete',
                        iconOnlyInline: true,
                        inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                        onClick: () =>
                          void deleteRecord(
                            FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
                            row.id,
                            userSubSection,
                            row.name
                          ),
                      },
                    ]}
                  />
                )
              : undefined
          }
        />
      )}

      {/* Modals */}
      <EmployeeFormModal
        open={empModalOpen}
        editing={editingEmp}
        onClose={() => setEmpModalOpen(false)}
      />

      {isHrConfigSection && (
        <HrConfigMasterModal
          open={cfgModalOpen}
          masterType={userSubSection}
          editing={editingCfg}
          onClose={() => setCfgModalOpen(false)}
        />
      )}

      {adminConfirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-md rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex items-center gap-2">
              <Shield className="w-4 h-4 text-[var(--gvpl-accent)]" />
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
                {adminConfirm.makeAdmin ? 'Grant Full Admin Access?' : 'Remove Admin Role?'}
              </h3>
            </div>
            <div className="p-5 space-y-2 text-xs text-[var(--gvpl-text-sec)]">
              <p className="font-semibold text-[var(--gvpl-text)]">
                {adminConfirm.member.displayName} ({adminConfirm.member.email})
              </p>
              <p>
                {adminConfirm.makeAdmin
                  ? 'This user will receive full unrestricted Admin powers across all modules, reports, approvals, locked-record overrides, force deletes, backups, and promoting other Admins. Primary Owner remains protected.'
                  : 'Admin privileges will be removed and this account will be switched to Standard Staff role.'}
              </p>
            </div>
            <div className="px-5 py-3 border-t border-[var(--gvpl-border)] flex justify-end gap-2 bg-[var(--gvpl-header)]/50">
              <button
                type="button"
                onClick={() => setAdminConfirm(null)}
                className="px-3.5 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const { member, makeAdmin } = adminConfirm;
                  setAdminConfirm(null);
                  const actionLabel = makeAdmin ? 'Grant Admin Role' : 'Remove Admin Role';
                  const hasPin = Boolean(webAppSettings.pinLockEnabled && webAppSettings.pinHash);
                  const decision = resolveStepUpDecision({
                    action: actionLabel,
                    sensitivity: 'STRICT_ADMIN_REAUTH',
                    hasPinConfigured: hasPin,
                    isAdmin,
                  });
                  const execute = () => {
                    void approveOrUpdateMember(member, makeAdmin ? 'admin' : 'staff', true);
                  };
                  if (decision.required === 'NONE') {
                    execute();
                  } else if (decision.required === 'PIN') {
                    verifyPinOrRun(actionLabel, decision.reason, execute);
                  } else if (decision.required === 'GOOGLE_REAUTH') {
                    void reauthenticateCurrentUser().then((res) => {
                      if (res.ok) execute();
                      else notify(res.error || 'Admin verification failed.', 'error');
                    });
                  } else {
                    notify(decision.reason, 'error');
                  }
                }}
                className={`px-3.5 py-1.5 rounded-md text-xs font-semibold text-white ${
                  adminConfirm.makeAdmin ? 'bg-[var(--gvpl-accent)]' : 'bg-amber-600'
                }`}
              >
                {adminConfirm.makeAdmin ? 'Confirm Make Admin' : 'Confirm Remove Admin'}
              </button>
            </div>
          </div>
        </div>
      )}

      {memberSyncConfirm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-md rounded-xl border border-amber-400 bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] bg-amber-50 dark:bg-amber-950/40 flex items-center gap-2">
              <ShieldAlert className="w-4 h-4 text-amber-600" />
              <h3 className="text-sm font-bold text-amber-900 dark:text-amber-200">
                Linked Employee Has Different Rules
              </h3>
            </div>
            <div className="p-5 space-y-2 text-xs text-[var(--gvpl-text-sec)]">
              <p className="font-semibold text-[var(--gvpl-text)]">
                Cloud Account: {memberSyncConfirm.member.displayName} ↔ Employee: {memberSyncConfirm.linkedEmp.name}
              </p>
              <p>
                {evaluateSyncDrift({ emp: memberSyncConfirm.linkedEmp, member: memberSyncConfirm.member }).summary}
              </p>
              <p>Choose whether to overwrite the linked Employee record or update only the Cloud Account.</p>
            </div>
            <div className="px-5 py-3 border-t border-[var(--gvpl-border)] flex flex-wrap justify-end gap-2 bg-[var(--gvpl-header)]/50">
              <button
                type="button"
                onClick={() => setMemberSyncConfirm(null)}
                className="px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const { member, nextRole, nextActive } = memberSyncConfirm;
                  setMemberSyncConfirm(null);
                  void approveOrUpdateMember(member, nextRole, nextActive, undefined, { skipEmployeeSync: true });
                }}
                className="px-3 py-1.5 rounded-md border border-amber-400 text-amber-700 dark:text-amber-300 text-xs font-semibold"
              >
                Cloud Only
              </button>
              <button
                type="button"
                onClick={() => {
                  const { member, nextRole, nextActive } = memberSyncConfirm;
                  setMemberSyncConfirm(null);
                  void approveOrUpdateMember(member, nextRole, nextActive);
                }}
                className="px-3 py-1.5 rounded-md bg-amber-600 text-white text-xs font-semibold"
              >
                Sync Both
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
