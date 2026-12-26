import test from 'node:test';
import assert from 'node:assert/strict';

import {
  matchDispatchIbrStatus,
  safeBool,
  safeInt,
  safeJsonArray,
  safeLower,
  safeNum,
  safeStr,
  sanitizeChallanDraft,
  sanitizeFirestoreDoc,
  sanitizePackingDraft,
  sanitizeSalesDocDraft,
} from '../src/lib/cloudSanitizer';
import {
  buildOrderMonitorLines,
  effectiveDispatchType,
  nextDispatchDocNo,
  parseSalesLines,
} from '../src/lib/salesHelpers';
import {
  buildUnifiedIbrOrders,
  canDeleteIbrMtc,
  canEditIbrMtc,
  evaluateSalesOrderLineIbr,
  isDispatchChallanIbr,
  isItemRecordIbr,
  isPrcIbr,
  isStoreOrQcIbr,
  matchIbrForOrderLine,
  parseIbrOrderSpec,
  validateIbrRelease,
} from '../src/lib/ibrEngine';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  computeStageBoardCards,
  parsePrcProcessRoute,
  parsePrcRequiredMaterials,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
} from '../src/data/productionCatalog';
import {
  buildDefaultWorkbench,
  resolveWorkbenchForProduct,
  serializeItemWorkbench,
  workbenchParamsToQcRows,
} from '../src/lib/itemWorkbench';
import {
  computeBatchStockForItem,
  computeItemHistoryLedger,
  serializeStoreLineItems,
} from '../src/data/storeCatalog';
import {
  buildLanguageDirective,
  buildScreenCopilotSystemInstruction,
  buildSystemInstruction,
  buildTurnOverrideHeader,
} from '../src/lib/geminiAi';
import { AI_POWER_COMMANDS } from '../src/data/aiKnowledgeCatalog';
import {
  buildRolePermissionPreset,
  GENERAL_PERMISSION_MODULES,
  hasPermission,
  REPORT_PERMISSION_MODULES,
} from '../src/data/userMasterCatalog';
import {
  ERP_CONSTANTS,
  FIRESTORE_COLLECTIONS,
  type BomDefinitionRecord,
  type ConfigMasterRecord,
  type DispatchRecord,
  type IbrLogRecord,
  type IbrMtcRecord,
  type ItemRecord,
  type PrcRecord,
  type ProcessLogRecord,
  type SalesDocRecord,
  type StoreTxnRecord,
  type WorkspaceMember,
} from '../src/types/erp';

test('Delivery Challan IBR match never throws on missing/null orderNo or clientName', () => {
  const partialChallan = {
    id: 'dc-1',
    dispatchNo: 'DC/25-26/001',
    soNo: undefined,
    customerName: 'Apex Valves',
  } as Partial<DispatchRecord>;

  const malformedLogs = [
    { id: 'log-1', mtcId: 'm1', mtcNo: 'MTC-001', status: 'MTC SENT' }, // missing orderNo & clientName
    { id: 'log-2', mtcId: 'm2', mtcNo: 'MTC-002', orderNo: null as unknown as string, clientName: '   ' },
    { id: 'log-3', mtcId: 'm3', mtcNo: 'MTC-003', orderNo: 'SO/25-26/009', clientName: '  apex valves  ', status: 'INSPECTION OK' },
  ] as Array<Partial<IbrLogRecord>>;

  const malformedMtcs = [
    { id: 'm1', no: 'GVPL/IBR/01', custodyLocation: null as unknown as string },
    { id: 'm3', no: 'GVPL/IBR/03', custodyLocation: 'APEX VALVES ' },
  ] as Array<Partial<IbrMtcRecord>>;

  const { linkedLog, custodyMtc } = matchDispatchIbrStatus(partialChallan, malformedLogs, malformedMtcs);
  assert.equal(linkedLog?.mtcNo, 'MTC-003');
  assert.equal(custodyMtc?.no, 'GVPL/IBR/03');

  const nullResult = matchDispatchIbrStatus(null, malformedLogs, malformedMtcs);
  assert.equal(nullResult.linkedLog, undefined);
  assert.equal(nullResult.custodyMtc, undefined);
});

