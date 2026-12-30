export const ERP_CONSTANTS = {
  WORKSPACE_ID: 'gvpl-main',
  BOOTSTRAPPED_ADMIN_EMAIL: 'boomku3@gmail.com',
  DEFAULT_DATABASE_ID: 'ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491',
  DEFAULT_PROJECT_ID: 'gen-lang-client-0238064153',
  FINANCIAL_YEARS: ['26-27', '25-26'] as const,
  PROCESS_STAGES: [
    'RM / Forging / Casting Inward',
    'Cutting',
    'Forging',
    'Shot Blasting',
    'Heat Treatment',
    'Electro Polishing',
    'Phosphating',
    'Ruff Machining',
    'Finish Machining',
    'Drilling',
    'VMC Machining',
    'Welding',
    'Radiography',
    'MPI',
    'UT',
    'DP',
    'PMI',
    'Line Inspection',
    'Final Inspection',
    'Assembly',
    'Testing',
  ],
  PERMISSION_MODULES: [
    'Configuration',
    'Account Master',
    'Item Master',
    'User Master',
    'Purchase',
    'Store',
    'Production',
    'Quality & NDT',
    'Maintenance',
    'NPD',
    'Packing & Dispatch',
  ],
  AI_MODELS: [
    'gemini-4-hydrogen',
    'gemini-3.5-flash-lite',
    'gemini-3.8-flash',
    'gemini-4-argon',
  ] as const,
} as const;

export const FIRESTORE_COLLECTIONS = {
  COMPANY_INFO: 'company_info',
  COMPANY_PRIMARY_DOC_ID: 'main',
  CONFIG_MASTERS: 'config_masters',
  MEMBERS: 'members',
  EMPLOYEES: 'employees',
  PARTIES: 'parties',
  ITEMS: 'items',
  PURCHASE_ORDERS: 'purchase_orders',
  STORE_TRANSACTIONS: 'store_transactions',
  PRCS: 'prcs',
  PROCESS_LOGS: 'process_logs',
  OUTSOURCE_CHALLANS: 'outsource_challans',
  QC_RECORDS: 'qc_records',
  SALES_DOCS: 'sales_docs',
  DISPATCHES: 'dispatches',
  SHIFT_ATTENDANCE: 'shift_attendance',
  MACHINE_DOWNTIME: 'machine_downtime',
  AUDIT_LOGS: 'audit_logs',
  TEAM_MESSAGES: 'team_messages',
  AI_CONFIG: 'ai_config',
  AI_LEARNING_MEMORY: 'ai_learning_memory',
  STORAGE_CONFIG: 'storage_config',
  FINANCE_VOUCHERS: 'finance_vouchers',
  VALVE_SERIALS: 'valve_serials',
  BOM_DEFINITIONS: 'bom_definitions',
  CAPA_RECORDS: 'capa_records',
  VENDOR_RATES: 'vendor_rates',
  FACTORY_EXPENSES: 'factory_expenses',
  PAYROLL_RECORDS: 'payroll_records',
  GATE_AND_AUDIT_RECORDS: 'gate_and_audit_records',
  TOOLING_ASSETS: 'tooling_assets',
  QA_COMPLIANCE_RECORDS: 'qa_compliance_records',
  CRM_AND_SERVICE_RECORDS: 'crm_and_service_records',
  BANKING_COMPLIANCE_RECORDS: 'banking_compliance_records',
  IBR_MTCS: 'ibr_mtcs',
  IBR_LOGS: 'ibr_logs',
  IBR_MOVES: 'ibr_moves',
  IBR_ORDERS: 'ibr_orders',
  PRESENCE_SESSIONS: 'presence_sessions',
  SYSTEM_COUNTERS: 'system_counters',
} as const;

export type ErpDestination =
  | 'DASHBOARD'
  | 'TEAM_CHAT'
  | 'ALERTS_CENTER'
  | 'AI_ASSISTANT'
  | 'AI_SETTINGS'
  | 'CONFIGURATION'
  | 'ACCOUNT_MASTER'
  | 'ITEM_MASTER'
  | 'USER_MASTER'
  | 'PURCHASE'
  | 'STORE'
  | 'PRODUCTION'
  | 'OUTSOURCE'
  | 'QUALITY_NDT'
  | 'MAINTENANCE'
  | 'SALES'
  | 'ACCOUNTS_BILLING'
  | 'NPD'
  | 'PACKING_DISPATCH'
  | 'REPORTS'
  | 'COMPLETED_ARCHIVE'
  | 'OPERATIONS_LOG'
  | 'ENGINEERING_TOOLS'
  | 'APP_SETTINGS';

export type ThemeMode = 'LIGHT' | 'DARK' | 'SYSTEM';
export type AccentPalette = 'ROYAL_BLUE' | 'STEEL_TEAL' | 'FORGE_INDIGO' | 'AMBER_FORGE';
export type SalesSection = 'ENQUIRY' | 'QUOTATION' | 'ORDER' | 'PACKING' | 'CHALLAN' | 'MONITOR' | 'CRM_FOLLOWUP' | 'WARRANTY_SERVICE';
export type PackingDispatchSection = 'QUEUE' | 'PACKING' | 'CHALLAN' | 'READINESS';

export interface NavItemDef {
  id: ErpDestination;
  title: string;
  group: string;
}

export type ItemMasterSection =
  | 'ITEM_CATEGORY'
  | 'FINISH_GOODS'
  | 'PRODUCT_GROUP'
  | 'RAW_MATERIAL'
  | 'CONSUMABLE'
  | 'SEMI_FINISH'
  | 'PACKING_MATERIAL'
  | 'MACHINE'
  | 'GAUGE'
  | 'MATERIAL_GRADE'
  | 'SCRAP_GROUP'
  | 'VALVE_BOM';

export interface ItemMasterSectionDef {
  id: ItemMasterSection;
  label: string;
  shortLabel: string;
  source: 'ITEMS' | 'CONFIG';
}

