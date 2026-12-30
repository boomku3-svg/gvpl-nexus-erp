import assert from 'node:assert/strict';
import test from 'node:test';
import {
  canExecuteAgentAction,
  executeConfirmedAgentAction,
  moduleDisplayName,
  requiredModuleForAction,
  validateAgentActionPayload,
  type AiActionContextBridge,
} from '../src/lib/aiActionExecutor';
import {
  canApplyDiagnosticIssue,
  collectionToModuleKey,
  normalizeFeasibleStrict,
  sanitizePatchFields,
  scanErpHealth,
  type DiagnosticsInput,
} from '../src/lib/erpDiagnostics';
import {
  appendSelfHealLog,
  buildLegacyDiagnosticIssues,
  canRunAutonomousHealSweep,
  createSelfHealActivityEntry,
  extractLegacySchemaPatch,
  selectSafeAutoHealIssues,
} from '../src/lib/selfHealEngine';
import type {
  DiagnosticIssue,
  DispatchRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../src/types/erp';

function emptyInput(overrides: Partial<DiagnosticsInput> = {}): DiagnosticsInput {
  return {
    items: [],
    parties: [],
    configMasters: [],
    purchaseDocs: [],
    storeTxns: [],
    prcOrders: [],
    outsourceChallans: [],
    qcRecords: [],
    salesDocs: [],
    dispatchRecords: [],
    ...overrides,
  };
}

test('AI action RBAC enforces strict per-module write permission and Admin bypass', () => {
  assert.equal(requiredModuleForAction('CREATE_PO_DRAFT'), 'purchase');
  assert.equal(requiredModuleForAction('LOG_STORE_GRN'), 'store');
  assert.equal(requiredModuleForAction('LOG_QC_INSPECTION'), 'quality');
  assert.equal(moduleDisplayName('quality'), 'Quality & NDT');

  const storeOnlyBridge = {
    isAdmin: false,
    canWrite: true,
    canWriteModule: (mod: string) => mod === 'store',
  };

  assert.equal(canExecuteAgentAction('LOG_STORE_GRN', storeOnlyBridge).allowed, true);
  const blocked = canExecuteAgentAction('CREATE_PO_DRAFT', storeOnlyBridge);
  assert.equal(blocked.allowed, false);
  assert.match(blocked.reason, /Purchase/i);

  // Read-only actions are always allowed
  assert.equal(canExecuteAgentAction('NAVIGATE', { isAdmin: false, canWrite: false, canWriteModule: () => false }).allowed, true);

  // Admin bypasses granular checks
  assert.equal(canExecuteAgentAction('CREATE_PO_DRAFT', { isAdmin: true, canWrite: false, canWriteModule: () => false }).allowed, true);
});

test('AI action payload validation blocks blank chat, DIRECT channel, and non-positive qty', () => {
  assert.ok(validateAgentActionPayload('SEND_TEAM_CHAT_MESSAGE', { channel: 'DIRECT', messageText: 'Hi' }));
  assert.ok(validateAgentActionPayload('SEND_TEAM_CHAT_MESSAGE', { channel: 'GENERAL', messageText: '   ' }));
  assert.equal(validateAgentActionPayload('SEND_TEAM_CHAT_MESSAGE', { channel: 'PRODUCTION', messageText: 'Batch ready' }), null);

  assert.ok(validateAgentActionPayload('CREATE_PO_DRAFT', { itemName: 'SS Rod', qty: '0' }));
  assert.ok(validateAgentActionPayload('CREATE_PO_DRAFT', { itemName: 'SS Rod', qty: '-5' }));
  assert.equal(validateAgentActionPayload('CREATE_PO_DRAFT', { itemName: 'SS Rod', qty: '25' }), null);
  assert.ok(validateAgentActionPayload('UPDATE_ITEM_MIN_STOCK', { itemName: '', minStockQty: '5' }));
  assert.ok(validateAgentActionPayload('UPDATE_ITEM_MIN_STOCK', { itemName: 'Body', minStockQty: '-1' }));
  assert.ok(validateAgentActionPayload('CREATE_FINANCE_VOUCHER_DRAFT', {}));
  assert.ok(validateAgentActionPayload('CREATE_FINANCE_VOUCHER_DRAFT', { amount: '0' }));
  assert.ok(validateAgentActionPayload('CREATE_FINANCE_VOUCHER_DRAFT', { amount: '-120' }));
  assert.equal(validateAgentActionPayload('CREATE_FINANCE_VOUCHER_DRAFT', { amount: '1500' }), null);
});

test('executeConfirmedAgentAction builds canonical voucher prefixes, quoted line JSON, and QC shortQty/fail states', async () => {
  const saved: Array<{ collection: string; payload: Record<string, unknown> }> = [];
  const bridge: AiActionContextBridge = {
    financialYear: '26-27',
    canWrite: true,
    isAdmin: true,
    activeUserName: 'QC Lead',
    canWriteModule: () => true,
    setDestination: () => {},
    setItemSubSection: () => {},
    setPurchaseSubSection: () => {},
    setStoreSubSection: () => {},
    setProductionSubSection: () => {},
    setQualitySubSection: () => {},
    setSalesSubSection: () => {},
    setFinancialYear: () => {},
    setThemeMode: () => {},
    setAutoFixOpen: () => {},
    setAgentDraftAction: () => {},
    saveRecord: async (collection, _id, payload) => {
      saved.push({ collection, payload });
      return 'doc_saved';
    },
    sendTeamMessage: async () => ({ ok: true }),
    adjustItemStock: async () => {},
    items: [
      {
        id: 'it_valve',
        itemName: 'Gate Valve 2" CF8M',
        uom: 'NOS',
        minStockQty: 5,
        itemCode: 'FG-GV-2',
        hsnCode: '84818030',
        materialGrade: 'CF8M',
        stockQty: 20,
      },
    ],
    storeTxns: [
      { id: 'grn_1', txnNo: 'GRN/26-27/001', txnType: 'GRN', itemName: 'Gate Valve 2" CF8M', qty: 10 },
    ],
    prcOrders: [
      { id: 'prc_1', prcNo: 'PRC/26-27/001', productName: 'Gate Valve 2" CF8M', qty: 10, pendingQcQty: 10, completedQty: 10 },
    ],
    qcRecords: [
      { id: 'qc_prev', reportNo: 'QC/26-27/001', prcNo: 'PRC/26-27/001', productName: 'Gate Valve 2" CF8M', inspectedQty: 6, qcModule: 'LINE_QC', testCategory: 'LINE_INSPECTION' },
    ],
    financeVouchers: [],
    salesDocs: [],
    notify: () => {},
  };

  const voucherOutcome = await executeConfirmedAgentAction(
    { type: 'CREATE_FINANCE_VOUCHER_DRAFT', title: 'Receipt', summary: '', payload: {} } as never,
    { voucherType: 'RECEIPT', partyName: 'Alpha Valves', amount: 2500 },
    bridge
  );
  assert.equal(voucherOutcome.ok, true);
  assert.match(String(voucherOutcome.docNo), /^RCPT\/26-27\//);

  const quoteOutcome = await executeConfirmedAgentAction(
    { type: 'CREATE_QUOTATION_DRAFT', title: 'Quote', summary: '', payload: {} } as never,
    { customerName: 'Alpha "Premier" Co', itemSummary: '2" Gate Valve', qty: 4, netAmount: 1000 },
    bridge
  );
  assert.equal(quoteOutcome.ok, true);
  const quoteSaved = saved.find((s) => s.collection === 'sales_docs');
  assert.ok(quoteSaved);
  const parsedQuoteLines = JSON.parse(String(quoteSaved.payload.itemsJson)) as Array<{ price: number; qty: number }>;
  assert.equal(parsedQuoteLines[0].qty, 4);
  assert.equal(parsedQuoteLines[0].price, 250);

  // Over-inspecting remaining PRC qty (10 - 6 = 4) fails cleanly
  const overPrcQc = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', title: 'Line QC', summary: '', payload: {} } as never,
    { productName: 'Gate Valve 2" CF8M', prcNo: 'PRC/26-27/001', testCategory: 'LINE_INSPECTION', inspectedQty: 5, acceptedQty: 5 },
    bridge
  );
  assert.equal(overPrcQc.ok, false);

  // Inward QC with shortQty + zero accepted defaults result to FAIL and persists shortQty in detailsJson
  const inwardOutcome = await executeConfirmedAgentAction(
    { type: 'LOG_QC_INSPECTION', title: 'Inward QC', summary: '', payload: {} } as never,
    {
      productName: 'Gate Valve 2" CF8M',
      grnNo: 'GRN/26-27/001',
      testCategory: 'INWARD_QC',
      inspectedQty: 5,
      acceptedQty: 0,
      rejectedQty: 3,
      shortQty: 2,
    },
    bridge
  );
  assert.equal(inwardOutcome.ok, true);
  const qcSaved = saved.find((s) => s.collection === 'qc_records');
  assert.ok(qcSaved);
  assert.equal(qcSaved.payload.result, 'FAIL');
  const details = JSON.parse(String(qcSaved.payload.detailsJson)) as { shortQty?: number };
  assert.equal(details.shortQty, 2);
});

test('collectionToModuleKey, sanitizePatchFields, and canApplyDiagnosticIssue enforce safe scoped patches', () => {
  assert.equal(collectionToModuleKey('purchase_orders'), 'purchase');
  assert.equal(collectionToModuleKey('store_transactions'), 'store');
  assert.equal(collectionToModuleKey('items'), 'item_master');
  assert.equal(collectionToModuleKey('unknown_col'), null);

  const clean = sanitizePatchFields({
    id: 'bad',
    createdAt: 'bad',
    createdBy: 'bad',
    undef: undefined,
    stockQty: 12,
    pendingQty: 0,
  });
  assert.deepEqual(clean, { stockQty: 12, pendingQty: 0 });

  const multiPatchIssue: DiagnosticIssue = {
    id: 'i1',
    severity: 'CRITICAL',
    category: 'PURCHASE_SYNC',
    title: 'Cross module issue',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    patches: [
      { collectionName: 'purchase_orders', docId: 'p1', docRef: 'PO-1', fields: { pendingQty: 0 }, previousFields: { pendingQty: 5 } },
      { collectionName: 'store_transactions', docId: 's1', docRef: 'GRN-1', fields: { qty: 5 }, previousFields: { qty: 4 } },
    ],
  };

  assert.equal(canApplyDiagnosticIssue(multiPatchIssue, false, true, (m) => m === 'purchase'), false);
  assert.equal(canApplyDiagnosticIssue(multiPatchIssue, false, true, (m) => m === 'purchase' || m === 'store'), true);
  assert.equal(canApplyDiagnosticIssue(multiPatchIssue, true, false, () => false), true);
});

test('normalizeFeasibleStrict normalizes false-like inputs to NO and others to YES', () => {
  assert.equal(normalizeFeasibleStrict('false'), 'NO');
  assert.equal(normalizeFeasibleStrict('0'), 'NO');
  assert.equal(normalizeFeasibleStrict('no'), 'NO');
  assert.equal(normalizeFeasibleStrict('N'), 'NO');
  assert.equal(normalizeFeasibleStrict('not_feasible'), 'NO');
  assert.equal(normalizeFeasibleStrict('YES'), 'YES');
  assert.equal(normalizeFeasibleStrict('true'), 'YES');
  assert.equal(normalizeFeasibleStrict(''), 'YES');
});

test('multi-item PO partial GRN deletion resets deleted line receiveQty to 0', () => {
  const po = {
    id: 'po1',
    docType: 'PO',
    docNo: 'PO-26-001',
    itemName: 'Body',
    orderQty: 20,
    receiveQty: 15,
    pendingQty: 5,
    status: 'PENDING',
    lineItemsText: JSON.stringify([
      { id: '1', itemName: 'Body', qty: 10, receiveQty: 10 },
      { id: '2', itemName: 'Flange', qty: 10, receiveQty: 5 },
    ]),
  } as PurchaseDocRecord;

  // Only Body GRN remains (Flange GRN was deleted)
  const grn = {
    id: 'g1',
    txnType: 'GRN',
    docNo: 'GRN-26-001',
    poNo: 'PO-26-001',
    itemName: 'Body',
    qty: 10,
    lineItemsText: JSON.stringify([{ itemName: 'Body', qty: 10 }]),
  } as StoreTxnRecord;

  const issues = scanErpHealth(emptyInput({ purchaseDocs: [po], storeTxns: [grn] }));
  const sync = issues.find((i) => i.id === 'po-grn-sync-po1');
  assert.ok(sync, 'expected PO-GRN sync issue');
  assert.equal(sync.autoFixable, true);
  assert.equal(sync.patches[0].fields.receiveQty, 10);
  assert.equal(sync.patches[0].fields.pendingQty, 10);
  const patchedLines = JSON.parse(String(sync.patches[0].fields.lineItemsText)) as Array<{ itemName: string; receiveQty: number }>;
  const flange = patchedLines.find((l) => l.itemName === 'Flange');
  assert.equal(flange?.receiveQty, 0);
});

test('blank Store docNo does not trigger false duplicate; duplicate PO/SO/PRC/Dispatch do', () => {
  const storeTxns = [
    { id: 's1', txnType: 'GRN', docNo: '', itemName: 'A', qty: 1 },
    { id: 's2', txnType: 'GRN', docNo: '   ', itemName: 'B', qty: 2 },
  ] as StoreTxnRecord[];

  const purchaseDocs = [
    { id: 'p1', docType: 'PO', docNo: 'PO-10', orderQty: 10, receiveQty: 0, pendingQty: 10, status: 'PENDING' },
    { id: 'p2', docType: 'PO', docNo: 'po-10', orderQty: 5, receiveQty: 0, pendingQty: 5, status: 'PENDING' },
  ] as PurchaseDocRecord[];

  const salesDocs = [
    { id: 'so1', docType: 'SO', docNo: 'SO-22' },
    { id: 'so2', docType: 'SO', docNo: 'SO-22' },
  ] as SalesDocRecord[];

  const prcOrders = [
    { id: 'pr1', prcNo: 'PRC-99', qty: 5, okQty: 5, rejQty: 0, pendingQty: 0 },
    { id: 'pr2', prcNo: 'prc-99', qty: 3, okQty: 3, rejQty: 0, pendingQty: 0 },
  ] as PrcRecord[];

  const dispatchRecords = [
    { id: 'd1', dispatchNo: 'DSP-7', prcNo: 'PRC-99' },
    { id: 'd2', dispatchNo: 'DSP-7', prcNo: 'PRC-99' },
  ] as DispatchRecord[];

  const issues = scanErpHealth(emptyInput({ storeTxns, purchaseDocs, salesDocs, prcOrders, dispatchRecords }));
  assert.equal(issues.some((i) => i.id.startsWith('dup-store-')), false);
  assert.equal(issues.some((i) => i.id === 'dup-po-PO::po-10'), true);
  assert.equal(issues.some((i) => i.id === 'dup-sales-SO::so-22'), true);
  assert.equal(issues.some((i) => i.id === 'dup-prc-prc-99'), true);
  assert.equal(issues.some((i) => i.id === 'dup-dsp-dsp-7'), true);
});

test('negative item stock emits auto-fix clamp; over-returned outsource & orphan PRC links emit warnings', () => {
  const items = [
    { id: 'it1', itemCode: 'RM-1', itemName: 'SS Rod', stockQty: -4, minStockQty: -2 },
  ] as ItemRecord[];

  const outsourceChallans = [
    {
      id: 'oc1',
      challanNo: 'JW-01',
      challanQty: 10,
      okQty: 7,
      rejQty: 3,
      wpReturnQty: 2,
      pendingQty: 0,
      status: 'COMPLETED',
    },
  ] as OutsourceChallanRecord[];

  const prcOrders = [
    { id: 'pr1', prcNo: 'PRC-100', qty: 10, okQty: 10, rejQty: 0, pendingQty: 0 },
  ] as PrcRecord[];

  const qcRecords = [
    { id: 'q1', reportNo: 'QC-1', prcNo: 'PRC-MISSING' },
  ] as QcRecord[];

  const dispatchRecords = [
    { id: 'd1', dispatchNo: 'DSP-1', prcNo: 'PRC-GONE' },
  ] as DispatchRecord[];

  const issues = scanErpHealth(emptyInput({ items, outsourceChallans, prcOrders, qcRecords, dispatchRecords }));

  const negIssue = issues.find((i) => i.id === 'item-neg-it1');
  assert.ok(negIssue);
  assert.equal(negIssue.autoFixable, true);
  assert.equal(negIssue.patches[0].fields.stockQty, 0);
  assert.equal(negIssue.patches[0].fields.minStockQty, 0);

  const overReturn = issues.find((i) => i.id === 'oc-overreturn-oc1');
  assert.ok(overReturn);
  assert.equal(overReturn.severity, 'CRITICAL');
  assert.equal(overReturn.autoFixable, false);

  assert.ok(issues.find((i) => i.id === 'orphan-qc-prc-q1'));
  assert.ok(issues.find((i) => i.id === 'orphan-dsp-prc-d1'));
});

test('extractLegacySchemaPatch captures safe repairs and updatedAt backfill without touching createdAt/createdBy', () => {
  const patch = extractLegacySchemaPatch(
    'sales_docs',
    'sd_1',
    { docNo: 'SO-26-101', customerName: 991, itemsJson: [{ itemName: 'Gate Body', qty: 2 }], createdBy: 'u1' },
    { id: 'sd_1', docNo: 'SO-26-101', customerName: '991', itemsJson: '[{"itemName":"Gate Body","qty":2}]', createdBy: 'u1' },
    true,
    true
  );
  assert.ok(patch);
  assert.equal(patch.needsUpdatedAt, true);
  assert.equal(patch.fields.customerName, '991');
  assert.equal(patch.fields.itemsJson, '[{"itemName":"Gate Body","qty":2}]');
  assert.equal(patch.fields.createdBy, undefined);
  assert.equal(patch.fields.createdAt, undefined);

  const built = buildLegacyDiagnosticIssues([patch]);
  assert.equal(built.length, 1);
  assert.equal(built[0].category, 'LEGACY_SCHEMA');
  assert.equal(built[0].safeAutoApply, true);

  const clean = extractLegacySchemaPatch(
    'sales_docs',
    'sd_2',
    { docNo: 'SO-26-102', customerName: 'ABC', updatedAt: { seconds: 100 } },
    { id: 'sd_2', docNo: 'SO-26-102', customerName: 'ABC' },
    false,
    true
  );
  assert.equal(clean, null);
});

test('selectSafeAutoHealIssues deduplicates overlapping docs and respects RBAC + autonomous cooldown', () => {
  assert.equal(collectionToModuleKey('crm_and_service_records'), 'sales');
  assert.equal(collectionToModuleKey('ibr_mtcs'), 'quality');

  const safe1: DiagnosticIssue = {
    id: 'safe-1',
    severity: 'WARNING',
    category: 'PURCHASE_SYNC',
    title: 'Fix PO 1',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    safeAutoApply: true,
    patches: [{ collectionName: 'purchase_orders', docId: 'p1', docRef: 'PO-1', fields: { pendingQty: 0 }, previousFields: { pendingQty: 2 } }],
  };
  const overlapDoc: DiagnosticIssue = {
    id: 'safe-overlap',
    severity: 'WARNING',
    category: 'LEGACY_SCHEMA',
    title: 'Overlap PO 1',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    safeAutoApply: true,
    patches: [{ collectionName: 'purchase_orders', docId: 'p1', docRef: 'PO-1', fields: { feasible: 'YES' }, previousFields: {} }],
  };
  const unsafeManual: DiagnosticIssue = {
    id: 'manual-only',
    severity: 'CRITICAL',
    category: 'BROKEN_LINK',
    title: 'Unsafe manual',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    safeAutoApply: false,
    patches: [{ collectionName: 'items', docId: 'i1', docRef: 'IT-1', fields: { stockQty: 0 }, previousFields: { stockQty: 5 } }],
  };

  const selected = selectSafeAutoHealIssues(
    [safe1, overlapDoc, unsafeManual],
    false,
    true,
    (mod) => mod === 'purchase'
  );
  assert.deepEqual(selected.map((i) => i.id), ['safe-1']);

  assert.equal(
    canRunAutonomousHealSweep({
      nowMs: 200_000,
      lastSweepAtMs: 150_000,
      cooldownMs: 120_000,
      inFlight: false,
      isDeviceOffline: false,
      canWrite: true,
      safeIssueCount: 2,
      erroredCollectionsCount: 0,
    }),
    false
  );
  assert.equal(
    canRunAutonomousHealSweep({
      nowMs: 300_000,
      lastSweepAtMs: 150_000,
      cooldownMs: 120_000,
      inFlight: false,
      isDeviceOffline: false,
      canWrite: false,
      safeIssueCount: 0,
      erroredCollectionsCount: 1,
    }),
    true
  );

  let logs = [] as ReturnType<typeof createSelfHealActivityEntry>[];
  for (let idx = 0; idx < 35; idx++) {
    logs = appendSelfHealLog(
      logs,
      createSelfHealActivityEntry({
        timestamp: `t-${idx}`,
        trigger: 'AUTO_SWEEP',
        fixedIssues: 1,
        repairedLegacyDocs: 0,
        retriedCollections: 0,
        summary: `Sweep ${idx}`,
        canUndo: true,
        status: 'APPLIED',
      }),
      30
    );
  }
  assert.equal(logs.length, 30);
  assert.equal(logs[0].summary, 'Sweep 34');
});

test('Self-Heal excludes immutable collections, enforces Modify permission + process_logs admin restriction, and maps vendor_rates/payroll_records', () => {
  assert.equal(collectionToModuleKey('vendor_rates'), 'purchase');
  assert.equal(collectionToModuleKey('payroll_records'), 'finance_payroll');

  // Immutable collections must never be queued for legacy schema update
  for (const immutableCol of ['audit_logs', 'team_messages', 'erp_rollups', 'unknown_col']) {
    const skipped = extractLegacySchemaPatch(
      immutableCol,
      'doc-1',
      { messageText: 123, createdBy: 'u1' },
      { id: 'doc-1', messageText: '123', createdBy: 'u1' },
      true,
      true
    );
    assert.equal(skipped, null, `expected ${immutableCol} to be excluded from legacy repair queue`);
  }

  const processLogIssue: DiagnosticIssue = {
    id: 'proc-log-1',
    severity: 'INFO',
    category: 'LEGACY_SCHEMA',
    title: 'Normalize process_logs',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    safeAutoApply: true,
    patches: [
      {
        collectionName: 'process_logs',
        docId: 'pl-1',
        docRef: 'PRC-10',
        fields: { pendingQty: 0 },
        previousFields: { pendingQty: '0' },
      },
    ],
  };

  // Non-admin with Production Write + Modify still cannot patch process_logs (Admin-only in firestore.rules)
  assert.equal(
    canApplyDiagnosticIssue(processLogIssue, false, true, () => true, () => true),
    false
  );
  assert.equal(
    canApplyDiagnosticIssue(processLogIssue, true, true, () => true, () => true),
    true
  );

  const storeIssue: DiagnosticIssue = {
    id: 'store-m-1',
    severity: 'WARNING',
    category: 'LEGACY_SCHEMA',
    title: 'Store repair',
    description: '',
    beforeSummary: '',
    afterSummary: '',
    autoFixable: true,
    safeAutoApply: true,
    patches: [
      {
        collectionName: 'store_transactions',
        docId: 'st-1',
        docRef: 'GRN-1',
        fields: { qty: 10 },
        previousFields: { qty: '10' },
      },
    ],
  };

  // Write-only operator (W=true, M=false) must be blocked by canModifyModule
  const selectedWriteOnly = selectSafeAutoHealIssues(
    [storeIssue, processLogIssue],
    false,
    true,
    (mod) => mod === 'store',
    () => false
  );
  assert.deepEqual(selectedWriteOnly, []);

  // Operator with Modify on Store can patch store_transactions, still excluding process_logs
  const selectedModifyStore = selectSafeAutoHealIssues(
    [storeIssue, processLogIssue],
    false,
    true,
    (mod) => mod === 'store' || mod === 'production',
    (mod) => mod === 'store' || mod === 'production'
  );
  assert.deepEqual(
    selectedModifyStore.map((i) => i.id),
    ['store-m-1']
  );
});

test('AI executor LOG_STORE_GRN uses docNo sequencing and LOG_PRODUCTION_STAGE links PRC with valid actionType', async () => {
  const saves: Array<{ collection: string; id: string | null; payload: Record<string, unknown> }> = [];
  const bridge: AiActionContextBridge = {
    financialYear: '26-27',
    canWrite: true,
    isAdmin: true,
    activeUserName: 'Prod Lead',
    canWriteModule: () => true,
    setDestination: () => {},
    setItemSubSection: () => {},
    setPurchaseSubSection: () => {},
    setStoreSubSection: () => {},
    setProductionSubSection: () => {},
    setQualitySubSection: () => {},
    setSalesSubSection: () => {},
    setFinancialYear: () => {},
    setThemeMode: () => {},
    setAutoFixOpen: () => {},
    setAgentDraftAction: () => {},
    saveRecord: async (collection, id, payload) => {
      saves.push({ collection, id, payload });
      return id || 'new_doc';
    },
    sendTeamMessage: async () => ({ ok: true }),
    adjustItemStock: async () => {},
    items: [],
    storeTxns: [
      { id: 'grn1', docNo: 'GRN/26-27/007', txnType: 'GRN', itemName: 'Body', qty: 10 },
    ],
    prcOrders: [
      {
        id: 'prc_99',
        prcNo: 'PRC/26-27/099',
        productName: '4" Gate Valve',
        batchNo: 'BCH-99',
        qty: 5,
        currentStage: 'Machining',
        status: 'PLANNING',
      },
    ],
    qcRecords: [],
    financeVouchers: [],
    salesDocs: [],
    notify: () => {},
  };

  const grnRes = await executeConfirmedAgentAction(
    { type: 'LOG_STORE_GRN', title: 'GRN', summary: '', payload: {} } as never,
    { itemName: 'Body', qty: 4 },
    bridge
  );
  assert.equal(grnRes.ok, true);
  assert.equal(grnRes.docNo, 'GRN/26-27/008');
  const grnSave = saves.find((s) => s.collection === 'store_transactions' && s.payload.docNo === 'GRN/26-27/008');
  assert.equal(grnSave?.payload.status, 'PENDING_INSPECTION');
  assert.equal(grnSave?.payload.acceptedQty, 0);

  const blockedIssue = await executeConfirmedAgentAction(
    { type: 'LOG_RM_ISSUE', title: 'Issue', summary: '', payload: {} } as never,
    { itemName: 'Body', qty: 4 },
    bridge
  );
  assert.equal(blockedIssue.ok, false);
  assert.match(blockedIssue.message, /insufficient stock/i);

  const blockedChallan = await executeConfirmedAgentAction(
    { type: 'LOG_OUT_CHALLAN', title: 'Challan', summary: '', payload: {} } as never,
    { itemName: 'Body', qty: 2 },
    bridge
  );
  assert.equal(blockedChallan.ok, false);
  assert.match(blockedChallan.message, /insufficient stock/i);

  bridge.items.push({
    id: 'it_body',
    itemName: 'Body',
    uom: 'NOS',
    minStockQty: 1,
    itemCode: 'BDY-1',
    hsnCode: '8481',
    materialGrade: 'WCB',
    stockQty: 5,
  });
  const allowedIssue = await executeConfirmedAgentAction(
    { type: 'LOG_RM_ISSUE', title: 'Issue', summary: '', payload: {} } as never,
    { itemName: 'Body', qty: 3 },
    bridge
  );
  assert.equal(allowedIssue.ok, true);

  const missingPrc = await executeConfirmedAgentAction(
    { type: 'LOG_PRODUCTION_STAGE', title: 'Stage', summary: '', payload: {} } as never,
    { prcNo: 'PRC/UNKNOWN', stageName: 'CNC' },
    bridge
  );
  assert.equal(missingPrc.ok, false);

  const stageRes = await executeConfirmedAgentAction(
    { type: 'LOG_PRODUCTION_STAGE', title: 'Stage', summary: '', payload: {} } as never,
    { prcNo: 'PRC/26-27/099', stageName: 'Finish Machining', nextStage: 'Hydro Test', acceptedQty: 5 },
    bridge
  );
  assert.equal(stageRes.ok, true);
  const processSave = saves.find((s) => s.collection === 'process_logs');
  const prcUpdate = saves.find((s) => s.collection === 'prcs');
  assert.equal(processSave?.payload.prcId, 'prc_99');
  assert.equal(processSave?.payload.actionType, 'ACCEPT');
  assert.equal(prcUpdate?.id, 'prc_99');
  assert.equal(prcUpdate?.payload.currentStage, 'Hydro Test');
  assert.equal(prcUpdate?.payload.status, 'IN_PROGRESS');
});


