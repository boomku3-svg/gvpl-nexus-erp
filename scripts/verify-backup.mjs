#!/usr/bin/env node
/**
 * Validates integrity and schema structure of a GVPL Nexus ERP backup JSON file.
 * Exits non-zero if any required field, collection, or document record is malformed.
 *
 * Usage:
 *   node scripts/verify-backup.mjs /path/to/backup.json
 */

import fs from 'node:fs';
import path from 'node:path';

const REQUIRED_COLLECTIONS = [
  'company_info', 'config_masters', 'employees', 'members', 'parties', 'items',
  'purchase_orders', 'store_transactions', 'prcs', 'process_logs',
  'outsource_challans', 'qc_records', 'sales_docs', 'dispatches',
  'shift_attendance', 'machine_downtime', 'audit_logs', 'team_messages',
  'finance_vouchers', 'valve_serials', 'bom_definitions', 'capa_records',
  'vendor_rates', 'factory_expenses', 'payroll_records', 'gate_and_audit_records',
  'tooling_assets', 'qa_compliance_records', 'crm_and_service_records',
  'banking_compliance_records', 'ibr_mtcs', 'ibr_logs', 'ibr_moves', 'ibr_orders',
  'ai_learning_memory', 'ai_config',
];

const OPTIONAL_ARRAY_COLLECTIONS = ['system_counters', 'erp_rollups'];

function isPlainObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function fail(message) {
  console.error(`Backup verification failed: ${message}`);
  process.exit(1);
}

const fileArg = process.argv[2];
if (!fileArg) {
  fail('Missing backup file path argument.');
}

const resolved = path.resolve(fileArg);
if (!fs.existsSync(resolved)) {
  fail(`File does not exist: ${resolved}`);
}

let parsed;
try {
  const raw = fs.readFileSync(resolved, 'utf8');
  parsed = JSON.parse(raw);
} catch (err) {
  fail(`Could not parse JSON: ${err?.message || String(err)}`);
}

if (!isPlainObject(parsed)) {
  fail('Top-level backup payload must be a JSON object.');
}
if (parsed.app !== 'GVPL Nexus ERP') {
  fail(`Unexpected app header: ${String(parsed.app)}`);
}
const isSupportedSchema =
  parsed.schemaVersion === 'GVPL_NEXUS_BACKUP_V4' ||
  parsed.schemaVersion === 2 ||
  parsed.schemaVersion === '2';
if (!isSupportedSchema) {
  fail(`Unexpected schemaVersion: ${String(parsed.schemaVersion)}`);
}
if (typeof parsed.exportedAt !== 'string' || Number.isNaN(Date.parse(parsed.exportedAt))) {
  fail('Missing or invalid exportedAt ISO timestamp.');
}
if (typeof parsed.workspaceId !== 'string' || !parsed.workspaceId.trim()) {
  fail('Missing or empty workspaceId.');
}
if (!isPlainObject(parsed.collections)) {
  fail('Missing or invalid collections object.');
}

function validateCollectionPayload(colName, payload, requiredLabel = 'Collection') {
  if (Array.isArray(payload)) {
    for (let i = 0; i < payload.length; i += 1) {
      if (!isPlainObject(payload[i])) {
        fail(`${requiredLabel} "${colName}" entry at index ${i} is not a valid object.`);
      }
    }
    return payload.length;
  }
  if (isPlainObject(payload)) {
    const entries = Object.entries(payload);
    for (const [docId, docVal] of entries) {
      if (!docId || !isPlainObject(docVal)) {
        fail(`${requiredLabel} "${colName}" entry "${docId}" is not a valid document object.`);
      }
    }
    return entries.length;
  }
  fail(`${requiredLabel} "${colName}" must be an object map or an array.`);
  return 0;
}

let totalDocs = 0;
const missingCollections = [];
for (const colName of REQUIRED_COLLECTIONS) {
  if (!(colName in parsed.collections)) {
    missingCollections.push(colName);
    continue;
  }
  totalDocs += validateCollectionPayload(colName, parsed.collections[colName], 'Collection');
}

if (missingCollections.length > 0) {
  fail(`Missing required collections: ${missingCollections.join(', ')}`);
}

for (const colName of OPTIONAL_ARRAY_COLLECTIONS) {
  if (!(colName in parsed.collections)) continue;
  totalDocs += validateCollectionPayload(colName, parsed.collections[colName], 'Optional collection');
}

const isDryRun = parsed.source === 'github-actions-dry-run';
if (!isDryRun && !isPlainObject(parsed.workspaceMeta)) {
  fail('Missing workspaceMeta object in non-dry-run backup.');
}

console.log(
  `Backup verification OK: schema=${parsed.schemaVersion}, workspace=${parsed.workspaceId}, exportedAt=${parsed.exportedAt}, collections=${Object.keys(parsed.collections).length}, documents=${totalDocs}.`
);
