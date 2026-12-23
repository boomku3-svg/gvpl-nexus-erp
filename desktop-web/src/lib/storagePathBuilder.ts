export type ErpTreeDomain =
  | 'Store'
  | 'Quality_Control'
  | 'Production'
  | 'Dispatch'
  | 'System_Backups';

export interface ErpTreeFolderDef {
  id:
    | 'STORE_INWARD'
    | 'STORE_OUTWARD'
    | 'STORE_REJECTION'
    | 'STORE_TOTAL_STOCK'
    | 'STORE_JOB_WORK'
    | 'QC_MTC_3_1'
    | 'QC_IBR_III_G'
    | 'QC_NDT_REPORTS'
    | 'PROD_CASTING'
    | 'PROD_FORGING'
    | 'PROD_MACHINING'
    | 'PROD_TESTING'
    | 'DISPATCH_INVOICES_POS'
    | 'SYSTEM_BACKUPS_JSON';
  relativePath: string;
  label: string;
  domain: ErpTreeDomain;
}

export const DEFAULT_ERP_ROOT_FOLDER = 'GVPL_ERP';

export const CANONICAL_ERP_TREE_FOLDERS: readonly ErpTreeFolderDef[] = [
  { id: 'STORE_INWARD', relativePath: 'Store/Main_Storage/Inward', label: 'Store Inward (GRN)', domain: 'Store' },
  { id: 'STORE_OUTWARD', relativePath: 'Store/Main_Storage/Outward', label: 'Store Outward (Issue)', domain: 'Store' },
  { id: 'STORE_REJECTION', relativePath: 'Store/Main_Storage/Rejection', label: 'Store Rejection & Scrap', domain: 'Store' },
  { id: 'STORE_TOTAL_STOCK', relativePath: 'Store/Main_Storage/Total_Stock', label: 'Total Stock & Drawings', domain: 'Store' },
  { id: 'STORE_JOB_WORK', relativePath: 'Store/Job_Work', label: 'Outsource & Job Work', domain: 'Store' },
  { id: 'QC_MTC_3_1', relativePath: 'Quality_Control/MTC_EN_10204_3_1', label: 'EN 10204 3.1 MTC', domain: 'Quality_Control' },
  { id: 'QC_IBR_III_G', relativePath: 'Quality_Control/IBR_Form_III_G', label: 'IBR Form III-G', domain: 'Quality_Control' },
  { id: 'QC_NDT_REPORTS', relativePath: 'Quality_Control/NDT_Reports', label: 'NDT, TPI & Calibration', domain: 'Quality_Control' },
  { id: 'PROD_CASTING', relativePath: 'Production/Casting', label: 'Production - Casting', domain: 'Production' },
  { id: 'PROD_FORGING', relativePath: 'Production/Forging', label: 'Production - Forging', domain: 'Production' },
  { id: 'PROD_MACHINING', relativePath: 'Production/Machining', label: 'Production - Machining & PRC', domain: 'Production' },
  { id: 'PROD_TESTING', relativePath: 'Production/Testing', label: 'Production - Testing & Assembly', domain: 'Production' },
  { id: 'DISPATCH_INVOICES_POS', relativePath: 'Dispatch/Invoices_and_POs', label: 'Invoices, POs & Dispatch', domain: 'Dispatch' },
  { id: 'SYSTEM_BACKUPS_JSON', relativePath: 'System_Backups/Database_JSON_Snapshots', label: 'Database JSON Snapshots', domain: 'System_Backups' },
] as const;

const FOLDER_BY_ID: Record<ErpTreeFolderDef['id'], ErpTreeFolderDef> = Object.fromEntries(
  CANONICAL_ERP_TREE_FOLDERS.map((f) => [f.id, f])
) as Record<ErpTreeFolderDef['id'], ErpTreeFolderDef>;

export const SYSTEM_BACKUPS_RELATIVE_PATH = FOLDER_BY_ID.SYSTEM_BACKUPS_JSON.relativePath;

export function sanitizeRootFolder(rootFolder?: string | null): string {
  const cleaned = (rootFolder || '')
    .trim()
    .replace(/^\/+|\/+$/g, '')
    .replace(/[^a-zA-Z0-9._/-]+/g, '_')
    .replace(/\/+/g, '/')
    .replace(/^\/+|\/+$/g, '');
  return cleaned || DEFAULT_ERP_ROOT_FOLDER;
}

