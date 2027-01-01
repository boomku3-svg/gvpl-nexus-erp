#!/usr/bin/env node
/**
 * Spark-compatible Firestore backup exporter using Node 22 built-in crypto and fetch.
 * Requires zero external npm packages and works on Firebase Spark free plan via
 * a least-privilege service account stored in GitHub Actions Secrets.
 *
 * Usage:
 *   node scripts/backup-firestore.mjs
 *   node scripts/backup-firestore.mjs --dry-run [output-path]
 */

import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';

export const ALLOWED_BACKUP_COLLECTIONS = [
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

// Additional durable system subcollections (ephemeral presence_sessions is intentionally excluded)
export const EXTRA_BACKUP_COLLECTIONS = ['system_counters', 'erp_rollups'];
export const ALL_EXPORT_COLLECTIONS = [...ALLOWED_BACKUP_COLLECTIONS, ...EXTRA_BACKUP_COLLECTIONS];

const DEFAULT_PROJECT_ID = 'gen-lang-client-0238064153';
const DEFAULT_DATABASE_ID = 'ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491';
const DEFAULT_WORKSPACE_ID = 'gvpl-main';
const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;

function assertSafeIdentifier(label, value) {
  if (!SAFE_ID_REGEX.test(value)) {
    throw new Error(`Invalid ${label} format: expected 1-128 alphanumeric, underscore, or hyphen characters.`);
  }
  return value;
}

function base64UrlEncode(input) {
  return Buffer.from(input)
    .toString('base64')
    .replaceAll('+', '-')
    .replaceAll('/', '_')
    .replace(/=+$/, '');
}

function createServiceAccountJwt(serviceAccount) {
  const nowSec = Math.floor(Date.now() / 1000);
  const tokenUri = serviceAccount.token_uri || 'https://oauth2.googleapis.com/token';
  if (!tokenUri.startsWith('https://')) {
    throw new Error('Service account token_uri must use HTTPS.');
  }
  const header = { alg: 'RS256', typ: 'JWT' };
  const payload = {
    iss: serviceAccount.client_email,
    scope: 'https://www.googleapis.com/auth/datastore',
    aud: tokenUri,
    iat: nowSec,
    exp: nowSec + 3600,
  };
  const unsigned = `${base64UrlEncode(JSON.stringify(header))}.${base64UrlEncode(JSON.stringify(payload))}`;
  const privateKey = String(serviceAccount.private_key || '').replace(/\\n/g, '\n');
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(unsigned);
  signer.end();
  const signature = signer.sign(privateKey);
  return { assertion: `${unsigned}.${base64UrlEncode(signature)}`, tokenUri };
}

async function fetchWithRetry(url, options, maxAttempts = 4) {
  let lastError = null;
  for (let attempt = 1; attempt <= maxAttempts; attempt += 1) {
    try {
      const response = await fetch(url, options);
      if (response.ok) return response;
      if ((response.status === 429 || response.status >= 500) && attempt < maxAttempts) {
        const delayMs = 500 * (2 ** (attempt - 1));
        await new Promise((resolve) => setTimeout(resolve, delayMs));
        continue;
      }
      const errText = await response.text();
      throw new Error(`HTTP ${response.status} from ${new URL(url).hostname}: ${errText.slice(0, 300)}`);
    } catch (err) {
      lastError = err;
      if (attempt < maxAttempts) {
        const delayMs = 500 * (2 ** (attempt - 1));
        await new Promise((resolve) => setTimeout(resolve, delayMs));
      }
    }
  }
  throw lastError || new Error('Request failed after retries.');
}

async function getAccessToken(serviceAccount) {
  const { assertion, tokenUri } = createServiceAccountJwt(serviceAccount);
  const body = new URLSearchParams({
    grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
    assertion,
  });
  const res = await fetchWithRetry(tokenUri, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });
  const json = await res.json();
  if (!json.access_token) {
    throw new Error('OAuth2 token response did not include access_token.');
  }
  return json.access_token;
}

