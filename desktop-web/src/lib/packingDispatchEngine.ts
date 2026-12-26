import type {
  BomDefinitionRecord,
  ConfigMasterRecord,
  DispatchRecord,
  FinanceVoucherRecord,
  ItemRecord,
  PrcRecord,
  QcRecord,
  SalesDocRecord,
} from '../types/erp';
import { resolveWorkbenchForProduct } from './itemWorkbench';
import {
  computeConsumedQtyByItem,
  computeDispatchedQtyByBatch,
  computeFinalQcPassSummary,
  computePackedQtyByBatch,
  computeUnpackedPrcBatches,
} from './erpValidation';
import {
  computeDueDays,
  effectiveDispatchType,
  parseChallanBatches,
  parsePackingBatches,
  parseSalesLines,
  serializeChallanBatches,
  serializeSalesLines,
  todayIsoDate,
  type ChallanBatchRow,
  type PackingBatchRow,
  type SalesLineItem,
} from './salesHelpers';
import {
  computeAlreadyDispatchedForSo,
  computeAlreadyPackedForSo,
  computeSalesDueStatus,
  normSalesKey,
  roundSalesQty,
  SALES_EPS,
  type SalesDueStatus,
} from './salesValidation';

export type PodStatus = 'PENDING' | 'IN_TRANSIT' | 'DELIVERED';

export interface DispatchLogisticsMeta {
  packingNo: string;
  ewayBillNo: string;
  lrDate: string;
  driverPhone: string;
  podStatus: PodStatus;
  podDate: string;
  receivedBy: string;
}

export const EMPTY_LOGISTICS_META: DispatchLogisticsMeta = {
  packingNo: '',
  ewayBillNo: '',
  lrDate: '',
  driverPhone: '',
  podStatus: 'PENDING',
  podDate: '',
  receivedBy: '',
};

const LOGISTICS_MARKER = '[LOGISTICS_JSON]';
const MAX_BOX_DETAILS_LEN = 1450;

export function stripLogisticsMeta(raw?: string | null): string {
  const s = String(raw || '');
  const idx = s.indexOf(LOGISTICS_MARKER);
  if (idx < 0) return s.trim();
  return s.slice(0, idx).trimEnd();
}

export function parseLogisticsMeta(raw?: string | null): DispatchLogisticsMeta {
  const s = String(raw || '');
  const idx = s.indexOf(LOGISTICS_MARKER);
  if (idx < 0) return { ...EMPTY_LOGISTICS_META };
  const jsonPart = s.slice(idx + LOGISTICS_MARKER.length).trim();
  if (!jsonPart) return { ...EMPTY_LOGISTICS_META };
  try {
    const o = JSON.parse(jsonPart) as Record<string, unknown>;
    const rawPod = String(o.podStatus ?? o.ps ?? 'PENDING').trim().toUpperCase();
    const podStatus: PodStatus =
      rawPod === 'DELIVERED' ? 'DELIVERED' : rawPod === 'IN_TRANSIT' ? 'IN_TRANSIT' : 'PENDING';
    return {
      packingNo: String(o.packingNo ?? o.p ?? '').trim(),
      ewayBillNo: String(o.ewayBillNo ?? o.e ?? '').trim(),
      lrDate: String(o.lrDate ?? o.ld ?? '').trim(),
      driverPhone: String(o.driverPhone ?? o.dp ?? '').trim(),
      podStatus,
      podDate: String(o.podDate ?? o.pd ?? '').trim(),
      receivedBy: String(o.receivedBy ?? o.rb ?? '').trim(),
    };
  } catch {
    return { ...EMPTY_LOGISTICS_META };
  }
}

export function serializeBoxDetailsWithLogistics(
  plainText: string,
  meta: Partial<DispatchLogisticsMeta>
): string {
  const cleanPlain = stripLogisticsMeta(plainText);
  const compact: Record<string, string> = {};
  const packingNo = String(meta.packingNo || '').trim();
  const ewayBillNo = String(meta.ewayBillNo || '').trim();
  const lrDate = String(meta.lrDate || '').trim();
  const driverPhone = String(meta.driverPhone || '').trim();
  const podStatus = meta.podStatus || 'PENDING';
  const podDate = String(meta.podDate || '').trim();
  const receivedBy = String(meta.receivedBy || '').trim();

  if (packingNo) compact.p = packingNo;
  if (ewayBillNo) compact.e = ewayBillNo;
  if (lrDate) compact.ld = lrDate;
  if (driverPhone) compact.dp = driverPhone;
  if (podStatus && podStatus !== 'PENDING') compact.ps = podStatus;
  if (podDate) compact.pd = podDate;
  if (receivedBy) compact.rb = receivedBy;

  if (Object.keys(compact).length === 0) {
    return cleanPlain.slice(0, MAX_BOX_DETAILS_LEN);
  }
  const trailer = `${cleanPlain ? '\n' : ''}${LOGISTICS_MARKER}${JSON.stringify(compact)}`;
  const maxPlain = Math.max(0, MAX_BOX_DETAILS_LEN - trailer.length);
  return `${cleanPlain.slice(0, maxPlain)}${trailer}`.slice(0, MAX_BOX_DETAILS_LEN);
}

