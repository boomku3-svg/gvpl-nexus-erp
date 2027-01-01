import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { FIRESTORE_COLLECTIONS } from '../src/types/erp';
import { normalizePrcValveCategory } from '../src/lib/aiActionExecutor';

function findRepoRoot() {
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
const rulesText = fs.readFileSync(path.join(REPO_ROOT, 'firestore.rules'), 'utf8');
const erpContextText = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/src/context/ErpContext.tsx'), 'utf8');
const storageTransferText = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/src/lib/storageTransferHelpers.ts'), 'utf8');
const erpModelsText =
  fs.readFileSync(path.join(REPO_ROOT, 'app/src/main/java/com/example/data/ErpModels.kt'), 'utf8') +
  '\n' +
  fs.readFileSync(path.join(REPO_ROOT, 'app/src/main/java/com/example/data/IbrModelsAndEngine.kt'), 'utf8') +
  '\n' +
  fs.readFileSync(path.join(REPO_ROOT, 'app/src/main/java/com/example/data/AiSettingsEngine.kt'), 'utf8');

function parseWorkspaceCollectionKeys(): string[] {
  const m = storageTransferText.match(/WORKSPACE_COLLECTIONS[^=]*=\s*\[([\s\S]*?)\];/);
  assert.ok(m, 'WORKSPACE_COLLECTIONS must exist in storageTransferHelpers.ts');
  return [...m[1].matchAll(/key:\s*'([^']+)'/g)].map((x) => x[1]);
}

function parseWebAllowedKeys(): Record<string, string[]> {
  const blockMatch = erpContextText.match(/const COLLECTION_ALLOWED_KEYS:[^=]*=\s*\{([\s\S]*?)\n\};/);
  assert.ok(blockMatch, 'COLLECTION_ALLOWED_KEYS must exist in ErpContext.tsx');
  const out: Record<string, string[]> = {};
  const re = /\[FIRESTORE_COLLECTIONS\.([A-Z0-9_]+)\]:\s*new Set\(\[([\s\S]*?)\]\)/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(blockMatch[1])) !== null) {
    const colName = (FIRESTORE_COLLECTIONS as Record<string, string>)[m[1]];
    if (colName) {
      out[colName] = [...m[2].matchAll(/'([^']+)'/g)].map((x) => x[1]);
    }
  }
  return out;
}

function parseRuleCreateAllowlists(): Record<string, string[]> {
  const out: Record<string, string[]> = {};
  const chunks = rulesText.split(/(?=match\s+\/)/);
  for (const chunk of chunks) {
    const hm = chunk.match(/^match\s+\/([a-z0-9_]+)\//);
    if (!hm) continue;
    const col = hm[1];
    if (col === 'ai_config') {
      // Combine both sub-document create schemas (shared_settings and secrets)
      const allCalls = [...chunk.matchAll(/hasOnly\(\[([\s\S]*?)\]\)/g)];
      const combined = new Set<string>();
      for (const call of allCalls) {
        for (const k of call[1].matchAll(/'([^']+)'/g)) combined.add(k[1]);
      }
      out[col] = Array.from(combined);
      continue;
    }
    const calls = [...chunk.matchAll(/hasOnly\(\[([\s\S]*?)\]\)/g)];
    if (calls.length > 0) {
      out[col] = [...calls[0][1].matchAll(/'([^']+)'/g)].map((x) => x[1]);
    }
  }
  return out;
}

function parseKotlinCreateMaps(): Record<string, string[]> {
  const ktClassToCol: Record<string, string> = {
    CompanyInfo: 'company_info',
    PayrollRecord: 'payroll_records',
    GateAndAuditRecord: 'gate_and_audit_records',
    ToolingAssetRecord: 'tooling_assets',
    QaComplianceRecord: 'qa_compliance_records',
    CrmServiceRecord: 'crm_and_service_records',
    BankingComplianceRecord: 'banking_compliance_records',
    ConfigMasterRecord: 'config_masters',
    EmployeeRecord: 'employees',
    PartyRecord: 'parties',
    ItemRecord: 'items',
    PurchaseDocRecord: 'purchase_orders',
    StoreTxnRecord: 'store_transactions',
    PrcRecord: 'prcs',
    ProcessLogRecord: 'process_logs',
    OutsourceChallanRecord: 'outsource_challans',
    QcRecord: 'qc_records',
    DispatchRecord: 'dispatches',
    SalesDocRecord: 'sales_docs',
    ShiftAttendanceRecord: 'shift_attendance',
    MachineDowntimeRecord: 'machine_downtime',
    AuditLogRecord: 'audit_logs',
    TeamMessageRecord: 'team_messages',
    SharedAiConfig: 'ai_config',
    FinanceVoucherRecord: 'finance_vouchers',
    ValveSerialRecord: 'valve_serials',
    BomDefinitionRecord: 'bom_definitions',
    CapaRecord: 'capa_records',
    VendorRateRecord: 'vendor_rates',
    FactoryExpenseRecord: 'factory_expenses',
    AiLearningRuleRecord: 'ai_learning_memory',
    IbrMtcRecord: 'ibr_mtcs',
    IbrLogRecord: 'ibr_logs',
    IbrMoveRecord: 'ibr_moves',
    IbrOrderRecord: 'ibr_orders',
  };
  const out: Record<string, string[]> = {};
  const fnRe = /fun\s+([A-Za-z0-9_]+)\.toCreateMap\([^)]*\):\s*Map<String,\s*Any>\s*=\s*mapOf\(([\s\S]*?)\n\)/g;
  let m: RegExpExecArray | null;
  while ((m = fnRe.exec(erpModelsText)) !== null) {
    const col = ktClassToCol[m[1]];
    if (col) {
      out[col] = [...m[2].matchAll(/"([A-Za-z0-9_]+)"\s+to\s+/g)].map((x) => x[1]);
    }
  }
  return out;
}

