import React, { useMemo, useState } from 'react';
import { AlertTriangle, Calendar, Edit2, Plus, RotateCcw, Trash2, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { fmtInr, todayDisplayDate } from '../lib/phase4Engines';
import { GVPL_STAGE_ORDER } from '../data/productionCatalog';
import {
  buildProductionRbacCapabilities,
  sortScheduledPrcsChronologically,
  validateScheduleReschedule,
  validateToolingAsset,
} from '../lib/productionValidation';
import { FIRESTORE_COLLECTIONS, type PrcRecord, type ToolingAssetRecord } from '../types/erp';

export const ProductionToolingAndDiesTab: React.FC = () => {
  const {
    toolingAssets,
    parties,
    employees,
    configMasters,
    prcOrders,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();

  const prodRbac = buildProductionRbacCapabilities({
    isAdmin,
    canWrite: canWriteModule('Production'),
    canModify: canModifyModule('Production'),
    canDelete: canDeleteModule('Production'),
  });
  const [filterType, setFilterType] = useState('ALL');
  const [search, setSearch] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<ToolingAssetRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const [assetType, setAssetType] = useState<ToolingAssetRecord['assetType']>('FOUNDRY_PATTERN');
  const [assetCode, setAssetCode] = useState('');
  const [assetName, setAssetName] = useState('');
  const [valveSizeRating, setValveSizeRating] = useState('');
  const [alloyGrade, setAlloyGrade] = useState('');
  const [locationType, setLocationType] = useState<ToolingAssetRecord['locationType']>('IN_PLANT');
  const [custodianVendor, setCustodianVendor] = useState('');
  const [currentShots, setCurrentShots] = useState('0');
  const [maxLifeShots, setMaxLifeShots] = useState('5000');
  const [qty, setQty] = useState('1');
  const [uom, setUom] = useState('NOS');
  const [unitCost, setUnitCost] = useState('0');
  const [machineName, setMachineName] = useState('');
  const [operatorName, setOperatorName] = useState('');
  const [prcNo, setPrcNo] = useState('');
  const [remark, setRemark] = useState('');

  const openModal = (rec?: ToolingAssetRecord) => {
    setErr(null);
    setEditing(rec || null);
    setAssetType(rec?.assetType || (filterType === 'TOOL_CONSUMPTION' ? 'TOOL_CONSUMPTION' : 'FOUNDRY_PATTERN'));
    setAssetCode(rec?.assetCode || '');
    setAssetName(rec?.assetName || '');
    setValveSizeRating(rec?.valveSizeRating || '');
    setAlloyGrade(rec?.alloyGrade || '');
    setLocationType(rec?.locationType || 'IN_PLANT');
    setCustodianVendor(rec?.custodianVendor || '');
    setCurrentShots(String(rec?.currentShots ?? 0));
    setMaxLifeShots(String(rec?.maxLifeShots ?? 5000));
    setQty(String(rec?.qty ?? 1));
    setUom(rec?.uom || 'NOS');
    setUnitCost(String(rec?.unitCost ?? 0));
    setMachineName(rec?.machineName || '');
    setOperatorName(rec?.operatorName || '');
    setPrcNo(rec?.prcNo || '');
    setRemark(rec?.remark || '');
    setModalOpen(true);
  };

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      toolingAssets.filter((a) => {
        if (filterType !== 'ALL' && a.assetType !== filterType) return false;
        if (!q) return true;
        return `${a.assetCode} ${a.assetName} ${a.custodianVendor} ${a.machineName} ${a.prcNo} ${a.alloyGrade}`
          .toLowerCase()
          .includes(q);
      }),
    [toolingAssets, filterType, q]
  );

  const dieCount = toolingAssets.filter((a) => a.assetType !== 'TOOL_CONSUMPTION').length;
  const maintAlerts = toolingAssets.filter(
    (a) =>
      a.assetType !== 'TOOL_CONSUMPTION' &&
      (a.status === 'MAINTENANCE_DUE' ||
        a.status === 'RE_SINK_REQUIRED' ||
        (a.maxLifeShots > 0 && a.currentShots / a.maxLifeShots >= 0.85))
  ).length;
  const toolSpend = toolingAssets
    .filter((a) => a.assetType === 'TOOL_CONSUMPTION')
    .reduce((s, a) => s + Number(a.qty || 0) * Number(a.unitCost || 0), 0);

  const computeStatus = (type: ToolingAssetRecord['assetType'], shots: number, max: number): ToolingAssetRecord['status'] => {
    if (type === 'TOOL_CONSUMPTION') return 'ACTIVE';
    const ratio = max > 0 ? shots / max : 0;
    if (ratio >= 1) return 'RE_SINK_REQUIRED';
    if (ratio >= 0.85) return 'MAINTENANCE_DUE';
    return 'ACTIVE';
  };

  const handleSave = async () => {
    if (saving) return;
    if (editing ? !prodRbac.canModifyProduction : !prodRbac.canWriteProduction) {
      setErr('Access Denied: Missing Production permission for Tooling & Dies.');
      return;
    }
    const maxSeq = toolingAssets.reduce((maxAcc, a) => {
      const m = (a.assetCode || '').match(/(\d+)$/);
      return Math.max(maxAcc, m ? Number(m[1]) : 0);
    }, 0);
    const code = assetCode.trim() || `TL-${String(maxSeq + 1).padStart(3, '0')}`;
    const shots = Number(currentShots);
    const max = Number(maxLifeShots);
    const parsedQty = Number(qty);
    const parsedCost = Number(unitCost);
    const validationErr = validateToolingAsset({
      assetType,
      assetCode: code,
      assetName,
      currentShots: Number.isFinite(shots) ? shots : -1,
      maxLifeShots: Number.isFinite(max) ? max : 0,
      qty: Number.isFinite(parsedQty) ? parsedQty : 0,
      unitCost: Number.isFinite(parsedCost) ? parsedCost : -1,
      existingAssets: toolingAssets,
      editingId: editing?.id,
    });
    if (validationErr) {
      setErr(validationErr);
      notify(validationErr, 'error');
      return;
    }
    setSaving(true);
    setErr(null);
    try {
      const safeShots = Math.max(0, shots);
      const safeMax = Math.max(1, max);
      const nextStatus: ToolingAssetRecord['status'] =
        editing?.status === 'SCRAPPED' ? 'SCRAPPED' : computeStatus(assetType, safeShots, safeMax);
      await saveRecord(
        FIRESTORE_COLLECTIONS.TOOLING_ASSETS,
        editing?.id || null,
        {
          assetType,
          assetCode: code,
          assetName: assetName.trim(),
          valveSizeRating: valveSizeRating.trim(),
          alloyGrade: alloyGrade.trim(),
          locationType,
          custodianVendor: custodianVendor.trim(),
          currentShots: safeShots,
          maxLifeShots: safeMax,
          qty: parsedQty || 1,
          uom: uom.trim() || 'NOS',
          unitCost: Math.max(0, parsedCost || 0),
          machineName: machineName.trim(),
          operatorName: operatorName.trim(),
          prcNo: prcNo.trim(),
          lastMaintDate: editing?.lastMaintDate || todayDisplayDate(),
          nextMaintDate: editing?.nextMaintDate || '',
          status: nextStatus,
          remark: remark.trim(),
        },
        'Tooling & Dies',
        code
      );
      setModalOpen(false);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Save failed.');
    } finally {
      setSaving(false);
    }
  };

  const addShots = async (a: ToolingAssetRecord, delta: number) => {
    if (!prodRbac.canWriteProduction || delta <= 0) return;
    const next = Number(a.currentShots || 0) + delta;
    await saveRecord(
      FIRESTORE_COLLECTIONS.TOOLING_ASSETS,
      a.id,
      {
        ...a,
        currentShots: next,
        status: a.status === 'SCRAPPED' ? 'SCRAPPED' : computeStatus(a.assetType, next, Number(a.maxLifeShots || 5000)),
      },
      'Tooling Shots',
      a.assetCode
    );
    notify(`${a.assetCode} updated to ${next}/${a.maxLifeShots} shots.`, 'success');
  };

  const resetShots = async (a: ToolingAssetRecord) => {
    if (!prodRbac.canModifyProduction) return;
    await saveRecord(
      FIRESTORE_COLLECTIONS.TOOLING_ASSETS,
      a.id,
      {
        ...a,
        currentShots: 0,
        lastMaintDate: todayDisplayDate(),
        status: 'ACTIVE',
      },
      'Tooling Re-Sink',
      a.assetCode
    );
    notify(`${a.assetCode} marked re-sinked & reset to 0 shots.`, 'success');
  };

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)]">Patterns, Dies &amp; Fixtures</div>
          <div className="text-xl font-bold text-[var(--gvpl-accent)] mt-1">{dieCount}</div>
        </div>
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)]">Re-Sink / Maintenance Alerts (≥85%)</div>
          <div className={`text-xl font-bold mt-1 ${maintAlerts > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>{maintAlerts}</div>
        </div>
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)]">Tool Room Insert Spend</div>
          <div className="text-xl font-bold text-emerald-600 mt-1">INR {fmtInr(toolSpend)}</div>
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <div className="flex flex-wrap gap-1.5">
          {[
            ['ALL', 'All'],
            ['FOUNDRY_PATTERN', 'Foundry Patterns'],
            ['FORGING_DIE', 'Forging Dies'],
            ['FIXTURE_MOULD', 'Fixtures'],
            ['TOOL_CONSUMPTION', 'Tool Room Inserts'],
          ].map(([k, lbl]) => (
            <button
              key={k}
              type="button"
              onClick={() => setFilterType(k)}
              className={`px-2.5 py-1 rounded text-xs font-semibold ${
                filterType === k ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              {lbl}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-2">
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search pattern, die, foundry, machine..."
            className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-56"
          />
          {prodRbac.canWriteProduction && (
            <button
              type="button"
              onClick={() => openModal()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
            >
              <Plus className="w-3.5 h-3.5" /> Add Pattern / Die / Insert
            </button>
          )}
        </div>
      </div>

      <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
        <table className="w-full text-xs border-collapse">
          <thead>
            <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
              <th className="px-3 py-2 text-left">Code / Type</th>
              <th className="px-3 py-2 text-left">Asset / Tool Name</th>
              <th className="px-3 py-2 text-left">Spec / Location / Machine</th>
              <th className="px-3 py-2 text-left">Shot Life / Insert Cost</th>
              <th className="px-3 py-2 text-center">Status</th>
              <th className="px-3 py-2 text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {filtered.map((a) => {
              const isTool = a.assetType === 'TOOL_CONSUMPTION';
              const pct = a.maxLifeShots > 0 ? Math.min(100, Math.round((a.currentShots / a.maxLifeShots) * 100)) : 0;
              return (
                <tr key={a.id} className="border-t border-[var(--gvpl-border)]">
                  <td className="px-3 py-2">
                    <div className="font-mono font-bold text-[var(--gvpl-accent)]">{a.assetCode}</div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">{a.assetType.replace(/_/g, ' ')}</div>
                  </td>
                  <td className="px-3 py-2 font-semibold">
                    {a.assetName}
                    {(a.valveSizeRating || a.alloyGrade) && (
                      <div className="text-[11px] font-normal text-[var(--gvpl-text-sec)]">
                        {a.valveSizeRating} {a.alloyGrade ? `• ${a.alloyGrade}` : ''}
                      </div>
                    )}
                  </td>
                  <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">
                    {isTool
                      ? `${a.machineName || '-'} • ${a.operatorName || '-'} • PRC: ${a.prcNo || '-'}`
                      : `${a.locationType.replace(/_/g, ' ')}${a.custodianVendor ? ` — ${a.custodianVendor}` : ''}`}
                  </td>
                  <td className="px-3 py-2">
                    {isTool ? (
                      <span className="font-mono font-semibold">
                        {a.qty} {a.uom} @ INR {a.unitCost} = INR {fmtInr(a.qty * a.unitCost)}
                      </span>
                    ) : (
                      <div className="w-40">
                        <div className="flex justify-between font-mono text-[11px]">
                          <span>
                            {a.currentShots}/{a.maxLifeShots}
                          </span>
                          <span>{pct}%</span>
                        </div>
                        <div className="h-1.5 bg-slate-200 dark:bg-slate-700 rounded overflow-hidden mt-1">
                          <div
                            className={`h-full ${pct >= 100 ? 'bg-rose-500' : pct >= 85 ? 'bg-amber-500' : 'bg-emerald-500'}`}
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="px-3 py-2 text-center">
                    <StatusBadge label={a.status} />
                  </td>
                  <td className="px-3 py-2 text-right">
                    <AdaptiveRowActions
                      align="right"
                      actions={[
                        {
                          id: 'tool-shots',
                          label: '+100 Shots',
                          tone: 'primary',
                          inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-[var(--gvpl-accent)] text-white',
                          hidden: !(prodRbac.canWriteProduction && !isTool),
                          onClick: () => void addShots(a, 100),
                        },
                        {
                          id: 'tool-reset',
                          label: 'Reset Counter',
                          shortLabel: 'Reset',
                          icon: <RotateCcw className="w-3 h-3" />,
                          tone: 'success',
                          inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                          hidden: !(prodRbac.canModifyProduction && !isTool && a.status !== 'ACTIVE'),
                          onClick: () => void resetShots(a),
                        },
                        {
                          id: 'tool-edit',
                          label: 'Edit Tooling',
                          icon: <Edit2 className="w-3.5 h-3.5" />,
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-amber-500/15 text-amber-600',
                          hidden: !prodRbac.canModifyProduction,
                          onClick: () => openModal(a),
                        },
                        {
                          id: 'tool-del',
                          label: 'Delete Tooling',
                          icon: <Trash2 className="w-3.5 h-3.5" />,
                          group: 'delete',
                          iconOnlyInline: true,
                          inlineClassName: 'p-1.5 rounded bg-rose-500/15 text-rose-600',
                          hidden: !prodRbac.canDeleteProduction,
                          onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.TOOLING_ASSETS, a.id, 'Tooling', a.assetCode),
                        },
                      ]}
                    />
                  </td>
                </tr>
              );
            })}
            {filtered.length === 0 && (
              <tr>
                <td colSpan={6} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                  No Foundry Patterns, Forging Dies or Tool Room Insert logs yet.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? `Edit ${editing.assetCode}` : 'Add Foundry Pattern / Forging Die / Tool Insert'}
        maxWidthClass="max-w-3xl"
      >
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {err && <div className="md:col-span-2"><InlineFormError message={err} /></div>}
          <SelectField
            label="Record Type"
            value={assetType}
            onChange={(v) => setAssetType(v as ToolingAssetRecord['assetType'])}
            options={[
              { value: 'FOUNDRY_PATTERN', label: 'Foundry Pattern' },
              { value: 'FORGING_DIE', label: 'Forging Die' },
              { value: 'FIXTURE_MOULD', label: 'Machining / Hydro Fixture' },
              { value: 'TOOL_CONSUMPTION', label: 'Tool Room Insert / Cutter Log' },
            ]}
          />
          <Field label="Code (Auto if blank)" value={assetCode} onChange={setAssetCode} placeholder="e.g. PAT-25-800" />
          <div className="md:col-span-2">
            <Field
              label={assetType === 'TOOL_CONSUMPTION' ? 'Carbide Insert / Cutter Name *' : 'Pattern / Die Name *'}
              value={assetName}
              onChange={setAssetName}
            />
          </div>
          {assetType === 'TOOL_CONSUMPTION' ? (
            <>
              <SearchableSelect
                label="Machine"
                value={machineName}
                onChange={setMachineName}
                allowCustom
                options={configMasters
                  .filter((c) => c.masterType === 'MACHINE' && c.status === 'ACTIVE')
                  .map((c) => ({ value: c.name, label: c.name, badge: c.code }))}
              />
              <SearchableSelect
                label="Operator"
                value={operatorName}
                onChange={setOperatorName}
                allowCustom
                options={employees.filter((e) => e.active).map((e) => ({ value: e.name, label: e.name, badge: e.empCode }))}
              />
              <SearchableSelect
                label="PRC No"
                value={prcNo}
                onChange={setPrcNo}
                allowCustom
                options={prcOrders.map((p) => ({ value: p.prcNo, label: p.prcNo, sublabel: p.productName }))}
              />
              <div className="grid grid-cols-3 gap-2">
                <Field label="Qty" type="number" value={qty} onChange={setQty} />
                <Field label="UOM" value={uom} onChange={setUom} />
                <Field label="Rate (INR)" type="number" value={unitCost} onChange={setUnitCost} />
              </div>
            </>
          ) : (
            <>
              <Field label="Valve Size / Class" value={valveSizeRating} onChange={setValveSizeRating} placeholder="25MM 800# Globe" />
              <Field label="Alloy / Die Steel" value={alloyGrade} onChange={setAlloyGrade} placeholder="CF8M / A105 / H13" />
              <SelectField
                label="Location Type"
                value={locationType}
                onChange={(v) => setLocationType(v as ToolingAssetRecord['locationType'])}
                options={[
                  { value: 'IN_PLANT', label: 'In Plant' },
                  { value: 'VENDOR_FOUNDRY', label: 'At Foundry / Forge Vendor' },
                  { value: 'TOOL_ROOM', label: 'Tool Room' },
                  { value: 'UNDER_REPAIR', label: 'Under Re-Sinking / Repair' },
                ]}
              />
              <SearchableSelect
                label="Custodian Foundry / Vendor"
                value={custodianVendor}
                onChange={setCustodianVendor}
                allowCustom
                options={parties.map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.city }))}
              />
              <Field label="Current Shots" type="number" value={currentShots} onChange={setCurrentShots} />
              <Field label="Max Shot Life" type="number" value={maxLifeShots} onChange={setMaxLifeShots} />
            </>
          )}
          <div className="md:col-span-2">
            <Field label="Remarks" value={remark} onChange={setRemark} />
          </div>
          <div className="md:col-span-2 flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="px-4 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton onClick={() => void handleSave()} saving={saving} label={editing ? 'Update Record' : 'Save Tooling'} />
          </div>
        </div>
      </Modal>
    </div>
  );
};

