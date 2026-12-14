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
    'gemini-2.5-flash',
    'gemini-2.5-flash-lite',
    'gemini-3.1-flash-lite',
    'gemini-3-flash-preview',
    'gemini-2.0-flash',
    'gemini-flash-latest',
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
  | 'NPD'
  | 'PACKING_DISPATCH'
  | 'REPORTS'
  | 'OPERATIONS_LOG'
  | 'ENGINEERING_TOOLS'
  | 'APP_SETTINGS';

export type ThemeMode = 'LIGHT' | 'DARK' | 'SYSTEM';
export type AccentPalette = 'ROYAL_BLUE' | 'STEEL_TEAL' | 'FORGE_INDIGO' | 'AMBER_FORGE';
export type SalesSection = 'ENQUIRY' | 'QUOTATION' | 'ORDER' | 'PACKING' | 'CHALLAN' | 'MONITOR';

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
  | 'SCRAP_GROUP';

export interface ItemMasterSectionDef {
  id: ItemMasterSection;
  label: string;
  shortLabel: string;
  source: 'ITEMS' | 'CONFIG';
}

export const ITEM_MASTER_SECTIONS: ItemMasterSectionDef[] = [
  { id: 'ITEM_CATEGORY', label: 'Item Category', shortLabel: 'Item Category', source: 'CONFIG' },
  { id: 'FINISH_GOODS', label: 'Products', shortLabel: 'Finish Goods', source: 'ITEMS' },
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

export type PurchaseSection = 'PURCHASE_INDENT' | 'PURCHASE_RFQ' | 'PURCHASE_ORDER';

export interface PurchaseSectionDef {
  id: PurchaseSection;
  label: string;
  shortLabel: string;
}

export const PURCHASE_SECTIONS: PurchaseSectionDef[] = [
  { id: 'PURCHASE_INDENT', label: 'Purchase Indent', shortLabel: 'Purchase Indent' },
  { id: 'PURCHASE_RFQ', label: 'Purchase RFQ', shortLabel: 'Purchase Desk (RFQ)' },
  { id: 'PURCHASE_ORDER', label: 'Purchase Order', shortLabel: 'Purchase Order' },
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
  | 'OUT_CHALLAN';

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
];

export type ProductionSection =
  | 'ORDER_DEMAND'
  | 'MRP'
  | 'SOP_DESK'
  | 'PRODUCTION_LOG'
  | 'PRODUCTION_LOG_QR'
  | 'OUTSOURCE'
  | 'PROCESS_MASTER'
  | 'REASON_MASTER';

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
  { id: 'NPD', title: 'NPD (Sales Enquiry)', group: 'Commercial' },
  { id: 'PACKING_DISPATCH', title: 'Packing & Dispatch', group: 'Logistics' },
  { id: 'REPORTS', title: 'Report Hub (26)', group: 'Reports' },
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
    | 'STOCK_VERIFICATION';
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
  stockBefore: number;
  price: number;
  returnable: boolean;
  finalStore: boolean;
  issuedTo: string;
  lineItemsText?: string;
  status: string;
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
  remark?: string;
  memberUids: string[];
  createdBy: string;
}

export interface AuditLogRecord {
  id: string;
  logTime: string;
  actorEmail: string;
  actorName: string;
  module: string;
  action: 'CREATE' | 'UPDATE' | 'DELETE' | 'APPROVE' | 'REJECT' | 'SCHEDULE' | 'TRANSFER' | 'RESTORE' | 'EXPORT' | 'SETTINGS';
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
  category: 'STOCK_LEDGER' | 'PURCHASE_SYNC' | 'PRC_MATH' | 'DOC_NUMBERING' | 'DUPLICATE_MASTER' | 'BROKEN_LINK';
  title: string;
  description: string;
  beforeSummary: string;
  afterSummary: string;
  autoFixable: boolean;
  patches: DiagnosticPatch[];
}

export interface AutoFixUndoEntry {
  appliedAt: string;
  issueCount: number;
  summary: string;
  patches: DiagnosticPatch[];
}