test('All 36 WORKSPACE_COLLECTIONS align with firestore.rules, Web COLLECTION_ALLOWED_KEYS, and Kotlin toCreateMap()', () => {
  const workspaceCollectionKeys = parseWorkspaceCollectionKeys();
  assert.equal(workspaceCollectionKeys.length, 36);
  const webCols = parseWebAllowedKeys();
  const ruleCols = parseRuleCreateAllowlists();
  const ktCols = parseKotlinCreateMaps();
  const systemMeta = new Set(['memberUids', 'createdBy', 'createdAt', 'updatedAt', 'createdByName', 'updatedByName']);

  // Every workspace collection must have a rule matcher in firestore.rules
  for (const colKey of workspaceCollectionKeys) {
    assert.ok(
      rulesText.includes(`match /${colKey}/`),
      `firestore.rules missing collection matcher for ${colKey}`
    );
  }

  // Compare every COLLECTION_ALLOWED_KEYS set against firestore.rules hasOnly allowlist
  for (const [col, keys] of Object.entries(webCols)) {
    const ruleKeys = ruleCols[col];
    assert.ok(ruleKeys, `Missing hasOnly allowlist in firestore.rules for ${col}`);
    const extraInWeb = keys.filter((k) => !ruleKeys.includes(k));
    const missingFromWeb = ruleKeys.filter((k) => !keys.includes(k) && !systemMeta.has(k));
    assert.deepEqual(extraInWeb, [], `Web COLLECTION_ALLOWED_KEYS.${col} has unpermitted keys: ${extraInWeb.join(', ')}`);
    assert.deepEqual(missingFromWeb, [], `Web COLLECTION_ALLOWED_KEYS.${col} omits rule keys: ${missingFromWeb.join(', ')}`);
  }

  // Compare every Android toCreateMap() against firestore.rules hasOnly allowlist
  assert.ok(Object.keys(ktCols).length >= 34, 'Expected at least 34 Kotlin toCreateMap() schemas');
  for (const [col, keys] of Object.entries(ktCols)) {
    const ruleKeys = ruleCols[col];
    assert.ok(ruleKeys, `Missing hasOnly allowlist in firestore.rules for Android collection ${col}`);
    const extraInKt = keys.filter((k) => !ruleKeys.includes(k));
    assert.deepEqual(extraInKt, [], `Android toCreateMap() for ${col} has unpermitted keys: ${extraInKt.join(', ')}`);
  }
});

test('PLAN_PRC_ORDER valveCategory, STOCK_VERIFICATION statuses, and Maintenance Dept indent align with firestore.rules', () => {
  // 1. valveCategory in isValidPrc strictly allows only CAST / FORGED
  assert.match(rulesText, /data\.valveCategory in \['FORGED', 'CAST'\]/);
  assert.equal(normalizePrcValveCategory('Gate Valve', '', '2" Class 800 Gate Valve'), 'FORGED');
  assert.equal(normalizePrcValveCategory('Cast Carbon Steel', '', '4" Ball Valve'), 'CAST');
  assert.equal(normalizePrcValveCategory('', 'CAST', '100NB Globe'), 'CAST');
  assert.equal(normalizePrcValveCategory('', 'Forged Steel', '25NB Globe'), 'FORGED');

  // 2. isValidStoreTxn permits PENDING and VERIFIED (not PENDING_APPROVAL/APPROVED)
  assert.match(rulesText, /'PENDING'[\s\S]*'VERIFIED'/);

  // 3. Maintenance writer exception exists on purchase_orders and client RBAC guards
  assert.ok(
    /incoming\(\)\.docType == 'INDENT'[\s\S]*incoming\(\)\.get\('partyName', ''\) == 'Maintenance Dept'[\s\S]*'Maintenance'/.test(rulesText),
    'firestore.rules must permit Maintenance Dept indent for Maintenance module writers'
  );
  assert.ok(
    /partyName.*'MAINTENANCE DEPT'/i.test(erpContextText),
    'ErpContext.tsx must permit Maintenance Dept indent'
  );
});