export const ITEM_MASTER_SECTIONS: ItemMasterSectionDef[] = [
  { id: 'ITEM_CATEGORY', label: 'Item Category', shortLabel: 'Item Category', source: 'CONFIG' },
  { id: 'FINISH_GOODS', label: 'Products', shortLabel: 'Finish Goods', source: 'ITEMS' },
  { id: 'VALVE_BOM', label: 'Valve BOM & Drawings', shortLabel: 'Valve BOM', source: 'ITEMS' },
  { id: 'PRODUCT_GROUP', label: 'Product Group', shortLabel: 'Product Group', source: 'ITEMS' },
  { id: 'RAW_MATERIAL', label: 'Raw Material', shortLabel: 'Raw Material', source: 'ITEMS' },
  { id: 'CONSUMABLE', label: 'Consumable', shortLabel: 'Consumable', source: 'ITEMS' },
  { id: 'SEMI_FINISH', label: 'Semi Finish', shortLabel: 'Semi Finish', source: 'ITEMS' },
  { id: 'PACKING_MATERIAL', label: 'Packing Material', shortLabel: 'Packing Material', source: 'ITEMS' },
  { id: 'MACHINE', label: 'Machine Master', shortLabel: 'Machineries', source: 'CONFIG' },
  { id: 'GAUGE', label: 'Gauge & Instruments', shortLabel: 'Gauges & Instruments', source: 'CONFIG' },
  { id: 'MATERIAL_GRADE', label: 'Material Grade', shortLabel: 'Material Grade', source: 'CONFIG' },
  { id: 'SCRAP_GROUP', label: 'Scrap Group', shortLabel: 'Scrap Group', source: 'CONFIG' },
];

export type UserMasterSection =
  | 'USER_MASTER'
  | 'USER_PERMISSION'
  | 'USER_CATEGORY'
  | 'DEPARTMENT'
  | 'DESIGNATION'
  | 'SHIFT';

export interface UserMasterSectionDef {
  id: UserMasterSection;
  label: string;
  shortLabel: string;
}

export const USER_MASTER_SECTIONS: UserMasterSectionDef[] = [
  { id: 'USER_MASTER', label: 'User Master', shortLabel: 'User Master' },
  { id: 'USER_PERMISSION', label: 'User Permission', shortLabel: 'User Permission' },
  { id: 'USER_CATEGORY', label: 'User Category', shortLabel: 'User Category' },
  { id: 'DEPARTMENT', label: 'Departments', shortLabel: 'Departments' },
  { id: 'DESIGNATION', label: 'Designations', shortLabel: 'Designations' },
  { id: 'SHIFT', label: 'Shift', shortLabel: 'Shift' },
];

export type PurchaseSection = 'PURCHASE_INDENT' | 'PURCHASE_RFQ' | 'PURCHASE_ORDER' | 'VENDOR_SCORECARD';

export interface PurchaseSectionDef {
  id: PurchaseSection;
  label: string;
  shortLabel: string;
}

export const PURCHASE_SECTIONS: PurchaseSectionDef[] = [
  { id: 'PURCHASE_INDENT', label: 'Purchase Indent', shortLabel: 'Purchase Indent' },
  { id: 'PURCHASE_RFQ', label: 'Purchase RFQ', shortLabel: 'Purchase Desk (RFQ)' },
  { id: 'PURCHASE_ORDER', label: 'Purchase Order', shortLabel: 'Purchase Order' },
  { id: 'VENDOR_SCORECARD', label: 'AVL & Vendor Scorecard', shortLabel: 'Vendor AVL' },
];

export type StoreSection =
  | 'STORE_LOCATION'
  | 'STOCK_REGISTER'
  | 'GRN'
  | 'RM_ISSUE'
  | 'TOOL_ISSUE'
  | 'INSPECTION'
  | 'PURCHASE_REQUEST'
  | 'STOCK_VERIFICATION'
  | 'MANUAL_REJECTION'
  | 'OPENING_STOCK'
  | 'OUT_CHALLAN'
  | 'CLIENT_FORGING'
  | 'GATE_CONTROL'
  | 'PHYSICAL_AUDIT'
  | 'SCRAP_REGISTER'
  | 'WAREHOUSE_LEDGER';

export interface StoreSectionDef {
  id: StoreSection;
  label: string;
  shortLabel: string;
}

export const STORE_SECTIONS: StoreSectionDef[] = [
  { id: 'STORE_LOCATION', label: 'Store Location', shortLabel: 'Store Location' },
  { id: 'STOCK_REGISTER', label: 'Stock Register', shortLabel: 'Stock Register' },
  { id: 'GRN', label: 'GRN', shortLabel: 'GRN' },
  { id: 'RM_ISSUE', label: 'RM/SF Issue', shortLabel: 'RM/SF Issue' },
  { id: 'TOOL_ISSUE', label: 'Tool Issue', shortLabel: 'Tool Issue' },
  { id: 'INSPECTION', label: 'Inspection', shortLabel: 'Inspection' },
  { id: 'PURCHASE_REQUEST', label: 'Purchase Request', shortLabel: 'Purchase Request' },
  { id: 'STOCK_VERIFICATION', label: 'Stock Verification', shortLabel: 'Stock Verification' },
  { id: 'MANUAL_REJECTION', label: 'Manual Rejection', shortLabel: 'Manual Rejection' },
  { id: 'OPENING_STOCK', label: 'Opening Stock', shortLabel: 'Opening Stock' },
  { id: 'OUT_CHALLAN', label: 'Out Challan', shortLabel: 'Out Challan' },
  { id: 'CLIENT_FORGING', label: 'Client Forging Ledger', shortLabel: 'Client Forging' },
  { id: 'GATE_CONTROL', label: 'Security Gate & RGP/NRGP', shortLabel: 'Gate & RGP' },
  { id: 'PHYSICAL_AUDIT', label: 'Physical Stock Audit', shortLabel: 'Stock Audit' },
  { id: 'SCRAP_REGISTER', label: 'Scrap & Turnings Register', shortLabel: 'Scrap Register' },
];

export type ProductionSection =
  | 'ORDER_DEMAND'
  | 'MRP'
  | 'SOP_DESK'
  | 'PRODUCTION_LOG'
  | 'PRODUCTION_LOG_QR'
  | 'OUTSOURCE'
  | 'PROCESS_MASTER'
  | 'REASON_MASTER'
  | 'TOOLING_DIES'
  | 'PROD_SCHEDULE';

