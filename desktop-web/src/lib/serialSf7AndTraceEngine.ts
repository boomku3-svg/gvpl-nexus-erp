import type {
  BomDefinitionRecord,
  CompanyInfo,
  DispatchRecord,
  FinanceVoucherRecord,
  IbrLogRecord,
  IbrMtcRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QaComplianceRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
  ValveSerialRecord,
} from '../types/erp';
import {
  inferSf7FromSerial,
  mergeItemPolicyMeta,
  mergeOutsourceScoMeta,
  mergePurchaseGovernanceMeta,
  mergeSalesGovernanceMeta,
  mergeSf7Meta,
  mergeStoreWarehouseMeta,
  normalizeSf7Code,
  parseInvoiceGovernanceMeta,
  parseOutsourceScoMeta,
  parseSalesGovernanceMeta,
  parseStoreWarehouseMeta,
  type WarehouseBucket,
} from './enterpriseUpgradeEngine';
import { parseSalesLines, serializeSalesLines } from './salesHelpers';
import { parseVoucherLines } from './enterpriseEngines';
import { mergeSalesQapMeta, parseSalesQapMeta, mergeSerialAssemblyMeta, parseSerialAssemblyMeta, mergeTpiWitnessMeta } from './valveLifecycleEngine';

// ---------------------------------------------------------------------------
// 1. 7-BIT BINARY SF-CODE SERIAL STATE MACHINE & PER-SERIAL QC ENGINE
// ---------------------------------------------------------------------------

export interface Sf7StageDef {
  bitIndex: number; // 0..6
  sfCode: string; // '1000000'..'1111111'
  stageName: string;
  shortLabel: string;
  requiresQcDocPerSerial: boolean;
  qcCategory: string;
  defaultWarehouseAfter: WarehouseBucket;
}

export const SF7_STAGE_DEFS: readonly Sf7StageDef[] = [
  {
    bitIndex: 0,
    sfCode: '1000000',
    stageName: 'Assembly & Heat Binding',
    shortLabel: 'Assembly',
    requiresQcDocPerSerial: false,
    qcCategory: 'LINE_INSPECTION',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 1,
    sfCode: '1100000',
    stageName: 'Hydro-Pneumatic API 598 Lab',
    shortLabel: 'API 598',
    requiresQcDocPerSerial: true,
    qcCategory: 'HYDRO_PNEUMATIC',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 2,
    sfCode: '1110000',
    stageName: 'Shot Blasting & Surface Prep',
    shortLabel: 'Blasting',
    requiresQcDocPerSerial: true,
    qcCategory: 'LINE_INSPECTION',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 3,
    sfCode: '1111000',
    stageName: 'Painting & DFT Measurement',
    shortLabel: 'Paint/DFT',
    requiresQcDocPerSerial: true,
    qcCategory: 'LINE_INSPECTION',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 4,
    sfCode: '1111100',
    stageName: 'SS Nameplate & Hard Punch',
    shortLabel: 'Tagging',
    requiresQcDocPerSerial: false,
    qcCategory: 'LINE_INSPECTION',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 5,
    sfCode: '1111110',
    stageName: 'Final Inspection & TPI/IBR',
    shortLabel: 'Final QC',
    requiresQcDocPerSerial: true,
    qcCategory: 'FINAL_INSPECTION',
    defaultWarehouseAfter: 'WIP',
  },
  {
    bitIndex: 6,
    sfCode: '1111111',
    stageName: 'Seaworthy Packing & FG Stock',
    shortLabel: 'FG Pack',
    requiresQcDocPerSerial: false,
    qcCategory: 'PDI',
    defaultWarehouseAfter: 'FG',
  },
];

export function sfCodeFromCompletedCount(stageCount: number): string {
  const n = Math.max(1, Math.min(7, Math.round(stageCount)));
  return '1'.repeat(n).padEnd(7, '0');
}

export function completedStagesFromSfCode(sfCode: string): number {
  const clean = normalizeSf7Code(sfCode);
  let count = 0;
  for (let i = 0; i < 7; i++) {
    if (clean[i] === '1') count++;
    else break;
  }
  return Math.max(1, count);
}

export interface SerialGateCheckResult {
  allowed: boolean;
  blockers: string[];
}

export function evaluateSerialStageGate(params: {
  serial: ValveSerialRecord;
  targetStageBitIndex: number; // 1..6 (0-based target bit)
  salesDocs: SalesDocRecord[];
  qcRecords: QcRecord[];
  qaRecords: QaComplianceRecord[];
}): SerialGateCheckResult {
  const blockers: string[] = [];
  const s = params.serial;
  const sf7 = inferSf7FromSerial(s);

  if (params.targetStageBitIndex >= 2) {
    // Leaving Stage 2 (API 598) -> must pass Hydro & Seat & Air
    const hasLinkedPassQc = params.qcRecords.some((q) => {
      try {
        const d = JSON.parse(q.detailsJson || '{}') as Record<string, unknown>;
        return String(d.serialNo || '').toLowerCase() === s.serialNo.toLowerCase() && q.testCategory === 'HYDRO_PNEUMATIC' && q.result === 'PASS';
      } catch {
        return false;
      }
    });
    if (s.hydroResult === 'FAIL' || (s.hydroResult !== 'PASS' && !hasLinkedPassQc)) {
      blockers.push(`Serial ${s.serialNo}: API 598 Hydro/Air test must be PASS before advancing past Testing.`);
    }
    if (!s.bodyHeatNo.trim()) {
      blockers.push(`Serial ${s.serialNo}: Body Heat No. is mandatory before Testing completion.`);
    }
  }

  if (params.targetStageBitIndex >= 6) {
    // Entering Stage 7 (FG Packing) -> check Final Inspection & IBR/TPI witness if IBR order
    const linkedSo = params.salesDocs.find(
      (d) => d.docType === 'SALES_ORDER' && (d.docNo === s.soNo || d.docNo === sf7.salesOrderRef)
    );
    const gov = linkedSo ? parseSalesGovernanceMeta(linkedSo) : null;
    const qap = linkedSo ? parseSalesQapMeta(linkedSo.remark) : null;
    const isIbrOrTpi = Boolean(gov?.isIbrOrder || (qap && qap.inspectionAgency && !qap.inspectionAgency.toLowerCase().includes('in-house')));

    const hasFinalPassQc = params.qcRecords.some((q) => {
      try {
        const d = JSON.parse(q.detailsJson || '{}') as Record<string, unknown>;
        return String(d.serialNo || '').toLowerCase() === s.serialNo.toLowerCase() && q.testCategory === 'FINAL_INSPECTION' && q.result === 'PASS';
      } catch {
        return false;
      }
    });
    if (s.finalResult === 'FAIL' || (s.finalResult !== 'PASS' && !hasFinalPassQc)) {
      blockers.push(`Serial ${s.serialNo}: Final Inspection must be PASS before FG Packing.`);
    }
    if (isIbrOrTpi) {
      const tpiDone = params.qaRecords.some(
        (r) =>
          r.recordType === 'TPI_INSPECTION' &&
          (r.status === 'WITNESSED' || r.status === 'RELEASED') &&
          ((s.soNo && r.soNo === s.soNo) || (s.prcNo && r.prcNo === s.prcNo))
      );
      if (!tpiDone) {
        blockers.push(`Serial ${s.serialNo}: External TPI / IBR Witness & IRN Release required before FG Packing.`);
      }
    }
  }

  return { allowed: blockers.length === 0, blockers };
}

export interface Sf7StagedTransition {
  serialId?: string;
  priorSfCode: string;
  pendingSfCode: string;
  priorWarehouse: WarehouseBucket;
  pendingWarehouse: WarehouseBucket;
  pendingHydroResult: string;
  pendingNdtStatus: string;
  pendingFinalResult: string;
  pendingPackingNo: string;
  priorHydroResult: string;
  priorNdtStatus: string;
  priorFinalResult: string;
  priorPackingNo: string;
}

