import {
  FIRESTORE_COLLECTIONS,
  type IbrLogRecord,
  type IbrMtcRecord,
  type DispatchRecord,
  type SalesDocRecord,
} from '../types/erp';

export function safeStr(v: unknown, fallback = ''): string {
  if (typeof v === 'string') return v;
  if (typeof v === 'number' && Number.isFinite(v)) return String(v);
  if (typeof v === 'boolean') return v ? 'true' : 'false';
  return fallback;
}

export function safeTrim(v: unknown, fallback = ''): string {
  return safeStr(v, fallback).trim();
}

export function safeLower(v: unknown): string {
  return safeStr(v, '').trim().toLowerCase();
}

export function safeNum(v: unknown, fallback = 0): number {
  if (typeof v === 'number') return Number.isFinite(v) ? v : fallback;
  if (typeof v === 'string') {
    const cleaned = v.trim();
    if (!cleaned) return fallback;
    const n = Number(cleaned);
    return Number.isFinite(n) ? n : fallback;
  }
  return fallback;
}

export function safeInt(v: unknown, fallback = 0): number {
  return Math.trunc(safeNum(v, fallback));
}

export function safeBool(v: unknown, fallback = false): boolean {
  if (typeof v === 'boolean') return v;
  if (typeof v === 'string') {
    const low = v.trim().toLowerCase();
    if (low === 'true' || low === '1' || low === 'yes') return true;
    if (low === 'false' || low === '0' || low === 'no') return false;
  }
  if (typeof v === 'number') return v !== 0;
  return fallback;
}

export function safeStringArray(v: unknown): string[] {
  if (!Array.isArray(v)) return [];
  return v.filter((x): x is string => typeof x === 'string' && x.length > 0);
}

export function safeTimestampMillis(v: unknown): number | undefined {
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (v && typeof v === 'object' && 'toMillis' in v && typeof (v as { toMillis?: unknown }).toMillis === 'function') {
    try {
      const ms = (v as { toMillis: () => number }).toMillis();
      return Number.isFinite(ms) ? ms : undefined;
    } catch {
      return undefined;
    }
  }
  return undefined;
}

export function safeJsonArray<T>(
  raw: unknown,
  normalizeItem?: (item: Record<string, unknown>, index: number) => T
): T[] {
  let parsed: unknown = null;
  if (Array.isArray(raw)) {
    parsed = raw;
  } else if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (!trimmed) return [];
    try {
      parsed = JSON.parse(trimmed);
    } catch {
      return [];
    }
  } else {
    return [];
  }
  if (!Array.isArray(parsed)) return [];
  if (!normalizeItem) return parsed as T[];
  return parsed.map((entry, idx) =>
    normalizeItem(entry && typeof entry === 'object' && !Array.isArray(entry) ? (entry as Record<string, unknown>) : {}, idx)
  );
}

function hasMalformedJsonText(raw: unknown): boolean {
  if (raw === undefined || raw === null) return false;
  if (Array.isArray(raw)) return false;
  if (typeof raw !== 'string') return true;
  const trimmed = raw.trim();
  if (!trimmed) return false;
  try {
    JSON.parse(trimmed);
    return false;
  } catch {
    return true;
  }
}

type FieldKind = 'str' | 'num' | 'int' | 'bool' | 'arr_str';
type CollectionSchema = Record<string, [FieldKind, string | number | boolean]>;