export function extractLinkedPackingNo(d: Partial<DispatchRecord> | null | undefined): string {
  if (!d) return '';
  const meta = parseLogisticsMeta(d.boxDetailsText);
  if (meta.packingNo) return meta.packingNo;
  const remark = String(d.remark || '');
  const m = remark.match(/from\s+packing\s+([A-Z0-9/_-]+)/i);
  return m ? m[1].trim() : '';
}

export function validateDispatchLogisticsMeta(
  meta: DispatchLogisticsMeta,
  dispatchDate?: string
): string[] {
  const errors: string[] = [];
  if (meta.ewayBillNo) {
    const cleanEway = meta.ewayBillNo.replace(/\s+/g, '');
    if (!/^\d{12}$/.test(cleanEway)) {
      errors.push('E-Way Bill No. must be a valid 12-digit number.');
    }
  }
  if (meta.driverPhone) {
    const digits = meta.driverPhone.replace(/\D/g, '');
    if (digits.length < 10) {
      errors.push('Driver Phone must have at least 10 digits.');
    }
  }
  const isValidDate = (d: string) => /^\d{4}-\d{2}-\d{2}$/.test(d) || /^\d{2}[-/]\d{2}[-/]\d{4}$/.test(d);
  if (meta.lrDate && !isValidDate(meta.lrDate)) {
    errors.push(`Invalid LR Date "${meta.lrDate}".`);
  }
  if (meta.podDate && !isValidDate(meta.podDate)) {
    errors.push(`Invalid POD Delivery Date "${meta.podDate}".`);
  }
  if (meta.podDate && dispatchDate && /^\d{4}-\d{2}-\d{2}$/.test(meta.podDate) && /^\d{4}-\d{2}-\d{2}$/.test(dispatchDate)) {
    if (meta.podDate < dispatchDate) {
      errors.push(`POD Date (${meta.podDate}) cannot be before Dispatch Date (${dispatchDate}).`);
    }
  }
  if (meta.podStatus === 'DELIVERED' && !meta.podDate && !meta.receivedBy) {
    errors.push('Enter POD Date or Receiver Name when marking POD as DELIVERED.');
  }
  return errors;
}

export interface PackingSlipConsumption {
  packedQty: number;
  dispatchedQty: number;
  remainingQty: number;
  linkedChallanNos: string[];
}

export function computePackingSlipConsumption(
  packing: DispatchRecord,
  allDispatches: DispatchRecord[],
  excludeDispatchId = ''
): PackingSlipConsumption {
  const packedQty = roundSalesQty(Math.max(0, Number(packing.totalQty) || 0));
  const pkNoKey = normSalesKey(packing.dispatchNo);
  const pkProdKey = normSalesKey(packing.productName);
  const pkSoKey = normSalesKey(packing.soNo);
  const pkPrcKey = normSalesKey(packing.prcNo);
  if (!pkNoKey) {
    return { packedQty, dispatchedQty: 0, remainingQty: packedQty, linkedChallanNos: [] };
  }

  let dispatchedQty = 0;
  const linkedChallanNos: string[] = [];

  for (const d of allDispatches) {
    if (excludeDispatchId && d.id === excludeDispatchId) continue;
    if (effectiveDispatchType(d) !== 'DELIVERY_CHALLAN') continue;
    if (String(d.status || '').trim().toUpperCase() === 'CANCELLED') continue;

    const explicitPacking = normSalesKey(extractLinkedPackingNo(d));
    const matchesExplicit = explicitPacking === pkNoKey;
    const matchesFallback =
      !explicitPacking &&
      Boolean(pkSoKey) &&
      Boolean(pkPrcKey) &&
      normSalesKey(d.soNo) === pkSoKey &&
      normSalesKey(d.prcNo) === pkPrcKey;

    if (!matchesExplicit && !matchesFallback) continue;

    let qty = 0;
    const dcLines = parseSalesLines(d.itemsJson);
    if (dcLines.length > 0 && pkProdKey) {
      qty = dcLines
        .filter((l) => normSalesKey(l.itemName) === pkProdKey)
        .reduce((sum, l) => sum + Math.max(0, Number(l.qty) || 0), 0);
      if (qty <= 0 && dcLines.length === 1) qty = Number(dcLines[0].qty) || 0;
    } else {
      qty = Math.max(0, Number(d.totalQty) || 0);
    }

    if (qty > 0) {
      dispatchedQty = roundSalesQty(dispatchedQty + qty);
      if (d.dispatchNo) linkedChallanNos.push(d.dispatchNo);
    }
  }

  const remainingQty = roundSalesQty(Math.max(0, packedQty - dispatchedQty));
  return { packedQty, dispatchedQty, remainingQty, linkedChallanNos };
}