export function buildPerSerialQcRecordPayload(params: {
  serial: ValveSerialRecord;
  stageDef: Sf7StageDef;
  inspectorName: string;
  inspectionDate: string;
  reportNo: string;
  salesOrderRef: string;
  mrpRef: string;
  result: 'PENDING' | 'PASS' | 'FAIL' | 'HOLD';
  paintDftMicrons?: number;
  blastingStandard?: string;
  calibrationGaugeId?: string;
  calibrationValidTill?: string;
  tpiStampNo?: string;
  defectReason?: string;
  approvalState: 'PENDING_APPROVAL' | 'APPROVED';
  stagedTransition?: Sf7StagedTransition;
}): Omit<QcRecord, 'id' | 'memberUids' | 'createdBy'> {
  const isStagedPending = params.approvalState === 'PENDING_APPROVAL' && Boolean(params.stagedTransition);
  const persistedResult: 'PENDING' | 'PASS' | 'FAIL' | 'HOLD' = isStagedPending ? 'PENDING' : params.result;
  return {
    reportNo: params.reportNo,
    inspectionDate: params.inspectionDate,
    prcNo: params.serial.prcNo,
    batchNo: params.serial.serialNo,
    heatNo: params.serial.bodyHeatNo,
    productName: params.serial.productName,
    customerName: params.serial.customerName,
    testCategory: params.stageDef.qcCategory,
    testMethod: params.stageDef.stageName,
    standardSpec: 'API 598 / ASME B16.34',
    shellPressureBar: params.serial.shellTestBar,
    seatPressureBar: params.serial.seatTestBar,
    pneumaticPressureBar: params.serial.airTestBar || 6,
    holdTimeSec: params.serial.holdTimeSec || 60,
    inspectedQty: 1,
    acceptedQty: persistedResult === 'PASS' ? 1 : 0,
    rejectedQty: persistedResult === 'FAIL' ? 1 : 0,
    inspectorName: params.inspectorName,
    result: persistedResult,
    remarks: `${params.stageDef.shortLabel} | Serial: ${params.serial.serialNo}${params.defectReason ? ` | Defect: ${params.defectReason}` : ''}`.slice(0, 480),
    qcModule: params.stageDef.qcCategory,
    subStatus: params.approvalState,
    refDocNo: params.serial.serialNo,
    partyName: params.serial.customerName,
    processName: params.stageDef.stageName,
    machineName: 'API 598 Lab / QA Bay',
    operatorName: params.inspectorName,
    inspectionTime: '',
    samplingQty: 1,
    decision: persistedResult === 'PASS' ? 'ACCEPT' : persistedResult === 'FAIL' ? 'REJECT' : 'HOLD',
    detailsJson: JSON.stringify({
      serialNo: params.serial.serialNo,
      serialId: params.stagedTransition?.serialId || params.serial.id,
      stageBit: params.stageDef.sfCode,
      stageIndex: params.stageDef.bitIndex + 1,
      approvalState: params.approvalState,
      paintDftMicrons: params.paintDftMicrons || 0,
      blastingStandard: params.blastingStandard || 'Sa 2.5',
      calibrationGaugeId: params.calibrationGaugeId || '',
      calibrationValidTill: params.calibrationValidTill || '',
      tpiStampNo: params.tpiStampNo || '',
      defectReason: params.defectReason || '',
      salesOrderRef: params.salesOrderRef,
      mrpRef: params.mrpRef,
      ...(params.stagedTransition
        ? {
            pendingResult: params.result,
            pendingSfCode: params.stagedTransition.pendingSfCode,
            pendingWarehouse: params.stagedTransition.pendingWarehouse,
            priorSfCode: params.stagedTransition.priorSfCode,
            priorWarehouse: params.stagedTransition.priorWarehouse,
            pendingHydroResult: params.stagedTransition.pendingHydroResult,
            pendingNdtStatus: params.stagedTransition.pendingNdtStatus,
            pendingFinalResult: params.stagedTransition.pendingFinalResult,
            pendingPackingNo: params.stagedTransition.pendingPackingNo,
            priorHydroResult: params.stagedTransition.priorHydroResult,
            priorNdtStatus: params.stagedTransition.priorNdtStatus,
            priorFinalResult: params.stagedTransition.priorFinalResult,
            priorPackingNo: params.stagedTransition.priorPackingNo,
            pendingInspectorName: params.inspectorName,
          }
        : {}),
    }),
  };
}

export interface Sf7ApprovalResolution {
  qcPatch: {
    result: 'PASS' | 'FAIL' | 'HOLD';
    acceptedQty: number;
    rejectedQty: number;
    decision: string;
    subStatus: string;
    detailsJson: string;
    remarks: string;
  };
  serialPatch: {
    hydroResult: string;
    ndtStatus: string;
    finalResult: string;
    packingNo: string;
    inspectorName: string;
    remark: string;
  } | null;
}

const VALID_WAREHOUSE_BUCKETS: ReadonlySet<string> = new Set([
  'QUARANTINE',
  'RAW',
  'WIP',
  'SUBCONTRACT_VENDOR',
  'SFG',
  'FG',
  'DISPATCHED',
  'REJECTION',
]);

function normalizeBucket(raw: unknown, fallback: WarehouseBucket): WarehouseBucket {
  const s = String(raw || '').trim().toUpperCase();
  return VALID_WAREHOUSE_BUCKETS.has(s) ? (s as WarehouseBucket) : fallback;
}

export function resolveSf7QcApprovalUpdate(params: {
  qc: QcRecord;
  serial?: ValveSerialRecord | null;
  actorName: string;
  timestamp: string;
  reason?: string;
}): Sf7ApprovalResolution {
  let details: Record<string, unknown> = {};
  try {
    details = JSON.parse(params.qc.detailsJson || '{}') as Record<string, unknown>;
  } catch {
    details = {};
  }
  const rawPendingResult = String(details.pendingResult || params.qc.result || 'PASS').trim().toUpperCase();
  const nextResult: 'PASS' | 'FAIL' | 'HOLD' =
    rawPendingResult === 'FAIL' ? 'FAIL' : rawPendingResult === 'HOLD' ? 'HOLD' : 'PASS';
  const qty = Number(params.qc.inspectedQty || 1) || 1;
  const acceptedQty = nextResult === 'PASS' ? Number(params.qc.acceptedQty || qty) : 0;
  const rejectedQty = nextResult === 'FAIL' ? qty : 0;

  details.approvalState = 'APPROVED';
  details.approvedBy = params.actorName;
  details.approvedAt = params.timestamp;
  details.rejectedReason = '';

  const nextDetailsJson = JSON.stringify(details);
  const noteSuffix = `Approved by ${params.actorName}${params.reason ? `: ${params.reason}` : ''}`;
  const nextRemarks = `${params.qc.remarks ? `${params.qc.remarks} | ` : ''}${noteSuffix}`.slice(0, 400);

  let serialPatch: Sf7ApprovalResolution['serialPatch'] = null;
  const serial = params.serial;
  if (serial && (details.pendingSfCode || details.stageBit || details.pendingWarehouse)) {
    const curSf7 = inferSf7FromSerial(serial);
    const stageIdxZero = Math.max(0, Math.min(6, (Number(details.stageIndex || 0) || 1) - 1));
    const stageDef = SF7_STAGE_DEFS[stageIdxZero] || SF7_STAGE_DEFS[1];
    const curDone = completedStagesFromSfCode(curSf7.sfCode);
    const fallbackSf =
      nextResult === 'PASS'
        ? sfCodeFromCompletedCount(Math.max(curDone, stageDef.bitIndex + 1))
        : curSf7.sfCode;
    const nextSfCode = details.pendingSfCode ? normalizeSf7Code(String(details.pendingSfCode)) : fallbackSf;
    const fallbackWh: WarehouseBucket =
      nextResult === 'FAIL'
        ? 'REJECTION'
        : nextResult === 'PASS'
          ? stageDef.defaultWarehouseAfter
          : curSf7.warehouse;
    const nextWarehouse = normalizeBucket(details.pendingWarehouse, fallbackWh);
    const mergedRemark = mergeSf7Meta(serial.remark || '', {
      sfCode: nextSfCode,
      warehouse: nextWarehouse,
      salesOrderRef: String(details.salesOrderRef || '') || serial.soNo || curSf7.salesOrderRef,
      mrpRef: String(details.mrpRef || '') || curSf7.mrpRef,
    });
    const nextHydro = details.pendingHydroResult !== undefined ? String(details.pendingHydroResult || '') : serial.hydroResult;
    const nextNdt = details.pendingNdtStatus !== undefined ? String(details.pendingNdtStatus || '') : serial.ndtStatus;
    const nextFinal = details.pendingFinalResult !== undefined ? String(details.pendingFinalResult || '') : serial.finalResult;
    const nextPacking = details.pendingPackingNo !== undefined ? String(details.pendingPackingNo || '') : serial.packingNo;
    serialPatch = {
      hydroResult: nextHydro,
      ndtStatus: nextNdt,
      finalResult: nextFinal,
      packingNo: nextPacking,
      inspectorName: String(details.pendingInspectorName || '') || params.actorName,
      remark: mergedRemark,
    };
  }

  return {
    qcPatch: {
      result: nextResult,
      acceptedQty,
      rejectedQty,
      decision: nextResult === 'PASS' ? 'ACCEPT' : nextResult === 'FAIL' ? 'REJECT' : 'HOLD',
      subStatus: 'APPROVED',
      detailsJson: nextDetailsJson,
      remarks: nextRemarks,
    },
    serialPatch,
  };
}

export function resolveSf7QcRejectionUpdate(params: {
  qc: QcRecord;
  serial?: ValveSerialRecord | null;
  actorName: string;
  timestamp: string;
  cleanReason: string;
}): Sf7ApprovalResolution {
  let details: Record<string, unknown> = {};
  try {
    details = JSON.parse(params.qc.detailsJson || '{}') as Record<string, unknown>;
  } catch {
    details = {};
  }
  const qty = Number(params.qc.inspectedQty || 1) || 1;
  details.approvalState = 'REJECTED';
  details.approvedBy = params.actorName;
  details.approvedAt = params.timestamp;
  details.rejectedReason = params.cleanReason;

  let serialPatch: Sf7ApprovalResolution['serialPatch'] = null;
  const serial = params.serial;
  if (serial) {
    const curSf7 = inferSf7FromSerial(serial);
    const stageIndex = Number(details.stageIndex || 0) || 0;
    const priorSfCode = details.priorSfCode ? normalizeSf7Code(String(details.priorSfCode)) : curSf7.sfCode;
    // Failed QC inspection moves serial cleanly to REJECTION rather than advancing to FG.
    const nextWarehouse: WarehouseBucket = 'REJECTION';
    const mergedRemark = mergeSf7Meta(serial.remark || '', {
      sfCode: priorSfCode,
      warehouse: nextWarehouse,
      salesOrderRef: String(details.salesOrderRef || '') || serial.soNo || curSf7.salesOrderRef,
      mrpRef: String(details.mrpRef || '') || curSf7.mrpRef,
    });
    const priorHydro = details.priorHydroResult !== undefined ? String(details.priorHydroResult || '') : serial.hydroResult;
    const priorNdt = details.priorNdtStatus !== undefined ? String(details.priorNdtStatus || '') : serial.ndtStatus;
    const priorFinal = details.priorFinalResult !== undefined ? String(details.priorFinalResult || '') : serial.finalResult;
    const priorPacking = details.priorPackingNo !== undefined ? String(details.priorPackingNo || '') : serial.packingNo;
    serialPatch = {
      hydroResult: stageIndex === 2 ? 'FAIL' : priorHydro,
      ndtStatus: priorNdt,
      finalResult: stageIndex >= 6 ? 'FAIL' : priorFinal,
      packingNo: stageIndex >= 7 ? priorPacking : priorPacking,
      inspectorName: params.actorName,
      remark: mergedRemark,
    };
  }

  return {
    qcPatch: {
      result: 'FAIL',
      acceptedQty: 0,
      rejectedQty: qty,
      decision: 'REJECT',
      subStatus: 'REJECTED',
      detailsJson: JSON.stringify(details),
      remarks: `Rejected by ${params.actorName}: ${params.cleanReason}`.slice(0, 400),
    },
    serialPatch,
  };
}