export function sanitizePathSegment(raw?: string | null, fallback = 'file'): string {
  const cleaned = (raw || '')
    .trim()
    .replace(/[^a-zA-Z0-9._-]+/g, '_')
    .replace(/_+/g, '_')
    .replace(/^_+|_+$/g, '');
  return cleaned || fallback;
}

export function resolveErpTreeFolder(categoryPrefix?: string | null, hint?: string | null): ErpTreeFolderDef {
  const token = `${categoryPrefix || ''} ${hint || ''}`.trim().toUpperCase();
  if (token.includes('SNAPSHOT') || token.includes('BACKUP') || token.includes('JSON_EXPORT')) {
    return FOLDER_BY_ID.SYSTEM_BACKUPS_JSON;
  }
  if (token.includes('IBR') || token.includes('FORM_III') || token.includes('III_G')) {
    return FOLDER_BY_ID.QC_IBR_III_G;
  }
  if (token.includes('MTC') || token.includes('3_1') || token.includes('EN_10204') || token.includes('VALVE_SERIAL')) {
    return FOLDER_BY_ID.QC_MTC_3_1;
  }
  if (
    token.includes('NDT') ||
    token.includes('CALIBRATION') ||
    token.includes('NABL') ||
    token.includes('TPI') ||
    token.includes('CAPA') ||
    token.includes('QC') ||
    token.includes('PDI')
  ) {
    return FOLDER_BY_ID.QC_NDT_REPORTS;
  }
  if (token.includes('JOB_WORK') || token.includes('JOBWORK') || token.includes('OUTSOURCE') || token.includes('CHALLAN_OUT')) {
    return FOLDER_BY_ID.STORE_JOB_WORK;
  }
  if (token.includes('REJECTION') || token.includes('SCRAP')) {
    return FOLDER_BY_ID.STORE_REJECTION;
  }
  if (token.includes('OUTWARD') || token.includes('RM_ISSUE') || token.includes('TOOL_ISSUE') || token.includes('ISSUE')) {
    return FOLDER_BY_ID.STORE_OUTWARD;
  }
  if (token.includes('INWARD') || token.includes('GRN')) {
    return FOLDER_BY_ID.STORE_INWARD;
  }
  if (token.includes('CASTING') || token.includes('FOUNDRY')) {
    return FOLDER_BY_ID.PROD_CASTING;
  }
  if (token.includes('FORGING') || token.includes('FORGE')) {
    return FOLDER_BY_ID.PROD_FORGING;
  }
  if (token.includes('TESTING') || token.includes('HYDRO') || token.includes('PNEUMATIC') || token.includes('ASSEMBLY')) {
    return FOLDER_BY_ID.PROD_TESTING;
  }
  if (token.includes('PRODUCTION') || token.includes('PRC') || token.includes('MACHIN') || token.includes('VMC')) {
    return FOLDER_BY_ID.PROD_MACHINING;
  }
  if (
    token.includes('DISPATCH') ||
    token.includes('INVOICE') ||
    token.includes('PURCHASE') ||
    token.includes('PO_') ||
    token.endsWith('_PO') ||
    token === 'PO' ||
    token.includes('BILL') ||
    token.includes('SALES') ||
    token.includes('CHALLAN')
  ) {
    return FOLDER_BY_ID.DISPATCH_INVOICES_POS;
  }
  if (
    token.includes('TOTAL_STOCK') ||
    token.includes('STOCK') ||
    token.includes('ITEM') ||
    token.includes('DRAWING') ||
    token.includes('CAD') ||
    token.includes('BOM') ||
    token.includes('NPD')
  ) {
    return FOLDER_BY_ID.STORE_TOTAL_STOCK;
  }
  return FOLDER_BY_ID.STORE_TOTAL_STOCK;
}