const STRING_COLLECTIONS_SCHEMA: Record<string, CollectionSchema> = {
  [FIRESTORE_COLLECTIONS.CONFIG_MASTERS]: {
    masterType: ['str', ''],
    code: ['str', ''],
    name: ['str', ''],
    subtitle: ['str', ''],
    category: ['str', ''],
    status: ['str', 'ACTIVE'],
    numericA: ['num', 0],
    numericB: ['num', 0],
    numericC: ['num', 0],
    flagA: ['bool', false],
    flagB: ['bool', false],
    colorCode: ['str', ''],
    refCode: ['str', ''],
    details: ['str', ''],
    entryType: ['str', ''],
    calcType: ['str', ''],
    calcOn: ['str', ''],
    amountEffect: ['str', ''],
    position: ['str', ''],
    ledgerName: ['str', ''],
    parentGroup: ['str', ''],
    nature: ['str', ''],
    effectIn: ['str', ''],
    taxNames: ['str', ''],
    expenseNames: ['str', ''],
    symbol: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.EMPLOYEES]: {
    empCode: ['str', ''],
    name: ['str', ''],
    category: ['str', ''],
    department: ['str', ''],
    designation: ['str', ''],
    shift: ['str', ''],
    phone: ['str', ''],
    emergencyContact: ['str', ''],
    email: ['str', ''],
    joiningDate: ['str', ''],
    gender: ['str', ''],
    address: ['str', ''],
    active: ['bool', true],
    linkedUid: ['str', ''],
    role: ['str', 'staff'],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.PARTIES]: {
    partyType: ['str', 'CUSTOMER'],
    partyCode: ['str', ''],
    companyName: ['str', ''],
    salesExecutive: ['str', ''],
    contactPerson: ['str', ''],
    designation: ['str', ''],
    mobile: ['str', ''],
    whatsapp: ['str', ''],
    email: ['str', ''],
    gstin: ['str', ''],
    pan: ['str', ''],
    creditDays: ['int', 0],
    registrationType: ['str', ''],
    currency: ['str', 'INR'],
    distanceKm: ['num', 0],
    country: ['str', 'India'],
    state: ['str', ''],
    city: ['str', ''],
    pincode: ['str', ''],
    address: ['str', ''],
    extraContacts: ['str', ''],
    gstDetails: ['str', ''],
    vendorProcesses: ['str', ''],
    ledgerGroup: ['str', ''],
    tdsApplicable: ['bool', false],
    tdsPercent: ['num', 0],
    tcsApplicable: ['bool', false],
    tcsPercent: ['num', 0],
    active: ['bool', true],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.ITEMS]: {
    itemType: ['str', 'FINISH_GOODS'],
    itemCode: ['str', ''],
    itemName: ['str', ''],
    category: ['str', ''],
    groupName: ['str', ''],
    materialGrade: ['str', ''],
    uom: ['str', 'NOS'],
    hsnCode: ['str', '8481'],
    gstPercent: ['num', 18],
    price: ['num', 0],
    weightKg: ['num', 0],
    minStockQty: ['num', 0],
    stockQty: ['num', 0],
    wipQty: ['num', 0],
    demandQty: ['num', 0],
    poQty: ['num', 0],
    pendingQcQty: ['num', 0],
    mfgStatus: ['str', ''],
    makeBrand: ['str', ''],
    packingType: ['str', ''],
    customerName: ['str', ''],
    bomSummary: ['str', ''],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]: {
    docType: ['str', 'PO'],
    docNo: ['str', ''],
    docDate: ['str', ''],
    deliveryDate: ['str', ''],
    partyName: ['str', ''],
    gstin: ['str', ''],
    refNo: ['str', ''],
    refDate: ['str', ''],
    indentRefNo: ['str', ''],
    deliveryAddress: ['str', ''],
    deliveryPincode: ['str', ''],
    itemName: ['str', ''],
    uom: ['str', 'NOS'],
    orderQty: ['num', 0],
    receiveQty: ['num', 0],
    pendingQty: ['num', 0],
    rate: ['num', 0],
    discount: ['num', 0],
    cgstPercent: ['num', 0],
    sgstPercent: ['num', 0],
    igstPercent: ['num', 0],
    tcsPercent: ['num', 0],
    tcsAmount: ['num', 0],
    tdsPercent: ['num', 0],
    tdsAmount: ['num', 0],
    roundOff: ['num', 0],
    subTotal: ['num', 0],
    netAmount: ['num', 0],
    leadTimeDays: ['int', 0],
    moq: ['num', 0],
    quotNo: ['str', ''],
    quotDate: ['str', ''],
    quotRemark: ['str', ''],
    termsText: ['str', ''],
    status: ['str', 'PENDING'],
    lineItemsText: ['str', ''],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS]: {
    txnType: ['str', 'GRN'],
    docNo: ['str', ''],
    txnDate: ['str', ''],
    grnType: ['str', ''],
    partyName: ['str', ''],
    poNo: ['str', ''],
    prcNo: ['str', ''],
    challanInvNo: ['str', ''],
    challanInvDate: ['str', ''],
    itemName: ['str', ''],
    itemCategory: ['str', ''],
    uom: ['str', 'NOS'],
    location: ['str', ''],
    rack: ['str', ''],
    heatBatchNo: ['str', ''],
    qty: ['num', 0],
    returnQty: ['num', 0],
    acceptedQty: ['num', 0],
    rejectedQty: ['num', 0],
    missedQty: ['num', 0],
    scrapQty: ['num', 0],
    returnedDate: ['str', ''],
    stockBefore: ['num', 0],
    price: ['num', 0],
    returnable: ['bool', false],
    finalStore: ['bool', false],
    issuedTo: ['str', ''],
    allocationTarget: ['str', ''],
    soNo: ['str', ''],
    soLineKey: ['str', ''],
    allocatedSerials: ['str', ''],
    lineItemsText: ['str', ''],
    status: ['str', 'COMPLETED'],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.PRCS]: {
    prcNo: ['str', ''],
    prcDate: ['str', ''],
    targetDate: ['str', ''],
    customerName: ['str', ''],
    soNo: ['str', ''],
    soDate: ['str', ''],
    custPoNo: ['str', ''],
    productName: ['str', ''],
    valveCategory: ['str', ''],
    mfgRoute: ['str', 'REGULAR'],
    prcType: ['str', ''],
    batchNo: ['str', ''],
    heatNo: ['str', ''],
    qty: ['num', 0],
    completedQty: ['num', 0],
    rejectedQty: ['num', 0],
    currentStage: ['str', ''],
    pendingQcQty: ['num', 0],
    stageStockQty: ['num', 0],
    status: ['str', 'PLANNING'],
    revisionNo: ['str', '00'],
    instruction: ['str', ''],
    remark: ['str', ''],
    orderValue: ['num', 0],
    requiredMaterialsJson: ['str', ''],
    processRouteJson: ['str', ''],
    issuedQty: ['num', 0],
    allocationTarget: ['str', ''],
    soLineKey: ['str', ''],
    allocatedSerials: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.PROCESS_LOGS]: {
    prcId: ['str', ''],
    prcNo: ['str', ''],
    productName: ['str', ''],
    batchNo: ['str', ''],
    stageName: ['str', ''],
    processFrom: ['str', ''],
    nextStage: ['str', ''],
    actionType: ['str', ''],
    logDate: ['str', ''],
    acceptedQty: ['num', 0],
    rejectedQty: ['num', 0],
    pendingQty: ['num', 0],
    operatorName: ['str', ''],
    machineName: ['str', ''],
    shiftName: ['str', ''],
    reasonCode: ['str', ''],
    reasonText: ['str', ''],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS]: {
    challanNo: ['str', ''],
    challanDate: ['str', ''],
    deliveryDate: ['str', ''],
    vendorName: ['str', ''],
    prcNo: ['str', ''],
    productName: ['str', ''],
    processName: ['str', ''],
    batchNo: ['str', ''],
    hsnCode: ['str', ''],
    materialGrade: ['str', ''],
    descriptionOfGoods: ['str', ''],
    challanQty: ['num', 0],
    okQty: ['num', 0],
    rejQty: ['num', 0],
    wpReturnQty: ['num', 0],
    pendingQty: ['num', 0],
    rate: ['num', 0],
    approxRate: ['num', 0],
    materialWeight: ['num', 0],
    materialPrice: ['num', 0],
    preProcessCost: ['num', 0],
    materialValue: ['num', 0],
    transportName: ['str', ''],
    vehicleNo: ['str', ''],
    status: ['str', 'PENDING'],
    remark: ['str', ''],
    allocationTarget: ['str', ''],
    soNo: ['str', ''],
    soLineKey: ['str', ''],
    allocatedSerials: ['str', ''],
    transferType: ['str', ''],
    sourceChallanId: ['str', ''],
    sourceChallanNo: ['str', ''],
    fromVendorName: ['str', ''],
    nextChallanId: ['str', ''],
    nextChallanNo: ['str', ''],
    expectedReturnDate: ['str', ''],
    carriedMaterialValue: ['num', 0],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.QC_RECORDS]: {
    reportNo: ['str', ''],
    inspectionDate: ['str', ''],
    prcNo: ['str', ''],
    batchNo: ['str', ''],
    heatNo: ['str', ''],
    productName: ['str', ''],
    customerName: ['str', ''],
    testCategory: ['str', ''],
    testMethod: ['str', ''],
    standardSpec: ['str', ''],
    shellPressureBar: ['num', 0],
    seatPressureBar: ['num', 0],
    pneumaticPressureBar: ['num', 0],
    holdTimeSec: ['int', 0],
    inspectedQty: ['num', 0],
    acceptedQty: ['num', 0],
    rejectedQty: ['num', 0],
    inspectorName: ['str', ''],
    result: ['str', 'PASS'],
    remarks: ['str', ''],
    qcModule: ['str', 'HYDRO_NDT'],
    subStatus: ['str', ''],
    refDocNo: ['str', ''],
    partyName: ['str', ''],
    processName: ['str', ''],
    machineName: ['str', ''],
    operatorName: ['str', ''],
    inspectionTime: ['str', ''],
    samplingQty: ['num', 0],
    decision: ['str', ''],
    detailsJson: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.SALES_DOCS]: {
    docType: ['str', 'ENQUIRY'],
    docNo: ['str', ''],
    docDate: ['str', ''],
    revNo: ['str', '00'],
    customerName: ['str', ''],
    customerGstin: ['str', ''],
    currency: ['str', 'INR'],
    gstType: ['str', 'LOCAL'],
    refNo: ['str', ''],
    refDate: ['str', ''],
    deliveryDate: ['str', ''],
    sourceDocId: ['str', ''],
    sourceDocNo: ['str', ''],
    feasibleStatus: ['str', 'PENDING'],
    status: ['str', 'PENDING'],
    itemsJson: ['str', ''],
    subTotal: ['num', 0],
    freightAmount: ['num', 0],
    packingAmount: ['num', 0],
    cgstAmount: ['num', 0],
    sgstAmount: ['num', 0],
    igstAmount: ['num', 0],
    roundOffAmount: ['num', 0],
    netAmount: ['num', 0],
    termsAndConditions: ['str', ''],
    approvedBy: ['str', ''],
    approvedDate: ['str', ''],
    createdByName: ['str', ''],
    updatedByName: ['str', ''],
    serialMode: ['str', ''],
    serialSummary: ['str', ''],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.DISPATCHES]: {
    dispatchNo: ['str', ''],
    dispatchDate: ['str', ''],
    targetDate: ['str', ''],
    prcNo: ['str', ''],
    customerName: ['str', ''],
    soNo: ['str', ''],
    invoiceNo: ['str', ''],
    packingMaterial: ['str', '18*11*12 inch Box'],
    boxCount: ['int', 1],
    totalQty: ['num', 0],
    netWeightKg: ['num', 0],
    grossWeightKg: ['num', 0],
    transportName: ['str', ''],
    vehicleNo: ['str', ''],
    lrNo: ['str', ''],
    boxDetailsText: ['str', ''],
    status: ['str', 'PACKING'],
    remark: ['str', ''],
    recordType: ['str', 'DELIVERY_CHALLAN'],
    productName: ['str', ''],
    qtyPerBox: ['num', 0],
    packingStandard: ['str', ''],
    customerGstin: ['str', ''],
    poNo: ['str', ''],
    poDate: ['str', ''],
    shipTo: ['str', ''],
    itemsJson: ['str', ''],
    batchDetailsJson: ['str', ''],
    photoProofDataUrl: ['str', ''],
    photoCaption: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS]: {
    voucherType: ['str', 'SALES_INVOICE'],
    voucherNo: ['str', ''],
    voucherDate: ['str', ''],
    dueDate: ['str', ''],
    partyName: ['str', ''],
    partyGstin: ['str', ''],
    partyType: ['str', ''],
    gstType: ['str', 'CGST_SGST'],
    refDocNo: ['str', ''],
    soOrPoNo: ['str', ''],
    ewayBillNo: ['str', ''],
    vehicleNo: ['str', ''],
    transportName: ['str', ''],
    itemsJson: ['str', ''],
    subTotal: ['num', 0],
    freightAmount: ['num', 0],
    packingAmount: ['num', 0],
    cgstAmount: ['num', 0],
    sgstAmount: ['num', 0],
    igstAmount: ['num', 0],
    tcsAmount: ['num', 0],
    tdsAmount: ['num', 0],
    roundOffAmount: ['num', 0],
    netAmount: ['num', 0],
    paidAmount: ['num', 0],
    balanceAmount: ['num', 0],
    paymentMode: ['str', ''],
    paymentRef: ['str', ''],
    status: ['str', 'UNPAID'],
    remark: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.IBR_MTCS]: {
    no: ['str', ''],
    certDate: ['str', ''],
    heatNo: ['str', ''],
    material: ['str', 'ASTM A105'],
    invoiceNo: ['str', ''],
    qty: ['num', 0],
    used: ['num', 0],
    description: ['str', ''],
    custodyLocation: ['str', 'OFFICE'],
    clientLock: ['str', ''],
    pinned: ['bool', false],
    remarksJson: ['str', '[]'],
    docsJson: ['str', '[]'],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.IBR_LOGS]: {
    mtcId: ['str', ''],
    mtcNo: ['str', ''],
    logDate: ['str', ''],
    clientName: ['str', ''],
    orderNo: ['str', ''],
    srNo: ['str', ''],
    qty: ['num', 0],
    status: ['str', 'MTC SEND PENDING'],
    sentDate: ['str', ''],
    insDate: ['str', ''],
    insNo: ['str', ''],
    sourceModule: ['str', ''],
    prcNo: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.IBR_MOVES]: {
    mtcId: ['str', ''],
    mtcNo: ['str', ''],
    recNo: ['str', ''],
    invoiceNo: ['str', ''],
    clientName: ['str', ''],
    poNo: ['str', ''],
    poDate: ['str', ''],
    dispatchDate: ['str', ''],
    returned: ['bool', false],
    returnDate: ['str', ''],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.IBR_ORDERS]: {
    orderNo: ['str', ''],
    srNo: ['str', ''],
    orderDate: ['str', ''],
    poNo: ['str', ''],
    poDate: ['str', ''],
    clientName: ['str', ''],
    description: ['str', ''],
    qty: ['num', 0],
    pending: ['num', 0],
    specificClient: ['str', ''],
    status: ['str', 'Open'],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS]: {
    uid: ['str', ''],
    deviceId: ['str', ''],
    sessionId: ['str', ''],
    platform: ['str', 'web'],
    status: ['str', 'offline'],
    displayName: ['str', ''],
    role: ['str', 'staff'],
    appVersion: ['str', ''],
    clientHeartbeatMs: ['int', 0],
    createdBy: ['str', ''],
  },
  [FIRESTORE_COLLECTIONS.SYSTEM_COUNTERS]: {
    counterType: ['str', 'VALVE_SERIAL'],
    prefix: ['str', 'G26'],
    padLength: ['int', 4],
    lastSeq: ['int', 0],
    updatedByName: ['str', ''],
    overrideAuditReason: ['str', ''],
    lastReservedRange: ['str', ''],
    createdBy: ['str', ''],
  },
};