// ---------------------------------------------------------------------------
// 2. SUBCONTRACT GRN-SC 4-BUCKET OFFSET & SOP DESK SPLIT-VIEW ENGINE
// ---------------------------------------------------------------------------

export interface GrnScOffsetEvaluation {
  ok: boolean;
  totalAccountedQty: number;
  openDcBalance: number;
  remainingDcAfterOffset: number;
  errorMessage: string;
}

export function evaluateGrnScOffset(params: {
  sentQty: number;
  alreadyReceivedQty: number;
  processedQty: number;
  unprocessedQty: number;
  declaredScrapQty: number;
  cutSampleQty: number;
  unprocessedStdQty?: number;
}): GrnScOffsetEvaluation {
  const openDcBalance = Math.max(0, Number(params.sentQty || 0) - Number(params.alreadyReceivedQty || 0));
  const totalAccountedQty =
    Math.max(0, params.processedQty) +
    Math.max(0, params.unprocessedQty) +
    Math.max(0, params.declaredScrapQty) +
    Math.max(0, params.cutSampleQty) +
    Math.max(0, Number(params.unprocessedStdQty || 0));
  if (totalAccountedQty <= 0) {
    return {
      ok: false,
      totalAccountedQty,
      openDcBalance,
      remainingDcAfterOffset: openDcBalance,
      errorMessage: 'Enter at least one quantity across Processed, Unprocessed, Declared Scrap, Cut Sample, or Unprocessed Std Material.',
    };
  }
  if (totalAccountedQty > openDcBalance + 0.001) {
    return {
      ok: false,
      totalAccountedQty,
      openDcBalance,
      remainingDcAfterOffset: 0,
      errorMessage: `Accounted total (${totalAccountedQty}) exceeds Open DC Balance (${openDcBalance}).`,
    };
  }
  return {
    ok: true,
    totalAccountedQty,
    openDcBalance,
    remainingDcAfterOffset: Math.max(0, Math.round((openDcBalance - totalAccountedQty) * 1000) / 1000),
    errorMessage: '',
  };
}

export interface SopDeskStageRow {
  seq: number;
  stageName: string;
  outsourcedQty: number;
  inQty: number; // NBTERP IN = Entry / LOG
  okQty: number; // NBTERP OK = ACCEPT
  rejFoundQty: number;
  rejQty: number;
  pendingProdQty: number;
  stockQty: number;
  prodReqQty: number;
}

export function buildSopDeskStageRows(params: {
  prc: PrcRecord;
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  defaultStages: string[];
}): SopDeskStageRow[] {
  const logs = params.processLogs.filter((l) => l.prcNo === params.prc.prcNo);
  const challans = params.outsourceChallans.filter((c) => c.prcNo === params.prc.prcNo);
  const qcs = params.qcRecords.filter((q) => q.prcNo === params.prc.prcNo);

  let stages = params.defaultStages;
  if (params.prc.processRouteJson) {
    try {
      const parsed = JSON.parse(params.prc.processRouteJson) as unknown[];
      if (Array.isArray(parsed) && parsed.length > 0) {
        const names = parsed
          .map((x) => (typeof x === 'string' ? x : String((x as Record<string, unknown>)?.processName || '')))
          .filter(Boolean);
        if (names.length > 0) stages = names;
      }
    } catch {
      // ignore
    }
  }

  return stages.map((st, idx) => {
    const low = st.trim().toLowerCase();
    const stLogs = logs.filter((l) => l.stageName.trim().toLowerCase() === low);
    const inQty = stLogs
      .filter((l) => l.actionType === 'LOG' || l.actionType === 'ADD_LOG' || l.actionType === 'MOVEMENT')
      .reduce((s, l) => s + Number(l.acceptedQty || 0), 0);
    const okQty = stLogs
      .filter((l) => l.actionType === 'ACCEPT')
      .reduce((s, l) => s + Number(l.acceptedQty || 0), 0);
    const rejLogs = stLogs.reduce((s, l) => s + Number(l.rejectedQty || 0), 0);
    const rejQcs = qcs
      .filter((q) => (q.processName || '').trim().toLowerCase() === low)
      .reduce((s, q) => s + Number(q.rejectedQty || 0), 0);
    const outsourced = challans
      .filter((c) => c.processName.trim().toLowerCase() === low)
      .reduce((s, c) => s + Number(c.pendingQty || 0), 0);

    const target = idx === 0 ? Number(params.prc.qty || 0) : okQty > 0 || inQty > 0 ? Number(params.prc.qty || 0) : Number(params.prc.qty || 0);
    const doneTotal = okQty + rejLogs;
    const pendingProd = Math.max(0, inQty - doneTotal);
    const stock = Math.max(0, okQty);
    const prodReq = Math.max(0, target - doneTotal - outsourced);

    return {
      seq: idx + 1,
      stageName: st,
      outsourcedQty: outsourced,
      inQty,
      okQty,
      rejFoundQty: rejQcs,
      rejQty: rejLogs,
      pendingProdQty: pendingProd,
      stockQty: stock,
      prodReqQty: prodReq,
    };
  });
}

export interface SopMaterialDetailCard {
  itemName: string;
  stageUsed: string;
  uom: string;
  roQty: number; // Required for Order
  soQty: number; // Stock Open (Free RAW/SFG)
  urQty: number; // Unissued Remaining
  rsQty: number; // Reserved / Issued (MIV)
  unitCost: number;
  rackBin: string;
  pickedBy: string;
  pickedAt: string;
}

export function buildSopMaterialCards(params: {
  prc: PrcRecord;
  items: ItemRecord[];
  storeTxns: StoreTxnRecord[];
  bomMaterials: Array<{
    componentName: string;
    requiredQty: number;
    uom: string;
    unitCost: number;
    requiredInProcess: string;
    rackBin?: string;
    pickedBy?: string;
    pickedAt?: string;
  }>;
}): SopMaterialDetailCard[] {
  const mult = Math.max(1, Number(params.prc.qty || 1));
  const issuedForPrc = new Map<string, number>();
  const binByItem = new Map<string, string>();
  params.storeTxns.forEach((t) => {
    const k = t.itemName.trim().toLowerCase();
    if (!k) return;
    if ((t.txnType === 'STORE_LOCATION' || t.txnType === 'GRN') && (t.rack || t.location)) {
      const binLabel = [t.rack, t.location].filter((x) => Boolean(x && x.trim())).join(' • ').trim();
      if (binLabel && (!binByItem.has(k) || t.txnType === 'STORE_LOCATION')) {
        binByItem.set(k, binLabel);
      }
    }
    if (t.txnType === 'RM_ISSUE' && t.prcNo === params.prc.prcNo && (t.status === 'ISSUED' || t.status === 'COMPLETED')) {
      issuedForPrc.set(k, (issuedForPrc.get(k) || 0) + Number(t.qty || 0));
    }
  });

  return params.bomMaterials
    .map((m) => {
      const key = m.componentName.trim().toLowerCase();
      const it = params.items.find((i) => i.itemName.trim().toLowerCase() === key);
      const roQty = Math.round(m.requiredQty * mult * 1000) / 1000;
      const rsQty = Math.round((issuedForPrc.get(key) || 0) * 1000) / 1000;
      const urQty = Math.max(0, Math.round((roQty - rsQty) * 1000) / 1000);
      const rackBin = (m.rackBin || binByItem.get(key) || 'BIN-GEN').trim();
      return {
        itemName: m.componentName,
        stageUsed: m.requiredInProcess || 'Cutting',
        uom: m.uom || it?.uom || 'NOS',
        roQty,
        soQty: Number(it?.stockQty || 0),
        urQty,
        rsQty,
        unitCost: Number(m.unitCost || it?.price || 0),
        rackBin,
        pickedBy: String(m.pickedBy || '').trim(),
        pickedAt: String(m.pickedAt || '').trim(),
      };
    })
    .sort((a, b) => a.rackBin.localeCompare(b.rackBin) || a.itemName.localeCompare(b.itemName));
}

// ---------------------------------------------------------------------------
// 3. 5-BUCKET PENDING SO DISPATCH DASHBOARD & FG SERIAL PICKING
// ---------------------------------------------------------------------------

export interface SoDispatchBucketRow {
  soId: string;
  soNo: string;
  soDate: string;
  deliveryDate: string;
  customerName: string;
  isIbrOrder: boolean;
  approvalState: string;
  orderQty: number;
  invoicedQty: number;
  inProcessQty: number;
  closeShortQty: number;
  dueQty: number;
  fgAvailableSerialCount: number;
  dossierReady: boolean;
  dossierMissing: string[];
}

