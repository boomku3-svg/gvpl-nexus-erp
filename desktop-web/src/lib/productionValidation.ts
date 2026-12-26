import type {
  ConfigMasterRecord,
  FinanceVoucherRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  ToolingAssetRecord,
  VendorRateRecord,
} from '../types/erp';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import {
  parsePrcProcessRoute,
  type MrpForecastRow,
  type PrcProcessStep,
  type PrcRequiredMaterialLine,
} from '../data/productionCatalog';

export const PROD_EPS = 0.001;

export function roundProdQty(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.round(value * 1000) / 1000;
}

export function normProdKey(value?: string | null): string {
  return String(value || '').trim().toLowerCase();
}

export function parseStrictProdDateMillis(raw?: string | null): number | null {
  const clean = String(raw || '').trim();
  if (!clean) return null;
  let y = 0;
  let m = 0;
  let d = 0;
  const dmy = clean.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
  const iso = clean.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/);
  if (dmy) {
    d = Number(dmy[1]);
    m = Number(dmy[2]);
    y = Number(dmy[3]);
  } else if (iso) {
    y = Number(iso[1]);
    m = Number(iso[2]);
    d = Number(iso[3]);
  } else {
    return null;
  }
  if (y < 1970 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return null;
  const dt = new Date(y, m - 1, d);
  if (dt.getFullYear() !== y || dt.getMonth() !== m - 1 || dt.getDate() !== d) return null;
  return dt.getTime();
}

export interface ProductionRbacCapabilities {
  isAdmin: boolean;
  canWriteProduction: boolean;
  canModifyProduction: boolean;
  canDeleteProduction: boolean;
  canLoadProductionDefaults: boolean;
}

export function buildProductionRbacCapabilities(params: {
  isAdmin: boolean;
  canWrite: boolean;
  canModify: boolean;
  canDelete: boolean;
}): ProductionRbacCapabilities {
  const { isAdmin, canWrite, canModify, canDelete } = params;
  return {
    isAdmin,
    canWriteProduction: isAdmin || canWrite,
    canModifyProduction: isAdmin || canModify,
    canDeleteProduction: isAdmin || canDelete,
    canLoadProductionDefaults: isAdmin,
  };
}

export interface ProductionValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
}

export function validatePrcRecord(params: {
  prcNo: string;
  prcDate: string;
  targetDate: string;
  soDate?: string;
  productName: string;
  qty: number;
  completedQty: number;
  orderValue?: number;
  status: PrcRecord['status'];
  existingPrcs: PrcRecord[];
  editingId?: string;
  qcRecords?: QcRecord[];
  outsourceChallans?: OutsourceChallanRecord[];
}): ProductionValidationResult {
  const errors: string[] = [];
  const warnings: string[] = [];
  const prcNoTrim = params.prcNo.trim();
  const prodTrim = params.productName.trim();
  if (!prcNoTrim) errors.push('PRC Number is required.');
  if (!prodTrim) errors.push('Product / Valve Item is required.');

  const dup = params.existingPrcs.find(
    (p) => p.id !== (params.editingId || '') && normProdKey(p.prcNo) === normProdKey(prcNoTrim)
  );
  if (dup) {
    errors.push(`Duplicate PRC Number "${prcNoTrim}" already exists.`);
  }

  const prcDateMs = parseStrictProdDateMillis(params.prcDate);
  if (!params.prcDate.trim() || prcDateMs == null) {
    errors.push('PRC Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).');
  }
  const targetClean = params.targetDate.trim();
  if (targetClean) {
    const targetMs = parseStrictProdDateMillis(targetClean);
    if (targetMs == null) {
      errors.push('Target Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).');
    } else if (prcDateMs != null && targetMs < prcDateMs) {
      errors.push(`Target Date (${targetClean}) cannot be earlier than PRC Date (${params.prcDate}).`);
    }
  }
  const soDateClean = (params.soDate || '').trim();
  if (soDateClean && parseStrictProdDateMillis(soDateClean) == null) {
    errors.push('SO Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).');
  }

  if (!Number.isFinite(params.qty) || params.qty <= 0) {
    errors.push('Order Qty must be greater than 0.');
  }
  if (!Number.isFinite(params.completedQty) || params.completedQty < 0) {
    errors.push('Completed Qty cannot be negative.');
  } else if (Number.isFinite(params.qty) && params.qty > 0 && params.completedQty > params.qty + PROD_EPS) {
    errors.push(
      `Completed Qty (${roundProdQty(params.completedQty)}) cannot exceed Order Qty (${roundProdQty(params.qty)}).`
    );
  }
  if (params.orderValue != null && (!Number.isFinite(params.orderValue) || params.orderValue < 0)) {
    errors.push('Order Value cannot be negative.');
  }

  if (params.status === 'COMPLETED' && prcNoTrim) {
    const openChallans = (params.outsourceChallans || []).filter(
      (c) => normProdKey(c.prcNo) === normProdKey(prcNoTrim) && c.status !== 'COMPLETED'
    );
    if (openChallans.length > 0) {
      warnings.push(
        `${openChallans.length} Outsource Challan(s) for ${prcNoTrim} are still PENDING inward.`
      );
    }
    const openFinalQc = (params.qcRecords || []).filter(
      (q) =>
        normProdKey(q.prcNo) === normProdKey(prcNoTrim) &&
        (q.testCategory === 'FINAL_INSPECTION' || q.qcModule === 'FINAL_INSPECTION') &&
        q.result === 'PENDING'
    );
    if (openFinalQc.length > 0) {
      warnings.push(
        `${openFinalQc.length} Final Inspection QC ticket(s) for ${prcNoTrim} are still PENDING.`
      );
    }
  }

  return { valid: errors.length === 0, errors, warnings };
}