test('sanitizeFirestoreDoc cleans corrupted DISPATCHES, IBR_MTCS, IBR_LOGS, and PURCHASE_ORDERS records', () => {
  const badDispatch = sanitizeFirestoreDoc<DispatchRecord>(FIRESTORE_COLLECTIONS.DISPATCHES, 'dc-bad', {
    dispatchNo: null,
    boxCount: '7',
    totalQty: '12.5',
    itemsJson: '{broken json',
    batchDetailsJson: [{ batchNo: 'B1', boxQty: 2 }],
    memberUids: ['u1', 999, null],
  });
  assert.equal(badDispatch.hadFixes, true);
  assert.equal(badDispatch.doc.id, 'dc-bad');
  assert.equal(badDispatch.doc.boxCount, 7);
  assert.equal(badDispatch.doc.totalQty, 12.5);
  assert.equal(badDispatch.doc.itemsJson, '[]');
  assert.ok(badDispatch.doc.batchDetailsJson.startsWith('['));
  assert.deepEqual(badDispatch.doc.memberUids, ['u1']);

  const badMtc = sanitizeFirestoreDoc<IbrMtcRecord>(FIRESTORE_COLLECTIONS.IBR_MTCS, 'mtc-bad', {
    qty: '10',
    used: 'NaN',
    pinned: 'true',
    custodyLocation: undefined,
    remarksJson: 'not-json',
  });
  assert.equal(badMtc.hadFixes, true);
  assert.equal(badMtc.doc.qty, 10);
  assert.equal(badMtc.doc.used, 0);
  assert.equal(badMtc.doc.pinned, true);
  assert.equal(badMtc.doc.custodyLocation, 'OFFICE');
  assert.equal(badMtc.doc.remarksJson, '[]');

  const badLog = sanitizeFirestoreDoc<IbrLogRecord>(FIRESTORE_COLLECTIONS.IBR_LOGS, 'log-bad', {
    orderNo: null,
    clientName: undefined,
    qty: '3.5',
  });
  assert.equal(badLog.hadFixes, true);
  assert.equal(badLog.doc.orderNo, '');
  assert.equal(badLog.doc.clientName, '');
  assert.equal(badLog.doc.qty, 3.5);

  const legacyPo = sanitizeFirestoreDoc<Record<string, unknown>>(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, 'po-1', {
    docNo: 'PO/001',
    feasible: true,
    remarksJson: '[corrupt',
  });
  assert.equal(legacyPo.doc.feasible, 'YES');
  assert.equal(legacyPo.doc.remarksJson, '[]');
});

test('Draft sanitizers protect Delivery Challan, Packing, and Sales Doc forms from corrupted localStorage', () => {
  const fallbackChallan = {
    dispatchNo: 'DC/25-26/001',
    dispatchDate: '2026-01-01',
    customerName: '',
    customerGstin: '',
    soNo: '',
    poNo: '',
    poDate: '',
    transportName: 'CHAUDHARY PARCEL',
    vehicleNo: '',
    lrNo: '',
    boxCount: '1',
    shipTo: '',
    remark: '',
    status: 'DISPATCHED' as const,
    creditOverrideApproved: false,
    lines: [],
    batches: [],
  };
  const restored = sanitizeChallanDraft(
    {
      dispatchNo: 101,
      customerName: 'Thermax Ltd',
      status: 'INVALID_STATUS',
      lines: 'corrupt-string',
      batches: null,
    },
    fallbackChallan
  );
  assert.equal(restored.dispatchNo, '101');
  assert.equal(restored.customerName, 'Thermax Ltd');
  assert.equal(restored.status, 'DISPATCHED');
  assert.deepEqual(restored.lines, []);
  assert.deepEqual(restored.batches, []);

  const fallbackPack = {
    dispatchNo: 'PP/25-26/001',
    dispatchDate: '2026-01-01',
    prcNo: '',
    customerName: '',
    productName: '',
    totalQty: '0',
    boxCount: '1',
    qtyPerBox: '0',
    packingMaterial: 'Box',
    packingStandard: '',
    netWeightKg: '0',
    grossWeightKg: '0',
    status: 'PACKED' as const,
    remark: '',
  };
  const packOut = sanitizePackingDraft(['not-an-object'], fallbackPack);
  assert.equal(packOut.dispatchNo, 'PP/25-26/001');

  const fallbackDoc = {
    docNo: 'SO/25-26/001',
    docDate: '2026-01-01',
    revNo: '00',
    customerName: '',
    customerGstin: '',
    currency: 'INR',
    gstType: 'LOCAL' as const,
    refNo: '',
    refDate: '',
    deliveryDate: '',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'PENDING' as const,
    status: 'PENDING' as const,
    freightAmount: '0',
    packingAmount: '0',
    roundOffAmount: '0',
    termsAndConditions: '',
    remark: '',
    specialRequirements: [],
    customSpecNote: '',
    creditOverrideApproved: false,
    lines: [],
  };
  const docOut = sanitizeSalesDocDraft({ gstType: 'BAD', specialRequirements: 'bad' }, fallbackDoc);
  assert.equal(docOut.gstType, 'LOCAL');
  assert.deepEqual(docOut.specialRequirements, []);
});