export function computePendingSoDispatchBuckets(params: {
  salesDocs: SalesDocRecord[];
  financeVouchers: FinanceVoucherRecord[];
  prcOrders: PrcRecord[];
  valveSerials: ValveSerialRecord[];
  qcRecords: QcRecord[];
  qaRecords: QaComplianceRecord[];
  dispatchRecords: DispatchRecord[];
}): SoDispatchBucketRow[] {
  return params.salesDocs
    .filter((d) => d.docType === 'SALES_ORDER' && d.status !== 'CANCELLED' && d.status !== 'REGRETTED')
    .map((so) => {
      const gov = parseSalesGovernanceMeta(so);
      const qap = parseSalesQapMeta(so.remark);
      const lines = parseSalesLines(so.itemsJson);
      const orderQty = lines.reduce((s, l) => s + Number(l.qty || 0), 0);

      // Sum invoiced quantities linked to this SO across Sales/Export Invoices
      const linkedInvs = params.financeVouchers.filter(
        (v) =>
          (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
          v.status !== 'CANCELLED' &&
          (v.soOrPoNo === so.docNo || parseInvoiceGovernanceMeta(v).salesOrderRef === so.docNo)
      );
      const invoicedQty = linkedInvs.reduce((sum, inv) => {
        const invMeta = parseInvoiceGovernanceMeta(inv);
        if (invMeta.pickedSerials.length > 0) return sum + invMeta.pickedSerials.length;
        return sum + parseVoucherLines(inv.itemsJson).reduce((ls, ln) => ls + Number(ln.qty || 0), 0);
      }, 0);

      const closeShortQty = so.status === 'SHORT_CLOSED' ? Math.max(0, orderQty - invoicedQty) : gov.closeShortQty;
      const dueQty = Math.max(0, orderQty - invoicedQty - closeShortQty);

      const linkedPrcs = params.prcOrders.filter((p) => p.soNo === so.docNo);
      const inProcessQty = linkedPrcs
        .filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNING')
        .reduce((s, p) => s + Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0) - Number(p.rejectedQty || 0)), 0);

      const fgSerials = params.valveSerials.filter((s) => {
        const sf7 = inferSf7FromSerial(s);
        return (s.soNo === so.docNo || sf7.salesOrderRef === so.docNo) && sf7.warehouse === 'FG';
      });

      const dossierMissing: string[] = [];
      const allSerials = params.valveSerials.filter((s) => s.soNo === so.docNo || inferSf7FromSerial(s).salesOrderRef === so.docNo);
      if (allSerials.length > 0 && !allSerials.some((s) => s.hydroResult === 'PASS')) {
        dossierMissing.push('API 598 Hydro/Seat Cert');
      }
      if (allSerials.length > 0 && allSerials.some((s) => !s.mtcNo.trim())) {
        dossierMissing.push('EN 10204 MTC Book');
      }
      if (gov.isIbrOrder || (qap.inspectionAgency && !qap.inspectionAgency.toLowerCase().includes('in-house'))) {
        const tpiOk = params.qaRecords.some((r) => r.recordType === 'TPI_INSPECTION' && r.soNo === so.docNo && r.status === 'RELEASED');
        if (!tpiOk) dossierMissing.push('TPI / IBR Release Note (IRN)');
      }

      return {
        soId: so.id,
        soNo: so.docNo,
        soDate: so.docDate,
        deliveryDate: so.deliveryDate,
        customerName: so.customerName,
        isIbrOrder: gov.isIbrOrder,
        approvalState: gov.approvalState,
        orderQty,
        invoicedQty,
        inProcessQty,
        closeShortQty,
        dueQty,
        fgAvailableSerialCount: fgSerials.length,
        dossierReady: dossierMissing.length === 0,
        dossierMissing,
      };
    });
}

// ---------------------------------------------------------------------------
// 4. 360-DEGREE GLOBAL TRACEABILITY EXPLORER
// ---------------------------------------------------------------------------

export interface TraceabilityDossier360 {
  query: string;
  matchedType: 'SERIAL' | 'HEAT' | 'SO' | 'PRC' | 'GRN' | 'INVOICE' | 'NONE';
  headline: string;
  salesSection: {
    salesOrders: SalesDocRecord[];
    customers: string[];
    isIbr: boolean;
  };
  procurementAndRawSection: {
    purchaseDocs: PurchaseDocRecord[];
    storeTxns: StoreTxnRecord[];
    ibrMtcs: IbrMtcRecord[];
    ibrLogs: IbrLogRecord[];
    heatNumbers: string[];
  };
  subcontractSection: {
    challans: OutsourceChallanRecord[];
    vendors: string[];
    dcCount: number;
  };
  manufacturingAndQaSection: {
    prcs: PrcRecord[];
    processLogs: ProcessLogRecord[];
    qcRecords: QcRecord[];
    tpiRecords: QaComplianceRecord[];
  };
  fgAndDispatchSection: {
    serials: ValveSerialRecord[];
    dispatches: DispatchRecord[];
    invoices: FinanceVoucherRecord[];
  };
}

