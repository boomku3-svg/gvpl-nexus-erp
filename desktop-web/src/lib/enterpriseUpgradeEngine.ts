import type {
  BomDefinitionRecord,
  FinanceVoucherRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
  ValveSerialRecord,
} from '../types/erp';
import { parseStoreLineItems } from '../data/storeCatalog';

// ---------------------------------------------------------------------------
// 1. BACKWARD-COMPATIBLE METADATA CODECS (STRICT FIRESTORE CHAR BUDGETS)
// ---------------------------------------------------------------------------

export type WarehouseBucket =
  | 'RAW'
  | 'QUARANTINE'
  | 'WIP'
  | 'SUBCONTRACT_VENDOR'
  | 'SFG'
  | 'FG'
  | 'REJECTION'
  | 'DISPATCHED';

export const WAREHOUSE_BUCKETS: ReadonlyArray<{ id: WarehouseBucket; label: string; shortLabel: string }> = [
  { id: 'RAW', label: 'RAW (Approved Raw Store)', shortLabel: 'RAW' },
  { id: 'QUARANTINE', label: 'QUARANTINE (IQC Hold)', shortLabel: 'QUARANTINE' },
  { id: 'WIP', label: 'WIP (Shop-Floor Machining)', shortLabel: 'WIP' },
  { id: 'SUBCONTRACT_VENDOR', label: 'SUBCONTRACT VENDOR (Job-Work)', shortLabel: 'SUBCON' },
  { id: 'SFG', label: 'SFG (Semi-Finished Store)', shortLabel: 'SFG' },
  { id: 'FG', label: 'FG (Finished Packed Valves)', shortLabel: 'FG' },
  { id: 'REJECTION', label: 'REJECTION / SCRAP (RTV & Rej)', shortLabel: 'REJECT' },
];

export type ApprovalState = 'DRAFT' | 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED' | 'RELEASED' | 'COMPLETED';
export type OperatorMode = 'MAKER' | 'APPROVER';

export interface ItemPolicyMeta {
  procurementType: 'MANUFACTURE' | 'PURCHASE';
  trackingRule: 'NONE' | 'LOT_HEAT' | 'SERIALIZED';
  qcPolicy: 'QC_REQUIRED' | 'SELF_CERTIFIED';
  defaultSourceWarehouse: WarehouseBucket;
  lotPrefixRule: string;
  leadTimeDays: number;
}

export const DEFAULT_ITEM_POLICY: ItemPolicyMeta = {
  procurementType: 'PURCHASE',
  trackingRule: 'LOT_HEAT',
  qcPolicy: 'QC_REQUIRED',
  defaultSourceWarehouse: 'RAW',
  lotPrefixRule: 'LOT',
  leadTimeDays: 7,
};

export interface SalesGovernanceMeta {
  subVoucherType: 'DOMESTIC' | 'EXPORT' | 'IBR_ORDER';
  incoterms: string;
  paymentTerms: string;
  shipVia: string;
  cpcCode: string;
  isIbrOrder: boolean;
  closeShortQty: number;
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
  rejectedReason: string;
  salesOrderRef: string;
  firmed?: boolean;
  held?: boolean;
  heldReason?: string;
  progressPaymentsSummary?: string;
  deallocatedAt?: string;
}

export const DEFAULT_SALES_GOV_META: SalesGovernanceMeta = {
  subVoucherType: 'DOMESTIC',
  incoterms: 'EXW',
  paymentTerms: '30 Days Net',
  shipVia: 'Road Transport',
  cpcCode: '',
  isIbrOrder: false,
  closeShortQty: 0,
  approvalState: 'APPROVED',
  approvedBy: '',
  approvedAt: '',
  rejectedReason: '',
  salesOrderRef: '',
  firmed: false,
  held: false,
  heldReason: '',
  progressPaymentsSummary: '',
  deallocatedAt: '',
};

export interface PurchaseGovernanceMeta {
  salesOrderRef: string;
  mrpRef: string;
  preDispatchMtcRequired: boolean;
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
  rejectedReason: string;
}

export const DEFAULT_PURCHASE_GOV_META: PurchaseGovernanceMeta = {
  salesOrderRef: '',
  mrpRef: '',
  preDispatchMtcRequired: true,
  approvalState: 'APPROVED',
  approvedBy: '',
  approvedAt: '',
  rejectedReason: '',
};

export interface StoreWarehouseMeta {
  warehouseBucket: WarehouseBucket;
  mrNo: string;
  mivNo: string;
  receiverType: 'WIP' | 'SUBCONTRACTOR' | 'STORE' | 'CUSTOMER' | '';
  salesOrderRef: string;
  mrpRef: string;
  scoNo: string;
  dcNo: string;
  grnScNo: string;
  testCertNo: string;
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
  rejectedReason: string;
  processedQty?: number;
  unprocessedQty?: number;
  declaredScrapQty?: number;
  cutSampleQty?: number;
  unprocessedStdQty?: number;
  transferToUnit?: string;
  transferAckBy?: string;
}

export const DEFAULT_STORE_WH_META: StoreWarehouseMeta = {
  warehouseBucket: 'RAW',
  mrNo: '',
  mivNo: '',
  receiverType: '',
  salesOrderRef: '',
  mrpRef: '',
  scoNo: '',
  dcNo: '',
  grnScNo: '',
  testCertNo: '',
  approvalState: 'APPROVED',
  approvedBy: '',
  approvedAt: '',
  rejectedReason: '',
};

export interface OutsourceScoMeta {
  scoNo: string;
  sacCode: string;
  conversionFactor: number;
  gstPercent: number;
  includeCost: boolean;
  salesOrderRef: string;
  mrpRef: string;
  dcNo: string;
  grnScNo: string;
  processedQty: number;
  unprocessedQty: number;
  declaredScrapQty: number;
  cutSampleQty: number;
  unprocessedStdQty?: number;
  approvalState: ApprovalState;
  lotHeatNo: string;
}

export const DEFAULT_OUTSOURCE_SCO_META: OutsourceScoMeta = {
  scoNo: '',
  sacCode: '998821',
  conversionFactor: 1,
  gstPercent: 18,
  includeCost: true,
  salesOrderRef: '',
  mrpRef: '',
  dcNo: '',
  grnScNo: '',
  processedQty: 0,
  unprocessedQty: 0,
  declaredScrapQty: 0,
  cutSampleQty: 0,
  unprocessedStdQty: 0,
  approvalState: 'APPROVED',
  lotHeatNo: '',
};

export interface ProcessLogEnterpriseMeta {
  startTime: string;
  endTime: string;
  wipHeatLot: string;
  consumedMatCost: number;
  unitCostRollup: number;
  selectedSerials: string;
  mrNo: string;
  mivNo: string;
  qcDocNo: string;
}

export const DEFAULT_PROCESS_LOG_META: ProcessLogEnterpriseMeta = {
  startTime: '',
  endTime: '',
  wipHeatLot: '',
  consumedMatCost: 0,
  unitCostRollup: 0,
  selectedSerials: '',
  mrNo: '',
  mivNo: '',
  qcDocNo: '',
};

export interface SerialSf7Meta {
  sfCode: string; // 7-bit binary string '1000000'..'1111111'
  warehouse: WarehouseBucket;
  salesOrderRef: string;
  mrpRef: string;
}

export const DEFAULT_SF7_META: SerialSf7Meta = {
  sfCode: '1000000',
  warehouse: 'WIP',
  salesOrderRef: '',
  mrpRef: '',
};

export interface InvoiceGovernanceMeta {
  pickedSerials: string[];
  invoicePrefix: string;
  salesOrderRef: string;
  mrpRef: string;
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
  rejectedReason: string;
  dossierChecklist: {
    irnOrDispatchReady: boolean;
    api598TestCert: boolean;
    materialMtcBook: boolean;
    ibrFormsAttached: boolean;
    packingEwayReady: boolean;
  };
}

