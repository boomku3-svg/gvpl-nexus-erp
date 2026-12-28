import type { ConfigMasterRecord, ErpDestination, WorkspaceMember } from '../types/erp';

export interface PermissionPageDef {
  key: string;
  label: string;
  hasApprove?: boolean;
}

export interface PermissionModuleDef {
  id: string;
  label: string;
  legacySummaryKey?: string;
  pages: PermissionPageDef[];
}

export interface ReportPermissionDef {
  key: string;
  label: string;
}

export interface ReportModuleDef {
  id: string;
  label: string;
  reports: ReportPermissionDef[];
}

export type PermissionAction = 'R' | 'W' | 'M' | 'D' | 'A';

export const GENERAL_PERMISSION_MODULES: PermissionModuleDef[] = [
  {
    id: 'configuration',
    label: 'Configuration',
    legacySummaryKey: 'Configuration',
    pages: [
      { key: 'gen:configuration:company_info', label: 'Company Info' },
      { key: 'gen:configuration:terms', label: 'Terms' },
      { key: 'gen:configuration:transport', label: 'Transport' },
      { key: 'gen:configuration:hsn_master', label: 'HSN Master' },
      { key: 'gen:configuration:tax_master', label: 'Tax Master' },
      { key: 'gen:configuration:tax_class', label: 'Tax Class' },
      { key: 'gen:configuration:expense_master', label: 'Expense Master' },
      { key: 'gen:configuration:group_master', label: 'Group Master' },
      { key: 'gen:configuration:test_type', label: 'Test Type' },
      { key: 'gen:configuration:currency_master', label: 'Currency Master' },
      { key: 'gen:configuration:machining_grade', label: 'Machining Grade' },
    ],
  },
  {
    id: 'account_master',
    label: 'Account Master',
    legacySummaryKey: 'Account Master',
    pages: [
      { key: 'gen:account_master:customer', label: 'Customer' },
      { key: 'gen:account_master:supplier', label: 'Supplier' },
      { key: 'gen:account_master:vendor', label: 'Vendor' },
    ],
  },
  {
    id: 'item_master',
    label: 'Item Master',
    legacySummaryKey: 'Item Master',
    pages: [
      { key: 'gen:item_master:item_category', label: 'Item Category' },
      { key: 'gen:item_master:products', label: 'Products' },
      { key: 'gen:item_master:product_group', label: 'Product Group' },
      { key: 'gen:item_master:raw_material', label: 'Raw Material' },
      { key: 'gen:item_master:consumable', label: 'Consumable' },
      { key: 'gen:item_master:semi_finish', label: 'Semi Finish' },
      { key: 'gen:item_master:packing_material', label: 'Packing Material' },
      { key: 'gen:item_master:machine_master', label: 'Machine Master' },
      { key: 'gen:item_master:gauge_instruments', label: 'Gauge & Instruments' },
      { key: 'gen:item_master:material_grade', label: 'Material Grade' },
      { key: 'gen:item_master:scrap_group', label: 'Scrap Group' },
    ],
  },
  {
    id: 'user_master',
    label: 'User Master',
    legacySummaryKey: 'User Master',
    pages: [
      { key: 'gen:user_master:user_master', label: 'User Master' },
      { key: 'gen:user_master:user_permission', label: 'User Permission' },
      { key: 'gen:user_master:user_category', label: 'User Category' },
      { key: 'gen:user_master:departments', label: 'Departments' },
      { key: 'gen:user_master:designations', label: 'Designations' },
      { key: 'gen:user_master:shift', label: 'Shift' },
    ],
  },
  {
    id: 'purchase',
    label: 'Purchase',
    legacySummaryKey: 'Purchase',
    pages: [
      { key: 'gen:purchase:purchase_indent', label: 'Purchase Indent' },
      { key: 'gen:purchase:purchase_rfq', label: 'Purchase RFQ' },
      { key: 'gen:purchase:purchase_order', label: 'Purchase Order' },
    ],
  },
  {
    id: 'store',
    label: 'Store',
    legacySummaryKey: 'Store',
    pages: [
      { key: 'gen:store:store_location', label: 'Store Location' },
      { key: 'gen:store:stock_register', label: 'Stock Register' },
      { key: 'gen:store:grn', label: 'GRN' },
      { key: 'gen:store:rm_sf_issue', label: 'RM/SF Issue' },
      { key: 'gen:store:tool_issue', label: 'Tool Issue' },
      { key: 'gen:store:inspection', label: 'Inspection' },
      { key: 'gen:store:purchase_request', label: 'Purchase Request' },
      { key: 'gen:store:stock_verification', label: 'Stock Verification' },
      { key: 'gen:store:manual_rejection', label: 'Manual Rejection' },
      { key: 'gen:store:opening_stock', label: 'Opening Stock' },
      { key: 'gen:store:out_challan', label: 'Out Challan' },
    ],
  },
  {
    id: 'production',
    label: 'Production',
    legacySummaryKey: 'Production',
    pages: [
      { key: 'gen:production:order_demand', label: 'Order Demand' },
      { key: 'gen:production:mrp', label: 'MRP' },
      { key: 'gen:production:sop_desk', label: 'SOP Desk' },
      { key: 'gen:production:production_log', label: 'Production Log' },
      { key: 'gen:production:production_log_qr', label: 'Production Log(QR)' },
      { key: 'gen:production:outsource', label: 'Outsource' },
      { key: 'gen:production:process', label: 'Process' },
      { key: 'gen:production:reason_master', label: 'Reason Master' },
    ],
  },
  {
    id: 'quality',
    label: 'Quality',
    legacySummaryKey: 'Quality & NDT',
    pages: [
      { key: 'gen:quality:inward_qc', label: 'Inward Qc' },
      { key: 'gen:quality:rejection_review', label: 'Rejection Review' },
      { key: 'gen:quality:sar_ipr', label: 'SAR/IPR' },
      { key: 'gen:quality:vendor_inspection', label: 'Vendor Inspection' },
      { key: 'gen:quality:pdi', label: 'PDI' },
      { key: 'gen:quality:final_inspection', label: 'Final Inspection' },
      { key: 'gen:quality:gauges_inst_stock', label: 'Gauges & Inst. Stock' },
      { key: 'gen:quality:qc_challan', label: 'QC Challan' },
      { key: 'gen:quality:ibr', label: 'IBR Forging & MTC' },
    ],
  },
  {
    id: 'maintenance',
    label: 'Maintenance',
    legacySummaryKey: 'Maintenance',
    pages: [
      { key: 'gen:maintenance:machine_breakdown', label: 'Machine Breakdown', hasApprove: true },
      { key: 'gen:maintenance:preventive_activities', label: 'Preventive Activities', hasApprove: true },
      { key: 'gen:maintenance:maintenance_plan', label: 'Maintenance Plan', hasApprove: true },
      { key: 'gen:maintenance:production_request', label: 'Production Request', hasApprove: true },
    ],
  },
  {
    id: 'sales',
    label: 'Sales',
    legacySummaryKey: 'Packing & Dispatch',
    pages: [
      { key: 'gen:sales:sales_enquiry', label: 'Sales Enquiry' },
      { key: 'gen:sales:sales_quotation', label: 'Sales Quotation', hasApprove: true },
      { key: 'gen:sales:sales_order', label: 'Sales Order' },
      { key: 'gen:sales:packing', label: 'Packing' },
      { key: 'gen:sales:delivery_challan', label: 'Delivery Challan' },
    ],
  },
  {
    id: 'npd',
    label: 'NPD',
    legacySummaryKey: 'NPD',
    pages: [
      { key: 'gen:npd:sales_enquiry', label: 'Sales Enquiry', hasApprove: true },
    ],
  },
  {
    id: 'finance_payroll',
    label: 'Finance & Payroll',
    legacySummaryKey: 'Account Master',
    pages: [
      { key: 'gen:finance:vouchers', label: 'Accounts & Vouchers', hasApprove: true },
      { key: 'gen:finance:banking_tds', label: 'Banking, PDC & TDS' },
      { key: 'gen:hr:payroll', label: 'HR Payroll, OT & Upad', hasApprove: true },
      { key: 'gen:store:gate_audit', label: 'Gate Pass, RGP & Stock Audit', hasApprove: true },
      { key: 'gen:prod:tooling', label: 'Tooling, Patterns & Dies' },
    ],
  },
];

