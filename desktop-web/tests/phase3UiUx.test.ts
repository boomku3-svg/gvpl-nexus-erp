import test from 'node:test';
import assert from 'node:assert/strict';
import {
  analyzeEditConflict,
  applyConflictResolutions,
  createConflictBaseline,
  OUTSOURCE_CHALLAN_DIFF_FIELDS,
  PRC_ORDER_DIFF_FIELDS,
  SALES_ORDER_DIFF_FIELDS,
  setBulkResolution,
  setFieldResolution,
} from '../src/lib/conflictDiffEngine';
import {
  buildDeepLinkQuery,
  findFirstInvalidStep,
  formatDateDdMmYyyy,
  formatInrAmount,
  formatInrCompact,
  parseDeepLinkQuery,
  scoreTraceabilityMatch,
} from '../src/lib/localeAndDeepLink';

test('3-way conflict diff detects simultaneous Store + QC edits and keeps non-overlapping changes', () => {
  const baseline = createConflictBaseline({
    entityType: 'SALES_ORDER',
    entityId: 'so_101',
    label: 'SO/26-27/0101',
    record: {
      id: 'so_101',
      customerName: 'Apex Energy',
      status: 'PENDING',
      dueDate: '2026-12-30',
      netAmount: 150000,
      remark: 'Initial order',
      createdBy: 'sales_1',
    },
    updatedAtMs: 1000,
  });

  // Mine: changed status to APPROVED and remark to QC passed
  const mine = {
    ...baseline.baseFields,
    status: 'APPROVED',
    remark: 'QC hydro passed',
  };
  // Server: Store changed dueDate and ALSO changed remark concurrently
  const server = {
    ...baseline.baseFields,
    dueDate: '2027-01-05',
    remark: 'Store awaiting casting heat 409',
  };

  const result = analyzeEditConflict({
    baseline,
    localRecord: mine,
    serverRecord: server,
    fieldSpecs: SALES_ORDER_DIFF_FIELDS,
    serverUpdatedAtMs: 2000,
  });

  assert.equal(result.hasConflict, true);
  assert.equal(result.conflictCount, 1);
  assert.equal(result.localOnlyCount, 1);
  assert.equal(result.serverOnlyCount, 1);

  const remarkDiff = result.items.find((i) => i.key === 'remark');
  assert.equal(remarkDiff?.kind, 'conflict');

  // Merge field-by-field: keep Server remark, keep Mine status, keep Server dueDate
  const resolvedItems = setFieldResolution(result.items, 'remark', 'server');
  const merged = applyConflictResolutions(server, resolvedItems);
  assert.equal(merged.status, 'APPROVED');
  assert.equal(merged.dueDate, '2027-01-05');
  assert.equal(merged.remark, 'Store awaiting casting heat 409');
  assert.equal(merged.createdBy, 'sales_1');
});

test('conflict bulk resolution Keep All Mine / Use All Server works across changed fields', () => {
  const baseline = createConflictBaseline({
    entityType: 'PRC',
    entityId: 'prc_9',
    label: 'PRC-009',
    record: { prcNo: 'PRC-009', heatNo: 'HT-100', qty: 10, completedQty: 2, status: 'IN_PROGRESS' },
  });
  const analysis = analyzeEditConflict({
    baseline,
    localRecord: { ...baseline.baseFields, heatNo: 'HT-101', completedQty: 5 },
    serverRecord: { ...baseline.baseFields, heatNo: 'HT-102', completedQty: 4 },
    fieldSpecs: PRC_ORDER_DIFF_FIELDS,
  });
  assert.equal(analysis.conflictCount, 2);

  const allServer = setBulkResolution(analysis.items, 'server');
  const mergedServer = applyConflictResolutions(
    { ...baseline.baseFields, heatNo: 'HT-102', completedQty: 4 },
    allServer
  );
  assert.equal(mergedServer.heatNo, 'HT-102');
  assert.equal(mergedServer.completedQty, 4);

  const allMine = setBulkResolution(analysis.items, 'mine');
  const mergedMine = applyConflictResolutions(
    { ...baseline.baseFields, heatNo: 'HT-102', completedQty: 4 },
    allMine
  );
  assert.equal(mergedMine.heatNo, 'HT-101');
  assert.equal(mergedMine.completedQty, 5);
});