export interface BomStartGateSummary {
  totalLines: number;
  shortageLines: Array<{ itemName: string; required: number; issued: number; storeStock: number; shortfall: number; uom: string }>;
  unissuedCount: number;
  warnings: string[];
}

export function evaluatePrcStartGateBom(
  materials: PrcRequiredMaterialLine[],
  items: ItemRecord[]
): BomStartGateSummary {
  const shortageLines: BomStartGateSummary['shortageLines'] = [];
  let unissuedCount = 0;
  for (const m of materials) {
    const matched = items.find((i) => normProdKey(i.itemName) === normProdKey(m.itemName));
    const stock = Math.max(0, Number(matched?.stockQty || 0));
    const req = Math.max(0, Number(m.requiredQty || 0));
    const issued = Math.max(0, Number(m.issuedQty || 0));
    const pendingNeed = Math.max(0, req - issued);
    if (pendingNeed > PROD_EPS) unissuedCount++;
    if (pendingNeed > stock + PROD_EPS) {
      shortageLines.push({
        itemName: m.itemName,
        required: roundProdQty(req),
        issued: roundProdQty(issued),
        storeStock: roundProdQty(stock),
        shortfall: roundProdQty(pendingNeed - stock),
        uom: m.uom || 'NOS',
      });
    }
  }
  const warnings: string[] = [];
  if (materials.length === 0) {
    warnings.push('No BOM components linked yet — verify Store raw material issue manually.');
  } else {
    if (shortageLines.length > 0) {
      warnings.push(
        `Low Store RM stock for ${shortageLines.length} BOM item(s) (${shortageLines.slice(0, 2).map((s) => `${s.itemName}: short ${s.shortfall} ${s.uom}`).join(', ')}).`
      );
    }
    if (unissuedCount > 0) {
      warnings.push(`${unissuedCount} BOM component(s) have pending Store RM issue against this PRC.`);
    }
  }
  return {
    totalLines: materials.length,
    shortageLines,
    unissuedCount,
    warnings,
  };
}

export interface PrcStartGateEvaluation {
  hasSavedRoute: boolean;
  hasIssuedMaterial: boolean;
  requiresOverride: boolean;
  canStart: boolean;
  missingReasons: string[];
}