test('Sales helpers handle malformed itemsJson, pre-parsed arrays, and monitor order matching safely', () => {
  assert.deepEqual(parseSalesLines('{bad json'), []);
  const fromArray = parseSalesLines([{ itemName: '15mm Gate Valve 800#', qty: 4, price: 250 }]);
  assert.equal(fromArray.length, 1);
  assert.equal(fromArray[0].qty, 4);

  assert.equal(effectiveDispatchType({ dispatchNo: 'PP/25-26/002' }), 'PACKING');
  assert.equal(effectiveDispatchType(undefined), 'DELIVERY_CHALLAN');
  assert.equal(nextDispatchDocNo('DC', '25-26', []), 'DC/25-26/1');

  const orders: SalesDocRecord[] = [
    {
      id: 'so-1',
      docType: 'SALES_ORDER',
      docNo: 'SO/25-26/010',
      docDate: '2026-01-05',
      revNo: '00',
      customerName: 'BHEL',
      customerGstin: '',
      currency: 'INR',
      gstType: 'INTERSTATE',
      refNo: 'PO-9',
      refDate: '',
      deliveryDate: '2026-02-01',
      sourceDocId: '',
      sourceDocNo: '',
      feasibleStatus: 'FEASIBLE',
      status: 'APPROVED',
      itemsJson: JSON.stringify([{ itemName: '15mm Gate Valve A105 FB', qty: 10, price: 1200 }]),
      subTotal: 12000,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: 0,
      sgstAmount: 0,
      igstAmount: 0,
      roundOffAmount: 0,
      netAmount: 12000,
      termsAndConditions: '',
      approvedBy: '',
      approvedDate: '',
      createdByName: '',
      updatedByName: '',
      remark: '',
    },
  ];

  const rows = buildOrderMonitorLines(
    orders,
    [{ itemName: undefined as unknown as string, stockQty: 2 }],
    [{ prcNo: 'PRC-1', soNo: 'SO/25-26/010', productName: '15mm Gate Valve A105 FB', status: 'RUNNING', qty: 3 }],
    [{ recordType: 'DELIVERY_CHALLAN', soNo: 'SO/25-26/010', itemsJson: JSON.stringify([{ itemName: '15mm Gate Valve A105 FB', qty: 4 }]) }]
  );
  assert.equal(rows.length, 1);
  assert.equal(rows[0].pendingQty, 6);
  assert.equal(rows[0].wipQty, 3);
});

test('IBR size ladder, client lock, and edit/delete guardrails enforce business rules', () => {
  const spec = parseIbrOrderSpec('15mm Gate Valve 800# A105 FB');
  assert.equal(spec.nominalSizeMm, 15);
  assert.equal(spec.calculatedForgingMm, 20);
  assert.equal(spec.materialKey, 'A105');

  const mtcs: IbrMtcRecord[] = [
    {
      id: 'm1',
      no: 'GVPL/IBR/25/01',
      certDate: '2026-01-01',
      heatNo: 'H-101',
      material: 'ASTM A105',
      invoiceNo: 'INV-1',
      qty: 10,
      used: 2,
      description: '20mm Body & Bonnet',
      custodyLocation: 'OFFICE',
      clientLock: 'BHEL',
      pinned: false,
      remarksJson: '[]',
      docsJson: '[]',
    },
    {
      id: 'm2',
      no: 'GVPL/IBR/25/02',
      certDate: '2026-01-02',
      heatNo: 'H-102',
      material: 'ASTM A105',
      invoiceNo: 'INV-2',
      qty: 5,
      used: 0,
      description: '20mm Body & Bonnet',
      custodyLocation: 'OFFICE',
      clientLock: '',
      pinned: true,
      remarksJson: '[]',
      docsJson: '[]',
    },
  ];

  // Locked MTC for BHEL cannot match Reliance
  const relMatch = matchIbrForOrderLine('15mm Gate Valve 800# A105 FB', 'Reliance', 8, mtcs);
  assert.equal(relMatch.totalAvailable, 5);
  assert.equal(relMatch.statusLabel, 'Partial Stock');

  const lockedRelease = validateIbrRelease(mtcs[0], 'Reliance', 1);
  assert.equal(lockedRelease.ok, false);

  const validRelease = validateIbrRelease(mtcs[0], 'BHEL', 4);
  assert.equal(validRelease.ok, true);
  assert.equal(validRelease.assignedStatus, 'MTC SEND PENDING');

  assert.equal(canEditIbrMtc(mtcs[0], [], true).allowed, false);
  assert.equal(canEditIbrMtc(mtcs[1], [], true).allowed, true);
  assert.equal(
    canDeleteIbrMtc(mtcs[1], [{ id: 'l1', mtcId: 'm2', mtcNo: 'GVPL/IBR/25/02', logDate: '2026-01-03', clientName: 'X', orderNo: 'O1', srNo: '1', qty: 1, status: 'OK', sentDate: '', insDate: '', insNo: '', sourceModule: 'QUALITY_IBR' }], []).allowed,
    false
  );
  assert.equal(
    canDeleteIbrMtc(mtcs[1], [], [{ id: 'mv1', mtcId: 'm2', mtcNo: 'GVPL/IBR/25/02', recNo: 'R1', invoiceNo: 'I1', clientName: 'X', poNo: 'P1', poDate: '', dispatchDate: '2026-01-03', returned: false, returnDate: '' }]).allowed,
    false
  );
});

