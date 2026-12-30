import { explodeItemBomRecursive, parseEngMeta } from '../data/valveEngineeringCatalog';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseSalesLines, type SalesLineItem } from './salesHelpers';
import { computeAlreadyDispatchedForSo } from './salesValidation';
import type {
  DispatchRecord,
  ItemRecord,
  MachineDowntimeRecord,
  PurchaseDocRecord,
  SalesDocRecord,
} from '../types/erp';

export const SO_META_START = '[GVPL_SO_META]';
export const SO_META_END = '[/GVPL_SO_META]';

export type SalesOrderMode = 'STANDARD' | 'CUSTOMER_RESERVED' | 'FORGING_SUPPLY_CLIENT';

export interface SalesOrderEngineeringMeta {
  orderMode: SalesOrderMode;
  specialRequirements: string[];
  customSpecNote: string;
  clientSuppliedItems: string;
  estMinDays: number;
  estMaxDays: number;
  estMinDate: string;
  estMaxDate: string;
}

export interface ComponentAvailabilityRow {
  itemName: string;
  item: ItemRecord | null;
  uom: string;
  sourceType: string;
  level: number;
  requiredQty: number;
  freeStockQty: number;
  reservedQty: number;
  pendingQcQty: number;
  onOrderPoQty: number;
  clientSuppliedQty: number;
  shortageQty: number;
  status: 'AVAILABLE' | 'CLIENT_SUPPLIED' | 'IN_QC' | 'SHORTAGE';
}

export interface LeadTimeStage {
  stageName: string;
  minDays: number;
  maxDays: number;
  note: string;
}

export interface SalesFeasibilityReport {
  components: ComponentAvailabilityRow[];
  shortageRows: ComponentAvailabilityRow[];
  totalComponents: number;
  readyCount: number;
  shortageCount: number;
  quarantineCount: number;
  clientSuppliedCount: number;
  activeBreakdowns: string[];
  stages: LeadTimeStage[];
  minTotalDays: number;
  maxTotalDays: number;
  minDeliveryDate: string;
  maxDeliveryDate: string;
  summaryBadge: 'READY_IN_STOCK' | 'READY_FOR_PRODUCTION' | 'PARTIAL_SHORTAGE' | 'FULL_PROCUREMENT';
}

export const SALES_ORDER_MODES: { value: SalesOrderMode; label: string }[] = [
  { value: 'STANDARD', label: 'Standard Make-to-Order' },
  { value: 'CUSTOMER_RESERVED', label: 'Customer-Reserved Stock / Dedicated PO' },
  { value: 'FORGING_SUPPLY_CLIENT', label: 'Forging Supply Client (Client-Supplied RM)' },
];

export const SPECIAL_REQUIREMENTS_OPTIONS = [
  'TPI (BV / TUV / Lloyds)',
  'IBR Certificate (Form III-C)',
  'NACE MR0175 / Sour Service',
  'NDT (RT / UT / DP / PMI)',
  'Special RAL Painting / Epoxy',
  'Export Wooden Packing & Tagging',
  'EN 10204 3.1 MTC Mandatory',
];

export function emptySalesOrderMeta(): SalesOrderEngineeringMeta {
  return {
    orderMode: 'STANDARD',
    specialRequirements: [],
    customSpecNote: '',
    clientSuppliedItems: '',
    estMinDays: 0,
    estMaxDays: 0,
    estMinDate: '',
    estMaxDate: '',
  };
}

export function parseSalesOrderMeta(rawTerms: string | undefined | null): SalesOrderEngineeringMeta {
  if (!rawTerms) return emptySalesOrderMeta();
  const start = rawTerms.indexOf(SO_META_START);
  const end = rawTerms.indexOf(SO_META_END);
  if (start < 0 || end <= start) return emptySalesOrderMeta();
  try {
    const obj = JSON.parse(rawTerms.slice(start + SO_META_START.length, end).trim()) as Record<string, unknown>;
    const rawMode = String(obj.orderMode || 'STANDARD').toUpperCase();
    const orderMode: SalesOrderMode =
      rawMode === 'CUSTOMER_RESERVED' || rawMode === 'FORGING_SUPPLY_CLIENT' ? rawMode : 'STANDARD';
    const specialRequirements = Array.isArray(obj.specialReqs)
      ? obj.specialReqs.map((v) => String(v || '').trim()).filter(Boolean)
      : [];
    return {
      orderMode,
      specialRequirements,
      customSpecNote: String(obj.customSpecNote || ''),
      clientSuppliedItems: String(obj.clientSuppliedItems || ''),
      estMinDays: Number(obj.estMinDays) || 0,
      estMaxDays: Number(obj.estMaxDays) || 0,
      estMinDate: String(obj.estMinDate || ''),
      estMaxDate: String(obj.estMaxDate || ''),
    };
  } catch {
    return emptySalesOrderMeta();
  }
}