export function evaluatePrcStartGateRequirements(params: {
  prc: PrcRecord;
  materials: PrcRequiredMaterialLine[];
  isAdmin: boolean;
  adminOverride: boolean;
  overrideReason: string;
}): PrcStartGateEvaluation {
  const { prc, materials, isAdmin, adminOverride, overrideReason } = params;
  const savedRoute = parsePrcProcessRoute(prc.processRouteJson);
  const hasSavedRoute = savedRoute.length > 0;
  const hasIssuedMaterial =
    Number(prc.issuedQty || 0) > PROD_EPS ||
    materials.some((m) => Number(m.issuedQty || 0) > PROD_EPS);
  const missingReasons: string[] = [];
  if (!hasSavedRoute) {
    missingReasons.push('Save a Process Route on this PRC first (Set Processes).');
  }
  if (!hasIssuedMaterial) {
    missingReasons.push('Issue at least one Required Material from Store (RM_ISSUE) first.');
  }
  const requiresOverride = missingReasons.length > 0;
  const overrideValid = isAdmin && adminOverride && overrideReason.trim().length >= 5;
  return {
    hasSavedRoute,
    hasIssuedMaterial,
    requiresOverride,
    canStart: !requiresOverride || overrideValid,
    missingReasons,
  };
}

export function computeOpenPrcRemaining(prc: Pick<PrcRecord, 'qty' | 'completedQty' | 'rejectedQty'>): number {
  return Math.max(0, roundProdQty((Number(prc.qty) || 0) - (Number(prc.completedQty) || 0) - (Number(prc.rejectedQty) || 0)));
}

export function validateQrStageLog(params: {
  prc: PrcRecord;
  actionType: 'ACCEPT' | 'ADD_LOG' | 'CHALLAN_REQUEST' | 'MOVEMENT';
  stageName: string;
  nextStage?: string;
  acceptedQty: number;
  rejectedQty: number;
  logDate?: string;
}): { valid: boolean; error?: string; warning?: string; maxAllowed: number } {
  const { prc, actionType, stageName, nextStage, acceptedQty, rejectedQty, logDate } = params;
  const st = String(prc.status || '').trim().toUpperCase();
  const openRem = computeOpenPrcRemaining(prc);
  if (st === 'COMPLETED' || st === 'SHORT_CLOSED') {
    return {
      valid: false,
      error: `PRC ${prc.prcNo} is ${st.replace('_', ' ')} and cannot accept new shop-floor logs.`,
      maxAllowed: 0,
    };
  }
  if (st === 'PLANNING') {
    return {
      valid: false,
      error: `PRC ${prc.prcNo} is still in PLANNING. Confirm the Start Gate in SOP Desk before logging production.`,
      maxAllowed: 0,
    };
  }
  if (!stageName.trim()) {
    return { valid: false, error: 'Process Stage is required.', maxAllowed: openRem };
  }
  if (actionType === 'MOVEMENT' && !String(nextStage || '').trim()) {
    return { valid: false, error: 'Next Stage is required for Stage Movement.', maxAllowed: openRem };
  }
  if (logDate && logDate.trim() && parseStrictProdDateMillis(logDate) == null) {
    return { valid: false, error: 'Log Date must be a valid date.', maxAllowed: openRem };
  }

  if (!Number.isFinite(acceptedQty) || acceptedQty < 0) {
    return { valid: false, error: 'OK / Accepted Qty cannot be negative.', maxAllowed: openRem };
  }
  if (!Number.isFinite(rejectedQty) || rejectedQty < 0) {
    return { valid: false, error: 'Rejected Qty cannot be negative.', maxAllowed: openRem };
  }

  if (actionType === 'CHALLAN_REQUEST') {
    if (rejectedQty > PROD_EPS) {
      return { valid: false, error: 'Challan Request cannot include Rejected Qty.', maxAllowed: openRem };
    }
    if (acceptedQty <= PROD_EPS) {
      return { valid: false, error: 'Challan Qty must be greater than 0.', maxAllowed: openRem };
    }
  } else if (acceptedQty + rejectedQty <= PROD_EPS) {
    return { valid: false, error: 'Enter OK or Rejected quantity greater than 0.', maxAllowed: openRem };
  }

  if (openRem <= PROD_EPS) {
    return {
      valid: false,
      error: `Remaining open quantity on ${prc.prcNo} is 0 (Done: ${prc.completedQty}, Rej: ${prc.rejectedQty} of ${prc.qty}).`,
      maxAllowed: 0,
    };
  }
  if (acceptedQty + rejectedQty > openRem + PROD_EPS) {
    return {
      valid: false,
      error: `Logged qty (${roundProdQty(acceptedQty + rejectedQty)}) exceeds open PRC capacity (${openRem} remaining of ${prc.qty}).`,
      maxAllowed: openRem,
    };
  }

  let warning: string | undefined;
  const routeSteps: PrcProcessStep[] = parsePrcProcessRoute(prc.processRouteJson);
  if (routeSteps.length > 0 && actionType === 'MOVEMENT' && nextStage?.trim()) {
    const curIdx = routeSteps.findIndex((s) => normProdKey(s.processName) === normProdKey(stageName));
    const nxtIdx = routeSteps.findIndex((s) => normProdKey(s.processName) === normProdKey(nextStage));
    if (nxtIdx < 0) {
      warning = `Stage "${nextStage.trim()}" is not in ${prc.prcNo}'s configured Process Route.`;
    } else if (curIdx >= 0 && nxtIdx > curIdx + 1) {
      warning = `Skipping route step(s): jumping from "${stageName}" directly to "${nextStage.trim()}".`;
    }
  }

  return { valid: true, warning, maxAllowed: openRem };
}

