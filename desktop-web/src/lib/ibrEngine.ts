import type {
  CompanyInfo,
  DispatchRecord,
  IbrLogRecord,
  IbrLogStatus,
  IbrMoveRecord,
  IbrMtcRecord,
  IbrOrderRecord,
  IbrRemarkItem,
  ItemRecord,
  PrcRecord,
  SalesDocRecord,
} from '../types/erp';
import { gvplLetterheadHtml, gvplWatermarkHtml, GVPL_BRAND_PRINT_CSS } from './gvplPrintBrand';
import { parseSalesLines, type SalesLineItem } from './salesHelpers';
import { parseSalesOrderMeta, stripSalesOrderMeta } from './salesFeasibilityEngine';
import { generateQrSvg } from './qrSvg';

const NON_IBR_PHRASE_RE = /(?:\bNON[\s-]*IBR\b|\bNO[\s-]*IBR\b|\bWITHOUT[\s-]*IBR\b)/gi;
const POSITIVE_IBR_TOKEN_RE = /(?:\bIBR\b|\bFORM[\s-]*(?:III[\s-]*C|3[\s-]*C|3C)\b)/i;

export function hasNonIbrExclusion(raw?: string | null): boolean {
  const s = String(raw ?? '').trim();
  if (!s) return false;
  return /(?:\bNON[\s-]*IBR\b|\bNO[\s-]*IBR\b|\bWITHOUT[\s-]*IBR\b)/i.test(s);
}

export function hasPositiveIbrMarker(raw?: string | null): boolean {
  const s = String(raw ?? '').trim();
  if (!s) return false;
  const cleaned = s.replace(NON_IBR_PHRASE_RE, ' ');
  return POSITIVE_IBR_TOKEN_RE.test(cleaned);
}

export function findLinkedItemForIbr(
  itemId: string | undefined,
  itemName: string | undefined,
  items: ItemRecord[]
): ItemRecord | undefined {
  const cleanId = String(itemId ?? '').trim();
  const cleanName = String(itemName ?? '').trim().toLowerCase();
  if (cleanId) {
    const byId = items.find((i) => i.id === cleanId);
    if (byId) return byId;
  }
  if (cleanName) {
    return items.find((i) => String(i.itemName ?? '').trim().toLowerCase() === cleanName);
  }
  return undefined;
}

export function isItemRecordIbr(item: ItemRecord | null | undefined): boolean {
  if (!item) return false;
  if (hasNonIbrExclusion(item.itemName) && !hasPositiveIbrMarker(item.itemName)) {
    return false;
  }
  const combined = [
    item.itemName,
    item.itemCode,
    item.category,
    item.groupName,
    item.materialGrade,
    item.remark,
    item.bomSummary,
  ]
    .filter(Boolean)
    .join(' ');
  return hasPositiveIbrMarker(combined);
}

export function isSalesOrderHeaderIbr(so: SalesDocRecord | null | undefined): boolean {
  if (!so) return false;
  const meta = parseSalesOrderMeta(so.termsAndConditions);
  if (meta.specialRequirements.some((req) => hasPositiveIbrMarker(req))) return true;
  if (hasPositiveIbrMarker(meta.customSpecNote)) return true;
  if (hasPositiveIbrMarker(so.remark)) return true;
  const cleanTerms = stripSalesOrderMeta(so.termsAndConditions);
  return hasPositiveIbrMarker(cleanTerms);
}

function isLineExplicitlyNonIbr(line: Pick<SalesLineItem, 'itemName' | 'remark'>): boolean {
  const itemNeg = hasNonIbrExclusion(line.itemName) && !hasPositiveIbrMarker(line.itemName);
  const remNeg = hasNonIbrExclusion(line.remark) && !hasPositiveIbrMarker(line.remark);
  return itemNeg || remNeg;
}

function hasLineOrItemMasterIbr(line: SalesLineItem, items: ItemRecord[]): boolean {
  if (isLineExplicitlyNonIbr(line)) return false;
  const lineText = [line.itemName, line.remark, line.materialGrade, line.partDrgNo].filter(Boolean).join(' ');
  if (hasPositiveIbrMarker(lineText)) return true;
  const linked = findLinkedItemForIbr(line.itemId, line.itemName, items);
  return isItemRecordIbr(linked);
}

export function evaluateSalesOrderLineIbr(
  so: SalesDocRecord | null | undefined,
  line: SalesLineItem,
  allLines: SalesLineItem[],
  items: ItemRecord[] = []
): boolean {
  if (isLineExplicitlyNonIbr(line)) return false;
  if (hasLineOrItemMasterIbr(line, items)) return true;
  const anyLineExplicitlyTagged = allLines.some(
    (ln) => hasLineOrItemMasterIbr(ln, items) || isLineExplicitlyNonIbr(ln)
  );
  if (anyLineExplicitlyTagged) return false;
  return isSalesOrderHeaderIbr(so);
}

