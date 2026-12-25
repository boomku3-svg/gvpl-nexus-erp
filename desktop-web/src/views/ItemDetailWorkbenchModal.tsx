import React, { useEffect, useMemo, useState } from 'react';
import { ArrowDown, ArrowUp, FileText, Layers, Package, Plus, Printer, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DriveAttachmentControl } from '../components/DriveAttachmentControl';
import { SearchableSelect } from '../components/SearchableSelect';
import { Modal, SaveActionButton } from '../components/UiPrimitives';
import { formatDmy } from '../lib/enterpriseEngines';
import {
  extractProcessStagesFromConfig,
  findWorkbenchBomForItem,
  parseItemWorkbench,
  serializeItemWorkbench,
  workbenchMaterialsToBomLines,
  type ItemWorkbenchData,
} from '../lib/itemWorkbench';
import { openBomDetailsPdf, openInspectionParameterPdf } from '../lib/itemWorkbenchPdf';
import { FIRESTORE_COLLECTIONS, type BomDefinitionRecord, type ItemRecord } from '../types/erp';

type WorkbenchTab = 'PROCESS' | 'PROCESS_DETAIL' | 'MATERIAL_BOM' | 'PACKING' | 'REVISION' | 'INSPECTION';

interface ItemDetailWorkbenchModalProps {
  open: boolean;
  item: ItemRecord | null;
  existingBom?: BomDefinitionRecord | null;
  onClose: () => void;
}

const TABS: Array<{ id: WorkbenchTab; label: string }> = [
  { id: 'PROCESS', label: '1. Process' },
  { id: 'PROCESS_DETAIL', label: '2. Process Detail' },
  { id: 'MATERIAL_BOM', label: '3. Material BOM' },
  { id: 'PACKING', label: '4. Packing Standard' },
  { id: 'REVISION', label: '5. Revision' },
  { id: 'INSPECTION', label: '6. Inspection Parameter' },
];

