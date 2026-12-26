import test from 'node:test';
import assert from 'node:assert/strict';
import {
  deterministicItemDefaultId,
  evaluateBomPrcIssue,
  isDiscontinuedItem,
  isLowOrShortageItem,
  isMissingHsn,
  nextSequentialCode,
  validateAndNormalizeItem,
  validateItemConfigMaster,
  validateValveBom,
} from '../src/lib/itemValidation';
import type {
  BomDefinitionRecord,
  ConfigMasterRecord,
  ItemRecord,
  PrcRecord,
  StoreTxnRecord,
} from '../src/types/erp';

function makeItem(overrides: Partial<ItemRecord> = {}): ItemRecord {
  return {
    id: 'item_1',
    itemType: 'FINISH_GOODS',
    itemCode: 'FG-101',
    itemName: 'Gate Valve 2 Inch #800',
    category: 'Gate Valve',
    groupName: 'GV-2-800',
    materialGrade: 'A105',
    uom: 'NOS',
    hsnCode: '84818030',
    gstPercent: 18,
    price: 4500,
    weightKg: 8.5,
    minStockQty: 10,
    stockQty: 25,
    wipQty: 0,
    demandQty: 0,
    poQty: 0,
    pendingQcQty: 0,
    mfgStatus: 'Regular',
    makeBrand: 'GVPL',
    packingType: 'Wooden Box',
    enquiryStatus: 'EXISTING',
    bomSummary: '',
    remark: '',
    memberUids: [],
    createdBy: 'admin',
    ...overrides,
  };
}

function makeConfig(overrides: Partial<ConfigMasterRecord> = {}): ConfigMasterRecord {
  return {
    id: 'cfg_1',
    masterType: 'ITEM_CATEGORY',
    code: 'GV',
    name: 'Gate Valve',
    parentGroup: 'NA',
    category: '',
    subtitle: '',
    refCode: '',
    entryType: '',
    symbol: 'NOS',
    ledgerName: '',
    numericA: 0,
    effectIn: '',
    colorCode: '',
    details: '',
    status: 'ACTIVE',
    memberUids: [],
    createdBy: 'admin',
    ...overrides,
  };
}

function makeBom(overrides: Partial<BomDefinitionRecord> = {}): BomDefinitionRecord {
  return {
    id: 'bom_1',
    parentItemId: 'item_1',
    parentItemCode: 'FG-101',
    parentItemName: 'Gate Valve 2 Inch #800',
    drawingNo: 'GVPL-DWG-1',
    drawingRev: 'Rev 00',
    revisionDate: '2026-01-10',
    bomLinesJson: JSON.stringify([
      {
        partCode: 'RM-101',
        partName: 'Valve Body A105',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'A105',
        qtyPerValve: 2,
        uom: 'KGS',
        unitCost: 250,
        stageUsed: 'Cutting',
        remark: '',
      },
      {
        partCode: 'RM-102',
        partName: 'Bonnet A105',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'A105',
        qtyPerValve: 1,
        uom: 'NOS',
        unitCost: 400,
        stageUsed: 'Machining',
        remark: '',
      },
    ]),
    totalEstCost: 900,
    status: 'ACTIVE',
    remark: 'Gate Valve | 2" #800 | Standard',
    memberUids: [],
    createdBy: 'admin',
    ...overrides,
  };
}

function makePrc(overrides: Partial<PrcRecord> = {}): PrcRecord {
  return {
    id: 'prc_1',
    prcNo: 'PRC-2026-01',
    prcDate: '2026-01-15',
    targetDate: '2026-01-30',
    customerName: 'Alpha Valves',
    soNo: 'SO-1',
    soDate: '2026-01-12',
    custPoNo: 'PO-1',
    productName: 'Gate Valve 2 Inch #800',
    valveCategory: 'FORGED',
    mfgRoute: 'REGULAR',
    prcType: 'REGULAR',
    batchNo: 'B1',
    heatNo: 'H1',
    qty: 10,
    completedQty: 0,
    rejectedQty: 0,
    currentStage: 'Cutting',
    pendingQcQty: 0,
    stageStockQty: 0,
    status: 'RUNNING',
    revisionNo: 'R0',
    instruction: '',
    remark: '',
    orderValue: 45000,
    memberUids: [],
    createdBy: 'admin',
    ...overrides,
  };
}