export function isPrcIbr(
  prc: PrcRecord,
  items: ItemRecord[] = [],
  salesDocs: SalesDocRecord[] = [],
  ibrLogs: IbrLogRecord[] = []
): boolean {
  const prcNoLower = String(prc.prcNo ?? '').trim().toLowerCase();
  const soNoLower = String(prc.soNo ?? '').trim().toLowerCase();
  if (
    ibrLogs.some(
      (l) =>
        (prcNoLower && String(l.prcNo ?? '').trim().toLowerCase() === prcNoLower) ||
        (soNoLower && String(l.orderNo ?? '').trim().toLowerCase() === soNoLower)
    )
  ) {
    return true;
  }
  if (hasNonIbrExclusion(prc.productName) && !hasPositiveIbrMarker(prc.productName)) {
    return false;
  }
  if (hasPositiveIbrMarker([prc.productName, prc.remark, prc.instruction].filter(Boolean).join(' '))) {
    return true;
  }
  const linkedItem = findLinkedItemForIbr(undefined, prc.productName, items);
  if (isItemRecordIbr(linkedItem)) return true;
  if (soNoLower) {
    const so = salesDocs.find(
      (s) => s.docType === 'SALES_ORDER' && String(s.docNo ?? '').trim().toLowerCase() === soNoLower
    );
    if (so) {
      const lines = parseSalesLines(so.itemsJson);
      const prodLower = String(prc.productName ?? '').trim().toLowerCase();
      const matchedLine = lines.find((ln) => String(ln.itemName ?? '').trim().toLowerCase() === prodLower);
      if (matchedLine) {
        return evaluateSalesOrderLineIbr(so, matchedLine, lines, items);
      }
      return lines.some((ln) => evaluateSalesOrderLineIbr(so, ln, lines, items));
    }
  }
  return false;
}

export function isStoreOrQcIbr(
  itemName?: string | null,
  remark?: string | null,
  items: ItemRecord[] = [],
  refText?: string | null
): boolean {
  if (hasNonIbrExclusion(itemName) && !hasPositiveIbrMarker(itemName)) return false;
  if (hasNonIbrExclusion(remark) && !hasPositiveIbrMarker(remark)) return false;
  if (hasPositiveIbrMarker([itemName, remark, refText].filter(Boolean).join(' '))) return true;
  const linkedItem = findLinkedItemForIbr(undefined, itemName || undefined, items);
  return isItemRecordIbr(linkedItem);
}

export function isDispatchChallanIbr(
  challan: Partial<DispatchRecord> | null | undefined,
  items: ItemRecord[] = [],
  salesDocs: SalesDocRecord[] = [],
  ibrLogs: IbrLogRecord[] = []
): boolean {
  if (!challan) return false;
  const soNoLower = String(challan.soNo ?? '').trim().toLowerCase();
  const custLower = String(challan.customerName ?? '').trim().toLowerCase();
  const hasLinkedLog = ibrLogs.some((l) => {
    const logOrder = String(l.orderNo ?? '').trim().toLowerCase();
    const logClient = String(l.clientName ?? '').trim().toLowerCase();
    if (soNoLower) return Boolean(logOrder && logOrder === soNoLower);
    return Boolean(custLower && logClient && logClient === custLower);
  });
  if (hasLinkedLog) return true;

  if (hasPositiveIbrMarker([challan.productName, challan.remark].filter(Boolean).join(' '))) {
    return true;
  }
  const dcLines = parseSalesLines(challan.itemsJson);
  if (dcLines.some((ln) => hasLineOrItemMasterIbr(ln, items))) {
    return true;
  }
  if (soNoLower) {
    const so = salesDocs.find(
      (s) => s.docType === 'SALES_ORDER' && String(s.docNo ?? '').trim().toLowerCase() === soNoLower
    );
    if (so) {
      const soLines = parseSalesLines(so.itemsJson);
      if (dcLines.length > 0) {
        return dcLines.some((dcl) => {
          const dclName = String(dcl.itemName ?? '').trim().toLowerCase();
          const matched = soLines.find((sl) => String(sl.itemName ?? '').trim().toLowerCase() === dclName);
          return matched ? evaluateSalesOrderLineIbr(so, matched, soLines, items) : false;
        });
      }
      return soLines.some((sl) => evaluateSalesOrderLineIbr(so, sl, soLines, items));
    }
  }
  return false;
}

export const IBR_SIZE_LADDER = [15, 20, 25, 40, 50, 65, 80, 100, 150, 200, 250, 300, 350, 400] as const;

export const IBR_MATERIAL_SPECS = [
  'ASTM A105',
  'ASTM A350 LF2',
  'ASTM A182 F304',
  'ASTM A182 F316',
  'ASTM A182 F11',
  'ASTM A182 F22',
  'ASTM A182 F51',
] as const;