function decodeFirestoreValue(valueObj) {
  if (!valueObj || typeof valueObj !== 'object') return null;
  if ('stringValue' in valueObj) return valueObj.stringValue;
  if ('booleanValue' in valueObj) return Boolean(valueObj.booleanValue);
  if ('integerValue' in valueObj) {
    const n = Number(valueObj.integerValue);
    return Number.isSafeInteger(n) ? n : valueObj.integerValue;
  }
  if ('doubleValue' in valueObj) return Number(valueObj.doubleValue);
  if ('nullValue' in valueObj) return null;
  if ('timestampValue' in valueObj) return valueObj.timestampValue;
  if ('bytesValue' in valueObj) return valueObj.bytesValue;
  if ('referenceValue' in valueObj) return valueObj.referenceValue;
  if ('geoPointValue' in valueObj) return valueObj.geoPointValue;
  if ('arrayValue' in valueObj) {
    const values = Array.isArray(valueObj.arrayValue?.values) ? valueObj.arrayValue.values : [];
    return values.map(decodeFirestoreValue);
  }
  if ('mapValue' in valueObj) {
    return decodeFirestoreFields(valueObj.mapValue?.fields);
  }
  return null;
}

function decodeFirestoreFields(fields) {
  const out = {};
  if (!fields || typeof fields !== 'object') return out;
  for (const [k, v] of Object.entries(fields)) {
    out[k] = decodeFirestoreValue(v);
  }
  return out;
}

function decodeDocument(doc) {
  const name = typeof doc?.name === 'string' ? doc.name : '';
  const id = name ? name.split('/').pop() : '';
  const data = decodeFirestoreFields(doc?.fields);
  return {
    id,
    ...data,
    ...(doc?.updateTime ? { _firestoreUpdateTime: doc.updateTime } : {}),
  };
}