export interface DispatchQueueRow {
  order: SalesDocRecord;
  lineIndex: number;
  line: SalesLineItem;
  orderedQty: number;
  fgStockQty: number;
  qcPassRemaining: number;
  packedQtyForSo: number;
  dispatchedQtyForSo: number;
  remainingToPack: number;
  remainingToDispatch: number;
  unpackedBatchStock: number;
  canPackNow: boolean;
  canDispatchNow: boolean;
  effectiveDeliveryDate: string;
  dueDays: number | null;
  dueStatus: SalesDueStatus;
}

export function computeDispatchQueueRows(params: {
  salesDocs: SalesDocRecord[];
  items: ItemRecord[];
  prcs: PrcRecord[];
  qcRecords: QcRecord[];
  dispatches: DispatchRecord[];
}): DispatchQueueRow[] {
  const { salesDocs, items, prcs, qcRecords, dispatches } = params;
  const openOrders = salesDocs.filter((d) => {
    if (String(d.docType || '').toUpperCase() !== 'SALES_ORDER') return false;
    const st = String(d.status || '').toUpperCase();
    return !['COMPLETED', 'SHORT_CLOSED', 'CANCELLED', 'CLOSED', 'REGRETTED'].includes(st);
  });

  const rows: DispatchQueueRow[] = [];
  for (const order of openOrders) {
    const lines = parseSalesLines(order.itemsJson);
    const packedMap = computeAlreadyPackedForSo(order.docNo, dispatches);
    const dispMap = computeAlreadyDispatchedForSo(order.docNo, dispatches);

    lines.forEach((line, lineIndex) => {
      const k = normSalesKey(line.itemName);
      if (!k) return;
      const orderedQty = roundSalesQty(Math.max(0, Number(line.qty) || 0));
      if (orderedQty <= 0) return;

      const matchedItem = items.find(
        (it) => (line.itemId && it.id === line.itemId) || normSalesKey(it.itemName) === k
      );
      const fgStockQty = roundSalesQty(Math.max(0, Number(matchedItem?.stockQty) || 0));
      const { totalPassedQty } = computeFinalQcPassSummary(line.itemName, qcRecords);
      const totalDispatchedItem = computeConsumedQtyByItem(line.itemName, dispatches, 'DELIVERY_CHALLAN');
      const qcPassRemaining = roundSalesQty(Math.max(0, totalPassedQty - totalDispatchedItem));

      const packedQtyForSo = roundSalesQty(packedMap[k] || 0);
      const dispatchedQtyForSo = roundSalesQty(dispMap[k] || 0);
      const remainingToDispatch = roundSalesQty(Math.max(0, orderedQty - dispatchedQtyForSo));
      if (remainingToDispatch <= SALES_EPS) return;

      const remainingToPack = roundSalesQty(
        Math.max(0, orderedQty - Math.max(packedQtyForSo, dispatchedQtyForSo))
      );
      const unpackedBatches = computeUnpackedPrcBatches(line.itemName, items, prcs, dispatches);
      const unpackedBatchStock = roundSalesQty(
        unpackedBatches.reduce((sum, b) => sum + Math.max(0, b.currentStock), 0)
      );

      const effDate = line.deliveryDate || order.deliveryDate || '';
      const dueDays = computeDueDays(effDate);
      rows.push({
        order,
        lineIndex,
        line,
        orderedQty,
        fgStockQty,
        qcPassRemaining,
        packedQtyForSo,
        dispatchedQtyForSo,
        remainingToPack,
        remainingToDispatch,
        unpackedBatchStock,
        canPackNow: remainingToPack > SALES_EPS && unpackedBatchStock > SALES_EPS && qcPassRemaining > SALES_EPS,
        canDispatchNow: remainingToDispatch > SALES_EPS && fgStockQty > SALES_EPS && qcPassRemaining > SALES_EPS,
        effectiveDeliveryDate: effDate,
        dueDays,
        dueStatus: computeSalesDueStatus(dueDays, remainingToDispatch),
      });
    });
  }

  return rows.sort((a, b) => {
    const da = a.dueDays ?? 9999;
    const db = b.dueDays ?? 9999;
    return da - db;
  });
}