export const DEFAULT_INVOICE_GOV_META: InvoiceGovernanceMeta = {
  pickedSerials: [],
  invoicePrefix: 'GVPL/INV/',
  salesOrderRef: '',
  mrpRef: '',
  approvalState: 'APPROVED',
  approvedBy: '',
  approvedAt: '',
  rejectedReason: '',
  dossierChecklist: {
    irnOrDispatchReady: false,
    api598TestCert: false,
    materialMtcBook: false,
    ibrFormsAttached: false,
    packingEwayReady: false,
  },
};

const POL_TAG = '@POL::';
const SOGOV_TAG = '@SOGOV::';
const PGOV_TAG = '@PGOV::';
const WH_TAG = '@WH::';
const SCO_TAG = '@SCO::';
const PLOG_TAG = '@PLOG::';
const SF7_TAG = '@SF7::';
const INVGOV_TAG = '@INVGOV::';

function extractTagLine(text: string | undefined | null, tagPrefix: string): string | null {
  const txt = String(text || '');
  const idx = txt.indexOf(tagPrefix);
  if (idx < 0) return null;
  return txt.slice(idx + tagPrefix.length).split(/\r?\n/)[0].trim();
}

function stripTagLines(text: string | undefined | null, tagPrefix: string): string {
  return String(text || '')
    .split(/\r?\n/)
    .filter((l) => !l.trim().startsWith(tagPrefix))
    .join('\n')
    .trim();
}

function appendBoundedTag(cleanText: string, tagLine: string, maxChars: number): string {
  const combined = [cleanText, tagLine].filter(Boolean).join('\n');
  if (combined.length <= maxChars) return combined;
  const maxClean = Math.max(0, maxChars - tagLine.length - 1);
  return maxClean > 0 ? `${cleanText.slice(0, maxClean)}\n${tagLine}` : tagLine.slice(0, maxChars);
}

// --- Item Policy Codec (`items.bomSummary`) ---

export function defaultPolicyForItemType(itemType?: string): ItemPolicyMeta {
  const t = String(itemType || 'RAW_MATERIAL').toUpperCase();
  if (t === 'FINISH_GOODS') {
    return {
      procurementType: 'MANUFACTURE',
      trackingRule: 'SERIALIZED',
      qcPolicy: 'QC_REQUIRED',
      defaultSourceWarehouse: 'FG',
      lotPrefixRule: 'GV',
      leadTimeDays: 14,
    };
  }
  if (t === 'SEMI_FINISH') {
    return {
      procurementType: 'MANUFACTURE',
      trackingRule: 'LOT_HEAT',
      qcPolicy: 'QC_REQUIRED',
      defaultSourceWarehouse: 'SFG',
      lotPrefixRule: 'SF',
      leadTimeDays: 7,
    };
  }
  if (t === 'CONSUMABLE' || t === 'PACKING_MATERIAL') {
    return {
      procurementType: 'PURCHASE',
      trackingRule: 'NONE',
      qcPolicy: 'SELF_CERTIFIED',
      defaultSourceWarehouse: 'RAW',
      lotPrefixRule: 'CON',
      leadTimeDays: 3,
    };
  }
  return { ...DEFAULT_ITEM_POLICY };
}

export function parseItemPolicyMeta(item: Pick<ItemRecord, 'itemType' | 'bomSummary'>): ItemPolicyMeta {
  const base = defaultPolicyForItemType(item.itemType);
  const raw = extractTagLine(item.bomSummary, POL_TAG);
  if (!raw) return base;
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      procurementType: o.pt === 'MANUFACTURE' ? 'MANUFACTURE' : o.pt === 'PURCHASE' ? 'PURCHASE' : base.procurementType,
      trackingRule:
        o.tr === 'SERIALIZED' || o.tr === 'NONE' || o.tr === 'LOT_HEAT' ? o.tr : base.trackingRule,
      qcPolicy: o.qp === 'SELF_CERTIFIED' ? 'SELF_CERTIFIED' : o.qp === 'QC_REQUIRED' ? 'QC_REQUIRED' : base.qcPolicy,
      defaultSourceWarehouse: (o.wh as WarehouseBucket) || base.defaultSourceWarehouse,
      lotPrefixRule: String(o.lp || base.lotPrefixRule),
      leadTimeDays: Math.max(0, Number(o.lt ?? base.leadTimeDays) || base.leadTimeDays),
    };
  } catch {
    return base;
  }
}

export function stripItemPolicyMeta(bomSummary?: string | null): string {
  return stripTagLines(bomSummary, POL_TAG);
}

export function mergeItemPolicyMeta(bomSummary: string, policy: ItemPolicyMeta): string {
  const clean = stripItemPolicyMeta(bomSummary);
  const tag = `${POL_TAG}${JSON.stringify({
    pt: policy.procurementType,
    tr: policy.trackingRule,
    qp: policy.qcPolicy,
    wh: policy.defaultSourceWarehouse,
    lp: policy.lotPrefixRule.trim().slice(0, 12),
    lt: Math.max(0, Math.round(policy.leadTimeDays)),
  })}`;
  return appendBoundedTag(clean, tag, 7950);
}

// --- Sales Governance Codec (`sales_docs.termsAndConditions`) ---

export function parseSalesGovernanceMeta(doc: Pick<SalesDocRecord, 'docNo' | 'status' | 'termsAndConditions'>): SalesGovernanceMeta {
  const raw = extractTagLine(doc.termsAndConditions, SOGOV_TAG);
  const fallbackState: ApprovalState =
    doc.status === 'PENDING' ? 'PENDING_APPROVAL' : doc.status === 'REGRETTED' || doc.status === 'CANCELLED' ? 'REJECTED' : 'APPROVED';
  if (!raw) {
    return {
      ...DEFAULT_SALES_GOV_META,
      approvalState: fallbackState,
      salesOrderRef: doc.docNo || '',
    };
  }
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      subVoucherType: (o.sv as SalesGovernanceMeta['subVoucherType']) || 'DOMESTIC',
      incoterms: String(o.ic || 'EXW'),
      paymentTerms: String(o.pt || '30 Days Net'),
      shipVia: String(o.sh || 'Road Transport'),
      cpcCode: String(o.cp || ''),
      isIbrOrder: Boolean(o.ib) || o.sv === 'IBR_ORDER',
      closeShortQty: Math.max(0, Number(o.cs || 0) || 0),
      approvalState: (o.ap as ApprovalState) || fallbackState,
      approvedBy: String(o.ab || ''),
      approvedAt: String(o.aa || ''),
      rejectedReason: String(o.rr || ''),
      salesOrderRef: String(o.sr || doc.docNo || ''),
      firmed: Boolean(o.fm),
      held: Boolean(o.hd),
      heldReason: String(o.hr || ''),
      progressPaymentsSummary: String(o.pp || ''),
      deallocatedAt: String(o.da || ''),
    };
  } catch {
    return { ...DEFAULT_SALES_GOV_META, approvalState: fallbackState, salesOrderRef: doc.docNo || '' };
  }
}

export function stripSalesGovernanceMeta(terms?: string | null): string {
  return stripTagLines(terms, SOGOV_TAG);
}

export function mergeSalesGovernanceMeta(terms: string, meta: SalesGovernanceMeta): string {
  const clean = stripSalesGovernanceMeta(terms);
  const tag = `${SOGOV_TAG}${JSON.stringify({
    sv: meta.subVoucherType,
    ic: meta.incoterms.slice(0, 24),
    pt: meta.paymentTerms.slice(0, 60),
    sh: meta.shipVia.slice(0, 48),
    cp: meta.cpcCode.slice(0, 24),
    ib: meta.isIbrOrder ? 1 : 0,
    cs: meta.closeShortQty,
    ap: meta.approvalState,
    ab: meta.approvedBy.slice(0, 40),
    aa: meta.approvedAt.slice(0, 24),
    rr: meta.rejectedReason.slice(0, 80),
    sr: meta.salesOrderRef.slice(0, 40),
    ...(meta.firmed ? { fm: 1 } : {}),
    ...(meta.held ? { hd: 1 } : {}),
    ...(meta.heldReason ? { hr: meta.heldReason.slice(0, 80) } : {}),
    ...(meta.progressPaymentsSummary ? { pp: meta.progressPaymentsSummary.slice(0, 260) } : {}),
    ...(meta.deallocatedAt ? { da: meta.deallocatedAt.slice(0, 24) } : {}),
  })}`;
  return appendBoundedTag(clean, tag, 7950);
}