function makeStoreTxn(overrides: Partial<StoreTxnRecord> = {}): StoreTxnRecord {
  return {
    id: 'txn_1',
    txnType: 'RM_ISSUE',
    docNo: 'ISS-01',
    txnDate: '2026-01-16',
    partyName: '',
    poNo: '',
    prcNo: 'PRC-2026-01',
    challanInvNo: '',
    itemName: 'Valve Body A105',
    itemCategory: 'Raw Material',
    location: 'Main Store',
    rack: 'A-1',
    heatBatchNo: 'H1',
    qty: 20,
    returnQty: 0,
    acceptedQty: 0,
    rejectedQty: 0,
    missedQty: 0,
    scrapQty: 0,
    price: 250,
    returnable: false,
    finalStore: false,
    issuedTo: 'Shopfloor',
    status: 'COMPLETED',
    remark: 'Auto-issued from BOM GVPL-DWG-1 Rev 00',
    memberUids: [],
    createdBy: 'store',
    ...overrides,
  };
}

test('item status predicates classify discontinued, low/shortage, and missing HSN accurately', () => {
  assert.equal(isDiscontinuedItem('Discontinued'), true);
  assert.equal(isDiscontinuedItem('  discontinued '), true);
  assert.equal(isDiscontinuedItem('Regular'), false);

  assert.equal(isLowOrShortageItem(makeItem({ stockQty: 5, minStockQty: 10 })), true);
  assert.equal(isLowOrShortageItem(makeItem({ stockQty: 10, minStockQty: 10, demandQty: 20, wipQty: 5, poQty: 0 })), true);
  assert.equal(isLowOrShortageItem(makeItem({ stockQty: 20, minStockQty: 10, demandQty: 15 })), false);
  assert.equal(isLowOrShortageItem(makeItem({ itemType: 'PRODUCT_GROUP', stockQty: 0, minStockQty: 10 })), false);
  assert.equal(isLowOrShortageItem(makeItem({ mfgStatus: 'Discontinued', stockQty: 0, minStockQty: 10 })), false);

  assert.equal(isMissingHsn(makeItem({ hsnCode: '  ' })), true);
  assert.equal(isMissingHsn(makeItem({ hsnCode: '84818030' })), false);
  assert.equal(isMissingHsn(makeItem({ itemType: 'PRODUCT_GROUP', hsnCode: '' })), false);
});

test('nextSequentialCode uses max numeric suffix and avoids collisions after deletes', () => {
  assert.equal(nextSequentialCode('FG', []), 'FG-101');
  assert.equal(nextSequentialCode('FG', ['FG-101', 'FG-105', 'RM-999']), 'FG-106');
  assert.equal(nextSequentialCode('GVPL-DWG', [], 1), 'GVPL-DWG-1');
  assert.equal(nextSequentialCode('gvpl-dwg', ['GVPL-DWG-1', 'GVPL-DWG-4'], 1), 'GVPL-DWG-5');
});

test('deterministicItemDefaultId matches Android GvplItemCatalog doc IDs', () => {
  assert.equal(deterministicItemDefaultId('ITEM_CATEGORY', 'FG'), 'itm_cat_fg');
  assert.equal(deterministicItemDefaultId('SCRAP_GROUP', 'SCR-01'), 'itm_scr_01');
  assert.equal(deterministicItemDefaultId('MATERIAL_GRADE', 'A105'), 'itm_grd_a105');
  assert.equal(deterministicItemDefaultId('OTHER', 'X-1'), 'itm_cfg_x_1');
});