test('Low-level coercion primitives never throw on NaN, objects, or malformed JSON', () => {
  assert.equal(safeStr(undefined, 'd'), 'd');
  assert.equal(safeLower(null), '');
  assert.equal(safeNum(Number.NaN, 5), 5);
  assert.equal(safeInt('42.9'), 42);
  assert.equal(safeBool('YES'), true);
  assert.deepEqual(safeJsonArray('{invalid'), []);
});

test('Strict IBR order filter excludes commercial valves, negations, and substring traps while isolating mixed IBR lines', () => {
  const ibrItemMaster: ItemRecord = {
    id: 'item-ibr-1',
    itemCode: 'GV-25-IBR',
    itemName: '25mm Globe Valve 800#',
    category: 'IBR Valves',
    materialGrade: 'ASTM A105',
    stockQty: 0,
  };
  const commItemMaster: ItemRecord = {
    id: 'item-comm-1',
    itemCode: 'GV-15-STD',
    itemName: '15mm Gate Valve 800# A105 FB',
    category: 'Forged Valves',
    materialGrade: 'ASTM A105',
    stockQty: 10,
  };
  const items = [ibrItemMaster, commItemMaster];

  const makeSo = (overrides: Partial<SalesDocRecord>): SalesDocRecord => ({
    id: 'so-x',
    docType: 'SALES_ORDER',
    docNo: 'SO/26-27/001',
    docDate: '2026-04-10',
    revNo: '00',
    customerName: 'Thermax Ltd',
    customerGstin: '',
    currency: 'INR',
    gstType: 'INTERSTATE',
    refNo: 'PO-1',
    refDate: '2026-04-09',
    deliveryDate: '2026-05-01',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'FEASIBLE',
    status: 'APPROVED',
    itemsJson: '[]',
    subTotal: 0,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 0,
    sgstAmount: 0,
    igstAmount: 0,
    roundOffAmount: 0,
    netAmount: 0,
    termsAndConditions: '',
    approvedBy: '',
    approvedDate: '',
    createdByName: '',
    updatedByName: '',
    remark: '',
    ...overrides,
  });

  // 1. Standard commercial forged valve & substring/negation traps must NOT appear in IBR Orders
  const commercialSo = makeSo({
    id: 'so-comm',
    docNo: 'SO/26-27/100',
    itemsJson: JSON.stringify([
      { itemName: '15mm Gate Valve 800# A105 FB', qty: 10, price: 1000 },
      { itemName: '25mm Calibration Block', qty: 2, price: 500 },
      { itemName: 'Fibre Reinforced Gasket', qty: 5, price: 200 },
      { itemName: '15mm Non-IBR Gate Valve A105', qty: 4, price: 900 },
    ]),
  });

  // 2. Mixed SO with SO-level IBR tag + one IBR item + one normal A105 item -> ONLY the IBR item included
  const mixedSo = makeSo({
    id: 'so-mixed',
    docNo: 'SO/26-27/101',
    termsAndConditions: '/*GVPL_META*/{"specialRequirements":["IBR Certificate (Form III-C)"]}',
    itemsJson: JSON.stringify([
      { itemName: '20mm IBR Gate Valve 800# A105', qty: 6, price: 1500 },
      { itemName: '15mm Gate Valve 800# A105 FB', qty: 12, price: 1000 },
      { itemName: '25mm Non-IBR Check Valve A105', qty: 3, price: 1200 },
    ]),
  });

  // 3. Item Master IBR category SO (line text has no "IBR" word, Item Master has category: "IBR Valves")
  const itemMasterSo = makeSo({
    id: 'so-im',
    docNo: 'SO/26-27/102',
    itemsJson: JSON.stringify([{ itemId: 'item-ibr-1', itemName: '25mm Globe Valve 800#', qty: 4, price: 1800 }]),
  });

  // 4. Header-only IBR SO (no line has explicit IBR or Non-IBR marker, SO header requests Form III-C)
  const headerTaggedSo = makeSo({
    id: 'so-hdr',
    docNo: 'SO/26-27/103',
    termsAndConditions: '/*GVPL_META*/{"specialRequirements":["IBR Certificate (Form III-C)"]}',
    itemsJson: JSON.stringify([{ itemName: '40mm Forged Piston Valve A105', qty: 5, price: 2200 }]),
  });

  const unified = buildUnifiedIbrOrders([], [commercialSo, mixedSo, itemMasterSo, headerTaggedSo], [], items);
  assert.deepEqual(
    unified.map((u) => `${u.orderNo}:${u.description}`),
    [
      'SO/26-27/101:20mm IBR Gate Valve 800# A105',
      'SO/26-27/102:25mm Globe Valve 800#',
      'SO/26-27/103:40mm Forged Piston Valve A105',
    ]
  );

  // Verify line-level evaluation helper directly as well
  const mixedLines = parseSalesLines(mixedSo.itemsJson);
  assert.equal(evaluateSalesOrderLineIbr(mixedSo, mixedLines[0], mixedLines, items), true);
  assert.equal(evaluateSalesOrderLineIbr(mixedSo, mixedLines[1], mixedLines, items), false);
  assert.equal(evaluateSalesOrderLineIbr(mixedSo, mixedLines[2], mixedLines, items), false);

  // Verify Item Master, Store/QC, PRC, and Dispatch Challan helpers
  assert.equal(isItemRecordIbr(ibrItemMaster), true);
  assert.equal(isItemRecordIbr(commItemMaster), false);

  assert.equal(isStoreOrQcIbr('15mm Gate Valve 800# A105 FB', 'Regular batch', items), false);
  assert.equal(isStoreOrQcIbr('15mm Non-IBR Forging A105', '', items), false);
  assert.equal(isStoreOrQcIbr('25mm Globe Valve 800#', '', items), true);
  assert.equal(isStoreOrQcIbr('20mm Body Forging A105', 'IBR Form III-C', items), true);

  const commPrc = { id: 'p1', prcNo: 'PRC-1', soNo: 'SO/26-27/100', productName: '15mm Gate Valve 800# A105 FB', qty: 5 } as PrcRecord;
  const ibrPrc = { id: 'p2', prcNo: 'PRC-2', soNo: 'SO/26-27/101', productName: '20mm IBR Gate Valve 800# A105', qty: 6 } as PrcRecord;
  assert.equal(isPrcIbr(commPrc, items, [commercialSo, mixedSo], []), false);
  assert.equal(isPrcIbr(ibrPrc, items, [commercialSo, mixedSo], []), true);

  const commDc = { id: 'dc-c', dispatchNo: 'DC-1', soNo: 'SO/26-27/100', customerName: 'Thermax Ltd', itemsJson: JSON.stringify([{ itemName: '15mm Gate Valve 800# A105 FB', qty: 2 }]) } as DispatchRecord;
  const ibrDc = { id: 'dc-i', dispatchNo: 'DC-2', soNo: 'SO/26-27/101', customerName: 'Thermax Ltd', itemsJson: JSON.stringify([{ itemName: '20mm IBR Gate Valve 800# A105', qty: 2 }]) } as DispatchRecord;
  const unrelatedCustomerIbrLog = [{ id: 'lg-1', mtcId: 'm1', mtcNo: 'MTC-1', orderNo: 'SO/26-27/101', clientName: 'Thermax Ltd', qty: 2, status: 'MTC SENT', logDate: '2026-04-11', srNo: '1', sentDate: '', insDate: '', insNo: '', sourceModule: 'QUALITY_IBR' }] as IbrLogRecord[];
  // Same customer has an IBR log on another SO, but DC-1 is for commercial SO -> must NOT falsely match!
  assert.equal(isDispatchChallanIbr(commDc, items, [commercialSo, mixedSo], unrelatedCustomerIbrLog), false);
  assert.equal(isDispatchChallanIbr(ibrDc, items, [commercialSo, mixedSo], unrelatedCustomerIbrLog), true);
  assert.equal(matchDispatchIbrStatus(commDc, unrelatedCustomerIbrLog, []).linkedLog, undefined);
});