export function computeNextPrcCountersAfterStageLog(params: {
  prc: PrcRecord;
  actionType: 'ACCEPT' | 'ADD_LOG' | 'CHALLAN_REQUEST' | 'MOVEMENT';
  acceptedQty: number;
  rejectedQty: number;
  nextStage: string;
}): {
  currentStage: string;
  completedQty: number;
  rejectedQty: number;
  pendingQcQty: number;
  stageStockQty: number;
  pendingAfter: number;
} {
  const { prc, actionType, acceptedQty, rejectedQty, nextStage } = params;
  const isMovement = actionType === 'MOVEMENT' && Boolean(nextStage.trim());
  const stageChanged = isMovement && normProdKey(nextStage) !== normProdKey(prc.currentStage);
  const newCompleted = Math.max(0, roundProdQty(Number(prc.completedQty || 0)));
  const openBefore = Math.max(0, roundProdQty(Number(prc.qty || 0) - newCompleted - Number(prc.rejectedQty || 0)));
  const baseStageQty = Number(prc.stageStockQty || 0) > PROD_EPS ? Number(prc.stageStockQty) : openBefore;
  const remainingAtSource = Math.max(0, roundProdQty(baseStageQty - acceptedQty - rejectedQty));
  const fullMove = stageChanged && remainingAtSource <= PROD_EPS;
  const effectiveNext = fullMove ? nextStage.trim() : prc.currentStage;
  const movedToFir = isMovement && normProdKey(nextStage) === 'final inspection';
  const newRejected = Math.min(
    Math.max(0, Number(prc.qty || 0) - newCompleted),
    roundProdQty(Number(prc.rejectedQty || 0) + rejectedQty)
  );
  const openAfter = Math.max(0, roundProdQty(Number(prc.qty || 0) - newCompleted - newRejected));
  const nextPendingQc = movedToFir
    ? Math.min(openAfter, roundProdQty(Number(prc.pendingQcQty || 0) + acceptedQty))
    : Math.min(openAfter, Math.max(0, roundProdQty(Number(prc.pendingQcQty || 0))));
  const nextStageStock = fullMove
    ? Math.min(openAfter, Math.max(0, roundProdQty(acceptedQty)))
    : stageChanged
    ? Math.min(openAfter, remainingAtSource)
    : actionType === 'ACCEPT' || isMovement
    ? Math.min(openAfter, roundProdQty(Math.max(0, Number(prc.stageStockQty || 0)) + Math.max(0, acceptedQty)))
    : Math.min(openAfter, Math.max(0, roundProdQty(Number(prc.stageStockQty || 0))));
  return {
    currentStage: effectiveNext,
    completedQty: newCompleted,
    rejectedQty: newRejected,
    pendingQcQty: nextPendingQc,
    stageStockQty: nextStageStock,
    pendingAfter: openAfter,
  };
}