test('no conflict reported when edits are non-overlapping or identical', () => {
  const baseline = createConflictBaseline({
    entityType: 'SALES_ORDER',
    entityId: 'so_2',
    label: 'SO-2',
    record: { status: 'PENDING', remark: 'A', dueDate: '2026-12-30' },
  });
  const analysis = analyzeEditConflict({
    baseline,
    localRecord: { status: 'APPROVED', remark: 'A', dueDate: '2026-12-30' },
    serverRecord: { status: 'PENDING', remark: 'A', dueDate: '2027-01-10' },
    fieldSpecs: SALES_ORDER_DIFF_FIELDS,
  });
  assert.equal(analysis.hasConflict, false);
  assert.equal(analysis.nonConflictingPreview.status, 'APPROVED');
  assert.equal(analysis.nonConflictingPreview.dueDate, '2027-01-10');
});

test('Indian locale formatters format INR, Lakhs/Crores, and DD-MM-YYYY dates accurately', () => {
  assert.equal(formatInrCompact(14_250_000), 'INR 1.43 Cr');
  assert.equal(formatInrCompact(850_000), 'INR 8.50 L');
  assert.equal(formatInrCompact(12_500), 'INR 12.5 K');
  assert.match(formatInrAmount(1245000, false), /12,45,000/);
  assert.equal(formatDateDdMmYyyy('2026-12-28'), '28-12-2026');
  assert.equal(formatDateDdMmYyyy('28-12-2026'), '28-12-2026');
  assert.equal(formatDateDdMmYyyy(''), '-');
});

test('deep-link builder and allowlist parser reject unsafe modules and script payloads', () => {
  const qs = buildDeepLinkQuery({
    module: 'QUALITY_NDT',
    recordCode: 'VLV-2026-0042',
    recordKind: 'serial',
    tab: 'mtc',
  });
  assert.equal(qs, '?module=QUALITY_NDT&record=VLV-2026-0042&kind=serial&tab=mtc');

  const parsed = parseDeepLinkQuery(qs);
  assert.deepEqual(parsed, {
    module: 'QUALITY_NDT',
    recordCode: 'VLV-2026-0042',
    recordKind: 'serial',
    tab: 'mtc',
  });

  // Unknown module rejected
  assert.equal(parseDeepLinkQuery('?module=EVIL_ADMIN'), null);
  // XSS in recordCode dropped safely
  const sanitized = parseDeepLinkQuery('?module=SALES&record=%3Cscript%3Ealert(1)%3C/script%3E');
  assert.equal(sanitized?.module, 'SALES');
  assert.equal(sanitized?.recordCode, undefined);
});

test('step validation router and traceability search scoring rank exact matches highest', () => {
  assert.equal(findFirstInvalidStep([0, 0, 2, 1]), 2);
  assert.equal(findFirstInvalidStep([0, 0, 0]), -1);

  const exact = scoreTraceabilityMatch('vlv-001', ['VLV-001', 'SO-99']);
  const prefix = scoreTraceabilityMatch('vlv-00', ['VLV-001', 'SO-99']);
  const secondary = scoreTraceabilityMatch('ht-77', ['VLV-001', 'HT-77A']);
  const none = scoreTraceabilityMatch('xyz', ['VLV-001', 'HT-77A']);

  assert.equal(exact, 100);
  assert.ok(prefix > secondary);
  assert.equal(none, 0);
});

test('OUTSOURCE_CHALLAN_DIFF_FIELDS detects concurrent subcontract challan updates and preserves server metadata', () => {
  const baseline = createConflictBaseline({
    entityType: 'OUTSOURCE_CHALLAN',
    entityId: 'oc_10',
    label: 'OCH/26-27/010',
    record: {
      id: 'oc_10',
      vendorName: 'Shree Jobwork',
      processName: 'CNC Turning',
      challanQty: 20,
      okQty: 0,
      rejQty: 0,
      pendingQty: 20,
      status: 'OPEN',
      remark: 'Dispatched',
      createdBy: 'prod_1',
    },
  });
  const localEdit = { ...baseline.baseFields, okQty: 12, status: 'PARTIAL', remark: 'First batch' };
  const serverEdit = { ...baseline.baseFields, vehicleNo: 'GJ-01-AB-1234', remark: 'Updated transport' };
  const analysis = analyzeEditConflict({
    baseline,
    localRecord: localEdit,
    serverRecord: serverEdit,
    fieldSpecs: OUTSOURCE_CHALLAN_DIFF_FIELDS,
  });
  assert.equal(analysis.hasConflict, true);
  assert.equal(analysis.conflictCount, 1);
  const resolved = setFieldResolution(analysis.items, 'remark', 'server');
  const merged = applyConflictResolutions(serverEdit, resolved);
  assert.equal(merged.okQty, 12);
  assert.equal(merged.vehicleNo, 'GJ-01-AB-1234');
  assert.equal(merged.remark, 'Updated transport');
});