export function build360TraceabilityDossier(params: {
  rawQuery: string;
  salesDocs: SalesDocRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  qaComplianceRecords: QaComplianceRecord[];
  valveSerials: ValveSerialRecord[];
  dispatchRecords: DispatchRecord[];
  financeVouchers: FinanceVoucherRecord[];
  ibrMtcs: IbrMtcRecord[];
  ibrLogs: IbrLogRecord[];
}): TraceabilityDossier360 {
  const q = params.rawQuery.trim().toLowerCase();
  if (!q) {
    return {
      query: '',
      matchedType: 'NONE',
      headline: 'Enter a Valve Serial, Heat No., SO No., PRC No., GRN No., or Invoice No.',
      salesSection: { salesOrders: [], customers: [], isIbr: false },
      procurementAndRawSection: { purchaseDocs: [], storeTxns: [], ibrMtcs: [], ibrLogs: [], heatNumbers: [] },
      subcontractSection: { challans: [], vendors: [], dcCount: 0 },
      manufacturingAndQaSection: { prcs: [], processLogs: [], qcRecords: [], tpiRecords: [] },
      fgAndDispatchSection: { serials: [], dispatches: [], invoices: [] },
    };
  }

  const serialHits = params.valveSerials.filter(
    (s) =>
      s.serialNo.toLowerCase().includes(q) ||
      s.bodyHeatNo.toLowerCase().includes(q) ||
      s.bonnetHeatNo.toLowerCase().includes(q) ||
      s.trimHeatNo.toLowerCase().includes(q) ||
      s.soNo.toLowerCase().includes(q) ||
      s.prcNo.toLowerCase().includes(q) ||
      s.invoiceNo.toLowerCase().includes(q) ||
      s.dcNo.toLowerCase().includes(q)
  );
  const soHitsDirect = params.salesDocs.filter((d) => d.docType === 'SALES_ORDER' && d.docNo.toLowerCase().includes(q));
  const prcHitsDirect = params.prcOrders.filter((p) => p.prcNo.toLowerCase().includes(q) || p.heatNo.toLowerCase().includes(q) || p.soNo.toLowerCase().includes(q));
  const storeHitsDirect = params.storeTxns.filter((t) => t.docNo.toLowerCase().includes(q) || t.heatBatchNo.toLowerCase().includes(q) || t.poNo.toLowerCase().includes(q) || t.prcNo.toLowerCase().includes(q));
  const invHitsDirect = params.financeVouchers.filter((v) => v.voucherNo.toLowerCase().includes(q) || v.soOrPoNo.toLowerCase().includes(q));

  const soSet = new Set<string>();
  const prcSet = new Set<string>();
  const heatSet = new Set<string>();
  const poSet = new Set<string>();
  const invSet = new Set<string>();

  serialHits.forEach((s) => {
    if (s.soNo) soSet.add(s.soNo);
    const sf7 = inferSf7FromSerial(s);
    if (sf7.salesOrderRef) soSet.add(sf7.salesOrderRef);
    if (s.prcNo) prcSet.add(s.prcNo);
    if (s.bodyHeatNo) heatSet.add(s.bodyHeatNo);
    if (s.bonnetHeatNo) heatSet.add(s.bonnetHeatNo);
    if (s.trimHeatNo) heatSet.add(s.trimHeatNo);
    if (s.invoiceNo) invSet.add(s.invoiceNo);
  });
  soHitsDirect.forEach((so) => soSet.add(so.docNo));
  prcHitsDirect.forEach((p) => {
    prcSet.add(p.prcNo);
    if (p.soNo) soSet.add(p.soNo);
    if (p.heatNo) heatSet.add(p.heatNo);
  });
  storeHitsDirect.forEach((t) => {
    if (t.prcNo) prcSet.add(t.prcNo);
    if (t.heatBatchNo) heatSet.add(t.heatBatchNo);
    if (t.poNo) poSet.add(t.poNo);
    const wh = parseStoreWarehouseMeta(t);
    if (wh.salesOrderRef) soSet.add(wh.salesOrderRef);
  });
  invHitsDirect.forEach((inv) => {
    invSet.add(inv.voucherNo);
    if (inv.soOrPoNo) soSet.add(inv.soOrPoNo);
    const im = parseInvoiceGovernanceMeta(inv);
    if (im.salesOrderRef) soSet.add(im.salesOrderRef);
  });

  // Expand 1 hop outward using soSet / prcSet / heatSet
  const prcs = params.prcOrders.filter((p) => prcSet.has(p.prcNo) || (p.soNo && soSet.has(p.soNo)) || (p.heatNo && heatSet.has(p.heatNo)));
  prcs.forEach((p) => {
    prcSet.add(p.prcNo);
    if (p.soNo) soSet.add(p.soNo);
    if (p.heatNo) heatSet.add(p.heatNo);
  });

  const serials = params.valveSerials.filter(
    (s) =>
      serialHits.some((h) => h.id === s.id) ||
      prcSet.has(s.prcNo) ||
      soSet.has(s.soNo) ||
      soSet.has(inferSf7FromSerial(s).salesOrderRef) ||
      heatSet.has(s.bodyHeatNo) ||
      invSet.has(s.invoiceNo)
  );
  const salesOrders = params.salesDocs.filter((d) => d.docType === 'SALES_ORDER' && soSet.has(d.docNo));
  const storeTxns = params.storeTxns.filter((t) => {
    const wh = parseStoreWarehouseMeta(t);
    return (
      storeHitsDirect.some((h) => h.id === t.id) ||
      prcSet.has(t.prcNo) ||
      heatSet.has(t.heatBatchNo) ||
      soSet.has(wh.salesOrderRef) ||
      poSet.has(t.poNo)
    );
  });
  storeTxns.forEach((t) => {
    if (t.poNo) poSet.add(t.poNo);
    if (t.heatBatchNo) heatSet.add(t.heatBatchNo);
  });

  const purchaseDocs = params.purchaseDocs.filter(
    (p) => poSet.has(p.docNo) || p.docNo.toLowerCase().includes(q) || (p.refNo && soSet.has(p.refNo))
  );
  const challans = params.outsourceChallans.filter(
    (c) => prcSet.has(c.prcNo) || soSet.has(parseOutsourceScoMeta(c).salesOrderRef) || c.challanNo.toLowerCase().includes(q)
  );
  const processLogs = params.processLogs.filter((l) => prcSet.has(l.prcNo));
  const qcRecords = params.qcRecords.filter((qc) => {
    let ser = '';
    try {
      ser = String(JSON.parse(qc.detailsJson || '{}').serialNo || '');
    } catch {
      // ignore
    }
    return prcSet.has(qc.prcNo) || heatSet.has(qc.heatNo) || serials.some((s) => s.serialNo === ser) || qc.reportNo.toLowerCase().includes(q);
  });
  const tpiRecords = params.qaComplianceRecords.filter(
    (r) => soSet.has(r.soNo) || prcSet.has(r.prcNo) || r.docNo.toLowerCase().includes(q)
  );
  const dispatches = params.dispatchRecords.filter(
    (d) => soSet.has(d.soNo) || prcSet.has(d.prcNo) || invSet.has(d.invoiceNo) || d.dispatchNo.toLowerCase().includes(q)
  );
  const invoices = params.financeVouchers.filter(
    (v) =>
      (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') &&
      (invSet.has(v.voucherNo) || soSet.has(v.soOrPoNo) || soSet.has(parseInvoiceGovernanceMeta(v).salesOrderRef))
  );
  const ibrMtcs = params.ibrMtcs.filter((m) => heatSet.has(m.heatNo) || m.no.toLowerCase().includes(q));
  const ibrLogs = params.ibrLogs.filter((l) => soSet.has(l.orderNo) || prcSet.has(l.prcNo || '') || l.srNo.toLowerCase().includes(q));

  const matchedType: TraceabilityDossier360['matchedType'] =
    serialHits.length > 0
      ? 'SERIAL'
      : soHitsDirect.length > 0
        ? 'SO'
        : prcHitsDirect.length > 0
          ? 'PRC'
          : invHitsDirect.length > 0
            ? 'INVOICE'
            : storeHitsDirect.length > 0
              ? storeHitsDirect[0].heatBatchNo.toLowerCase().includes(q)
                ? 'HEAT'
                : 'GRN'
              : 'NONE';

  return {
    query: params.rawQuery,
    matchedType,
    headline:
      matchedType === 'NONE'
        ? `No linked records found for "${params.rawQuery}".`
        : `${matchedType} Traceability: ${salesOrders.length} SO | ${serials.length} Serials | ${heatSet.size} Heats | ${qcRecords.length} QC Docs | ${invoices.length} Invoices`,
    salesSection: {
      salesOrders,
      customers: Array.from(new Set(salesOrders.map((s) => s.customerName).filter(Boolean))),
      isIbr: salesOrders.some((so) => parseSalesGovernanceMeta(so).isIbrOrder),
    },
    procurementAndRawSection: {
      purchaseDocs,
      storeTxns,
      ibrMtcs,
      ibrLogs,
      heatNumbers: Array.from(heatSet),
    },
    subcontractSection: {
      challans,
      vendors: Array.from(new Set(challans.map((c) => c.vendorName).filter(Boolean))),
      dcCount: storeTxns.filter((t) => t.txnType === 'OUT_CHALLAN').length,
    },
    manufacturingAndQaSection: {
      prcs,
      processLogs,
      qcRecords,
      tpiRecords,
    },
    fgAndDispatchSection: {
      serials,
      dispatches,
      invoices,
    },
  };
}

// ---------------------------------------------------------------------------
// 5. SAFE OPT-IN DUAL ENTERPRISE DEMO SCENARIO GENERATOR
// ---------------------------------------------------------------------------

export interface DemoScenarioBundle {
  items: Array<{ docId: string; data: Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  boms: Array<{ docId: string; data: Omit<BomDefinitionRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  salesDocs: Array<{ docId: string; data: Omit<SalesDocRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  purchaseDocs: Array<{ docId: string; data: Omit<PurchaseDocRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  storeTxns: Array<{ docId: string; data: Omit<StoreTxnRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  outsourceChallans: Array<{ docId: string; data: Omit<OutsourceChallanRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  prcs: Array<{ docId: string; data: Omit<PrcRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  serials: Array<{ docId: string; data: Omit<ValveSerialRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  qcRecords: Array<{ docId: string; data: Omit<QcRecord, 'id' | 'memberUids' | 'createdBy'> }>;
  qaRecords: Array<{ docId: string; data: Omit<QaComplianceRecord, 'id' | 'memberUids' | 'createdBy'> }>;
}

export function buildDualEnterpriseDemoBundle(fy: string, actorName: string): DemoScenarioBundle {
  const today = '26-12-2026';
  const deliv1 = '15-01-2027';
  const deliv2 = '25-01-2027';

  // Items (IBR 6" Gate Valve + SFG Machined Body + RAW WCB Casting, and Non-IBR 2" Gate Valve + A105 Bar)
  const items: DemoScenarioBundle['items'] = [
    {
      docId: 'demo_fg_gate_6_wcb',
      data: {
        itemType: 'FINISH_GOODS',
        itemCode: 'FG-GV150-6WCB',
        itemName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
        category: 'GATE VALVE',
        groupName: 'CAST GATE VALVE 150# WCB',
        materialGrade: 'ASTM A216 WCB',
        uom: 'NOS',
        hsnCode: '84818030',
        gstPercent: 18,
        price: 28500,
        weightKg: 84,
        minStockQty: 2,
        stockQty: 0,
        wipQty: 5,
        demandQty: 5,
        poQty: 0,
        pendingQcQty: 0,
        mfgStatus: 'Order Specific',
        makeBrand: 'GVPL',
        packingType: 'Wooden Crate',
        bomSummary: mergeItemPolicyMeta('6" 150# WCB MACHINED BODY (SFG)|1\n6" 150# WCB BONNET & WEDGE SET|1', {
          procurementType: 'MANUFACTURE',
          trackingRule: 'SERIALIZED',
          qcPolicy: 'QC_REQUIRED',
          defaultSourceWarehouse: 'FG',
          lotPrefixRule: 'GV6',
          leadTimeDays: 14,
        }),
        remark: 'IBR Boiler Service Valve',
      },
    },
    {
      docId: 'demo_sfg_body_6_wcb',
      data: {
        itemType: 'SEMI_FINISH',
        itemCode: 'SF-BD150-6WCB',
        itemName: '6" 150# WCB MACHINED BODY (SFG)',
        category: 'SEMI FINISH',
        groupName: '',
        materialGrade: 'ASTM A216 WCB',
        uom: 'NOS',
        hsnCode: '73259999',
        gstPercent: 18,
        price: 11200,
        weightKg: 48,
        minStockQty: 5,
        stockQty: 3,
        wipQty: 5,
        demandQty: 5,
        poQty: 0,
        pendingQcQty: 0,
        mfgStatus: 'Regular',
        makeBrand: 'GVPL',
        packingType: 'Pallet',
        bomSummary: mergeItemPolicyMeta('6" 150# WCB RAW BODY CASTING|1', {
          procurementType: 'MANUFACTURE',
          trackingRule: 'LOT_HEAT',
          qcPolicy: 'QC_REQUIRED',
          defaultSourceWarehouse: 'SFG',
          lotPrefixRule: 'SF6',
          leadTimeDays: 7,
        }),
        remark: 'Sub-assembly Machined Body',
      },
    },
    {
      docId: 'demo_rm_cast_6_wcb',
      data: {
        itemType: 'RAW_MATERIAL',
        itemCode: 'RM-CST150-6WCB',
        itemName: '6" 150# WCB RAW BODY CASTING',
        category: 'CASTING',
        groupName: '',
        materialGrade: 'ASTM A216 WCB',
        uom: 'NOS',
        hsnCode: '73259999',
        gstPercent: 18,
        price: 6800,
        weightKg: 54,
        minStockQty: 4,
        stockQty: 5,
        wipQty: 0,
        demandQty: 5,
        poQty: 0,
        pendingQcQty: 2,
        mfgStatus: 'Regular',
        makeBrand: 'Foundry',
        packingType: 'Loose',
        bomSummary: mergeItemPolicyMeta('', {
          procurementType: 'PURCHASE',
          trackingRule: 'LOT_HEAT',
          qcPolicy: 'QC_REQUIRED',
          defaultSourceWarehouse: 'RAW',
          lotPrefixRule: 'HTWCB',
          leadTimeDays: 10,
        }),
        remark: 'IBR Form III-C mandatory foundry casting',
      },
    },
    {
      docId: 'demo_fg_gate_2_a105',
      data: {
        itemType: 'FINISH_GOODS',
        itemCode: 'FG-GV300-2A105',
        itemName: '2" 300# FORGED GATE VALVE A-105 RF',
        category: 'GATE VALVE',
        groupName: 'FORGED GATE VALVE 300# A105',
        materialGrade: 'ASTM A 105',
        uom: 'NOS',
        hsnCode: '84818030',
        gstPercent: 18,
        price: 6400,
        weightKg: 11.5,
        minStockQty: 10,
        stockQty: 0,
        wipQty: 0,
        demandQty: 10,
        poQty: 0,
        pendingQcQty: 0,
        mfgStatus: 'Regular',
        makeBrand: 'GVPL',
        packingType: 'Wooden Box',
        bomSummary: mergeItemPolicyMeta('90MM ROUND BAR ASTM A105|12', {
          procurementType: 'MANUFACTURE',
          trackingRule: 'SERIALIZED',
          qcPolicy: 'QC_REQUIRED',
          defaultSourceWarehouse: 'FG',
          lotPrefixRule: 'GV2',
          leadTimeDays: 10,
        }),
        remark: 'Non-IBR API 602 Ready for MRP Demo',
      },
    },
    {
      docId: 'demo_rm_bar_90_a105',
      data: {
        itemType: 'RAW_MATERIAL',
        itemCode: 'RM-BAR90-A105',
        itemName: '90MM ROUND BAR ASTM A105',
        category: 'ROUND BAR',
        groupName: '',
        materialGrade: 'ASTM A 105',
        uom: 'KGS',
        hsnCode: '72141090',
        gstPercent: 18,
        price: 82,
        weightKg: 1,
        minStockQty: 100,
        stockQty: 40,
        wipQty: 0,
        demandQty: 120,
        poQty: 0,
        pendingQcQty: 0,
        mfgStatus: 'Regular',
        makeBrand: 'Mill',
        packingType: 'Bundle',
        bomSummary: mergeItemPolicyMeta('', {
          procurementType: 'PURCHASE',
          trackingRule: 'LOT_HEAT',
          qcPolicy: 'QC_REQUIRED',
          defaultSourceWarehouse: 'RAW',
          lotPrefixRule: 'HTA105',
          leadTimeDays: 5,
        }),
        remark: 'Net shortage 80 KGS for Non-IBR 2" SO',
      },
    },
  ];

  // Multi-Level BOMs
  const boms: DemoScenarioBundle['boms'] = [
    {
      docId: 'demo_bom_sfg_6wcb',
      data: {
        parentItemId: 'demo_sfg_body_6_wcb',
        parentItemCode: 'SF-BD150-6WCB',
        parentItemName: '6" 150# WCB MACHINED BODY (SFG)',
        drawingNo: 'DRG-SFG-6WCB-01',
        drawingRev: 'R1',
        revisionDate: today,
        bomLinesJson: JSON.stringify([
          {
            partCode: 'RM-CST150-6WCB',
            partName: '6" 150# WCB RAW BODY CASTING',
            componentType: 'RAW_MATERIAL',
            materialGrade: 'ASTM A216 WCB',
            qtyPerValve: 1,
            uom: 'NOS',
            unitCost: 6800,
            stageUsed: 'VMC Machining',
            remark: 'Subcontract CNC Turning + In-House VMC',
          },
        ]),
        workbenchJson: JSON.stringify({
          multiLevelHeader: {
            bomNumber: 'BOM-SFG-6WCB',
            bomType: 'SUB_ASSEMBLY',
            effectiveFromDate: '01-04-2026',
            effectiveToDate: '31-03-2028',
            gadRef: 'GAD-6WCB-150',
            qapRef: 'QAP-IBR-6WCB',
            leadTimeDays: 7,
          },
          routingSteps: [
            { seq: 1, processNo: 'OP-10', processName: 'CNC Machining', workCenter: 'Rajkot Job-Work Vendor', executionType: 'SUBCONTRACT', requiresQcInspection: true, leadTimeDays: 4, processCost: 950 },
            { seq: 2, processNo: 'OP-20', processName: 'VMC Machining', workCenter: 'In-House VMC-01', executionType: 'INSIDE', requiresQcInspection: true, leadTimeDays: 3, processCost: 650 },
          ],
          bomMaterials: [
            { partCode: 'RM-CST150-6WCB', componentName: '6" 150# WCB RAW BODY CASTING', requiredQty: 1, uom: 'NOS', unitCost: 6800, requiredInProcess: 'CNC Machining', alternativeOf: '', remark: 'IBR Heat tracked' },
          ],
        }),
        totalEstCost: 8400,
        status: 'ACTIVE',
        remark: 'Sub-Assembly BOM for 6" WCB Body',
      },
    },
    {
      docId: 'demo_bom_fg_6wcb',
      data: {
        parentItemId: 'demo_fg_gate_6_wcb',
        parentItemCode: 'FG-GV150-6WCB',
        parentItemName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
        drawingNo: 'GAD-6WCB-150',
        drawingRev: 'R2',
        revisionDate: today,
        bomLinesJson: JSON.stringify([
          {
            partCode: 'SF-BD150-6WCB',
            partName: '6" 150# WCB MACHINED BODY (SFG)',
            componentType: 'SEMI_FINISH',
            materialGrade: 'ASTM A216 WCB',
            qtyPerValve: 1,
            uom: 'NOS',
            unitCost: 11200,
            stageUsed: 'Assembly',
            childBomId: 'demo_bom_sfg_6wcb',
            childBomNo: 'BOM-SFG-6WCB',
            remark: 'Linked Multi-Level SFG Child BOM',
          },
        ]),
        workbenchJson: JSON.stringify({
          multiLevelHeader: {
            bomNumber: 'BOM-FG-6WCB-IBR',
            bomType: 'MAIN_VALVE',
            effectiveFromDate: '01-04-2026',
            effectiveToDate: '31-03-2028',
            gadRef: 'GAD-6WCB-150',
            qapRef: 'QAP-IBR-6WCB',
            leadTimeDays: 14,
          },
          routingSteps: [
            { seq: 1, processNo: 'OP-01', processName: 'Assembly', workCenter: 'Main Assembly Bay', executionType: 'INSIDE', requiresQcInspection: false, leadTimeDays: 2, processCost: 450 },
            { seq: 2, processNo: 'OP-02', processName: 'Testing', workCenter: 'API 598 Hydro Lab', executionType: 'INSIDE', requiresQcInspection: true, leadTimeDays: 2, processCost: 350 },
            { seq: 3, processNo: 'OP-03', processName: 'Shot Blasting', workCenter: 'Blasting Booth', executionType: 'INSIDE', requiresQcInspection: true, leadTimeDays: 1, processCost: 180 },
            { seq: 4, processNo: 'OP-04', processName: 'Painting & DFT', workCenter: 'Paint Bay', executionType: 'INSIDE', requiresQcInspection: true, leadTimeDays: 2, processCost: 240 },
            { seq: 5, processNo: 'OP-05', processName: 'Final Inspection', workCenter: 'IBR / TPI Witness Bay', executionType: 'INSIDE', requiresQcInspection: true, leadTimeDays: 2, processCost: 300 },
          ],
          bomMaterials: [
            { partCode: 'SF-BD150-6WCB', componentName: '6" 150# WCB MACHINED BODY (SFG)', requiredQty: 1, uom: 'NOS', unitCost: 11200, requiredInProcess: 'Assembly', alternativeOf: '', remark: 'Child BOM BOM-SFG-6WCB' },
          ],
        }),
        totalEstCost: 12720,
        status: 'ACTIVE',
        remark: 'Multi-Level IBR 6" Gate Valve BOM',
      },
    },
    {
      docId: 'demo_bom_fg_2a105',
      data: {
        parentItemId: 'demo_fg_gate_2_a105',
        parentItemCode: 'FG-GV300-2A105',
        parentItemName: '2" 300# FORGED GATE VALVE A-105 RF',
        drawingNo: 'GAD-2A105-300',
        drawingRev: 'R0',
        revisionDate: today,
        bomLinesJson: JSON.stringify([
          {
            partCode: 'RM-BAR90-A105',
            partName: '90MM ROUND BAR ASTM A105',
            componentType: 'RAW_MATERIAL',
            materialGrade: 'ASTM A 105',
            qtyPerValve: 12,
            uom: 'KGS',
            unitCost: 82,
            stageUsed: 'Cutting',
            remark: 'Forged billet consumption 12 kg/valve',
          },
        ]),
        workbenchJson: JSON.stringify({
          multiLevelHeader: {
            bomNumber: 'BOM-FG-2A105',
            bomType: 'MAIN_VALVE',
            effectiveFromDate: '01-04-2026',
            effectiveToDate: '',
            gadRef: 'GAD-2A105-300',
            qapRef: 'QAP-API602-STD',
            leadTimeDays: 10,
          },
          bomMaterials: [
            { partCode: 'RM-BAR90-A105', componentName: '90MM ROUND BAR ASTM A105', requiredQty: 12, uom: 'KGS', unitCost: 82, requiredInProcess: 'Cutting', alternativeOf: '', remark: '' },
          ],
        }),
        totalEstCost: 1480,
        status: 'ACTIVE',
        remark: 'Non-IBR Forged Gate Valve BOM',
      },
    },
  ];

  // Sales Orders: SO-DEMO-IBR-01 (IBR) & SO-DEMO-STD-02 (Non-IBR Approved ready for live MRP testing)
  const so1No = `SO/${fy}/901`;
  const so2No = `SO/${fy}/902`;
  const salesDocs: DemoScenarioBundle['salesDocs'] = [
    {
      docId: 'demo_so_ibr_901',
      data: {
        docType: 'SALES_ORDER',
        docNo: so1No,
        docDate: today,
        revNo: '00',
        customerName: 'HAWA ENGINEERS LTD.',
        customerGstin: '24AAACH1234F1Z5',
        currency: 'INR',
        gstType: 'LOCAL',
        refNo: 'PO-HAWA-IBR-601',
        refDate: today,
        deliveryDate: deliv1,
        sourceDocId: '',
        sourceDocNo: '',
        feasibleStatus: 'FEASIBLE',
        status: 'APPROVED',
        itemsJson: serializeSalesLines([
          {
            itemId: 'demo_fg_gate_6_wcb',
            itemCode: 'FG-GV150-6WCB',
            itemName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
            partDrgNo: 'DRG-6WCB-150',
            materialGrade: 'ASTM A216 WCB',
            hsnCode: '84818030',
            uom: 'NOS',
            fgWeightKg: 84,
            annualVol: 120,
            moqQty: 1,
            qty: 5,
            price: 28500,
            toolCost: 0,
            discPercent: 0,
            gstPercent: 18,
            revisionNo: '00',
            drawingReceipt: 'YES',
            deliveryDate: deliv1,
            remark: 'IBR Demo Order',
          },
        ]),
        subTotal: 142500,
        freightAmount: 0,
        packingAmount: 0,
        cgstAmount: 12825,
        sgstAmount: 12825,
        igstAmount: 0,
        roundOffAmount: 0,
        netAmount: 168150,
        termsAndConditions: mergeSalesGovernanceMeta('IBR Form III-C + TUV Witness mandatory.', {
          subVoucherType: 'IBR_ORDER',
          incoterms: 'EXW',
          paymentTerms: '30 Days Against Dispatch',
          shipVia: 'Dedicated Truck',
          cpcCode: 'IBR-BLR-06',
          isIbrOrder: true,
          closeShortQty: 0,
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
          salesOrderRef: so1No,
        }),
        approvedBy: actorName,
        approvedDate: today,
        createdByName: actorName,
        updatedByName: actorName,
        remark: mergeSalesQapMeta('Enterprise Demo Scenario 1: IBR 6" Gate Valve', {
          designStandard: 'API 600',
          pressureClass: '150#',
          sizeNbDn: '6" (DN150)',
          endConnection: 'Flanged RF',
          inspectionAgency: 'IBR (Indian Boiler Regulations)',
          qapStatus: 'APPROVED',
          qapDocRef: 'QAP-IBR-6WCB',
          gadStatus: 'APPROVED',
          gadDocRef: 'GAD-6WCB-150',
        }),
      },
    },
    {
      docId: 'demo_so_nonibr_902',
      data: {
        docType: 'SALES_ORDER',
        docNo: so2No,
        docDate: today,
        revNo: '00',
        customerName: 'JAIN ENTERPRISE',
        customerGstin: '24AABCJ9988D1Z2',
        currency: 'INR',
        gstType: 'LOCAL',
        refNo: 'PO-JE-300-20',
        refDate: today,
        deliveryDate: deliv2,
        sourceDocId: '',
        sourceDocNo: '',
        feasibleStatus: 'FEASIBLE',
        status: 'APPROVED',
        itemsJson: serializeSalesLines([
          {
            itemId: 'demo_fg_gate_2_a105',
            itemCode: 'FG-GV300-2A105',
            itemName: '2" 300# FORGED GATE VALVE A-105 RF',
            partDrgNo: 'DRG-2A105-300',
            materialGrade: 'ASTM A105',
            hsnCode: '84818030',
            uom: 'NOS',
            fgWeightKg: 14,
            annualVol: 300,
            moqQty: 1,
            qty: 10,
            price: 6400,
            toolCost: 0,
            discPercent: 0,
            gstPercent: 18,
            revisionNo: '00',
            drawingReceipt: 'YES',
            deliveryDate: deliv2,
            remark: 'Non-IBR Demo Order',
          },
        ]),
        subTotal: 64000,
        freightAmount: 0,
        packingAmount: 0,
        cgstAmount: 5760,
        sgstAmount: 5760,
        igstAmount: 0,
        roundOffAmount: 0,
        netAmount: 75520,
        termsAndConditions: mergeSalesGovernanceMeta('Standard Non-IBR API 602 order ready for live MRP testing.', {
          subVoucherType: 'DOMESTIC',
          incoterms: 'EXW',
          paymentTerms: '45 Days Net',
          shipVia: 'Road Transport',
          cpcCode: '',
          isIbrOrder: false,
          closeShortQty: 0,
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
          salesOrderRef: so2No,
        }),
        approvedBy: actorName,
        approvedDate: today,
        createdByName: actorName,
        updatedByName: actorName,
        remark: 'Enterprise Demo Scenario 2: Non-IBR 2" Forged Gate Valve (Ready for MRP Run)',
      },
    },
  ];

  // Linked Purchase, Store (1 Approved IBR GRN + 1 Quarantine Hold GRN + 1 MIV), SCO/DC, PRC, Serials (1100000 & 1110000), QC
  const poNo = `PO/${fy}/901`;
  const prNo = `PR/${fy}/901`;
  const mrpNo = `MRP/${fy}/901`;
  const prcNo = `PRC/${fy}/901`;
  const scoNo = `VC/${fy}/901`;

  const purchaseDocs: DemoScenarioBundle['purchaseDocs'] = [
    {
      docId: 'demo_pr_wcb_901',
      data: {
        docType: 'INDENT',
        docNo: prNo,
        docDate: today,
        deliveryDate: deliv1,
        partyName: 'MRP AUTO INDENT',
        gstin: '',
        refNo: so1No,
        indentRefNo: mrpNo,
        itemName: '6" 150# WCB RAW BODY CASTING',
        uom: 'NOS',
        orderQty: 7,
        receiveQty: 7,
        pendingQty: 0,
        rate: 6800,
        discount: 0,
        cgstPercent: 9,
        sgstPercent: 9,
        igstPercent: 0,
        tcsAmount: 0,
        tdsAmount: 0,
        roundOff: 0,
        subTotal: 47600,
        netAmount: 56168,
        leadTimeDays: 10,
        moq: 1,
        termsText: mergePurchaseGovernanceMeta('Linked to IBR SO.', {
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          preDispatchMtcRequired: true,
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
        }),
        status: 'COMPLETED',
        lineItemsText: JSON.stringify([{ itemName: '6" 150# WCB RAW BODY CASTING', uom: 'NOS', hsnCode: '73259999', qty: 7, rate: 6800, gstPercent: 18 }]),
        remark: `MRP Auto Indent | SO: ${so1No}`,
      },
    },
    {
      docId: 'demo_po_wcb_901',
      data: {
        docType: 'PO',
        docNo: poNo,
        docDate: today,
        deliveryDate: deliv1,
        partyName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
        gstin: '24AAACS5521L1Z8',
        refNo: so1No,
        indentRefNo: prNo,
        itemName: '6" 150# WCB RAW BODY CASTING',
        uom: 'NOS',
        orderQty: 7,
        receiveQty: 7,
        pendingQty: 0,
        rate: 6800,
        discount: 0,
        cgstPercent: 9,
        sgstPercent: 9,
        igstPercent: 0,
        tcsAmount: 0,
        tdsAmount: 0,
        roundOff: 0,
        subTotal: 47600,
        netAmount: 56168,
        leadTimeDays: 10,
        moq: 1,
        termsText: mergePurchaseGovernanceMeta('EN 10204 3.1 + IBR Form III-C required with delivery.', {
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          preDispatchMtcRequired: true,
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
        }),
        status: 'COMPLETED',
        lineItemsText: JSON.stringify([{ itemName: '6" 150# WCB RAW BODY CASTING', uom: 'NOS', hsnCode: '73259999', qty: 7, rate: 6800, gstPercent: 18 }]),
        remark: `SO: ${so1No} | MRP: ${mrpNo}`,
      },
    },
  ];

  const storeTxns: DemoScenarioBundle['storeTxns'] = [
    {
      docId: 'demo_grn_wcb_pass_901',
      data: {
        txnType: 'GRN',
        docNo: `GRN/${fy}/901`,
        txnDate: today,
        grnType: 'Purchase',
        partyName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
        poNo,
        prcNo,
        challanInvNo: 'STF/26/901',
        itemName: '6" 150# WCB RAW BODY CASTING',
        itemCategory: 'RAW_MATERIAL',
        uom: 'NOS',
        location: 'RAW',
        rack: 'IBR-A1',
        heatBatchNo: 'HT-WCB-901',
        qty: 5,
        acceptedQty: 5,
        rejectedQty: 0,
        stockBefore: 0,
        price: 6800,
        returnable: false,
        finalStore: true,
        issuedTo: 'RAW',
        lineItemsText: mergeStoreWarehouseMeta('[]', {
          warehouseBucket: 'RAW',
          mrNo: '',
          mivNo: '',
          receiverType: 'STORE',
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          scoNo: '',
          dcNo: '',
          grnScNo: '',
          testCertNo: 'IBR-IIIC-901 / MTC-3.1',
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
        }),
        status: 'COMPLETED',
        remark: 'IBR Form III-C + MTC 3.1 Verified',
      },
    },
    {
      docId: 'demo_grn_wcb_hold_902',
      data: {
        txnType: 'GRN',
        docNo: `GRN/${fy}/902`,
        txnDate: today,
        grnType: 'Purchase',
        partyName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
        poNo,
        prcNo: '',
        challanInvNo: 'STF/26/902',
        itemName: '6" 150# WCB RAW BODY CASTING',
        itemCategory: 'RAW_MATERIAL',
        uom: 'NOS',
        location: 'QUARANTINE',
        rack: 'IQC-HOLD',
        heatBatchNo: 'HT-WCB-902',
        qty: 2,
        acceptedQty: 0,
        rejectedQty: 0,
        stockBefore: 5,
        price: 6800,
        returnable: false,
        finalStore: false,
        issuedTo: 'QUARANTINE',
        lineItemsText: mergeStoreWarehouseMeta('[]', {
          warehouseBucket: 'QUARANTINE',
          mrNo: '',
          mivNo: '',
          receiverType: 'STORE',
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          scoNo: '',
          dcNo: '',
          grnScNo: '',
          testCertNo: '',
          approvalState: 'PENDING_APPROVAL',
          approvedBy: '',
          approvedAt: '',
          rejectedReason: '',
        }),
        status: 'PENDING',
        remark: 'Quarantine IQC Hold — Pending IBR Form III-C Verification',
      },
    },
    {
      docId: 'demo_miv_wcb_subcon_901',
      data: {
        txnType: 'RM_ISSUE',
        docNo: `MIV/${fy}/901`,
        txnDate: today,
        partyName: 'RADHARAMAN INDUTRIES',
        poNo: '',
        prcNo,
        challanInvNo: `DC/${fy}/901`,
        itemName: '6" 150# WCB RAW BODY CASTING',
        itemCategory: 'RAW_MATERIAL',
        uom: 'NOS',
        location: 'SUBCONTRACT_VENDOR',
        rack: 'JOBWORK',
        heatBatchNo: 'HT-WCB-901',
        qty: 5,
        acceptedQty: 5,
        stockBefore: 5,
        price: 6800,
        returnable: true,
        finalStore: false,
        issuedTo: 'SUBCONTRACTOR',
        lineItemsText: mergeStoreWarehouseMeta('[]', {
          warehouseBucket: 'SUBCONTRACT_VENDOR',
          mrNo: `MR/${fy}/901`,
          mivNo: `MIV/${fy}/901`,
          receiverType: 'SUBCONTRACTOR',
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          scoNo,
          dcNo: `DC/${fy}/901`,
          grnScNo: '',
          testCertNo: 'IBR-IIIC-901',
          approvalState: 'APPROVED',
          approvedBy: actorName,
          approvedAt: today,
          rejectedReason: '',
        }),
        status: 'ISSUED',
        remark: 'Issued via MIV to Subcontractor with Returnable DC',
      },
    },
  ];

  const outsourceChallans: DemoScenarioBundle['outsourceChallans'] = [
    {
      docId: 'demo_sco_wcb_901',
      data: {
        challanNo: scoNo,
        challanDate: today,
        deliveryDate: '05-01-2027',
        vendorName: 'RADHARAMAN INDUTRIES',
        prcNo,
        productName: '6" 150# WCB MACHINED BODY (SFG)',
        processName: 'CNC Machining',
        batchNo: 'HT-WCB-901',
        hsnCode: '73259999',
        materialGrade: 'ASTM A216 WCB',
        descriptionOfGoods: '6" 150# WCB Body Casting Machining',
        challanQty: 5,
        okQty: 0,
        rejQty: 0,
        wpReturnQty: 0,
        pendingQty: 5,
        rate: 950,
        approxRate: 950,
        materialWeight: 54,
        materialPrice: 6800,
        preProcessCost: 4750,
        materialValue: 34000,
        nextProcess: 'VMC Machining',
        nextProcessQty: 5,
        transportName: 'CHAUDHARY PARCEL',
        vehicleNo: 'GJ03BW9012',
        status: 'PENDING',
        remark: mergeOutsourceScoMeta('Open Returnable Conversion DC — Ready for GRN-SC Offset', {
          scoNo,
          sacCode: '998821',
          conversionFactor: 1,
          gstPercent: 18,
          includeCost: true,
          salesOrderRef: so1No,
          mrpRef: mrpNo,
          dcNo: `DC/${fy}/901`,
          grnScNo: '',
          processedQty: 0,
          unprocessedQty: 0,
          declaredScrapQty: 0,
          cutSampleQty: 0,
          approvalState: 'APPROVED',
          lotHeatNo: 'HT-WCB-901',
        }),
      },
    },
  ];

  const prcs: DemoScenarioBundle['prcs'] = [
    {
      docId: 'demo_prc_ibr_901',
      data: {
        prcNo,
        prcDate: today,
        targetDate: deliv1,
        customerName: 'HAWA ENGINEERS LTD.',
        soNo: so1No,
        soDate: today,
        custPoNo: 'PO-HAWA-IBR-601',
        productName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
        valveCategory: 'CAST',
        mfgRoute: 'REGULAR',
        prcType: 'REGULAR',
        batchNo: 'B-IBR-901',
        heatNo: 'HT-WCB-901',
        qty: 5,
        completedQty: 0,
        rejectedQty: 0,
        currentStage: 'Testing',
        pendingQcQty: 2,
        stageStockQty: 3,
        status: 'IN_PROGRESS',
        revisionNo: 'R2',
        instruction: 'IBR Witness & API 598 Hydro Test per Serial',
        remark: `SO: ${so1No} | MRP: ${mrpNo}`,
        orderValue: 142500,
      },
    },
  ];

  const serials: DemoScenarioBundle['serials'] = [1, 2, 3, 4, 5].map((idx) => {
    const sNo = `GV/${fy}/90${idx}`;
    const isPastTest = idx <= 3;
    const sfCode = isPastTest ? '1110000' : '1100000';
    return {
      docId: `demo_ser_ibr_90${idx}`,
      data: {
        serialNo: sNo,
        prcNo,
        soNo: so1No,
        customerName: 'HAWA ENGINEERS LTD.',
        productName: '6" 150# GATE VALVE WCB FLANGED RF (IBR)',
        valveType: 'GATE VALVE',
        sizeRating: '6" 150#',
        materialGrade: 'ASTM A216 WCB',
        bodyHeatNo: 'HT-WCB-901',
        bonnetHeatNo: 'HT-WCB-BN901',
        trimHeatNo: 'HT-SS410-901',
        chemicalSpec: 'C 0.22%, Mn 0.85%, Si 0.42%',
        mechanicalSpec: 'UTS 515 MPa, YS 275 MPa',
        shellTestBar: 30,
        seatTestBar: 22,
        airTestBar: 6,
        holdTimeSec: 60,
        hydroResult: isPastTest ? 'PASS' : 'PENDING',
        ndtStatus: isPastTest ? 'BLASTED_SA25' : 'MPI_PASS',
        finalResult: 'PENDING',
        mtcNo: `MTC/${fy}/90${idx}`,
        mtcDate: today,
        packingNo: '',
        dcNo: '',
        invoiceNo: '',
        inspectorName: actorName,
        remark: mergeSf7Meta(
          mergeSerialAssemblyMeta('', {
            stemHeatNo: 'HT-SS410-ST1',
            seatMaterial: 'Stellite 6',
            gasketSpec: 'Spiral Wound SS316+Graphite',
            glandPacking: 'Graphite',
            boltingSpec: 'B7/2H',
            actuatorMake: '',
            actuatorModel: '',
            gearRatio: '',
            limitSwitch: '',
          }),
          { sfCode, warehouse: 'WIP', salesOrderRef: so1No, mrpRef: mrpNo }
        ),
      },
    };
  });

  const qcRecords: DemoScenarioBundle['qcRecords'] = [
    {
      docId: 'demo_qc_iqc_hold_902',
      data: {
        reportNo: `IQC/${fy}/902`,
        inspectionDate: today,
        prcNo: '',
        batchNo: 'HT-WCB-902',
        heatNo: 'HT-WCB-902',
        productName: '6" 150# WCB RAW BODY CASTING',
        customerName: 'HAWA ENGINEERS LTD.',
        testCategory: 'INWARD_QC',
        testMethod: 'IBR Form III-C + PMI Verification',
        standardSpec: 'IBR 1950 / EN 10204 3.1',
        shellPressureBar: 0,
        seatPressureBar: 0,
        pneumaticPressureBar: 0,
        holdTimeSec: 0,
        inspectedQty: 2,
        acceptedQty: 0,
        rejectedQty: 0,
        inspectorName: actorName,
        result: 'HOLD',
        remarks: 'Awaiting IBR Form III-C endorsement for Heat HT-WCB-902',
        qcModule: 'INWARD_QC',
        subStatus: 'IBR_IQC_HOLD',
        refDocNo: `GRN/${fy}/902`,
        partyName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
        detailsJson: JSON.stringify({
          approvalState: 'PENDING_APPROVAL',
          ibrFormStatus: 'MISSING',
          salesOrderRef: so1No,
          mrpRef: mrpNo,
        }),
      },
    },
  ];

  const qaRecords: DemoScenarioBundle['qaRecords'] = [
    {
      docId: 'demo_tpi_ibr_901',
      data: {
        recordType: 'TPI_INSPECTION',
        docNo: `TPI/${fy}/901`,
        title: 'IBR Witness Inspection — 6" 150# WCB Gate Valve (5 Nos)',
        category: 'IBR Witness',
        gaugeCode: 'GG-03',
        nablCertNo: 'NABL-PR-400B-26',
        agencyName: 'IBR (Indian Boiler Regulations)',
        lastDate: today,
        dueDate: deliv1,
        prcNo,
        soNo: so1No,
        customerName: 'HAWA ENGINEERS LTD.',
        valveSerialNo: `GV/${fy}/901..905`,
        qapStage: '2. Hydro / Air Seat Test Witness',
        releaseNoteNo: '',
        drawingRev: 'R2',
        docCategory: 'IBR',
        effectiveDate: today,
        ownerName: actorName,
        status: 'SCHEDULED',
        remark: mergeTpiWitnessMeta('Scheduled for IBR Boiler Inspector hydro witness', {
          callLetterNo: `CALL/${fy}/901`,
          callDate: today,
          holdPoints: ['APPROVED', 'PENDING', 'PENDING', 'PENDING'],
          ibrForm3cSigned: true,
          ibrHardPunchVerified: false,
        }),
      },
    },
  ];

  return { items, boms, salesDocs, purchaseDocs, storeTxns, outsourceChallans, prcs, serials, qcRecords, qaRecords };
}