test('Electron main.cjs and nexusBridge.cjs enforce boundary-safe distDir check, trusted IPC sender guard, and allowlisted GST proxy', () => {
  const mainCjs = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/electron/main.cjs'), 'utf8');
  const preloadCjs = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/electron/preload.cjs'), 'utf8');
  const bridgeCjs = fs.readFileSync(path.join(REPO_ROOT, 'desktop-web/electron/nexusBridge.cjs'), 'utf8');

  assert.match(mainCjs, /distBase\s*=\s*distDir\.endsWith\(path\.sep\)/);
  assert.match(mainCjs, /function isTrustedIpcEvent\(event\)/);
  assert.match(mainCjs, /ipcMain\.handle\('gvpl:gst:lookup'/);
  assert.match(mainCjs, /commonapi\.mastersindia\.co/);
  assert.match(preloadCjs, /lookupGstin:\s*\(params\)/);
  assert.match(bridgeCjs, /isTrustedEvent\(event\)/);
});

test('merge-desktop-manifest.mjs preserves existing Win/Linux/macOS metadata and generates deterministic SHA256SUMS', async () => {
  const mod = await import(pathToFileURL(path.join(REPO_ROOT, '.github/scripts/merge-desktop-manifest.mjs')).href);
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'gvpl-manifest-test-'));
  try {
    fs.writeFileSync(path.join(tmpDir, 'GVPL-Nexus-ERP-Setup-win-x64.exe'), 'win-setup-binary');
    fs.writeFileSync(path.join(tmpDir, 'GVPL-Nexus-ERP-linux-x64.AppImage'), 'linux-appimage-binary');

    const prevManifest = {
      version: '3.0.10',
      buildCode: 3010,
      macArm64Url: 'https://github.com/boomku3-svg/gvpl-nexus-erp/releases/download/desktop-latest/GVPL-Nexus-ERP-mac-arm64.dmg',
      macArm64Sha256: 'a'.repeat(64),
    };
    const res1 = mod.mergeDesktopReleaseArtifacts({
      dir: tmpDir,
      repoFull: 'boomku3-svg/gvpl-nexus-erp',
      version: '3.0.11',
      buildCode: 3011,
      releaseNotes: 'Win+Linux build',
      publishedAt: '2026-12-31T00:00:00Z',
      existingManifest: prevManifest,
      existingSumsText: `${'a'.repeat(64)}  GVPL-Nexus-ERP-mac-arm64.dmg\n`,
    });
    assert.equal(res1.manifest.version, '3.0.11');
    assert.equal(res1.manifest.macArm64Sha256, 'a'.repeat(64));
    assert.equal(res1.manifest.windowsInstallerSha256.length, 64);
    assert.match(res1.sumsText, /GVPL-Nexus-ERP-mac-arm64\.dmg/);
    assert.match(res1.sumsText, /GVPL-Nexus-ERP-Setup-win-x64\.exe/);

    // Now simulate standalone macOS DMG workflow with preserveExistingMeta=true
    const macDir = fs.mkdtempSync(path.join(os.tmpdir(), 'gvpl-mac-test-'));
    try {
      fs.writeFileSync(path.join(macDir, 'GVPL-Nexus-ERP-mac-arm64.dmg'), 'new-mac-arm64-dmg');
      const res2 = mod.mergeDesktopReleaseArtifacts({
        dir: macDir,
        repoFull: 'boomku3-svg/gvpl-nexus-erp',
        version: '3.0.99',
        buildCode: 3099,
        releaseNotes: 'macOS run',
        publishedAt: '2026-12-31T01:00:00Z',
        existingManifest: res1.manifest,
        existingSumsText: res1.sumsText,
        preserveExistingMeta: true,
      });
      assert.equal(res2.manifest.version, '3.0.11');
      assert.equal(res2.manifest.buildCode, 3011);
      assert.equal(res2.manifest.windowsInstallerSha256, res1.manifest.windowsInstallerSha256);
      assert.notEqual(res2.manifest.macArm64Sha256, 'a'.repeat(64));
      assert.equal(res2.manifest.macArm64Sha256.length, 64);
      assert.match(res2.sumsText, /GVPL-Nexus-ERP-Setup-win-x64\.exe/);
      assert.match(res2.sumsText, /GVPL-Nexus-ERP-mac-arm64\.dmg/);
    } finally {
      fs.rmSync(macDir, { recursive: true, force: true });
    }
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