export function computeChallanBatchesForItem(params: {
  itemName: string;
  targetQty: number;
  items: ItemRecord[];
  prcs: PrcRecord[];
  dispatches: DispatchRecord[];
  excludeDispatchId?: string;
}): ChallanBatchRow[] {
  const { itemName, targetQty, items, prcs, dispatches, excludeDispatchId = '' } = params;
  const key = normSalesKey(itemName);
  if (!key) return [];
  const dispatchedByBatch = computeDispatchedQtyByBatch(dispatches, excludeDispatchId);
  const candidates: Array<{ location: string; batchNo: string; stock: number }> = [];

  for (const p of prcs) {
    if (normSalesKey(p.productName) !== key) continue;
    const completed = Math.max(0, Number(p.completedQty) || 0);
    if (completed <= 0) continue;
    const batchId = String(p.batchNo || p.prcNo || '').trim();
    if (!batchId) continue;
    const prevDisp = Math.max(
      dispatchedByBatch[normSalesKey(batchId)] || 0,
      dispatchedByBatch[normSalesKey(p.prcNo)] || 0
    );
    const rem = roundSalesQty(Math.max(0, completed - prevDisp));
    if (rem > SALES_EPS) {
      candidates.push({ location: 'FG Store', batchNo: batchId, stock: rem });
    }
  }

  if (candidates.length === 0) {
    const item = items.find((i) => normSalesKey(i.itemName) === key);
    const fgStock = Math.max(0, Number(item?.stockQty) || 0);
    if (fgStock > SALES_EPS) {
      const code = String(item?.itemCode || 'STOCK').trim() || 'STOCK';
      candidates.push({ location: 'FG Store', batchNo: `FG-${code}`, stock: roundSalesQty(fgStock) });
    }
  }

  let left = Math.max(0, targetQty);
  return candidates.map((c) => {
    const take = roundSalesQty(Math.min(left, c.stock));
    left = roundSalesQty(Math.max(0, left - take));
    return {
      location: c.location,
      batchNo: c.batchNo,
      stock: c.stock,
      boxQty: take,
    };
  });
}

export interface RemainingSoChallanPlan {
  lines: SalesLineItem[];
  batches: ChallanBatchRow[];
  skippedCount: number;
  remainingTotalQty: number;
  boxCount: number;
  netWeightKg: number;
  grossWeightKg: number;
  packingStandard: string;
  packingMaterial: string;
  qtyPerBox: number;
}

export function buildChallanPrefillFromSoRemaining(params: {
  so: SalesDocRecord;
  dispatches: DispatchRecord[];
  items: ItemRecord[];
  prcs: PrcRecord[];
  excludeDispatchId?: string;
  bomDefinitions?: BomDefinitionRecord[];
}): RemainingSoChallanPlan {
  const { so, dispatches, items, prcs, excludeDispatchId = '', bomDefinitions = [] } = params;
  const rawLines = parseSalesLines(so.itemsJson);
  const alreadyDispatched = computeAlreadyDispatchedForSo(so.docNo, dispatches, excludeDispatchId);
  const openLines: SalesLineItem[] = [];
  const allBatches: ChallanBatchRow[] = [];
  const usedBatchKeys = new Set<string>();
  let skippedCount = 0;
  let totalBoxes = 0;
  let totalNetWt = 0;
  let totalGrossWt = 0;
  let firstPackingStandard = '';
  let firstPackingMaterial = '';
  let firstQtyPerBox = 0;

  for (const l of rawLines) {
    const k = normSalesKey(l.itemName);
    const prev = Math.max(0, alreadyDispatched[k] || 0);
    const rem = roundSalesQty(Math.max(0, (Number(l.qty) || 0) - prev));
    // Track per-SO consumption if multiple SO lines share same item
    alreadyDispatched[k] = roundSalesQty(prev + rem);
    if (rem <= SALES_EPS) {
      skippedCount += 1;
      continue;
    }
    openLines.push({ ...l, qty: rem });

    const matchedItem = items.find((i) => normSalesKey(i.itemName) === k);
    const wb = resolveWorkbenchForProduct(l.itemName, items, bomDefinitions);
    const std = wb?.packingStandards?.[0];
    const qpb = Number(std?.qtyPerBox || 0) > 0 ? Number(std!.qtyPerBox) : 0;
    const lineBoxes = qpb > 0 ? Math.max(1, Math.ceil(rem / qpb)) : 1;
    const itemWt = Number(matchedItem?.weightKg || 0);
    const soWt = Number(l.fgWeightKg || 0);
    const unitWt = itemWt > 0 ? itemWt : soWt > 0 ? soWt : 0;
    const tarePerBox =
      std && Number(std.grossWeightKg) > Number(std.netWeightKg) && Number(std.netWeightKg) > 0
        ? Number(std.grossWeightKg) - Number(std.netWeightKg)
        : 0.8;
    const lineNet = roundSalesQty(rem * unitWt);
    const lineGross = lineNet > 0 ? roundSalesQty(lineNet + lineBoxes * tarePerBox) : 0;
    totalBoxes += lineBoxes;
    totalNetWt = roundSalesQty(totalNetWt + lineNet);
    totalGrossWt = roundSalesQty(totalGrossWt + lineGross);
    if (!firstPackingStandard) {
      firstPackingStandard =
        (std?.packingType && std.packingType.trim()) ||
        (matchedItem?.packingType && matchedItem.packingType !== 'No' ? matchedItem.packingType : '') ||
        '';
    }
    if (!firstPackingMaterial && std?.boxDimensions) {
      firstPackingMaterial = `${std.packingType || 'Box'} (${std.boxDimensions})`;
    }
    if (firstQtyPerBox <= 0 && std && Number(std.qtyPerBox) > 0) {
      firstQtyPerBox = Number(std.qtyPerBox);
    }

    const itemBatches = computeChallanBatchesForItem({
      itemName: l.itemName,
      targetQty: rem,
      items,
      prcs,
      dispatches,
      excludeDispatchId,
    });
    for (const b of itemBatches) {
      const bk = normSalesKey(b.batchNo);
      if (usedBatchKeys.has(bk)) continue;
      usedBatchKeys.add(bk);
      allBatches.push(b);
    }
  }

  return {
    lines: openLines,
    batches: allBatches,
    skippedCount,
    remainingTotalQty: roundSalesQty(openLines.reduce((s, l) => s + l.qty, 0)),
    boxCount: Math.max(1, totalBoxes),
    netWeightKg: totalNetWt,
    grossWeightKg: totalGrossWt,
    packingStandard: firstPackingStandard,
    packingMaterial: firstPackingMaterial,
    qtyPerBox: firstQtyPerBox,
  };
}