export interface ProductionSectionDef {
  id: ProductionSection;
  label: string;
  shortLabel: string;
}

export const PRODUCTION_SECTIONS: ProductionSectionDef[] = [
  { id: 'ORDER_DEMAND', label: 'Order Demand', shortLabel: 'Order Demand' },
  { id: 'MRP', label: 'MRP', shortLabel: 'MRP' },
  { id: 'SOP_DESK', label: 'SOP Desk', shortLabel: 'SOP Desk' },
  { id: 'PRODUCTION_LOG', label: 'Production Log', shortLabel: 'Production Log' },
  { id: 'PRODUCTION_LOG_QR', label: 'Production Log (QR)', shortLabel: 'Production Log(QR)' },
  { id: 'OUTSOURCE', label: 'Outsource', shortLabel: 'Outsource' },
  { id: 'PROCESS_MASTER', label: 'Process', shortLabel: 'Process' },
  { id: 'REASON_MASTER', label: 'Reason Master', shortLabel: 'Reason Master' },
  { id: 'TOOLING_DIES', label: 'Patterns, Dies & Tool Room', shortLabel: 'Patterns & Dies' },
  { id: 'PROD_SCHEDULE', label: 'Production Planning Schedule', shortLabel: 'Schedule' },
];

export const NAV_ITEMS: NavItemDef[] = [
  { id: 'DASHBOARD', title: 'Dashboard', group: 'Core' },
  { id: 'TEAM_CHAT', title: 'Team Chat', group: 'Core' },
  { id: 'ALERTS_CENTER', title: 'Smart Alerts', group: 'Core' },
  { id: 'AI_ASSISTANT', title: 'AI ERP Agent & Auto-Fix', group: 'Core' },
  { id: 'CONFIGURATION', title: 'Configuration', group: 'Masters' },
  { id: 'ACCOUNT_MASTER', title: 'Account Master', group: 'Masters' },
  { id: 'ITEM_MASTER', title: 'Item Master', group: 'Masters' },
  { id: 'USER_MASTER', title: 'User Master', group: 'Masters' },
  { id: 'PURCHASE', title: 'Purchase', group: 'Supply Chain' },
  { id: 'STORE', title: 'Store & Inventory', group: 'Supply Chain' },
  { id: 'PRODUCTION', title: 'Production (PRC)', group: 'Manufacturing' },
  { id: 'OUTSOURCE', title: 'Outsource Challans', group: 'Manufacturing' },
  { id: 'QUALITY_NDT', title: 'Quality, NDT & Testing', group: 'Quality' },
  { id: 'MAINTENANCE', title: 'Maintenance', group: 'Maintenance' },
  { id: 'SALES', title: 'Sales', group: 'Commercial' },
  { id: 'ACCOUNTS_BILLING', title: 'Accounts & GST Billing', group: 'Commercial' },
  { id: 'NPD', title: 'NPD (Sales Enquiry)', group: 'Commercial' },
  { id: 'PACKING_DISPATCH', title: 'Packing & Dispatch', group: 'Logistics' },
  { id: 'REPORTS', title: 'Report Hub (30)', group: 'Reports' },
  { id: 'COMPLETED_ARCHIVE', title: '360 Completed Archive', group: 'Reports' },
  { id: 'OPERATIONS_LOG', title: 'Shift, Downtime & Audit', group: 'Operations' },
  { id: 'ENGINEERING_TOOLS', title: 'Valve Engineering Tools', group: 'Tools' },
  { id: 'AI_SETTINGS', title: 'AI Settings & Keys', group: 'System' },
  { id: 'APP_SETTINGS', title: 'App Settings & Updates', group: 'System' },
];

export interface WorkspaceMeta {
  id: string;
  name: string;
  companyCode: string;
  financialYear: string;
  ownerUid: string;
  memberUids: string[];
  seeded: boolean;
}

export interface WorkspaceMember {
  id: string;
  uid: string;
  empCode: string;
  displayName: string;
  email: string;
  role: 'admin' | 'manager' | 'staff' | 'operator' | 'qc' | 'viewer' | 'pending';
  department: string;
  designation: string;
  active: boolean;
  online: boolean;
  lastSeenText: string;
  permissions: Record<string, string>;
  memberUids: string[];
}

export interface CompanyInfo {
  id: string;
  companyName: string;
  slogan: string;
  contactPerson: string;
  email: string;
  phone: string;
  country: string;
  state: string;
  city: string;
  pincode: string;
  address: string;
  deliveryCountry: string;
  deliveryState: string;
  deliveryCity: string;
  deliveryPincode: string;
  deliveryAddress: string;
  udyamRegNo: string;
  cinNo: string;
  msmeRegNo: string;
  iecNo: string;
  gstin: string;
  panNo: string;
  bankName: string;
  bankBranch: string;
  accountName: string;
  accountNo: string;
  ifscCode: string;
  swiftCode: string;
  financialYear: string;
  authorizedSignatoryName?: string;
  authorizedSignatoryTitle?: string;
  signatureImageDataUrl?: string;
  stampImageDataUrl?: string;
  useBuiltInDigitalSeal?: boolean;
  exportLutNo?: string;
  defaultPortOfLoading?: string;
  driveRelayUrl?: string;
  driveRelaySecret?: string;
  driveRelayOwnerEmail?: string;
  memberUids: string[];
  createdBy: string;
}