// --- Purchase Governance Codec (`purchase_orders.termsText`) ---

export function parsePurchaseGovernanceMeta(doc: Pick<PurchaseDocRecord, 'status' | 'termsText' | 'refNo'>): PurchaseGovernanceMeta {
  const fallbackState: ApprovalState =
    doc.status === 'PENDING' ? 'PENDING_APPROVAL' : doc.status === 'REJECTED' ? 'REJECTED' : 'APPROVED';
  const raw = extractTagLine(doc.termsText, PGOV_TAG);
  if (!raw) {
    return {
      ...DEFAULT_PURCHASE_GOV_META,
      salesOrderRef: doc.refNo?.startsWith('SO') ? doc.refNo : '',
      approvalState: fallbackState,
    };
  }
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      salesOrderRef: String(o.so || ''),
      mrpRef: String(o.mr || ''),
      preDispatchMtcRequired: o.mt !== 0,
      approvalState: (o.ap as ApprovalState) || fallbackState,
      approvedBy: String(o.ab || ''),
      approvedAt: String(o.aa || ''),
      rejectedReason: String(o.rr || ''),
    };
  } catch {
    return { ...DEFAULT_PURCHASE_GOV_META, approvalState: fallbackState };
  }
}

export function stripPurchaseGovernanceMeta(termsText?: string | null): string {
  return stripTagLines(termsText, PGOV_TAG);
}

export function mergePurchaseGovernanceMeta(termsText: string, meta: PurchaseGovernanceMeta): string {
  const clean = stripPurchaseGovernanceMeta(termsText);
  const tag = `${PGOV_TAG}${JSON.stringify({
    so: meta.salesOrderRef.slice(0, 40),
    mr: meta.mrpRef.slice(0, 40),
    mt: meta.preDispatchMtcRequired ? 1 : 0,
    ap: meta.approvalState,
    ab: meta.approvedBy.slice(0, 40),
    aa: meta.approvedAt.slice(0, 24),
    rr: meta.rejectedReason.slice(0, 80),
  })}`;
  return appendBoundedTag(clean, tag, 3950);
}

// --- Store Warehouse & MR/MIV Codec (`store_transactions.lineItemsText`) ---

export function inferWarehouseBucketFromStoreTxn(txn: Pick<StoreTxnRecord, 'txnType' | 'location' | 'status' | 'grnType' | 'acceptedQty' | 'qty'>): WarehouseBucket {
  const loc = String(txn.location || '').toUpperCase().trim();
  if (loc === 'QUARANTINE' || loc.includes('IQC_HOLD') || loc.includes('HOLD')) return 'QUARANTINE';
  if (loc === 'WIP' || loc.includes('SHOP FLOOR') || loc.includes('MACHIN')) return 'WIP';
  if (loc === 'SUBCONTRACT_VENDOR' || loc.includes('SUBCON') || loc.includes('JOBWORK')) return 'SUBCONTRACT_VENDOR';
  if (loc === 'SFG' || loc.includes('SEMI FINISH')) return 'SFG';
  if (loc === 'FG' || loc.includes('FINISH')) return 'FG';
  if (loc === 'REJECTION' || loc.includes('REJECT') || loc.includes('SCRAP') || txn.txnType === 'MANUAL_REJECTION') return 'REJECTION';
  if (txn.txnType === 'GRN' && Number(txn.acceptedQty || 0) <= 0 && Number(txn.qty || 0) > 0 && txn.status === 'PENDING') {
    return 'QUARANTINE';
  }
  if (txn.txnType === 'OUT_CHALLAN') return 'SUBCONTRACT_VENDOR';
  if (txn.txnType === 'RM_ISSUE') return 'WIP';
  return 'RAW';
}

export function parseStoreWarehouseMeta(txn: Pick<StoreTxnRecord, 'txnType' | 'location' | 'status' | 'grnType' | 'acceptedQty' | 'qty' | 'lineItemsText'>): StoreWarehouseMeta {
  const inferred = inferWarehouseBucketFromStoreTxn(txn);
  const raw = extractTagLine(txn.lineItemsText, WH_TAG);
  const fallbackState: ApprovalState =
    txn.status === 'PENDING' ? 'PENDING_APPROVAL' : txn.status === 'REJECTED' ? 'REJECTED' : 'APPROVED';
  if (!raw) {
    return {
      ...DEFAULT_STORE_WH_META,
      warehouseBucket: inferred,
      approvalState: fallbackState,
    };
  }
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      warehouseBucket: (o.wh as WarehouseBucket) || inferred,
      mrNo: String(o.mr || ''),
      mivNo: String(o.mv || ''),
      receiverType: (o.rt as StoreWarehouseMeta['receiverType']) || '',
      salesOrderRef: String(o.so || ''),
      mrpRef: String(o.mp || ''),
      scoNo: String(o.sc || ''),
      dcNo: String(o.dc || ''),
      grnScNo: String(o.gs || ''),
      testCertNo: String(o.tc || ''),
      approvalState: (o.ap as ApprovalState) || fallbackState,
      approvedBy: String(o.ab || ''),
      approvedAt: String(o.aa || ''),
      rejectedReason: String(o.rr || ''),
      processedQty: o.pq !== undefined ? Number(o.pq) || 0 : undefined,
      unprocessedQty: o.uq !== undefined ? Number(o.uq) || 0 : undefined,
      declaredScrapQty: o.dq !== undefined ? Number(o.dq) || 0 : undefined,
      cutSampleQty: o.cq !== undefined ? Number(o.cq) || 0 : undefined,
      unprocessedStdQty: o.us !== undefined ? Number(o.us) || 0 : undefined,
      transferToUnit: o.tu ? String(o.tu) : undefined,
      transferAckBy: o.ta ? String(o.ta) : undefined,
    };
  } catch {
    return { ...DEFAULT_STORE_WH_META, warehouseBucket: inferred, approvalState: fallbackState };
  }
}

export function stripStoreWarehouseMeta(lineItemsText?: string | null): string {
  return stripTagLines(lineItemsText, WH_TAG);
}

export function mergeStoreWarehouseMeta(lineItemsText: string, meta: StoreWarehouseMeta): string {
  const clean = stripStoreWarehouseMeta(lineItemsText);
  const tag = `${WH_TAG}${JSON.stringify({
    wh: meta.warehouseBucket,
    mr: meta.mrNo.slice(0, 32),
    mv: meta.mivNo.slice(0, 32),
    rt: meta.receiverType,
    so: meta.salesOrderRef.slice(0, 32),
    mp: meta.mrpRef.slice(0, 32),
    sc: meta.scoNo.slice(0, 32),
    dc: meta.dcNo.slice(0, 32),
    gs: meta.grnScNo.slice(0, 32),
    tc: meta.testCertNo.slice(0, 40),
    ap: meta.approvalState,
    ab: meta.approvedBy.slice(0, 32),
    aa: meta.approvedAt.slice(0, 24),
    rr: meta.rejectedReason.slice(0, 80),
    ...(meta.processedQty !== undefined ? { pq: meta.processedQty } : {}),
    ...(meta.unprocessedQty !== undefined ? { uq: meta.unprocessedQty } : {}),
    ...(meta.declaredScrapQty !== undefined ? { dq: meta.declaredScrapQty } : {}),
    ...(meta.cutSampleQty !== undefined ? { cq: meta.cutSampleQty } : {}),
    ...(meta.unprocessedStdQty !== undefined ? { us: meta.unprocessedStdQty } : {}),
    ...(meta.transferToUnit ? { tu: meta.transferToUnit.slice(0, 24) } : {}),
    ...(meta.transferAckBy ? { ta: meta.transferAckBy.slice(0, 32) } : {}),
  })}`;
  return appendBoundedTag(clean, tag, 15900);
}