export function buildChallanPrefillFromPacking(params: {
  packing: DispatchRecord;
  allDispatches: DispatchRecord[];
  allSalesDocs: SalesDocRecord[];
  items: ItemRecord[];
  prcs: PrcRecord[];
}): {
  prefill: Partial<DispatchRecord>;
  consumption: PackingSlipConsumption;
} {
  const { packing, allDispatches, allSalesDocs, items, prcs } = params;
  const consumption = computePackingSlipConsumption(packing, allDispatches);
  const qtyToDispatch = consumption.remainingQty;
  const packedTotal = Math.max(1, consumption.packedQty || Number(packing.totalQty) || 1);
  const ratio = Math.min(1, qtyToDispatch / packedTotal);

  const matchedSo = packing.soNo
    ? allSalesDocs.find(
        (s) => String(s.docType || '').toUpperCase() === 'SALES_ORDER' && normSalesKey(s.docNo) === normSalesKey(packing.soNo)
      )
    : undefined;
  const soLines = matchedSo ? parseSalesLines(matchedSo.itemsJson) : [];
  const matchedSoLine = soLines.find((l) => normSalesKey(l.itemName) === normSalesKey(packing.productName));
  const matchedItem = items.find((i) => normSalesKey(i.itemName) === normSalesKey(packing.productName));

  const challanLine: SalesLineItem = {
    itemId: matchedSoLine?.itemId || matchedItem?.id || '',
    itemCode: matchedSoLine?.itemCode || matchedItem?.itemCode || '',
    itemName: packing.productName || matchedSoLine?.itemName || '',
    partDrgNo: matchedSoLine?.partDrgNo || '',
    materialGrade: matchedSoLine?.materialGrade || matchedItem?.materialGrade || '',
    hsnCode: matchedSoLine?.hsnCode || matchedItem?.hsnCode || '84818030',
    uom: matchedSoLine?.uom || matchedItem?.uom || 'NOS',
    fgWeightKg: matchedSoLine?.fgWeightKg || Number(matchedItem?.weightKg) || 0,
    annualVol: 0,
    moqQty: 1,
    qty: qtyToDispatch,
    price: matchedSoLine?.price || Number(matchedItem?.price) || 0,
    toolCost: 0,
    discPercent: matchedSoLine?.discPercent || 0,
    gstPercent: matchedSoLine?.gstPercent || Number(matchedItem?.gstPercent) || 18,
    revisionNo: matchedSoLine?.revisionNo || '',
    drawingReceipt: matchedSoLine?.drawingReceipt || 'NO',
    deliveryDate: matchedSo?.deliveryDate || '',
    remark: `From Packing ${packing.dispatchNo}`,
  };

  const pkBatches = parsePackingBatches(packing.batchDetailsJson);
  const packedQtyByBatch = computePackedQtyByBatch(allDispatches);
  const dispQtyByBatch = computeDispatchedQtyByBatch(allDispatches);
  let dcBatches: ChallanBatchRow[] = [];

  if (pkBatches.length > 0 && qtyToDispatch > 0) {
    let left = qtyToDispatch;
    dcBatches = pkBatches
      .filter((b) => (Number(b.packingQty) || 0) > 0)
      .map((b) => {
        const bk = normSalesKey(b.batchNo);
        const alreadyDisp = dispQtyByBatch[bk] || 0;
        const maxAvailForBatch = Math.max(0, roundSalesQty((packedQtyByBatch[bk] || b.packingQty) - alreadyDisp));
        const take = roundSalesQty(Math.min(left, b.packingQty, maxAvailForBatch > 0 ? maxAvailForBatch : b.packingQty));
        left = roundSalesQty(Math.max(0, left - take));
        return {
          location: 'FG Store',
          batchNo: b.batchNo,
          stock: Math.max(0, maxAvailForBatch > 0 ? maxAvailForBatch : b.currentStock),
          boxQty: take,
        };
      })
      .filter((b) => b.boxQty > 0);
  }
  if (dcBatches.length === 0 && qtyToDispatch > 0) {
    dcBatches = computeChallanBatchesForItem({
      itemName: String(packing.productName || ''),
      targetQty: qtyToDispatch,
      items,
      prcs,
      dispatches: allDispatches,
    });
  }

  const pkQtyPerBox = Number(packing.qtyPerBox) || 0;
  const boxCount =
    pkQtyPerBox > 0
      ? Math.max(1, Math.ceil(qtyToDispatch / pkQtyPerBox))
      : Math.max(1, Math.round((Number(packing.boxCount) || 1) * ratio));
  const netWt = roundSalesQty((Number(packing.netWeightKg) || 0) * ratio);
  const grossWt = Math.max(netWt, roundSalesQty((Number(packing.grossWeightKg) || 0) * ratio));

  const logistics: DispatchLogisticsMeta = {
    ...EMPTY_LOGISTICS_META,
    packingNo: packing.dispatchNo,
  };

  return {
    consumption,
    prefill: {
      recordType: 'DELIVERY_CHALLAN',
      dispatchNo: '',
      dispatchDate: todayIsoDate(),
      targetDate: packing.targetDate || matchedSo?.deliveryDate || '',
      soNo: packing.soNo,
      prcNo: packing.prcNo,
      customerName: packing.customerName,
      customerGstin: packing.customerGstin || matchedSo?.customerGstin || '',
      poNo: packing.poNo || matchedSo?.refNo || '',
      poDate: packing.poDate || matchedSo?.refDate || '',
      shipTo: packing.shipTo || '',
      productName: packing.productName,
      packingMaterial: packing.packingMaterial,
      qtyPerBox: packing.qtyPerBox,
      packingStandard: packing.packingStandard,
      boxCount,
      totalQty: qtyToDispatch,
      netWeightKg: netWt,
      grossWeightKg: grossWt,
      boxDetailsText: serializeBoxDetailsWithLogistics(stripLogisticsMeta(packing.boxDetailsText), logistics),
      itemsJson: serializeSalesLines(qtyToDispatch > 0 ? [challanLine] : []),
      batchDetailsJson: serializeChallanBatches(dcBatches),
      remark: `From Packing ${packing.dispatchNo}`,
      status: 'READY',
    },
  };
}