const CORE_REQUIRED_STRINGS: Record<string, string[]> = {
  [FIRESTORE_COLLECTIONS.DISPATCHES]: ['dispatchNo', 'customerName'],
  [FIRESTORE_COLLECTIONS.SALES_DOCS]: ['docNo', 'customerName'],
  [FIRESTORE_COLLECTIONS.PARTIES]: ['companyName'],
  [FIRESTORE_COLLECTIONS.ITEMS]: ['itemName'],
  [FIRESTORE_COLLECTIONS.IBR_MTCS]: ['no', 'custodyLocation'],
  [FIRESTORE_COLLECTIONS.IBR_LOGS]: ['mtcNo', 'clientName'],
  [FIRESTORE_COLLECTIONS.IBR_MOVES]: ['mtcNo', 'clientName'],
  [FIRESTORE_COLLECTIONS.IBR_ORDERS]: ['orderNo', 'clientName'],
};

const JSON_ARRAY_FIELDS = ['itemsJson', 'batchDetailsJson', 'remarksJson', 'docsJson', 'bomLinesJson', 'sparesJson', 'packingCratesJson'];

export function sanitizeFirestoreDoc<T extends { id: string }>(
  colName: string,
  id: string,
  raw: Record<string, unknown>
): { doc: T; hadFixes: boolean } {
  const out: Record<string, unknown> = { ...raw, id };
  let hadFixes = false;

  const schema = STRING_COLLECTIONS_SCHEMA[colName];
  if (schema) {
    for (const [field, [kind, fallback]] of Object.entries(schema)) {
      const val = raw[field];
      const isCore = CORE_REQUIRED_STRINGS[colName]?.includes(field) ?? false;

      if (kind === 'str') {
        if (typeof val !== 'string') {
          if (val !== undefined || isCore) hadFixes = true;
          out[field] = safeStr(val, String(fallback));
        }
      } else if (kind === 'num') {
        if (typeof val !== 'number' || !Number.isFinite(val)) {
          if (val !== undefined) hadFixes = true;
          out[field] = safeNum(val, Number(fallback));
        }
      } else if (kind === 'int') {
        if (typeof val !== 'number' || !Number.isFinite(val) || !Number.isInteger(val)) {
          if (val !== undefined) hadFixes = true;
          out[field] = safeInt(val, Number(fallback));
        }
      } else if (kind === 'bool') {
        if (typeof val !== 'boolean') {
          if (val !== undefined) hadFixes = true;
          out[field] = safeBool(val, Boolean(fallback));
        }
      }
    }
  }

  // Normalize Purchase feasible flag cleanly across boolean/string legacy values
  if (colName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
    const rawFeas = raw.feasible;
    if (typeof rawFeas === 'boolean') {
      out.feasible = rawFeas ? 'YES' : 'NO';
    } else if (typeof rawFeas === 'string') {
      const f = rawFeas.trim().toLowerCase();
      out.feasible = f === 'true' || f === 'yes' ? 'YES' : f === 'false' || f === 'no' ? 'NO' : rawFeas.trim().toUpperCase();
    } else {
      out.feasible = '';
    }
  }

  // Check JSON-encoded sub-fields; if corrupt non-empty string, convert to '[]' & flag
  for (const jf of JSON_ARRAY_FIELDS) {
    if (jf in raw) {
      if (Array.isArray(raw[jf])) {
        out[jf] = JSON.stringify(raw[jf]);
        hadFixes = true;
      } else if (hasMalformedJsonText(raw[jf])) {
        out[jf] = '[]';
        hadFixes = true;
      }
    }
  }

  // Always guarantee memberUids is an array of strings and preserve Firestore timestamps
  out.memberUids = safeStringArray(raw.memberUids);
  if (raw.createdAt !== undefined) {
    const cMs = safeTimestampMillis(raw.createdAt);
    if (cMs !== undefined) out.createdAtMillis = cMs;
  }
  if (raw.updatedAt !== undefined) {
    const uMs = safeTimestampMillis(raw.updatedAt);
    if (uMs !== undefined) out.updatedAtMillis = uMs;
  }
  if (raw.lastSeen !== undefined) {
    const lsMs = safeTimestampMillis(raw.lastSeen);
    if (lsMs !== undefined) out.lastSeenMillis = lsMs;
  }

  return { doc: out as T, hadFixes };
}