// --- Outsource SCO / GRN-SC Codec (`outsource_challans.remark <= 400`) ---

export function parseOutsourceScoMeta(ch: Pick<OutsourceChallanRecord, 'challanNo' | 'status' | 'remark' | 'okQty' | 'wpReturnQty'>): OutsourceScoMeta {
  const raw = extractTagLine(ch.remark, SCO_TAG);
  const fallbackState: ApprovalState = ch.status === 'PENDING' ? 'PENDING_APPROVAL' : 'COMPLETED';
  if (!raw) {
    return {
      ...DEFAULT_OUTSOURCE_SCO_META,
      scoNo: ch.challanNo || '',
      processedQty: Number(ch.okQty || 0),
      unprocessedQty: Number(ch.wpReturnQty || 0),
      approvalState: fallbackState,
    };
  }
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      scoNo: String(o.sc || ch.challanNo || ''),
      sacCode: String(o.sa || '998821'),
      conversionFactor: Number(o.cf || 1) || 1,
      gstPercent: Number(o.gs ?? 18) || 18,
      includeCost: o.ic !== 0,
      salesOrderRef: String(o.so || ''),
      mrpRef: String(o.mr || ''),
      dcNo: String(o.dc || ''),
      grnScNo: String(o.gr || ''),
      processedQty: Number(o.pr ?? ch.okQty ?? 0) || 0,
      unprocessedQty: Number(o.un ?? ch.wpReturnQty ?? 0) || 0,
      declaredScrapQty: Number(o.ds ?? 0) || 0,
      cutSampleQty: Number(o.cs ?? 0) || 0,
      unprocessedStdQty: Number(o.usd ?? 0) || 0,
      approvalState: (o.ap as ApprovalState) || fallbackState,
      lotHeatNo: String(o.hl || ''),
    };
  } catch {
    return { ...DEFAULT_OUTSOURCE_SCO_META, scoNo: ch.challanNo || '', approvalState: fallbackState };
  }
}

export function stripOutsourceScoMeta(remark?: string | null): string {
  return stripTagLines(remark, SCO_TAG);
}

export function mergeOutsourceScoMeta(plainRemark: string, meta: OutsourceScoMeta): string {
  const clean = stripOutsourceScoMeta(plainRemark).slice(0, 120);
  const tag = `${SCO_TAG}${JSON.stringify({
    sc: meta.scoNo.slice(0, 22),
    sa: meta.sacCode.slice(0, 10),
    cf: meta.conversionFactor,
    gs: meta.gstPercent,
    ic: meta.includeCost ? 1 : 0,
    so: meta.salesOrderRef.slice(0, 22),
    mr: meta.mrpRef.slice(0, 22),
    dc: meta.dcNo.slice(0, 22),
    gr: meta.grnScNo.slice(0, 22),
    pr: meta.processedQty,
    un: meta.unprocessedQty,
    ds: meta.declaredScrapQty,
    cs: meta.cutSampleQty,
    ...(meta.unprocessedStdQty ? { usd: meta.unprocessedStdQty } : {}),
    ap: meta.approvalState.slice(0, 16),
    hl: meta.lotHeatNo.slice(0, 24),
  })}`;
  return appendBoundedTag(clean, tag, 395);
}

// --- Process Log Enterprise Codec (`process_logs.remark <= 400`) ---

export function parseProcessLogMeta(remark?: string | null): ProcessLogEnterpriseMeta {
  const raw = extractTagLine(remark, PLOG_TAG);
  if (!raw) return { ...DEFAULT_PROCESS_LOG_META };
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      startTime: String(o.st || ''),
      endTime: String(o.et || ''),
      wipHeatLot: String(o.hl || ''),
      consumedMatCost: Number(o.mc || 0) || 0,
      unitCostRollup: Number(o.uc || 0) || 0,
      selectedSerials: String(o.sr || ''),
      mrNo: String(o.mn || ''),
      mivNo: String(o.mv || ''),
      qcDocNo: String(o.qc || ''),
    };
  } catch {
    return { ...DEFAULT_PROCESS_LOG_META };
  }
}

export function stripProcessLogMeta(remark?: string | null): string {
  return stripTagLines(remark, PLOG_TAG);
}

export function mergeProcessLogMeta(plainRemark: string, meta: ProcessLogEnterpriseMeta): string {
  const clean = stripProcessLogMeta(plainRemark).slice(0, 140);
  const tag = `${PLOG_TAG}${JSON.stringify({
    st: meta.startTime.slice(0, 10),
    et: meta.endTime.slice(0, 10),
    hl: meta.wipHeatLot.slice(0, 24),
    mc: Math.round(meta.consumedMatCost * 100) / 100,
    uc: Math.round(meta.unitCostRollup * 100) / 100,
    sr: meta.selectedSerials.slice(0, 60),
    mn: meta.mrNo.slice(0, 20),
    mv: meta.mivNo.slice(0, 20),
    qc: meta.qcDocNo.slice(0, 22),
  })}`;
  return appendBoundedTag(clean, tag, 395);
}

// --- 7-Bit Binary SF-Code Serial Codec (`valve_serials.remark <= 500`) ---

export function normalizeSf7Code(raw: string | undefined | null): string {
  const clean = String(raw || '').replace(/[^01]/g, '');
  if (clean.length === 7 && clean[0] === '1') return clean;
  return '1000000';
}

export function inferSf7FromSerial(s: Pick<ValveSerialRecord, 'hydroResult' | 'ndtStatus' | 'finalResult' | 'mtcNo' | 'packingNo' | 'invoiceNo' | 'dcNo' | 'remark'>): SerialSf7Meta {
  const line = extractTagLine(s.remark, SF7_TAG);
  if (line) {
    const [code, wh, soRef, mrpRef] = line.split('|');
    const inferredWh: WarehouseBucket =
      (wh as WarehouseBucket) ||
      (s.invoiceNo?.trim() || s.dcNo?.trim() ? 'DISPATCHED' : s.packingNo?.trim() ? 'FG' : 'WIP');
    return {
      sfCode: normalizeSf7Code(code),
      warehouse: inferredWh,
      salesOrderRef: (soRef || '').trim(),
      mrpRef: (mrpRef || '').trim(),
    };
  }
  let bits = 1;
  if (s.hydroResult === 'PASS') bits = 2;
  if (s.ndtStatus?.toUpperCase().includes('BLAST') || s.hydroResult === 'PASS') bits = Math.max(bits, s.finalResult === 'PASS' ? 6 : bits);
  if (s.finalResult === 'PASS') bits = Math.max(bits, 6);
  if (s.packingNo?.trim() || s.invoiceNo?.trim()) bits = 7;
  const sfCode = '1'.repeat(bits).padEnd(7, '0');
  const warehouse: WarehouseBucket =
    s.invoiceNo?.trim() || s.dcNo?.trim()
      ? 'DISPATCHED'
      : s.packingNo?.trim()
        ? 'FG'
        : s.hydroResult === 'FAIL' || s.finalResult === 'FAIL'
          ? 'REJECTION'
          : 'WIP';
  return { sfCode, warehouse, salesOrderRef: '', mrpRef: '' };
}

export function stripSf7Meta(remark?: string | null): string {
  return stripTagLines(remark, SF7_TAG);
}