export function buildPackingPrefillFromQueueRow(
  row: DispatchQueueRow,
  items: ItemRecord[],
  prcs: PrcRecord[],
  dispatches: DispatchRecord[],
  bomDefinitions: BomDefinitionRecord[] = []
): Partial<DispatchRecord> {
  const batches: PackingBatchRow[] = computeUnpackedPrcBatches(
    row.line.itemName,
    items,
    prcs,
    dispatches
  );
  let left = row.remainingToPack;
  const allocated = batches.map((b) => {
    const take = roundSalesQty(Math.min(left, b.currentStock));
    left = roundSalesQty(Math.max(0, left - take));
    return { ...b, packingQty: take };
  });
  const totalPack = roundSalesQty(allocated.reduce((s, b) => s + b.packingQty, 0)) || row.remainingToPack;
  const matchedItem = items.find((i) => normSalesKey(i.itemName) === normSalesKey(row.line.itemName));
  const wb = resolveWorkbenchForProduct(row.line.itemName, items, bomDefinitions);
  const std = wb?.packingStandards?.[0];
  const qtyPerBox = std && Number(std.qtyPerBox) > 0 ? Number(std.qtyPerBox) : 0;
  const boxCount = qtyPerBox > 0 ? Math.max(1, Math.ceil(totalPack / qtyPerBox)) : 1;
  const itemWt = Number(matchedItem?.weightKg || 0);
  const soWt = Number(row.line.fgWeightKg || 0);
  const unitWt = itemWt > 0 ? itemWt : soWt > 0 ? soWt : 0;
  const tarePerBox =
    std && Number(std.grossWeightKg) > Number(std.netWeightKg) && Number(std.netWeightKg) > 0
      ? Number(std.grossWeightKg) - Number(std.netWeightKg)
      : 0.8;
  const netWt = roundSalesQty(totalPack * unitWt);
  const packingStandard =
    (std?.packingType && std.packingType.trim()) ||
    (matchedItem?.packingType && matchedItem.packingType !== 'No' ? matchedItem.packingType : '');
  const packingMaterial = std?.boxDimensions
    ? `${std.packingType || 'Box'} (${std.boxDimensions})`
    : '';

  return {
    recordType: 'PACKING',
    dispatchDate: todayIsoDate(),
    targetDate: row.effectiveDeliveryDate,
    soNo: row.order.docNo,
    customerName: row.order.customerName,
    customerGstin: row.order.customerGstin,
    poNo: row.order.refNo,
    poDate: row.order.refDate,
    shipTo: '',
    productName: row.line.itemName,
    packingMaterial,
    packingStandard,
    qtyPerBox,
    boxCount,
    totalQty: totalPack,
    netWeightKg: netWt,
    grossWeightKg: netWt > 0 ? roundSalesQty(netWt + boxCount * tarePerBox) : 0,
    batchDetailsJson: JSON.stringify(allocated),
    status: 'PACKING',
    remark: `Against SO ${row.order.docNo}`,
  };
}