export interface SanitizedSalesLine {
  id: string;
  itemName: string;
  itemCode: string;
  description: string;
  hsnCode: string;
  uom: string;
  qty: number;
  rate: number;
  discountPct: number;
  gstPct: number;
  lineTotal: number;
  mfgRoute?: string;
}

export interface SanitizedBatchRow {
  batchType: string;
  batchNo: string;
  qty: number;
  boxQty: number;
}

export interface SanitizedChallanFormDraft {
  dispatchNo: string;
  dispatchDate: string;
  customerName: string;
  customerGstin: string;
  soNo: string;
  poNo: string;
  poDate: string;
  transportName: string;
  vehicleNo: string;
  lrNo: string;
  boxCount: string;
  shipTo: string;
  remark: string;
  status: DispatchRecord['status'];
  creditOverrideApproved: boolean;
  lines: SanitizedSalesLine[];
  batches: SanitizedBatchRow[];
}

export function sanitizeSalesLineEntry(raw: Record<string, unknown>, idx = 0): SanitizedSalesLine {
  const qty = safeNum(raw.qty, 0);
  const rate = safeNum(raw.rate, 0);
  const discountPct = safeNum(raw.discountPct, 0);
  const gstPct = safeNum(raw.gstPct, 18);
  const taxable = qty * rate * (1 - discountPct / 100);
  const computedTotal = Number.isFinite(taxable) ? taxable : 0;
  return {
    id: safeStr(raw.id, `line_${idx}`),
    itemName: safeStr(raw.itemName, ''),
    itemCode: safeStr(raw.itemCode, ''),
    description: safeStr(raw.description, ''),
    hsnCode: safeStr(raw.hsnCode, '8481'),
    uom: safeStr(raw.uom, 'NOS'),
    qty,
    rate,
    discountPct,
    gstPct,
    lineTotal: safeNum(raw.lineTotal, computedTotal),
    mfgRoute: typeof raw.mfgRoute === 'string' ? raw.mfgRoute : undefined,
  };
}

