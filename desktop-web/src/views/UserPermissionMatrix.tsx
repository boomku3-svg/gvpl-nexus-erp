import React, { useEffect, useMemo, useState } from 'react';
import {
  CheckSquare,
  Copy,
  FileBarChart2,
  Loader2,
  Minus,
  Plus,
  Save,
  Shield,
  ShieldCheck,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { InlineFormError, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { evaluateSyncDrift, findLinkedMember } from '../lib/userValidation';
import {
  buildRolePermissionPreset,
  countGrantedPermissions,
  effectiveAccessMode,
  GENERAL_PERMISSION_MODULES,
  isGranularConfigured,
  parsePermFlags,
  REPORT_PERMISSION_MODULES,
  serializePermFlags,
  summarizeModulePermissions,
  TOTAL_GENERAL_PAGES,
  TOTAL_REPORT_PAGES,
  type PermissionAction,
  type PermissionModuleDef,
  type ReportModuleDef,
} from '../data/userMasterCatalog';
import { CopyPermissionModal, type PermissionSubject } from './UserMasterModals';

export const UserPermissionMatrix: React.FC = () => {
  const {
    employees,
    members,
    isAdmin,
    saveUserPermissions,
    permissionTargetKey,
    setPermissionTargetKey,
  } = useErp();

  const [permMode, setPermMode] = useState<'GENERAL' | 'REPORT'>('GENERAL');
  const [selectedKey, setSelectedKey] = useState<string>('');
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [dirty, setDirty] = useState(false);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [copyOpen, setCopyOpen] = useState(false);
  const [pendingSwitchKey, setPendingSwitchKey] = useState<string | null>(null);
  const [expandedGeneral, setExpandedGeneral] = useState<Record<string, boolean>>({
    configuration: true,
    user_master: true,
  });
  const [expandedReports, setExpandedReports] = useState<Record<string, boolean>>({
    purchase: true,
    production: true,
  });

  // Build unified list of Employees + unlinked Google Sign-In Workspace Members
  const subjects = useMemo<PermissionSubject[]>(() => {
    const list: PermissionSubject[] = [];
    const linkedMemberIds = new Set<string>();

    employees.forEach((emp) => {
      const matched = findLinkedMember(emp, members);
      if (matched) linkedMemberIds.add(matched.id);

      const mergedPerms = isGranularConfigured(emp.permissions)
        ? emp.permissions!
        : isGranularConfigured(matched?.permissions)
        ? matched!.permissions!
        : emp.permissions && Object.keys(emp.permissions).length > 0
        ? emp.permissions
        : matched?.permissions || {};

      list.push({
        key: `emp:${emp.id}`,
        label: emp.name,
        subtitle: `${emp.empCode || 'EMP'} • ${emp.designation || emp.department || 'Staff'}${matched ? ` • Cloud: ${matched.email}` : ''}`,
        employee: emp,
        member: matched,
        permissions: mergedPerms,
      });
    });

    members.forEach((mem) => {
      if (linkedMemberIds.has(mem.id)) return;
      list.push({
        key: `mem:${mem.id}`,
        label: mem.displayName || mem.email,
        subtitle: `Cloud Account • ${mem.email} • ${mem.role.toUpperCase()}`,
        employee: null,
        member: mem,
        permissions: mem.permissions || {},
      });
    });

    return list;
  }, [employees, members]);

  // Honor external jump from Employee row Permission Key button
  useEffect(() => {
    if (permissionTargetKey && subjects.some((s) => s.key === permissionTargetKey)) {
      setSelectedKey(permissionTargetKey);
      setPermissionTargetKey('');
    } else if (!selectedKey && subjects.length > 0) {
      setSelectedKey(subjects[0].key);
    }
  }, [permissionTargetKey, subjects, selectedKey, setPermissionTargetKey]);

  const activeSubject = useMemo(
    () => subjects.find((s) => s.key === selectedKey) || null,
    [subjects, selectedKey]
  );

  const activeDrift = useMemo(
    () =>
      evaluateSyncDrift({
        emp: activeSubject?.employee || null,
        member: activeSubject?.member || null,
      }),
    [activeSubject]
  );

  const requestSwitchSubject = (nextKey: string) => {
    if (!nextKey || nextKey === selectedKey) return;
    if (dirty) {
      setPendingSwitchKey(nextKey);
      return;
    }
    setSelectedKey(nextKey);
  };

  const permsFingerprint = useMemo(() => {
    const p = activeSubject?.permissions || {};
    return Object.keys(p)
      .sort()
      .map((k) => `${k}=${p[k]}`)
      .join('|');
  }, [activeSubject?.permissions]);

  // Sync draft whenever selected subject changes or external cloud update arrives while clean
  useEffect(() => {
    setDraft({ ...(activeSubject?.permissions || {}) });
    setDirty(false);
    setSaveError(null);
  }, [activeSubject?.key]);

  useEffect(() => {
    if (!dirty && activeSubject) {
      setDraft({ ...(activeSubject.permissions || {}) });
    }
  }, [permsFingerprint]);

  const draftCounts = useMemo(() => countGrantedPermissions(draft), [draft]);
  const draftEffectiveMode = useMemo(
    () => effectiveAccessMode(summarizeModulePermissions(draft), activeSubject?.member?.role),
    [draft, activeSubject?.member?.role]
  );

  const toggleAction = (pageKey: string, action: PermissionAction, checked: boolean) => {
    setDraft((prev) => {
      const flags = parsePermFlags(prev[pageKey]);
      if (checked) {
        flags.add(action);
        if (action !== 'R') flags.add('R'); // Read implied when granting Write/Modify/Delete/Approve
      } else {
        flags.delete(action);
        if (action === 'R') flags.clear();
      }
      const next = { ...prev };
      const serialized = serializePermFlags(flags);
      if (serialized) next[pageKey] = serialized;
      else delete next[pageKey];
      return next;
    });
    setDirty(true);
  };

  const isModuleAllChecked = (mod: PermissionModuleDef) =>
    mod.pages.every((p) => {
      const f = parsePermFlags(draft[p.key]);
      const base = f.has('R') && f.has('W') && f.has('M') && f.has('D');
      return p.hasApprove ? base && f.has('A') : base;
    });

  const toggleModuleAll = (mod: PermissionModuleDef, checked: boolean) => {
    setDraft((prev) => {
      const next = { ...prev };
      mod.pages.forEach((p) => {
        if (checked) {
          next[p.key] = p.hasApprove ? 'RWMDA' : 'RWMD';
        } else {
          delete next[p.key];
        }
      });
      return next;
    });
    setDirty(true);
  };

  const isReportModuleAllChecked = (mod: ReportModuleDef) =>
    mod.reports.every((r) => parsePermFlags(draft[r.key]).has('R'));

  const toggleReportModuleAll = (mod: ReportModuleDef, checked: boolean) => {
    setDraft((prev) => {
      const next = { ...prev };
      mod.reports.forEach((r) => {
        if (checked) next[r.key] = 'R';
        else delete next[r.key];
      });
      return next;
    });
    setDirty(true);
  };

  const applyPreset = (preset: 'admin' | 'manager' | 'staff' | 'operator' | 'qc' | 'viewer' | 'clear') => {
    setDraft(buildRolePermissionPreset(preset));
    setDirty(true);
  };

  const handleSave = async () => {
    if (!activeSubject || saving || !isAdmin) return;
    setSaveError(null);
    setSaving(true);
    try {
      await saveUserPermissions(
        { employee: activeSubject.employee, member: activeSubject.member },
        draft
      );
      setDirty(false);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : 'Failed to save permissions.');
    } finally {
      setSaving(false);
    }
  };

  const expandAll = (expand: boolean) => {
    if (permMode === 'GENERAL') {
      const next: Record<string, boolean> = {};
      GENERAL_PERMISSION_MODULES.forEach((m) => {
        next[m.id] = expand;
      });
      setExpandedGeneral(next);
    } else {
      const next: Record<string, boolean> = {};
      REPORT_PERMISSION_MODULES.forEach((m) => {
        next[m.id] = expand;
      });
      setExpandedReports(next);
    }
  };

  return (
    <div className="space-y-4 pb-16">
      {/* Top Toolbar matching reference ERP User Permission screen */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setPermMode('GENERAL')}
              className={`inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md border transition ${
                permMode === 'GENERAL'
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              <ShieldCheck className="w-3.5 h-3.5" />
              General Permission ({draftCounts.general}/{TOTAL_GENERAL_PAGES})
            </button>
            <button
              type="button"
              onClick={() => setPermMode('REPORT')}
              className={`inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md border transition ${
                permMode === 'REPORT'
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              <FileBarChart2 className="w-3.5 h-3.5" />
              Report Permission ({draftCounts.reports}/{TOTAL_REPORT_PAGES})
            </button>
            {isAdmin && (
              <button
                type="button"
                onClick={() => setCopyOpen(true)}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md border border-teal-600/40 bg-teal-600/10 text-teal-700 dark:text-teal-300 hover:bg-teal-600/20"
              >
                <Copy className="w-3.5 h-3.5" />
                Copy Permission
              </button>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2 min-w-[260px] flex-1 sm:flex-initial justify-end">
            <div className="w-full sm:w-80">
              <SearchableSelect
                label="Employee / Cloud Member"
                value={selectedKey}
                options={subjects.map((s) => ({
                  value: s.key,
                  label: s.label,
                  sublabel: s.subtitle,
                }))}
                onChange={requestSwitchSubject}
                placeholder="Search user or email..."
              />
            </div>
          </div>
        </div>

        {/* Active subject info & Quick Role Presets */}
        {activeSubject && (
          <div className="pt-2.5 border-t border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2 text-xs text-[var(--gvpl-text-sec)]">
              <Shield className="w-4 h-4 text-[var(--gvpl-accent)]" />
              <span className="font-bold text-[var(--gvpl-text)]">{activeSubject.label}</span>
              <span
                className={`px-2 py-0.5 text-[10px] font-bold rounded ${
                  draftEffectiveMode === 'READ ONLY'
                    ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
                    : draftEffectiveMode === 'NO ACCESS'
                    ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                    : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                }`}
              >
                EFFECTIVE: {draftEffectiveMode}
              </span>
              {activeSubject.member ? (
                <StatusBadge label={`CLOUD ROLE: ${activeSubject.member.role}`} />
              ) : (
                <span className="px-2 py-0.5 text-[10px] font-medium rounded bg-slate-100 dark:bg-slate-800 text-[var(--gvpl-text-meta)]">
                  Directory Profile (Link Google Sign-In email to enforce live)
                </span>
              )}
              {dirty && (
                <span className="px-2 py-0.5 text-[10px] font-bold rounded bg-amber-500/15 text-amber-700 dark:text-amber-300">
                  Unsaved Changes
                </span>
              )}
            </div>

            {isAdmin && (
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="text-[11px] text-[var(--gvpl-text-meta)] mr-1">Quick Preset:</span>
                {(
                  [
                    ['admin', 'Full Admin'],
                    ['manager', 'Manager'],
                    ['staff', 'Staff'],
                    ['operator', 'Operator'],
                    ['qc', 'QC'],
                    ['viewer', 'Read Only'],
                    ['clear', 'Clear All'],
                  ] as const
                ).map(([id, lbl]) => (
                  <button
                    key={id}
                    type="button"
                    onClick={() => applyPreset(id)}
                    className={`px-2 py-1 text-[11px] font-medium rounded border transition ${
                      id === 'clear'
                        ? 'border-rose-300 text-rose-600 dark:border-rose-800 dark:text-rose-300 hover:bg-rose-500/10'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]'
                    }`}
                  >
                    {lbl}
                  </button>
                ))}
                <button
                  type="button"
                  onClick={() => expandAll(true)}
                  className="px-2 py-1 text-[11px] font-medium rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
                >
                  Expand All
                </button>
                <button
                  type="button"
                  onClick={() => expandAll(false)}
                  className="px-2 py-1 text-[11px] font-medium rounded border border-[var(--gvpl-border)] text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
                >
                  Collapse All
                </button>
              </div>
            )}
          </div>
        )}
      </div>

      <InlineFormError message={saveError} />

      {pendingSwitchKey && (
        <div className="px-3.5 py-2.5 rounded-lg border border-amber-400 bg-amber-50 dark:bg-amber-950/40 flex flex-wrap items-center justify-between gap-2 text-xs text-amber-900 dark:text-amber-100">
          <span>You have unsaved permission changes for <strong>{activeSubject?.label}</strong>. Discard them and switch user?</span>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => setPendingSwitchKey(null)}
              className="px-2.5 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] font-semibold"
            >
              Stay Here
            </button>
            <button
              type="button"
              onClick={() => {
                const target = pendingSwitchKey;
                setPendingSwitchKey(null);
                setDirty(false);
                setSelectedKey(target);
              }}
              className="px-2.5 py-1 rounded bg-amber-600 text-white font-semibold"
            >
              Discard &amp; Switch
            </button>
          </div>
        </div>
      )}

      {activeDrift.hasDrift && activeSubject?.employee && activeSubject?.member && (
        <div className="px-3.5 py-2.5 rounded-lg border border-amber-400 bg-amber-50 dark:bg-amber-950/40 flex flex-wrap items-center justify-between gap-2 text-xs text-amber-900 dark:text-amber-100">
          <div>
            <strong>Permission Drift Detected:</strong> {activeDrift.summary}
          </div>
          {isAdmin && (
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => {
                  setDraft({ ...(activeSubject.employee?.permissions || {}) });
                  setDirty(true);
                }}
                className="px-2.5 py-1 rounded border border-amber-500 font-semibold"
              >
                Load Employee Rules
              </button>
              <button
                type="button"
                onClick={() => {
                  setDraft({ ...(activeSubject.member?.permissions || {}) });
                  setDirty(true);
                }}
                className="px-2.5 py-1 rounded bg-amber-600 text-white font-semibold"
              >
                Load Cloud Rules
              </button>
            </div>
          )}
        </div>
      )}

      {!isAdmin && (
        <div className="px-3.5 py-2.5 rounded-lg border border-amber-300 bg-amber-50 dark:bg-amber-950/40 dark:border-amber-800 text-xs text-amber-800 dark:text-amber-200">
          View-only mode: Only GVPL Workspace Administrators can modify and save user permissions.
        </div>
      )}

      {/* GENERAL PERMISSION ACCORDIONS (11 Modules, 71 Pages) */}
      {permMode === 'GENERAL' && (
        <div className="space-y-2.5">
          {GENERAL_PERMISSION_MODULES.map((mod) => {
            const open = Boolean(expandedGeneral[mod.id]);
            const allChecked = isModuleAllChecked(mod);
            const grantedInMod = mod.pages.filter((p) => parsePermFlags(draft[p.key]).size > 0).length;
            const modHasApprove = mod.pages.some((p) => p.hasApprove);

            return (
              <div
                key={mod.id}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden"
              >
                <div className="px-4 py-2.5 bg-teal-700 dark:bg-teal-900 text-white flex items-center justify-between gap-3">
                  <button
                    type="button"
                    onClick={() => setExpandedGeneral((prev) => ({ ...prev, [mod.id]: !open }))}
                    className="flex items-center gap-2 text-left flex-1 min-w-0"
                  >
                    <span className="w-5 h-5 rounded bg-white/15 flex items-center justify-center shrink-0">
                      {open ? <Minus className="w-3.5 h-3.5" /> : <Plus className="w-3.5 h-3.5" />}
                    </span>
                    <span className="text-xs font-bold tracking-wide">{mod.label}</span>
                    <span className="px-2 py-0.5 text-[10px] font-mono rounded-full bg-white/20">
                      {grantedInMod}/{mod.pages.length}
                    </span>
                  </button>

                  <label className="inline-flex items-center gap-1.5 text-xs font-medium cursor-pointer select-none">
                    <input
                      type="checkbox"
                      disabled={!isAdmin}
                      checked={allChecked}
                      onChange={(e) => toggleModuleAll(mod, e.target.checked)}
                      className="w-4 h-4 rounded accent-emerald-400 cursor-pointer"
                    />
                    <span>Select All</span>
                  </label>
                </div>

                {open && (
                  <div className="overflow-x-auto">
                    <table className="w-full text-left border-collapse text-xs">
                      <thead>
                        <tr className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                          <th className="py-2 px-4 font-semibold">#</th>
                          <th className="py-2 px-4 font-semibold">Page Name</th>
                          <th className="py-2 px-3 font-semibold text-center w-20">Read</th>
                          <th className="py-2 px-3 font-semibold text-center w-20">Write</th>
                          <th className="py-2 px-3 font-semibold text-center w-20">Modify</th>
                          <th className="py-2 px-3 font-semibold text-center w-20">Delete</th>
                          <th className="py-2 px-3 font-semibold text-center w-20">
                            {modHasApprove ? 'Approve' : '—'}
                          </th>
                        </tr>
                      </thead>
                      <tbody>
                        {mod.pages.map((page, idx) => {
                          const flags = parsePermFlags(draft[page.key]);
                          return (
                            <tr
                              key={page.key}
                              className={`border-b border-[var(--gvpl-border)]/60 ${
                                idx % 2 === 1 ? 'bg-[var(--gvpl-stripe)]' : 'bg-[var(--gvpl-card)]'
                              }`}
                            >
                              <td className="py-2 px-4 text-[var(--gvpl-text-meta)] tabular-nums w-12">
                                {idx + 1}
                              </td>
                              <td className="py-2 px-4 font-medium text-[var(--gvpl-text)]">{page.label}</td>
                              {(['R', 'W', 'M', 'D'] as PermissionAction[]).map((act) => (
                                <td key={act} className="py-2 px-3 text-center">
                                  <input
                                    type="checkbox"
                                    disabled={!isAdmin}
                                    aria-label={`${page.label} ${act}`}
                                    checked={flags.has(act)}
                                    onChange={(e) => toggleAction(page.key, act, e.target.checked)}
                                    className="w-4 h-4 rounded accent-[var(--gvpl-accent)] cursor-pointer"
                                  />
                                </td>
                              ))}
                              <td className="py-2 px-3 text-center">
                                {page.hasApprove ? (
                                  <input
                                    type="checkbox"
                                    disabled={!isAdmin}
                                    aria-label={`${page.label} Approve`}
                                    checked={flags.has('A')}
                                    onChange={(e) => toggleAction(page.key, 'A', e.target.checked)}
                                    className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
                                  />
                                ) : (
                                  <span className="text-[var(--gvpl-text-meta)]">—</span>
                                )}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {/* REPORT PERMISSION ACCORDIONS (8 Modules, 30 Reports) */}
      {permMode === 'REPORT' && (
        <div className="space-y-2.5">
          {REPORT_PERMISSION_MODULES.map((mod) => {
            const open = Boolean(expandedReports[mod.id]);
            const allChecked = isReportModuleAllChecked(mod);
            const grantedInMod = mod.reports.filter((r) => parsePermFlags(draft[r.key]).has('R')).length;

            return (
              <div
                key={mod.id}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden"
              >
                <div className="px-4 py-2.5 bg-teal-700 dark:bg-teal-900 text-white flex items-center justify-between gap-3">
                  <button
                    type="button"
                    onClick={() => setExpandedReports((prev) => ({ ...prev, [mod.id]: !open }))}
                    className="flex items-center gap-2 text-left flex-1 min-w-0"
                  >
                    <span className="w-5 h-5 rounded bg-white/15 flex items-center justify-center shrink-0">
                      {open ? <Minus className="w-3.5 h-3.5" /> : <Plus className="w-3.5 h-3.5" />}
                    </span>
                    <span className="text-xs font-bold tracking-wide">{mod.label} Reports</span>
                    <span className="px-2 py-0.5 text-[10px] font-mono rounded-full bg-white/20">
                      {grantedInMod}/{mod.reports.length}
                    </span>
                  </button>

                  <label className="inline-flex items-center gap-1.5 text-xs font-medium cursor-pointer select-none">
                    <input
                      type="checkbox"
                      disabled={!isAdmin}
                      checked={allChecked}
                      onChange={(e) => toggleReportModuleAll(mod, e.target.checked)}
                      className="w-4 h-4 rounded accent-emerald-400 cursor-pointer"
                    />
                    <span>Select All</span>
                  </label>
                </div>

                {open && (
                  <div className="overflow-x-auto">
                    <table className="w-full text-left border-collapse text-xs">
                      <thead>
                        <tr className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                          <th className="py-2 px-4 font-semibold w-12">#</th>
                          <th className="py-2 px-4 font-semibold">Report Name</th>
                          <th className="py-2 px-4 font-semibold text-center w-28">Read</th>
                        </tr>
                      </thead>
                      <tbody>
                        {mod.reports.map((rpt, idx) => {
                          const checked = parsePermFlags(draft[rpt.key]).has('R');
                          return (
                            <tr
                              key={rpt.key}
                              className={`border-b border-[var(--gvpl-border)]/60 ${
                                idx % 2 === 1 ? 'bg-[var(--gvpl-stripe)]' : 'bg-[var(--gvpl-card)]'
                              }`}
                            >
                              <td className="py-2 px-4 text-[var(--gvpl-text-meta)] tabular-nums">{idx + 1}</td>
                              <td className="py-2 px-4 font-medium text-[var(--gvpl-text)]">{rpt.label}</td>
                              <td className="py-2 px-4 text-center">
                                <input
                                  type="checkbox"
                                  disabled={!isAdmin}
                                  aria-label={`${rpt.label} Read`}
                                  checked={checked}
                                  onChange={(e) => toggleAction(rpt.key, 'R', e.target.checked)}
                                  className="w-4 h-4 rounded accent-[var(--gvpl-accent)] cursor-pointer"
                                />
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {/* Floating Bottom-Right Save Bar matching ERP screenshot */}
      {isAdmin && activeSubject && (
        <div className="sticky bottom-3 flex justify-end pointer-events-none">
          <button
            type="button"
            disabled={saving}
            onClick={() => void handleSave()}
            className="pointer-events-auto inline-flex items-center gap-2 px-5 py-2.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold shadow-xl disabled:opacity-60 transition"
          >
            {saving ? <Loader2 className="w-4 h-4 animate-spin" /> : dirty ? <Save className="w-4 h-4" /> : <CheckSquare className="w-4 h-4" />}
            {saving ? 'SAVING PERMISSION...' : 'SAVE PERMISSION'}
          </button>
        </div>
      )}

      <CopyPermissionModal
        open={copyOpen}
        subjects={subjects}
        defaultFromKey={selectedKey}
        onClose={() => setCopyOpen(false)}
        onCopied={(targetKey) => setSelectedKey(targetKey)}
      />
    </div>
  );
};