export function findLinkedInvoiceForChallan(
  dc: DispatchRecord,
  financeVouchers: FinanceVoucherRecord[]
): FinanceVoucherRecord | null {
  const dcNoKey = normSalesKey(dc.dispatchNo);
  const invNoKey = normSalesKey(dc.invoiceNo);
  return (
    financeVouchers.find((v) => {
      if (String(v.status || '').toUpperCase() === 'CANCELLED') return false;
      const vt = String(v.voucherType || '').toUpperCase();
      if (vt !== 'SALES_INVOICE' && vt !== 'EXPORT_INVOICE') return false;
      if (dcNoKey && normSalesKey(v.refDocNo) === dcNoKey) return true;
      if (invNoKey && normSalesKey(v.voucherNo) === invNoKey) return true;
      return false;
    }) || null
  );
}

export interface ChallanLineDeltaResult {
  boxCount: number;
  netWeightKg: number;
  grossWeightKg: number;
  packingStandard: string;
  packingMaterial: string;
  qtyPerBox: number;
  batches: ChallanBatchRow[];
}

export function recomputeChallanDeltaForLineChange(params: {
  previousLines: SalesLineItem[];
  nextLines: SalesLineItem[];
  oldLine: SalesLineItem | null;
  newLine: SalesLineItem | null;
  currentBoxCount: number;
  currentNetWeightKg: number;
  currentGrossWeightKg: number;
  currentPackingStandard: string;
  currentPackingMaterial: string;
  currentQtyPerBox: number;
  currentBatches: ChallanBatchRow[];
  manualBoxes?: boolean;
  manualNetWeight?: boolean;
  manualGrossWeight?: boolean;
  manualBatchKeys?: Set<string>;
  items: ItemRecord[];
  prcs: PrcRecord[];
  dispatches: DispatchRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  configMasters?: ConfigMasterRecord[];
  excludeDispatchId?: string;
}): ChallanLineDeltaResult {
  const {
    previousLines,
    nextLines,
    oldLine,
    newLine,
    currentBoxCount,
    currentNetWeightKg,
    currentGrossWeightKg,
    currentPackingStandard,
    currentPackingMaterial,
    currentQtyPerBox,
    currentBatches,
    manualBoxes = false,
    manualNetWeight = false,
    manualGrossWeight = false,
    manualBatchKeys = new Set<string>(),
    items,
    prcs,
    dispatches,
    bomDefinitions = [],
    configMasters = [],
    excludeDispatchId = '',
  } = params;

  const computeLineMetrics = (ln: SalesLineItem | null) => {
    if (!ln) {
      return {
        boxes: 0,
        net: 0,
        gross: 0,
        packingStandard: '',
        packingMaterial: '',
        qtyPerBox: 0,
      };
    }
    const k = normSalesKey(ln.itemName);
    const matchedItem = items.find((i) => normSalesKey(i.itemName) === k);
    const wb = resolveWorkbenchForProduct(ln.itemName, items, bomDefinitions, configMasters);
    const std = wb?.packingStandards?.[0];
    const qpb = Number(std?.qtyPerBox || 0) > 0 ? Number(std!.qtyPerBox) : currentQtyPerBox > 0 ? currentQtyPerBox : 0;
    const boxes = qpb > 0 ? Math.max(1, Math.ceil(Math.max(0, Number(ln.qty) || 0) / qpb)) : 1;
    const itemWt = Number(matchedItem?.weightKg || 0);
    const soWt = Number(ln.fgWeightKg || 0);
    const unitWt = itemWt > 0 ? itemWt : soWt > 0 ? soWt : 0;
    const tare =
      std && Number(std.grossWeightKg) > Number(std.netWeightKg) && Number(std.netWeightKg) > 0
        ? Number(std.grossWeightKg) - Number(std.netWeightKg)
        : 0.8;
    const qty = Math.max(0, Number(ln.qty) || 0);
    const net = roundSalesQty(qty * unitWt);
    const gross = net > 0 ? roundSalesQty(net + boxes * tare) : 0;
    return {
      boxes,
      net,
      gross,
      packingStandard: std?.packingType || '',
      packingMaterial: std?.boxDimensions ? `${std.packingType || 'Box'} (${std.boxDimensions})` : '',
      qtyPerBox: Number(std?.qtyPerBox || 0) > 0 ? Number(std!.qtyPerBox) : 0,
    };
  };

  const oldM = computeLineMetrics(oldLine);
  const newM = computeLineMetrics(newLine);
  const hadLines = previousLines.length > 0;
  const hasNext = nextLines.length > 0;

  let nextBoxCount = Math.max(1, Math.round(Number(currentBoxCount) || 1));
  if (!manualBoxes) {
    if (!hasNext) {
      nextBoxCount = 1;
    } else if (!hadLines) {
      nextBoxCount = Math.max(1, newM.boxes);
    } else {
      nextBoxCount = Math.max(1, nextBoxCount + newM.boxes - oldM.boxes);
    }
  }

  let nextNet = roundSalesQty(Math.max(0, Number(currentNetWeightKg) || 0));
  if (!manualNetWeight) {
    if (!hasNext) {
      nextNet = 0;
    } else if (!hadLines) {
      nextNet = newM.net;
    } else {
      nextNet = roundSalesQty(Math.max(0, nextNet + newM.net - oldM.net));
    }
  }

  let nextGross = roundSalesQty(Math.max(0, Number(currentGrossWeightKg) || 0));
  if (!manualGrossWeight) {
    if (!hasNext) {
      nextGross = 0;
    } else if (!hadLines) {
      nextGross = newM.gross;
    } else {
      nextGross = roundSalesQty(Math.max(0, nextGross + newM.gross - oldM.gross));
    }
  }

  const nextPackingStandard = currentPackingStandard || newM.packingStandard;
  const nextPackingMaterial = currentPackingMaterial || newM.packingMaterial;
  const nextQtyPerBox = currentQtyPerBox > 0 ? currentQtyPerBox : newM.qtyPerBox;

  const oldKey = normSalesKey(oldLine?.itemName);
  const newKey = normSalesKey(newLine?.itemName);
  const qtyChanged = Math.abs((Number(oldLine?.qty) || 0) - (Number(newLine?.qty) || 0)) > SALES_EPS;
  const itemChanged = oldKey !== newKey;

  let nextBatches = currentBatches;
  if (itemChanged || qtyChanged) {
    const affectedItemKeys = new Set<string>();
    if (oldKey) affectedItemKeys.add(oldKey);
    if (newKey) affectedItemKeys.add(newKey);

    const affectedBatchKeys = new Set<string>();
    for (const itemKey of affectedItemKeys) {
      const sampleName =
        (oldKey === itemKey ? oldLine?.itemName : undefined) ||
        (newKey === itemKey ? newLine?.itemName : undefined) ||
        '';
      if (!sampleName) continue;
      for (const cand of computeChallanBatchesForItem({
        itemName: sampleName,
        targetQty: 0,
        items,
        prcs,
        dispatches,
        excludeDispatchId,
      })) {
        const bk = normSalesKey(cand.batchNo);
        if (bk) affectedBatchKeys.add(bk);
      }
    }

    const existingByBatchKey = new Map<string, ChallanBatchRow>();
    for (const b of currentBatches) {
      const bk = normSalesKey(b.batchNo);
      if (bk) existingByBatchKey.set(bk, b);
    }

    const untouchedBatches = currentBatches.filter((b) => {
      const bk = normSalesKey(b.batchNo);
      return !bk || !affectedBatchKeys.has(bk);
    });

    const usedBatchKeys = new Set<string>(untouchedBatches.map((b) => normSalesKey(b.batchNo)).filter(Boolean));
    const refreshedAffectedBatches: ChallanBatchRow[] = [];

    for (const itemKey of affectedItemKeys) {
      const matchingNext = nextLines.filter((l) => normSalesKey(l.itemName) === itemKey);
      if (matchingNext.length === 0) continue;
      const itemTargetQty = roundSalesQty(
        matchingNext.reduce((sum, l) => sum + Math.max(0, Number(l.qty) || 0), 0)
      );
      const itemName = matchingNext[0].itemName;
      const candidates = computeChallanBatchesForItem({
        itemName,
        targetQty: itemTargetQty,
        items,
        prcs,
        dispatches,
        excludeDispatchId,
      });
      const manualPreservedSum = candidates.reduce((sum, c) => {
        const bk = normSalesKey(c.batchNo);
        if (bk && manualBatchKeys.has(bk)) {
          const prevRow = existingByBatchKey.get(bk);
          if (prevRow) return roundSalesQty(sum + Math.max(0, Number(prevRow.boxQty) || 0));
        }
        return sum;
      }, 0);
      let autoRemaining = roundSalesQty(Math.max(0, itemTargetQty - manualPreservedSum));

      for (const cand of candidates) {
        const bk = normSalesKey(cand.batchNo);
        if (!bk || usedBatchKeys.has(bk)) continue;
        usedBatchKeys.add(bk);
        if (manualBatchKeys.has(bk) && existingByBatchKey.has(bk)) {
          refreshedAffectedBatches.push(existingByBatchKey.get(bk)!);
        } else {
          const take = roundSalesQty(Math.min(autoRemaining, Math.max(0, Number(cand.stock) || 0)));
          autoRemaining = roundSalesQty(Math.max(0, autoRemaining - take));
          refreshedAffectedBatches.push({ ...cand, boxQty: take });
        }
      }
    }

    nextBatches = [...untouchedBatches, ...refreshedAffectedBatches];
  }

  return {
    boxCount: nextBoxCount,
    netWeightKg: nextNet,
    grossWeightKg: nextGross,
    packingStandard: nextPackingStandard,
    packingMaterial: nextPackingMaterial,
    qtyPerBox: nextQtyPerBox,
    batches: nextBatches,
  };
}