export const REPORT_PERMISSION_MODULES: ReportModuleDef[] = [
  {
    id: 'purchase',
    label: 'Purchase',
    reports: [
      { key: 'rpt:purchase:enquiry_register', label: 'Enquiry Register' },
      { key: 'rpt:purchase:purchase_order_monitoring', label: 'Purchase Order Monitoring' },
      { key: 'rpt:purchase:purchase_inward', label: 'Purchase Inward' },
      { key: 'rpt:purchase:supplier_wise_item', label: 'Supplier Wise Item & Item Wise Supplier' },
      { key: 'rpt:purchase:incoming_rejection_short', label: 'Incoming Rejection/Short' },
    ],
  },
  {
    id: 'store',
    label: 'Store',
    reports: [
      { key: 'rpt:store:stock_register', label: 'Stock Register' },
      { key: 'rpt:store:issue_register', label: 'Issue Register' },
      { key: 'rpt:store:inventory_monitoring', label: 'Inventory Monitoring' },
      { key: 'rpt:store:bill_of_material', label: 'Bill Of Material' },
    ],
  },
  {
    id: 'production',
    label: 'Production',
    reports: [
      { key: 'rpt:production:prc_register', label: 'PRC Register' },
      { key: 'rpt:production:outsource_register', label: 'Outsource Register' },
      { key: 'rpt:production:stage_wise_production', label: 'Stage Wise Production' },
      { key: 'rpt:production:production_analysis', label: 'Production Analysis' },
      { key: 'rpt:production:production_log_sheet', label: 'Production Log Sheet' },
      { key: 'rpt:production:down_time_report', label: 'Down Time Report' },
      { key: 'rpt:production:oee_register', label: 'OEE Register' },
    ],
  },
  {
    id: 'quality',
    label: 'Quality',
    reports: [
      { key: 'rpt:quality:supplier_rating_summary', label: 'Supplier Rating Summary' },
      { key: 'rpt:quality:supplier_rating', label: 'Supplier Rating' },
      { key: 'rpt:quality:vendor_rating', label: 'Vendor Rating' },
      { key: 'rpt:quality:rejection_monitoring', label: 'Rejection Monitoring' },
      { key: 'rpt:quality:pareto_analysis_report', label: 'Pareto Analysis Report' },
      { key: 'rpt:quality:cost_of_poor_quality', label: 'Cost Of Poor Quality' },
    ],
  },
  {
    id: 'maintenance',
    label: 'Maintenance',
    reports: [
      { key: 'rpt:maintenance:machine_report', label: 'Machine Report' },
      { key: 'rpt:maintenance:maintenance_log_book', label: 'Maintenance Log Book' },
      { key: 'rpt:maintenance:breakdown_maintenance_register', label: 'Breakdown Maintenance Register' },
    ],
  },
  {
    id: 'sales',
    label: 'Sales & Dispatch',
    reports: [
      { key: 'rpt:sales:order_monitoring', label: 'Order Monitoring' },
      { key: 'rpt:sales:quotation_pipeline', label: 'Quotation & Conversion' },
      { key: 'rpt:sales:dispatch_pod_register', label: 'Dispatch, Packing & POD' },
    ],
  },
  {
    id: 'accounts',
    label: 'Accounts & GST',
    reports: [
      { key: 'rpt:accounts:gst_aging_register', label: 'GST Sales, Purchase & Aging' },
    ],
  },
  {
    id: 'npd',
    label: 'NPD',
    reports: [
      { key: 'rpt:npd:feasibility_pipeline', label: 'NPD Feasibility & Samples' },
    ],
  },
];

