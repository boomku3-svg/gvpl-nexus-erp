import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {
  buildPerSerialQcRecordPayload,
  resolveSf7QcApprovalUpdate,
  resolveSf7QcRejectionUpdate,
  SF7_STAGE_DEFS,
} from '../src/lib/serialSf7AndTraceEngine';
import { inferSf7FromSerial } from '../src/lib/enterpriseUpgradeEngine';
import type { QcRecord, ValveSerialRecord } from '../src/types/erp';

function findRepoRoot(): string {
  let cur = process.cwd();
  for (let i = 0; i < 6; i += 1) {
    if (fs.existsSync(path.join(cur, 'firestore.rules')) && fs.existsSync(path.join(cur, 'desktop-web'))) {
      return cur;
    }
    const parent = path.dirname(cur);
    if (parent === cur) break;
    cur = parent;
  }
  throw new Error(`Could not locate gvpl-nexus-erp repo root from ${process.cwd()}`);
}

const REPO_ROOT = findRepoRoot();

function makeTestSerial(overrides: Partial<ValveSerialRecord> = {}): ValveSerialRecord {
  return {
    id: 'vs_1',
    serialNo: 'GV-26-001',
    prcNo: 'PRC/26-27/001',
    soNo: 'SO/26-27/001',
    customerName: 'Apex Petrochem',
    productName: '2" 800# Gate Valve',
    valveType: 'GATE',
    sizeRating: '2" #800',
    materialGrade: 'ASTM A105',
    bodyHeatNo: 'BH-101',
    bonnetHeatNo: 'BN-101',
    trimHeatNo: 'TR-101',
    chemicalSpec: 'OK',
    mechanicalSpec: 'OK',
    shellTestBar: 207,
    seatTestBar: 152,
    airTestBar: 6,
    holdTimeSec: 60,
    hydroResult: 'PASS',
    ndtStatus: 'PASS',
    finalResult: 'PASS',
    mtcNo: 'MTC/26-27/001',
    mtcDate: '2026-12-26',
    packingNo: '',
    dcNo: '',
    invoiceNo: '',
    inspectorName: 'QA Inspector',
    remark: '@ASM::{"b":"BH-101"}\n@SF7::1111110|WIP|SO/26-27/001|MRP-1',
    memberUids: ['u1'],
    createdBy: 'u1',
    ...overrides,
  };
}

test('SF-7 Maker-Checker staging holds valve_serials until Checker approves or moves to REJECTION on reject', () => {
  const serial = makeTestSerial();
  const stage7 = SF7_STAGE_DEFS[6]; // 1111111 -> FG Pack

  // 1. Maker submits Stage 7 (FG Pack) under Strict Maker-Checker
  const stagedQcPayload = buildPerSerialQcRecordPayload({
    serial,
    stageDef: stage7,
    inspectorName: 'Maker QA',
    inspectionDate: '2026-12-26',
    reportNo: 'QC-SF7-PRC001-001',
    salesOrderRef: 'SO/26-27/001',
    mrpRef: 'MRP-1',
    result: 'PASS',
    approvalState: 'PENDING_APPROVAL',
    stagedTransition: {
      serialId: serial.id,
      priorSfCode: '1111110',
      pendingSfCode: '1111111',
      priorWarehouse: 'WIP',
      pendingWarehouse: 'FG',
      pendingHydroResult: 'PASS',
      pendingNdtStatus: 'PASS',
      pendingFinalResult: 'PASS',
      pendingPackingNo: 'FG-PRC/26-27/001',
      priorHydroResult: 'PASS',
      priorNdtStatus: 'PASS',
      priorFinalResult: 'PASS',
      priorPackingNo: '',
    },
  });

  // Unapproved pending QC record must stay HOLD/PENDING so downstream FG dispatch gates are not bypassed
  assert.equal(stagedQcPayload.result, 'PENDING');
  assert.equal(stagedQcPayload.subStatus, 'PENDING_APPROVAL');
  assert.equal(stagedQcPayload.acceptedQty, 0);
  assert.equal(stagedQcPayload.rejectedQty, 0);

  const qcDoc: QcRecord = {
    ...(stagedQcPayload as Omit<QcRecord, 'id' | 'memberUids' | 'createdBy'>),
    id: 'qc_sf7_1',
    memberUids: ['u1'],
    createdBy: 'u1',
  };

  // 2. Checker Approves -> serial advances to 1111111 / FG while keeping @ASM:: metadata
  const approved = resolveSf7QcApprovalUpdate({
    qc: qcDoc,
    serial,
    actorName: 'Chief QC Approver',
    timestamp: '26-12-2026 14:30',
  });
  assert.equal(approved.qcPatch.result, 'PASS');
  assert.equal(approved.qcPatch.subStatus, 'APPROVED');
  assert.equal(approved.qcPatch.acceptedQty, 1);
  assert.ok(approved.serialPatch);
  assert.equal(approved.serialPatch.packingNo, 'FG-PRC/26-27/001');
  assert.ok(approved.serialPatch.remark.includes('@ASM::'));
  const approvedMeta = inferSf7FromSerial({ ...serial, ...approved.serialPatch });
  assert.equal(approvedMeta.sfCode, '1111111');
  assert.equal(approvedMeta.warehouse, 'FG');

  // 3. Checker Rejects -> serial moves cleanly to REJECTION with prior 1111110 SF code & cleared packingNo
  const rejected = resolveSf7QcRejectionUpdate({
    qc: qcDoc,
    serial,
    actorName: 'Chief QC Approver',
    timestamp: '26-12-2026 14:35',
    cleanReason: 'Coating damage observed',
  });
  assert.equal(rejected.qcPatch.result, 'FAIL');
  assert.equal(rejected.qcPatch.subStatus, 'REJECTED');
  assert.equal(rejected.qcPatch.rejectedQty, 1);
  assert.equal(rejected.qcPatch.acceptedQty, 0);
  assert.ok(rejected.serialPatch);
  assert.equal(rejected.serialPatch.packingNo, '');
  assert.equal(rejected.serialPatch.finalResult, 'FAIL');
  assert.ok(rejected.serialPatch.remark.includes('@ASM::'));
  const rejectedMeta = inferSf7FromSerial({ ...serial, ...rejected.serialPatch });
  assert.equal(rejectedMeta.sfCode, '1111110');
  assert.equal(rejectedMeta.warehouse, 'REJECTION');
});