test('validateAndNormalizeItem validates formats, duplicates, stock lock on edit, and soft warnings', () => {
  const validRaw = makeItem();
  const ok = validateAndNormalizeItem({
    raw: validRaw,
    existingItems: [],
  });
  assert.equal(ok.isValid, true);
  assert.equal(ok.hardErrors.length, 0);
  assert.equal(ok.softWarnings.length, 0);

  const bad = validateAndNormalizeItem({
    raw: makeItem({
      itemName: 'A',
      category: '',
      hsnCode: '12',
    }),
    existingItems: [makeItem({ id: 'other', itemName: 'A', itemCode: 'FG-101' })],
    gstPercentText: '120',
    priceText: '-5',
    weightKgText: 'abc',
    minStockQtyText: '-1',
    stockQtyText: '-2',
  });
  assert.equal(bad.isValid, false);
  assert.ok(bad.hardErrors.some((e) => /Item Name is required/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Category is required/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Duplicate Item Code/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /HSN Code must be 4 to 8 digits/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /GST \(%\) cannot exceed 100%/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Rate \/ Price/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Weight \(kg\)/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Min Stock Qty/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Opening Stock Qty/i.test(e)));

  // Existing item ignores self duplicate AND locks stockQty on edit
  const existing = makeItem({ id: 'item_self', stockQty: 42 });
  const edited = validateAndNormalizeItem({
    raw: makeItem({ id: 'item_self', stockQty: 999 }),
    editingId: 'item_self',
    existingItems: [existing],
    stockQtyText: '999',
    lockStockOnEdit: true,
  });
  assert.equal(edited.isValid, true);
  assert.equal(edited.normalized.stockQty, 42);

  // Soft warnings on optional blanks
  const warn = validateAndNormalizeItem({
    raw: makeItem({
      itemCode: '',
      hsnCode: '',
      materialGrade: '',
      price: 0,
      minStockQty: 0,
      groupName: '',
      bomSummary: '',
    }),
    existingItems: [],
  });
  assert.equal(warn.isValid, true);
  assert.ok(warn.softWarnings.some((w) => /Item Code is blank/i.test(w)));
  assert.ok(warn.softWarnings.some((w) => /HSN Code is blank/i.test(w)));
  assert.ok(warn.softWarnings.some((w) => /Material Grade is blank/i.test(w)));
  assert.ok(warn.softWarnings.some((w) => /Unit Price is 0/i.test(w)));
  assert.ok(warn.softWarnings.some((w) => /Min Stock Qty is 0/i.test(w)));
  assert.ok(warn.softWarnings.some((w) => /No Product Group/i.test(w)));
});

test('validateItemConfigMaster blocks missing fields, duplicates, self-parent, and bad machine HSN/GST', () => {
  const existing = [makeConfig({ id: 'c1', masterType: 'ITEM_CATEGORY', code: 'GV', name: 'Gate Valve' })];

  const badCat = validateItemConfigMaster({
    raw: makeConfig({ masterType: 'ITEM_CATEGORY', code: '', name: 'Gate Valve', parentGroup: 'Gate Valve' }),
    existingConfigs: existing,
  });
  assert.equal(badCat.isValid, false);
  assert.ok(badCat.hardErrors.some((e) => /Category Code is required/i.test(e)));
  assert.ok(badCat.hardErrors.some((e) => /Duplicate entry/i.test(e)));
  assert.ok(badCat.hardErrors.some((e) => /own parent/i.test(e)));

  const badMachine = validateItemConfigMaster({
    raw: makeConfig({ masterType: 'MACHINE', code: '', name: 'CNC-1', ledgerName: 'ABC', refCode: '', entryType: '' }),
    existingConfigs: existing,
    gstText: '150',
  });
  assert.equal(badMachine.isValid, false);
  assert.ok(badMachine.hardErrors.some((e) => /HSN Code must be 4 to 8 digits/i.test(e)));
  assert.ok(badMachine.hardErrors.some((e) => /GST \(%\) cannot exceed 100%/i.test(e)));
  assert.ok(badMachine.softWarnings.some((w) => /Machine Code is blank/i.test(w)));
  assert.ok(badMachine.softWarnings.some((w) => /Serial No/i.test(w)));
});

test('validateValveBom checks required fields, duplicates, line numbers, cost sum, and status warnings', () => {
  const ok = validateValveBom({
    parentItemName: 'Gate Valve 2"',
    parentItemCode: 'fg-101',
    drawingNo: 'gvpl-dwg-1',
    drawingRev: 'Rev 00',
    status: 'ACTIVE',
    remark: 'Notes',
    lines: [
      {
        partCode: 'RM-1',
        partName: 'Body',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'A105',
        qtyPerValve: 2,
        uom: 'KGS',
        unitCost: 300,
        stageUsed: 'Cutting',
        remark: '',
      },
      {
        partCode: 'RM-2',
        partName: 'Stem',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'SS410',
        qtyPerValve: 1,
        uom: 'NOS',
        unitCost: 150,
        stageUsed: 'Machining',
        remark: '',
      },
    ],
    existingBoms: [],
  });
  assert.equal(ok.isValid, true);
  assert.equal(ok.normalized.totalEstCost, 750);
  assert.equal(ok.normalized.parentItemCode, 'FG-101');
  assert.equal(ok.normalized.drawingNo, 'GVPL-DWG-1');

  const existingBom = makeBom({ id: 'b_exist', drawingNo: 'GVPL-DWG-1', drawingRev: 'Rev 00' });
  const bad = validateValveBom({
    parentItemName: '',
    parentItemCode: '',
    drawingNo: 'GVPL-DWG-1',
    drawingRev: 'Rev 00',
    status: 'DRAFT',
    remark: '',
    lines: [
      {
        partCode: 'RM-1',
        partName: 'Body',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'A105',
        qtyPerValve: 0,
        uom: 'KGS',
        unitCost: -10,
        stageUsed: 'Cutting',
        remark: '',
      },
      {
        partCode: 'RM-2',
        partName: 'body',
        componentType: 'RAW_MATERIAL',
        materialGrade: 'A105',
        qtyPerValve: 1,
        uom: 'NOS',
        unitCost: 0,
        stageUsed: 'Cutting',
        remark: '',
      },
    ],
    existingBoms: [existingBom],
  });
  assert.equal(bad.isValid, false);
  assert.ok(bad.hardErrors.some((e) => /Valve Name is required/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Duplicate Drawing/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Duplicate BOM component/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Qty per Valve must be greater than 0/i.test(e)));
  assert.ok(bad.hardErrors.some((e) => /Unit Cost cannot be negative/i.test(e)));
  assert.ok(bad.softWarnings.some((w) => /DRAFT/i.test(w)));
  assert.ok(bad.softWarnings.some((w) => /0 unit cost/i.test(w)));
});