export const TOTAL_GENERAL_PAGES = GENERAL_PERMISSION_MODULES.reduce((acc, m) => acc + m.pages.length, 0);
export const TOTAL_REPORT_PAGES = REPORT_PERMISSION_MODULES.reduce((acc, m) => acc + m.reports.length, 0);

const ACTION_ORDER: PermissionAction[] = ['R', 'W', 'M', 'D', 'A'];

export function parsePermFlags(raw?: string): Set<PermissionAction> {
  const out = new Set<PermissionAction>();
  if (!raw) return out;
  const cleaned = raw.toUpperCase().replace(/[^RWMDA]/g, '');
  for (const ch of cleaned) {
    if (ch === 'R' || ch === 'W' || ch === 'M' || ch === 'D' || ch === 'A') {
      out.add(ch);
    }
  }
  return out;
}

export function serializePermFlags(flags: Set<PermissionAction>): string {
  return ACTION_ORDER.filter((a) => flags.has(a)).join('');
}

export function summarizeModulePermissions(rawMap: Record<string, string>): Record<string, string> {
  const clean: Record<string, string> = {};
  for (const [k, v] of Object.entries(rawMap)) {
    if (k.startsWith('_')) continue;
    const flags = serializePermFlags(parsePermFlags(v));
    if (flags) {
      clean[k] = flags;
    }
  }

  let anyRead = false;
  let anyWriteOrModify = false;

  for (const mod of GENERAL_PERMISSION_MODULES) {
    const summaryKey = mod.legacySummaryKey || (mod.id === 'maintenance' ? 'Maintenance' : mod.id === 'npd' ? 'NPD' : undefined);
    const union = new Set<PermissionAction>();
    for (const p of mod.pages) {
      parsePermFlags(clean[p.key]).forEach((f) => union.add(f));
    }
    if (union.has('R')) anyRead = true;
    if (union.has('W') || union.has('M') || union.has('D') || union.has('A')) anyWriteOrModify = true;
    if (summaryKey) {
      if (union.size > 0) {
        clean[summaryKey] = ACTION_ORDER.filter((a) => union.has(a)).join(',');
      } else {
        delete clean[summaryKey];
      }
    }
  }

  if (!anyRead) {
    anyRead = Object.entries(clean).some(([k, v]) => k.startsWith('rpt:') && parsePermFlags(v).has('R'));
  }

  clean['_granular'] = '1';
  clean['_mode'] = anyWriteOrModify ? 'CUSTOM' : anyRead ? 'READ_ONLY' : 'NONE';
  return clean;
}