test('NBTERP parity: PRC BOM/route hydration, 4-metric Stage Board, and Workbench QC mapping', () => {
  const fgItem = {
    id: 'fg-1',
    itemType: 'FINISH_GOODS',
    itemCode: 'GV-25-800',
    itemName: '25mm Gate Valve 800# A105',
    uom: 'NOS',
    weightKg: 4.2,
  } as ItemRecord;
  const rmItem = {
    id: 'rm-1',
    itemType: 'RAW_MATERIAL',
    itemCode: 'RM-A105-32',
    itemName: 'ASTM A105 Round Bar 32mm',
    uom: 'KGS',
    price: 185,
  } as ItemRecord;
  const workbenchJson = serializeItemWorkbench({
    processes: [
      { seq: 1, processNo: 'P01', processName: 'Cutting' },
      { seq: 2, processNo: 'P02', processName: 'Forging' },
      { seq: 3, processNo: 'P03', processName: 'Finish Machining' },
    ],
    processDetails: [],
    bomMaterials: [
      {
        partCode: 'RM-A105-32',
        componentName: 'ASTM A105 Round Bar 32mm',
        requiredQty: 2.5,
        uom: 'KGS',
        unitCost: 185,
        requiredInProcess: 'Cutting',
        alternativeOf: '',
        remark: '',
      },
    ],
    packingStandards: [],
    revisions: [],
    inspectionParams: [
      {
        paramName: 'Bore Diameter',
        specification: '25.00 mm',
        tolerance: '+/- 0.05',
        checkMethod: 'Vernier Caliper',
        sampleFreq: '5 Pcs / Lot',
        stageName: 'Finish Machining',
        remark: '',
      },
    ],
  });
  const bomDef = {
    id: 'bom-1',
    parentItemId: fgItem.id,
    parentItemName: fgItem.itemName,
    workbenchJson,
  } as BomDefinitionRecord;
  const prc = {
    id: 'prc-1',
    prcNo: 'PRC/26-27/101',
    productName: fgItem.itemName,
    qty: 20,
    completedQty: 5,
    pendingQcQty: 4,
    stageStockQty: 15,
    currentStage: 'Finish Machining',
    status: 'IN_PROGRESS',
  } as PrcRecord;

  const mats = buildDefaultPrcMaterials(prc, [fgItem, rmItem], [bomDef]);
  assert.equal(mats.length, 1);
  assert.equal(mats[0].requiredQty, 50);
  assert.deepEqual(parsePrcRequiredMaterials(serializePrcRequiredMaterials(mats)), mats);

  const stagesCfg = [
    { id: 's1', masterType: 'PROCESS_STAGE', name: 'Forging', category: 'Forging', status: 'ACTIVE' },
  ] as ConfigMasterRecord[];
  const route = buildDefaultPrcRoute(prc, [fgItem, rmItem], [bomDef], stagesCfg);
  assert.deepEqual(route.map((r) => r.processName), ['Cutting', 'Forging', 'Finish Machining']);
  assert.equal(route[1].isOutsource, true);
  assert.equal(route[2].isInitial, true);
  assert.deepEqual(parsePrcProcessRoute(serializePrcProcessRoute(route)), route);

  const wb = resolveWorkbenchForProduct(fgItem.itemName, [fgItem, rmItem], [bomDef]);
  assert.ok(wb);
  const qcRows = workbenchParamsToQcRows(wb.inspectionParams, 'Finish Machining');
  assert.equal(qcRows.length, 1);
  assert.equal(qcRows[0].tolMin, '-0.05');
  assert.equal(qcRows[0].tolMax, '+0.05');

  const logs = [
    {
      id: 'l1',
      prcId: 'prc-1',
      prcNo: 'PRC/26-27/101',
      stageName: 'Forging',
      nextStage: 'Finish Machining',
      actionType: 'MOVEMENT',
      acceptedQty: 18,
    },
    {
      id: 'l2',
      prcId: 'prc-1',
      prcNo: 'PRC/26-27/101',
      stageName: 'Finish Machining',
      actionType: 'ACCEPT',
      acceptedQty: 9,
    },
  ] as ProcessLogRecord[];
  const cards = computeStageBoardCards([], [prc], [], logs);
  const finishCard = cards.find((c) => c.stageName === 'Finish Machining');
  assert.ok(finishCard);
  assert.equal(finishCard.inQty, 18);
  assert.equal(finishCard.okQty, 9);
  assert.equal(finishCard.pendingQc, 4);
  assert.equal(finishCard.stock, 18);

  const partialPrc = {
    id: 'prc-partial',
    prcNo: 'PRC/26-27/102',
    productName: 'Gate Valve 2 Inch',
    currentStage: 'Cutting',
    qty: 100,
    completedQty: 0,
    rejectedQty: 0,
    pendingQcQty: 0,
    stageStockQty: 90,
    status: 'IN_PROGRESS',
  } as PrcRecord;
  const partialLogs = [
    {
      id: 'pl1',
      prcId: 'prc-partial',
      prcNo: 'PRC/26-27/102',
      stageName: 'Cutting',
      nextStage: 'Cutting',
      actionType: 'LOG',
      acceptedQty: 100,
      rejectedQty: 0,
    },
    {
      id: 'pl2',
      prcId: 'prc-partial',
      prcNo: 'PRC/26-27/102',
      stageName: 'Cutting',
      nextStage: 'Forging',
      actionType: 'MOVEMENT',
      acceptedQty: 10,
      rejectedQty: 0,
    },
  ] as ProcessLogRecord[];
  const splitCards = computeStageBoardCards([], [partialPrc], [], partialLogs);
  const cuttingCard = splitCards.find((c) => c.stageName === 'Cutting');
  const forgingCard = splitCards.find((c) => c.stageName === 'Forging');
  assert.equal(cuttingCard?.inQty, 100);
  assert.equal(cuttingCard?.okQty, 0);
  assert.equal(cuttingCard?.stock, 90);
  assert.equal(forgingCard?.inQty, 10);
  assert.equal(forgingCard?.okQty, 0);
  assert.equal(forgingCard?.stock, 10);
});