export function parseIbrRemarks(raw?: string): IbrRemarkItem[] {
  if (!raw?.trim()) return [];
  try {
    const arr = JSON.parse(raw) as unknown[];
    if (!Array.isArray(arr)) return [];
    return arr
      .map((x) => {
        const obj = x as Record<string, unknown>;
        return {
          text: String(obj.text || '').trim(),
          by: String(obj.by || 'GVPL User').trim(),
          date: String(obj.date || '').trim(),
        };
      })
      .filter((r) => r.text.length > 0);
  } catch {
    return [];
  }
}

export function serializeIbrRemarks(items: IbrRemarkItem[]): string {
  return JSON.stringify(items).slice(0, 15900);
}

export function parseIbrDocs(raw?: string): string[] {
  if (!raw?.trim()) return [];
  try {
    const arr = JSON.parse(raw) as unknown[];
    if (!Array.isArray(arr)) return [];
    return arr.map((x) => String(x || '').trim()).filter(Boolean);
  } catch {
    return [];
  }
}

export function serializeIbrDocs(docs: string[]): string {
  return JSON.stringify(docs.filter(Boolean)).slice(0, 155000);
}

export function parseIbrFlexDate(raw?: string | null): Date | null {
  const s = (raw || '').trim();
  if (!s) return null;
  if (/^\d{4}-\d{2}-\d{2}/.test(s)) {
    const d = new Date(s.slice(0, 10) + 'T00:00:00');
    return Number.isNaN(d.getTime()) ? null : d;
  }
  const m = s.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (m) {
    const d = new Date(`${m[3]}-${m[2]}-${m[1]}T00:00:00`);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  return null;
}

export function todayIsoDate(): string {
  return new Date().toISOString().slice(0, 10);
}

export function daysSinceDate(raw?: string | null): number {
  const d = parseIbrFlexDate(raw);
  if (!d) return 0;
  return Math.max(0, Math.floor((Date.now() - d.getTime()) / (1000 * 60 * 60 * 24)));
}

export function availableMtcQty(mtc: Pick<IbrMtcRecord, 'qty' | 'used'>): number {
  return Math.max(0, Number(mtc.qty || 0) - Number(mtc.used || 0));
}

export function canEditIbrMtc(
  mtc: IbrMtcRecord,
  logs: IbrLogRecord[],
  isAdminOrManager: boolean
): { allowed: boolean; reason?: string } {
  if (!isAdminOrManager) {
    return { allowed: false, reason: 'Only Quality / Workspace Admin or Manager can edit IBR MTCs.' };
  }
  const hasLogs = Number(mtc.used || 0) > 0 || logs.some((l) => l.mtcId === mtc.id);
  if (hasLogs) {
    return { allowed: false, reason: 'Locked: MTC already has consumption logs.' };
  }
  if ((mtc.custodyLocation || 'OFFICE').trim().toUpperCase() !== 'OFFICE') {
    return {
      allowed: false,
      reason: `Locked: Physical MTC currently dispatched at ${mtc.custodyLocation}. Return to OFFICE first.`,
    };
  }
  return { allowed: true };
}

export function canDeleteIbrMtc(
  mtc: IbrMtcRecord,
  logs: IbrLogRecord[],
  moves: IbrMoveRecord[]
): { allowed: boolean; reason?: string } {
  if (logs.some((l) => l.mtcId === mtc.id)) {
    return { allowed: false, reason: 'Cannot delete: MTC has active consumption logs. Delete logs first to restore balance.' };
  }
  if (moves.some((m) => m.mtcId === mtc.id && !m.returned)) {
    return { allowed: false, reason: `Cannot delete: Physical MTC is currently held by ${mtc.custodyLocation}.` };
  }
  return { allowed: true };
}

export function validateIbrRelease(
  mtc: IbrMtcRecord,
  clientName: string,
  qtyToRelease: number
): { ok: boolean; error?: string; assignedStatus?: IbrLogStatus } {
  const cleanClient = clientName.trim();
  if (!cleanClient) return { ok: false, error: 'Client Name is required.' };
  if (!(qtyToRelease > 0)) return { ok: false, error: 'Release quantity must be greater than zero.' };

  const lock = (mtc.clientLock || '').trim();
  if (lock && lock.toLowerCase() !== cleanClient.toLowerCase()) {
    return { ok: false, error: `MTC ${mtc.no} is reserved for "${lock}" only.` };
  }

  const avail = availableMtcQty(mtc);
  if (qtyToRelease > avail) {
    return { ok: false, error: `Insufficient balance on ${mtc.no}. Available: ${avail} sets.` };
  }

  const assignedStatus = determineIbrReleaseStatus(cleanClient, mtc.custodyLocation);
  return { ok: true, assignedStatus };
}

export function determineIbrReleaseStatus(clientName: string, custodyLocation: string): IbrLogStatus {
  const clientLower = clientName.trim().toLowerCase();
  const locLower = (custodyLocation || 'OFFICE').trim().toLowerCase();
  if (clientLower.includes('ghanshyam valves')) {
    return 'INSPECTION PENDING';
  }
  if (locLower !== 'office' && locLower === clientLower) {
    return 'MTC ALREADY THERE';
  }
  return 'MTC SEND PENDING';
}

export interface ParsedIbrSpec {
  nominalSizeMm: number;
  calculatedForgingMm: number;
  materialKey: string;
  stepShift: number;
  isFullBore: boolean;
  ratingTag: string;
}

export function parseIbrOrderSpec(description: string): ParsedIbrSpec {
  const upper = (description || '').toUpperCase();
  const sizeMatch = upper.match(/(\d+)\s*MM/);
  const nominalSizeMm = sizeMatch ? parseInt(sizeMatch[1], 10) : 0;

  let matMatch = upper.match(/(A105|A-105|LF2|F304|F316|F11|F22|F51|SS304|SS316|CF8M|CF8)/);
  let materialKey = matMatch ? matMatch[1].replace('-', '') : '';
  if (materialKey === 'SS304') materialKey = 'F304';
  if (materialKey === 'SS316') materialKey = 'F316';

  const isFullBore = upper.includes('FB') || upper.includes('FULL BORE');
  let stepShift = 0;
  if (isFullBore) stepShift += 1;
  let ratingTag = '800#';
  if (upper.includes('1500#')) {
    stepShift += 1;
    ratingTag = '1500#';
  } else if (upper.includes('2500#')) {
    stepShift += 2;
    ratingTag = '2500#';
  }

  let calculatedForgingMm = nominalSizeMm;
  if (nominalSizeMm > 0) {
    const idx = IBR_SIZE_LADDER.indexOf(nominalSizeMm as (typeof IBR_SIZE_LADDER)[number]);
    if (idx !== -1 && idx + stepShift < IBR_SIZE_LADDER.length) {
      calculatedForgingMm = IBR_SIZE_LADDER[idx + stepShift];
    }
  }

  return {
    nominalSizeMm,
    calculatedForgingMm,
    materialKey,
    stepShift,
    isFullBore,
    ratingTag,
  };
}

export interface IbrMatchCandidate {
  mtc: IbrMtcRecord;
  available: number;
  ownershipLabel: string;
  custodyLabel: string;
  sameCustodyAsClient: boolean;
}

export interface IbrOrderMatchSummary {
  spec: ParsedIbrSpec;
  candidates: IbrMatchCandidate[];
  totalAvailable: number;
  statusLabel: 'Available in Stock' | 'Partial Stock' | 'Stock Not Available';
  statusTone: 'SUCCESS' | 'WARNING' | 'DANGER';
  primaryMtcNo: string;
  primaryOwnerLabel: string;
  primaryCustodyLabel: string;
}

export function matchIbrForOrderLine(
  description: string,
  clientName: string,
  pendingQty: number,
  mtcs: IbrMtcRecord[],
  specificClientOverride?: string
): IbrOrderMatchSummary {
  const spec = parseIbrOrderSpec(description);
  const filterClient = (specificClientOverride || clientName || '').trim().toLowerCase();

  const matching = mtcs
    .filter((m) => {
      const avail = availableMtcQty(m);
      if (avail <= 0) return false;

      const lock = (m.clientLock || '').trim().toLowerCase();
      if (lock && filterClient && lock !== filterClient) return false;

      if (spec.materialKey) {
        const mMat = (m.material || '').toUpperCase().replace(/[-\s]/g, '');
        if (!mMat.includes(spec.materialKey)) return false;
      }

      if (spec.calculatedForgingMm > 0) {
        const dUpper = (m.description || '').toUpperCase();
        const s1 = `${spec.calculatedForgingMm}MM`;
        const s2 = `${spec.calculatedForgingMm} MM`;
        if (!dUpper.includes(s1) && !dUpper.includes(s2)) return false;
      } else {
        return false;
      }
      return true;
    })
    .sort((a, b) => {
      // Prioritize MTC locked to this client, then already in client custody, then largest balance
      const aLock = (a.clientLock || '').trim().toLowerCase() === filterClient ? 1 : 0;
      const bLock = (b.clientLock || '').trim().toLowerCase() === filterClient ? 1 : 0;
      if (aLock !== bLock) return bLock - aLock;
      const aCust = (a.custodyLocation || '').trim().toLowerCase() === filterClient ? 1 : 0;
      const bCust = (b.custodyLocation || '').trim().toLowerCase() === filterClient ? 1 : 0;
      if (aCust !== bCust) return bCust - aCust;
      return availableMtcQty(b) - availableMtcQty(a);
    });

  const candidates: IbrMatchCandidate[] = matching.map((m) => {
    const lock = (m.clientLock || '').trim();
    const cust = (m.custodyLocation || 'OFFICE').trim();
    return {
      mtc: m,
      available: availableMtcQty(m),
      ownershipLabel: lock ? `Reserved: ${lock}` : 'Open (Any Client)',
      custodyLabel: cust.toUpperCase() === 'OFFICE' ? 'At OFFICE' : `With ${cust}`,
      sameCustodyAsClient: Boolean(filterClient && cust.toLowerCase() === filterClient),
    };
  });

  const totalAvailable = candidates.reduce((s, c) => s + c.available, 0);
  let statusLabel: IbrOrderMatchSummary['statusLabel'] = 'Stock Not Available';
  let statusTone: IbrOrderMatchSummary['statusTone'] = 'DANGER';
  if (totalAvailable >= Math.max(1, pendingQty)) {
    statusLabel = 'Available in Stock';
    statusTone = 'SUCCESS';
  } else if (totalAvailable > 0) {
    statusLabel = 'Partial Stock';
    statusTone = 'WARNING';
  }

  return {
    spec,
    candidates,
    totalAvailable,
    statusLabel,
    statusTone,
    primaryMtcNo: candidates[0]?.mtc.no || '-',
    primaryOwnerLabel: candidates[0]?.ownershipLabel || 'No Match',
    primaryCustodyLabel: candidates[0]?.custodyLabel || '-',
  };
}

export interface UnifiedIbrOrderRow {
  rowKey: string;
  source: 'LIVE_ERP_SO' | 'MANUAL_IBR';
  docId: string;
  orderNo: string;
  srNo: string;
  orderDate: string;
  poNo: string;
  poDate: string;
  clientName: string;
  description: string;
  qty: number;
  pending: number;
  specificClient: string;
  status: 'Open' | 'Fulfilled';
  manualRecord?: IbrOrderRecord;
  salesRecord?: SalesDocRecord;
}

export function buildUnifiedIbrOrders(
  manualOrders: IbrOrderRecord[],
  salesDocs: SalesDocRecord[],
  logs: IbrLogRecord[],
  items: ItemRecord[] = []
): UnifiedIbrOrderRow[] {
  const rows: UnifiedIbrOrderRow[] = [];

  manualOrders.forEach((o) => {
    rows.push({
      rowKey: `MAN_${o.id}`,
      source: 'MANUAL_IBR',
      docId: o.id,
      orderNo: o.orderNo,
      srNo: o.srNo || '-',
      orderDate: o.orderDate,
      poNo: o.poNo || '-',
      poDate: o.poDate || '',
      clientName: o.clientName,
      description: o.description,
      qty: Number(o.qty || 0),
      pending: Number(o.pending || 0),
      specificClient: o.specificClient || '',
      status: Number(o.pending || 0) <= 0 || o.status === 'Fulfilled' ? 'Fulfilled' : 'Open',
      manualRecord: o,
    });
  });

  salesDocs
    .filter((s) => s.docType === 'SALES_ORDER' && s.status !== 'CANCELLED' && s.status !== 'SHORT_CLOSED')
    .forEach((so) => {
      const lines = parseSalesLines(so.itemsJson);
      lines.forEach((line, idx) => {
        if (!evaluateSalesOrderLineIbr(so, line, lines, items)) return;

        const soDocNo = String(so.docNo || '').trim().toLowerCase();
        const soCust = String(so.customerName || '').trim().toLowerCase();
        const consumedForLine = !soDocNo || !soCust
          ? 0
          : logs
              .filter(
                (l) =>
                  Boolean(String(l.orderNo || '').trim()) &&
                  l.orderNo.trim().toLowerCase() === soDocNo &&
                  Boolean(String(l.clientName || '').trim()) &&
                  l.clientName.trim().toLowerCase() === soCust &&
                  (!l.srNo || l.srNo === `LINE-${idx + 1}` || lines.length === 1)
              )
              .reduce((sum, l) => sum + Number(l.qty || 0), 0);

        const orderQty = Number(line.qty || 0);
        const pending = Math.max(0, orderQty - consumedForLine);
        rows.push({
          rowKey: `SO_${so.id}_${idx}`,
          source: 'LIVE_ERP_SO',
          docId: so.id,
          orderNo: so.docNo,
          srNo: `LINE-${idx + 1}`,
          orderDate: so.docDate,
          poNo: so.refNo || '-',
          poDate: so.refDate || '',
          clientName: so.customerName,
          description: line.itemName,
          qty: orderQty,
          pending,
          specificClient: '',
          status: pending <= 0 || so.status === 'COMPLETED' ? 'Fulfilled' : 'Open',
          salesRecord: so,
        });
      });
    });

  return rows.sort((a, b) => {
    if (a.status !== b.status) return a.status === 'Open' ? -1 : 1;
    return (b.orderDate || '').localeCompare(a.orderDate || '');
  });
}

export interface IbrDashboardAnalytics {
  inStockBalance: number;
  totalConsumption: number;
  mtcPendingSendCount: number;
  inspectionPendingCount: number;
  totalVaultCount: number;
  dailyBurnRate: number;
  weeklyProjection: number;
  estRestockDays: number | null;
  stockVelocity: 'High' | 'Moderate';
  criticalLowStockMtcs: IbrMtcRecord[];
  oldestRecordDays: number;
  materialBreakdown: Array<{ material: string; balance: number }>;
  topClients: Array<{ client: string; qty: number }>;
  activeDispatches: IbrMoveRecord[];
  pinnedMtcs: IbrMtcRecord[];
  pendingSendLogs: IbrLogRecord[];
}

export function computeIbrDashboardAnalytics(
  mtcs: IbrMtcRecord[],
  logs: IbrLogRecord[],
  moves: IbrMoveRecord[],
  lowStockThreshold = 5
): IbrDashboardAnalytics {
  const inStockBalance = mtcs.reduce((sum, m) => sum + availableMtcQty(m), 0);
  const totalConsumption = mtcs.reduce((sum, m) => sum + Number(m.used || 0), 0);
  const pendingSendLogs = logs.filter(
    (l) => l.status === 'MTC SEND PENDING' || l.status === 'MTC SENT'
  );
  const inspectionPendingCount = logs.filter((l) => l.status === 'INSPECTION PENDING').length;

  const cutoffMs = Date.now() - 30 * 24 * 60 * 60 * 1000;
  const used30d = logs
    .filter((l) => {
      const d = parseIbrFlexDate(l.logDate);
      return d && d.getTime() >= cutoffMs;
    })
    .reduce((sum, l) => sum + Number(l.qty || 0), 0);

  const dailyBurnRate = used30d / 30;
  const weeklyProjection = dailyBurnRate * 7;
  const estRestockDays = dailyBurnRate > 0 ? Math.floor(inStockBalance / dailyBurnRate) : null;
  const stockVelocity = dailyBurnRate > 5 ? 'High' : 'Moderate';

  const criticalLowStockMtcs = mtcs.filter((m) => {
    const avail = availableMtcQty(m);
    return avail > 0 && avail < lowStockThreshold;
  });

  const oldestRecordDays = mtcs.reduce((maxD, m) => Math.max(maxD, daysSinceDate(m.certDate)), 0);

  const matMap = new Map<string, number>();
  mtcs.forEach((m) => {
    const k = (m.material || 'Other').trim();
    matMap.set(k, (matMap.get(k) || 0) + availableMtcQty(m));
  });
  const materialBreakdown = Array.from(matMap.entries())
    .map(([material, balance]) => ({ material, balance }))
    .filter((x) => x.balance > 0)
    .sort((a, b) => b.balance - a.balance);

  const cliMap = new Map<string, number>();
  logs.forEach((l) => {
    const c = (l.clientName || 'Unknown').trim();
    cliMap.set(c, (cliMap.get(c) || 0) + Number(l.qty || 0));
  });
  const topClients = Array.from(cliMap.entries())
    .map(([client, qty]) => ({ client, qty }))
    .sort((a, b) => b.qty - a.qty)
    .slice(0, 5);

  const activeDispatches = moves.filter((m) => !m.returned);
  const pinnedMtcs = mtcs.filter((m) => m.pinned);

  return {
    inStockBalance,
    totalConsumption,
    mtcPendingSendCount: pendingSendLogs.length,
    inspectionPendingCount,
    totalVaultCount: mtcs.length,
    dailyBurnRate,
    weeklyProjection,
    estRestockDays,
    stockVelocity,
    criticalLowStockMtcs,
    oldestRecordDays,
    materialBreakdown,
    topClients,
    activeDispatches,
    pinnedMtcs,
    pendingSendLogs,
  };
}

function esc(v: unknown): string {
  return String(v ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function buildIbrConsumptionSlipHtml(
  company: CompanyInfo | null,
  log: IbrLogRecord,
  mtc?: IbrMtcRecord
): string {
  const qrPayload = `GVPL ERP | MTC: ${log.mtcNo} | HEAT: ${mtc?.heatNo || '-'} | CLIENT: ${log.clientName} | AUTH: IBR`;
  const qrSvg = generateQrSvg(qrPayload, 110);
  const qcVerifiedBlock =
    log.status === 'INSPECTION OK' || log.insNo
      ? `<div class="box" style="margin-top:10px;background:#ecfdf5;border:1px solid #10b981;padding:8px;border-radius:4px;">
          <b>INTERNAL QC INSPECTION VERIFIED:</b> Report No: <code>${esc(log.insNo || '-')}</code> | Inspection Date: ${esc(log.insDate || '-')}
         </div>`
      : '';

  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>IBR Consumption Slip - ${esc(log.mtcNo)}</title>
  <style>
    body{font-family:Arial,sans-serif;color:#0f172a;margin:18px;position:relative;}
    ${GVPL_BRAND_PRINT_CSS}
    table{width:100%;border-collapse:collapse;margin-top:10px;font-size:12px;}
    th,td{border:1px solid #cbd5e1;padding:6px 8px;text-align:left;}
    th{background:#f1f5f9;width:24%;}
    h2{margin:10px 0 4px;font-size:16px;text-transform:uppercase;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
  </style></head><body>
  ${gvplWatermarkHtml()}
  <div class="gvpl-content-above">
    ${gvplLetterheadHtml()}
    <div style="display:flex;justify-content:space-between;align-items:flex-start;margin-top:10px;">
      <div>
        <h2>IBR Material Consumption &amp; QC Slip</h2>
        <div style="font-size:12px;color:#475569;">Issued by ${esc(company?.companyName || 'Ghanshyam Valves Pvt. Ltd.')}</div>
      </div>
      <div>${qrSvg}</div>
    </div>
    <table>
      <tr><th>MTC No.</th><td><b>${esc(log.mtcNo)}</b></td><th>Heat No.</th><td><b>${esc(mtc?.heatNo || '-')}</b></td></tr>
      <tr><th>Material Spec</th><td>${esc(mtc?.material || '-')}</td><th>Item Desc</th><td>${esc(mtc?.description || '-')}</td></tr>
      <tr><th>Client / Project</th><td><b>${esc(log.clientName)}</b></td><th>Consumption Date</th><td>${esc(log.logDate)}</td></tr>
      <tr><th>Order / PO No.</th><td>${esc(log.orderNo || '-')}</td><th>SR No.</th><td>${esc(log.srNo || '-')}</td></tr>
      <tr><th>Qty Consumed</th><td><b>${esc(log.qty)} Sets</b></td><th>Status</th><td><b>${esc(log.status)}</b></td></tr>
      ${log.sentDate ? `<tr><th>MTC Sent Date</th><td colspan="3">${esc(log.sentDate)}</td></tr>` : ''}
    </table>
    ${qcVerifiedBlock}
    <div style="display:flex;justify-content:space-between;margin-top:36px;font-size:11px;">
      <div style="border-top:1px solid #475569;padding-top:4px;width:160px;text-align:center;">Store / Issue Clerk</div>
      <div style="border-top:1px solid #475569;padding-top:4px;width:160px;text-align:center;">IBR QC Engineer</div>
    </div>
  </div></body></html>`;
}

export function buildIbrGatePassHtml(company: CompanyInfo | null, move: IbrMoveRecord, mtc?: IbrMtcRecord): string {
  const qrSvg = generateQrSvg(`GVPL IBR PASS | MTC: ${move.mtcNo} | CLIENT: ${move.clientName} | REC: ${move.recNo}`, 110);
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>IBR MTC Custody Gate Pass</title>
  <style>
    body{font-family:Arial,sans-serif;color:#0f172a;margin:18px;position:relative;}
    ${GVPL_BRAND_PRINT_CSS}
    table{width:100%;border-collapse:collapse;margin-top:10px;font-size:12px;}
    th,td{border:1px solid #cbd5e1;padding:6px 8px;text-align:left;}
    th{background:#f1f5f9;width:24%;}
    h2{margin:10px 0 4px;font-size:16px;text-transform:uppercase;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
  </style></head><body>
  ${gvplWatermarkHtml()}
  <div class="gvpl-content-above">
    ${gvplLetterheadHtml()}
    <div style="display:flex;justify-content:space-between;align-items:flex-start;margin-top:10px;">
      <div>
        <h2>Returnable Physical IBR MTC Custody Gate Pass</h2>
        <div style="font-size:12px;color:#475569;">${esc(company?.companyName || 'Ghanshyam Valves Pvt. Ltd.')} • Record No: <b>${esc(move.recNo || move.id)}</b></div>
      </div>
      <div>${qrSvg}</div>
    </div>
    <table>
      <tr><th>Original IBR MTC No.</th><td><b>${esc(move.mtcNo)}</b></td><th>Heat No.</th><td>${esc(mtc?.heatNo || '-')}</td></tr>
      <tr><th>Material &amp; Spec</th><td>${esc(mtc?.material || '-')} — ${esc(mtc?.description || '-')}</td><th>Dispatch Date</th><td><b>${esc(move.dispatchDate)}</b></td></tr>
      <tr><th>Custodian / Client</th><td><b>${esc(move.clientName)}</b></td><th>Invoice No.</th><td>${esc(move.invoiceNo || '-')}</td></tr>
      <tr><th>Customer PO No.</th><td>${esc(move.poNo || '-')}</td><th>PO Date</th><td>${esc(move.poDate || '-')}</td></tr>
      <tr><th>Return Status</th><td colspan="3"><b>${move.returned ? `RETURNED TO OFFICE ON ${esc(move.returnDate)}` : 'WITH EXTERNAL CLIENT (RETURNABLE ORIGINAL CERTIFICATE)'}</b></td></tr>
    </table>
    <div style="display:flex;justify-content:space-between;margin-top:36px;font-size:11px;">
      <div style="border-top:1px solid #475569;padding-top:4px;width:160px;text-align:center;">Authorized Dispatch Sign</div>
      <div style="border-top:1px solid #475569;padding-top:4px;width:160px;text-align:center;">Receiver / TPI Sign</div>
    </div>
  </div></body></html>`;
}

export function buildIbrTraceabilityReportHtml(
  company: CompanyInfo | null,
  mtc: IbrMtcRecord,
  logs: IbrLogRecord[],
  moves: IbrMoveRecord[]
): string {
  const mLogs = logs.filter((l) => l.mtcId === mtc.id);
  const mMoves = moves.filter((m) => m.mtcId === mtc.id);
  const qrSvg = generateQrSvg(`GVPL ERP | MTC: ${mtc.no} | HEAT: ${mtc.heatNo} | AUTH: IBR`, 115);

  let running = Number(mtc.qty || 0);
  const ledgerRows = mLogs
    .slice()
    .sort((a, b) => (a.logDate || '').localeCompare(b.logDate || ''))
    .map((l) => {
      running = Math.max(0, running - Number(l.qty || 0));
      return `<tr>
        <td>${esc(l.logDate)}</td>
        <td>${esc(l.clientName)}</td>
        <td>${esc(l.orderNo || '-')} / ${esc(l.srNo || '-')}</td>
        <td style="text-align:right;font-weight:bold;">-${esc(l.qty)}</td>
        <td style="text-align:right;">${esc(running)}</td>
        <td>${esc(l.status)} ${l.insNo ? `(${esc(l.insNo)})` : ''}</td>
      </tr>`;
    })
    .join('');

  const moveRows = mMoves
    .map(
      (m) => `<tr>
      <td>${esc(m.dispatchDate)}</td>
      <td>${esc(m.recNo || '-')}</td>
      <td>${esc(m.clientName)}</td>
      <td>${esc(m.invoiceNo || '-')} / PO: ${esc(m.poNo || '-')}</td>
      <td>${m.returned ? `Returned (${esc(m.returnDate)})` : 'Out With Client'}</td>
    </tr>`
    )
    .join('');

  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>IBR Traceability - ${esc(mtc.no)}</title>
  <style>
    body{font-family:Arial,sans-serif;color:#0f172a;margin:18px;position:relative;}
    ${GVPL_BRAND_PRINT_CSS}
    table{width:100%;border-collapse:collapse;margin-top:8px;font-size:11.5px;}
    th,td{border:1px solid #cbd5e1;padding:5px 7px;text-align:left;}
    th{background:#f1f5f9;}
    h2{margin:10px 0 4px;font-size:15px;text-transform:uppercase;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
    h3{margin:14px 0 4px;font-size:13px;color:#1e3a8a;}
  </style></head><body>
  ${gvplWatermarkHtml()}
  <div class="gvpl-content-above">
    ${gvplLetterheadHtml()}
    <div style="display:flex;justify-content:space-between;align-items:flex-start;margin-top:10px;">
      <div>
        <h2>IBR MTC End-to-End Traceability Certificate</h2>
        <div style="font-size:12px;color:#475569;">${esc(company?.companyName || 'Ghanshyam Valves Pvt. Ltd.')}</div>
      </div>
      <div>${qrSvg}</div>
    </div>
    <table>
      <tr><th>MTC Serial No.</th><td><b>${esc(mtc.no)}</b></td><th>Cert Date</th><td>${esc(mtc.certDate)}</td></tr>
      <tr><th>Heat / Melt No.</th><td><b>${esc(mtc.heatNo || '-')}</b></td><th>Material Spec</th><td>${esc(mtc.material)}</td></tr>
      <tr><th>Description</th><td>${esc(mtc.description)}</td><th>Purchase Invoice</th><td>${esc(mtc.invoiceNo || '-')}</td></tr>
      <tr><th>Inward / Used / Balance</th><td><b>${esc(mtc.qty)} / ${esc(mtc.used)} / ${esc(availableMtcQty(mtc))} Sets</b></td><th>Custody &amp; Lock</th><td>Custody: <b>${esc(mtc.custodyLocation)}</b> ${mtc.clientLock ? `| Locked to: <b>${esc(mtc.clientLock)}</b>` : '| Open'}</td></tr>
    </table>
    <h3>Consumption &amp; QC Running Ledger (${mLogs.length})</h3>
    <table>
      <thead><tr><th>Date</th><th>Client</th><th>Order / SR</th><th style="text-align:right;">Qty</th><th style="text-align:right;">Bal</th><th>QC / MTC Status</th></tr></thead>
      <tbody>${ledgerRows || '<tr><td colspan="6" style="text-align:center;">No consumption logged yet.</td></tr>'}</tbody>
    </table>
    <h3>Physical Document Custody Moves (${mMoves.length})</h3>
    <table>
      <thead><tr><th>Dispatch Date</th><th>Rec No.</th><th>Client</th><th>Invoice / PO</th><th>Status</th></tr></thead>
      <tbody>${moveRows || '<tr><td colspan="5" style="text-align:center;">Original certificate stayed at OFFICE.</td></tr>'}</tbody>
    </table>
  </div></body></html>`;
}