export function isGranularConfigured(perms?: Record<string, string> | null): boolean {
  if (!perms) return false;
  if (perms['_granular'] === '1') return true;
  return Object.keys(perms).some((k) => k.startsWith('gen:') || k.startsWith('rpt:'));
}

export function effectiveAccessMode(perms?: Record<string, string> | null, role?: string | null): string {
  if (role === 'admin') return 'FULL ADMIN';
  if (role === 'viewer') return 'READ ONLY';
  if (!perms || Object.keys(perms).length === 0) {
    return role && ['manager', 'staff', 'operator', 'qc'].includes(role) ? 'DEFAULT ROLE' : 'READ ONLY';
  }
  if (perms['_mode'] === 'NONE') return 'NO ACCESS';
  if (perms['_mode'] === 'READ_ONLY') return 'READ ONLY';
  const hasWrite = Object.entries(perms).some(([k, v]) => {
    if (k.startsWith('_')) return false;
    const f = parsePermFlags(v);
    return f.has('W') || f.has('M') || f.has('D') || f.has('A');
  });
  const hasRead = Object.entries(perms).some(([k, v]) => !k.startsWith('_') && parsePermFlags(v).has('R'));
  if (hasWrite) return 'CUSTOM WRITE';
  if (hasRead) return 'READ ONLY';
  return 'NO ACCESS';
}

export function countGrantedPermissions(perms?: Record<string, string>): { general: number; reports: number; total: number } {
  if (!perms) return { general: 0, reports: 0, total: 0 };
  let general = 0;
  let reports = 0;
  for (const [k, v] of Object.entries(perms)) {
    if (!v || !v.trim() || k.startsWith('_')) continue;
    if (k.startsWith('gen:')) general++;
    else if (k.startsWith('rpt:')) reports++;
  }
  return { general, reports, total: general + reports };
}

