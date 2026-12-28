import type { OutsourceChallanRecord } from '../types/erp';

export interface V2vTransferCalculation {
  incomingMaterialValue: number;
  jobWorkCost: number;
  carriedMaterialValue: number;
}

export function computeV2vCarriedMaterialValue(params: {
  parentChallan: Pick<OutsourceChallanRecord, 'materialValue' | 'carriedMaterialValue' | 'rate' | 'approxRate'> & {
    challanQty?: number;
  };
  transferQty: number;
  jobWorkRateOverride?: number;
}): V2vTransferCalculation {
  const qty = Math.max(0, Number(params.transferQty) || 0);
  const fullIncoming = Math.max(
    0,
    Number(params.parentChallan.carriedMaterialValue) > 0
      ? Number(params.parentChallan.carriedMaterialValue)
      : Number(params.parentChallan.materialValue) || 0
  );
  const parentQty = Math.max(0, Number(params.parentChallan.challanQty) || 0);
  const shareRatio = parentQty > 0 && qty > 0 && qty < parentQty ? qty / parentQty : 1;
  const incoming = fullIncoming * shareRatio;
  const unitRate =
    params.jobWorkRateOverride !== undefined && Number.isFinite(params.jobWorkRateOverride)
      ? Math.max(0, params.jobWorkRateOverride)
      : Math.max(0, Number(params.parentChallan.rate) || Number(params.parentChallan.approxRate) || 0);
  const jobWorkCost = Math.round(qty * unitRate * 100) / 100;
  const carriedMaterialValue = Math.round((incoming + jobWorkCost) * 100) / 100;
  return {
    incomingMaterialValue: Math.round(incoming * 100) / 100,
    jobWorkCost,
    carriedMaterialValue,
  };
}

export function buildV2vChildChallanPayload(params: {
  parentChallan: OutsourceChallanRecord;
  newChallanNo: string;
  transferDate: string;
  toVendorName: string;
  nextProcessName: string;
  transferQty: number;
  expectedReturnDate?: string;
  nextRate?: number;
  remark?: string;
}): Omit<OutsourceChallanRecord, 'id' | 'memberUids' | 'createdBy'> {
  const { parentChallan } = params;
  const qty = Math.max(0, Number(params.transferQty) || 0);
  const calc = computeV2vCarriedMaterialValue({
    parentChallan,
    transferQty: qty,
  });
  const due = String(params.expectedReturnDate || parentChallan.expectedReturnDate || parentChallan.deliveryDate || '').trim();
  return {
    challanNo: params.newChallanNo.trim(),
    challanDate: params.transferDate.trim(),
    deliveryDate: due,
    vendorName: params.toVendorName.trim(),
    prcNo: parentChallan.prcNo,
    productName: parentChallan.productName,
    processName: params.nextProcessName.trim(),
    batchNo: parentChallan.batchNo,
    hsnCode: parentChallan.hsnCode || '73261990',
    materialGrade: parentChallan.materialGrade || '',
    descriptionOfGoods: parentChallan.descriptionOfGoods || parentChallan.productName,
    challanQty: qty,
    okQty: 0,
    rejQty: 0,
    wpReturnQty: 0,
    pendingQty: qty,
    rate: Math.max(0, Number(params.nextRate) || 0),
    approxRate: Math.max(0, Number(params.nextRate) || 0),
    materialWeight: parentChallan.materialWeight || 0,
    materialPrice: parentChallan.materialPrice || 0,
    preProcessCost: calc.jobWorkCost,
    materialValue: calc.incomingMaterialValue,
    nextProcess: '',
    nextProcessQty: 0,
    netWeightBefore: parentChallan.netWeightAfter || parentChallan.netWeightBefore || 0,
    scrapWeight: 0,
    processLost: 0,
    netWeightAfter: 0,
    transportName: parentChallan.transportName || '',
    vehicleNo: parentChallan.vehicleNo || '',
    status: 'PENDING',
    remark: String(
      params.remark ||
        `Direct V2V transfer: ${parentChallan.vendorName} -> ${params.toVendorName.trim()} on A/c of Ghanshyam Valves Pvt. Ltd. (Ref: ${parentChallan.challanNo})`
    ).trim(),
    allocationTarget: parentChallan.allocationTarget || (parentChallan.soNo ? 'SALES_ORDER' : 'GENERAL_STOCK'),
    soNo: parentChallan.soNo || '',
    soLineKey: parentChallan.soLineKey || '',
    allocatedSerials: parentChallan.allocatedSerials || '',
    transferType: 'V2V_TRANSFER',
    sourceChallanId: parentChallan.id,
    sourceChallanNo: parentChallan.challanNo,
    fromVendorName: parentChallan.vendorName,
    nextChallanId: '',
    nextChallanNo: '',
    expectedReturnDate: due,
    carriedMaterialValue: calc.carriedMaterialValue,
  };
}

export function isVendorChallanOverdue(
  challan: Pick<OutsourceChallanRecord, 'status' | 'pendingQty' | 'expectedReturnDate' | 'deliveryDate'>,
  todayIso: string
): boolean {
  if (challan.status !== 'PENDING' || (Number(challan.pendingQty) || 0) <= 0) return false;
  const due = String(challan.expectedReturnDate || challan.deliveryDate || '').trim().slice(0, 10);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(due)) return false;
  return due < todayIso;
}

export function daysOverdueForChallan(
  challan: Pick<OutsourceChallanRecord, 'status' | 'pendingQty' | 'expectedReturnDate' | 'deliveryDate'>,
  todayIso: string
): number {
  if (!isVendorChallanOverdue(challan, todayIso)) return 0;
  const dueStr = String(challan.expectedReturnDate || challan.deliveryDate || '').trim().slice(0, 10);
  const dueMs = Date.parse(`${dueStr}T00:00:00Z`);
  const todayMs = Date.parse(`${todayIso.slice(0, 10)}T00:00:00Z`);
  if (!Number.isFinite(dueMs) || !Number.isFinite(todayMs)) return 0;
  return Math.max(0, Math.round((todayMs - dueMs) / 86_400_000));
}