export function sanitizeChallanDraft(raw: unknown, fallback: SanitizedChallanFormDraft): SanitizedChallanFormDraft {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return fallback;
  const r = raw as Record<string, unknown>;
  const validStatus = ['PACKING', 'PACKED', 'READY', 'DISPATCHED', 'COMPLETED', 'DELAYED', 'CANCELLED'];
  const statusStr = safeStr(r.status, fallback.status);
  return {
    dispatchNo: safeStr(r.dispatchNo, fallback.dispatchNo),
    dispatchDate: safeStr(r.dispatchDate, fallback.dispatchDate),
    customerName: safeStr(r.customerName, fallback.customerName),
    customerGstin: safeStr(r.customerGstin, fallback.customerGstin),
    soNo: safeStr(r.soNo, fallback.soNo),
    poNo: safeStr(r.poNo, fallback.poNo),
    poDate: safeStr(r.poDate, fallback.poDate),
    transportName: safeStr(r.transportName, fallback.transportName),
    vehicleNo: safeStr(r.vehicleNo, fallback.vehicleNo),
    lrNo: safeStr(r.lrNo, fallback.lrNo),
    boxCount: safeStr(r.boxCount, fallback.boxCount),
    shipTo: safeStr(r.shipTo, fallback.shipTo),
    remark: safeStr(r.remark, fallback.remark),
    status: (validStatus.includes(statusStr) ? statusStr : fallback.status) as DispatchRecord['status'],
    creditOverrideApproved: safeBool(r.creditOverrideApproved, fallback.creditOverrideApproved),
    lines: Array.isArray(r.lines)
      ? r.lines.map((entry, idx) =>
          sanitizeSalesLineEntry(entry && typeof entry === 'object' ? (entry as Record<string, unknown>) : {}, idx)
        )
      : fallback.lines,
    batches: Array.isArray(r.batches)
      ? r.batches.map((entry) => {
          const b = entry && typeof entry === 'object' ? (entry as Record<string, unknown>) : {};
          return {
            batchType: safeStr(b.batchType, 'FG Packing'),
            batchNo: safeStr(b.batchNo, ''),
            qty: safeNum(b.qty, 0),
            boxQty: safeNum(b.boxQty, 0),
          };
        })
      : fallback.batches,
  };
}