export function buildRolePermissionPreset(
  preset: 'admin' | 'manager' | 'staff' | 'operator' | 'qc' | 'viewer' | 'clear'
): Record<string, string> {
  if (preset === 'clear') return summarizeModulePermissions({});
  const map: Record<string, string> = {};
  for (const mod of GENERAL_PERMISSION_MODULES) {
    for (const page of mod.pages) {
      if (preset === 'admin') {
        map[page.key] = page.hasApprove ? 'RWMDA' : 'RWMD';
      } else if (preset === 'manager') {
        if (mod.id === 'user_master') {
          map[page.key] = page.key.endsWith('user_permission') ? 'R' : 'RWM';
        } else {
          map[page.key] = page.hasApprove ? 'RWMDA' : 'RWM';
        }
      } else if (preset === 'staff') {
        if (['account_master', 'item_master', 'purchase', 'store', 'sales'].includes(mod.id)) {
          map[page.key] = 'RWM';
        } else if (['configuration', 'production', 'quality'].includes(mod.id)) {
          map[page.key] = 'R';
        }
      } else if (preset === 'operator') {
        if (['production', 'maintenance'].includes(mod.id)) {
          map[page.key] = 'RW';
        } else if (['item_master', 'store'].includes(mod.id)) {
          map[page.key] = 'R';
        }
      } else if (preset === 'qc') {
        if (mod.id === 'quality') {
          map[page.key] = 'RWMD';
        } else if (['item_master', 'production', 'store'].includes(mod.id)) {
          map[page.key] = 'R';
        }
      } else if (preset === 'viewer') {
        map[page.key] = 'R';
      }
    }
  }
  for (const rMod of REPORT_PERMISSION_MODULES) {
    for (const rpt of rMod.reports) {
      if (preset === 'admin' || preset === 'manager' || preset === 'viewer') {
        map[rpt.key] = 'R';
      } else if (preset === 'qc' && ['quality', 'production', 'store'].includes(rMod.id)) {
        map[rpt.key] = 'R';
      } else if (preset === 'operator' && ['production', 'maintenance'].includes(rMod.id)) {
        map[rpt.key] = 'R';
      } else if (preset === 'staff' && ['purchase', 'store', 'sales', 'npd'].includes(rMod.id)) {
        map[rpt.key] = 'R';
      }
    }
  }
  return summarizeModulePermissions(map);
}

const DESTINATION_MODULE_PREFIX: Partial<Record<ErpDestination, { prefix: string; legacyKey?: string }>> = {
  CONFIGURATION: { prefix: 'gen:configuration:', legacyKey: 'Configuration' },
  ACCOUNT_MASTER: { prefix: 'gen:account_master:', legacyKey: 'Account Master' },
  ITEM_MASTER: { prefix: 'gen:item_master:', legacyKey: 'Item Master' },
  USER_MASTER: { prefix: 'gen:user_master:', legacyKey: 'User Master' },
  PURCHASE: { prefix: 'gen:purchase:', legacyKey: 'Purchase' },
  STORE: { prefix: 'gen:store:', legacyKey: 'Store' },
  PRODUCTION: { prefix: 'gen:production:', legacyKey: 'Production' },
  OUTSOURCE: { prefix: 'gen:production:', legacyKey: 'Production' },
  QUALITY_NDT: { prefix: 'gen:quality:', legacyKey: 'Quality & NDT' },
  MAINTENANCE: { prefix: 'gen:maintenance:', legacyKey: 'Maintenance' },
  SALES: { prefix: 'gen:sales:', legacyKey: 'Packing & Dispatch' },
  ACCOUNTS_BILLING: { prefix: 'gen:account_master:', legacyKey: 'Account Master' },
  NPD: { prefix: 'gen:npd:', legacyKey: 'NPD' },
  PACKING_DISPATCH: { prefix: 'gen:sales:', legacyKey: 'Packing & Dispatch' },
  REPORTS: { prefix: 'rpt:' },
  COMPLETED_ARCHIVE: { prefix: 'rpt:' },
};

export function hasPermission(
  member: WorkspaceMember | null,
  isAdmin: boolean,
  permKey: string,
  action: PermissionAction = 'R'
): boolean {
  if (isAdmin) return true;
  if (!member || !member.active || member.role === 'pending') return false;
  if (member.role === 'viewer') return action === 'R';
  const perms = member.permissions || {};
  if (perms['_mode'] === 'NONE') return false;
  if (perms['_mode'] === 'READ_ONLY' && action !== 'R') return false;
  const hasAnyGranular = isGranularConfigured(perms);

  if (permKey in perms) {
    return parsePermFlags(perms[permKey]).has(action);
  }
  if (hasAnyGranular) {
    return false;
  }
  // Backward-compatible fallback for members who have not yet been assigned granular permissions
  if (action === 'R') return true;
  if (action === 'D' || action === 'A') return member.role === 'manager';
  return ['manager', 'staff', 'operator', 'qc'].includes(member.role);
}

