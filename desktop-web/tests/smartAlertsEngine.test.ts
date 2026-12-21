import assert from 'node:assert/strict';
import test from 'node:test';
import {
  computeSmartAlerts,
  filterSmartAlerts,
  formatSnoozeRemaining,
  isAlertTriaged,
  type AlertTriageEntry,
  type SmartAlertInput,
} from '../src/lib/smartAlertsEngine';
import type {
  DispatchRecord,
  ErpSmartAlert,
  GateAndAuditRecord,
  ItemRecord,
  MachineDowntimeRecord,
  OutsourceChallanRecord,
  PrcRecord,
  PurchaseDocRecord,
  WorkspaceMember,
} from '../src/types/erp';

function baseInput(overrides: Partial<SmartAlertInput> = {}): SmartAlertInput {
  return {
    items: [],
    prcs: [],
    qcRecords: [],
    configMasters: [],
    outsourceChallans: [],
    dispatches: [],
    machineDowntime: [],
    members: [],
    salesDocs: [],
    purchaseDocs: [],
    qaComplianceRecords: [],
    gateAndAuditRecords: [],
    toolingAssets: [],
    bankingComplianceRecords: [],
    isAdmin: false,
    lowStockMultiplier: 1,
    ...overrides,
  };
}

test('zero stock with zero min and zero shortage does not emit false alarm', () => {
  const unconfigured = {
    id: 'i1',
    itemCode: 'RAW-01',
    itemName: 'Unconfigured Item',
    uom: 'NOS',
    stockQty: 0,
    minStockQty: 0,
    netShortage: 0,
  } as ItemRecord;
  const shortageItem = {
    id: 'i2',
    itemCode: 'RAW-02',
    itemName: 'Shortage Item',
    uom: 'NOS',
    stockQty: 10,
    minStockQty: 0,
    netShortage: 5,
  } as ItemRecord;

  const alerts = computeSmartAlerts(baseInput({ items: [unconfigured, shortageItem] }));
  assert.equal(alerts.length, 1);
  assert.equal(alerts[0].id, 'stock_i2');
  assert.equal(alerts[0].severity, 'CRITICAL');
  assert.equal(alerts[0].targetItemId, 'i2');
});

test('lowStockMultiplier scales threshold accurately', () => {
  const item = {
    id: 'i3',
    itemCode: 'BV-01',
    itemName: 'Ball Valve Body',
    uom: 'PCS',
    stockQty: 12,
    minStockQty: 10,
    netShortage: 0,
  } as ItemRecord;

  assert.equal(computeSmartAlerts(baseInput({ items: [item], lowStockMultiplier: 1.0 })).length, 0);
  const scaled = computeSmartAlerts(baseInput({ items: [item], lowStockMultiplier: 1.5 }));
  assert.equal(scaled.length, 1);
  assert.equal(scaled[0].severity, 'WARNING');
});

test('emits ON_HOLD PRCs, delayed dispatches, and pending outsource without silent caps', () => {
  const prcs = Array.from({ length: 8 }, (_, idx) => ({
    id: `p${idx}`,
    prcNo: `PRC-${idx}`,
    productName: `Valve ${idx}`,
    customerName: 'Cust',
    currentStage: 'CNC',
    status: 'ON_HOLD',
  })) as PrcRecord[];
  const dispatches = [
    { id: 'd1', dispatchNo: 'DSP-1', customerName: 'Apex', boxCount: 4, targetDate: '2026-12-01', status: 'DELAYED' },
  ] as DispatchRecord[];
  const outsourceChallans = [
    { id: 'o1', challanNo: 'OC-1', vendorName: 'V1', processName: 'Plating', pendingQty: 15, status: 'PENDING' },
    { id: 'o2', challanNo: 'OC-2', vendorName: 'V2', processName: 'Heat', pendingQty: 0, status: 'PENDING' },
  ] as OutsourceChallanRecord[];

  const alerts = computeSmartAlerts(baseInput({ prcs, dispatches, outsourceChallans }));
  assert.equal(alerts.filter((a) => a.category === 'Production').length, 8);
  assert.equal(alerts.filter((a) => a.category === 'Sales & Dispatch').length, 1);
  assert.equal(alerts.filter((a) => a.category === 'Outsource').length, 1);
});