export function mergeSf7Meta(existingRemark: string, meta: SerialSf7Meta): string {
  const clean = stripSf7Meta(existingRemark);
  const tag = `${SF7_TAG}${normalizeSf7Code(meta.sfCode)}|${meta.warehouse}|${meta.salesOrderRef.replace(/\|/g, '').slice(0, 22)}|${meta.mrpRef.replace(/\|/g, '').slice(0, 22)}`;
  return appendBoundedTag(clean, tag, 495);
}

// --- Invoice Governance Codec (`finance_vouchers.packingCratesJson <= 16000`) ---

export function parseInvoiceGovernanceMeta(voucher: Pick<FinanceVoucherRecord, 'packingCratesJson' | 'soOrPoNo' | 'status'>): InvoiceGovernanceMeta {
  const raw = extractTagLine(voucher.packingCratesJson, INVGOV_TAG);
  if (!raw) {
    return {
      ...DEFAULT_INVOICE_GOV_META,
      salesOrderRef: voucher.soOrPoNo || '',
      approvalState: voucher.status === 'CANCELLED' ? 'REJECTED' : 'APPROVED',
    };
  }
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    const dc = (o.dc || {}) as Record<string, unknown>;
    return {
      pickedSerials: Array.isArray(o.ps) ? o.ps.map((x) => String(x || '')).filter(Boolean) : [],
      invoicePrefix: String(o.px || 'GVPL/INV/'),
      salesOrderRef: String(o.so || voucher.soOrPoNo || ''),
      mrpRef: String(o.mr || ''),
      approvalState: (o.ap as ApprovalState) || 'APPROVED',
      approvedBy: String(o.ab || ''),
      approvedAt: String(o.aa || ''),
      rejectedReason: String(o.rr || ''),
      dossierChecklist: {
        irnOrDispatchReady: Boolean(dc.ir),
        api598TestCert: Boolean(dc.ap),
        materialMtcBook: Boolean(dc.mt),
        ibrFormsAttached: Boolean(dc.ib),
        packingEwayReady: Boolean(dc.pk),
      },
    };
  } catch {
    return { ...DEFAULT_INVOICE_GOV_META, salesOrderRef: voucher.soOrPoNo || '' };
  }
}

export function stripInvoiceGovernanceMeta(packingCratesJson?: string | null): string {
  return stripTagLines(packingCratesJson, INVGOV_TAG);
}

export function mergeInvoiceGovernanceMeta(packingCratesJson: string, meta: InvoiceGovernanceMeta): string {
  const cleanBase = stripInvoiceGovernanceMeta(packingCratesJson) || '[]';
  const tag = `${INVGOV_TAG}${JSON.stringify({
    ps: meta.pickedSerials,
    px: meta.invoicePrefix.slice(0, 24),
    so: meta.salesOrderRef.slice(0, 32),
    mr: meta.mrpRef.slice(0, 32),
    ap: meta.approvalState,
    ab: meta.approvedBy.slice(0, 32),
    aa: meta.approvedAt.slice(0, 24),
    rr: meta.rejectedReason.slice(0, 80),
    dc: {
      ir: meta.dossierChecklist.irnOrDispatchReady ? 1 : 0,
      ap: meta.dossierChecklist.api598TestCert ? 1 : 0,
      mt: meta.dossierChecklist.materialMtcBook ? 1 : 0,
      ib: meta.dossierChecklist.ibrFormsAttached ? 1 : 0,
      pk: meta.dossierChecklist.packingEwayReady ? 1 : 0,
    },
  })}`;
  return appendBoundedTag(cleanBase, tag, 15900);
}

// ---------------------------------------------------------------------------
// 2. ENGINE A: MAKER-CHECKER MIDDLEWARE & CENTRALIZED APPROVALS INBOX
// ---------------------------------------------------------------------------

export function resolveTransactionApproval(params: {
  strictMakerCheckerEnabled: boolean;
  operatorMode: OperatorMode;
  actorName: string;
  nowStamp: string;
  highValueRequiresApproval?: boolean;
}): {
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
} {
  const needsHold = (params.strictMakerCheckerEnabled && params.operatorMode === 'MAKER') || Boolean(params.highValueRequiresApproval && params.operatorMode === 'MAKER');
  if (needsHold) {
    return {
      approvalState: 'PENDING_APPROVAL',
      approvedBy: '',
      approvedAt: '',
    };
  }
  return {
    approvalState: 'APPROVED',
    approvedBy: params.actorName || 'Auto-Approved',
    approvedAt: params.nowStamp,
  };
}

export type ApprovalInboxCategory =
  | 'ALL'
  | 'SALES_ORDER'
  | 'MRP_RUN'
  | 'PURCHASE'
  | 'GRN_IQC'
  | 'MR_MIV'
  | 'SUBCONTRACT'
  | 'QC_SERIAL'
  | 'SALES_INVOICE';

export interface ApprovalInboxItem {
  id: string;
  collectionName: string;
  category: Exclude<ApprovalInboxCategory, 'ALL'>;
  docNo: string;
  docDate: string;
  title: string;
  subtitle: string;
  salesOrderRef: string;
  mrpRef: string;
  statusLabel: string;
  qtyOrAmountLabel: string;
  requestedBy: string;
}