test('releaseMrpRun, inbox multi-FY handlers, demo reload, route prefetch, and Electron IPC guards stay hardened', () => {
  const erpContext = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/src/context/ErpContext.tsx'), 'utf8');
  const erpViewModel = fs.readFileSync(path.join(REPO_ROOT, 'app/src/main/java/com/example/viewmodel/ErpViewModel.kt'), 'utf8');
  const appTsx = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/src/App.tsx'), 'utf8');
  const mainCjs = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/electron/main.cjs'), 'utf8');

  // 1.1 Web & Android releaseMrpRun must normalize valveCategory into CAST / FORGED (never 'Valve')
  assert.doesNotMatch(erpContext, /valveCategory:\s*matchedItem\?\.category\s*\|\|\s*'Valve'/);
  assert.match(erpContext, /valveCategory:\s*\/cast\/i\.test\(matchedItem\?\.category\s*\|\|\s*''\)\s*\?\s*'CAST'\s*:\s*'FORGED'/);
  assert.doesNotMatch(erpViewModel, /valveCategory\s*=\s*matched\?\.category\?\.ifBlank\s*\{\s*"Valve"\s*\}/);
  assert.match(erpViewModel, /valveCategory\s*=\s*if\s*\(matched\?\.category\?\.contains\("cast",\s*ignoreCase\s*=\s*true\)\s*==\s*true\)\s*"CAST"\s*else\s*"FORGED"/);

  // 1.4 & 2.1 Inbox handlers use multi-FY pools and valid SALES_INVOICE status
  assert.doesNotMatch(erpContext, /const\s+ch\s*=\s*outsourceChallans\.find\(/);
  assert.doesNotMatch(erpContext, /const\s+inv\s*=\s*financeVouchers\.find\(/);
  assert.match(erpContext, /visibleRawOutsourceChallans\.find\(/);
  assert.match(erpContext, /visibleRawFinanceVouchers\.find\(/);
  assert.doesNotMatch(erpViewModel, /if\s*\(inv\.status\s*==\s*"DRAFT"\)\s*"PENDING"/);

  // 1.6 loadEnterpriseDemoScenario checks getDoc and skips immutable createdBy/createdAt on existing docs
  assert.match(erpContext, /const\s+existingSnap\s*=\s*await\s+getDoc\(targetRef\)/);

  // 3.1 prefetchDestinationChunk uses exact ErpDestination enum keys
  const prefetchBlock = appTsx.match(/function prefetchDestinationChunk[\s\S]*?\n\}/)?.[0] || '';
  for (const requiredKey of ['ALERTS_CENTER', 'QUALITY_NDT', 'ACCOUNTS_BILLING', 'OPERATIONS_LOG', 'APP_SETTINGS', 'ENGINEERING_TOOLS']) {
    assert.ok(prefetchBlock.includes(`${requiredKey}:`), `prefetchDestinationChunk missing ${requiredKey}`);
  }
  for (const obsoleteKey of ['SMART_ALERTS:', 'QUALITY:', 'ACCOUNTS:', 'SETTINGS:', 'TOOLS:']) {
    assert.ok(
      !new RegExp(`^\\s*${obsoleteKey}`, 'm').test(prefetchBlock),
      `prefetchDestinationChunk contains invalid key ${obsoleteKey}`
    );
  }

  // 4.x Electron download/presence handlers verify sender trust & packaged bundles exclude aistudio chat attachments
  for (const ch of ['gvpl:download-start', 'gvpl:download-cancel', 'gvpl:download-launch', 'gvpl:download-reveal', 'gvpl:presence-offline-target']) {
    const idx = mainCjs.indexOf(`'${ch}'`);
    assert.ok(idx >= 0, `Missing IPC handler ${ch}`);
    const snippet = mainCjs.slice(idx, idx + 180);
    assert.match(snippet, /isTrustedIpcEvent\(event\)/, `${ch} must check isTrustedIpcEvent(event)`);
  }
  const gitignore = fs.readFileSync(path.join(REPO_ROOT, '.gitignore'), 'utf8');
  assert.match(gitignore, /^public\/assets\/aistudio\/?$/m, '.gitignore must exclude public/assets/aistudio/');
  const webPkg = JSON.parse(fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/package.json'), 'utf8'));
  const electronBuildFiles: string[] = Array.isArray(webPkg?.build?.files) ? webPkg.build.files : [];
  assert.deepEqual(electronBuildFiles, ['dist/**/*', 'electron/**/*', 'package.json']);
  assert.equal(fs.existsSync(path.join(REPO_ROOT, 'desktop-web/public/assets/aistudio')), false);
  assert.equal(fs.existsSync(path.join(REPO_ROOT, 'desktop-web/dist/assets/aistudio')), false);
  assert.equal(fs.existsSync(path.join(REPO_ROOT, 'app/src/main/assets/aistudio')), false);
});
