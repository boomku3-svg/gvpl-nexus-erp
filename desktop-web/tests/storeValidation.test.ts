import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildStoreRbacCapabilities,
  evaluatePoStatusAfterGrn,
  isPoEligibleForGrn,
  isStockVerificationPosted,
  validateGateAuditScrapInput,
  validateGrnAgainstPoStrict,
  validateOpeningStockInput,
  validateIssueItemType,
  validateStockVerificationInput,
  validateStoreGrnInput,
  validateStoreLocationInput,
  validateStorePurchaseRequestInput,
  validateStoreReturnInput,
  validateStoreStockIssue,
} from '../src/lib/storeValidation';
import { serializePurchaseLineItems, type PurchaseLineItem } from '../src/data/purchaseCatalog';
import { computeBatchStockForItem, serializeStoreLineItems } from '../src/data/storeCatalog';
import { computeExpectedStockByItem } from '../src/lib/itemCountersSync';
import type {
  GateAndAuditRecord,
  ItemRecord,
  PurchaseDocRecord,
  StoreTxnRecord,
} from '../src/types/erp';

function makeItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'item_1',
    itemType: 'RAW_MATERIAL',
    itemCode: 'RM-001',
    itemName: 'A105 Forged Body 2 Inch',
    category: 'Forging',
    groupName: 'Valve Body',
    materialGrade: 'ASTM A105',
    uom: 'NOS',
    hsnCode: '7307',
    gstPercent: 18,
    price: 1200,
    weightKg: 2.5,
    minStockQty: 5,
    stockQty: 25,
    wipQty: 0,
    demandQty: 0,
    poQty: 0,
    pendingQcQty: 0,
    mfgStatus: 'READY',
    makeBrand: 'GVPL',
    packingType: 'BOX',
    bomSummary: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makePoLine(overrides: Partial<PurchaseLineItem> = {}): PurchaseLineItem {
  return {
    id: 'pl_1',
    itemType: 'Raw Material',
    itemName: 'A105 Forged Body 2 Inch',
    hsnCode: '7307',
    materialGrade: 'ASTM A105',
    uom: 'NOS',
    qty: 20,
    receiveQty: 5,
    rate: 1200,
    discountPercent: 0,
    gstPercent: 18,
    deliveryDate: '25-05-2026',
    remark: '',
    shortClosed: false,
    ...overrides,
  };
}