test('Store ledger: multi-line RM/Tool issue pro-rates returnQty, deducts non-GRN inspection 4-way split, and exposes negative batches', () => {
  const txns: StoreTxnRecord[] = [
    {
      id: 'op-1',
      txnType: 'OPENING_STOCK',
      docNo: 'OPN/26-27/001',
      txnDate: '01-04-2026',
      itemName: 'Carbide Insert CNMG',
      location: 'Tool Crib',
      rack: 'TC-1',
      heatBatchNo: 'H-TC1',
      qty: 10,
      status: 'COMPLETED',
    } as StoreTxnRecord,
    {
      id: 'ti-1',
      txnType: 'TOOL_ISSUE',
      docNo: 'TIS/00001',
      txnDate: '05-04-2026',
      itemName: 'End Mill 10mm (+1 more)',
      qty: 9,
      returnQty: 6, // 5 returns to line 1 (End Mill 10mm), 1 returns to line 2 (Carbide Insert CNMG)
      status: 'PENDING_RETURN',
      lineItemsText: serializeStoreLineItems([
        { id: '1', itemName: 'End Mill 10mm', qty: 5, price: 0, heatBatchNo: 'H-EM', location: 'Tool Crib', rack: 'TC-2', remark: '' },
        { id: '2', itemName: 'Carbide Insert CNMG', qty: 4, price: 0, heatBatchNo: 'H-TC1', location: 'Tool Crib', rack: 'TC-1', remark: '' },
      ]),
    } as StoreTxnRecord,
    {
      id: 'ins-1',
      txnType: 'INSPECTION',
      docNo: 'IIR/26-27/001',
      txnDate: '06-04-2026',
      itemName: 'Carbide Insert CNMG',
      location: 'Tool Crib',
      rack: 'TC-1',
      heatBatchNo: 'H-TC1',
      qty: 3,
      acceptedQty: 1,
      rejectedQty: 0,
      missedQty: 1,
      scrapQty: 1,
      status: 'COMPLETED',
    } as StoreTxnRecord,
  ];

  // Starting 10 - net issue (4 - 1 = 3) - non-GRN inspection loss (1 missed + 1 scrap = 2) = 5
  const batches = computeBatchStockForItem('Carbide Insert CNMG', txns, []);
  assert.equal(batches.length, 1);
  assert.equal(batches[0].stockQty, 5);

  const ledger = computeItemHistoryLedger('Carbide Insert CNMG', '', '', txns);
  assert.equal(ledger.totalInward, 11); // 10 opening + 1 pro-rated tool return
  assert.equal(ledger.totalOutward, 6); // 4 issue + 2 inspection loss
  assert.equal(ledger.closingStock, 5);

  // Oversold / negative batch visibility
  const oversoldTxns: StoreTxnRecord[] = [
    {
      id: 'rm-over',
      txnType: 'RM_ISSUE',
      docNo: 'ISU/00002',
      txnDate: '07-04-2026',
      itemName: 'Brass Rod 12mm',
      location: 'Main Store',
      rack: 'RM-B1',
      heatBatchNo: 'H-BR',
      qty: 5,
      returnQty: 0,
      status: 'ISSUED',
    } as StoreTxnRecord,
  ];
  const negBatches = computeBatchStockForItem('Brass Rod 12mm', oversoldTxns, []);
  assert.equal(negBatches.length, 1);
  assert.equal(negBatches[0].stockQty, -5);
});