async function fetchWorkspaceMeta(baseUrl, workspaceId, accessToken) {
  const url = `${baseUrl}/workspaces/${encodeURIComponent(workspaceId)}`;
  const res = await fetchWithRetry(url, {
    method: 'GET',
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  const doc = await res.json();
  return decodeDocument(doc);
}

async function fetchCollectionDocs(baseUrl, workspaceId, collectionName, accessToken) {
  const docs = [];
  let pageToken = '';
  do {
    const params = new URLSearchParams({ pageSize: '300' });
    if (pageToken) params.set('pageToken', pageToken);
    const url = `${baseUrl}/workspaces/${encodeURIComponent(workspaceId)}/${encodeURIComponent(collectionName)}?${params.toString()}`;
    const res = await fetchWithRetry(url, {
      method: 'GET',
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    const payload = await res.json();
    const list = Array.isArray(payload.documents) ? payload.documents : [];
    for (const rawDoc of list) {
      docs.push(decodeDocument(rawDoc));
    }
    pageToken = typeof payload.nextPageToken === 'string' ? payload.nextPageToken : '';
  } while (pageToken);
  return docs;
}

function writeJsonEnvelope(outputPath, envelope) {
  const resolved = path.resolve(outputPath);
  fs.mkdirSync(path.dirname(resolved), { recursive: true });
  fs.writeFileSync(resolved, JSON.stringify(envelope, null, 2), { encoding: 'utf8', mode: 0o600 });
  return resolved;
}

async function main() {
  const args = process.argv.slice(2);
  const dryRun = args.includes('--dry-run');
  const positionalOut = args.find((a) => !a.startsWith('--'));

  const projectId = assertSafeIdentifier(
    'FIREBASE_PROJECT_ID',
    (process.env.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID).trim()
  );
  const databaseId = assertSafeIdentifier(
    'FIRESTORE_DATABASE_ID',
    (process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim()
  );
  const workspaceId = assertSafeIdentifier(
    'WORKSPACE_ID',
    (process.env.WORKSPACE_ID || DEFAULT_WORKSPACE_ID).trim()
  );
  const outputPath =
    positionalOut ||
    process.env.BACKUP_OUTPUT_PATH ||
    `/tmp/gvpl-nexus-backup-${new Date().toISOString().replace(/[:.]/g, '-')}.json`;

  if (dryRun) {
    const collections = {};
    for (const col of ALL_EXPORT_COLLECTIONS) {
      collections[col] = {};
    }
    const envelope = {
      app: 'GVPL Nexus ERP',
      schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
      exportedAt: new Date().toISOString(),
      source: 'github-actions-dry-run',
      projectId,
      databaseId,
      workspaceId,
      workspaceMeta: { id: workspaceId, name: 'GVPL Nexus ERP (dry-run)' },
      excludedEphemeralCollections: ['presence_sessions'],
      totalDocuments: 0,
      collections,
    };
    const written = writeJsonEnvelope(outputPath, envelope);
    console.log(
      `Dry-run backup envelope written to ${written} (${ALL_EXPORT_COLLECTIONS.length} collections, 0 live reads).`
    );
    return;
  }

  const rawSaJson = (process.env.FIREBASE_SERVICE_ACCOUNT_JSON || '').trim();
  const rawSaFallback = (process.env.FIREBASE_SERVICE_ACCOUNT || '').trim();
  const saSource = rawSaJson ? 'FIREBASE_SERVICE_ACCOUNT_JSON' : 'FIREBASE_SERVICE_ACCOUNT';
  const rawSa = rawSaJson || rawSaFallback;
  if (!rawSa) {
    throw new Error(
      'Missing Firebase service account secret: set FIREBASE_SERVICE_ACCOUNT_JSON or FIREBASE_SERVICE_ACCOUNT.'
    );
  }
  let serviceAccount;
  try {
    if (rawSa.startsWith('{')) {
      serviceAccount = JSON.parse(rawSa);
    } else {
      const decoded = Buffer.from(rawSa.replace(/\s+/g, ''), 'base64').toString('utf8');
      serviceAccount = JSON.parse(decoded);
    }
  } catch {
    throw new Error(`${saSource} is neither valid JSON nor valid base64-encoded service account JSON.`);
  }
  if (serviceAccount.type !== 'service_account') {
    throw new Error(`${saSource} must have type="service_account".`);
  }
  if (!serviceAccount.client_email || !serviceAccount.private_key) {
    throw new Error(`${saSource} must contain client_email and private_key.`);
  }

  const effectiveProjectId = projectId || serviceAccount.project_id;
  assertSafeIdentifier('effective projectId', effectiveProjectId);
  let accessToken;
  try {
    accessToken = await getAccessToken(serviceAccount);
  } catch (err) {
    const msg = err?.message || String(err);
    throw new Error(
      `OAuth token exchange failed for ${serviceAccount.client_email} (${saSource}): ${msg}`
    );
  }
  const baseUrl = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(effectiveProjectId)}/databases/${encodeURIComponent(databaseId)}/documents`;

  let workspaceMeta;
  const collections = {};
  let totalDocs = 0;
  try {
    workspaceMeta = await fetchWorkspaceMeta(baseUrl, workspaceId, accessToken);
    for (const colName of ALL_EXPORT_COLLECTIONS) {
      const docs = await fetchCollectionDocs(baseUrl, workspaceId, colName, accessToken);
      const colMap = {};
      for (const d of docs) {
        const { id, ...rest } = d;
        const docId = String(id || '').trim();
        if (docId) {
          colMap[docId] = rest;
        }
      }
      collections[colName] = colMap;
      const docCount = Object.keys(colMap).length;
      totalDocs += docCount;
      console.log(`Exported ${colName}: ${docCount} docs`);
    }
  } catch (err) {
    const msg = err?.message || String(err);
    if (/HTTP 403|PERMISSION_DENIED/i.test(msg)) {
      throw new Error(
        `Insufficient IAM permissions for ${serviceAccount.client_email} (${saSource}) on project '${effectiveProjectId}'. Grant Cloud Datastore Viewer (roles/datastore.viewer) and Service Usage Consumer (roles/serviceusage.serviceUsageConsumer). Original error: ${msg}`
      );
    }
    throw err;
  }

  const envelope = {
    app: 'GVPL Nexus ERP',
    schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
    exportedAt: new Date().toISOString(),
    source: 'github-actions-scheduled',
    projectId: effectiveProjectId,
    databaseId,
    workspaceId,
    workspaceMeta,
    excludedEphemeralCollections: ['presence_sessions'],
    totalDocuments: totalDocs,
    collections,
  };

  const written = writeJsonEnvelope(outputPath, envelope);
  console.log(
    `Backup complete: ${written} (${ALL_EXPORT_COLLECTIONS.length} collections, ${totalDocs} documents).`
  );
}

main().catch((err) => {
  console.error(`Backup failed: ${err?.message || String(err)}`);
  process.exit(1);
});
