import { ERP_CONSTANTS } from '../types/erp';

export const WORKSPACE_COLLECTIONS: Array<{ key: string; label: string }> = [
  { key: 'company_info', label: 'Company Info' },
  { key: 'config_masters', label: 'Config Masters' },
  { key: 'employees', label: 'Employees' },
  { key: 'members', label: 'Cloud Members' },
  { key: 'parties', label: 'Accounts & Parties' },
  { key: 'items', label: 'Item Master' },
  { key: 'purchase_orders', label: 'Purchase Docs' },
  { key: 'store_transactions', label: 'Store Ledger' },
  { key: 'prcs', label: 'Production PRCs' },
  { key: 'process_logs', label: 'Stage Process Logs' },
  { key: 'outsource_challans', label: 'Outsource Challans' },
  { key: 'qc_records', label: 'QC & NDT Reports' },
  { key: 'sales_docs', label: 'Sales Docs' },
  { key: 'dispatches', label: 'Packing & Dispatch' },
  { key: 'shift_attendance', label: 'Shift Attendance' },
  { key: 'machine_downtime', label: 'Machine Downtime' },
  { key: 'audit_logs', label: 'Audit Logs' },
  { key: 'team_messages', label: 'Team Messages' },
  { key: 'finance_vouchers', label: 'Finance Vouchers' },
  { key: 'valve_serials', label: 'Valve Serials' },
  { key: 'bom_definitions', label: 'BOM Definitions' },
  { key: 'capa_records', label: 'CAPA Records' },
  { key: 'vendor_rates', label: 'Vendor Rates' },
  { key: 'factory_expenses', label: 'Factory Expenses' },
  { key: 'payroll_records', label: 'Payroll Records' },
  { key: 'gate_and_audit_records', label: 'Gate & Stock Audits' },
  { key: 'tooling_assets', label: 'Tooling & Dies' },
  { key: 'qa_compliance_records', label: 'QA Compliance' },
  { key: 'crm_and_service_records', label: 'CRM & Warranty' },
  { key: 'banking_compliance_records', label: 'Banking & TDS' },
  { key: 'ibr_mtcs', label: 'IBR MTC Vault' },
  { key: 'ibr_logs', label: 'IBR Usage Logs' },
  { key: 'ibr_moves', label: 'IBR Custody Moves' },
  { key: 'ibr_orders', label: 'IBR Manual Orders' },
  { key: 'ai_learning_memory', label: 'AI Learning Memory' },
  { key: 'ai_config', label: 'AI & Workspace Config' },
];

export type StorageProfileMode = 'PRIMARY' | 'CUSTOM_BACKUP';

export interface CollectionUsageStat {
  key: string;
  label: string;
  docCount: number;
  estimatedBytes: number;
}

export interface StorageUsageReport {
  totalDocs: number;
  estimatedBytes: number;
  sparkQuotaBytes: number;
  stats: CollectionUsageStat[];
  measuredAt: string;
  failedCollections?: Record<string, string>;
}

export interface StorageTransferProgress {
  running: boolean;
  phase: string;
  collectionIndex: number;
  totalCollections: number;
  copiedDocs: number;
  summary?: string;
  error?: string;
  failedCollections?: Record<string, string>;
}

export function buildOfficialFirebaseUrls(projectId: string): Record<string, string> {
  const safeId = (projectId || ERP_CONSTANTS.DEFAULT_PROJECT_ID)
    .trim()
    .replace(/[^a-zA-Z0-9-]/g, '') || ERP_CONSTANTS.DEFAULT_PROJECT_ID;
  return {
    BILLING: `https://console.firebase.google.com/project/${safeId}/usage/details`,
    FIRESTORE: `https://console.firebase.google.com/project/${safeId}/firestore`,
    STORAGE: `https://console.firebase.google.com/project/${safeId}/storage`,
    GCP_BILLING: `https://console.cloud.google.com/billing?project=${safeId}`,
    AI_STUDIO: 'https://aistudio.google.com/app/apikey',
  };
}