test('machine breakdowns exclude RESOLVED, COMPLETED, and PM_PLAN', () => {
  const machineDowntime = [
    { id: 'm1', machineName: 'VMC-1', recordType: 'BREAKDOWN', status: 'OPEN', downtimeMinutes: 30 },
    { id: 'm2', machineName: 'VMC-2', recordType: 'BREAKDOWN', status: 'RESOLVED', downtimeMinutes: 20 },
    { id: 'm3', machineName: 'VMC-3', recordType: 'BREAKDOWN', status: 'COMPLETED', downtimeMinutes: 15 },
    { id: 'm4', machineName: 'VMC-4', recordType: 'PM_PLAN', status: 'OPEN', downtimeMinutes: 10 },
  ] as MachineDowntimeRecord[];

  const alerts = computeSmartAlerts(baseInput({ machineDowntime }));
  assert.deepEqual(
    alerts.map((a) => a.id),
    ['dt_m1']
  );
});

test('admin-only approvals are hidden from regular staff and visible to Admin', () => {
  const members = [
    { uid: 'u_pend', email: 'new@gvpl.in', displayName: 'New Staff', role: 'pending', active: false },
  ] as WorkspaceMember[];
  const purchaseDocs = [
    { id: 'po9', docNo: 'PO-9', docType: 'PO', partyName: 'Vendor X', netAmount: 75000, status: 'PENDING' },
  ] as PurchaseDocRecord[];
  const gateAndAuditRecords = [
    { id: 'a1', docNo: 'AUD-1', recordType: 'STOCK_AUDIT', itemName: 'Stem', varianceQty: -2, uom: 'PCS', approvalStatus: 'PENDING' },
  ] as GateAndAuditRecord[];

  const staffAlerts = computeSmartAlerts(baseInput({ members, purchaseDocs, gateAndAuditRecords, isAdmin: false }));
  assert.equal(staffAlerts.filter((a) => a.category === 'Approvals').length, 0);

  const adminAlerts = computeSmartAlerts(baseInput({ members, purchaseDocs, gateAndAuditRecords, isAdmin: true }));
  assert.equal(adminAlerts.filter((a) => a.category === 'Approvals').length, 3);
  const poAlert = adminAlerts.find((a) => a.id === 'po_approval_po9');
  assert.ok(poAlert);
  assert.equal(poAlert.targetPoId, 'po9');
  assert.equal(poAlert.adminOnly, true);
});

test('sorting places CRITICAL before WARNING and filtering handles triage and expired snoozes', () => {
  const sorted = computeSmartAlerts(
    baseInput({
      outsourceChallans: [
        { id: 'o1', challanNo: 'OC-1', vendorName: 'V1', processName: 'Plating', pendingQty: 5, status: 'PENDING' },
      ] as OutsourceChallanRecord[],
      prcs: [
        { id: 'p1', prcNo: 'PRC-1', productName: 'Valve', customerName: 'C1', currentStage: 'CNC', status: 'ON_HOLD' },
      ] as PrcRecord[],
    })
  );
  assert.equal(sorted[0].severity, 'CRITICAL');
  assert.equal(sorted[1].severity, 'WARNING');

  const now = 1_000_000;
  const alerts: ErpSmartAlert[] = [
    { id: 's1', title: 'Low Stock: Body', message: 'Shortage 5', category: 'Inventory', severity: 'CRITICAL', targetDestination: 'ITEM_MASTER', badgeCode: 'BD-1' },
    { id: 's2', title: 'Pending Outsource: OC-1', message: 'Vendor V1', category: 'Outsource', severity: 'WARNING', targetDestination: 'OUTSOURCE', badgeCode: 'OC-1' },
    { id: 's3', title: 'PRC On Hold: PRC-9', message: 'CNC halted', category: 'Production', severity: 'CRITICAL', targetDestination: 'PRODUCTION', badgeCode: 'PRC-9' },
  ];
  const triageMap: Record<string, AlertTriageEntry> = {
    s1: { mode: 'ACK', untilMillis: Number.MAX_SAFE_INTEGER },
    s2: { mode: 'SNOOZE', untilMillis: now + 60_000 },
    s3: { mode: 'SNOOZE', untilMillis: now - 1_000 },
  };

  assert.equal(isAlertTriaged(triageMap.s3, now), false);
  assert.equal(formatSnoozeRemaining(now + 60_000, now), '1m');

  const active = filterSmartAlerts({
    alerts,
    triageMap,
    showTriaged: false,
    categoryFilter: 'ALL',
    severityFilter: 'ALL',
    searchQuery: '',
    nowMs: now,
  });
  assert.deepEqual(active.map((a) => a.id), ['s3']);

  const triaged = filterSmartAlerts({
    alerts,
    triageMap,
    showTriaged: true,
    categoryFilter: 'ALL',
    severityFilter: 'WARNING',
    searchQuery: 'vendor',
    nowMs: now,
  });
  assert.deepEqual(triaged.map((a) => a.id), ['s2']);
});