export const ItemDetailWorkbenchModal: React.FC<ItemDetailWorkbenchModalProps> = ({
  open,
  item,
  existingBom,
  onClose,
}) => {
  const { items, configMasters, bomDefinitions, companyInfo, isAdmin, canWriteModule, canModifyModule, saveRecord, notify } = useErp();
  const canEditWorkbench =
    isAdmin ||
    canWriteModule('Item Master') ||
    canModifyModule('Item Master') ||
    canWriteModule('Production') ||
    canModifyModule('Production') ||
    canWriteModule('NPD') ||
    canModifyModule('NPD');

  const [tab, setTab] = useState<WorkbenchTab>('PROCESS');
  const [drawingNo, setDrawingNo] = useState('');
  const [drawingRev, setDrawingRev] = useState('Rev 00');
  const [data, setData] = useState<ItemWorkbenchData>(() => parseItemWorkbench('', null, null, [], []));
  const [draftNums, setDraftNums] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);

  // Add Process quick input
  const [pickStage, setPickStage] = useState('Cutting');

  // Add BOM Material quick inputs
  const [pickMatName, setPickMatName] = useState('');
  const [pickMatQty, setPickMatQty] = useState('1');
  const [pickMatProcess, setPickMatProcess] = useState('');
  const [pickMatAlt, setPickMatAlt] = useState('');

  // Add Inspection Param quick inputs
  const [newParamName, setNewParamName] = useState('');
  const [newSpec, setNewSpec] = useState('');
  const [newTol, setNewTol] = useState('');
  const [newCheckMethod, setNewCheckMethod] = useState('Digital Vernier');
  const [newSampleFreq, setNewSampleFreq] = useState('5 Pcs / Lot');
  const [newParamStage, setNewParamStage] = useState('');

  const processStages = useMemo(() => extractProcessStagesFromConfig(configMasters), [configMasters]);
  const resolvedBom = useMemo(() => {
    if (existingBom) return existingBom;
    if (!item) return null;
    return findWorkbenchBomForItem(item, bomDefinitions);
  }, [existingBom, item, bomDefinitions]);

  const componentItems = useMemo(
    () => items.filter((i) => i.itemType !== 'PRODUCT_GROUP' && i.id !== item?.id),
    [items, item?.id]
  );

  useEffect(() => {
    if (!open || !item) return;
    const wb = parseItemWorkbench(resolvedBom?.workbenchJson, item, resolvedBom, items, processStages);
    setData(wb);
    setDraftNums({});
    setDrawingNo(resolvedBom?.drawingNo || (item.itemCode ? `DRG-${item.itemCode}` : `DRG-${item.itemName.slice(0, 10).toUpperCase()}`));
    setDrawingRev(resolvedBom?.drawingRev || 'Rev 00');
    setTab('PROCESS');
    setPickStage(processStages[0] || 'Cutting');
    setPickMatProcess(wb.processes[0]?.processName || 'Cutting');
    setNewParamStage(wb.processes[0]?.processName || 'CNC Machining');
  }, [open, item, resolvedBom, items, processStages]);

  if (!item) return null;

  const syncProcessDetailsWithProcesses = (nextProcesses: ItemWorkbenchData['processes']) => {
    const existingByProc = new Map(data.processDetails.map((d) => [d.processName.toLowerCase(), d]));
    const synced = nextProcesses.map((p) => {
      const found = existingByProc.get(p.processName.toLowerCase());
      return (
        found
          ? { ...found, processNo: p.processNo }
          : {
              processNo: p.processNo,
              processName: p.processName,
              cycleTimeSec: 60,
              finishWeightKg: Number(item.weightKg || 0),
              processCost: 0,
              costPerUnit: 0,
              outputQty: 1,
              wpsNo: '',
              drawingAttachment: '',
            }
      );
    });
    setData((prev) => ({ ...prev, processes: nextProcesses, processDetails: synced }));
  };

  const moveProcess = (index: number, delta: -1 | 1) => {
    const target = index + delta;
    if (target < 0 || target >= data.processes.length) return;
    const arr = [...data.processes];
    const [moved] = arr.splice(index, 1);
    arr.splice(target, 0, moved);
    const renumbered = arr.map((p, idx) => ({
      ...p,
      seq: idx + 1,
      processNo: `P${String(idx + 1).padStart(2, '0')}`,
    }));
    syncProcessDetailsWithProcesses(renumbered);
  };

  const handleSaveWorkbench = async () => {
    if (saving || !canEditWorkbench) return;
    setSaving(true);
    try {
      const latestRev = data.revisions[data.revisions.length - 1];
      const effRev = (latestRev?.revNo || drawingRev || 'Rev 00').trim();
      const matCost = data.bomMaterials.reduce((s, m) => s + (Number(m.requiredQty) || 0) * (Number(m.unitCost) || 0), 0);
      const procCost = data.processDetails.reduce((s, p) => s + (Number(p.processCost) || 0), 0);
      await saveRecord(
        FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
        resolvedBom?.id || null,
        {
          parentItemId: item.id,
          parentItemCode: item.itemCode || '',
          parentItemName: item.itemName,
          drawingNo: drawingNo.trim().toUpperCase() || `DRG-${item.itemName.slice(0, 10).toUpperCase()}`,
          drawingRev: effRev,
          revisionDate: latestRev?.revDate || formatDmy(new Date()),
          bomLinesJson: workbenchMaterialsToBomLines(data.bomMaterials, items),
          workbenchJson: serializeItemWorkbench(data),
          totalEstCost: Number((matCost + procCost).toFixed(2)),
          status: resolvedBom?.status || 'ACTIVE',
          remark: resolvedBom?.remark || `${data.processes.length} processes, ${data.bomMaterials.length} BOM materials, ${data.inspectionParams.length} QC params`,
        },
        'Item Master (Workbench)',
        `${item.itemName} Workbench`
      );
      const primaryPack = data.packingStandards[0];
      if (item.id && primaryPack) {
        const itemPatch: Record<string, unknown> = {};
        const nextPackType = primaryPack.packingType.trim();
        if (nextPackType && nextPackType !== (item.packingType || '')) {
          itemPatch.packingType = nextPackType;
        }
        const nextWt = Number(primaryPack.netWeightKg || 0);
        if (nextWt > 0 && Math.abs(nextWt - Number(item.weightKg || 0)) > 0.0001) {
          itemPatch.weightKg = nextWt;
        }
        if (Object.keys(itemPatch).length > 0) {
          await saveRecord(
            FIRESTORE_COLLECTIONS.ITEMS,
            item.id,
            itemPatch,
            'Item Master',
            item.itemName
          );
        }
      }
      onClose();
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to save Item Workbench.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const totalMatCost = data.bomMaterials.reduce((s, m) => s + (Number(m.requiredQty) || 0) * (Number(m.unitCost) || 0), 0);
  const totalProcCost = data.processDetails.reduce((s, p) => s + (Number(p.processCost) || 0), 0);

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`Item Detail Workbench — ${item.itemName}`}
      maxWidthClass="max-w-5xl"
      footer={
        <div className="flex flex-wrap items-center justify-between w-full gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => openInspectionParameterPdf(item, drawingNo, drawingRev, data, companyInfo)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-indigo-500/40 bg-indigo-500/10 text-indigo-700 dark:text-indigo-300"
            >
              <Printer className="w-3.5 h-3.5" /> Inspection Parameter PDF
            </button>
            <button
              type="button"
              onClick={() => openBomDetailsPdf(item, drawingNo, drawingRev, data, companyInfo)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-teal-500/40 bg-teal-500/10 text-teal-700 dark:text-teal-300"
            >
              <FileText className="w-3.5 h-3.5" /> BOM Details PDF
            </button>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={onClose}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Close
            </button>
            {canEditWorkbench && (
              <SaveActionButton saving={saving} label="Save Workbench" onClick={handleSaveWorkbench} />
            )}
          </div>
        </div>
      }
    >
      <div className="space-y-3 text-xs">
        {/* Summary Strip */}
        <div className="grid grid-cols-1 sm:grid-cols-4 gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
          <div>
            <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Item Code / Type</div>
            <div className="font-mono font-bold text-[var(--gvpl-text)]">{item.itemCode || '-'} ({item.itemType})</div>
          </div>
          <div>
            <label className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Drawing No.</label>
            <input
              value={drawingNo}
              onChange={(e) => setDrawingNo(e.target.value.toUpperCase())}
              className="w-full mt-0.5 px-2 py-1 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
            />
          </div>
          <div>
            <label className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Active Rev.</label>
            <input
              value={drawingRev}
              onChange={(e) => setDrawingRev(e.target.value)}
              className="w-full mt-0.5 px-2 py-1 text-xs font-mono rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
            />
          </div>
          <div>
            <div className="text-[10px] text-[var(--gvpl-text-meta)] uppercase">Est. Unit Cost (Mat + Proc)</div>
            <div className="font-mono font-bold text-emerald-700 dark:text-emerald-300">
              INR {(totalMatCost + totalProcCost).toFixed(2)}
            </div>
          </div>
        </div>

        {/* 6-Tab Selector */}
        <div className="flex flex-wrap gap-1.5 border-b border-[var(--gvpl-border)] pb-2">
          {TABS.map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => setTab(t.id)}
              className={`px-3 py-1.5 rounded-md font-semibold text-xs border transition ${
                tab === t.id
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        {/* TAB 1: PROCESS SEQUENCE */}
        {tab === 'PROCESS' && (
          <div className="space-y-3">
            <div className="flex flex-wrap items-end gap-2 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <div className="flex-1 min-w-[200px]">
                <SearchableSelect
                  label="Add Manufacturing Process Stage"
                  value={pickStage}
                  onChange={setPickStage}
                  allowCustom
                  options={processStages.map((s) => ({ value: s, label: s }))}
                />
              </div>
              <button
                type="button"
                disabled={!pickStage.trim()}
                onClick={() => {
                  const seq = data.processes.length + 1;
                  const next = [
                    ...data.processes,
                    { seq, processNo: `P${String(seq).padStart(2, '0')}`, processName: pickStage.trim() },
                  ];
                  syncProcessDetailsWithProcesses(next);
                }}
                className="inline-flex items-center gap-1 px-3 py-2 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
              >
                <Plus className="w-3.5 h-3.5" /> Add Process
              </button>
            </div>
            <div className="border border-[var(--gvpl-border)] rounded-lg overflow-hidden">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]">
                  <tr>
                    <th className="p-2 text-left">Seq</th>
                    <th className="p-2 text-left">Process No</th>
                    <th className="p-2 text-left">Process Name</th>
                    <th className="p-2 text-right">Order & Remove</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {data.processes.map((p, idx) => (
                    <tr key={`${p.processNo}-${idx}`}>
                      <td className="p-2 font-mono">{p.seq}</td>
                      <td className="p-2 font-mono font-semibold">{p.processNo}</td>
                      <td className="p-2 font-semibold">{p.processName}</td>
                      <td className="p-2 text-right space-x-1">
                        <button type="button" onClick={() => moveProcess(idx, -1)} disabled={idx === 0} className="p-1 rounded border border-[var(--gvpl-border)] disabled:opacity-30" title="Move Up">
                          <ArrowUp className="w-3.5 h-3.5" />
                        </button>
                        <button type="button" onClick={() => moveProcess(idx, 1)} disabled={idx === data.processes.length - 1} className="p-1 rounded border border-[var(--gvpl-border)] disabled:opacity-30" title="Move Down">
                          <ArrowDown className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            const next = data.processes.filter((_, i) => i !== idx).map((row, rIdx) => ({
                              ...row,
                              seq: rIdx + 1,
                              processNo: `P${String(rIdx + 1).padStart(2, '0')}`,
                            }));
                            syncProcessDetailsWithProcesses(next);
                          }}
                          className="p-1 rounded text-rose-600"
                          title="Remove"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* TAB 2: PROCESS DETAIL */}
        {tab === 'PROCESS_DETAIL' && (
          <div className="space-y-2.5 max-h-[52vh] overflow-y-auto pr-1">
            {data.processDetails.map((pd, idx) => (
              <div key={`${pd.processNo}-${idx}`} className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
                <div className="font-bold text-[var(--gvpl-accent)] flex items-center gap-1.5">
                  <Layers className="w-3.5 h-3.5" /> {pd.processNo} — {pd.processName}
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-6 gap-2">
                  <div>
                    <label className="text-[10px] font-semibold">Cycle Time (Sec)</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pd_${idx}_cycle`] ?? String(pd.cycleTimeSec ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pd_${idx}_cycle`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            processDetails: prev.processDetails.map((row, r) => (r === idx ? { ...row, cycleTimeSec: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Finish Wt (Kg)</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pd_${idx}_wt`] ?? String(pd.finishWeightKg ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pd_${idx}_wt`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            processDetails: prev.processDetails.map((row, r) => (r === idx ? { ...row, finishWeightKg: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Process Cost</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pd_${idx}_cost`] ?? String(pd.processCost ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pd_${idx}_cost`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            processDetails: prev.processDetails.map((row, r) =>
                              r === idx
                                ? { ...row, processCost: v, costPerUnit: row.outputQty > 0 ? Number((v / row.outputQty).toFixed(2)) : v }
                                : row
                            ),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Output Qty</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pd_${idx}_out`] ?? String(pd.outputQty ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pd_${idx}_out`]: raw }));
                        const parsed = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(parsed) && parsed > 0) {
                          const v = Math.max(1, parsed);
                          setData((prev) => ({
                            ...prev,
                            processDetails: prev.processDetails.map((row, r) =>
                              r === idx
                                ? { ...row, outputQty: v, costPerUnit: Number((row.processCost / v).toFixed(2)) }
                                : row
                            ),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Cost / Unit</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pd_${idx}_cpu`] ?? String(pd.costPerUnit ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pd_${idx}_cpu`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            processDetails: prev.processDetails.map((row, r) => (r === idx ? { ...row, costPerUnit: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">WPS No.</label>
                    <input
                      value={pd.wpsNo}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          processDetails: prev.processDetails.map((row, r) => (r === idx ? { ...row, wpsNo: v } : row)),
                        }));
                      }}
                      placeholder="WPS-..."
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                </div>
                <DriveAttachmentControl
                  label="Process Drawing / Setup Sheet (Drive PDF or Image)"
                  value={pd.drawingAttachment}
                  onChange={(url) =>
                    setData((prev) => ({
                      ...prev,
                      processDetails: prev.processDetails.map((row, r) => (r === idx ? { ...row, drawingAttachment: url } : row)),
                    }))
                  }
                  categoryPrefix="ItemProcessDrg"
                  refNo={`${item.itemCode || item.itemName}_${pd.processNo}`}
                />
              </div>
            ))}
          </div>
        )}

        {/* TAB 3: MATERIAL BOM */}
        {tab === 'MATERIAL_BOM' && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-5 gap-2 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] items-end">
              <div className="sm:col-span-2">
                <SearchableSelect
                  label="Component / RM Item *"
                  value={pickMatName}
                  onChange={setPickMatName}
                  allowCustom
                  options={componentItems.map((c) => ({
                    value: c.itemName,
                    label: c.itemName,
                    sublabel: `${c.itemType} | ${c.materialGrade || c.uom}`,
                    badge: c.itemCode,
                  }))}
                />
              </div>
              <div>
                <label className="text-[11px] font-semibold">Req. Qty</label>
                <input
                  type="number"
                  step="0.001"
                  value={pickMatQty}
                  onChange={(e) => setPickMatQty(e.target.value)}
                  className="w-full mt-1 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div>
                <label className="text-[11px] font-semibold">Required In Process</label>
                <select
                  value={pickMatProcess}
                  onChange={(e) => setPickMatProcess(e.target.value)}
                  className="w-full mt-1 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                >
                  {(data.processes.length ? data.processes.map((p) => p.processName) : processStages).map((s) => (
                    <option key={s} value={s}>{s}</option>
                  ))}
                </select>
              </div>
              <button
                type="button"
                disabled={!pickMatName.trim()}
                onClick={() => {
                  const matched = componentItems.find((c) => c.itemName.trim().toLowerCase() === pickMatName.trim().toLowerCase());
                  setData((prev) => ({
                    ...prev,
                    bomMaterials: [
                      ...prev.bomMaterials,
                      {
                        partCode: matched?.itemCode || `PRT-${prev.bomMaterials.length + 1}`,
                        componentName: pickMatName.trim(),
                        requiredQty: Math.max(0.001, Number(pickMatQty) || 1),
                        uom: matched?.uom || 'NOS',
                        unitCost: Number(matched?.price || 0),
                        requiredInProcess: pickMatProcess || prev.processes[0]?.processName || 'Assembly',
                        alternativeOf: pickMatAlt.trim(),
                        remark: '',
                      },
                    ],
                  }));
                  setPickMatName('');
                  setPickMatQty('1');
                  setPickMatAlt('');
                }}
                className="inline-flex items-center justify-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
              >
                <Plus className="w-3.5 h-3.5" /> Add BOM Part
              </button>
              <div className="sm:col-span-5">
                <SearchableSelect
                  label="Alternative Of (Optional substitute component)"
                  value={pickMatAlt}
                  onChange={setPickMatAlt}
                  allowCustom
                  placeholder="Optional primary component this part can substitute..."
                  options={data.bomMaterials.map((m) => ({ value: m.componentName, label: m.componentName }))}
                />
              </div>
            </div>
            <div className="border border-[var(--gvpl-border)] rounded-lg overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]">
                  <tr>
                    <th className="p-2 text-left">Code</th>
                    <th className="p-2 text-left">Component Name</th>
                    <th className="p-2 text-right">Req Qty</th>
                    <th className="p-2 text-right">Rate (INR)</th>
                    <th className="p-2 text-left">Required In Process</th>
                    <th className="p-2 text-left">Alternative Of</th>
                    <th className="p-2 text-right">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {data.bomMaterials.map((m, idx) => (
                    <tr key={`${m.componentName}-${idx}`}>
                      <td className="p-2 font-mono">{m.partCode}</td>
                      <td className="p-2 font-semibold">{m.componentName}</td>
                      <td className="p-2 text-right font-mono">{m.requiredQty} {m.uom}</td>
                      <td className="p-2 text-right font-mono">{Number(m.unitCost || 0).toFixed(2)}</td>
                      <td className="p-2">{m.requiredInProcess || '-'}</td>
                      <td className="p-2 text-[var(--gvpl-text-sec)]">{m.alternativeOf || '-'}</td>
                      <td className="p-2 text-right">
                        <button
                          type="button"
                          onClick={() =>
                            setData((prev) => ({
                              ...prev,
                              bomMaterials: prev.bomMaterials.filter((_, i) => i !== idx),
                            }))
                          }
                          className="text-rose-600 p-1"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </td>
                    </tr>
                  ))}
                  {data.bomMaterials.length === 0 && (
                    <tr>
                      <td colSpan={7} className="p-4 text-center text-[var(--gvpl-text-meta)]">
                        No BOM material rows yet. Add components above and assign Required In Process.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* TAB 4: PACKING STANDARD */}
        {tab === 'PACKING' && (
          <div className="space-y-3">
            {data.packingStandards.map((pk, idx) => (
              <div key={idx} className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
                <div className="flex items-center justify-between">
                  <span className="font-bold flex items-center gap-1.5 text-[var(--gvpl-accent)]">
                    <Package className="w-3.5 h-3.5" /> Packing Standard #{idx + 1}
                  </span>
                  {data.packingStandards.length > 1 && (
                    <button
                      type="button"
                      onClick={() =>
                        setData((prev) => ({ ...prev, packingStandards: prev.packingStandards.filter((_, i) => i !== idx) }))
                      }
                      className="text-rose-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-5 gap-2">
                  <div>
                    <label className="text-[10px] font-semibold">Packing Type</label>
                    <input
                      value={pk.packingType}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, packingType: v } : row)),
                        }));
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Qty / Box</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pk_${idx}_qpb`] ?? String(pk.qtyPerBox ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pk_${idx}_qpb`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, qtyPerBox: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Box Dimensions</label>
                    <input
                      value={pk.boxDimensions}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, boxDimensions: v } : row)),
                        }));
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Net Wt (Kg)</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pk_${idx}_net`] ?? String(pk.netWeightKg ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pk_${idx}_net`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, netWeightKg: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Gross Wt (Kg)</label>
                    <input
                      type="text"
                      inputMode="decimal"
                      value={draftNums[`pk_${idx}_gross`] ?? String(pk.grossWeightKg ?? '')}
                      onChange={(e) => {
                        const raw = e.target.value;
                        setDraftNums((p) => ({ ...p, [`pk_${idx}_gross`]: raw }));
                        const v = Number(raw);
                        if (raw.trim() !== '' && Number.isFinite(v)) {
                          setData((prev) => ({
                            ...prev,
                            packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, grossWeightKg: v } : row)),
                          }));
                        }
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                </div>
                <div>
                  <label className="text-[10px] font-semibold">Packing Remark</label>
                  <input
                    value={pk.remark}
                    onChange={(e) => {
                      const v = e.target.value;
                      setData((prev) => ({
                        ...prev,
                        packingStandards: prev.packingStandards.map((row, r) => (r === idx ? { ...row, remark: v } : row)),
                      }));
                    }}
                    className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                  />
                </div>
              </div>
            ))}
            <button
              type="button"
              onClick={() =>
                setData((prev) => ({
                  ...prev,
                  packingStandards: [
                    ...prev.packingStandards,
                    { packingType: 'Wooden Crate', qtyPerBox: 25, boxDimensions: '36 x 24 x 24 inch', netWeightKg: 0, grossWeightKg: 0, remark: '' },
                  ],
                }))
              }
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] font-semibold"
            >
              <Plus className="w-3.5 h-3.5" /> Add Packing Standard
            </button>
          </div>
        )}

        {/* TAB 5: REVISION & DUAL DRAWING ATTACHMENTS */}
        {tab === 'REVISION' && (
          <div className="space-y-3 max-h-[52vh] overflow-y-auto pr-1">
            {data.revisions.map((rev, idx) => (
              <div key={idx} className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
                <div className="grid grid-cols-1 sm:grid-cols-4 gap-2">
                  <div>
                    <label className="text-[10px] font-semibold">Revision No.</label>
                    <input
                      value={rev.revNo}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          revisions: prev.revisions.map((row, r) => (r === idx ? { ...row, revNo: v } : row)),
                        }));
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono"
                    />
                  </div>
                  <div>
                    <label className="text-[10px] font-semibold">Revision Date</label>
                    <input
                      value={rev.revDate}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          revisions: prev.revisions.map((row, r) => (r === idx ? { ...row, revDate: v } : row)),
                        }));
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="text-[10px] font-semibold">Engineering Change Note</label>
                    <input
                      value={rev.changeRemark}
                      onChange={(e) => {
                        const v = e.target.value;
                        setData((prev) => ({
                          ...prev,
                          revisions: prev.revisions.map((row, r) => (r === idx ? { ...row, changeRemark: v } : row)),
                        }));
                      }}
                      className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                    />
                  </div>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <DriveAttachmentControl
                    label="Customer Drg. File (Google Drive)"
                    value={rev.customerDrgFile}
                    onChange={(url) =>
                      setData((prev) => ({
                        ...prev,
                        revisions: prev.revisions.map((row, r) => (r === idx ? { ...row, customerDrgFile: url } : row)),
                      }))
                    }
                    categoryPrefix="CustomerDrg"
                    refNo={`${item.itemCode || item.itemName}_${rev.revNo}`}
                  />
                  <DriveAttachmentControl
                    label="Company Drg. File (Google Drive)"
                    value={rev.companyDrgFile}
                    onChange={(url) =>
                      setData((prev) => ({
                        ...prev,
                        revisions: prev.revisions.map((row, r) => (r === idx ? { ...row, companyDrgFile: url } : row)),
                      }))
                    }
                    categoryPrefix="CompanyDrg"
                    refNo={`${item.itemCode || item.itemName}_${rev.revNo}`}
                  />
                </div>
              </div>
            ))}
            <button
              type="button"
              onClick={() => {
                const nextRev = `Rev ${String(data.revisions.length).padStart(2, '0')}`;
                setDrawingRev(nextRev);
                setData((prev) => ({
                  ...prev,
                  revisions: [
                    ...prev.revisions,
                    { revNo: nextRev, revDate: formatDmy(new Date()), changeRemark: '', customerDrgFile: '', companyDrgFile: '' },
                  ],
                }));
              }}
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] font-semibold"
            >
              <Plus className="w-3.5 h-3.5" /> Add Drawing Revision
            </button>
          </div>
        )}

        {/* TAB 6: INSPECTION PARAMETER CONTROL PLAN */}
        {tab === 'INSPECTION' && (
          <div className="space-y-3">
            <div className="grid grid-cols-2 sm:grid-cols-6 gap-2 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] items-end">
              <div className="sm:col-span-2">
                <label className="text-[10px] font-semibold">Inspection Characteristic *</label>
                <input
                  value={newParamName}
                  onChange={(e) => setNewParamName(e.target.value)}
                  placeholder="e.g. Bore ID / Seat Test"
                  className="w-full mt-0.5 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div>
                <label className="text-[10px] font-semibold">Nominal Spec</label>
                <input
                  value={newSpec}
                  onChange={(e) => setNewSpec(e.target.value)}
                  placeholder="e.g. 25.4 mm"
                  className="w-full mt-0.5 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div>
                <label className="text-[10px] font-semibold">Tolerance</label>
                <input
                  value={newTol}
                  onChange={(e) => setNewTol(e.target.value)}
                  placeholder="+/- 0.05 mm"
                  className="w-full mt-0.5 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div>
                <label className="text-[10px] font-semibold">Gauge / Method</label>
                <input
                  value={newCheckMethod}
                  onChange={(e) => setNewCheckMethod(e.target.value)}
                  className="w-full mt-0.5 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <button
                type="button"
                disabled={!newParamName.trim()}
                onClick={() => {
                  setData((prev) => ({
                    ...prev,
                    inspectionParams: [
                      ...prev.inspectionParams,
                      {
                        paramName: newParamName.trim(),
                        specification: newSpec.trim() || 'As per Drg',
                        tolerance: newTol.trim(),
                        checkMethod: newCheckMethod.trim() || 'Visual / Gauge',
                        sampleFreq: newSampleFreq.trim() || '5 Pcs / Lot',
                        stageName: newParamStage || prev.processes[0]?.processName || 'Final QC',
                        remark: '',
                      },
                    ],
                  }));
                  setNewParamName('');
                  setNewSpec('');
                  setNewTol('');
                }}
                className="inline-flex items-center justify-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
              >
                <Plus className="w-3.5 h-3.5" /> Add Param
              </button>
              <div className="sm:col-span-3">
                <label className="text-[10px] font-semibold">Sampling Frequency</label>
                <input
                  value={newSampleFreq}
                  onChange={(e) => setNewSampleFreq(e.target.value)}
                  className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div className="sm:col-span-3">
                <label className="text-[10px] font-semibold">Process Stage</label>
                <select
                  value={newParamStage}
                  onChange={(e) => setNewParamStage(e.target.value)}
                  className="w-full mt-0.5 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                >
                  {(data.processes.length ? data.processes.map((p) => p.processName) : processStages).map((s) => (
                    <option key={s} value={s}>{s}</option>
                  ))}
                </select>
              </div>
            </div>
            <div className="border border-[var(--gvpl-border)] rounded-lg overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]">
                  <tr>
                    <th className="p-2 text-left">Parameter</th>
                    <th className="p-2 text-left">Nominal Spec</th>
                    <th className="p-2 text-left">Tolerance</th>
                    <th className="p-2 text-left">Check Method / Gauge</th>
                    <th className="p-2 text-left">Sample Freq</th>
                    <th className="p-2 text-left">Stage</th>
                    <th className="p-2 text-right">Remove</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {data.inspectionParams.map((p, idx) => (
                    <tr key={idx}>
                      <td className="p-1.5">
                        <input
                          value={p.paramName}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, paramName: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-semibold"
                        />
                      </td>
                      <td className="p-1.5">
                        <input
                          value={p.specification}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, specification: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono"
                        />
                      </td>
                      <td className="p-1.5">
                        <input
                          value={p.tolerance}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, tolerance: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono"
                        />
                      </td>
                      <td className="p-1.5">
                        <input
                          value={p.checkMethod}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, checkMethod: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                      <td className="p-1.5">
                        <input
                          value={p.sampleFreq}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, sampleFreq: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        />
                      </td>
                      <td className="p-1.5">
                        <select
                          value={p.stageName}
                          onChange={(e) => {
                            const v = e.target.value;
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.map((row, r) => (r === idx ? { ...row, stageName: v } : row)),
                            }));
                          }}
                          className="w-full px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                        >
                          {Array.from(new Set([...(data.processes.length ? data.processes.map((pr) => pr.processName) : processStages), p.stageName].filter(Boolean))).map((s) => (
                            <option key={s} value={s}>{s}</option>
                          ))}
                        </select>
                      </td>
                      <td className="p-1.5 text-right">
                        <button
                          type="button"
                          onClick={() =>
                            setData((prev) => ({
                              ...prev,
                              inspectionParams: prev.inspectionParams.filter((_, i) => i !== idx),
                            }))
                          }
                          className="text-rose-600 p-1"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
