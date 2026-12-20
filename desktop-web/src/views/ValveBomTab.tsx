import React, { useMemo, useState } from 'react';
import { Edit2, GitBranch, Play, Plus, Trash2, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type BomDefinitionRecord, type PrcRecord } from '../types/erp';
import { explodeBomForPrc, parseBomLines, serializeBomLines, type BomLine } from '../lib/phase3Engines';
import { formatDmy } from '../lib/enterpriseEngines';
import { Modal } from '../components/UiPrimitives';
import { ItemDetailWorkbenchModal } from './ItemDetailWorkbenchModal';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const ValveBomTab: React.FC = () => {
  const { bomDefinitions, items, prcOrders, allStoreTxns, canWrite, isAdmin, saveRecord, deleteRecord, syncItemOperationalCounters, notify } = useErp();
  const [search, setSearch] = useState('');
  const [editBom, setEditBom] = useState<BomDefinitionRecord | null>(null);
  const [editorOpen, setEditorOpen] = useState(false);
  const [explodeBom, setExplodeBom] = useState<BomDefinitionRecord | null>(null);
  const [workbenchBom, setWorkbenchBom] = useState<BomDefinitionRecord | null>(null);
  const [selectedPrcId, setSelectedPrcId] = useState('');

  // Form state
  const [productName, setProductName] = useState('');
  const [productCode, setProductCode] = useState('');
  const [valveType, setValveType] = useState('Gate Valve');
  const [sizeRating, setSizeRating] = useState('2" 800# A105');
  const [drawingNo, setDrawingNo] = useState('GVPL-DWG-001');
  const [drawingRev, setDrawingRev] = useState('Rev 00');
  const [status, setStatus] = useState<'ACTIVE' | 'DRAFT' | 'OBSOLETE'>('ACTIVE');
  const [remark, setRemark] = useState('');
  const [lines, setLines] = useState<BomLine[]>([]);
  const [newPart, setNewPart] = useState('');
  const [newGrade, setNewGrade] = useState('SS 316');
  const [newQty, setNewQty] = useState('1');
  const [newCost, setNewCost] = useState('120');

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      bomDefinitions.filter(
        (b) =>
          !q ||
          b.parentItemName.toLowerCase().includes(q) ||
          b.parentItemCode.toLowerCase().includes(q) ||
          b.drawingNo.toLowerCase().includes(q) ||
          b.remark.toLowerCase().includes(q)
      ),
    [bomDefinitions, q]
  );

  const openEditor = (bom: BomDefinitionRecord | null) => {
    setEditBom(bom);
    setProductName(bom?.parentItemName || items.find((i) => i.itemType === 'FINISH_GOODS')?.itemName || '');
    setProductCode(bom?.parentItemCode || '');
    setValveType('Gate Valve');
    setSizeRating('');
    setDrawingNo(bom?.drawingNo || `GVPL-DWG-${String(bomDefinitions.length + 1).padStart(3, '0')}`);
    setDrawingRev(bom?.drawingRev || 'Rev 00');
    setStatus((bom?.status as 'ACTIVE' | 'DRAFT' | 'OBSOLETE') || 'ACTIVE');
    setRemark(bom?.remark || '');
    const parsed = parseBomLines(bom?.bomLinesJson);
    setLines(
      parsed.length > 0
        ? parsed
        : [
            { partCode: 'RM-BODY', partName: 'Forged A105 Valve Body', componentType: 'RAW_MATERIAL', materialGrade: 'ASTM A105', qtyPerValve: 1, uom: 'NOS', unitCost: 480, stageUsed: 'Cutting', remark: '' },
            { partCode: 'RM-BONNET', partName: 'Forged A105 Bonnet', componentType: 'RAW_MATERIAL', materialGrade: 'ASTM A105', qtyPerValve: 1, uom: 'NOS', unitCost: 260, stageUsed: 'Machining', remark: '' },
            { partCode: 'TR-STEM', partName: 'SS 410 Valve Stem & Trim Kit', componentType: 'CONSUMABLE', materialGrade: 'SS 410', qtyPerValve: 1, uom: 'SET', unitCost: 190, stageUsed: 'Assembly', remark: '' },
          ]
    );
    setEditorOpen(true);
  };

  const handleSaveBom = async () => {
    if (!productName.trim() || lines.length === 0) {
      notify('Enter Valve Product Name and at least one BOM component.', 'error');
      return;
    }
    const estCost = lines.reduce((s, l) => s + l.qtyPerValve * l.unitCost, 0);
    const matchedParent = items.find((i) => i.itemName.trim().toLowerCase() === productName.trim().toLowerCase());
    await saveRecord(
      FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
      editBom?.id || null,
      {
        parentItemId: matchedParent?.id || editBom?.parentItemId || '',
        parentItemCode: (productCode.trim() || matchedParent?.itemCode || '').toUpperCase(),
        parentItemName: productName.trim(),
        drawingNo: drawingNo.trim().toUpperCase(),
        drawingRev: drawingRev.trim(),
        revisionDate: editBom?.revisionDate || formatDmy(new Date()),
        bomLinesJson: serializeBomLines(lines),
        totalEstCost: estCost,
        status,
        remark: [valveType.trim(), sizeRating.trim(), remark.trim()].filter(Boolean).join(' | '),
      },
      'Item Master (Valve BOM)',
      `${productName.trim()} (${drawingNo.trim()})`
    );
    setEditorOpen(false);
    notify(`Saved Valve BOM ${drawingNo.trim()} (${drawingRev.trim()}).`, 'success');
  };

  const activePrcs = useMemo(
    () => prcOrders.filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED'),
    [prcOrders]
  );

  const targetPrc: PrcRecord | null = useMemo(
    () => activePrcs.find((p) => p.id === selectedPrcId) || activePrcs[0] || null,
    [activePrcs, selectedPrcId]
  );

  const exploded = useMemo(
    () => (explodeBom && targetPrc ? explodeBomForPrc(explodeBom, targetPrc.qty, items) : []),
    [explodeBom, targetPrc, items]
  );

  const handleIssueBomForPrc = async () => {
    if (!explodeBom || !targetPrc || exploded.length === 0) return;
    const today = formatDmy(new Date());
    let issued = 0;
    const createdTxns: Array<Record<string, unknown> & { id: string }> = [];
    const affectedItems: string[] = [];
    for (let i = 0; i < exploded.length; i++) {
      const row = exploded[i];
      const docNo = `BOM-ISS/${targetPrc.prcNo.slice(-8)}/${i + 1}`;
      const txnPayload = {
        txnType: 'RM_ISSUE',
        docNo,
        txnDate: today,
        partyName: targetPrc.customerName || 'Inhouse Production',
        poNo: '',
        prcNo: targetPrc.prcNo,
        itemName: row.line.partName,
        itemCategory: row.line.componentType,
        uom: row.line.uom || 'NOS',
        location: 'Main Store',
        rack: 'RM A-1',
        heatBatchNo: targetPrc.heatNo || '',
        qty: row.requiredQty,
        stockBefore: row.availableStock,
        price: row.line.unitCost,
        issuedTo: 'Production Floor',
        status: 'COMPLETED',
        remark: `Auto-issued from BOM ${explodeBom.drawingNo} (${explodeBom.drawingRev}) for ${targetPrc.prcNo}`,
      };
      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        null,
        txnPayload,
        'Store',
        docNo
      );
      createdTxns.push({ id: savedId || `bomiss_${Date.now()}_${i}`, memberUids: [], createdBy: '', ...txnPayload });
      if (row.line.partName?.trim()) {
        affectedItems.push(row.line.partName.trim());
      }
      issued++;
    }
    if (affectedItems.length > 0) {
      await syncItemOperationalCounters({
        storeTxns: [...(createdTxns as unknown as typeof allStoreTxns), ...allStoreTxns],
        reconcileStockItemNames: Array.from(new Set(affectedItems)),
      });
    }
    setExplodeBom(null);
    notify(`Issued ${issued} BOM materials from Store for ${targetPrc.prcNo}.`, 'success');
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <div>
          <h2 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
            <GitBranch className="w-4 h-4 text-[var(--gvpl-accent)]" /> Structured Multi-Level Valve BOM & Drawing Revisions
          </h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Define exact Body, Bonnet, Stem, Seat, Gasket & Packing BOM lines per drawing revision and explode 1-click into Store RM Issue for any PRC.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search valve, drawing no, size..."
            className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-56"
          />
          {canWrite && (
            <button
              type="button"
              onClick={() => openEditor(null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
            >
              <Plus className="w-3.5 h-3.5" /> Add Valve BOM
            </button>
          )}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
        {filtered.map((bom) => {
          const bomLines = parseBomLines(bom.bomLinesJson);
          return (
            <div key={bom.id} className="p-4 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <div className="font-bold text-sm text-[var(--gvpl-text)]">{bom.parentItemName}</div>
                  <div className="text-xs text-[var(--gvpl-text-sec)] font-mono">
                    {bom.drawingNo || '-'} ({bom.drawingRev}) | Code: {bom.parentItemCode || '-'}
                  </div>
                </div>
                <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${bom.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-700' : 'bg-amber-100 text-amber-700'}`}>
                  {bom.status}
                </span>
              </div>
              <div className="text-xs font-semibold text-[var(--gvpl-accent)]">
                {bomLines.length} Components | Est. Unit Cost: INR {fmt(bom.totalEstCost)}
              </div>
              <div className="rounded border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] text-[11px]">
                {bomLines.slice(0, 5).map((ln, idx) => (
                  <div key={idx} className="px-2.5 py-1 flex items-center justify-between">
                    <span>{ln.partName} <span className="text-slate-400">({ln.materialGrade || ln.componentType})</span></span>
                    <span className="font-mono">{ln.qtyPerValve} {ln.uom} | INR {fmt(ln.unitCost)}</span>
                  </div>
                ))}
              </div>
              <div className="flex items-center justify-between pt-1">
                <button
                  type="button"
                  onClick={() => {
                    const matched = activePrcs.find((p) => p.productName.toLowerCase() === bom.parentItemName.toLowerCase());
                    setSelectedPrcId(matched?.id || activePrcs[0]?.id || '');
                    setExplodeBom(bom);
                  }}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-700"
                >
                  <Play className="w-3.5 h-3.5" /> Explode for PRC & Issue Store RM
                </button>
                <div className="flex gap-1">
                  <button
                    type="button"
                    title="Open 6-Tab Item Workbench & PDFs"
                    onClick={() => setWorkbenchBom(bom)}
                    className="inline-flex items-center gap-1 px-2 py-1 rounded bg-teal-500/15 text-teal-700 dark:text-teal-300 text-[11px] font-semibold"
                  >
                    <Wrench className="w-3.5 h-3.5" /> Workbench
                  </button>
                  {canWrite && (
                    <button type="button" onClick={() => openEditor(bom)} className="p-1.5 rounded bg-amber-500/15 text-amber-600"><Edit2 className="w-3.5 h-3.5" /></button>
                  )}
                  {isAdmin && (
                    <button
                      type="button"
                      onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.BOM_DEFINITIONS, bom.id, 'Item Master (Valve BOM)', bom.drawingNo)}
                      className="p-1.5 rounded bg-rose-500/15 text-rose-600"
                    ><Trash2 className="w-3.5 h-3.5" /></button>
                  )}
                </div>
              </div>
            </div>
          );
        })}
        {filtered.length === 0 && (
          <div className="col-span-full p-8 text-center text-xs text-slate-400 bg-[var(--gvpl-card)] rounded-xl border border-[var(--gvpl-border)]">
            No Structured Valve BOM definitions found. Click Add Valve BOM to create one.
          </div>
        )}
      </div>

      <Modal open={editorOpen} onClose={() => setEditorOpen(false)} title={editBom ? 'Edit Valve BOM' : 'Create Structured Valve BOM'} maxWidthClass="max-w-2xl">
        <div className="space-y-3 text-xs">
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Finish Good Valve Name *</label>
              <input list="bom-fg-list" value={productName} onChange={(e) => setProductName(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <datalist id="bom-fg-list">{items.filter((i) => i.itemType === 'FINISH_GOODS').map((i) => <option key={i.id} value={i.itemName} />)}</datalist>
            </div>
            <div><label className="font-semibold">Valve Item Code</label><input value={productCode} onChange={(e) => setProductCode(e.target.value.toUpperCase())} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-4 gap-2">
            <div><label className="font-semibold">Valve Type</label><input value={valveType} onChange={(e) => setValveType(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Size & Rating</label><input value={sizeRating} onChange={(e) => setSizeRating(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Drawing No *</label><input value={drawingNo} onChange={(e) => setDrawingNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Revision</label><input value={drawingRev} onChange={(e) => setDrawingRev(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="space-y-1.5">
            <div className="font-bold">BOM Component Lines ({lines.length}) — Est. Cost: INR {fmt(lines.reduce((s, l) => s + l.qtyPerValve * l.unitCost, 0))}</div>
            <div className="border rounded divide-y">
              {lines.map((ln, idx) => (
                <div key={idx} className="px-2.5 py-1.5 flex items-center justify-between gap-2">
                  <span>{idx + 1}. <b>{ln.partName}</b> ({ln.materialGrade}) — {ln.qtyPerValve} {ln.uom} @ INR {fmt(ln.unitCost)}</span>
                  <button type="button" onClick={() => setLines(lines.filter((_, i) => i !== idx))} className="text-rose-600"><Trash2 className="w-3.5 h-3.5" /></button>
                </div>
              ))}
            </div>
            <div className="grid grid-cols-5 gap-2 pt-1">
              <input placeholder="Part Name" value={newPart} onChange={(e) => setNewPart(e.target.value)} className="col-span-2 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <input placeholder="Grade" value={newGrade} onChange={(e) => setNewGrade(e.target.value)} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <input placeholder="Qty" value={newQty} onChange={(e) => setNewQty(e.target.value)} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <input placeholder="Rate INR" value={newCost} onChange={(e) => setNewCost(e.target.value)} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
            </div>
            <button
              type="button"
              disabled={!newPart.trim()}
              onClick={() => {
                setLines([
                  ...lines,
                  {
                    partCode: `PRT-${lines.length + 1}`,
                    partName: newPart.trim(),
                    componentType: 'RAW_MATERIAL',
                    materialGrade: newGrade.trim(),
                    qtyPerValve: Math.max(0.01, Number(newQty) || 1),
                    uom: 'NOS',
                    unitCost: Math.max(0, Number(newCost) || 0),
                    stageUsed: 'Assembly',
                    remark: '',
                  },
                ]);
                setNewPart('');
              }}
              className="px-2.5 py-1 rounded border border-blue-400 text-blue-700 font-semibold disabled:opacity-50"
            >
              + Add Component Line
            </button>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Status</label>
              <select value={status} onChange={(e) => setStatus(e.target.value as 'ACTIVE' | 'DRAFT' | 'OBSOLETE')} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="ACTIVE">ACTIVE</option>
                <option value="DRAFT">DRAFT</option>
                <option value="OBSOLETE">OBSOLETE</option>
              </select>
            </div>
            <div><label className="font-semibold">Engineering Notes</label><input value={remark} onChange={(e) => setRemark(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setEditorOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button type="button" onClick={() => void handleSaveBom()} className="px-4 py-1.5 rounded bg-blue-600 text-white font-semibold">Save Valve BOM</button>
          </div>
        </div>
      </Modal>

      <Modal open={explodeBom !== null} onClose={() => setExplodeBom(null)} title={`BOM Explosion — ${explodeBom?.drawingNo || ''}`} maxWidthClass="max-w-xl">
        <div className="space-y-3 text-xs">
          <div>
            <label className="font-semibold">Target Active PRC Batch</label>
            <select value={targetPrc?.id || ''} onChange={(e) => setSelectedPrcId(e.target.value)} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
              {activePrcs.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.prcNo} — {p.productName} (Qty {p.qty} NOS)
                </option>
              ))}
            </select>
          </div>
          <div className="border rounded divide-y">
            {exploded.map((r, i) => (
              <div key={i} className={`px-3 py-2 flex items-center justify-between ${r.shortageQty > 0 ? 'bg-rose-50 dark:bg-rose-950/20' : 'bg-emerald-50/50 dark:bg-emerald-950/10'}`}>
                <div>
                  <div className="font-bold">{r.line.partName}</div>
                  <div className="text-[11px] text-slate-500">Stage: {r.line.stageUsed} | Grade: {r.line.materialGrade || '-'}</div>
                </div>
                <div className="text-right font-mono">
                  <div>Req: <b>{r.requiredQty} {r.line.uom}</b></div>
                  <div className={r.shortageQty > 0 ? 'text-rose-600 font-bold' : 'text-emerald-700'}>
                    Avail: {r.availableStock} | Short: {r.shortageQty}
                  </div>
                </div>
              </div>
            ))}
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setExplodeBom(null)} className="px-3 py-1.5 rounded border border-slate-300">Close</button>
            <button type="button" disabled={!targetPrc || exploded.length === 0} onClick={() => void handleIssueBomForPrc()} className="px-4 py-1.5 rounded bg-emerald-600 text-white font-semibold disabled:opacity-50">
              Auto-Issue Store RM for PRC
            </button>
          </div>
        </div>
      </Modal>
      <ItemDetailWorkbenchModal
        open={workbenchBom !== null}
        item={
          workbenchBom
            ? items.find(
                (i) =>
                  i.id === workbenchBom.parentItemId ||
                  i.itemName.trim().toLowerCase() === workbenchBom.parentItemName.trim().toLowerCase()
              ) || {
                id: workbenchBom.parentItemId || '',
                itemType: 'FINISH_GOODS',
                itemCode: workbenchBom.parentItemCode,
                itemName: workbenchBom.parentItemName,
                category: 'Valves',
                materialGrade: '',
                groupName: '',
                uom: 'NOS',
                hsnCode: '84818030',
                gstPercent: 18,
                price: workbenchBom.totalEstCost || 0,
                weightKg: 0,
                minStockQty: 0,
                stockQty: 0,
                wipQty: 0,
                demandQty: 0,
                poQty: 0,
                pendingQcQty: 0,
                mfgStatus: 'Inhouse',
                enquiryStatus: 'EXISTING',
                customerName: '',
                makeBrand: 'GVPL',
                packingType: '',
                remark: workbenchBom.remark || '',
                bomSummary: '',
                imageThumb: '',
                memberUids: [],
                createdBy: '',
              }
            : null
        }
        existingBom={workbenchBom}
        onClose={() => setWorkbenchBom(null)}
      />
    </div>
  );
};