export interface SanitizedPackingFormDraft {
  dispatchNo: string;
  dispatchDate: string;
  prcNo: string;
  customerName: string;
  productName: string;
  totalQty: string;
  boxCount: string;
  qtyPerBox: string;
  packingMaterial: string;
  packingStandard: string;
  netWeightKg: string;
  grossWeightKg: string;
  status: DispatchRecord['status'];
  remark: string;
}

export function sanitizePackingDraft(raw: unknown, fallback: SanitizedPackingFormDraft): SanitizedPackingFormDraft {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return fallback;
  const r = raw as Record<string, unknown>;
  const validStatus = ['PACKING', 'PACKED', 'READY', 'DISPATCHED', 'COMPLETED', 'DELAYED', 'CANCELLED'];
  const statusStr = safeStr(r.status, fallback.status);
  return {
    dispatchNo: safeStr(r.dispatchNo, fallback.dispatchNo),
    dispatchDate: safeStr(r.dispatchDate, fallback.dispatchDate),
    prcNo: safeStr(r.prcNo, fallback.prcNo),
    customerName: safeStr(r.customerName, fallback.customerName),
    productName: safeStr(r.productName, fallback.productName),
    totalQty: safeStr(r.totalQty, fallback.totalQty),
    boxCount: safeStr(r.boxCount, fallback.boxCount),
    qtyPerBox: safeStr(r.qtyPerBox, fallback.qtyPerBox),
    packingMaterial: safeStr(r.packingMaterial, fallback.packingMaterial),
    packingStandard: safeStr(r.packingStandard, fallback.packingStandard),
    netWeightKg: safeStr(r.netWeightKg, fallback.netWeightKg),
    grossWeightKg: safeStr(r.grossWeightKg, fallback.grossWeightKg),
    status: (validStatus.includes(statusStr) ? statusStr : fallback.status) as DispatchRecord['status'],
    remark: safeStr(r.remark, fallback.remark),
  };
}