export function computeQrLogDeletionReversal(prc: PrcRecord, deletedLog: ProcessLogRecord): Partial<PrcRecord> {
  const acc = Math.max(0, Number(deletedLog.acceptedQty || 0));
  const rej = Math.max(0, Number(deletedLog.rejectedQty || 0));
  const nextRej = Math.max(0, roundProdQty(Number(prc.rejectedQty || 0) - rej));
  const wasMoveToFir =
    deletedLog.actionType === 'MOVEMENT' && normProdKey(deletedLog.nextStage) === 'final inspection';
  const nextPendingQc = wasMoveToFir
    ? Math.max(0, roundProdQty(Number(prc.pendingQcQty || 0) - acc))
    : Number(prc.pendingQcQty || 0);
  const openCap = Math.max(0, roundProdQty(Number(prc.qty || 0) - Number(prc.completedQty || 0) - nextRej));

  let nextCurrentStage = prc.currentStage;
  let nextStageStock = Math.max(0, Number(prc.stageStockQty || 0));
  const stageDiff =
    Boolean(deletedLog.nextStage?.trim()) &&
    normProdKey(deletedLog.stageName) !== normProdKey(deletedLog.nextStage);

  if (deletedLog.actionType === 'ACCEPT') {
    nextStageStock = Math.max(0, roundProdQty(nextStageStock - acc));
  } else if (deletedLog.actionType === 'MOVEMENT') {
    if (stageDiff && normProdKey(prc.currentStage) === normProdKey(deletedLog.nextStage)) {
      if (deletedLog.stageName?.trim() || deletedLog.processFrom?.trim()) {
        nextCurrentStage = (deletedLog.stageName || deletedLog.processFrom || prc.currentStage).trim();
      }
      nextStageStock = openCap;
    } else if (stageDiff && normProdKey(prc.currentStage) === normProdKey(deletedLog.stageName)) {
      nextStageStock = roundProdQty(nextStageStock + acc + rej);
    } else {
      nextStageStock = Math.max(0, roundProdQty(nextStageStock - acc));
    }
  }

  return {
    currentStage: nextCurrentStage,
    rejectedQty: nextRej,
    pendingQcQty: Math.min(openCap, nextPendingQc),
    stageStockQty: Math.min(openCap, Math.max(0, nextStageStock)),
  };
}

export function resolveVendorContractRate(
  vendorName: string,
  processName: string,
  productName: string,
  vendorRates: VendorRateRecord[]
): VendorRateRecord | null {
  const vKey = normProdKey(vendorName);
  const pKey = normProdKey(processName);
  const itemKey = normProdKey(productName);
  if (!vKey || !pKey) return null;
  const active = vendorRates.filter(
    (r) => r.status === 'ACTIVE' && normProdKey(r.vendorName) === vKey && normProdKey(r.processName) === pKey
  );
  return (
    active.find((r) => normProdKey(r.itemName) === itemKey && itemKey.length > 0) ||
    active.find((r) => !normProdKey(r.itemName)) ||
    null
  );
}

export function computeOpenChallanCapacityForPrcProcess(params: {
  prc: PrcRecord;
  processName: string;
  existingChallans: OutsourceChallanRecord[];
  excludeChallanId?: string;
}): number {
  const openPrc = computeOpenPrcRemaining(params.prc);
  const alreadyOutAtStage = params.existingChallans
    .filter(
      (c) =>
        c.id !== (params.excludeChallanId || '') &&
        normProdKey(c.prcNo) === normProdKey(params.prc.prcNo) &&
        normProdKey(c.processName) === normProdKey(params.processName)
    )
    .reduce((acc, c) => acc + Math.max(0, Number(c.challanQty || 0) - Number(c.wpReturnQty || 0)), 0);
  return Math.max(0, roundProdQty(openPrc - alreadyOutAtStage));
}