export function canPerformModuleAction(
  member: WorkspaceMember | null,
  isAdmin: boolean,
  moduleSummaryKey: string,
  action: PermissionAction
): boolean {
  if (isAdmin) return true;
  if (!member || !member.active || member.role === 'pending') return false;
  if (member.role === 'viewer') return action === 'R';
  const perms = member.permissions || {};
  if (perms['_mode'] === 'NONE') return false;
  if (perms['_mode'] === 'READ_ONLY' && action !== 'R') return false;

  const targetLower = moduleSummaryKey.toLowerCase();
  const modDef = GENERAL_PERMISSION_MODULES.find(
    (m) =>
      m.legacySummaryKey?.toLowerCase() === targetLower ||
      m.label.toLowerCase() === targetLower ||
      m.id.toLowerCase() === targetLower
  );
  const resolvedKey =
    modDef?.legacySummaryKey ||
    (modDef?.id === 'maintenance' ? 'Maintenance' : modDef?.id === 'npd' ? 'NPD' : moduleSummaryKey);

  if (isGranularConfigured(perms)) {
    if (modDef && modDef.pages.some((p) => parsePermFlags(perms[p.key]).has(action))) {
      return true;
    }
    return parsePermFlags(perms[resolvedKey]).has(action);
  }
  if (resolvedKey in perms) {
    return parsePermFlags(perms[resolvedKey]).has(action);
  }
  if (action === 'R') return true;
  if (action === 'D' || action === 'A') return member.role === 'manager';
  return ['manager', 'staff', 'operator', 'qc'].includes(member.role);
}

export function hasAnyWriteAccess(member: WorkspaceMember | null, isAdmin: boolean): boolean {
  if (isAdmin) return true;
  if (!member || !member.active || member.role === 'pending' || member.role === 'viewer') return false;
  const perms = member.permissions || {};
  if (perms['_mode'] === 'NONE' || perms['_mode'] === 'READ_ONLY') return false;
  if (isGranularConfigured(perms)) {
    return Object.entries(perms).some(([k, v]) => {
      if (k.startsWith('_')) return false;
      const f = parsePermFlags(v);
      return f.has('W') || f.has('M') || f.has('D') || f.has('A');
    });
  }
  return ['manager', 'staff', 'operator', 'qc'].includes(member.role);
}

export function collectionToModuleKey(collectionName: string): string {
  switch (collectionName) {
    case 'company_info':
    case 'config_masters':
    case 'system_counters':
      return 'Configuration';
    case 'employees':
    case 'members':
      return 'User Master';
    case 'parties':
      return 'Account Master';
    case 'items':
      return 'Item Master';
    case 'purchase_orders':
      return 'Purchase';
    case 'store_transactions':
    case 'gate_and_audit_records':
      return 'Store';
    case 'prcs':
    case 'process_logs':
    case 'outsource_challans':
    case 'shift_attendance':
    case 'tooling_assets':
      return 'Production';
    case 'machine_downtime':
      return 'Maintenance';
    case 'qc_records':
    case 'qa_compliance_records':
    case 'valve_serials':
    case 'ibr_mtcs':
    case 'ibr_logs':
    case 'ibr_moves':
    case 'ibr_orders':
      return 'Quality & NDT';
    case 'sales_docs':
    case 'dispatches':
    case 'crm_and_service_records':
      return 'Packing & Dispatch';
    case 'finance_vouchers':
    case 'factory_expenses':
    case 'banking_compliance_records':
    case 'payroll_records':
      return 'Account Master';
    case 'bom_definitions':
      return 'Item Master';
    case 'capa_records':
      return 'Quality & NDT';
    case 'vendor_rates':
      return 'Purchase';
    default:
      return 'Configuration';
  }
}

