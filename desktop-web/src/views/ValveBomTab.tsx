import React, { useMemo, useState } from 'react';
import { Edit2, GitBranch, Layers, Play, Plus, Trash2, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { FIRESTORE_COLLECTIONS, type BomDefinitionRecord, type PrcRecord } from '../types/erp';
import { parseBomLines, serializeBomLines, type BomLine } from '../lib/phase3Engines';
import { evaluateBomPrcIssue, nextSequentialCode, validateValveBom } from '../lib/itemValidation';
import { buildDefaultPrcMaterials, serializePrcRequiredMaterials } from '../data/productionCatalog';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { formatDmy } from '../lib/enterpriseEngines';
import {
  extractEngineeringBoms,
  extractRoutingStepsFromBom,
  parseMultiLevelHeaderMeta,
  type MultiLevelBomHeaderMeta,
  type MultiLevelBomStep,
} from '../lib/mrpAndBomTreeEngine';
import { evaluateMultiLevelBomRollup } from '../lib/bomRollupEngine';
import { FixedDecimal } from '../lib/fixedDecimal';
import { Modal } from '../components/UiPrimitives';
import { EnterpriseBomTreeModal } from '../components/EnterpriseBomTreeModal';
import { ItemDetailWorkbenchModal } from './ItemDetailWorkbenchModal';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const fmt3 = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

export const ValveBomTab: React.FC = () => {
  const {
    bomDefinitions,
    items,
    allPrcOrders,
    allStoreTxns,
    financialYear,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    syncItemOperationalCounters,
    notify,
  } = useErp();
  const canWriteItem = canWriteModule('Item Master');
  const canModifyItem = canModifyModule('Item Master');
  const canDeleteItem = canDeleteModule('Item Master');
  const canIssueBom =
    canWriteModule('Store') || canWriteModule('Production') || canModifyModule('Production');
  const [search, setSearch] = useState('');
  const [editBom, setEditBom] = useState<BomDefinitionRecord | null>(null);
  const [editorOpen, setEditorOpen] = useState(false);
  const [explodeBom, setExplodeBom] = useState<BomDefinitionRecord | null>(null);
  const [workbenchBom, setWorkbenchBom] = useState<BomDefinitionRecord | null>(null);
  const [treeBom, setTreeBom] = useState<BomDefinitionRecord | null>(null);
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
  const [newChildBomId, setNewChildBomId] = useState('');
  const [editorError, setEditorError] = useState<string | null>(null);
  const [newGrade, setNewGrade] = useState('');
  const [newQty, setNewQty] = useState('1');
  const [newCost, setNewCost] = useState('');
  const [newScrapPct, setNewScrapPct] = useState('0');
  const [newUnitWeight, setNewUnitWeight] = useState('');
  const [headerMeta, setHeaderMeta] = useState<MultiLevelBomHeaderMeta>(() => parseMultiLevelHeaderMeta(null));
  const [routingSteps, setRoutingSteps] = useState<MultiLevelBomStep[]>([]);
  const [newStepName, setNewStepName] = useState('');
  const [newStepWc, setNewStepWc] = useState('In-House Machine Shop');
  const [newStepExec, setNewStepExec] = useState<'INSIDE' | 'SUBCONTRACT'>('INSIDE');
  const [newStepQc, setNewStepQc] = useState(false);
  const [newStepLt, setNewStepLt] = useState('1');
  const [newStepCost, setNewStepCost] = useState('0');

  const engineeringBoms = useMemo(() => extractEngineeringBoms(bomDefinitions), [bomDefinitions]);

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      engineeringBoms.filter(
        (b) =>
          !q ||
          b.parentItemName.toLowerCase().includes(q) ||
          b.parentItemCode.toLowerCase().includes(q) ||
          b.drawingNo.toLowerCase().includes(q) ||
          b.remark.toLowerCase().includes(q)
      ),
    [engineeringBoms, q]
  );

  const openEditor = (bom: BomDefinitionRecord | null) => {
    setEditorError(null);
    setEditBom(bom);
    setProductName(bom?.parentItemName || '');
    setProductCode(bom?.parentItemCode || '');
    const remarkParts = (bom?.remark || '').split('|').map((s) => s.trim());
    setValveType(bom ? remarkParts[0] || '' : '');
    setSizeRating(bom ? remarkParts[1] || '' : '');
    setRemark(bom ? remarkParts.slice(2).join(' | ') : '');
    setDrawingNo(
      bom?.drawingNo ||
        nextSequentialCode(
          'GVPL-DWG',
          engineeringBoms.map((b) => b.drawingNo),
          1
        )
    );
    setDrawingRev(bom?.drawingRev || 'Rev 00');
    setStatus((bom?.status as 'ACTIVE' | 'DRAFT' | 'OBSOLETE') || 'ACTIVE');
    setLines(bom ? parseBomLines(bom.bomLinesJson) : []);
    const matchedItem = bom
      ? items.find((i) => i.itemName.trim().toLowerCase() === bom.parentItemName.trim().toLowerCase()) || null
      : null;
    setHeaderMeta(parseMultiLevelHeaderMeta(bom));
    setRoutingSteps(bom ? extractRoutingStepsFromBom(bom, matchedItem) : []);
    setNewPart('');
    setNewChildBomId('');
    setNewGrade('');
    setNewQty('1');
    setNewCost('');
    setNewScrapPct('0');
    setNewUnitWeight('');
    setNewStepName('');
    setNewStepWc('In-House Machine Shop');
    setNewStepExec('INSIDE');
    setNewStepQc(false);
    setNewStepLt('1');
    setNewStepCost('0');
    setEditorOpen(true);
  };

  const bomValidation = useMemo(
    () =>
      validateValveBom({
        parentItemName: productName,
        parentItemCode: productCode,
        drawingNo,
        drawingRev,
        status,
        remark: [valveType.trim(), sizeRating.trim(), remark.trim()].filter(Boolean).join(' | '),
        lines,
        editingId: editBom?.id || null,
        existingBoms: engineeringBoms,
      }),
    [productName, productCode, drawingNo, drawingRev, status, valveType, sizeRating, remark, lines, editBom, engineeringBoms]
  );

  const handleSaveBom = async () => {
    if (!bomValidation.isValid) {
      setEditorError(bomValidation.hardErrors.join(' '));
      notify(bomValidation.hardErrors[0], 'error');
      return;
    }
    const norm = bomValidation.normalized;
    const matchedParent = items.find((i) => i.itemName.trim().toLowerCase() === norm.parentItemName.toLowerCase());
    let wbObj: Record<string, unknown> = {};
    if (editBom?.workbenchJson) {
      try {
        wbObj = JSON.parse(editBom.workbenchJson) as Record<string, unknown>;
      } catch {
        wbObj = {};
      }
    }
    wbObj.multiLevelHeader = {
      ...headerMeta,
      bomNumber: headerMeta.bomNumber.trim() || `BOM-${norm.drawingNo}`,
      gadRef: headerMeta.gadRef.trim() || norm.drawingNo,
    };
    wbObj.routingSteps = routingSteps.map((s, idx) => ({ ...s, seq: idx + 1 }));
    await saveRecord(
      FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
      editBom?.id || null,
      {
        parentItemId: matchedParent?.id || editBom?.parentItemId || '',
        parentItemCode: norm.parentItemCode || matchedParent?.itemCode || '',
        parentItemName: norm.parentItemName,
        drawingNo: norm.drawingNo,
        drawingRev: norm.drawingRev,
        revisionDate: editBom?.revisionDate || formatDmy(new Date()),
        bomLinesJson: serializeBomLines(lines),
        workbenchJson: JSON.stringify(wbObj).slice(0, 63500),
        totalEstCost: norm.totalEstCost,
        status: norm.status,
        remark: norm.remark,
      },
      'Item Master (Valve BOM)',
      `${norm.parentItemName} (${norm.drawingNo})`
    );
    setEditorError(null);
    setEditorOpen(false);
  };

  const activePrcs = useMemo(
    () => allPrcOrders.filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED'),
    [allPrcOrders]
  );

  const targetPrc: PrcRecord | null = useMemo(
    () => activePrcs.find((p) => p.id === selectedPrcId) || activePrcs[0] || null,
    [activePrcs, selectedPrcId]
  );

  const issueEval = useMemo(
    () =>
      explodeBom
        ? evaluateBomPrcIssue({
            bom: explodeBom,
            prc: targetPrc,
            items,
            storeTxns: allStoreTxns,
            hasStoreWrite: canIssueBom,
          })
        : null,
    [explodeBom, targetPrc, items, allStoreTxns, canIssueBom]
  );

  const exploded = issueEval?.exploded || [];

  const handleIssueBomForPrc = async () => {
    if (!explodeBom || !targetPrc || !issueEval?.canIssue) {
      if (issueEval?.hardError) notify(issueEval.hardError, 'error');
      return;
    }
    const today = formatDmy(new Date());
    let issued = 0;
    let totalIssuedQty = 0;
    const createdTxns: Array<Record<string, unknown> & { id: string }> = [];
    const createdDocNos = allStoreTxns.map((t) => t.docNo);
    const affectedItems: string[] = [];
    const prcMatLines = buildDefaultPrcMaterials(targetPrc, items, bomDefinitions).map((l) => ({ ...l }));

    const pendingRows = exploded.filter((row) => row.requiredQty > 0.001);
    if (pendingRows.length === 0) {
      notify(`All BOM components are already issued for ${targetPrc.prcNo}.`, 'info');
      return;
    }

    for (let i = 0; i < pendingRows.length; i++) {
      const row = pendingRows[i];
      const docNo = nextFyScopedDocNo('BOM-ISS', financialYear, createdDocNos, 3);
      createdDocNos.push(docNo);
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
      const matIdx = prcMatLines.findIndex(
        (m) => m.itemName.trim().toLowerCase() === row.line.partName.trim().toLowerCase()
      );
      if (matIdx >= 0) {
        prcMatLines[matIdx] = {
          ...prcMatLines[matIdx],
          issuedQty: Math.round((Number(prcMatLines[matIdx].issuedQty || 0) + Number(row.requiredQty || 0)) * 1000) / 1000,
        };
      } else {
        prcMatLines.push({
          itemName: row.line.partName.trim(),
          itemCode: row.line.partCode || '',
          itemType: row.line.componentType || 'RAW_MATERIAL',
          uom: row.line.uom || 'NOS',
          qtyPerPc: Math.round((Number(row.line.qtyPerValve) || 0) * 1000) / 1000,
          requiredQty: Math.round((Number(row.requiredQty) || 0) * 1000) / 1000,
          issuedQty: Math.round((Number(row.requiredQty) || 0) * 1000) / 1000,
          heatBatchNo: targetPrc.heatNo || '',
          requiredInProcess: targetPrc.currentStage || 'Cutting',
          remark: `Issued via BOM ${explodeBom.drawingNo}`,
        });
      }
      totalIssuedQty += Number(row.requiredQty || 0);
      issued++;
    }

    const updatedMatJson = serializePrcRequiredMaterials(prcMatLines);
    const newIssuedTotal = Math.round((Number(targetPrc.issuedQty || 0) + totalIssuedQty) * 1000) / 1000;
    if (targetPrc.id) {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        targetPrc.id,
        {
          requiredMaterialsJson: updatedMatJson,
          issuedQty: newIssuedTotal,
        },
        'Production',
        targetPrc.prcNo
      );
    }
    const updatedPrcs = allPrcOrders.map((p) =>
      p.id === targetPrc.id ? { ...p, requiredMaterialsJson: updatedMatJson, issuedQty: newIssuedTotal } : p
    );
    const seenTxnIds = new Set<string>();
    const mergedTxns = [...(createdTxns as unknown as typeof allStoreTxns), ...allStoreTxns].filter((t) => {
      if (!t.id || seenTxnIds.has(t.id)) return false;
      seenTxnIds.add(t.id);
      return true;
    });
    await syncItemOperationalCounters({
      prcOrders: updatedPrcs,
      storeTxns: mergedTxns,
      reconcileStockItemNames: Array.from(new Set(affectedItems)),
    });
    setExplodeBom(null);
    notify(`Issued ${issued} remaining BOM component(s) from Store for ${targetPrc.prcNo}.`, 'success');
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
          {canWriteItem && (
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
          const rollup = evaluateMultiLevelBomRollup({
            rootItemName: bom.parentItemName,
            rootQty: 1,
            items,
            bomDefinitions,
          });
          return (
            <div key={bom.id} className="p-4 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <div className="font-bold text-sm text-[var(--gvpl-text)]">{bom.parentItemName}</div>
                  <div className="text-xs text-[var(--gvpl-text-sec)] font-mono">
                    {bom.drawingNo || '-'} ({bom.drawingRev}) | Code: {bom.parentItemCode || '-'}
                  </div>
                </div>
                <div className="flex items-center gap-1.5">
                  {rollup.hasCycle && (
                    <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-rose-600 text-white">CYCLE</span>
                  )}
                  <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${bom.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-700' : 'bg-amber-100 text-amber-700'}`}>
                    {bom.status}
                  </span>
                </div>
              </div>
              <div className="text-xs font-semibold text-[var(--gvpl-accent)] font-mono tabular-nums">
                {bomLines.length} Components | Roll-Up: INR {fmt(rollup.totalCost > 0 ? rollup.totalCost : bom.totalEstCost)} | Net Wt: {fmt3(rollup.netWeightKg)} kg
                {rollup.grossWeightKg !== rollup.netWeightKg ? ` (${fmt3(rollup.grossWeightKg)} kg gross)` : ''}
              </div>
              <div className="rounded border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] text-[11px]">
                {bomLines.slice(0, 5).map((ln, idx) => (
                  <div key={idx} className="px-2.5 py-1 flex items-center justify-between gap-2">
                    <span>
                      {ln.partName} <span className="text-slate-400">({ln.materialGrade || ln.componentType})</span>
                      {Number(ln.scrapAllowancePct || 0) > 0 ? (
                        <span className="ml-1 text-amber-600 font-mono">+{ln.scrapAllowancePct}% scrap</span>
                      ) : null}
                    </span>
                    <span className="font-mono tabular-nums">{ln.qtyPerValve} {ln.uom} | INR {fmt(ln.unitCost)}</span>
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
                <div className="flex flex-wrap gap-1">
                  <button
                    type="button"
                    title="View Multi-Level BOM Tree & Routing"
                    onClick={() => setTreeBom(bom)}
                    className="inline-flex items-center gap-1 px-2 py-1 rounded bg-violet-500/15 text-violet-700 dark:text-violet-300 text-[11px] font-semibold"
                  >
                    <Layers className="w-3.5 h-3.5" /> Multi-Level Tree
                  </button>
                  <button
                    type="button"
                    title="Open 6-Tab Item Workbench & PDFs"
                    onClick={() => setWorkbenchBom(bom)}
                    className="inline-flex items-center gap-1 px-2 py-1 rounded bg-teal-500/15 text-teal-700 dark:text-teal-300 text-[11px] font-semibold"
                  >
                    <Wrench className="w-3.5 h-3.5" /> Workbench
                  </button>
                  {canModifyItem && (
                    <button type="button" onClick={() => openEditor(bom)} className="p-1.5 rounded bg-amber-500/15 text-amber-600"><Edit2 className="w-3.5 h-3.5" /></button>
                  )}
                  {canDeleteItem && (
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
          {editorError && (
            <div className="px-3 py-2 rounded border border-rose-400/50 bg-rose-50 dark:bg-rose-950/30 text-rose-700 dark:text-rose-200 font-medium">
              {editorError}
            </div>
          )}
          {!editorError && bomValidation.softWarnings.length > 0 && (
            <div className="px-3 py-2 rounded border border-amber-400/50 bg-amber-50 dark:bg-amber-950/30 text-amber-800 dark:text-amber-200">
              {bomValidation.softWarnings.join(' • ')}
            </div>
          )}
          <div className="grid grid-cols-2 gap-2">
            <div>
              <label className="font-semibold">Finish Good Valve Name *</label>
              <input list="bom-fg-list" value={productName} onChange={(e) => { setProductName(e.target.value); setEditorError(null); }} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <datalist id="bom-fg-list">{items.filter((i) => i.itemType === 'FINISH_GOODS').map((i) => <option key={i.id} value={i.itemName} />)}</datalist>
            </div>
            <div><label className="font-semibold">Valve Item Code</label><input value={productCode} onChange={(e) => setProductCode(e.target.value.toUpperCase())} className="w-full mt-1 px-2.5 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-4 gap-2">
            <div><label className="font-semibold">Valve Type</label><input value={valveType} onChange={(e) => setValveType(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Size & Rating</label><input value={sizeRating} onChange={(e) => setSizeRating(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Drawing No *</label><input value={drawingNo} onChange={(e) => { setDrawingNo(e.target.value.toUpperCase()); setEditorError(null); }} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Revision</label><input value={drawingRev} onChange={(e) => { setDrawingRev(e.target.value); setEditorError(null); }} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="space-y-1.5">
            <div className="font-bold font-mono tabular-nums">
              BOM Component Lines ({lines.length}) — Direct Est. Cost: INR{' '}
              {fmt(
                lines
                  .reduce((sum, l) => {
                    const eff = FixedDecimal.from(l.qtyPerValve).mul(
                      FixedDecimal.ONE.add(FixedDecimal.from(l.scrapAllowancePct || 0).div(100, 12))
                    );
                    return sum.add(eff.mul(FixedDecimal.from(l.unitCost || 0)));
                  }, FixedDecimal.ZERO)
                  .toNumber(2)
              )}
            </div>
            <div className="border rounded divide-y">
              {lines.length === 0 && (
                <div className="px-3 py-3 text-[11px] text-slate-400">No components added yet. Pick from Item Master below or type a part name.</div>
              )}
              {lines.map((ln, idx) => (
                <div key={idx} className="px-2.5 py-1.5 flex items-center justify-between gap-2">
                  <span>
                    {idx + 1}. <b>{ln.partName}</b> ({ln.materialGrade || ln.componentType}) — {ln.qtyPerValve} {ln.uom} @ INR {fmt(ln.unitCost)}
                    {Number(ln.scrapAllowancePct || 0) > 0 ? ` (+${ln.scrapAllowancePct}% scrap)` : ''}
                    {Number(ln.unitWeightKg || 0) > 0 ? ` | ${fmt3(Number(ln.unitWeightKg))} ${ln.weightUom || 'KG'}` : ''}
                  </span>
                  <button type="button" aria-label={`Remove ${ln.partName}`} onClick={() => setLines(lines.filter((_, i) => i !== idx))} className="text-rose-600 p-1"><Trash2 className="w-3.5 h-3.5" /></button>
                </div>
              ))}
            </div>
            <datalist id="bom-part-list">
              {items.filter((i) => i.itemType !== 'PRODUCT_GROUP' && i.itemType !== 'FINISH_GOODS').map((i) => (
                <option key={i.id} value={i.itemName} />
              ))}
            </datalist>
            <div className="grid grid-cols-2 sm:grid-cols-7 gap-2 pt-1">
              <input
                list="bom-part-list"
                placeholder="Part Name (pick or type)"
                value={newPart}
                onChange={(e) => {
                  const val = e.target.value;
                  setNewPart(val);
                  const matched = items.find((i) => i.itemName.toLowerCase() === val.trim().toLowerCase());
                  if (matched) {
                    setNewGrade(matched.materialGrade || '');
                    setNewCost(matched.price > 0 ? String(matched.price) : '');
                    setNewUnitWeight(matched.weightKg > 0 ? String(matched.weightKg) : '');
                  }
                  setEditorError(null);
                }}
                className="col-span-2 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <input placeholder="Grade" value={newGrade} onChange={(e) => setNewGrade(e.target.value)} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" />
              <input placeholder="Qty" value={newQty} onChange={(e) => { setNewQty(e.target.value); setEditorError(null); }} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono tabular-nums" />
              <input placeholder="Rate INR" value={newCost} onChange={(e) => { setNewCost(e.target.value); setEditorError(null); }} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono tabular-nums" />
              <input placeholder="Scrap %" title="Scrap Allowance %" value={newScrapPct} onChange={(e) => { setNewScrapPct(e.target.value); setEditorError(null); }} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono tabular-nums" />
              <input placeholder="Wt kg" title="Unit Weight (kg)" value={newUnitWeight} onChange={(e) => { setNewUnitWeight(e.target.value); setEditorError(null); }} className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono tabular-nums" />
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-1">
              <select
                value={newChildBomId}
                onChange={(e) => setNewChildBomId(e.target.value)}
                className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="">-- Direct Purchase / No Child Sub-Assembly BOM --</option>
                {engineeringBoms
                  .filter((b) => b.id !== editBom?.id && b.status !== 'OBSOLETE')
                  .map((b) => (
                    <option key={b.id} value={b.id}>
                      Sub-Assembly BOM: {b.parentItemName} ({b.drawingNo})
                    </option>
                  ))}
              </select>
              <button
                type="button"
                onClick={() => {
                  const part = newPart.trim();
                  const qty = Number(newQty.trim());
                  const cost = newCost.trim() === '' ? 0 : Number(newCost.trim());
                  const scrap = newScrapPct.trim() === '' ? 0 : Number(newScrapPct.trim());
                  const unitWt = newUnitWeight.trim() === '' ? 0 : Number(newUnitWeight.trim());
                  if (!part) {
                    setEditorError('Enter a Part Name before adding.');
                    return;
                  }
                  if (lines.some((l) => l.partName.trim().toLowerCase() === part.toLowerCase())) {
                    setEditorError(`"${part}" is already added to this BOM.`);
                    return;
                  }
                  if (!Number.isFinite(qty) || qty <= 0) {
                    setEditorError('Qty per Valve must be a positive number.');
                    return;
                  }
                  if (!Number.isFinite(cost) || cost < 0) {
                    setEditorError('Rate cannot be negative.');
                    return;
                  }
                  if (!Number.isFinite(scrap) || scrap < 0 || scrap > 100) {
                    setEditorError('Scrap Allowance (%) must be between 0 and 100.');
                    return;
                  }
                  if (!Number.isFinite(unitWt) || unitWt < 0) {
                    setEditorError('Unit Weight (kg) cannot be negative.');
                    return;
                  }
                  const matched = items.find((i) => i.itemName.trim().toLowerCase() === part.toLowerCase());
                  setLines([
                    ...lines,
                    {
                      partCode: matched?.itemCode || `PRT-${lines.length + 1}`,
                      partName: part,
                      componentType:
                        matched?.itemType === 'SEMI_FINISH' ||
                        matched?.itemType === 'CONSUMABLE' ||
                        matched?.itemType === 'PACKING_MATERIAL'
                          ? matched.itemType
                          : newChildBomId
                          ? 'SEMI_FINISH'
                          : 'RAW_MATERIAL',
                      materialGrade: newGrade.trim() || matched?.materialGrade || '',
                      qtyPerValve: qty,
                      uom: matched?.uom || 'NOS',
                      unitCost: cost,
                      stageUsed: 'Assembly',
                      remark: '',
                      childBomId: newChildBomId || undefined,
                      scrapAllowancePct: scrap,
                      unitWeightKg: unitWt,
                      weightUom: 'KG',
                    },
                  ]);
                  setNewPart('');
                  setNewChildBomId('');
                  setNewGrade('');
                  setNewQty('1');
                  setNewCost('');
                  setNewScrapPct('0');
                  setNewUnitWeight('');
                  setEditorError(null);
                }}
                className="px-2.5 py-1 rounded border border-blue-400 text-blue-700 font-semibold"
              >
                + Add Component Line
              </button>
            </div>
          </div>

          <div className="p-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-900/40 space-y-2">
            <div className="font-bold">Multi-Level BOM Governance &amp; Lead Time</div>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
              <div>
                <label className="font-semibold">BOM Number</label>
                <input
                  value={headerMeta.bomNumber}
                  onChange={(e) => setHeaderMeta({ ...headerMeta, bomNumber: e.target.value.toUpperCase() })}
                  className="w-full mt-1 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono"
                />
              </div>
              <div>
                <label className="font-semibold">BOM Type</label>
                <select
                  value={headerMeta.bomType}
                  onChange={(e) =>
                    setHeaderMeta({ ...headerMeta, bomType: e.target.value as MultiLevelBomHeaderMeta['bomType'] })
                  }
                  className="w-full mt-1 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                >
                  <option value="MAIN_VALVE">MAIN_VALVE</option>
                  <option value="SUB_ASSEMBLY">SUB_ASSEMBLY</option>
                  <option value="MACHINING">MACHINING</option>
                </select>
              </div>
              <div>
                <label className="font-semibold">GAD / QAP Ref</label>
                <input
                  value={headerMeta.qapRef}
                  onChange={(e) => setHeaderMeta({ ...headerMeta, qapRef: e.target.value })}
                  placeholder="QAP-GVPL-01"
                  className="w-full mt-1 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                />
              </div>
              <div>
                <label className="font-semibold">Lead Time (Days)</label>
                <input
                  type="number"
                  min={1}
                  value={headerMeta.leadTimeDays}
                  onChange={(e) =>
                    setHeaderMeta({ ...headerMeta, leadTimeDays: Math.max(1, Number(e.target.value) || 7) })
                  }
                  className="w-full mt-1 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono"
                />
              </div>
            </div>
          </div>

          <div className="p-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-900/40 space-y-2">
            <div className="font-bold">Process Routing Operations ({routingSteps.length})</div>
            {routingSteps.map((st, idx) => (
              <div key={`${st.processNo}_${idx}`} className="flex items-center justify-between gap-2 px-2 py-1 rounded bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700">
                <span>
                  <b className="font-mono">{st.processNo}</b> {st.processName} ({st.workCenter}) — <b>{st.executionType}</b> | {st.leadTimeDays}d | INR {st.processCost}
                </span>
                <button
                  type="button"
                  onClick={() => setRoutingSteps(routingSteps.filter((_, i) => i !== idx))}
                  className="text-rose-600"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            ))}
            <div className="grid grid-cols-2 sm:grid-cols-6 gap-1.5 items-center">
              <input
                placeholder="Operation (e.g. CNC Turning)"
                value={newStepName}
                onChange={(e) => setNewStepName(e.target.value)}
                className="col-span-2 px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <select
                value={newStepExec}
                onChange={(e) => setNewStepExec(e.target.value as 'INSIDE' | 'SUBCONTRACT')}
                className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              >
                <option value="INSIDE">INSIDE</option>
                <option value="SUBCONTRACT">SUBCONTRACT</option>
              </select>
              <input
                placeholder="Days"
                type="number"
                min={1}
                value={newStepLt}
                onChange={(e) => setNewStepLt(e.target.value)}
                className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <input
                placeholder="Cost INR"
                type="number"
                min={0}
                value={newStepCost}
                onChange={(e) => setNewStepCost(e.target.value)}
                className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
              />
              <button
                type="button"
                onClick={() => {
                  const pName = newStepName.trim();
                  if (!pName) return;
                  const idx = routingSteps.length + 1;
                  setRoutingSteps([
                    ...routingSteps,
                    {
                      seq: idx,
                      processNo: `OP-${String(idx).padStart(2, '0')}`,
                      processName: pName,
                      workCenter: newStepExec === 'SUBCONTRACT' ? 'Approved Subcontractor' : newStepWc.trim() || 'In-House Machine Shop',
                      executionType: newStepExec,
                      requiresQcInspection: newStepQc,
                      leadTimeDays: Math.max(1, Number(newStepLt) || 1),
                      processCost: Math.max(0, Number(newStepCost) || 0),
                    },
                  ]);
                  setNewStepName('');
                  setNewStepCost('0');
                }}
                className="px-2 py-1 rounded border border-indigo-400 text-indigo-700 font-semibold"
              >
                + Op
              </button>
            </div>
            <label className="inline-flex items-center gap-1.5 text-[11px]">
              <input type="checkbox" checked={newStepQc} onChange={(e) => setNewStepQc(e.target.checked)} />
              Requires QC Inspection Gate on this Operation
            </label>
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
          {issueEval?.hardError && (
            <div className="px-3 py-2 rounded border border-rose-400/50 bg-rose-50 dark:bg-rose-950/30 text-rose-700 dark:text-rose-200 font-medium">
              {issueEval.hardError}
            </div>
          )}
          {issueEval && issueEval.warnings.length > 0 && (
            <div className="px-3 py-2 rounded border border-amber-400/50 bg-amber-50 dark:bg-amber-950/30 text-amber-800 dark:text-amber-200 space-y-0.5">
              {issueEval.warnings.map((w, idx) => (
                <div key={idx}>{w}</div>
              ))}
            </div>
          )}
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
            <button type="button" disabled={!issueEval?.canIssue} onClick={() => void handleIssueBomForPrc()} className="px-4 py-1.5 rounded bg-emerald-600 text-white font-semibold disabled:opacity-50">
              {issueEval && issueEval.alreadyIssuedCount > 0 ? 'Issue Remaining RM' : 'Confirm & Issue RM'}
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
      <EnterpriseBomTreeModal
        open={treeBom !== null}
        onClose={() => setTreeBom(null)}
        rootItemName={treeBom?.parentItemName || ''}
        items={items}
        bomDefinitions={bomDefinitions}
      />
    </div>
  );
};