export function stripSalesOrderMeta(rawTerms: string | undefined | null): string {
  if (!rawTerms) return '';
  const start = rawTerms.indexOf(SO_META_START);
  const end = rawTerms.indexOf(SO_META_END);
  if (start < 0 || end <= start) return rawTerms.trim();
  const before = rawTerms.slice(0, start).trimEnd();
  const after = rawTerms.slice(end + SO_META_END.length).trimStart();
  return [before, after].filter(Boolean).join('\n');
}

export function serializeTermsWithOrderMeta(plainTerms: string, meta: SalesOrderEngineeringMeta): string {
  const clean = stripSalesOrderMeta(plainTerms);
  const hasMeta =
    meta.orderMode !== 'STANDARD' ||
    meta.specialRequirements.length > 0 ||
    meta.customSpecNote.trim().length > 0 ||
    meta.clientSuppliedItems.trim().length > 0 ||
    meta.estMaxDays > 0;
  if (!hasMeta) return clean;
  const payload: Record<string, unknown> = { orderMode: meta.orderMode };
  if (meta.specialRequirements.length > 0) payload.specialReqs = meta.specialRequirements;
  if (meta.customSpecNote.trim()) payload.customSpecNote = meta.customSpecNote.trim();
  if (meta.clientSuppliedItems.trim()) payload.clientSuppliedItems = meta.clientSuppliedItems.trim();
  if (meta.estMinDays > 0) payload.estMinDays = meta.estMinDays;
  if (meta.estMaxDays > 0) payload.estMaxDays = meta.estMaxDays;
  if (meta.estMinDate) payload.estMinDate = meta.estMinDate;
  if (meta.estMaxDate) payload.estMaxDate = meta.estMaxDate;
  const tag = `${SO_META_START}${JSON.stringify(payload)}${SO_META_END}`;
  return [clean, tag].filter(Boolean).join('\n').slice(0, 7900);
}

export function buildSpecialRequirementsBanner(
  meta: SalesOrderEngineeringMeta,
  customerName: string,
  soNo: string
): string {
  const parts: string[] = [];
  if (soNo) parts.push(`SO: ${soNo}`);
  if (customerName) parts.push(`Client: ${customerName}`);
  if (meta.orderMode === 'CUSTOMER_RESERVED') parts.push('MODE: CUSTOMER-RESERVED MATERIAL');
  if (meta.orderMode === 'FORGING_SUPPLY_CLIENT') {
    parts.push(`MODE: FORGING SUPPLIED BY CLIENT (${meta.clientSuppliedItems || 'Forging/Casting'})`);
  }
  if (meta.specialRequirements.length > 0) {
    parts.push(`SPECIAL REQ: ${meta.specialRequirements.join(', ')}`);
  }
  if (meta.customSpecNote.trim()) {
    parts.push(`SPEC NOTE: ${meta.customSpecNote.trim()}`);
  }
  return parts.join(' | ');
}

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