export function validateOutsourceChallan(params: {
  challanNo: string;
  challanDate: string;
  deliveryDate?: string;
  vendorName: string;
  lines: Array<{
    prcNo: string;
    processName: string;
    challanQty: number;
    rate?: number;
    materialWeight?: number;
    materialPrice?: number;
    preProcessCost?: number;
  }>;
  existingChallans: OutsourceChallanRecord[];
  prcs: PrcRecord[];
  editingId?: string;
}): ProductionValidationResult {
  const errors: string[] = [];
  const warnings: string[] = [];
  const cleanChallan = params.challanNo.trim();
  if (!cleanChallan) errors.push('Challan No. is required.');
  if (!params.vendorName.trim()) errors.push('Jobwork Vendor is required.');

  const chDateMs = parseStrictProdDateMillis(params.challanDate);
  if (!params.challanDate.trim() || chDateMs == null) {
    errors.push('Challan Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).');
  }
  const delClean = (params.deliveryDate || '').trim();
  if (delClean) {
    const delMs = parseStrictProdDateMillis(delClean);
    if (delMs == null) {
      errors.push('Delivery Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).');
    } else if (chDateMs != null && delMs < chDateMs) {
      errors.push(`Delivery Date (${delClean}) cannot be earlier than Challan Date (${params.challanDate}).`);
    }
  }

  if (params.lines.length === 0) {
    errors.push('Add at least one PRC jobwork row.');
  }

  const baseNumMatch = cleanChallan.match(/^(.*\/)(\d+)$/);
  const batchByPrcProcess = new Map<string, number>();

  params.lines.forEach((ln, idx) => {
    const rowNo = idx + 1;
    const lineChallanNo =
      idx === 0 || params.editingId
        ? cleanChallan
        : baseNumMatch
        ? `${baseNumMatch[1]}${parseInt(baseNumMatch[2], 10) + idx}`
        : `${cleanChallan}-${idx + 1}`;
    const dup = params.existingChallans.find(
      (c) => c.id !== (params.editingId || '') && normProdKey(c.challanNo) === normProdKey(lineChallanNo)
    );
    if (dup) {
      errors.push(`Duplicate Challan No. "${lineChallanNo}" already exists.`);
    }

    if (!ln.prcNo.trim()) errors.push(`Row ${rowNo}: PRC No. is required.`);
    if (!ln.processName.trim()) errors.push(`Row ${rowNo}: Challan Process is required.`);
    if (!Number.isFinite(ln.challanQty) || ln.challanQty <= 0) {
      errors.push(`Row ${rowNo}: Challan Qty must be greater than 0.`);
    }
    if ((ln.rate ?? 0) < 0 || (ln.materialWeight ?? 0) < 0 || (ln.materialPrice ?? 0) < 0 || (ln.preProcessCost ?? 0) < 0) {
      errors.push(`Row ${rowNo}: Rate, weight, and cost fields cannot be negative.`);
    }
    if ((ln.rate ?? 0) === 0) {
      warnings.push(`Row ${rowNo} (${ln.prcNo || 'Item'}): Process rate is 0.`);
    }

    const matchedPrc = params.prcs.find((p) => normProdKey(p.prcNo) === normProdKey(ln.prcNo));
    if (matchedPrc) {
      if (matchedPrc.status === 'SHORT_CLOSED' || matchedPrc.status === 'COMPLETED') {
        errors.push(`Row ${rowNo}: PRC ${matchedPrc.prcNo} is ${matchedPrc.status} and cannot be outsourced.`);
      } else if (ln.challanQty > 0) {
        const key = `${normProdKey(matchedPrc.prcNo)}::${normProdKey(ln.processName)}`;
        const cumulativeInForm = (batchByPrcProcess.get(key) || 0) + ln.challanQty;
        batchByPrcProcess.set(key, cumulativeInForm);
        const cap = computeOpenChallanCapacityForPrcProcess({
          prc: matchedPrc,
          processName: ln.processName,
          existingChallans: params.existingChallans,
          excludeChallanId: params.editingId,
        });
        if (cumulativeInForm > cap + PROD_EPS) {
          errors.push(
            `Row ${rowNo}: Challan qty (${roundProdQty(cumulativeInForm)}) for ${matchedPrc.prcNo} (${ln.processName}) exceeds remaining open PRC stage capacity (${cap}).`
          );
        }
      }
    }
  });

  return { valid: errors.length === 0, errors, warnings };
}

export function validateReceiveJobworkInput(params: {
  inwardDate: string;
  okQty: number;
  rejQty: number;
  wpReturnQty: number;
  pendingCap: number;
  netWeightBefore: number;
  netWeightAfter: number;
  scrapWeight: number;
}): { valid: boolean; error?: string } {
  if (!params.inwardDate.trim() || parseStrictProdDateMillis(params.inwardDate) == null) {
    return { valid: false, error: 'Inward Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).' };
  }
  if (params.okQty < 0 || params.rejQty < 0 || params.wpReturnQty < 0) {
    return { valid: false, error: 'Inward quantities cannot be negative.' };
  }
  if (params.netWeightBefore < 0 || params.netWeightAfter < 0 || params.scrapWeight < 0) {
    return { valid: false, error: 'Material and scrap weights cannot be negative.' };
  }
  const totalInward = roundProdQty(params.okQty + params.rejQty + params.wpReturnQty);
  if (totalInward <= PROD_EPS) {
    return { valid: false, error: 'Enter at least one positive OK, Rejection, or W.P. Return quantity.' };
  }
  const cap = Math.max(0, roundProdQty(params.pendingCap));
  if (totalInward > cap + PROD_EPS) {
    return {
      valid: false,
      error: `Total inward (${totalInward}) exceeds pending challan qty (${cap}).`,
    };
  }
  return { valid: true };
}