export function buildApprovalsInboxItems(params: {
  salesDocs: SalesDocRecord[];
  bomDefinitions: BomDefinitionRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  financeVouchers: FinanceVoucherRecord[];
}): ApprovalInboxItem[] {
  const out: ApprovalInboxItem[] = [];

  params.salesDocs
    .filter((d) => d.docType === 'SALES_ORDER')
    .forEach((so) => {
      const meta = parseSalesGovernanceMeta(so);
      if (so.status === 'PENDING' || meta.approvalState === 'PENDING_APPROVAL' || meta.approvalState === 'DRAFT') {
        out.push({
          id: so.id,
          collectionName: 'sales_docs',
          category: 'SALES_ORDER',
          docNo: so.docNo,
          docDate: so.docDate,
          title: `Sales Order ${so.docNo} — ${so.customerName}`,
          subtitle: `${meta.subVoucherType}${meta.isIbrOrder ? ' (IBR)' : ''} | Delivery: ${so.deliveryDate || '-'}`,
          salesOrderRef: so.docNo,
          mrpRef: '',
          statusLabel: meta.approvalState,
          qtyOrAmountLabel: `INR ${Number(so.netAmount || 0).toLocaleString('en-IN')}`,
          requestedBy: so.createdByName || 'Sales',
        });
      }
    });

  params.bomDefinitions
    .filter((b) => b.drawingRev === 'MRP_RUN')
    .forEach((mrp) => {
      let approvalState: ApprovalState = mrp.status === 'DRAFT' ? 'PENDING_APPROVAL' : mrp.status === 'OBSOLETE' ? 'REJECTED' : 'APPROVED';
      let soRef = '';
      let demandCount = 0;
      try {
        const wb = JSON.parse(mrp.workbenchJson || '{}') as Record<string, unknown>;
        if (wb.approvalState) approvalState = wb.approvalState as ApprovalState;
        soRef = String(wb.soRefsSummary || '');
        demandCount = Number(wb.plannedOrdersCount || 0) || 0;
      } catch {
        // ignore
      }
      if (approvalState === 'PENDING_APPROVAL' || approvalState === 'DRAFT') {
        out.push({
          id: mrp.id,
          collectionName: 'bom_definitions',
          category: 'MRP_RUN',
          docNo: mrp.drawingNo,
          docDate: mrp.revisionDate,
          title: `MRP Run ${mrp.drawingNo}`,
          subtitle: `Cut-off: ${mrp.parentItemCode || '-'} | Planned Orders: ${demandCount}`,
          salesOrderRef: soRef,
          mrpRef: mrp.drawingNo,
          statusLabel: approvalState,
          qtyOrAmountLabel: `${demandCount} Planned Lines`,
          requestedBy: 'Planner',
        });
      }
    });

  params.purchaseDocs.forEach((p) => {
    const meta = parsePurchaseGovernanceMeta(p);
    if (p.status === 'PENDING' && (p.docType === 'PO' || p.docType === 'INDENT')) {
      out.push({
        id: p.id,
        collectionName: 'purchase_orders',
        category: 'PURCHASE',
        docNo: p.docNo,
        docDate: p.docDate,
        title: `${p.docType} ${p.docNo} — ${p.itemName}`,
        subtitle: `Party: ${p.partyName || 'Pending'} | Qty: ${p.orderQty} ${p.uom}`,
        salesOrderRef: meta.salesOrderRef,
        mrpRef: meta.mrpRef,
        statusLabel: meta.approvalState === 'APPROVED' ? 'PENDING_APPROVAL' : meta.approvalState,
        qtyOrAmountLabel: `INR ${Number(p.netAmount || p.orderQty * p.rate || 0).toLocaleString('en-IN')}`,
        requestedBy: p.createdByName || 'Procurement',
      });
    }
  });

  params.storeTxns.forEach((t) => {
    const wh = parseStoreWarehouseMeta(t);
    const isPending = t.status === 'PENDING' || wh.approvalState === 'PENDING_APPROVAL';
    if (!isPending) return;
    if (t.txnType === 'RM_ISSUE' && (wh.mrNo || t.status === 'PENDING')) {
      out.push({
        id: t.id,
        collectionName: 'store_transactions',
        category: 'MR_MIV',
        docNo: wh.mrNo || t.docNo,
        docDate: t.txnDate,
        title: `Material Request ${wh.mrNo || t.docNo} — ${t.itemName}`,
        subtitle: `Issue to: ${t.issuedTo || wh.receiverType || 'WIP'} | PRC: ${t.prcNo || '-'}`,
        salesOrderRef: wh.salesOrderRef,
        mrpRef: wh.mrpRef,
        statusLabel: wh.approvalState,
        qtyOrAmountLabel: `${t.qty} ${t.uom || 'NOS'}`,
        requestedBy: 'Shop Floor',
      });
    } else if (t.txnType === 'GRN' && wh.warehouseBucket === 'QUARANTINE') {
      out.push({
        id: t.id,
        collectionName: 'store_transactions',
        category: 'GRN_IQC',
        docNo: t.docNo,
        docDate: t.txnDate,
        title: `Quarantine GRN ${t.docNo} — ${t.itemName}`,
        subtitle: `Heat/Lot: ${t.heatBatchNo || 'Pending'} | Supplier: ${t.partyName}`,
        salesOrderRef: wh.salesOrderRef,
        mrpRef: wh.mrpRef,
        statusLabel: 'IQC_HOLD',
        qtyOrAmountLabel: `${t.qty} ${t.uom || 'NOS'}`,
        requestedBy: 'Storekeeper',
      });
    }
  });

  params.outsourceChallans.forEach((ch) => {
    const meta = parseOutsourceScoMeta(ch);
    if (ch.status === 'PENDING' && meta.approvalState === 'PENDING_APPROVAL') {
      out.push({
        id: ch.id,
        collectionName: 'outsource_challans',
        category: 'SUBCONTRACT',
        docNo: meta.scoNo || ch.challanNo,
        docDate: ch.challanDate,
        title: `Subcontract ${meta.scoNo || ch.challanNo} — ${ch.processName}`,
        subtitle: `Vendor: ${ch.vendorName} | Item: ${ch.productName}`,
        salesOrderRef: meta.salesOrderRef,
        mrpRef: meta.mrpRef,
        statusLabel: meta.approvalState,
        qtyOrAmountLabel: `${ch.challanQty} NOS`,
        requestedBy: 'Outsource Desk',
      });
    }
  });

  params.qcRecords.forEach((qc) => {
    let serialNo = '';
    let approvalState: ApprovalState = qc.result === 'PENDING' ? 'PENDING_APPROVAL' : 'APPROVED';
    let soRef = '';
    let mrpRef = '';
    try {
      const d = JSON.parse(qc.detailsJson || '{}') as Record<string, unknown>;
      serialNo = String(d.serialNo || '');
      if (d.approvalState) approvalState = d.approvalState as ApprovalState;
      soRef = String(d.salesOrderRef || '');
      mrpRef = String(d.mrpRef || '');
    } catch {
      // ignore
    }
    if (qc.result === 'PENDING' || qc.result === 'HOLD' || approvalState === 'PENDING_APPROVAL') {
      out.push({
        id: qc.id,
        collectionName: 'qc_records',
        category: serialNo ? 'QC_SERIAL' : 'GRN_IQC',
        docNo: qc.reportNo,
        docDate: qc.inspectionDate,
        title: `${qc.testCategory} ${qc.reportNo}${serialNo ? ` (${serialNo})` : ''}`,
        subtitle: `${qc.productName} | Heat: ${qc.heatNo || '-'} | Result: ${qc.result}`,
        salesOrderRef: soRef,
        mrpRef,
        statusLabel: qc.result === 'HOLD' ? 'IBR_IQC_HOLD' : approvalState,
        qtyOrAmountLabel: `${qc.inspectedQty} NOS`,
        requestedBy: qc.inspectorName || 'QA Lab',
      });
    }
  });

  params.financeVouchers
    .filter((v) => (v.voucherType === 'SALES_INVOICE' || v.voucherType === 'EXPORT_INVOICE') && v.status !== 'CANCELLED')
    .forEach((inv) => {
      const meta = parseInvoiceGovernanceMeta(inv);
      if (meta.approvalState === 'PENDING_APPROVAL' || meta.approvalState === 'DRAFT') {
        out.push({
          id: inv.id,
          collectionName: 'finance_vouchers',
          category: 'SALES_INVOICE',
          docNo: inv.voucherNo,
          docDate: inv.voucherDate,
          title: `Sales Invoice ${inv.voucherNo} — ${inv.partyName}`,
          subtitle: `Serials Picked: ${meta.pickedSerials.length} | SO: ${meta.salesOrderRef || inv.soOrPoNo || '-'}`,
          salesOrderRef: meta.salesOrderRef || inv.soOrPoNo || '',
          mrpRef: meta.mrpRef,
          statusLabel: meta.approvalState,
          qtyOrAmountLabel: `INR ${Number(inv.netAmount || 0).toLocaleString('en-IN')}`,
          requestedBy: 'Accounts & Billing',
        });
      }
    });

  return out;
}

// ---------------------------------------------------------------------------
// 3. ENGINE B: 7-WAREHOUSE LIVE INVENTORY LEDGER
// ---------------------------------------------------------------------------

export interface WarehouseStockRow {
  key: string;
  itemName: string;
  itemType: string;
  uom: string;
  warehouse: WarehouseBucket;
  heatBatchNo: string;
  salesOrderRef: string;
  serialSummary: string;
  qty: number;
  unitCost: number;
  totalValue: number;
  transferNote?: string;
}

export interface WarehouseSummaryTotals {
  byWarehouse: Record<WarehouseBucket, number>;
  rows: WarehouseStockRow[];
}