function addDaysIso(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() + days);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function evaluateSalesFeasibility(params: {
  lines: SalesLineItem[];
  allItems: ItemRecord[];
  allSalesDocs: SalesDocRecord[];
  allPurchaseDocs: PurchaseDocRecord[];
  downtimeRecords: MachineDowntimeRecord[];
  currentOrderId: string;
  meta: SalesOrderEngineeringMeta;
  allDispatches?: DispatchRecord[];
}): SalesFeasibilityReport {
  const { lines, allItems, allSalesDocs, allPurchaseDocs, downtimeRecords, currentOrderId, meta, allDispatches = [] } = params;
  const itemByName = new Map<string, ItemRecord>();
  allItems.forEach((it) => itemByName.set(it.itemName.trim().toLowerCase(), it));

  const reservedByName = new Map<string, number>();
  allSalesDocs
    .filter(
      (s) =>
        s.docType === 'SALES_ORDER' &&
        s.id !== currentOrderId &&
        !['COMPLETED', 'SHORT_CLOSED', 'CANCELLED'].includes(String(s.status || '').toUpperCase())
    )
    .forEach((so) => {
      const dispatchedForSo =
        allDispatches.length > 0 && so.docNo ? computeAlreadyDispatchedForSo(so.docNo, allDispatches) : {};
      parseSalesLines(so.itemsJson).forEach((sl) => {
        const k = sl.itemName.trim().toLowerCase();
        if (k && sl.qty > 0) {
          const rem = Math.max(0, sl.qty - (dispatchedForSo[k] || 0));
          if (rem > 0) reservedByName.set(k, (reservedByName.get(k) || 0) + rem);
        }
      });
    });

  const openPoByName = new Map<string, number>();
  allPurchaseDocs
    .filter(
      (p) =>
        p.docType === 'PO' &&
        !['COMPLETED', 'SHORT_CLOSED', 'CANCELLED'].includes(String(p.status || '').toUpperCase())
    )
    .forEach((po) => {
      const poLines = parsePurchaseLineItems(po);
      if (poLines.length > 0) {
        poLines.forEach((pl) => {
          const pend = Math.max(0, (pl.qty || 0) - (pl.receiveQty || 0));
          const k = pl.itemName.trim().toLowerCase();
          if (k && pend > 0) openPoByName.set(k, (openPoByName.get(k) || 0) + pend);
        });
      } else {
        const pend = Math.max(0, (po.orderQty || 0) - (po.receiveQty || 0));
        const k = (po.itemName || '').trim().toLowerCase();
        if (k && pend > 0) openPoByName.set(k, (openPoByName.get(k) || 0) + pend);
      }
    });

  const clientKeywords = meta.clientSuppliedItems
    .split(/[,;\n]+/)
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);

  const isClientSupplied = (name: string, sourceType: string): boolean => {
    if (meta.orderMode !== 'FORGING_SUPPLY_CLIENT') return false;
    const low = name.toLowerCase();
    if (clientKeywords.some((kw) => low.includes(kw))) return true;
    return (
      sourceType === 'RAW_MATERIAL' ||
      low.includes('forging') ||
      low.includes('casting') ||
      low.includes('body') ||
      low.includes('bonnet') ||
      low.includes('round bar')
    );
  };

  const aggregated = new Map<string, ComponentAvailabilityRow>();
  const consumedFgByKey = new Map<string, number>();
  let totalValveOrderQty = 0;
  let maxRoutingDays = 0;
  let maxOutsourcedDays = 0;
  let fgStockCoversAll = lines.length > 0;

  lines.forEach((line) => {
    const orderQty = Math.max(0, Number(line.qty) || 0);
    if (orderQty <= 0) return;
    totalValveOrderQty += orderQty;

    const fgKey = line.itemName.trim().toLowerCase();
    const matchedFg = itemByName.get(fgKey) || null;
    const engMeta = parseEngMeta(matchedFg?.bomSummary);
    if (engMeta.totalRoutingDays > maxRoutingDays) maxRoutingDays = engMeta.totalRoutingDays;
    const jwDays = engMeta.routingSteps.filter((s) => s.outsourced).reduce((acc, s) => acc + s.days, 0);
    if (jwDays > maxOutsourcedDays) maxOutsourcedDays = jwDays;

    const fgStock = Math.max(0, matchedFg?.stockQty || 0);
    const fgReserved = Math.max(0, reservedByName.get(fgKey) || 0);
    const fgFree = Math.max(0, fgStock - fgReserved);
    const alreadyConsumedFg = consumedFgByKey.get(fgKey) || 0;
    const remainingFgFree = Math.max(0, fgFree - alreadyConsumedFg);
    const usedFgFromStock = Math.min(orderQty, remainingFgFree);
    consumedFgByKey.set(fgKey, round2(alreadyConsumedFg + usedFgFromStock));
    const fgToBuild = round2(Math.max(0, orderQty - usedFgFromStock));
    if (fgToBuild > 0) fgStockCoversAll = false;

    const exploded =
      fgToBuild > 0 ? explodeItemBomRecursive(matchedFg, line.itemName, fgToBuild, allItems) : [];

    if (exploded.length === 0) {
      const qcQty = Math.max(0, matchedFg?.pendingQcQty || 0);
      const poQty = Math.max(0, openPoByName.get(fgKey) || 0);
      const prev = aggregated.get(fgKey);
      const totalReq = round2((prev?.requiredQty || 0) + orderQty);
      const shortage = round2(Math.max(0, totalReq - fgFree));
      const status: ComponentAvailabilityRow['status'] =
        shortage <= 0 ? 'AVAILABLE' : qcQty >= shortage ? 'IN_QC' : 'SHORTAGE';
      aggregated.set(fgKey, {
        itemName: line.itemName,
        item: matchedFg,
        uom: line.uom || matchedFg?.uom || 'NOS',
        sourceType: matchedFg?.itemType || 'FINISH_GOODS',
        level: 0,
        requiredQty: totalReq,
        freeStockQty: round2(fgFree),
        reservedQty: round2(fgReserved),
        pendingQcQty: round2(qcQty),
        onOrderPoQty: round2(poQty),
        clientSuppliedQty: 0,
        shortageQty: shortage,
        status,
      });
    } else {
      exploded.forEach((comp) => {
        const k = comp.itemName.trim().toLowerCase();
        const rec = comp.item || itemByName.get(k) || null;
        const stock = Math.max(0, rec?.stockQty || 0);
        const res = Math.max(0, reservedByName.get(k) || 0);
        const free = Math.max(0, stock - res);
        const qc = Math.max(0, rec?.pendingQcQty || 0);
        const po = Math.max(0, openPoByName.get(k) || 0);
        const prev = aggregated.get(k);
        const totalReq = round2((prev?.requiredQty || 0) + comp.requiredQty);
        const clientSupplied = isClientSupplied(comp.itemName, comp.sourceType)
          ? round2(Math.max(0, totalReq - free))
          : 0;
        const shortage = round2(Math.max(0, totalReq - free - clientSupplied));
        const status: ComponentAvailabilityRow['status'] =
          clientSupplied > 0 && shortage <= 0
            ? 'CLIENT_SUPPLIED'
            : shortage <= 0
              ? 'AVAILABLE'
              : qc >= shortage
                ? 'IN_QC'
                : 'SHORTAGE';
        aggregated.set(k, {
          itemName: comp.itemName,
          item: rec,
          uom: comp.uom,
          sourceType: comp.sourceType,
          level: comp.level,
          requiredQty: totalReq,
          freeStockQty: round2(free),
          reservedQty: round2(res),
          pendingQcQty: round2(qc),
          onOrderPoQty: round2(po),
          clientSuppliedQty: clientSupplied,
          shortageQty: shortage,
          status,
        });
      });
    }
  });

  const rows = Array.from(aggregated.values());
  const shortageRows = rows.filter((r) => r.shortageQty > 0);
  const quarantineCount = rows.filter((r) => r.status === 'IN_QC' || r.pendingQcQty > 0).length;
  const clientSuppliedCount = rows.filter((r) => r.clientSuppliedQty > 0).length;

  const activeBreakdowns = downtimeRecords
    .filter(
      (d) =>
        d.recordType !== 'PM_PLAN' &&
        !['RESOLVED', 'CLOSED'].includes(String(d.status || '').toUpperCase())
    )
    .map((d) => `${d.machineName || 'Machine'} (${d.idleReason || d.category || d.status})`);

  if (lines.length === 0) {
    const today = addDaysIso(0);
    return {
      components: [],
      shortageRows: [],
      totalComponents: 0,
      readyCount: 0,
      shortageCount: 0,
      quarantineCount: 0,
      clientSuppliedCount: 0,
      activeBreakdowns,
      stages: [],
      minTotalDays: 0,
      maxTotalDays: 0,
      minDeliveryDate: today,
      maxDeliveryDate: today,
      summaryBadge: 'READY_IN_STOCK',
    };
  }

  const stages: LeadTimeStage[] = [];
  const hasRmShortage = shortageRows.some((r) => r.sourceType === 'RAW_MATERIAL' || r.sourceType === 'SEMI_FINISH');
  const hasBoughtOutShortage = shortageRows.some(
    (r) => r.sourceType === 'CONSUMABLE' || r.sourceType === 'PACKING_MATERIAL' || r.sourceType === 'UNCATALOGED'
  );
  const allCoveredByPo =
    shortageRows.length > 0 && shortageRows.every((r) => r.onOrderPoQty + r.pendingQcQty >= r.shortageQty);

  let procMin = 0;
  let procMax = 1;
  let procNote = 'All BOM materials available in Free Store';
  if (fgStockCoversAll) {
    procMin = 0;
    procMax = 0;
    procNote = 'Finish Goods ready in Store';
  } else if (shortageRows.length === 0 && clientSuppliedCount > 0) {
    procMin = 2;
    procMax = 5;
    procNote = 'Awaiting client-supplied forging receipt & Strict Inward QC';
  } else if (allCoveredByPo) {
    procMin = 2;
    procMax = 4;
    procNote = 'Shortages already in open PO / Inward QC Quarantine';
  } else if (hasRmShortage) {
    procMin = 7;
    procMax = 12;
    procNote = 'Raw Bar / Forging procurement + Strict Inward QC';
  } else if (hasBoughtOutShortage) {
    procMin = 3;
    procMax = 6;
    procNote = 'Bought-out fasteners/seals/packing procurement + Inward QC';
  } else if (shortageRows.length > 0) {
    procMin = 5;
    procMax = 9;
    procNote = 'Component procurement + Strict Inward QC';
  }
  stages.push({ stageName: '1. Material & Inward QC', minDays: procMin, maxDays: procMax, note: procNote });

  const baseJw = maxOutsourcedDays > 0 ? maxOutsourcedDays : meta.orderMode === 'FORGING_SUPPLY_CLIENT' ? 1.5 : 3;
  stages.push(
    fgStockCoversAll
      ? { stageName: '2. Job Work & Outsourcing', minDays: 0, maxDays: 0, note: 'Not required (in stock)' }
      : {
          stageName: '2. Job Work & Outsourcing',
          minDays: Math.ceil(baseJw),
          maxDays: Math.ceil(baseJw * 1.45),
          note: 'Bar cutting / forging / heat treatment & Vendor QC',
        }
  );

  if (fgStockCoversAll) {
    stages.push({ stageName: '3. Machining & Assembly', minDays: 0, maxDays: 1, note: 'Final packing & dispatch prep only' });
  } else {
    const inHouseBase = maxRoutingDays > maxOutsourcedDays ? maxRoutingDays - maxOutsourcedDays : 5;
    const qtyExtra = totalValveOrderQty > 100 ? 4 : totalValveOrderQty > 30 ? 2 : 0;
    const bdMin = activeBreakdowns.length > 0 ? Math.ceil(activeBreakdowns.length * 1.5) : 0;
    const bdMax = activeBreakdowns.length > 0 ? activeBreakdowns.length * 3 : 0;
    stages.push({
      stageName: '3. Machining & Assembly',
      minDays: Math.ceil(inHouseBase) + qtyExtra + bdMin,
      maxDays: Math.ceil(inHouseBase * 1.35) + qtyExtra + 1 + bdMax,
      note:
        activeBreakdowns.length > 0
          ? `CNC/VMC/Assembly (+${bdMin}-${bdMax}d due to ${activeBreakdowns.length} open machine breakdown)`
          : `CNC/VMC machining, lapping & assembly (batch ${Math.round(totalValveOrderQty)})`,
    });
  }

  const hasTpiOrIbr = meta.specialRequirements.some((r) => /TPI|IBR|NDT|NACE/i.test(r));
  const hasPaintOrExport = meta.specialRequirements.some((r) => /RAL|Export/i.test(r));
  const qcMin = 1 + (hasTpiOrIbr ? 2 : 0) + (hasPaintOrExport ? 1 : 0);
  const qcMax = 2 + (hasTpiOrIbr ? 4 : 0) + (hasPaintOrExport ? 2 : 0);
  const qcNotes = ['API 598 Hydro/Seat Test'];
  if (hasTpiOrIbr) qcNotes.push('TPI / IBR / NDT witness');
  if (hasPaintOrExport) qcNotes.push('Special paint / export packing');
  stages.push({ stageName: '4. Final QC & Dispatch', minDays: qcMin, maxDays: qcMax, note: qcNotes.join(' + ') });

  const minTotalDays = Math.max(1, stages.reduce((acc, s) => acc + s.minDays, 0));
  const maxTotalDays = Math.max(minTotalDays + 1, stages.reduce((acc, s) => acc + s.maxDays, 0));
  const summaryBadge: SalesFeasibilityReport['summaryBadge'] = fgStockCoversAll
    ? 'READY_IN_STOCK'
    : shortageRows.length === 0
      ? 'READY_FOR_PRODUCTION'
      : shortageRows.length < rows.length
        ? 'PARTIAL_SHORTAGE'
        : 'FULL_PROCUREMENT';

  return {
    components: rows,
    shortageRows,
    totalComponents: rows.length,
    readyCount: rows.filter((r) => r.status === 'AVAILABLE' || r.status === 'CLIENT_SUPPLIED').length,
    shortageCount: shortageRows.length,
    quarantineCount,
    clientSuppliedCount,
    activeBreakdowns,
    stages,
    minTotalDays,
    maxTotalDays,
    minDeliveryDate: addDaysIso(minTotalDays),
    maxDeliveryDate: addDaysIso(maxTotalDays),
    summaryBadge,
  };
}