export interface SanitizedSalesDocFormDraft {
  docNo: string;
  docDate: string;
  revNo: string;
  customerName: string;
  customerGstin: string;
  currency: string;
  gstType: SalesDocRecord['gstType'];
  refNo: string;
  refDate: string;
  deliveryDate: string;
  sourceDocId: string;
  sourceDocNo: string;
  feasibleStatus: SalesDocRecord['feasibleStatus'];
  status: SalesDocRecord['status'];
  freightAmount: string;
  packingAmount: string;
  roundOffAmount: string;
  termsAndConditions: string;
  remark: string;
  specialRequirements: string[];
  customSpecNote: string;
  creditOverrideApproved: boolean;
  lines: SanitizedSalesLine[];
}

export function sanitizeSalesDocDraft(raw: unknown, fallback: SanitizedSalesDocFormDraft): SanitizedSalesDocFormDraft {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return fallback;
  const r = raw as Record<string, unknown>;
  const gstStr = safeStr(r.gstType, fallback.gstType);
  const feasStr = safeStr(r.feasibleStatus, fallback.feasibleStatus);
  const statusStr = safeStr(r.status, fallback.status);
  return {
    docNo: safeStr(r.docNo, fallback.docNo),
    docDate: safeStr(r.docDate, fallback.docDate),
    revNo: safeStr(r.revNo, fallback.revNo),
    customerName: safeStr(r.customerName, fallback.customerName),
    customerGstin: safeStr(r.customerGstin, fallback.customerGstin),
    currency: safeStr(r.currency, fallback.currency),
    gstType: (['LOCAL', 'INTERSTATE', 'WITHOUT_GST'].includes(gstStr) ? gstStr : fallback.gstType) as SalesDocRecord['gstType'],
    refNo: safeStr(r.refNo, fallback.refNo),
    refDate: safeStr(r.refDate, fallback.refDate),
    deliveryDate: safeStr(r.deliveryDate, fallback.deliveryDate),
    sourceDocId: safeStr(r.sourceDocId, fallback.sourceDocId),
    sourceDocNo: safeStr(r.sourceDocNo, fallback.sourceDocNo),
    feasibleStatus: (['PENDING', 'FEASIBLE', 'NOT_FEASIBLE'].includes(feasStr)
      ? feasStr
      : fallback.feasibleStatus) as SalesDocRecord['feasibleStatus'],
    status: (['PENDING', 'APPROVED', 'COMPLETED', 'REGRETTED', 'CANCELLED', 'SHORT_CLOSED'].includes(statusStr)
      ? statusStr
      : fallback.status) as SalesDocRecord['status'],
    freightAmount: safeStr(r.freightAmount, fallback.freightAmount),
    packingAmount: safeStr(r.packingAmount, fallback.packingAmount),
    roundOffAmount: safeStr(r.roundOffAmount, fallback.roundOffAmount),
    termsAndConditions: safeStr(r.termsAndConditions, fallback.termsAndConditions),
    remark: safeStr(r.remark, fallback.remark),
    specialRequirements: safeStringArray(r.specialRequirements),
    customSpecNote: safeStr(r.customSpecNote, fallback.customSpecNote),
    creditOverrideApproved: safeBool(r.creditOverrideApproved, fallback.creditOverrideApproved),
    lines: Array.isArray(r.lines)
      ? r.lines.map((entry, idx) =>
          sanitizeSalesLineEntry(entry && typeof entry === 'object' ? (entry as Record<string, unknown>) : {}, idx)
        )
      : fallback.lines,
  };
}

export function matchDispatchIbrStatus(
  challan: Partial<DispatchRecord> | null | undefined,
  ibrLogs: Array<Partial<IbrLogRecord>>,
  ibrMtcs: Array<Partial<IbrMtcRecord>>
): { linkedLog: Partial<IbrLogRecord> | undefined; custodyMtc: Partial<IbrMtcRecord> | undefined } {
  if (!challan) return { linkedLog: undefined, custodyMtc: undefined };
  const soLower = safeLower(challan.soNo);
  const custLower = safeLower(challan.customerName);

  const linkedLog = (Array.isArray(ibrLogs) ? ibrLogs : []).find((l) => {
    if (!l) return false;
    const logOrder = safeLower(l.orderNo);
    const logClient = safeLower(l.clientName);
    if (soLower) {
      return Boolean(logOrder && logOrder === soLower);
    }
    if (custLower && logClient && logClient === custLower) return true;
    return false;
  });

  const custodyMtc = custLower
    ? (Array.isArray(ibrMtcs) ? ibrMtcs : []).find((m) => m && safeLower(m.custodyLocation) === custLower)
    : undefined;

  return { linkedLog, custodyMtc };
}