export function canAccessDestination(
  member: WorkspaceMember | null,
  isAdmin: boolean,
  destination: ErpDestination
): boolean {
  if (isAdmin) return true;
  if (!member || !member.active || member.role === 'pending') return false;
  const mapping = DESTINATION_MODULE_PREFIX[destination];
  if (!mapping) return true;
  const perms = member.permissions || {};
  if (perms['_mode'] === 'NONE') return false;
  const granularKeys = Object.keys(perms).filter((k) => k.startsWith('gen:') || k.startsWith('rpt:'));
  if (!isGranularConfigured(perms)) {
    if (mapping.legacyKey && Object.keys(perms).length > 0) {
      return parsePermFlags(perms[mapping.legacyKey]).has('R');
    }
    return true;
  }
  return granularKeys.some((k) => k.startsWith(mapping.prefix) && parsePermFlags(perms[k]).has('R'));
}

// ===== BUG-FREE SHIFT TIME MATH (FIXES NEGATIVE PRODUCTION TIME LIKE -7:00) =====

export interface ShiftMetrics {
  shiftMinutes: number;
  lunchMinutes: number;
  productionMinutes: number;
  shiftHourText: string;
  lunchTimeText: string;
  productionTimeText: string;
  isValid: boolean;
  error?: string;
}

export function parseTimeToMinutes(hhmm: string): number | null {
  const m = hhmm.trim().match(/^(\d{1,2}):(\d{2})$/);
  if (!m) return null;
  const h = parseInt(m[1], 10);
  const min = parseInt(m[2], 10);
  if (h < 0 || h > 23 || min < 0 || min > 59) return null;
  return h * 60 + min;
}