export function validateJobWorkBillEligibility(params: {
  challan: OutsourceChallanRecord;
  existingVouchers: FinanceVoucherRecord[];
  vendorRates: VendorRateRecord[];
}): { valid: boolean; error?: string; billQty: number; unitRate: number; matchedRate: VendorRateRecord | null } {
  const { challan, existingVouchers, vendorRates } = params;
  const dupBill = existingVouchers.find(
    (v) =>
      v.voucherType === 'PURCHASE_BILL' &&
      normProdKey(v.refDocNo) === normProdKey(challan.challanNo)
  );
  if (dupBill) {
    return {
      valid: false,
      error: `Job-Work Purchase Bill ${dupBill.voucherNo} already exists for Challan ${challan.challanNo}.`,
      billQty: 0,
      unitRate: 0,
      matchedRate: null,
    };
  }

  const okQty = Number(challan.okQty || 0);
  if (okQty <= PROD_EPS) {
    return {
      valid: false,
      error: `Record Inward OK quantity on Challan ${challan.challanNo} before generating a Job-Work Bill.`,
      billQty: 0,
      unitRate: 0,
      matchedRate: null,
    };
  }

  const matchedRate = resolveVendorContractRate(
    challan.vendorName,
    challan.processName,
    challan.productName,
    vendorRates
  );
  const perPcFromApprox =
    Number(challan.challanQty || 0) > 0 && Number(challan.approxRate || 0) > 0
      ? Number(challan.approxRate) / Number(challan.challanQty)
      : 0;
  const unitRate = matchedRate
    ? Number(matchedRate.contractRate || 0)
    : Number(challan.rate || 0) > 0
    ? Number(challan.rate)
    : perPcFromApprox;

  if (!Number.isFinite(unitRate) || unitRate <= 0) {
    return {
      valid: false,
      error: `Set a Vendor Rate Contract or Challan Process Rate (> 0) for ${challan.challanNo} before billing.`,
      billQty: okQty,
      unitRate: 0,
      matchedRate,
    };
  }

  return {
    valid: true,
    billQty: roundProdQty(okQty),
    unitRate: Number(unitRate.toFixed(2)),
    matchedRate,
  };
}

export function validateProcessMaster(params: {
  name: string;
  code: string;
  existingMasters: ConfigMasterRecord[];
  editingId?: string;
}): string | null {
  const cleanName = params.name.trim();
  const cleanCode = params.code.trim();
  if (!cleanName) return 'Process Name is required.';
  if (!cleanCode) return 'Process Code is required.';
  const processes = params.existingMasters.filter(
    (c) => c.masterType === 'PROCESS_STAGE' && c.id !== (params.editingId || '')
  );
  if (processes.some((c) => normProdKey(c.name) === normProdKey(cleanName))) {
    return `Process "${cleanName}" already exists.`;
  }
  if (processes.some((c) => normProdKey(c.code) === normProdKey(cleanCode))) {
    return `Process Code "${cleanCode}" already exists.`;
  }
  return null;
}

export function validateReasonMaster(params: {
  masterType: string;
  code: string;
  name: string;
  existingMasters: ConfigMasterRecord[];
  editingId?: string;
}): string | null {
  const cleanCode = params.code.trim();
  const cleanName = params.name.trim();
  if (!cleanCode) return 'Reason Code is required.';
  if (!cleanName) return 'Reason Description is required.';
  const sameType = params.existingMasters.filter(
    (c) => c.masterType === params.masterType && c.id !== (params.editingId || '')
  );
  if (sameType.some((c) => normProdKey(c.code) === normProdKey(cleanCode))) {
    return `Duplicate Reason Code "${cleanCode}" in ${params.masterType.replace(/_/g, ' ')}.`;
  }
  if (sameType.some((c) => normProdKey(c.name) === normProdKey(cleanName))) {
    return `Reason "${cleanName}" already exists in ${params.masterType.replace(/_/g, ' ')}.`;
  }
  return null;
}