export function resolveFolderForCollection(collectionName: string): ErpTreeFolderDef {
  switch (collectionName.trim().toLowerCase()) {
    case 'store_transactions':
    case 'items':
    case 'bom_definitions':
    case 'gate_and_audit_records':
      return FOLDER_BY_ID.STORE_TOTAL_STOCK;
    case 'outsource_challans':
    case 'vendor_rates':
      return FOLDER_BY_ID.STORE_JOB_WORK;
    case 'ibr_mtcs':
    case 'ibr_logs':
    case 'ibr_moves':
    case 'ibr_orders':
      return FOLDER_BY_ID.QC_IBR_III_G;
    case 'valve_serials':
      return FOLDER_BY_ID.QC_MTC_3_1;
    case 'qc_records':
    case 'capa_records':
    case 'qa_compliance_records':
      return FOLDER_BY_ID.QC_NDT_REPORTS;
    case 'prcs':
    case 'process_logs':
    case 'machine_downtime':
    case 'tooling_assets':
    case 'shift_attendance':
      return FOLDER_BY_ID.PROD_MACHINING;
    case 'sales_docs':
    case 'dispatches':
    case 'purchase_orders':
    case 'finance_vouchers':
    case 'banking_compliance_records':
    case 'crm_and_service_records':
      return FOLDER_BY_ID.DISPATCH_INVOICES_POS;
    default:
      return FOLDER_BY_ID.SYSTEM_BACKUPS_JSON;
  }
}

export function buildStorageFileName(
  originalFileName: string,
  categoryPrefix = '',
  refNo = ''
): string {
  const rawName = (originalFileName || '').trim() || 'ERP_Document.pdf';
  const dotIdx = rawName.lastIndexOf('.');
  const base = dotIdx > 0 ? rawName.slice(0, dotIdx) : rawName;
  const ext =
    dotIdx > 0 && dotIdx < rawName.length - 1
      ? '.' + rawName.slice(dotIdx + 1).replace(/[^a-zA-Z0-9]+/g, '').slice(0, 10)
      : '';
  const prefix = [categoryPrefix, refNo]
    .map((s) => sanitizePathSegment(s, ''))
    .filter(Boolean)
    .join('_');
  const cleanBase = sanitizePathSegment(base, 'ERP_Document');
  const combined =
    prefix && !cleanBase.toLowerCase().startsWith(prefix.toLowerCase())
      ? `${prefix}_${cleanBase}`
      : cleanBase;
  return (combined.slice(0, 140) + ext).slice(0, 160);
}

export function buildFullTreeFolderPath(
  rootFolder = DEFAULT_ERP_ROOT_FOLDER,
  categoryPrefix = '',
  hint = ''
): string {
  const folder = resolveErpTreeFolder(categoryPrefix, hint);
  return `${sanitizeRootFolder(rootFolder)}/${folder.relativePath}`;
}

export function buildStorageFilePath(opts: {
  rootFolder?: string;
  categoryPrefix?: string;
  refNo?: string;
  originalFileName: string;
  hint?: string;
}): string {
  const dir = buildFullTreeFolderPath(opts.rootFolder, opts.categoryPrefix, opts.hint);
  const name = buildStorageFileName(opts.originalFileName, opts.categoryPrefix || '', opts.refNo || '');
  return `${dir}/${name}`;
}

export function folderSegmentsForTreePath(
  rootFolder = DEFAULT_ERP_ROOT_FOLDER,
  categoryPrefix = '',
  hint = ''
): string[] {
  return buildFullTreeFolderPath(rootFolder, categoryPrefix, hint)
    .split('/')
    .filter(Boolean);
}

export function buildDatabaseSnapshotPath(
  rootFolder = DEFAULT_ERP_ROOT_FOLDER,
  timestampLabel?: string
): string {
  const ts =
    timestampLabel ||
    new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  const safeTs = sanitizePathSegment(ts, 'snapshot');
  return `${sanitizeRootFolder(rootFolder)}/${FOLDER_BY_ID.SYSTEM_BACKUPS_JSON.relativePath}/GVPL_ERP_Snapshot_${safeTs}.json`;
}

export function buildCollectionMirrorPath(
  rootFolder = DEFAULT_ERP_ROOT_FOLDER,
  collectionName: string,
  docId = ''
): string {
  const safeCol = sanitizePathSegment(collectionName, 'collection');
  const base = `${sanitizeRootFolder(rootFolder)}/${FOLDER_BY_ID.SYSTEM_BACKUPS_JSON.relativePath}/collections/${safeCol}`;
  return docId ? `${base}/${sanitizePathSegment(docId, 'doc')}.json` : `${base}.json`;
}