export function computeSevenWarehouseLedger(params: {
  items: ItemRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  valveSerials: ValveSerialRecord[];
  financeVouchers: FinanceVoucherRecord[];
}): WarehouseSummaryTotals {
  const byWh: Record<WarehouseBucket, number> = {
    RAW: 0,
    QUARANTINE: 0,
    WIP: 0,
    SUBCONTRACT_VENDOR: 0,
    SFG: 0,
    FG: 0,
    REJECTION: 0,
    DISPATCHED: 0,
  };

  const itemMap = new Map<string, ItemRecord>();
  params.items.forEach((it) => itemMap.set(it.itemName.trim().toLowerCase(), it));

  const bucketMap = new Map<string, WarehouseStockRow>();
  const addQty = (
    itemName: string,
    warehouse: WarehouseBucket,
    heatBatchNo: string,
    salesOrderRef: string,
    deltaQty: number,
    serialNote = '',
    transferNote = ''
  ) => {
    const cleanName = itemName.trim();
    if (!cleanName || Math.abs(deltaQty) < 0.0001) return;
    const item = itemMap.get(cleanName.toLowerCase());
    const heat = (heatBatchNo || 'GENERAL').trim() || 'GENERAL';
    const so = (salesOrderRef || '').trim();
    const key = `${cleanName.toLowerCase()}|${warehouse}|${heat.toLowerCase()}|${so.toLowerCase()}`;
    const existing = bucketMap.get(key);
    const unitCost = Number(item?.price || 0);
    if (existing) {
      existing.qty += deltaQty;
      existing.totalValue = Math.max(0, existing.qty) * existing.unitCost;
      if (serialNote && !existing.serialSummary.includes(serialNote)) {
        existing.serialSummary = [existing.serialSummary, serialNote].filter(Boolean).slice(0, 4).join(', ');
      }
      if (transferNote) {
        existing.transferNote = transferNote;
      }
    } else {
      bucketMap.set(key, {
        key,
        itemName: cleanName,
        itemType: item?.itemType || 'RAW_MATERIAL',
        uom: item?.uom || 'NOS',
        warehouse,
        heatBatchNo: heat,
        salesOrderRef: so,
        serialSummary: serialNote,
        qty: deltaQty,
        unitCost,
        totalValue: Math.max(0, deltaQty) * unitCost,
        transferNote,
      });
    }
  };

  // Seed opening / baseline stock for items when no explicit store receipts exist yet
  const storeTouchedItems = new Set<string>();
  params.storeTxns.forEach((t) => {
    if (t.status === 'REJECTED' || t.status === 'CANCELLED') return;
    const whMeta = parseStoreWarehouseMeta(t);
    const lines = parseStoreLineItems(t);
    const lineList = lines.length > 0 ? lines : t.itemName ? [{ itemName: t.itemName, qty: t.qty, heatBatchNo: t.heatBatchNo }] : [];

    lineList.forEach((ln) => {
      const name = ln.itemName.trim();
      if (!name) return;
      if (t.txnType !== 'STOCK_ADJUSTMENT') {
        storeTouchedItems.add(name.toLowerCase());
      }
      const q = t.txnType === 'STOCK_ADJUSTMENT' ? Number(t.qty || 0) : Number(ln.qty || t.qty || 0);
      const heat = ln.heatBatchNo || t.heatBatchNo || 'GENERAL';
      if (t.txnType === 'OPENING_STOCK' || t.txnType === 'STOCK_VERIFICATION') {
        addQty(name, whMeta.warehouseBucket === 'QUARANTINE' ? 'QUARANTINE' : 'RAW', heat, whMeta.salesOrderRef, q);
      } else if (t.txnType === 'GRN') {
        const isGrnSc = String(t.grnType || '').toUpperCase().includes('SUBCONTRACT') || Boolean(whMeta.grnScNo);
        if (isGrnSc) {
          const proc = whMeta.processedQty ?? Number(t.acceptedQty || q);
          const unproc = whMeta.unprocessedQty ?? 0;
          const unprocStd = whMeta.unprocessedStdQty ?? 0;
          const scrap = whMeta.declaredScrapQty ?? Number(t.scrapQty || 0);
          const cut = whMeta.cutSampleQty ?? 0;
          if (whMeta.warehouseBucket === 'SFG' && t.status === 'COMPLETED') {
            addQty(name, 'SFG', heat, whMeta.salesOrderRef, proc);
          } else {
            addQty(name, 'QUARANTINE', heat, whMeta.salesOrderRef, proc);
          }
          if (unproc + unprocStd > 0) addQty(name, 'RAW', heat, whMeta.salesOrderRef, unproc + unprocStd);
          if (scrap + cut > 0) addQty(name, 'REJECTION', heat, whMeta.salesOrderRef, scrap + cut);
          addQty(name, 'SUBCONTRACT_VENDOR', heat, whMeta.salesOrderRef, -(proc + unproc + unprocStd + scrap + cut));
        } else {
          const acc = Number(t.acceptedQty || 0);
          const rej = Number(t.rejectedQty || 0);
          const pendingQuar = Math.max(0, q - acc - rej);
          if (acc > 0) {
            const destWh = whMeta.warehouseBucket === 'SFG' ? 'SFG' : whMeta.warehouseBucket === 'FG' ? 'FG' : 'RAW';
            addQty(name, destWh, heat, whMeta.salesOrderRef, acc);
          }
          if (pendingQuar > 0) {
            addQty(name, 'QUARANTINE', heat, whMeta.salesOrderRef, pendingQuar);
          }
          if (rej > 0) {
            addQty(name, 'REJECTION', heat, whMeta.salesOrderRef, rej);
          }
        }
      } else if (t.txnType === 'RM_ISSUE' && (t.status === 'ISSUED' || t.status === 'COMPLETED')) {
        const ret = Number(t.returnQty || 0);
        const net = Math.max(0, q - ret);
        const sourceItem = itemMap.get(name.toLowerCase());
        const srcWh: WarehouseBucket = sourceItem?.itemType === 'SEMI_FINISH' ? 'SFG' : 'RAW';
        addQty(name, srcWh, heat, whMeta.salesOrderRef, -net);
        const targetWh: WarehouseBucket = whMeta.receiverType === 'SUBCONTRACTOR' ? 'SUBCONTRACT_VENDOR' : 'WIP';
        addQty(name, targetWh, heat, whMeta.salesOrderRef, net);
      } else if (t.txnType === 'OUT_CHALLAN' && (t.status === 'ISSUED' || t.status === 'PENDING_RETURN' || t.status === 'COMPLETED')) {
        if (!whMeta.mivNo) {
          addQty(name, 'WIP', heat, whMeta.salesOrderRef, -q);
          addQty(name, 'SUBCONTRACT_VENDOR', heat, whMeta.salesOrderRef, q);
        }
      } else if (t.txnType === 'MANUAL_REJECTION') {
        addQty(name, 'REJECTION', heat, whMeta.salesOrderRef, q);
      } else if (t.txnType === 'STOCK_ADJUSTMENT') {
        const tNote = [whMeta.transferToUnit, whMeta.transferAckBy ? `Ack: ${whMeta.transferAckBy}` : '']
          .filter(Boolean)
          .join(' • ');
        addQty(name, whMeta.warehouseBucket, heat, whMeta.salesOrderRef, q, '', tNote);
      }
    });
  });

  // Ensure Master items without explicit store receipts reflect their current live balances
  params.items.forEach((it) => {
    const low = it.itemName.trim().toLowerCase();
    if (!storeTouchedItems.has(low) && Number(it.stockQty || 0) > 0) {
      const defWh: WarehouseBucket =
        it.itemType === 'FINISH_GOODS' ? 'FG' : it.itemType === 'SEMI_FINISH' ? 'SFG' : 'RAW';
      addQty(it.itemName, defWh, 'OPENING-LOT', '', Number(it.stockQty || 0));
    }
    if (!storeTouchedItems.has(low) && Number(it.pendingQcQty || 0) > 0) {
      addQty(it.itemName, 'QUARANTINE', 'IQC-PENDING', '', Number(it.pendingQcQty || 0));
    }
  });

  // Account for active serialized valves in WIP / FG / REJECTION
  const serializedProducts = new Set<string>();
  params.valveSerials.forEach((s) => {
    const sf7 = inferSf7FromSerial(s);
    if (sf7.warehouse === 'DISPATCHED') return;
    if (s.productName.trim()) serializedProducts.add(s.productName.trim().toLowerCase());
    const heat = [s.bodyHeatNo, s.bonnetHeatNo].filter(Boolean).join('/') || 'SERIALIZED';
    addQty(s.productName || 'Industrial Valve', sf7.warehouse, heat, sf7.salesOrderRef || s.soNo, 1, s.serialNo);
  });

  // Active PRCs without individual valve serials contribute remaining WIP balance
  params.prcOrders
    .filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNING')
    .forEach((prc) => {
      if (serializedProducts.has(prc.productName.trim().toLowerCase())) return;
      const wipRem = Math.max(0, Number(prc.qty || 0) - Number(prc.completedQty || 0) - Number(prc.rejectedQty || 0));
      if (wipRem > 0) {
        addQty(prc.productName, 'WIP', prc.heatNo || prc.batchNo || prc.prcNo, prc.soNo, wipRem);
      }
    });

  // Filter positive visible ledger balances and compute totals
  const rows: WarehouseStockRow[] = [];
  bucketMap.forEach((row) => {
    const cleanQty = Math.round(row.qty * 1000) / 1000;
    if (cleanQty <= 0) return;
    row.qty = cleanQty;
    row.totalValue = cleanQty * row.unitCost;
    byWh[row.warehouse] = (byWh[row.warehouse] || 0) + cleanQty;
    rows.push(row);
  });

  return {
    byWarehouse: byWh,
    rows: rows.sort((a, b) => a.itemName.localeCompare(b.itemName)),
  };
}