export function formatMinutesHHMM(totalMinutes: number): string {
  const safe = Math.max(0, Math.round(totalMinutes));
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

export function computeShiftMetrics(
  startTime: string,
  endTime: string,
  lunchStart: string,
  lunchEnd: string
): ShiftMetrics {
  const s = parseTimeToMinutes(startTime);
  const e = parseTimeToMinutes(endTime);
  const ls = parseTimeToMinutes(lunchStart);
  const le = parseTimeToMinutes(lunchEnd);

  if (s === null || e === null) {
    return {
      shiftMinutes: 0,
      lunchMinutes: 0,
      productionMinutes: 0,
      shiftHourText: '00:00',
      lunchTimeText: '00:00',
      productionTimeText: '00:00',
      isValid: false,
      error: 'Enter valid 24-hour Shift Start and End times (HH:mm).',
    };
  }

  let shiftMinutes = (e - s + 1440) % 1440;
  if (shiftMinutes === 0) shiftMinutes = 1440;

  let lunchMinutes = 0;
  if (ls !== null && le !== null && ls !== le) {
    lunchMinutes = (le - ls + 1440) % 1440;
  }

  if (lunchMinutes >= shiftMinutes) {
    return {
      shiftMinutes,
      lunchMinutes,
      productionMinutes: 0,
      shiftHourText: formatMinutesHHMM(shiftMinutes),
      lunchTimeText: formatMinutesHHMM(lunchMinutes),
      productionTimeText: '00:00',
      isValid: false,
      error: 'Lunch duration must be shorter than total shift duration.',
    };
  }

  const productionMinutes = shiftMinutes - lunchMinutes;
  return {
    shiftMinutes,
    lunchMinutes,
    productionMinutes,
    shiftHourText: formatMinutesHHMM(shiftMinutes),
    lunchTimeText: formatMinutesHHMM(lunchMinutes),
    productionTimeText: formatMinutesHHMM(productionMinutes),
    isValid: true,
  };
}

// ===== AUTHENTIC GVPL USER MASTER DEFAULTS =====

type SeedConfigPayload = Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy' | 'createdAtMillis' | 'updatedAtMillis'>;

function baseCfg(partial: Partial<SeedConfigPayload> & { masterType: string; name: string }): SeedConfigPayload {
  return {
    masterType: partial.masterType,
    code: partial.code || '',
    name: partial.name,
    subtitle: partial.subtitle || '',
    category: partial.category || '',
    status: partial.status || 'ACTIVE',
    numericA: partial.numericA ?? 0,
    numericB: partial.numericB ?? 0,
    numericC: partial.numericC ?? 0,
    flagA: partial.flagA ?? false,
    flagB: partial.flagB ?? false,
    colorCode: partial.colorCode || '',
    refCode: partial.refCode || '',
    details: partial.details || '',
    entryType: partial.entryType || '',
    calcType: partial.calcType || '',
    calcOn: partial.calcOn || '',
    amountEffect: partial.amountEffect || '',
    position: partial.position || '',
    ledgerName: partial.ledgerName || '',
    parentGroup: partial.parentGroup || '',
    nature: partial.nature || '',
    effectIn: partial.effectIn || '',
    taxNames: partial.taxNames || '',
    expenseNames: partial.expenseNames || '',
    symbol: partial.symbol || '',
  };
}

export function authenticUserMasterDefaults(): SeedConfigPayload[] {
  const categories: SeedConfigPayload[] = [
    baseCfg({ masterType: 'USER_CATEGORY', code: 'CAT-OFFICE', name: 'Office Staff', flagA: false, details: 'Overtime: No' }),
    baseCfg({ masterType: 'USER_CATEGORY', code: 'CAT-WORKER', name: 'Worker', flagA: true, details: 'Overtime: Yes' }),
    baseCfg({ masterType: 'USER_CATEGORY', code: 'CAT-QC', name: 'Quality Inspector', flagA: true, details: 'Overtime: Yes' }),
  ];

  const departments: SeedConfigPayload[] = [
    { code: 'DEPT-ADM', name: 'Administration', details: 'Management & ERP Governance' },
    { code: 'DEPT-PRD', name: 'Production', details: 'CNC, VMC & Valve Machining Floor' },
    { code: 'DEPT-QC', name: 'Quality Control', details: 'Inward QC, NDT, Hydro Testing & Lab' },
    { code: 'DEPT-STR', name: 'Store', details: 'Raw Material, Tooling & Inventory' },
    { code: 'DEPT-PUR', name: 'Purchase', details: 'Procurement, RFQ & Vendor Coordination' },
    { code: 'DEPT-SLS', name: 'Sales', details: 'Customer Enquiries, Quotations & Orders' },
    { code: 'DEPT-MNT', name: 'Maintenance', details: 'Preventive & Breakdown Maintenance' },
    { code: 'DEPT-DSP', name: 'Dispatch', details: 'Packing, Logistics & Delivery Challans' },
  ].map((d) => baseCfg({ masterType: 'DEPARTMENT', code: d.code, name: d.name, details: d.details }));

  // Exact 17 authentic designations from GVPL ERP screenshots
  const designations: SeedConfigPayload[] = [
    'Managing Director',
    'Sales Executive',
    'Purchase Executive',
    'Jr. QC Engineer',
    'QA-QC/QMS Incharge',
    'Production Supervisor',
    'QA/NPD Engineer',
    'Dispatch Executive',
    'Store Executive',
    'QC Manager',
    'Operational Director',
    'Sr. QC Engineer',
    'Lab Engineer',
    'Lab Incharge',
    'Operator',
    'Helper',
    'Setter',
  ].map((name, idx) =>
    baseCfg({
      masterType: 'DESIGNATION',
      code: `DES-${String(idx + 1).padStart(2, '0')}`,
      name,
      details: '',
    })
  );

  const day = computeShiftMetrics('08:00', '20:00', '13:00', '14:00');
  const night = computeShiftMetrics('20:00', '08:00', '01:00', '02:00');

  const shifts: SeedConfigPayload[] = [
    baseCfg({
      masterType: 'SHIFT',
      code: 'SHIFT-DAY',
      name: 'Day Shift',
      entryType: '08:00',
      calcType: '20:00',
      calcOn: '13:00',
      amountEffect: '14:00',
      refCode: day.productionTimeText,
      ledgerName: day.lunchTimeText,
      subtitle: day.shiftHourText,
      numericA: day.shiftMinutes,
      numericB: day.lunchMinutes,
      numericC: day.productionMinutes,
      details: '08:00 to 20:00 (Lunch 13:00-14:00)',
    }),
    baseCfg({
      masterType: 'SHIFT',
      code: 'SHIFT-NIGHT',
      name: 'Night Shift',
      entryType: '20:00',
      calcType: '08:00',
      calcOn: '01:00',
      amountEffect: '02:00',
      refCode: night.productionTimeText,
      ledgerName: night.lunchTimeText,
      subtitle: night.shiftHourText,
      numericA: night.shiftMinutes,
      numericB: night.lunchMinutes,
      numericC: night.productionMinutes,
      details: '20:00 to 08:00 (Lunch 01:00-02:00)',
    }),
  ];

  return [...categories, ...departments, ...designations, ...shifts];
}