test('GVPL Dost AI strict override enforces Boss Brief + Strict Humor + English and regional languages with Guideline naming', () => {
  const copilotSys = buildScreenCopilotSystemInstruction(true, 'ENGLISH', {
    vibe: 'EXECUTIVE',
    humorLevel: 'OFF',
    languageMode: 'ENGLISH',
  });
  assert.match(copilotSys, /OUTPUT LANGUAGE LOCK \(HIGHEST PRIORITY\): Reply 100% in clear, fluent English/);
  assert.match(copilotSys, /STRICT PROFESSIONAL TONE: Zero jokes/);
  assert.match(copilotSys, /## Executive Summary/);
  assert.ok(!copilotSys.includes('## Dost Quick Take'));

  const agentSys = buildSystemInstruction(true, {
    vibe: 'EXECUTIVE',
    humorLevel: 'OFF',
    languageMode: 'ENGLISH',
  });
  assert.match(agentSys, /OUTPUT LANGUAGE LOCK \(HIGHEST PRIORITY\): Reply 100% in clear, fluent English/);

  const overrideHeader = buildTurnOverrideHeader({
    vibe: 'EXECUTIVE',
    humorLevel: 'OFF',
    languageMode: 'GUJARATI',
  });
  assert.match(overrideHeader, /ACTIVE OUTPUT SETTINGS — STRICT IMMEDIATE OVERRIDE/);
  assert.match(overrideHeader, /Output Language: GUJARATI/);

  assert.match(buildLanguageDirective('GUJARATI'), /Gujarati script/);
  assert.match(buildLanguageDirective('MARATHI'), /Marathi \(Devanagari script\)/);
  assert.match(buildLanguageDirective('TAMIL'), /Tamil \(Tamil script\)/);
  assert.match(buildLanguageDirective('HINDI'), /Hindi \(Devanagari script\)/);

  const guidelineCmd = AI_POWER_COMMANDS.find((c) => c.id === 'exp_screen');
  assert.equal(guidelineCmd?.slash, '/guideline');
  assert.equal(guidelineCmd?.title, 'Guideline: Active Screen');
  for (const cmd of AI_POWER_COMMANDS) {
    assert.ok(!`${cmd.slash} ${cmd.title} ${cmd.description} ${cmd.prompt}`.toLowerCase().includes('samjhao'));
  }
});

test('Admin role preset grants full RWMDA permissions and protects Primary Owner email', () => {
  assert.equal(ERP_CONSTANTS.BOOTSTRAPPED_ADMIN_EMAIL, 'boomku3@gmail.com');
  const adminPreset = buildRolePermissionPreset('admin');
  const allPages = GENERAL_PERMISSION_MODULES.flatMap((m) => m.pages);
  const allReports = REPORT_PERMISSION_MODULES.flatMap((m) => m.reports);
  assert.ok(allPages.length > 0);
  assert.ok(allReports.length > 0);
  for (const page of allPages) {
    const expected = page.hasApprove ? 'RWMDA' : 'RWMD';
    assert.equal(adminPreset[page.key], expected, `Expected ${expected} on ${page.key}`);
  }
  for (const rpt of allReports) {
    assert.equal(adminPreset[rpt.key], 'R', `Expected R on ${rpt.key}`);
  }

  const adminMember = {
    id: 'adm-2',
    uid: 'adm-2',
    email: 'co-admin@gvpl.in',
    displayName: 'Co Admin',
    role: 'admin',
    active: true,
    permissions: { _mode: 'READ_ONLY' },
  } as WorkspaceMember;
  assert.equal(hasPermission(adminMember, true, 'gen:store:grn', 'D'), true);
  assert.equal(hasPermission(adminMember, true, 'gen:purchase:purchase_order', 'A'), true);
});

test('Unsaved Item Workbench defaults return empty processes, packing standards, and QC parameters without fabricating defaults', () => {
  const unsavedItem = {
    id: 'fg-unsaved',
    itemType: 'FINISH_GOODS',
    itemCode: 'GV-NEW-50',
    itemName: '50mm Globe Valve',
    uom: 'NOS',
    weightKg: 3.4,
    bomSummary: 'ASTM A216 WCB Body::1',
  } as ItemRecord;
  const wb = buildDefaultWorkbench(unsavedItem, null, [unsavedItem]);
  assert.equal(wb.processes.length, 0);
  assert.equal(wb.processDetails.length, 0);
  assert.equal(wb.packingStandards.length, 0);
  assert.equal(wb.inspectionParams.length, 0);
  assert.equal(wb.bomMaterials.length, 1);
  assert.equal(wb.bomMaterials[0].componentName, 'ASTM A216 WCB Body');
});