export function generateLotHeatNumber(prefix = 'HT', existingCount = 0): string {
  const clean = (prefix || 'HT').replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 6) || 'HT';
  const now = new Date();
  const ym = `${String(now.getFullYear()).slice(-2)}${String(now.getMonth() + 1).padStart(2, '0')}`;
  const seq = String(existingCount + 1).padStart(3, '0');
  return `${clean}-${ym}-${seq}`;
}

export function buildNextMrOrMivDocNo(prefix: 'MR' | 'MIV' | 'SCO' | 'DC' | 'GRNSC' | 'MRP' | 'IUT' | 'IQC', fy: string, existingDocs: string[]): string {
  const normPrefix = `${prefix}/${fy}/`;
  let maxSeq = 0;
  existingDocs.forEach((d) => {
    const s = String(d || '').trim();
    if (s.toUpperCase().startsWith(normPrefix.toUpperCase())) {
      const tail = Number(s.slice(normPrefix.length).replace(/[^0-9]/g, ''));
      if (Number.isFinite(tail) && tail > maxSeq) maxSeq = tail;
    }
  });
  return `${normPrefix}${String(maxSeq + 1).padStart(3, '0')}`;
}

// ---------------------------------------------------------------------------
// 5. EXPORT CRATING & CMM DIMENSIONAL QC ADDITIVE CODECS
// ---------------------------------------------------------------------------

export interface ExportCratingMeta {
  ispm15Certified: boolean;
  moistureBarrierPoly: boolean;
  silicaGelPacked: boolean;
  dimensionsLwh: string;
  shippingMarks: string;
  exportBundleReady: boolean;
}

export const DEFAULT_EXPORT_CRATING_META: ExportCratingMeta = {
  ispm15Certified: false,
  moistureBarrierPoly: false,
  silicaGelPacked: false,
  dimensionsLwh: '',
  shippingMarks: '',
  exportBundleReady: false,
};

const CRATE_TAG = '@CRATE::';

export function parseExportCratingMeta(boxDetailsText?: string | null): ExportCratingMeta {
  const raw = extractTagLine(boxDetailsText, CRATE_TAG);
  if (!raw) return { ...DEFAULT_EXPORT_CRATING_META };
  try {
    const o = JSON.parse(raw) as Record<string, unknown>;
    return {
      ispm15Certified: Boolean(o.ispm),
      moistureBarrierPoly: Boolean(o.poly),
      silicaGelPacked: Boolean(o.sil),
      dimensionsLwh: String(o.dim || ''),
      shippingMarks: String(o.mk || ''),
      exportBundleReady: Boolean(o.exp),
    };
  } catch {
    return { ...DEFAULT_EXPORT_CRATING_META };
  }
}

export function stripExportCratingMeta(boxDetailsText?: string | null): string {
  return stripTagLines(boxDetailsText, CRATE_TAG);
}

export function mergeExportCratingMeta(boxDetailsText: string, meta: ExportCratingMeta): string {
  const clean = stripExportCratingMeta(boxDetailsText);
  const tag = `${CRATE_TAG}${JSON.stringify({
    ispm: meta.ispm15Certified ? 1 : 0,
    poly: meta.moistureBarrierPoly ? 1 : 0,
    sil: meta.silicaGelPacked ? 1 : 0,
    dim: meta.dimensionsLwh.slice(0, 40),
    mk: meta.shippingMarks.slice(0, 80),
    exp: meta.exportBundleReady ? 1 : 0,
  })}`;
  return appendBoundedTag(clean, tag, 1480);
}

export interface CmmDimensionalCheckMeta {
  flangeOdMm: string;
  pcdMm: string;
  boreIdMm: string;
  faceToFaceMm: string;
  surfaceFinishRa: string;
  tolerancePass: boolean;
  testBenchStation: string;
  gaugeCalStatus: string;
  defectDisposition: 'NONE' | 'REWORK' | 'SCRAP' | 'USE_AS_IS';
}

export const DEFAULT_CMM_CHECK_META: CmmDimensionalCheckMeta = {
  flangeOdMm: '',
  pcdMm: '',
  boreIdMm: '',
  faceToFaceMm: '',
  surfaceFinishRa: '',
  tolerancePass: true,
  testBenchStation: 'Station-1 (API 598)',
  gaugeCalStatus: 'VALID',
  defectDisposition: 'NONE',
};

export function parseCmmCheckMeta(detailsJson?: string | null): CmmDimensionalCheckMeta {
  if (!detailsJson) return { ...DEFAULT_CMM_CHECK_META };
  try {
    const o = JSON.parse(detailsJson) as Record<string, unknown>;
    const cmm = (o.cmm || o) as Record<string, unknown>;
    const disp = String(cmm.defectDisposition || o.defectDisposition || 'NONE').toUpperCase();
    return {
      flangeOdMm: String(cmm.flangeOdMm || ''),
      pcdMm: String(cmm.pcdMm || ''),
      boreIdMm: String(cmm.boreIdMm || ''),
      faceToFaceMm: String(cmm.faceToFaceMm || ''),
      surfaceFinishRa: String(cmm.surfaceFinishRa || ''),
      tolerancePass: cmm.tolerancePass !== false,
      testBenchStation: String(cmm.testBenchStation || 'Station-1 (API 598)'),
      gaugeCalStatus: String(cmm.gaugeCalStatus || 'VALID'),
      defectDisposition:
        disp === 'REWORK' || disp === 'SCRAP' || disp === 'USE_AS_IS' ? disp : 'NONE',
    };
  } catch {
    return { ...DEFAULT_CMM_CHECK_META };
  }
}

export function mergeCmmCheckMeta(existingDetailsJson: string | undefined | null, meta: CmmDimensionalCheckMeta): string {
  let base: Record<string, unknown> = {};
  try {
    if (existingDetailsJson) {
      const parsed = JSON.parse(existingDetailsJson);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        base = parsed as Record<string, unknown>;
      }
    }
  } catch {
    base = {};
  }
  const merged = {
    ...base,
    cmm: {
      flangeOdMm: meta.flangeOdMm.trim(),
      pcdMm: meta.pcdMm.trim(),
      boreIdMm: meta.boreIdMm.trim(),
      faceToFaceMm: meta.faceToFaceMm.trim(),
      surfaceFinishRa: meta.surfaceFinishRa.trim(),
      tolerancePass: meta.tolerancePass,
      testBenchStation: meta.testBenchStation.trim(),
      gaugeCalStatus: meta.gaugeCalStatus.trim(),
      defectDisposition: meta.defectDisposition,
    },
  };
  return JSON.stringify(merged).slice(0, 15800);
}