function makePo(overrides: Partial<PurchaseDocRecord> = {}): PurchaseDocRecord {
  const lines = [makePoLine()];
  return {
    id: 'po_1',
    docType: 'PO',
    docNo: 'PO/26-27/001',
    docDate: '20-05-2026',
    deliveryDate: '25-05-2026',
    partyName: 'Bharat Forge & Castings',
    gstin: '24AAACB1234F1Z5',
    refNo: '',
    refDate: '',
    indentRefNo: '',
    deliveryAddress: '',
    deliveryPincode: '',
    itemName: 'A105 Forged Body 2 Inch',
    uom: 'NOS',
    orderQty: 20,
    receiveQty: 5,
    pendingQty: 15,
    rate: 1200,
    discount: 0,
    cgstPercent: 9,
    sgstPercent: 9,
    igstPercent: 0,
    tcsPercent: 0,
    tcsAmount: 0,
    tdsPercent: 0,
    tdsAmount: 0,
    roundOff: 0,
    subTotal: 24000,
    netAmount: 28320,
    leadTimeDays: 7,
    moq: 1,
    quotNo: '',
    quotDate: '',
    feasible: '',
    quotRemark: '',
    termsText: '',
    status: 'APPROVED',
    lineItemsText: serializePurchaseLineItems(lines),
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeTxn(overrides: Partial<StoreTxnRecord> = {}): StoreTxnRecord {
  return {
    id: 'txn_1',
    txnType: 'GRN',
    docNo: 'GI/26-27/001',
    txnDate: '20-05-2026',
    grnType: 'Purchase',
    partyName: 'Bharat Forge & Castings',
    poNo: 'PO/26-27/001',
    prcNo: '',
    challanInvNo: 'CH-101',
    challanInvDate: '20-05-2026',
    itemName: 'A105 Forged Body 2 Inch',
    itemCategory: 'RAW_MATERIAL',
    uom: 'NOS',
    location: 'Raw Material Area',
    rack: 'RM A-1',
    heatBatchNo: 'HT-101',
    qty: 10,
    returnQty: 0,
    acceptedQty: 0,
    rejectedQty: 0,
    missedQty: 0,
    scrapQty: 0,
    returnedDate: '',
    stockBefore: 0,
    price: 1200,
    returnable: false,
    finalStore: false,
    issuedTo: '',
    lineItemsText: '',
    status: 'COMPLETED',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeGateAudit(overrides: Partial<GateAndAuditRecord> = {}): GateAndAuditRecord {
  return {
    id: 'ga_1',
    recordType: 'GATE_INWARD',
    docNo: 'GE/26-27/001',
    entryDate: '20-05-2026',
    entryTime: '09:30',
    partyName: 'Bharat Forge & Castings',
    vehicleNo: 'GJ03AB1234',
    driverName: 'Ramesh',
    driverPhone: '9876543210',
    lrNo: 'LR-1',
    refDocNo: 'CH-1',
    itemName: 'A105 Forged Body 2 Inch',
    alloyGrade: 'ASTM A105',
    qty: 10,
    uom: 'NOS',
    grossWeightKg: 100,
    tareWeightKg: 20,
    netWeightKg: 80,
    ratePerUnit: 50,
    totalValue: 4000,
    expectedReturnDate: '25-05-2026',
    actualReturnDate: '',
    systemQty: 25,
    physicalQty: 24,
    varianceQty: -1,
    approvalStatus: 'NA',
    approvedBy: '',
    status: 'IN_PLANT',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

test('isPoEligibleForGrn allows only Approved POs with open non-short-closed pending quantity', () => {
  const openLine = makePoLine({ qty: 20, receiveQty: 5, shortClosed: false });
  const closedLine = makePoLine({ id: 'pl_2', qty: 10, receiveQty: 2, shortClosed: true });

  assert.equal(isPoEligibleForGrn(makePo({ status: 'APPROVED' }), [openLine]), true);
  assert.equal(isPoEligibleForGrn(makePo({ status: 'PENDING' }), [openLine]), false);
  assert.equal(isPoEligibleForGrn(makePo({ status: 'REJECTED' }), [openLine]), false);
  assert.equal(isPoEligibleForGrn(makePo({ status: 'SHORT_CLOSE' }), [openLine]), false);
  assert.equal(isPoEligibleForGrn(makePo({ status: 'APPROVED' }), [closedLine]), false);
});

test('validateStoreGrnInput enforces Approved POs, duplicate doc numbers, edit-aware PO caps, and status transitions', () => {
  const po = makePo({ status: 'APPROVED' });
  const poLines = [makePoLine({ qty: 20, receiveQty: 15, shortClosed: false })];
  const existingGrn = makeTxn({
    id: 'grn_existing',
    docNo: 'GI/26-27/001',
    poNo: po.docNo,
    qty: 15,
    lineItemsText: serializeStoreLineItems([
      {
        id: 'sln_1',
        poNo: po.docNo,
        itemName: 'A105 Forged Body 2 Inch',
        qty: 15,
        price: 1200,
        heatBatchNo: 'HT-1',
        location: 'Raw Material Area',
        rack: 'RM A-1',
        remark: '',
      },
    ]),
  });

  const pendingPoErr = validateGrnAgainstPoStrict({
    lines: [{ itemName: 'A105 Forged Body 2 Inch', qty: 5 }],
    po: makePo({ status: 'PENDING' }),
    poLines,
  });
  assert.ok(pendingPoErr?.includes('Approved POs only'));

  const overErr = validateGrnAgainstPoStrict({
    lines: [{ itemName: 'A105 Forged Body 2 Inch', qty: 8 }],
    po,
    poLines,
    existingGrns: [existingGrn],
  });
  assert.ok(overErr?.includes('exceeds PO'));

  // Editing existing 15-qty GRN grants credit back so modifying to 18 (5 pending + 15 credit = 20 max) succeeds
  const editOk = validateGrnAgainstPoStrict({
    lines: [{ itemName: 'A105 Forged Body 2 Inch', qty: 18 }],
    po,
    poLines,
    existingGrns: [existingGrn],
    excludeGrnId: 'grn_existing',
  });
  assert.equal(editOk, null);

  // Duplicate GRN No. check
  const dupErr = validateStoreGrnInput({
    docNo: 'GI/26-27/001',
    txnDate: '21-05-2026',
    challanInvNo: 'CH-102',
    lines: [{ itemName: 'A105 Forged Body 2 Inch', qty: 2, price: 1200 }],
    po,
    poLines,
    existingTxns: [existingGrn],
  });
  assert.ok(dupErr?.includes('already exists'));

  // Reverting a COMPLETED PO back to APPROVED if a GRN is deleted/edited down
  assert.equal(
    evaluatePoStatusAfterGrn({
      po: makePo({ status: 'COMPLETED' }),
      updatedLines: [makePoLine({ qty: 20, receiveQty: 12, shortClosed: false })],
      totalOrder: 20,
      totalPending: 8,
    }),
    'APPROVED'
  );
  assert.equal(
    evaluatePoStatusAfterGrn({
      po: makePo({ status: 'APPROVED' }),
      updatedLines: [makePoLine({ qty: 20, receiveQty: 20, shortClosed: false })],
      totalOrder: 20,
      totalPending: 0,
    }),
    'COMPLETED'
  );
});

test('validateStoreStockIssue hard-blocks zero stock, batch over-issue, and credits edited lines', () => {
  const zeroItem = makeItem({ id: 'it_zero', itemName: 'SS316 Bar 25mm', stockQty: 0 });
  const liveItem = makeItem({ id: 'it_live', itemName: 'A105 Forged Body 2 Inch', stockQty: 10 });

  const grnBatchA = makeTxn({
    id: 'grn_a',
    txnType: 'GRN',
    docNo: 'GI/26-27/001',
    itemName: 'A105 Forged Body 2 Inch',
    heatBatchNo: 'HT-A',
    rack: 'RM A-1',
    qty: 6,
  });
  const grnBatchB = makeTxn({
    id: 'grn_b',
    txnType: 'GRN',
    docNo: 'GI/26-27/002',
    itemName: 'A105 Forged Body 2 Inch',
    heatBatchNo: 'HT-B',
    rack: 'RM A-2',
    qty: 4,
  });
  const existingIssue = makeTxn({
    id: 'isu_1',
    txnType: 'RM_ISSUE',
    docNo: 'ISU/26-27/001',
    itemName: 'A105 Forged Body 2 Inch',
    heatBatchNo: 'HT-A',
    rack: 'RM A-1',
    qty: 4,
    returnQty: 0,
    lineItemsText: serializeStoreLineItems([
      {
        id: 'sln_1',
        itemName: 'A105 Forged Body 2 Inch',
        qty: 4,
        price: 0,
        heatBatchNo: 'HT-A',
        location: 'Raw Material Area',
        rack: 'RM A-1',
        remark: '',
      },
    ]),
  });

  // 0-stock block
  const zeroErr = validateStoreStockIssue({
    txnType: 'RM_ISSUE',
    entries: [{ itemName: 'SS316 Bar 25mm', qty: 1 }],
    items: [zeroItem, liveItem],
    storeTxns: [grnBatchA, grnBatchB],
  });
  assert.ok(zeroErr?.includes('available balance is 0'));

  // Batch cap block: HT-A had 6 inward - 4 issued = 2 left
  const batchErr = validateStoreStockIssue({
    txnType: 'OUT_CHALLAN',
    entries: [{ itemName: 'A105 Forged Body 2 Inch', qty: 4, heatBatchNo: 'HT-A', rack: 'RM A-1' }],
    items: [liveItem],
    storeTxns: [grnBatchA, grnBatchB, existingIssue],
  });
  assert.ok(batchErr?.includes('Batch "HT-A"'));

  // Editing isu_1 grants back its 4 qty -> 2 + 4 = 6 allowed
  const editOk = validateStoreStockIssue({
    txnType: 'RM_ISSUE',
    entries: [{ itemName: 'A105 Forged Body 2 Inch', qty: 6, heatBatchNo: 'HT-A', rack: 'RM A-1' }],
    items: [liveItem],
    storeTxns: [grnBatchA, grnBatchB, existingIssue],
    excludeTxnId: 'isu_1',
  });
  assert.equal(editOk, null);
});

test('pending vs posted STOCK_VERIFICATION affects expected stock and batch stock only when approved', () => {
  const item = makeItem({ itemName: 'A105 Forged Body 2 Inch', stockQty: 10 });
  const grn = makeTxn({ id: 'g1', txnType: 'GRN', qty: 10, heatBatchNo: 'HT-1', rack: 'RM A-1' });
  const pendingSv = makeTxn({
    id: 'sv_1',
    txnType: 'STOCK_VERIFICATION',
    docNo: 'SV/26-27/001',
    qty: 25,
    stockBefore: 10,
    heatBatchNo: 'HT-1',
    rack: 'RM A-1',
    status: 'PENDING',
  });

  assert.equal(isStockVerificationPosted(pendingSv), false);
  assert.equal(isStockVerificationPosted({ ...pendingSv, status: 'PENDING_APPROVAL' }), false);
  const stocksPending = computeExpectedStockByItem([grn, pendingSv]);
  assert.equal(stocksPending.get('a105 forged body 2 inch'), 10);
  const batchesPending = computeBatchStockForItem('A105 Forged Body 2 Inch', [grn, pendingSv], [item]);
  assert.equal(batchesPending[0]?.stockQty, 10);

  const verifiedSv = { ...pendingSv, status: 'VERIFIED' };
  assert.equal(isStockVerificationPosted(verifiedSv), true);
  assert.equal(isStockVerificationPosted({ ...pendingSv, status: 'APPROVED' }), true);
  const stocksVerified = computeExpectedStockByItem([grn, verifiedSv]);
  assert.equal(stocksVerified.get('a105 forged body 2 inch'), 25);
});

test('validates Store locations, returns, PRs, Opening Stock, verifications, Gate/Audit/Scrap, and RBAC', () => {
  const existingLoc = makeTxn({
    id: 'loc_1',
    txnType: 'STORE_LOCATION',
    docNo: 'LOC/26-27/001',
    itemName: 'Main Store',
    location: 'Raw Material Area',
    rack: 'RM A-1',
  });
  assert.ok(
    validateStoreLocationInput({
      docNo: 'LOC/26-27/002',
      areaName: 'Raw Material Area',
      rack: 'rm a-1',
      existingTxns: [existingLoc],
    })?.includes('already exists')
  );

  assert.ok(
    validateStoreReturnInput({
      returnedQty: 3,
      previouslyReturned: 2,
      originalQty: 4,
      txnDate: '20-05-2026',
      returnedDate: '22-05-2026',
    })?.includes('exceeds pending returnable balance')
  );
  assert.ok(
    validateStoreReturnInput({
      returnedQty: 1,
      previouslyReturned: 0,
      originalQty: 4,
      txnDate: '20-05-2026',
      returnedDate: '19-05-2026',
    })?.includes('earlier than Issue Date')
  );

  assert.ok(
    validateStorePurchaseRequestInput({
      docNo: 'IND/26-27/001',
      docDate: '20-05-2026',
      deliveryDate: '18-05-2026',
      lines: [{ itemName: 'A105 Forged Body 2 Inch', qty: 5 }],
      existingPurchaseDocs: [],
    })?.includes('earlier than Request Date')
  );

  assert.ok(
    validateStockVerificationInput({
      docNo: 'SV/26-27/001',
      txnDate: '20-05-2026',
      itemName: 'A105 Forged Body 2 Inch',
      physicalQty: -2,
      existingTxns: [],
    })?.includes('cannot be negative')
  );

  assert.ok(
    validateOpeningStockInput({
      docNo: 'OP/26-27/001',
      txnDate: '20-05-2026',
      itemName: 'A105 Forged Body 2 Inch',
      qty: 10,
      price: 100,
      existingTxns: [],
      isAdmin: false,
    })?.includes('Only Admin')
  );

  assert.ok(
    validateGateAuditScrapInput({
      record: makeGateAudit({ recordType: 'SCRAP_REGISTER', grossWeightKg: 50, tareWeightKg: 60 }),
      existingRecords: [],
    })?.includes('cannot exceed Gross weight')
  );
  assert.ok(
    validateGateAuditScrapInput({
      record: makeGateAudit({ id: 'aud_1', recordType: 'STOCK_AUDIT', approvalStatus: 'APPROVED', systemQty: 10, physicalQty: 12 }),
      existingRecords: [makeGateAudit({ id: 'aud_1', recordType: 'STOCK_AUDIT', approvalStatus: 'APPROVED' })],
    })?.includes('already APPROVED')
  );

  const nonAdminCaps = buildStoreRbacCapabilities({ isAdmin: false, canWrite: true, canModify: true, canDelete: false });
  assert.equal(nonAdminCaps.canWriteStore, true);
  assert.equal(nonAdminCaps.canManageOpeningStock, false);
  assert.equal(nonAdminCaps.canApproveStockAdjustment, false);
  assert.equal(nonAdminCaps.canOverrideCompletedInspection, false);
  assert.equal(nonAdminCaps.canLoadStoreDefaults, false);
});

test('validateIssueItemType allows PACKING_MATERIAL and PRC BOM CONSUMABLE for RM_ISSUE while blocking FINISH_GOODS', () => {
  const rm = makeItem({ id: 'i_rm', itemType: 'RAW_MATERIAL', itemName: 'SS 316 Bar' });
  const sf = makeItem({ id: 'i_sf', itemType: 'SEMI_FINISH', itemName: 'Machined Bonnet' });
  const pkg = makeItem({ id: 'i_pk', itemType: 'PACKING_MATERIAL', itemName: 'Export Plywood Box' });
  const cons = makeItem({ id: 'i_cn', itemType: 'CONSUMABLE', itemName: 'Carbide Insert' });
  const bomCons = makeItem({ id: 'i_bc', itemType: 'CONSUMABLE', itemName: 'PTFE Gland Packing' });
  const fg = makeItem({ id: 'i_fg', itemType: 'FINISH_GOODS', itemName: '15MM Gate Valve' });
  const prcRequiredMaterialNames = new Set(['ss 316 bar', 'ptfe gland packing']);

  assert.equal(validateIssueItemType({ txnType: 'RM_ISSUE', item: rm, prcRequiredMaterialNames }), null);
  assert.equal(validateIssueItemType({ txnType: 'RM_ISSUE', item: sf, prcRequiredMaterialNames }), null);
  assert.equal(validateIssueItemType({ txnType: 'RM_ISSUE', item: pkg, prcRequiredMaterialNames }), null);
  assert.equal(validateIssueItemType({ txnType: 'RM_ISSUE', item: bomCons, prcRequiredMaterialNames }), null);
  assert.match(
    validateIssueItemType({ txnType: 'RM_ISSUE', item: cons, prcRequiredMaterialNames }) || '',
    /Required Materials/
  );
  assert.match(
    validateIssueItemType({ txnType: 'RM_ISSUE', item: fg, prcRequiredMaterialNames }) || '',
    /Finished Goods/
  );

  assert.equal(validateIssueItemType({ txnType: 'TOOL_ISSUE', item: cons, prcRequiredMaterialNames }), null);
  assert.match(
    validateIssueItemType({ txnType: 'TOOL_ISSUE', item: rm, prcRequiredMaterialNames }) || '',
    /Consumable/
  );
  assert.match(
    validateIssueItemType({ txnType: 'TOOL_ISSUE', item: pkg, prcRequiredMaterialNames }) || '',
    /Consumable/
  );
});