export interface ConfigMasterRecord {
  id: string;
  masterType: string;
  code: string;
  name: string;
  subtitle: string;
  category: string;
  status: string;
  numericA: number;
  numericB: number;
  numericC: number;
  flagA: boolean;
  flagB: boolean;
  colorCode: string;
  refCode: string;
  details: string;
  entryType: string;
  calcType: string;
  calcOn: string;
  amountEffect: string;
  position: string;
  ledgerName: string;
  parentGroup: string;
  nature: string;
  effectIn: string;
  taxNames: string;
  expenseNames: string;
  symbol: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface EmployeeRecord {
  id: string;
  empCode: string;
  name: string;
  category: string;
  department: string;
  designation: string;
  shift: string;
  phone: string;
  emergencyContact: string;
  email: string;
  joiningDate: string;
  gender: string;
  address: string;
  active: boolean;
  linkedUid: string;
  role: string;
  permissions: Record<string, string>;
  memberUids: string[];
  createdBy: string;
}

export interface PartyRecord {
  id: string;
  partyType: 'CUSTOMER' | 'LEAD' | 'SUPPLIER' | 'VENDOR' | 'BOTH';
  partyCode: string;
  companyName: string;
  salesExecutive: string;
  contactPerson: string;
  designation: string;
  mobile: string;
  whatsapp: string;
  email: string;
  gstin: string;
  pan: string;
  creditDays: number;
  registrationType: string;
  currency: string;
  distanceKm: number;
  country: string;
  state: string;
  city: string;
  pincode: string;
  address: string;
  extraContacts: string;
  gstDetails: string;
  vendorProcesses: string;
  ledgerGroup?: string;
  tdsApplicable?: boolean;
  tdsPercent?: number;
  tcsApplicable?: boolean;
  tcsPercent?: number;
  active: boolean;
  memberUids: string[];
  createdBy: string;
}

export interface ItemRecord {
  id: string;
  itemType: 'FINISH_GOODS' | 'RAW_MATERIAL' | 'SEMI_FINISH' | 'CONSUMABLE' | 'PACKING_MATERIAL' | 'PRODUCT_GROUP';
  itemCode: string;
  itemName: string;
  category: string;
  groupName: string;
  materialGrade: string;
  uom: string;
  hsnCode: string;
  gstPercent: number;
  price: number;
  weightKg: number;
  minStockQty: number;
  stockQty: number;
  wipQty: number;
  demandQty: number;
  poQty: number;
  pendingQcQty: number;
  netShortage?: number;
  mfgStatus: string;
  makeBrand: string;
  packingType: string;
  customerName?: string;
  enquiryStatus?: 'EXISTING' | 'NEW_ENQUIRY';
  imageThumb?: string;
  bomSummary: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface PurchaseDocRecord {
  id: string;
  docType: 'INDENT' | 'RFQ' | 'PO';
  docNo: string;
  docDate: string;
  deliveryDate: string;
  partyName: string;
  gstin: string;
  refNo: string;
  refDate?: string;
  indentRefNo?: string;
  deliveryAddress?: string;
  deliveryPincode?: string;
  itemName: string;
  uom: string;
  orderQty: number;
  receiveQty: number;
  pendingQty: number;
  rate: number;
  discount: number;
  cgstPercent: number;
  sgstPercent: number;
  igstPercent: number;
  tcsPercent?: number;
  tcsAmount: number;
  tdsPercent?: number;
  tdsAmount: number;
  roundOff: number;
  subTotal: number;
  netAmount: number;
  leadTimeDays: number;
  moq: number;
  quotNo?: string;
  quotDate?: string;
  feasible?: string;
  quotRemark?: string;
  termsText?: string;
  status: 'PENDING' | 'QUOTATION_RECEIVED' | 'APPROVED' | 'COMPLETED' | 'SHORT_CLOSE' | 'REJECTED' | 'CLOSED';
  lineItemsText: string;
  remark: string;
  createdByName?: string;
  updatedByName?: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface StoreTxnRecord {
  id: string;
  txnType:
    | 'STORE_LOCATION'
    | 'GRN'
    | 'RM_ISSUE'
    | 'TOOL_ISSUE'
    | 'INSPECTION'
    | 'OUT_CHALLAN'
    | 'MANUAL_REJECTION'
    | 'OPENING_STOCK'
    | 'STOCK_VERIFICATION'
    | 'STOCK_ADJUSTMENT';
  docNo: string;
  txnDate: string;
  grnType?: string;
  partyName: string;
  poNo: string;
  prcNo: string;
  challanInvNo: string;
  challanInvDate?: string;
  itemName: string;
  itemCategory: string;
  uom?: string;
  location: string;
  rack: string;
  heatBatchNo: string;
  qty: number;
  returnQty?: number;
  acceptedQty?: number;
  rejectedQty?: number;
  missedQty?: number;
  scrapQty?: number;
  returnedDate?: string;
  stockBefore: number;
  price: number;
  returnable: boolean;
  finalStore: boolean;
  issuedTo: string;
  allocationTarget?: '' | 'SALES_ORDER' | 'GENERAL_STOCK';
  soNo?: string;
  soLineKey?: string;
  allocatedSerials?: string;
  lineItemsText?: string;
  status: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface PayrollRecord {
  id: string;
  recordType: 'PAYROLL_SLIP' | 'ADVANCE_UPAD' | 'LEAVE_ENTRY' | 'HOLIDAY';
  docNo: string;
  monthKey: string;
  recordDate: string;
  empCode: string;
  employeeName: string;
  department: string;
  presentDays: number;
  absentDays: number;
  leaveDays: number;
  otHours: number;
  basicSalary: number;
  otAmount: number;
  allowances: number;
  grossSalary: number;
  advanceAmount: number;
  advanceDeducted: number;
  pfAmount: number;
  esicAmount: number;
  ptAmount: number;
  otherDeductions: number;
  netPayable: number;
  paymentMode: string;
  paymentRef: string;
  leaveType: string;
  fromDate: string;
  toDate: string;
  status: 'GENERATED' | 'PAID' | 'APPROVED' | 'OPEN' | 'PENDING' | 'SETTLED' | 'DECLARED' | 'REJECTED' | 'CLOSED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface GateAndAuditRecord {
  id: string;
  recordType: 'GATE_INWARD' | 'GATE_OUTWARD' | 'VISITOR' | 'RGP' | 'NRGP' | 'STOCK_AUDIT' | 'SCRAP_REGISTER';
  docNo: string;
  entryDate: string;
  entryTime: string;
  partyName: string;
  vehicleNo: string;
  driverName: string;
  driverPhone: string;
  lrNo: string;
  refDocNo: string;
  itemName: string;
  alloyGrade: string;
  qty: number;
  uom: string;
  grossWeightKg: number;
  tareWeightKg: number;
  netWeightKg: number;
  ratePerUnit: number;
  totalValue: number;
  expectedReturnDate: string;
  actualReturnDate: string;
  systemQty: number;
  physicalQty: number;
  varianceQty: number;
  approvalStatus: 'NA' | 'PENDING' | 'APPROVED' | 'REJECTED';
  approvedBy: string;
  status: 'OPEN' | 'IN_PLANT' | 'OUT' | 'RETURNED' | 'CLOSED' | 'SOLD';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface ToolingAssetRecord {
  id: string;
  assetType: 'FOUNDRY_PATTERN' | 'FORGING_DIE' | 'FIXTURE_MOULD' | 'TOOL_CONSUMPTION';
  assetCode: string;
  assetName: string;
  valveSizeRating: string;
  alloyGrade: string;
  locationType: 'IN_PLANT' | 'VENDOR_FOUNDRY' | 'TOOL_ROOM' | 'UNDER_REPAIR';
  custodianVendor: string;
  currentShots: number;
  maxLifeShots: number;
  qty: number;
  uom: string;
  unitCost: number;
  machineName: string;
  operatorName: string;
  prcNo: string;
  lastMaintDate: string;
  nextMaintDate: string;
  status: 'ACTIVE' | 'MAINTENANCE_DUE' | 'RE_SINK_REQUIRED' | 'SCRAPPED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface QaComplianceRecord {
  id: string;
  recordType: 'CALIBRATION' | 'TPI_INSPECTION' | 'DOC_VAULT';
  docNo: string;
  title: string;
  category: string;
  gaugeCode: string;
  nablCertNo: string;
  agencyName: string;
  lastDate: string;
  dueDate: string;
  prcNo: string;
  soNo: string;
  customerName: string;
  valveSerialNo: string;
  qapStage: string;
  releaseNoteNo: string;
  drawingRev: string;
  docCategory: string;
  effectiveDate: string;
  ownerName: string;
  photoProofDataUrl?: string;
  status: 'VALID' | 'DUE_SOON' | 'OVERDUE' | 'SCHEDULED' | 'WITNESSED' | 'RELEASED' | 'HOLD' | 'ACTIVE' | 'OBSOLETE';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface CrmServiceRecord {
  id: string;
  recordType: 'CRM_FOLLOWUP' | 'WARRANTY_SERVICE';
  docNo: string;
  customerName: string;
  contactPerson: string;
  phone: string;
  quotationNo: string;
  soNo: string;
  valveSerialNo: string;
  productName: string;
  stage: string;
  expectedValue: number;
  followUpDate: string;
  lastContactDate: string;
  lostReason: string;
  warrantyStartDate: string;
  warrantyEndDate: string;
  serviceType: string;
  assignedTo: string;
  serviceCost: number;
  status: 'OPEN' | 'WON' | 'LOST' | 'ACTIVE' | 'EXPIRED' | 'CLOSED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface BankingComplianceRecord {
  id: string;
  recordType: 'PDC_CHEQUE' | 'BANK_RECON' | 'TDS_ENTRY';
  docNo: string;
  entryDate: string;
  chequeDate: string;
  chequeNo: string;
  bankName: string;
  partyName: string;
  partyPan: string;
  voucherRefNo: string;
  direction: 'INWARD' | 'OUTWARD' | 'TDS_DEDUCTED' | 'TCS_COLLECTED';
  tdsSection: string;
  taxableBase: number;
  ratePercent: number;
  amount: number;
  challanNo: string;
  clearedDate: string;
  status: 'PENDING' | 'DEPOSITED' | 'CLEARED' | 'BOUNCED' | 'RECONCILED' | 'FILED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}


export interface PrcRecord {
  id: string;
  prcNo: string;
  prcDate: string;
  targetDate: string;
  customerName: string;
  soNo: string;
  soDate?: string;
  custPoNo: string;
  productName: string;
  valveCategory: string;
  mfgRoute: string;
  prcType?: string;
  batchNo: string;
  heatNo: string;
  qty: number;
  completedQty: number;
  rejectedQty: number;
  currentStage: string;
  pendingQcQty: number;
  stageStockQty: number;
  status: 'PLANNING' | 'IN_PROGRESS' | 'ON_HOLD' | 'COMPLETED' | 'SHORT_CLOSED';
  revisionNo: string;
  instruction: string;
  remark?: string;
  orderValue: number;
  requiredMaterialsJson?: string;
  processRouteJson?: string;
  issuedQty?: number;
  allocationTarget?: '' | 'SALES_ORDER' | 'GENERAL_STOCK';
  soLineKey?: string;
  allocatedSerials?: string;
  memberUids: string[];
  createdBy: string;
}

export interface ProcessLogRecord {
  id: string;
  prcId: string;
  prcNo: string;
  productName: string;
  batchNo: string;
  stageName: string;
  processFrom: string;
  nextStage: string;
  actionType: string;
  logDate: string;
  acceptedQty: number;
  rejectedQty: number;
  pendingQty: number;
  operatorName: string;
  machineName: string;
  shiftName?: string;
  reasonCode?: string;
  reasonText?: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface OutsourceChallanRecord {
  id: string;
  challanNo: string;
  challanDate: string;
  deliveryDate: string;
  vendorName: string;
  prcNo: string;
  productName: string;
  processName: string;
  batchNo: string;
  hsnCode?: string;
  materialGrade?: string;
  descriptionOfGoods?: string;
  challanQty: number;
  okQty: number;
  rejQty: number;
  wpReturnQty: number;
  pendingQty: number;
  rate: number;
  approxRate?: number;
  materialWeight: number;
  materialPrice: number;
  preProcessCost: number;
  materialValue: number;
  nextProcess?: string;
  nextProcessQty?: number;
  netWeightBefore?: number;
  scrapWeight?: number;
  processLost?: number;
  netWeightAfter?: number;
  transportName: string;
  vehicleNo: string;
  status: 'PENDING' | 'COMPLETED';
  remark: string;
  allocationTarget?: '' | 'SALES_ORDER' | 'GENERAL_STOCK';
  soNo?: string;
  soLineKey?: string;
  allocatedSerials?: string;
  transferType?: '' | 'DIRECT' | 'V2V_TRANSFER';
  sourceChallanId?: string;
  sourceChallanNo?: string;
  fromVendorName?: string;
  nextChallanId?: string;
  nextChallanNo?: string;
  expectedReturnDate?: string;
  carriedMaterialValue?: number;
  memberUids: string[];
  createdBy: string;
}

export interface QcRecord {
  id: string;
  reportNo: string;
  inspectionDate: string;
  prcNo: string;
  batchNo: string;
  heatNo: string;
  productName: string;
  customerName: string;
  testCategory: string;
  testMethod: string;
  standardSpec: string;
  shellPressureBar: number;
  seatPressureBar: number;
  pneumaticPressureBar: number;
  holdTimeSec: number;
  inspectedQty: number;
  acceptedQty: number;
  rejectedQty: number;
  inspectorName: string;
  result: 'PASS' | 'FAIL' | 'PENDING' | 'HOLD';
  remarks: string;
  qcModule?: string;
  subStatus?: string;
  refDocNo?: string;
  partyName?: string;
  processName?: string;
  machineName?: string;
  operatorName?: string;
  inspectionTime?: string;
  samplingQty?: number;
  decision?: string;
  detailsJson?: string;
  reportImageThumb?: string;
  photoProofDataUrl?: string;
  photoCaption?: string;
  consequenceApplied?: boolean;
  allocatedSerials?: string;
  memberUids: string[];
  createdBy: string;
}

export interface DispatchRecord {
  id: string;
  dispatchNo: string;
  dispatchDate: string;
  targetDate: string;
  prcNo: string;
  customerName: string;
  soNo: string;
  invoiceNo: string;
  packingMaterial: string;
  boxCount: number;
  totalQty: number;
  netWeightKg: number;
  grossWeightKg: number;
  transportName: string;
  vehicleNo: string;
  lrNo: string;
  boxDetailsText: string;
  status: 'PACKING' | 'PACKED' | 'READY' | 'DISPATCHED' | 'COMPLETED' | 'DELAYED' | 'CANCELLED';
  remark: string;
  recordType?: 'PACKING' | 'DELIVERY_CHALLAN';
  productName?: string;
  qtyPerBox?: number;
  packingStandard?: string;
  customerGstin?: string;
  poNo?: string;
  poDate?: string;
  shipTo?: string;
  itemsJson?: string;
  batchDetailsJson?: string;
  photoProofDataUrl?: string;
  photoCaption?: string;
  allocatedSerials?: string;
  memberUids: string[];
  createdBy: string;
}

export interface SalesDocRecord {
  id: string;
  docType: 'ENQUIRY' | 'QUOTATION' | 'SALES_ORDER';
  docNo: string;
  docDate: string;
  revNo: string;
  customerName: string;
  customerGstin: string;
  currency: string;
  gstType: 'LOCAL' | 'INTERSTATE' | 'WITHOUT_GST';
  refNo: string;
  refDate: string;
  deliveryDate: string;
  sourceDocId: string;
  sourceDocNo: string;
  feasibleStatus: 'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE';
  status: 'PENDING' | 'APPROVED' | 'COMPLETED' | 'REGRETTED' | 'CANCELLED' | 'SHORT_CLOSED';
  itemsJson: string;
  subTotal: number;
  freightAmount: number;
  packingAmount: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  roundOffAmount: number;
  netAmount: number;
  termsAndConditions: string;
  approvedBy: string;
  approvedDate: string;
  createdByName: string;
  updatedByName: string;
  serialMode?: '' | 'AUTO' | 'CUSTOM' | 'NONE';
  serialSummary?: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface ShiftAttendanceRecord {
  id: string;
  attendanceDate: string;
  empCode: string;
  employeeName: string;
  department: string;
  shift: string;
  checkInTime: string;
  checkOutTime: string;
  overtimeHours: number;
  machineName: string;
  status: 'PRESENT' | 'LATE' | 'HALF_DAY' | 'ABSENT' | 'OVERTIME';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface MachineDowntimeRecord {
  id: string;
  logNo: string;
  logDate: string;
  machineName: string;
  department: string;
  category: 'MECHANICAL' | 'ELECTRICAL' | 'TOOLING' | 'POWER' | 'PREVENTIVE';
  startTime: string;
  endTime: string;
  downtimeMinutes: number;
  reportedBy: string;
  rootCause: string;
  actionTaken: string;
  status: 'OPEN' | 'IN_REPAIR' | 'RESOLVED';
  recordType?: 'BREAKDOWN' | 'PM_PLAN';
  prcNo?: string;
  idleReason?: string;
  activityName?: string;
  frequency?: string;
  lastMaintenanceDate?: string;
  dueDate?: string;
  scheduleDate?: string;
  workflowStage?: 'DUE' | 'PLANNED' | 'PLAN_REQUEST' | 'HANDOVER' | 'ACCEPTANCE' | 'COMPLETED' | '';
  assignedTo?: string;
  vendorName?: string;
  sparesJson?: string;
  spareCostTotal?: number;
  remark?: string;
  linkedGaugeCode?: string;
  memberUids: string[];
  createdBy: string;
}

export interface AuditLogRecord {
  id: string;
  logTime: string;
  actorEmail: string;
  actorName: string;
  module: string;
  action: 'CREATE' | 'UPDATE' | 'DELETE' | 'REVERSE' | 'APPROVE' | 'REJECT' | 'SCHEDULE' | 'TRANSFER' | 'RESTORE' | 'EXPORT' | 'SETTINGS' | 'CLEAR' | 'ADMIN_FORCE_DELETE' | 'ADMIN_OVERRIDE';
  docRef: string;
  summary: string;
  memberUids: string[];
  createdBy: string;
}

export interface TeamMessageRecord {
  id: string;
  senderUid: string;
  senderName: string;
  senderEmail: string;
  senderRole: string;
  recipientUid: string;
  recipientName: string;
  channel: 'GENERAL' | 'PRODUCTION' | 'QUALITY' | 'DISPATCH' | 'DIRECT';
  messageText: string;
  sentTimeText: string;
  priority: 'NORMAL' | 'URGENT';
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
}

export interface ErpSmartAlert {
  id: string;
  title: string;
  message: string;
  category: string;
  severity: 'CRITICAL' | 'WARNING' | 'INFO';
  targetDestination: ErpDestination;
  badgeCode: string;
  targetItemId?: string;
  targetPoId?: string;
  adminOnly?: boolean;
}

export interface LegacyFeatureFlags {
  legacyAllYearsUnfiltered: boolean;
  legacySubstringMrpMatch: boolean;
  legacyAdminDeleteBypass: boolean;
  legacyStaticAiMode: boolean;
}

export interface SharedAiConfig {
  id: string;
  sharedApiKey: string;
  defaultModel: string;
  workspaceKeyEnabled: boolean;
  aiAgentEnabled: boolean;
  legacyFeatureFlags: LegacyFeatureFlags;
  updatedByName?: string;
  memberUids: string[];
  createdBy: string;
}

export type AiKeyPreference = 'AUTO' | 'PERSONAL' | 'WORKSPACE';

export type AiLearningCategory =
  | 'SOP_RULE'
  | 'TERMINOLOGY'
  | 'REMARK_TEMPLATE'
  | 'WORKFLOW_SHORTCUT'
  | 'CORRECTION'
  | 'FEEDBACK_LOG';

export interface AiLearningRuleRecord {
  id: string;
  recordType: 'RULE' | 'FEEDBACK';
  category: AiLearningCategory;
  title: string;
  instruction: string;
  moduleScope?: string;
  languageHint?: string;
  enabled: boolean;
  helpfulCount: number;
  unhelpfulCount: number;
  createdByName?: string;
  updatedByName?: string;
  memberUids: string[];
  createdBy: string;
}

export interface ReturnJumpContext {
  fromLabel: string;
  destination: ErpDestination;
  itemSubSection?: ItemMasterSection;
  userSubSection?: UserMasterSection;
  purchaseSubSection?: PurchaseSection;
  storeSubSection?: StoreSection;
  productionSubSection?: ProductionSection;
}

export interface IndentPrefillDraft {
  itemType?: string;
  itemName?: string;
  qty?: number;
  uom?: string;
  remark?: string;
  sourceLabel?: string;
}

export interface SalesPrefillDraft {
  mode: 'QUOTATION' | 'SALES_ORDER';
  sourceEnquiry: SalesDocRecord;
}

export interface PrcPrefillDraft {
  customerName: string;
  productName: string;
  qty: number;
  soNo?: string;
  mfgRoute?: 'REGULAR' | 'NPD';
  remark?: string;
}

export interface LinkedRecordRef {
  module: string;
  collectionName: string;
  recordId: string;
  docRef: string;
  summary: string;
  targetDestination: ErpDestination;
  targetSubSection?: string;
}

export interface DiagnosticPatch {
  collectionName: string;
  docId: string;
  docRef: string;
  fields: Record<string, unknown>;
  previousFields: Record<string, unknown>;
}

export interface DiagnosticIssue {
  id: string;
  severity: 'CRITICAL' | 'WARNING' | 'INFO';
  category:
    | 'STOCK_LEDGER'
    | 'PURCHASE_SYNC'
    | 'PRC_MATH'
    | 'DOC_NUMBERING'
    | 'DUPLICATE_MASTER'
    | 'BROKEN_LINK'
    | 'LEGACY_SCHEMA'
    | 'SYNC_RECOVERY';
  title: string;
  description: string;
  beforeSummary: string;
  afterSummary: string;
  autoFixable: boolean;
  safeAutoApply?: boolean;
  source?: 'INTEGRITY_SCAN' | 'LEGACY_SCHEMA' | 'SYNC_RECOVERY';
  patches: DiagnosticPatch[];
}

export interface AutoFixUndoEntry {
  appliedAt: string;
  issueCount: number;
  summary: string;
  patches: DiagnosticPatch[];
}

export type SelfHealTrigger =
  | 'AUTO_SWEEP'
  | 'LEGACY_REPAIR'
  | 'SYNC_RECOVERY'
  | 'ERROR_BOUNDARY'
  | 'AI_DOST'
  | 'MANUAL';

export interface SelfHealActivityEntry {
  id: string;
  timestamp: string;
  trigger: SelfHealTrigger;
  fixedIssues: number;
  repairedLegacyDocs: number;
  retriedCollections: number;
  summary: string;
  canUndo: boolean;
  status: 'APPLIED' | 'NO_ISSUES' | 'PARTIAL' | 'SKIPPED';
}

export interface FinanceVoucherRecord {
  id: string;
  voucherType: 'SALES_INVOICE' | 'EXPORT_INVOICE' | 'PURCHASE_BILL' | 'RECEIPT' | 'PAYMENT' | 'CREDIT_NOTE' | 'DEBIT_NOTE';
  voucherNo: string;
  voucherDate: string;
  dueDate: string;
  partyName: string;
  partyGstin: string;
  partyType: string;
  gstType: 'CGST_SGST' | 'IGST' | 'EXEMPT';
  refDocNo: string;
  soOrPoNo: string;
  ewayBillNo: string;
  vehicleNo: string;
  transportName: string;
  itemsJson: string;
  subTotal: number;
  freightAmount: number;
  packingAmount: number;
  cgstAmount: number;
  sgstAmount: number;
  igstAmount: number;
  tcsAmount: number;
  tdsAmount: number;
  roundOffAmount: number;
  netAmount: number;
  paidAmount: number;
  balanceAmount: number;
  paymentMode: string;
  paymentRef: string;
  isExport?: boolean;
  currency?: string;
  exchangeRate?: number;
  incoterms?: string;
  portOfLoading?: string;
  portOfDischarge?: string;
  shippingBillNo?: string;
  lutOrIgstType?: string;
  packingCratesJson?: string;
  irnNo?: string;
  ackNo?: string;
  ackDate?: string;
  signedQrText?: string;
  status: 'UNPAID' | 'PARTIAL' | 'PAID' | 'CANCELLED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface ValveSerialRecord {
  id: string;
  serialNo: string;
  prcNo: string;
  soNo: string;
  customerName: string;
  productName: string;
  valveType: string;
  sizeRating: string;
  materialGrade: string;
  bodyHeatNo: string;
  bonnetHeatNo: string;
  trimHeatNo: string;
  chemicalSpec: string;
  mechanicalSpec: string;
  shellTestBar: number;
  seatTestBar: number;
  airTestBar: number;
  holdTimeSec: number;
  hydroResult: 'PENDING' | 'PASS' | 'FAIL';
  ndtStatus: string;
  finalResult: 'PENDING' | 'PASS' | 'FAIL';
  mtcNo: string;
  mtcDate: string;
  packingNo: string;
  dcNo: string;
  invoiceNo: string;
  inspectorName: string;
  serialMode?: '' | 'AUTO' | 'CUSTOM' | 'NONE';
  soLineKey?: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export type PresencePlatform = 'web' | 'android' | 'desktop';

export interface PresenceSessionRecord {
  id: string;
  uid: string;
  deviceId: string;
  sessionId: string;
  platform: PresencePlatform;
  status: 'online' | 'offline' | 'revoked';
  displayName: string;
  role: string;
  appVersion?: string;
  lastSeen?: unknown;
  lastSeenMillis?: number;
  clientHeartbeatMs: number;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface OnlineUserPresenceSummary {
  uid: string;
  displayName: string;
  role: string;
  department: string;
  email: string;
  platforms: PresencePlatform[];
  sessionCount: number;
  lastSeenMs: number;
  online: boolean;
}

export interface SystemCounterRecord {
  id: string;
  counterType: 'VALVE_SERIAL' | 'DOC_SEQUENCE';
  prefix: string;
  padLength: number;
  lastSeq: number;
  updatedByName?: string;
  overrideAuditReason?: string;
  lastReservedRange?: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface BomDefinitionRecord {
  id: string;
  parentItemId: string;
  parentItemCode: string;
  parentItemName: string;
  drawingNo: string;
  drawingRev: string;
  revisionDate: string;
  bomLinesJson: string;
  workbenchJson?: string;
  totalEstCost: number;
  status: 'ACTIVE' | 'OBSOLETE' | 'DRAFT';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface CapaRecord {
  id: string;
  capaNo: string;
  recordType: 'COMPLAINT' | 'RMA_RETURN' | 'INTERNAL_NCR';
  complaintDate: string;
  customerName: string;
  valveSerialNo: string;
  prcNo: string;
  heatNo: string;
  productName: string;
  returnQty: number;
  defectCategory: string;
  severity: 'CRITICAL' | 'MAJOR' | 'MINOR';
  containmentAction: string;
  rootCause5Why: string;
  correctiveAction: string;
  preventiveAction: string;
  ownerName: string;
  targetDate: string;
  closedDate: string;
  status: 'OPEN' | 'INVESTIGATING' | 'VERIFIED' | 'CLOSED';
  photoProofDataUrl?: string;
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface VendorRateRecord {
  id: string;
  vendorName: string;
  processName: string;
  itemName: string;
  uom: string;
  contractRate: number;
  scrapAllowancePct: number;
  validFrom: string;
  validTo: string;
  status: 'ACTIVE' | 'INACTIVE' | 'EXPIRED';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export interface FactoryExpenseRecord {
  id: string;
  expenseNo: string;
  expenseDate: string;
  category: string;
  ledgerName: string;
  vendorName: string;
  gstin: string;
  taxableAmount: number;
  gstPercent: number;
  gstAmount: number;
  totalAmount: number;
  paymentMode: string;
  refNo: string;
  itcEligible: boolean;
  status: 'PAID' | 'PENDING';
  remark: string;
  memberUids: string[];
  createdBy: string;
}

export type IbrLogStatus =
  | 'MTC SEND PENDING'
  | 'MTC SENT'
  | 'MTC ALREADY THERE'
  | 'INSPECTION PENDING'
  | 'INSPECTION OK'
  | 'OK';

export type IbrSubTabKey =
  | 'DASHBOARD'
  | 'INTAKE'
  | 'STOCK_LEDGER'
  | 'ORDERS'
  | 'DISPATCH'
  | 'LOGS'
  | 'TRACEABILITY';

export interface IbrRemarkItem {
  text: string;
  by: string;
  date: string;
}

export interface IbrMtcRecord {
  id: string;
  no: string;
  certDate: string;
  heatNo: string;
  material: string;
  invoiceNo: string;
  qty: number;
  used: number;
  description: string;
  custodyLocation: string;
  clientLock: string;
  pinned: boolean;
  remarksJson: string;
  docsJson: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface IbrLogRecord {
  id: string;
  mtcId: string;
  mtcNo: string;
  logDate: string;
  clientName: string;
  orderNo: string;
  srNo: string;
  qty: number;
  status: IbrLogStatus;
  sentDate: string;
  insDate: string;
  insNo: string;
  sourceModule?: string;
  prcNo?: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface IbrMoveRecord {
  id: string;
  mtcId: string;
  mtcNo: string;
  recNo: string;
  invoiceNo: string;
  clientName: string;
  poNo: string;
  poDate: string;
  dispatchDate: string;
  returned: boolean;
  returnDate: string;
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface IbrOrderRecord {
  id: string;
  orderNo: string;
  srNo: string;
  orderDate: string;
  poNo: string;
  poDate: string;
  clientName: string;
  description: string;
  qty: number;
  pending: number;
  specificClient: string;
  status: 'Open' | 'Fulfilled';
  memberUids: string[];
  createdBy: string;
  createdAtMillis?: number;
  updatedAtMillis?: number;
}

export interface IbrPrefillDraft {
  targetTab: IbrSubTabKey;
  mtcId?: string;
  no?: string;
  certDate?: string;
  heatNo?: string;
  material?: string;
  invoiceNo?: string;
  qty?: number;
  description?: string;
  clientName?: string;
  orderNo?: string;
  poNo?: string;
  poDate?: string;
  prcNo?: string;
  sourceModule?: string;
  docUrl?: string;
}




