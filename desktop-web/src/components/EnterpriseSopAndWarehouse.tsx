import React, { useMemo, useState } from 'react';
import {
  ArrowRightCircle,
  CheckCircle2,
  ClipboardCheck,
  Layers,
  Printer,
  Search,
  Send,
  Warehouse,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton } from './UiPrimitives';
import { SearchableSelect } from './SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import { buildDefaultPrcMaterials, GVPL_STAGE_ORDER } from '../data/productionCatalog';
import { computeNextPrcCountersAfterStageLog } from '../lib/productionValidation';
import {
  buildNextMrOrMivDocNo,
  computeSevenWarehouseLedger,
  mergeOutsourceScoMeta,
  mergeProcessLogMeta,
  resolveTransactionApproval,
  WAREHOUSE_BUCKETS,
  type WarehouseBucket,
} from '../lib/enterpriseUpgradeEngine';
import {
  buildSopDeskStageRows,
  buildSopMaterialCards,
  type SopDeskStageRow,
} from '../lib/serialSf7AndTraceEngine';
import {
  GVPL_BRAND_PRINT_CSS,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
  openBrandedPrintPopup,
} from '../lib/gvplPrintBrand';
import {
  FIRESTORE_COLLECTIONS,
  type PrcRecord,
} from '../types/erp';

// ---------------------------------------------------------------------------
// 1. SOP DESK SPLIT-VIEW WORKBENCH (PROCESS MATRIX + ACCEPT + CHALLAN REQ + MIV CARDS)
// ---------------------------------------------------------------------------