export const ProductionScheduleTab: React.FC = () => {
  const { allPrcOrders, allProcessLogs, allMachineDowntime, configMasters, isAdmin, canModifyModule, saveRecord, notify } = useErp();
  const canModifySchedule = isAdmin || canModifyModule('Production');
  const [search, setSearch] = useState('');
  const [editingPrc, setEditingPrc] = useState<PrcRecord | null>(null);
  const [nextStage, setNextStage] = useState('');
  const [nextDate, setNextDate] = useState('');
  const [nextStatus, setNextStatus] = useState<PrcRecord['status']>('IN_PROGRESS');
  const [nextInstruction, setNextInstruction] = useState('');
  const [schedError, setSchedError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const stageOptions = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [configMasters]);

  const openBreakdowns = useMemo(
    () => allMachineDowntime.filter((m) => m.recordType !== 'PM_PLAN' && m.status !== 'RESOLVED'),
    [allMachineDowntime]
  );

  const q = search.trim().toLowerCase();
  const scheduled = useMemo(
    () =>
      sortScheduledPrcsChronologically(
        allPrcOrders
          .filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED')
          .filter((p) => !q || `${p.prcNo} ${p.productName} ${p.customerName} ${p.currentStage}`.toLowerCase().includes(q))
      ),
    [allPrcOrders, q]
  );

  const openReschedule = (prc: PrcRecord) => {
    setSchedError(null);
    setEditingPrc(prc);
    setNextStage(prc.currentStage);
    setNextDate(prc.targetDate || '');
    setNextStatus(prc.status);
    setNextInstruction(prc.instruction || '');
  };

  const handleSaveSchedule = async () => {
    if (!editingPrc || saving || !canModifySchedule) return;
    const err = validateScheduleReschedule({
      prcDate: editingPrc.prcDate,
      targetDate: nextDate,
      nextStage,
    });
    if (err) {
      setSchedError(err);
      notify(err, 'error');
      return;
    }
    setSchedError(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        editingPrc.id,
        {
          ...editingPrc,
          currentStage: nextStage.trim(),
          targetDate: nextDate.trim(),
          status: nextStatus,
          instruction: nextInstruction.trim(),
        },
        'Production Schedule',
        editingPrc.prcNo
      );
      setEditingPrc(null);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <Calendar className="w-3.5 h-3.5" /> Active Scheduled PRCs
          </div>
          <div className="text-xl font-bold text-[var(--gvpl-accent)] mt-1">{scheduled.length}</div>
        </div>
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <Wrench className="w-3.5 h-3.5" /> Active Stages Loaded
          </div>
          <div className="text-xl font-bold text-sky-600 mt-1">{new Set(scheduled.map((p) => p.currentStage)).size}</div>
        </div>
        <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
          <div className="text-[11px] font-bold uppercase text-[var(--gvpl-text-meta)] flex items-center gap-1">
            <AlertTriangle className="w-3.5 h-3.5" /> Open Machine Breakdowns
          </div>
          <div className={`text-xl font-bold mt-1 ${openBreakdowns.length > 0 ? 'text-rose-600' : 'text-emerald-600'}`}>
            {openBreakdowns.length}
          </div>
        </div>
      </div>

      {openBreakdowns.length > 0 && (
        <div className="p-3 rounded-lg border border-rose-500/40 bg-rose-500/10 text-xs text-rose-700 dark:text-rose-300">
          <b>Machine Breakdown Alert:</b>{' '}
          {openBreakdowns.map((b) => `${b.machineName} (${b.category}: ${b.rootCause || b.idleReason || b.status})`).join(' | ')}
        </div>
      )}

      <div className="flex items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search PRC, customer, valve model, or stage..."
          className="px-2.5 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-72"
        />
        <span className="text-[11px] text-[var(--gvpl-text-meta)]">Sorted by Target Delivery Date</span>
      </div>

      <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
        <table className="w-full text-xs border-collapse">
          <thead>
            <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
              <th className="px-3 py-2 text-left">PRC No &amp; Target Date</th>
              <th className="px-3 py-2 text-left">Customer / SO</th>
              <th className="px-3 py-2 text-left">Product / Assembly</th>
              <th className="px-3 py-2 text-left">Current Stage / Machine</th>
              <th className="px-3 py-2 text-right">Progress</th>
              <th className="px-3 py-2 text-center">Status</th>
              <th className="px-3 py-2 text-right">Schedule</th>
            </tr>
          </thead>
          <tbody>
            {scheduled.map((p) => {
              const lastLog = allProcessLogs.find((l) => l.prcNo.toLowerCase() === p.prcNo.toLowerCase());
              const pct = p.qty > 0 ? Math.min(100, Math.round((p.completedQty / p.qty) * 100)) : 0;
              const machineDown =
                lastLog?.machineName &&
                openBreakdowns.some((b) => b.machineName.trim().toLowerCase() === lastLog.machineName.trim().toLowerCase());
              return (
                <tr key={p.id} className="border-t border-[var(--gvpl-border)]">
                  <td className="px-3 py-2">
                    <div className="font-mono font-bold text-[var(--gvpl-accent)]">{p.prcNo}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-meta)]">Due: {p.targetDate || 'TBD'}</div>
                  </td>
                  <td className="px-3 py-2">
                    <div className="font-semibold">{p.customerName}</div>
                    <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{p.soNo || 'Stock'}</div>
                  </td>
                  <td className="px-3 py-2">{p.productName}</td>
                  <td className="px-3 py-2">
                    <div className="font-semibold">{p.currentStage}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-meta)] flex items-center gap-1.5">
                      <span>Machine: {lastLog?.machineName || 'Unassigned'}</span>
                      {machineDown && (
                        <span className="px-1.5 py-0.5 rounded bg-rose-500/15 text-rose-600 text-[10px] font-bold">
                          DOWN
                        </span>
                      )}
                    </div>
                  </td>
                  <td className="px-3 py-2 text-right font-mono">
                    {p.completedQty}/{p.qty} ({pct}%)
                  </td>
                  <td className="px-3 py-2 text-center">
                    <StatusBadge label={p.status} />
                  </td>
                  <td className="px-3 py-2 text-right">
                    {canModifySchedule && (
                      <button
                        type="button"
                        onClick={() => openReschedule(p)}
                        className="px-2.5 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
                      >
                        Reschedule
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
            {scheduled.length === 0 && (
              <tr>
                <td colSpan={7} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                  No active PRCs in Production Schedule.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal open={editingPrc !== null} onClose={() => setEditingPrc(null)} title={`Reschedule ${editingPrc?.prcNo || ''}`} maxWidthClass="max-w-lg">
        <div className="space-y-3">
          {schedError && <InlineFormError message={schedError} />}
          <SelectField
            label="Assigned Stage"
            value={nextStage}
            onChange={setNextStage}
            options={stageOptions.map((s) => ({ value: s, label: s }))}
          />
          <Field label="Target Delivery Date" value={nextDate} onChange={setNextDate} placeholder="dd-MM-yyyy" />
          <SelectField
            label="Schedule Status"
            value={nextStatus}
            onChange={(v) => setNextStatus(v as PrcRecord['status'])}
            options={[
              { value: 'PLANNING', label: 'PLANNING' },
              { value: 'IN_PROGRESS', label: 'IN_PROGRESS' },
              { value: 'ON_HOLD', label: 'ON_HOLD' },
            ]}
          />
          <Field label="Planner Priority / Machine Note" value={nextInstruction} onChange={setNextInstruction} />
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setEditingPrc(null)} className="px-4 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton onClick={() => void handleSaveSchedule()} saving={saving} label="Update Schedule" />
          </div>
        </div>
      </Modal>
    </div>
  );
};