export function isTransientStorageError(err: unknown): boolean {
  const code = String((err as { code?: string })?.code || '').toLowerCase();
  const msg = (err instanceof Error ? err.message : String(err || '')).toLowerCase();
  if (
    code.includes('permission-denied') ||
    code.includes('unauthenticated') ||
    code.includes('invalid-argument') ||
    code.includes('not-found') ||
    msg.includes('permission_denied') ||
    msg.includes('permission denied') ||
    msg.includes('missing or insufficient permissions') ||
    msg.includes('unauthenticated')
  ) {
    return false;
  }
  return (
    code.includes('unavailable') ||
    code.includes('deadline-exceeded') ||
    code.includes('aborted') ||
    code.includes('resource-exhausted') ||
    msg.includes('timeout') ||
    msg.includes('unavailable') ||
    msg.includes('network')
  );
}

export function formatStorageError(err: unknown): string {
  const code = String((err as { code?: string })?.code || '').toLowerCase();
  const raw = err instanceof Error ? err.message : String(err || 'Unknown storage error');
  if (code.includes('permission-denied') || raw.toLowerCase().includes('insufficient permissions')) {
    return 'PERMISSION_DENIED (Firestore rules/auth denied access)';
  }
  if (code.includes('unauthenticated')) {
    return 'UNAUTHENTICATED (sign-in required on target project)';
  }
  if (code.includes('resource-exhausted')) {
    return 'RESOURCE_EXHAUSTED (Spark/Blaze quota exceeded)';
  }
  if (code.includes('unavailable') || code.includes('deadline-exceeded')) {
    return `NETWORK_UNAVAILABLE (${raw})`;
  }
  return raw;
}

export function summarizeStorageFailures(failed: Record<string, string>): string {
  const entries = Object.entries(failed);
  if (entries.length === 0) return '';
  const preview = entries
    .slice(0, 4)
    .map(([k, v]) => `${k}: ${v}`)
    .join('; ');
  const suffix = entries.length > 4 ? ` (+${entries.length - 4} more)` : '';
  return `Failed collections (${entries.length}): ${preview}${suffix}`;
}

export async function retryWithBackoff<T>(
  fn: () => Promise<T>,
  maxAttempts: number = 3,
  initialDelayMs: number = 250,
): Promise<T> {
  let attempt = 0;
  let delayMs = initialDelayMs;
  let lastError: unknown;
  while (attempt < maxAttempts) {
    try {
      return await fn();
    } catch (err) {
      lastError = err;
      attempt += 1;
      if (attempt >= maxAttempts || !isTransientStorageError(err)) {
        throw err;
      }
      await new Promise((resolve) => setTimeout(resolve, delayMs));
      delayMs = Math.min(2000, delayMs * 2);
    }
  }
  throw lastError instanceof Error ? lastError : new Error('Storage operation failed');
}

/**
 * Normalizes a collection node from backup JSON supporting BOTH canonical docId-keyed maps
 * (`{ "docId": { ... } }`) AND array-based backups (`[ { "_id": "docId", ... } ]`).
 */
export function extractRestoreEntries(
  colName: string,
  colRaw: unknown,
): Array<[string, Record<string, unknown>]> {
  const entries: Array<[string, Record<string, unknown>]> = [];
  if (Array.isArray(colRaw)) {
    colRaw.forEach((rawRow, idx) => {
      if (!rawRow || typeof rawRow !== 'object' || Array.isArray(rawRow)) return;
      const row = { ...(rawRow as Record<string, unknown>) };
      const rawId = typeof row._id === 'string' && row._id.trim()
        ? row._id.trim()
        : typeof row.id === 'string' && row.id.trim()
          ? row.id.trim()
          : `${colName}_rst_${idx + 1}`;
      delete row._id;
      entries.push([rawId, row]);
    });
    return entries;
  }
  if (colRaw && typeof colRaw === 'object') {
    for (const [docId, rawDoc] of Object.entries(colRaw as Record<string, unknown>)) {
      const cleanId = docId.trim();
      if (!cleanId || !rawDoc || typeof rawDoc !== 'object' || Array.isArray(rawDoc)) continue;
      const row = { ...(rawDoc as Record<string, unknown>) };
      delete row._id;
      entries.push([cleanId, row]);
    }
  }
  return entries;
}
