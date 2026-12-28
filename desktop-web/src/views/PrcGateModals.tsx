import React, { useEffect, useMemo, useState } from 'react';
import { ArrowUp, CheckCircle2, Layers, Package, PlayCircle, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Modal, SaveActionButton, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import { safeLower } from '../lib/cloudSanitizer';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  GVPL_STAGE_ORDER,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
  type PrcProcessStep,
  type PrcRequiredMaterialLine,
} from '../data/productionCatalog';
import { evaluatePrcStartGateBom, evaluatePrcStartGateRequirements, roundProdQty } from '../lib/productionValidation';
import { FIRESTORE_COLLECTIONS, type PrcRecord } from '../types/erp';

// ---------------- 1. PRC REQUIRED MATERIAL MODAL ----------------
interface PrcRequiredMaterialModalProps {
  prc: PrcRecord | null;
  onClose: () => void;
}

export const PrcRequiredMaterialModal: React.FC<PrcRequiredMaterialModalProps> = ({ prc, onClose }) => {
  const { items, bomDefinitions, configMasters, saveRecord, notify } = useErp();
  const [lines, setLines] = useState<PrcRequiredMaterialLine[]>([]);
  const [addItemName, setAddItemName] = useState('');
  const [addQtyPerPc, setAddQtyPerPc] = useState('1');
  const [addStage, setAddStage] = useState('Cutting');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!prc) return;
    setLines(buildDefaultPrcMaterials(prc, items, bomDefinitions));
    setAddItemName('');
    setAddQtyPerPc('1');
    setAddStage(prc.currentStage || 'Cutting');
  }, [prc, items, bomDefinitions]);

  const stageNames = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [configMasters]);

  const materialOptions = useMemo<SearchableOption[]>(() => {
    return items
      .filter((i) => i.itemType !== 'PRODUCT_GROUP' && i.itemType !== 'FINISH_GOODS')
      .map((i) => ({
        value: i.itemName,
        label: i.itemName,
        sublabel: `${i.itemType.replace('_', ' ')} • ${i.materialGrade || i.itemCode}`,
        badge: `Stk: ${i.stockQty || 0} ${i.uom || 'NOS'}`,
      }));
  }, [items]);

  if (!prc) return null;

  const handleAddLine = () => {
    const clean = addItemName.trim();
    if (!clean) return;
    const rawPerPc = Number(addQtyPerPc);
    if (!Number.isFinite(rawPerPc) || rawPerPc <= 0) {
      notify('Qty per piece must be greater than 0.', 'error');
      return;
    }
    const comp = items.find((i) => safeLower(i.itemName) === safeLower(clean));
    const perPc = roundProdQty(rawPerPc);
    const req = roundProdQty(perPc * Math.max(1, Number(prc.qty || 1)));
    setLines((prev) => [
      ...prev,
      {
        itemName: clean,
        itemCode: comp?.itemCode || '',
        itemType: comp?.itemType || 'RAW_MATERIAL',
        uom: comp?.uom || 'NOS',
        qtyPerPc: perPc,
        requiredQty: req,
        issuedQty: 0,
        heatBatchNo: '',
        requiredInProcess: addStage || 'Cutting',
        remark: '',
      },
    ]);
    setAddItemName('');
    setAddQtyPerPc('1');
  };

  const handleSave = async () => {
    if (saving) return;
    const requiredMaterialsJson = serializePrcRequiredMaterials(lines);
    if (requiredMaterialsJson.length > 24000) {
      notify('Required materials JSON is too large to save cleanly. Remove or shorten rows.', 'error');
      return;
    }
    setSaving(true);
    try {
      const totalIssued = Math.round(lines.reduce((acc, l) => acc + Number(l.issuedQty || 0), 0) * 1000) / 1000;
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        prc.id,
        {
          ...prc,
          requiredMaterialsJson,
          issuedQty: totalIssued,
        },
        'Production',
        `${prc.prcNo} Materials`
      );
      onClose();
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Could not save required materials.', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(prc)}
      onClose={() => !saving && onClose()}
      title={`Required Materials — ${prc.prcNo}`}
      maxWidthClass="max-w-4xl"
      footer={
        <>
          <button
            type="button"
            onClick={() => setLines(buildDefaultPrcMaterials({ ...prc, requiredMaterialsJson: '' }, items, bomDefinitions))}
            className="inline-flex items-center gap-1.5 px-3 py-2 text-xs rounded border border-[var(--gvpl-border)]"
          >
            <RefreshCw className="w-3.5 h-3.5" /> Reload Item BOM
          </button>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Materials" onClick={handleSave} />
        </>
      }
    >
      <div className="space-y-3">
        <div className="p-2.5 rounded bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs flex flex-wrap items-center justify-between gap-2">
          <div>
            <strong>{prc.productName}</strong> • Batch Qty: <span className="font-mono font-bold">{prc.qty}</span>
          </div>
          <StatusBadge
            label={`${lines.length} BOM Components`}
            className={lines.length > 0 ? 'bg-emerald-500/15 text-emerald-700' : 'bg-amber-500/15 text-amber-700'}
          />
        </div>

        <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="p-2 text-left">Material Component</th>
                <th className="p-2 text-left">Stage</th>
                <th className="p-2 text-right">Qty / Pc</th>
                <th className="p-2 text-right">Required</th>
                <th className="p-2 text-right">Issued</th>
                <th className="p-2 text-right">Store Stk</th>
                <th className="p-2 text-center">Del</th>
              </tr>
            </thead>
            <tbody>
              {lines.length === 0 ? (
                <tr>
                  <td colSpan={7} className="p-4 text-center text-[var(--gvpl-text-meta)]">
                    No BOM components linked yet. Add material lines below or configure Item Detail Workbench.
                  </td>
                </tr>
              ) : (
                lines.map((line, idx) => {
                  const matched = items.find((i) => safeLower(i.itemName) === safeLower(line.itemName));
                  const stk = Number(matched?.stockQty || 0);
                  return (
                    <tr key={`${line.itemName}_${idx}`} className="border-t border-[var(--gvpl-border)]">
                      <td className="p-2">
                        <div className="font-semibold text-[var(--gvpl-text)]">{line.itemName}</div>
                        <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                          {line.itemCode || '-'} • {line.uom}
                        </div>
                      </td>
                      <td className="p-2">{line.requiredInProcess}</td>
                      <td className="p-2 text-right">
                        <input
                          type="number"
                          aria-label={`Qty per piece for ${line.itemName}`}
                          value={line.qtyPerPc}
                          onChange={(e) => {
                            const perPc = Math.max(0, Number(e.target.value) || 0);
                            setLines((prev) =>
                              prev.map((l, i) =>
                                i === idx
                                  ? {
                                      ...l,
                                      qtyPerPc: perPc,
                                      requiredQty: Math.round(perPc * Math.max(1, Number(prc.qty || 1)) * 1000) / 1000,
                                    }
                                  : l
                              )
                            );
                          }}
                          className="w-20 px-1.5 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                      <td className="p-2 text-right">
                        <input
                          type="number"
                          aria-label={`Required qty for ${line.itemName}`}
                          value={line.requiredQty}
                          onChange={(e) => {
                            const req = Math.max(0, Number(e.target.value) || 0);
                            setLines((prev) => prev.map((l, i) => (i === idx ? { ...l, requiredQty: req } : l)));
                          }}
                          className="w-24 px-1.5 py-1 text-right font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                      <td className="p-2 text-right font-mono">{line.issuedQty}</td>
                      <td className={`p-2 text-right font-mono font-bold ${stk < line.requiredQty - line.issuedQty ? 'text-rose-600' : 'text-emerald-600'}`}>
                        {stk}
                      </td>
                      <td className="p-2 text-center">
                        <button
                          type="button"
                          aria-label={`Remove ${line.itemName}`}
                          onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
                          className="p-1 rounded text-rose-600 hover:bg-rose-500/15"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] grid grid-cols-1 sm:grid-cols-12 gap-2 items-end">
          <div className="sm:col-span-6">
            <SearchableSelect
              label="Add Raw Material / Component"
              value={addItemName}
              options={materialOptions}
              onChange={setAddItemName}
              allowCustom
              placeholder="Search component..."
            />
          </div>
          <div className="sm:col-span-2">
            <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">Qty / Pc</label>
            <input
              type="number"
              value={addQtyPerPc}
              onChange={(e) => setAddQtyPerPc(e.target.value)}
              className="w-full px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
            />
          </div>
          <div className="sm:col-span-2">
            <SearchableSelect
              label="Stage"
              value={addStage}
              options={stageNames.map((s) => ({ value: s, label: s }))}
              onChange={setAddStage}
              allowCustom
            />
          </div>
          <div className="sm:col-span-2">
            <button
              type="button"
              onClick={handleAddLine}
              disabled={!addItemName.trim()}
              className="w-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white disabled:opacity-50"
            >
              <Plus className="w-3.5 h-3.5" /> Add
            </button>
          </div>
        </div>
      </div>
    </Modal>
  );
};

// ---------------- 2. PRC SET PROCESSES MODAL ----------------
interface PrcSetProcessesModalProps {
  prc: PrcRecord | null;
  onClose: () => void;
}

export const PrcSetProcessesModal: React.FC<PrcSetProcessesModalProps> = ({ prc, onClose }) => {
  const { items, bomDefinitions, configMasters, saveRecord, notify } = useErp();
  const [steps, setSteps] = useState<PrcProcessStep[]>([]);
  const [addStage, setAddStage] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!prc) return;
    setSteps(buildDefaultPrcRoute(prc, items, bomDefinitions, configMasters));
    setAddStage('');
  }, [prc, items, bomDefinitions, configMasters]);

  const stageNames = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [configMasters]);

  if (!prc) return null;

  const handleSave = async () => {
    if (saving || steps.length === 0) return;
    const normalized = steps.map((s, idx) => ({ ...s, seq: idx + 1 }));
    const hasInitial = normalized.some((s) => s.isInitial);
    const finalized = hasInitial ? normalized : normalized.map((s, idx) => ({ ...s, isInitial: idx === 0 }));
    const processRouteJson = serializePrcProcessRoute(finalized);
    if (processRouteJson.length > 12000) {
      notify('Process route JSON is too large to save cleanly. Reduce or shorten stages.', 'error');
      return;
    }
    setSaving(true);
    try {
      const initialStage = finalized.find((s) => s.isInitial)?.processName || prc.currentStage;
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        prc.id,
        {
          ...prc,
          processRouteJson,
          currentStage: initialStage,
        },
        'Production',
        `${prc.prcNo} Route`
      );
      onClose();
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to save process route.', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(prc)}
      onClose={() => !saving && onClose()}
      title={`Set Process Route — ${prc.prcNo}`}
      maxWidthClass="max-w-2xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} label="Save Process Route" onClick={handleSave} />
        </>
      }
    >
      <div className="space-y-3">
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          All standard route steps start enabled. Uncheck to skip a step, reorder, toggle In-House vs Vendor, and set preferred vendor &amp; SLA days.
        </p>
        <div className="space-y-2">
          {steps.map((step, idx) => {
            const isEnabled = step.enabled !== false;
            return (
              <div
                key={`${step.processName}_${idx}`}
                className={`p-2.5 rounded-lg border space-y-2 text-xs ${
                  !isEnabled
                    ? 'border-dashed border-[var(--gvpl-border)] bg-slate-50/60 dark:bg-slate-900/30 opacity-65'
                    : step.isInitial
                      ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]'
                      : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)]'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2 flex-1 min-w-[180px]">
                    <input
                      type="checkbox"
                      aria-label={`Enable ${step.processName}`}
                      checked={isEnabled}
                      onChange={(e) =>
                        setSteps((prev) =>
                          prev.map((s, i) =>
                            i === idx ? { ...s, enabled: e.target.checked, isInitial: e.target.checked ? s.isInitial : false } : s
                          )
                        )
                      }
                    />
                    <input
                      type="radio"
                      name="prc_initial_stage"
                      disabled={!isEnabled}
                      checked={step.isInitial && isEnabled}
                      onChange={() => setSteps((prev) => prev.map((s, i) => ({ ...s, isInitial: i === idx })))}
                      title="Set as Initial Stage"
                    />
                    <span className="font-mono text-[11px] text-[var(--gvpl-text-meta)]">#{idx + 1}</span>
                    <span className={`font-semibold text-[var(--gvpl-text)] ${!isEnabled ? 'line-through' : ''}`}>
                      {step.processName}
                    </span>
                    {step.isInitial && isEnabled && <StatusBadge label="INITIAL" className="bg-sky-500/15 text-sky-700" />}
                    {!isEnabled && <StatusBadge label="SKIPPED" className="bg-slate-500/15 text-slate-600" />}
                  </div>
                  <div className="flex items-center gap-1.5">
                    <select
                      aria-label={`Execution mode for ${step.processName}`}
                      value={step.isOutsource ? 'VENDOR' : 'IN_HOUSE'}
                      onChange={(e) =>
                        setSteps((prev) =>
                          prev.map((s, i) => (i === idx ? { ...s, isOutsource: e.target.value === 'VENDOR' } : s))
                        )
                      }
                      className="px-2 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                    >
                      <option value="IN_HOUSE">IN-HOUSE</option>
                      <option value="VENDOR">VENDOR</option>
                    </select>
                    <button
                      type="button"
                      aria-label={`Move up ${step.processName}`}
                      disabled={idx === 0}
                      onClick={() =>
                        setSteps((prev) => {
                          const next = [...prev];
                          const [moved] = next.splice(idx, 1);
                          next.splice(idx - 1, 0, moved);
                          return next;
                        })
                      }
                      className="p-1 rounded border border-[var(--gvpl-border)] disabled:opacity-40"
                    >
                      <ArrowUp className="w-3 h-3" />
                    </button>
                    <button
                      type="button"
                      aria-label={`Move down ${step.processName}`}
                      disabled={idx === steps.length - 1}
                      onClick={() =>
                        setSteps((prev) => {
                          const next = [...prev];
                          const [moved] = next.splice(idx, 1);
                          next.splice(idx + 1, 0, moved);
                          return next;
                        })
                      }
                      className="p-1 rounded border border-[var(--gvpl-border)] disabled:opacity-40"
                    >
                      <ArrowUp className="w-3 h-3 rotate-180" />
                    </button>
                    <button
                      type="button"
                      aria-label={`Remove ${step.processName}`}
                      disabled={steps.length <= 1}
                      onClick={() =>
                        setSteps((prev) => {
                          const rem = prev.filter((_, i) => i !== idx);
                          return rem.some((r) => r.isInitial) ? rem : rem.map((r, i) => ({ ...r, isInitial: i === 0 }));
                        })
                      }
                      className="p-1 rounded text-rose-600 disabled:opacity-40"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
                {step.isOutsource && isEnabled && (
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 pl-6">
                    <div className="sm:col-span-2">
                      <input
                        value={step.preferredVendor || ''}
                        onChange={(e) =>
                          setSteps((prev) =>
                            prev.map((s, i) => (i === idx ? { ...s, preferredVendor: e.target.value } : s))
                          )
                        }
                        placeholder="Preferred vendor name..."
                        className="w-full px-2 py-1 text-[11px] rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                      />
                    </div>
                    <input
                      type="number"
                      min={0}
                      value={step.slaDays || ''}
                      onChange={(e) =>
                        setSteps((prev) =>
                          prev.map((s, i) => (i === idx ? { ...s, slaDays: Math.max(0, Number(e.target.value) || 0) } : s))
                        )
                      }
                      placeholder="SLA days"
                      className="w-full px-2 py-1 text-[11px] font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                    />
                  </div>
                )}
              </div>
            );
          })}
        </div>
        <div className="flex items-end gap-2 pt-2 border-t border-[var(--gvpl-border)]">
          <div className="flex-1">
            <SearchableSelect
              label="Add Process Stage"
              value={addStage}
              options={stageNames.map((s) => ({ value: s, label: s }))}
              onChange={setAddStage}
              allowCustom
            />
          </div>
          <button
            type="button"
            disabled={!addStage.trim()}
            onClick={() => {
              const s = addStage.trim();
              if (!s || steps.some((x) => safeLower(x.processName) === safeLower(s))) return;
              setSteps((prev) => [
                ...prev,
                { seq: prev.length + 1, processName: s, isInitial: prev.length === 0, isOutsource: false, completedQty: 0 },
              ]);
              setAddStage('');
            }}
            className="px-3 py-2 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white disabled:opacity-50"
          >
            + Add Stage
          </button>
        </div>
      </div>
    </Modal>
  );
};

// ---------------- 3. START PRC GATE MODAL ----------------
interface PrcStartGateModalProps {
  prc: PrcRecord | null;
  onOpenMaterials: (prc: PrcRecord) => void;
  onOpenRoute: (prc: PrcRecord) => void;
  onClose: () => void;
}

export const PrcStartGateModal: React.FC<PrcStartGateModalProps> = ({
  prc,
  onOpenMaterials,
  onOpenRoute,
  onClose,
}) => {
  const { items, bomDefinitions, configMasters, currentMember, isAdmin, saveRecord, syncItemOperationalCounters, allPrcOrders, notify } =
    useErp();
  const [steps, setSteps] = useState<PrcProcessStep[]>([]);
  const [materialsConfirmed, setMaterialsConfirmed] = useState(false);
  const [adminOverride, setAdminOverride] = useState(false);
  const [overrideReason, setOverrideReason] = useState('');
  const [saving, setSaving] = useState(false);

  const materials = useMemo(
    () => (prc ? buildDefaultPrcMaterials(prc, items, bomDefinitions) : []),
    [prc, items, bomDefinitions]
  );

  const bomSummary = useMemo(
    () => (prc ? evaluatePrcStartGateBom(materials, items) : null),
    [prc, materials, items]
  );

  const gateEval = useMemo(
    () =>
      prc
        ? evaluatePrcStartGateRequirements({
            prc,
            materials,
            isAdmin,
            adminOverride,
            overrideReason,
          })
        : null,
    [prc, materials, isAdmin, adminOverride, overrideReason]
  );

  useEffect(() => {
    if (!prc) return;
    setSteps(buildDefaultPrcRoute(prc, items, bomDefinitions, configMasters));
    setMaterialsConfirmed(false);
    setAdminOverride(false);
    setOverrideReason('');
  }, [prc, items, bomDefinitions, configMasters]);

  if (!prc || !gateEval) return null;

  const initialStage = steps.find((s) => s.isInitial)?.processName || steps[0]?.processName || prc.currentStage || 'Cutting';

  const handleConfirmStart = async () => {
    if (saving || steps.length === 0 || !materialsConfirmed || !gateEval.canStart) return;
    const normalized = steps.map((s, i) => ({ ...s, seq: i + 1 }));
    const requiredMaterialsJson = serializePrcRequiredMaterials(materials);
    const processRouteJson = serializePrcProcessRoute(normalized);
    if (requiredMaterialsJson.length > 24000 || processRouteJson.length > 12000) {
      notify('PRC required materials or process route JSON is too large to save cleanly. Reduce lines.', 'error');
      return;
    }
    setSaving(true);
    try {
      const stageStock = prc.stageStockQty > 0 ? prc.stageStockQty : prc.qty;
      const totalIssued = Math.round(materials.reduce((acc, m) => acc + Number(m.issuedQty || 0), 0) * 1000) / 1000;
      const updatedPrc: Omit<PrcRecord, 'id'> = {
        ...prc,
        status: 'IN_PROGRESS',
        currentStage: initialStage,
        stageStockQty: stageStock,
        requiredMaterialsJson,
        processRouteJson,
        issuedQty: totalIssued,
      };
      const overrideSuffix =
        gateEval.requiresOverride && overrideReason.trim()
          ? ` [Admin Override: ${overrideReason.trim()}]`
          : '';
      await saveRecord(FIRESTORE_COLLECTIONS.PRCS, prc.id, updatedPrc, 'Production SOP', `${prc.prcNo} -> IN_PROGRESS`);
      await saveRecord(
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        null,
        {
          prcId: prc.id,
          prcNo: prc.prcNo,
          productName: prc.productName,
          batchNo: prc.batchNo || '',
          stageName: initialStage,
          processFrom: initialStage,
          nextStage: initialStage,
          actionType: 'LOG',
          logDate: todayIsoDate(),
          acceptedQty: stageStock,
          rejectedQty: 0,
          pendingQty: stageStock,
          operatorName: currentMember?.displayName || 'Supervisor',
          machineName: '',
          shiftName: 'DAY SHIFT',
          reasonCode: '',
          reasonText: '',
          remark: `PRC Started at ${initialStage} (${materials.length} BOM items)${overrideSuffix}`,
        },
        'Production QR Log',
        `${prc.prcNo} Started`
      );
      await syncItemOperationalCounters({
        prcOrders: allPrcOrders.map((p) => (p.id === prc.id ? { ...p, ...updatedPrc } : p)),
      });
      notify(`Started ${prc.prcNo} at ${initialStage}.`, 'success');
      onClose();
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Could not start PRC.', 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(prc)}
      onClose={() => !saving && onClose()}
      title={`Start Production Gate — ${prc.prcNo}`}
      maxWidthClass="max-w-2xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={saving || steps.length === 0 || !materialsConfirmed || !gateEval.canStart}
            onClick={handleConfirmStart}
            className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50"
          >
            <PlayCircle className="w-4 h-4" />
            {saving ? 'Starting...' : 'Confirm & Start PRC'}
          </button>
        </>
      }
    >
      <div className="space-y-3 text-xs">
        <div className="p-2.5 rounded bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
          <div className="font-bold text-sm text-[var(--gvpl-text)]">{prc.productName}</div>
          <div className="text-[var(--gvpl-text-sec)]">
            Order Qty: <strong>{prc.qty}</strong> • Batch: <span className="font-mono">{prc.batchNo || '-'}</span> • Starting Stage:{' '}
            <strong className="text-emerald-600">{initialStage}</strong>
          </div>
        </div>

        <div
          className={`p-3 rounded-lg border space-y-2 ${
            gateEval.requiresOverride
              ? 'border-rose-500/40 bg-rose-500/10 text-rose-800 dark:text-rose-200'
              : 'border-emerald-500/40 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200'
          }`}
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-bold">Start Gate Readiness Checklist</span>
            <div className="flex items-center gap-2 text-[11px] font-semibold">
              <span className={gateEval.hasSavedRoute ? 'text-emerald-700 dark:text-emerald-300' : 'text-rose-700 dark:text-rose-300'}>
                {gateEval.hasSavedRoute ? 'Process Route: Saved' : 'Process Route: Missing'}
              </span>
              <span>•</span>
              <span className={gateEval.hasIssuedMaterial ? 'text-emerald-700 dark:text-emerald-300' : 'text-rose-700 dark:text-rose-300'}>
                {gateEval.hasIssuedMaterial ? 'Store RM Issue: Recorded' : 'Store RM Issue: None'}
              </span>
            </div>
          </div>
          {gateEval.missingReasons.length > 0 && (
            <div className="space-y-0.5 text-[11px] font-medium">
              {gateEval.missingReasons.map((reason, idx) => (
                <div key={idx}>• {reason}</div>
              ))}
              {!isAdmin && (
                <div className="pt-1 font-semibold">
                  Complete the missing steps above (or ask an Admin to override with a reason) before starting this PRC.
                </div>
              )}
            </div>
          )}
          {isAdmin && gateEval.requiresOverride && (
            <div className="pt-1.5 border-t border-rose-500/30 space-y-2">
              <label className="flex items-center gap-2 cursor-pointer font-semibold">
                <input
                  type="checkbox"
                  checked={adminOverride}
                  onChange={(e) => setAdminOverride(e.target.checked)}
                  className="rounded accent-rose-600"
                />
                <span>Admin Override — Start PRC without saved route / issued Store RM</span>
              </label>
              {adminOverride && (
                <input
                  type="text"
                  value={overrideReason}
                  onChange={(e) => setOverrideReason(e.target.value)}
                  placeholder="Enter Admin override reason (min 5 characters)..."
                  className="w-full px-2.5 py-1.5 rounded border border-rose-500/50 bg-[var(--gvpl-card)] text-[var(--gvpl-text)] text-xs"
                />
              )}
            </div>
          )}
        </div>

        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] space-y-2">
          <div className="flex items-center justify-between">
            <span className="font-bold flex items-center gap-1.5">
              <Package className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> 1. Required Material BOM ({materials.length})
            </span>
            <button
              type="button"
              onClick={() => {
                onClose();
                onOpenMaterials(prc);
              }}
              className="px-2.5 py-1 rounded border border-[var(--gvpl-border)] font-semibold hover:border-[var(--gvpl-accent)]"
            >
              Edit Materials
            </button>
          </div>
          {materials.length === 0 ? (
            <StatusBadge label="No BOM linked — verify Store issue manually" className="bg-amber-500/15 text-amber-700" />
          ) : (
            <div className="space-y-1">
              {materials.slice(0, 5).map((m, idx) => {
                const comp = items.find((i) => safeLower(i.itemName) === safeLower(m.itemName));
                const stk = Number(comp?.stockQty || 0);
                return (
                  <div key={`${m.itemName}_${idx}`} className="flex items-center justify-between py-0.5 border-b border-[var(--gvpl-border)]/50">
                    <span>{m.itemName}</span>
                    <span className={`font-mono font-semibold ${stk < m.requiredQty - m.issuedQty ? 'text-amber-600' : 'text-emerald-600'}`}>
                      Req {m.requiredQty} / Stk {stk} {m.uom}
                    </span>
                  </div>
                );
              })}
            </div>
          )}
          {bomSummary && bomSummary.warnings.length > 0 && (
            <div className="mt-2 p-2 rounded border border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200 space-y-0.5">
              {bomSummary.warnings.map((w, idx) => (
                <div key={idx} className="text-[11px] font-medium">
                  • {w}
                </div>
              ))}
            </div>
          )}
          <label
            className={`mt-2 p-2 rounded border flex items-center gap-2 cursor-pointer ${
              materialsConfirmed
                ? 'border-emerald-500/60 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 font-semibold'
                : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]'
            }`}
          >
            <input
              type="checkbox"
              checked={materialsConfirmed}
              onChange={(e) => setMaterialsConfirmed(e.target.checked)}
              className="rounded accent-emerald-600"
            />
            <span>I confirm Required Material has been reviewed/issued for this stage.</span>
          </label>
        </div>

        <div className="p-3 rounded-lg border border-[var(--gvpl-border)] space-y-2">
          <div className="flex items-center justify-between">
            <span className="font-bold flex items-center gap-1.5">
              <Layers className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> 2. Confirm Initial Stage &amp; Route ({steps.length})
            </span>
            <button
              type="button"
              onClick={() => {
                onClose();
                onOpenRoute(prc);
              }}
              className="px-2.5 py-1 rounded border border-[var(--gvpl-border)] font-semibold hover:border-[var(--gvpl-accent)]"
            >
              Set Processes
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-1.5">
            {steps.map((s, idx) => (
              <label
                key={`${s.processName}_${idx}`}
                className={`p-2 rounded border flex items-center gap-2 cursor-pointer ${
                  s.isInitial ? 'border-emerald-500 bg-emerald-500/10 font-semibold' : 'border-[var(--gvpl-border)]'
                }`}
              >
                <input
                  type="radio"
                  name="gate_initial_stage"
                  checked={s.isInitial}
                  onChange={() => setSteps((prev) => prev.map((x, i) => ({ ...x, isInitial: i === idx })))}
                />
                <span>
                  {idx + 1}. {s.processName}
                </span>
                {s.isInitial && <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 ml-auto" />}
              </label>
            ))}
          </div>
        </div>
      </div>
    </Modal>
  );
};