test('evaluateBomPrcIssue enforces Store RBAC, blocks obsolete/null PRC, detects duplicates and shortages', () => {
  const bom = makeBom();
  const prc = makePrc({ qty: 10 });
  const items = [
    makeItem({ id: 'rm1', itemType: 'RAW_MATERIAL', itemCode: 'RM-101', itemName: 'Valve Body A105', stockQty: 12 }),
    makeItem({ id: 'rm2', itemType: 'RAW_MATERIAL', itemCode: 'RM-102', itemName: 'Bonnet A105', stockQty: 20 }),
  ];

  const noPerm = evaluateBomPrcIssue({ bom, prc, items, storeTxns: [], hasStoreWrite: false });
  assert.equal(noPerm.canIssue, false);
  assert.match(noPerm.hardError || '', /Store write permission/i);

  const noPrc = evaluateBomPrcIssue({ bom, prc: null, items, storeTxns: [], hasStoreWrite: true });
  assert.equal(noPrc.canIssue, false);
  assert.match(noPrc.hardError || '', /PRC/i);

  const obsolete = evaluateBomPrcIssue({
    bom: makeBom({ status: 'OBSOLETE' }),
    prc,
    items,
    storeTxns: [],
    hasStoreWrite: true,
  });
  assert.equal(obsolete.canIssue, false);
  assert.match(obsolete.hardError || '', /OBSOLETE/i);

  // Stock shortage (20 req vs 12 in stock, 0 issued) must block issue
  const shortageBlock = evaluateBomPrcIssue({
    bom: makeBom({ status: 'DRAFT' }),
    prc,
    items,
    storeTxns: [],
    hasStoreWrite: true,
  });
  assert.equal(shortageBlock.canIssue, false);
  assert.equal(shortageBlock.shortageLineCount, 1);
  assert.match(shortageBlock.hardError || '', /Insufficient Store stock/i);
  assert.ok(shortageBlock.warnings.some((w) => /DRAFT/i.test(w)));

  // Partial prior RM_ISSUE (8 already issued for Valve Body -> 12 remaining <= 12 stock) allows issuing remainder
  const partialOk = evaluateBomPrcIssue({
    bom: makeBom({ status: 'DRAFT' }),
    prc,
    items,
    storeTxns: [makeStoreTxn({ itemName: 'Valve Body A105', qty: 8 })],
    hasStoreWrite: true,
  });
  assert.equal(partialOk.canIssue, true);
  assert.equal(partialOk.alreadyIssuedCount, 1);
  assert.equal(partialOk.shortageLineCount, 0);
  assert.equal(partialOk.exploded.find((r) => r.line.partName === 'Valve Body A105')?.requiredQty, 12);
  assert.equal(partialOk.exploded.find((r) => r.line.partName === 'Bonnet A105')?.requiredQty, 10);
  assert.ok(partialOk.warnings.some((w) => /Previous RM_ISSUE qty/i.test(w)));

  // Already fully issued must block repeat BOM auto-issue
  const fullBlock = evaluateBomPrcIssue({
    bom: makeBom(),
    prc,
    items,
    storeTxns: [
      makeStoreTxn({ id: 't1', itemName: 'Valve Body A105', qty: 20 }),
      makeStoreTxn({ id: 't2', itemName: 'Bonnet A105', qty: 10 }),
    ],
    hasStoreWrite: true,
  });
  assert.equal(fullBlock.canIssue, false);
  assert.match(fullBlock.hardError || '', /already fully issued/i);
});