export const SopDeskSplitWorkbench: React.FC<{
  prc: PrcRecord;
  onClose: () => void;
  onJumpToMivIssue: (prc: PrcRecord, itemName: string, qty: number) => void;
}> = ({ prc, onClose, onJumpToMivIssue }) => {
  const {
    items,
    parties,
    employees,
    configMasters,
    bomDefinitions,
    allStoreTxns,
    allProcessLogs,
    allOutsourceChallans,
    allQcRecords,
    allPrcOrders,
    financialYear,
    currentMember,
    webAppSettings,
    saveRecord,
    syncItemOperationalCounters,
    notify,
  } = useErp();

  const stageNames = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_MASTER' && c.status === 'ACTIVE')
      .map((c) => c.name);
    const merged = Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
    return merged.length > 0 ? merged : [...GVPL_STAGE_ORDER];
  }, [configMasters]);

  const stageRows = useMemo(
    () =>
      buildSopDeskStageRows({
        prc,
        processLogs: allProcessLogs,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        defaultStages: stageNames,
      }),
    [prc, allProcessLogs, allOutsourceChallans, allQcRecords, stageNames]
  );

  const bomMaterialInputs = useMemo(() => {
    return buildDefaultPrcMaterials(prc, items, bomDefinitions).map((m) => {
      const matched = items.find((i) => i.itemName.trim().toLowerCase() === m.itemName.trim().toLowerCase());
      return {
        componentName: m.itemName,
        requiredQty: Number(m.requiredQty || 0),
        uom: m.uom || matched?.uom || 'NOS',
        unitCost: Number(matched?.price || 0),
        requiredInProcess: m.requiredInProcess || 'Cutting',
      };
    });
  }, [prc, items, bomDefinitions]);

  const materialCards = useMemo(
    () =>
      buildSopMaterialCards({
        prc,
        items,
        storeTxns: allStoreTxns,
        bomMaterials: bomMaterialInputs,
      }),
    [prc, items, allStoreTxns, bomMaterialInputs]
  );

  // Accept For Production Drawer State
  const [acceptRow, setAcceptRow] = useState<SopDeskStageRow | null>(null);
  const [accShift, setAccShift] = useState('DAY SHIFT');
  const [accStart, setAccStart] = useState('08:30');
  const [accEnd, setAccEnd] = useState('17:00');
  const [accOperator, setAccOperator] = useState('');
  const [accMachine, setAccMachine] = useState('');
  const [accOkQty, setAccOkQty] = useState('0');
  const [accRejQty, setAccRejQty] = useState('0');
  const [accHoldQty, setAccHoldQty] = useState('0');
  const [accHeatLot, setAccHeatLot] = useState(prc.heatNo || prc.batchNo || '');
  const [accMatCost, setAccMatCost] = useState('0');
  const [accRemark, setAccRemark] = useState('');
  const [accSaving, setAccSaving] = useState(false);
  const [accError, setAccError] = useState<string | null>(null);

  // Challan Request For Process Drawer State
  const [challanRow, setChallanRow] = useState<SopDeskStageRow | null>(null);
  const [scNo, setScNo] = useState('');
  const [scVendor, setScVendor] = useState('');
  const [scQty, setScQty] = useState('0');
  const [scRate, setScRate] = useState('0');
  const [scConvFactor, setScConvFactor] = useState('1');
  const [scSac, setScSac] = useState('998821');
  const [scGst, setScGst] = useState('18');
  const [scIncludeCost, setScIncludeCost] = useState(true);
  const [scHeatLot, setScHeatLot] = useState(prc.heatNo || prc.batchNo || '');
  const [scRemark, setScRemark] = useState('');
  const [scSaving, setScSaving] = useState(false);
  const [scError, setScError] = useState<string | null>(null);

  const operatorOptions = useMemo(
    () =>
      employees
        .filter((e) => e.active !== false)
        .map((e) => ({ value: e.name, label: e.name, sublabel: e.department || e.designation || '' })),
    [employees]
  );

  const machineOptions = useMemo(() => {
    const mConfig = configMasters
      .filter((c) => c.masterType === 'MACHINE' && c.status === 'ACTIVE')
      .map((c) => ({ value: c.name, label: c.name, sublabel: c.code || 'Machine Master' }));
    const mItems = items
      .filter((it) => it.itemType === 'MACHINERY' || it.category.toLowerCase().includes('machin'))
      .map((it) => ({ value: it.itemName, label: it.itemName, sublabel: it.itemCode || '' }));
    return [...mConfig, ...mItems];
  }, [configMasters, items]);

  const vendorOptions = useMemo(
    () =>
      parties
        .filter((p) => ['VENDOR', 'SUPPLIER', 'BOTH', 'SUBCONTRACTOR'].includes(p.partyType) || !p.partyType)
        .map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.city || p.gstin || '' })),
    [parties]
  );

  const openAcceptModal = (row: SopDeskStageRow) => {
    const suggestedQty = Math.max(0, row.prodReqQty > 0 ? row.prodReqQty : prc.qty - row.okQty);
    setAcceptRow(row);
    setAccShift(webAppSettings.defaultShift || 'DAY SHIFT');
    setAccStart('08:30');
    setAccEnd('17:00');
    setAccOperator(currentMember?.displayName || '');
    setAccMachine('');
    setAccOkQty(String(suggestedQty));
    setAccRejQty('0');
    setAccHoldQty('0');
    setAccHeatLot(prc.heatNo || prc.batchNo || '');
    const defaultMatCost = materialCards.reduce((sum, c) => sum + c.roQty * c.unitCost, 0);
    setAccMatCost(String(Math.round(defaultMatCost * 100) / 100));
    setAccRemark('');
    setAccError(null);
  };

  const openChallanModal = (row: SopDeskStageRow) => {
    const nextSco = buildNextMrOrMivDocNo(
      'SCO',
      financialYear,
      allOutsourceChallans.map((c) => c.challanNo)
    );
    const suggestedQty = Math.max(0, row.prodReqQty > 0 ? row.prodReqQty : prc.qty);
    setChallanRow(row);
    setScNo(nextSco);
    setScVendor('');
    setScQty(String(suggestedQty));
    setScRate('0');
    setScConvFactor('1');
    setScSac('998821');
    setScGst('18');
    setScIncludeCost(true);
    setScHeatLot(prc.heatNo || prc.batchNo || '');
    setScRemark(`Subcontract request from SOP Split (${prc.prcNo} / ${row.stageName})`);
    setScError(null);
  };

  const parsedAccOk = Math.max(0, Number(accOkQty) || 0);
  const parsedAccMat = Math.max(0, Number(accMatCost) || 0);
  const unitCostRollup = parsedAccOk > 0 ? Math.round((parsedAccMat / parsedAccOk) * 100) / 100 : 0;

  const handleSaveAccept = async () => {
    if (!acceptRow || accSaving) return;
    const okQ = Number(accOkQty) || 0;
    const rejQ = Number(accRejQty) || 0;
    const holdQ = Number(accHoldQty) || 0;
    if (okQ < 0 || rejQ < 0 || holdQ < 0 || okQ + rejQ + holdQ <= 0) {
      setAccError('Enter at least one non-negative Accepted, Rejected, or Hold quantity greater than 0.');
      return;
    }
    setAccSaving(true);
    setAccError(null);
    try {
      const mergedRemark = mergeProcessLogMeta(accRemark.trim(), {
        startTime: accStart.trim(),
        endTime: accEnd.trim(),
        wipHeatLot: accHeatLot.trim(),
        consumedMatCost: parsedAccMat,
        unitCostRollup,
        selectedSerials: '',
        mrNo: '',
        mivNo: '',
        qcDocNo: holdQ > 0 ? `HOLD:${holdQ}` : '',
      });
      const counters = computeNextPrcCountersAfterStageLog({
        prc,
        actionType: 'ACCEPT',
        acceptedQty: okQ,
        rejectedQty: rejQ,
        nextStage: acceptRow.stageName,
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        null,
        {
          prcId: prc.id,
          prcNo: prc.prcNo,
          productName: prc.productName,
          batchNo: prc.batchNo || '',
          stageName: acceptRow.stageName,
          processFrom: prc.currentStage,
          nextStage: counters.currentStage,
          actionType: 'ACCEPT',
          logDate: todayIsoDate(),
          acceptedQty: okQ,
          rejectedQty: rejQ,
          pendingQty: counters.pendingAfter,
          operatorName: accOperator.trim() || currentMember?.displayName || 'Operator',
          machineName: accMachine.trim(),
          shiftName: accShift.trim() || 'DAY SHIFT',
          reasonCode: '',
          reasonText: holdQ > 0 ? `Hold Qty: ${holdQ}` : '',
          remark: mergedRemark,
        },
        'SOP Desk Accept',
        `${prc.prcNo} (${acceptRow.stageName})`
      );

      const updatedPrc = {
        ...prc,
        currentStage: counters.currentStage,
        completedQty: counters.completedQty,
        rejectedQty: counters.rejectedQty,
        pendingQcQty: counters.pendingQcQty,
        stageStockQty: counters.stageStockQty,
        status: prc.status === 'PLANNING' ? ('IN_PROGRESS' as const) : prc.status,
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        prc.id,
        {
          currentStage: updatedPrc.currentStage,
          completedQty: updatedPrc.completedQty,
          rejectedQty: updatedPrc.rejectedQty,
          pendingQcQty: updatedPrc.pendingQcQty,
          stageStockQty: updatedPrc.stageStockQty,
          status: updatedPrc.status,
        },
        'Production',
        prc.prcNo
      );
      await syncItemOperationalCounters({
        prcOrders: allPrcOrders.map((p) => (p.id === prc.id ? updatedPrc : p)),
      });
      notify(`Accepted ${okQ} OK for ${acceptRow.stageName} (Unit cost rollup INR ${unitCostRollup.toFixed(2)})`, 'success');
      setAcceptRow(null);
    } catch (err) {
      setAccError(err instanceof Error ? err.message : 'Failed to save acceptance log.');
    } finally {
      setAccSaving(false);
    }
  };

  const handleSaveChallanRequest = async () => {
    if (!challanRow || scSaving) return;
    const q = Number(scQty) || 0;
    const rate = Number(scRate) || 0;
    if (!scNo.trim() || !scVendor.trim() || q <= 0) {
      setScError('Challan/SCO No., Vendor Name, and Qty (> 0) are required.');
      return;
    }
    setScSaving(true);
    setScError(null);
    try {
      const approval = resolveTransactionApproval({
        strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
        operatorMode: webAppSettings.activeOperatorMode,
        actorName: currentMember?.displayName || 'Production',
        nowStamp: todayIsoDate(),
      });
      const scoRemark = mergeOutsourceScoMeta(scRemark.trim(), {
        scoNo: scNo.trim(),
        sacCode: scSac.trim() || '998821',
        conversionFactor: Number(scConvFactor) || 1,
        gstPercent: Number(scGst) || 18,
        includeCost: scIncludeCost,
        salesOrderRef: prc.soNo || '',
        mrpRef: '',
        dcNo: scNo.trim(),
        grnScNo: '',
        processedQty: 0,
        unprocessedQty: 0,
        declaredScrapQty: 0,
        cutSampleQty: 0,
        approvalState: approval.approvalState,
        lotHeatNo: scHeatLot.trim(),
      });
      const totalAmt = Math.round(q * rate * (1 + (Number(scGst) || 0) / 100) * 100) / 100;
      await saveRecord(
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        null,
        {
          challanNo: scNo.trim(),
          challanDate: todayIsoDate(),
          deliveryDate: prc.targetDate || todayIsoDate(),
          vendorName: scVendor.trim(),
          prcNo: prc.prcNo,
          productName: prc.productName,
          processName: challanRow.stageName,
          challanQty: q,
          okQty: 0,
          rejQty: 0,
          pendingQty: q,
          rate,
          materialValue: scIncludeCost ? totalAmt : 0,
          approxRate: rate,
          batchNo: scHeatLot.trim() || prc.batchNo || '',
          status: 'PENDING',
          remark: scoRemark,
        },
        'Outsource Challan Request',
        scNo.trim()
      );
      await saveRecord(
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        null,
        {
          prcId: prc.id,
          prcNo: prc.prcNo,
          productName: prc.productName,
          batchNo: prc.batchNo || '',
          stageName: challanRow.stageName,
          processFrom: prc.currentStage,
          nextStage: challanRow.stageName,
          actionType: 'CHALLAN_REQUEST',
          logDate: todayIsoDate(),
          acceptedQty: q,
          rejectedQty: 0,
          pendingQty: q,
          operatorName: currentMember?.displayName || 'Planner',
          machineName: scVendor.trim(),
          shiftName: webAppSettings.defaultShift || 'DAY SHIFT',
          reasonCode: '',
          reasonText: '',
          remark: `Subcontract Challan ${scNo.trim()} requested for ${challanRow.stageName}`,
        },
        'SOP Desk Challan',
        scNo.trim()
      );
      notify(`Created Outsource Challan ${scNo.trim()} (${approval.approvalState}) for ${challanRow.stageName}.`, 'success');
      setChallanRow(null);
    } catch (err) {
      setScError(err instanceof Error ? err.message : 'Failed to create Challan Request.');
    } finally {
      setScSaving(false);
    }
  };

  return (
    <div className="rounded-xl border-2 border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-card)] shadow-md overflow-hidden space-y-4 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-[var(--gvpl-border)]">
        <div>
          <div className="flex items-center gap-2">
            <Layers className="w-4 h-4 text-[var(--gvpl-accent)]" />
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              SOP Split-View Process Execution — {prc.prcNo}
            </h3>
            <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
              {prc.status}
            </span>
          </div>
          <div className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
            <strong>{prc.productName}</strong> • Qty: <span className="font-mono font-bold">{prc.qty}</span> • SO:{' '}
            <span className="font-mono">{prc.soNo || '-'}</span> • Heat/Batch:{' '}
            <span className="font-mono">{[prc.heatNo, prc.batchNo].filter(Boolean).join(' / ') || '-'}</span>
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
        >
          <X className="w-3.5 h-3.5" /> Close Split-View
        </button>
      </div>

      {/* Process Execution Matrix */}
      <div>
        <div className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)] mb-2">
          Process Execution Matrix (IN = Entry/LOG • OK = ACCEPT)
        </div>
        <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg">
          <table className="w-full text-xs border-collapse">
            <thead>
              <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[10px] uppercase">
                <th className="px-2 py-2 text-center">Seq</th>
                <th className="px-2 py-2 text-left">Stage</th>
                <th className="px-2 py-2 text-right">Outsourced</th>
                <th className="px-2 py-2 text-right">IN (Log)</th>
                <th className="px-2 py-2 text-right">OK (Accept)</th>
                <th className="px-2 py-2 text-right">Rej Found</th>
                <th className="px-2 py-2 text-right">Rej Qty</th>
                <th className="px-2 py-2 text-right">Pend Prod</th>
                <th className="px-2 py-2 text-right">Stock</th>
                <th className="px-2 py-2 text-right">Prod Req</th>
                <th className="px-2 py-2 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {stageRows.map((row) => {
                const isCurrent = row.stageName.trim().toLowerCase() === prc.currentStage.trim().toLowerCase();
                return (
                  <tr
                    key={row.seq}
                    className={isCurrent ? 'bg-[var(--gvpl-accent-soft)]/35 font-semibold' : 'hover:bg-[var(--gvpl-bg)]/50'}
                  >
                    <td className="px-2 py-2 text-center font-mono">{row.seq}</td>
                    <td className="px-2 py-2 text-[var(--gvpl-text)]">
                      {row.stageName}
                      {isCurrent && (
                        <span className="ml-1.5 px-1.5 py-0.5 rounded text-[9px] font-bold bg-[var(--gvpl-accent)] text-white">
                          CURRENT
                        </span>
                      )}
                    </td>
                    <td className="px-2 py-2 text-right font-mono text-amber-600">{row.outsourcedQty}</td>
                    <td className="px-2 py-2 text-right font-mono text-sky-600">{row.inQty}</td>
                    <td className="px-2 py-2 text-right font-mono font-bold text-emerald-600">{row.okQty}</td>
                    <td className="px-2 py-2 text-right font-mono text-rose-600">{row.rejFoundQty}</td>
                    <td className="px-2 py-2 text-right font-mono text-rose-600">{row.rejQty}</td>
                    <td className="px-2 py-2 text-right font-mono">{row.pendingProdQty}</td>
                    <td className="px-2 py-2 text-right font-mono">{row.stockQty}</td>
                    <td className="px-2 py-2 text-right font-mono font-bold">{row.prodReqQty}</td>
                    <td className="px-2 py-2 text-right">
                      <div className="inline-flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() => openAcceptModal(row)}
                          className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                        >
                          <CheckCircle2 className="w-3 h-3" /> Accept
                        </button>
                        <button
                          type="button"
                          onClick={() => openChallanModal(row)}
                          className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-600 text-white hover:bg-indigo-700"
                        >
                          <Send className="w-3 h-3" /> Challan Req
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>

      {/* Material Requirement & MIV Cards */}
      <div>
        <div className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)] mb-2">
          BOM Material Allocation Cards (RO: Required • SO: Stock Open • UR: Unissued • RS: Issued via MIV)
        </div>
        {materialCards.length === 0 ? (
          <div className="p-4 text-xs text-[var(--gvpl-text-meta)] border border-dashed border-[var(--gvpl-border)] rounded-lg">
            No BOM component rows mapped to this PRC yet.
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
            {materialCards.map((card) => (
              <div
                key={card.itemName}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/60 p-3 flex flex-col justify-between gap-2.5"
              >
                <div>
                  <div className="flex items-start justify-between gap-2">
                    <div className="text-xs font-bold text-[var(--gvpl-text)]">{card.itemName}</div>
                    <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]">
                      {card.stageUsed}
                    </span>
                  </div>
                  <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)] mt-0.5">
                    Unit Cost: INR {card.unitCost.toFixed(2)} / {card.uom}
                  </div>
                  <div className="grid grid-cols-4 gap-1.5 mt-2">
                    <div className="p-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-center">
                      <div className="text-[9px] text-[var(--gvpl-text-meta)] uppercase">RO Req</div>
                      <div className="text-xs font-mono font-bold text-[var(--gvpl-text)]">{card.roQty}</div>
                    </div>
                    <div className="p-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-center">
                      <div className="text-[9px] text-[var(--gvpl-text-meta)] uppercase">SO Stk</div>
                      <div className="text-xs font-mono font-bold text-sky-600">{card.soQty}</div>
                    </div>
                    <div className="p-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-center">
                      <div className="text-[9px] text-[var(--gvpl-text-meta)] uppercase">UR Pend</div>
                      <div className={`text-xs font-mono font-bold ${card.urQty > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>
                        {card.urQty}
                      </div>
                    </div>
                    <div className="p-1.5 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-center">
                      <div className="text-[9px] text-[var(--gvpl-text-meta)] uppercase">RS Iss</div>
                      <div className="text-xs font-mono font-bold text-emerald-600">{card.rsQty}</div>
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => onJumpToMivIssue(prc, card.itemName, card.urQty > 0 ? card.urQty : card.roQty)}
                  className="inline-flex items-center justify-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-90"
                >
                  <ArrowRightCircle className="w-3.5 h-3.5" /> Issue via MIV
                </button>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Accept For Production Modal */}
      <Modal
        open={Boolean(acceptRow)}
        onClose={() => !accSaving && setAcceptRow(null)}
        title={`Accept For Production — ${acceptRow?.stageName || ''}`}
        subtitle={`PRC ${prc.prcNo} • ${prc.productName}`}
        maxWidthClass="max-w-2xl"
        footer={
          <>
            <button
              type="button"
              disabled={accSaving}
              onClick={() => setAcceptRow(null)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={accSaving} label="Save Accept Log" onClick={() => void handleSaveAccept()} />
          </>
        }
      >
        <InlineFormError message={accError} />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Field label="Shift" value={accShift} onChange={setAccShift} />
          <Field label="Start Time" value={accStart} onChange={setAccStart} placeholder="08:30" />
          <Field label="End Time" value={accEnd} onChange={setAccEnd} placeholder="17:00" />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SearchableSelect
            label="Operator"
            value={accOperator}
            options={operatorOptions}
            onChange={setAccOperator}
            placeholder="Select operator..."
            allowCustom
          />
          <SearchableSelect
            label="Machine"
            value={accMachine}
            options={machineOptions}
            onChange={setAccMachine}
            placeholder="Select machine..."
            allowCustom
          />
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <Field label="OK Qty *" value={accOkQty} onChange={setAccOkQty} type="number" />
          <Field label="Rej Qty" value={accRejQty} onChange={setAccRejQty} type="number" />
          <Field label="Hold Qty" value={accHoldQty} onChange={setAccHoldQty} type="number" />
          <Field label="WIP Heat / Lot" value={accHeatLot} onChange={setAccHeatLot} mono />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 items-end">
          <Field label="Consumed Material Cost (INR)" value={accMatCost} onChange={setAccMatCost} type="number" />
          <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-xs font-mono">
            Unit Cost Rollup: <strong>INR {unitCostRollup.toFixed(2)} / PC</strong>
          </div>
        </div>
        <Field label="Accept Remark" value={accRemark} onChange={setAccRemark} />
      </Modal>

      {/* Challan Request For Process Modal */}
      <Modal
        open={Boolean(challanRow)}
        onClose={() => !scSaving && setChallanRow(null)}
        title={`Challan Request For : ${challanRow?.stageName || ''}`}
        subtitle={`Create Outsource SCO / Returnable DC for ${prc.prcNo}`}
        maxWidthClass="max-w-2xl"
        footer={
          <>
            <button
              type="button"
              disabled={scSaving}
              onClick={() => setChallanRow(null)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={scSaving} label="Create Challan Request" onClick={() => void handleSaveChallanRequest()} />
          </>
        }
      >
        <InlineFormError message={scError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="SCO / Challan No. *" value={scNo} onChange={setScNo} mono />
          <SearchableSelect
            label="Subcontract Vendor *"
            value={scVendor}
            options={vendorOptions}
            onChange={setScVendor}
            placeholder="Select job-work vendor..."
            allowCustom
          />
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
          <Field label="Challan Qty *" value={scQty} onChange={setScQty} type="number" />
          <Field label="Job-Work Rate (INR)" value={scRate} onChange={setScRate} type="number" />
          <Field label="Conv. Factor" value={scConvFactor} onChange={setScConvFactor} type="number" />
          <Field label="SAC Code" value={scSac} onChange={setScSac} mono />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-center">
          <Field label="GST %" value={scGst} onChange={setScGst} type="number" />
          <Field label="Heat / Lot No." value={scHeatLot} onChange={setScHeatLot} mono />
          <label className="inline-flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] pt-4 cursor-pointer">
            <input
              type="checkbox"
              checked={scIncludeCost}
              onChange={(e) => setScIncludeCost(e.target.checked)}
              className="w-4 h-4 accent-[var(--gvpl-accent)]"
            />
            Include Material Value in DC
          </label>
        </div>
        <Field label="Challan Remark" value={scRemark} onChange={setScRemark} />
      </Modal>
    </div>
  );
};

// ---------------------------------------------------------------------------
// 2. 7-WAREHOUSE LIVE INVENTORY LEDGER PANEL
// ---------------------------------------------------------------------------

export const SevenWarehouseLedgerPanel: React.FC = () => {
  const {
    items,
    allStoreTxns,
    allPrcOrders,
    allOutsourceChallans,
    valveSerials,
    allFinanceVouchers,
    companyInfo,
  } = useErp();

  const [bucketFilter, setBucketFilter] = useState<'ALL' | WarehouseBucket>('ALL');
  const [search, setSearch] = useState('');

  const ledger = useMemo(
    () =>
      computeSevenWarehouseLedger({
        items,
        storeTxns: allStoreTxns,
        prcOrders: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        valveSerials,
        financeVouchers: allFinanceVouchers,
      }),
    [items, allStoreTxns, allPrcOrders, allOutsourceChallans, valveSerials, allFinanceVouchers]
  );

  const visibleRows = useMemo(() => {
    const q = search.trim().toLowerCase();
    return ledger.rows.filter((r) => {
      if (bucketFilter !== 'ALL' && r.warehouse !== bucketFilter) return false;
      if (!q) return true;
      return `${r.itemName} ${r.heatBatchNo} ${r.salesOrderRef} ${r.serialSummary} ${r.warehouse}`
        .toLowerCase()
        .includes(q);
    });
  }, [ledger.rows, bucketFilter, search]);

  const handlePrintStatement = () => {
    const totalQty = visibleRows.reduce((s, r) => s + r.qty, 0);
    const totalVal = visibleRows.reduce((s, r) => s + r.totalValue, 0);
    const rowHtml = visibleRows
      .map(
        (r, i) => `
      <tr>
        <td style="text-align:center;">${i + 1}</td>
        <td><strong>${r.itemName}</strong><br/><span style="font-size:9px;color:#475569;">${r.itemType}</span></td>
        <td style="font-family:monospace;">${r.warehouse}</td>
        <td style="font-family:monospace;">${r.heatBatchNo}</td>
        <td style="font-family:monospace;">${r.salesOrderRef || '-'}</td>
        <td style="font-family:monospace;">${r.serialSummary || '-'}</td>
        <td style="text-align:right;font-family:monospace;font-weight:700;">${r.qty.toFixed(3)} ${r.uom}</td>
        <td style="text-align:right;font-family:monospace;">${r.totalValue.toFixed(2)}</td>
      </tr>`
      )
      .join('');
    const html = `<!DOCTYPE html>
<html>
<head><meta charset="utf-8" /><title>GVPL 7-Warehouse Statement</title><style>${GVPL_BRAND_PRINT_CSS}
@page { size: A4 portrait; margin: 10mm; }
body { font-family: Arial, sans-serif; font-size: 10.5px; color: #0f172a; }
table { width: 100%; border-collapse: collapse; margin-top: 8px; }
th, td { border: 1px solid #475569; padding: 4px 6px; text-align: left; }
th { background: #f1f5f9; font-size: 9.5px; text-transform: uppercase; }
</style></head>
<body>
  <div class="sheet" style="position:relative;border:1.5px solid #1e293b;padding:10px;">
    ${gvplLetterheadHtml(companyInfo)}
    ${gvplWatermarkHtml(companyInfo)}
    <div style="display:flex;justify-content:space-between;background:#f1f5f9;padding:6px 10px;border:1px solid #cbd5e1;margin-top:6px;">
      <strong>7-WAREHOUSE LIVE INVENTORY STATEMENT (${bucketFilter})</strong>
      <span>Rows: ${visibleRows.length} | Total Qty: ${totalQty.toFixed(3)} | Value: INR ${totalVal.toLocaleString('en-IN')}</span>
    </div>
    <table>
      <thead><tr><th>#</th><th>Item Name</th><th>Warehouse</th><th>Heat / Lot</th><th>SO Ref</th><th>Serials</th><th style="text-align:right;">Qty</th><th style="text-align:right;">Value (INR)</th></tr></thead>
      <tbody>${rowHtml || '<tr><td colspan="8" style="text-align:center;">No stock balances match filter.</td></tr>'}</tbody>
    </table>
  </div>
</body>
</html>`;
    openBrandedPrintPopup(html, 'GVPL 7-Warehouse Inventory Statement');
  };

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2.5">
        {WAREHOUSE_BUCKETS.map((b) => {
          const active = bucketFilter === b.id;
          const qtyVal = ledger.byWarehouse[b.id] || 0;
          return (
            <button
              key={b.id}
              type="button"
              onClick={() => setBucketFilter((prev) => (prev === b.id ? 'ALL' : b.id))}
              className={`text-left rounded-xl border p-3 transition ${
                active
                  ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] shadow-sm'
                  : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]/50'
              }`}
            >
              <div className="text-[10px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)] truncate">
                {b.shortLabel}
              </div>
              <div className="mt-1 text-lg font-mono font-extrabold text-[var(--gvpl-text)]">
                {qtyVal.toFixed(2)}
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)] truncate">{b.label.split('(')[1]?.replace(')', '') || b.id}</div>
            </button>
          );
        })}
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <div className="flex items-center gap-2">
          <div className="relative">
            <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search item, heat/lot, SO ref, serial..."
              className="pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
            />
          </div>
          {bucketFilter !== 'ALL' && (
            <button
              type="button"
              onClick={() => setBucketFilter('ALL')}
              className="px-2.5 py-1 text-[11px] font-semibold rounded border border-[var(--gvpl-border)] text-[var(--gvpl-accent)]"
            >
              Show All 7 Buckets
            </button>
          )}
        </div>
        <button
          type="button"
          onClick={handlePrintStatement}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
        >
          <Printer className="w-3.5 h-3.5" /> Print Warehouse Statement
        </button>
      </div>

      <div className="overflow-x-auto border border-[var(--gvpl-border)] rounded-lg bg-[var(--gvpl-card)]">
        <table className="w-full text-xs border-collapse">
          <thead>
            <tr className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] text-[11px] uppercase">
              <th className="px-3 py-2.5 text-center">#</th>
              <th className="px-3 py-2.5 text-left">Item Description</th>
              <th className="px-3 py-2.5 text-left">Warehouse Bucket</th>
              <th className="px-3 py-2.5 text-left">Heat / Lot No.</th>
              <th className="px-3 py-2.5 text-left">SO Ref</th>
              <th className="px-3 py-2.5 text-left">Serial Summary</th>
              <th className="px-3 py-2.5 text-right">Live Qty</th>
              <th className="px-3 py-2.5 text-right">Valuation (INR)</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--gvpl-border)]">
            {visibleRows.map((row, idx) => (
              <tr key={row.key} className="hover:bg-[var(--gvpl-bg)]/60">
                <td className="px-3 py-2 text-center font-mono">{idx + 1}</td>
                <td className="px-3 py-2">
                  <div className="font-semibold text-[var(--gvpl-text)]">{row.itemName}</div>
                  <div className="text-[10px] text-[var(--gvpl-text-meta)]">{row.itemType.replace(/_/g, ' ')}</div>
                </td>
                <td className="px-3 py-2">
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
                    <Warehouse className="w-3 h-3 text-[var(--gvpl-accent)]" />
                    {row.warehouse}
                  </span>
                </td>
                <td className="px-3 py-2 font-mono">{row.heatBatchNo}</td>
                <td className="px-3 py-2 font-mono text-[var(--gvpl-accent)]">{row.salesOrderRef || '-'}</td>
                <td className="px-3 py-2 font-mono text-[11px]">{row.serialSummary || '-'}</td>
                <td className="px-3 py-2 text-right font-mono font-bold">
                  {row.qty.toFixed(3)} <span className="text-[10px] font-normal">{row.uom}</span>
                </td>
                <td className="px-3 py-2 text-right font-mono">INR {row.totalValue.toLocaleString('en-IN')}</td>
              </tr>
            ))}
          </tbody>
        </table>
        {visibleRows.length === 0 && (
          <div className="py-10 px-4 text-center">
            <ClipboardCheck className="w-6 h-6 mx-auto text-[var(--gvpl-text-meta)] mb-2" />
            <div className="text-xs font-bold text-[var(--gvpl-text)]">No balances in {bucketFilter} warehouse</div>
            <div className="text-[11px] text-[var(--gvpl-text-meta)] mt-1">
              Receive GRNs, issue via MIV, or complete IQC / SF7 stages to populate multi-warehouse balances.
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