export function validateToolingAsset(params: {
  assetType: ToolingAssetRecord['assetType'];
  assetCode: string;
  assetName: string;
  currentShots: number;
  maxLifeShots: number;
  qty: number;
  unitCost: number;
  existingAssets: ToolingAssetRecord[];
  editingId?: string;
}): string | null {
  if (!params.assetName.trim()) return 'Asset / Tool Insert name is required.';
  const cleanCode = params.assetCode.trim();
  if (
    cleanCode &&
    params.existingAssets.some(
      (a) => a.id !== (params.editingId || '') && normProdKey(a.assetCode) === normProdKey(cleanCode)
    )
  ) {
    return `Duplicate Tooling Code "${cleanCode}" already exists.`;
  }
  if (params.assetType === 'TOOL_CONSUMPTION') {
    if (!Number.isFinite(params.qty) || params.qty <= 0) return 'Tool Insert Qty must be greater than 0.';
    if (!Number.isFinite(params.unitCost) || params.unitCost < 0) return 'Tool Rate cannot be negative.';
  } else {
    if (!Number.isFinite(params.currentShots) || params.currentShots < 0) {
      return 'Current Shots cannot be negative.';
    }
    if (!Number.isFinite(params.maxLifeShots) || params.maxLifeShots < 1) {
      return 'Max Shot Life must be at least 1.';
    }
  }
  return null;
}

export function validateMrpCreatePrcEligibility(params: {
  itemName: string;
  shortageQty: number;
  existingPrcs: PrcRecord[];
}): string | null {
  if (params.shortageQty <= PROD_EPS) {
    return `No shortage for ${params.itemName}: already covered by Stock and active WIP.`;
  }
  const existingPlanning = params.existingPrcs.find(
    (p) => normProdKey(p.productName) === normProdKey(params.itemName) && p.status === 'PLANNING'
  );
  if (existingPlanning) {
    return `Planning PRC ${existingPlanning.prcNo} already exists for ${params.itemName}.`;
  }
  return null;
}

export function validateMrpRaisePrEligibility(params: {
  row: MrpForecastRow;
  existingPurchaseDocs: PurchaseDocRecord[];
}): string | null {
  if (params.row.itemType === 'FINISH_GOODS') {
    return `Cannot raise raw-material Purchase Indent for Finish Goods "${params.row.itemName}". Raise Indents on BOM Raw Material rows or Create PRC.`;
  }
  if (params.row.netShortage <= PROD_EPS) {
    return `No net shortage for ${params.row.itemName} (already covered by Stock, WIP, PR, and PO).`;
  }
  const openIndent = params.existingPurchaseDocs.find(
    (d) =>
      d.docType === 'INDENT' &&
      d.status === 'PENDING' &&
      (normProdKey(d.itemName) === normProdKey(params.row.itemName) ||
        parsePurchaseLineItems(d).some((ln) => normProdKey(ln.itemName) === normProdKey(params.row.itemName)))
  );
  if (openIndent) {
    return `Open Purchase Indent ${openIndent.docNo} already exists for ${params.row.itemName}.`;
  }
  return null;
}

export function validateScheduleReschedule(params: {
  prcDate: string;
  targetDate: string;
  nextStage: string;
}): string | null {
  if (!params.nextStage.trim()) return 'Assigned Stage is required.';
  if (!params.targetDate.trim()) return 'Target Delivery Date is required.';
  const targetMs = parseStrictProdDateMillis(params.targetDate);
  if (targetMs == null) return 'Target Delivery Date must be a valid date (DD-MM-YYYY or YYYY-MM-DD).';
  const prcMs = parseStrictProdDateMillis(params.prcDate);
  if (prcMs != null && targetMs < prcMs) {
    return `Target Delivery Date (${params.targetDate}) cannot be earlier than PRC Date (${params.prcDate}).`;
  }
  return null;
}

export function sortScheduledPrcsChronologically(prcs: PrcRecord[]): PrcRecord[] {
  return [...prcs].sort((a, b) => {
    const aMs = parseStrictProdDateMillis(a.targetDate) ?? Number.MAX_SAFE_INTEGER;
    const bMs = parseStrictProdDateMillis(b.targetDate) ?? Number.MAX_SAFE_INTEGER;
    if (aMs !== bMs) return aMs - bMs;
    return String(a.prcNo || '').localeCompare(String(b.prcNo || ''));
  });
}
