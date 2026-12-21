import type { CompanyInfo, ConfigMasterRecord, PartyRecord } from '../types/erp';

export const COUNTRIES = ['India', 'United States', 'United Arab Emirates', 'Germany', 'United Kingdom', 'Saudi Arabia', 'Singapore'];

export const INDIAN_STATES = [
  'Gujarat', 'Maharashtra', 'Rajasthan', 'Madhya Pradesh', 'Tamil Nadu', 'Karnataka',
  'Telangana', 'Andhra Pradesh', 'Delhi', 'Haryana', 'Punjab', 'Uttar Pradesh',
  'West Bengal', 'Kerala', 'Odisha', 'Chhattisgarh', 'Jharkhand', 'Bihar',
  'Assam', 'Goa', 'Himachal Pradesh', 'Uttarakhand', 'Jammu and Kashmir', 'Chandigarh',
  'Dadra and Nagar Haveli and Daman and Diu', 'Puducherry',
];

export const REGISTRATION_TYPES = [
  'Registered',
  'Unregistered',
  'Composition',
  'SEZ',
  'Export',
  'Overseas',
  'UIN Holder',
];

const GST_STATE_CODES: Record<string, string> = {
  '01': 'Jammu and Kashmir', '02': 'Himachal Pradesh', '03': 'Punjab', '04': 'Chandigarh',
  '05': 'Uttarakhand', '06': 'Haryana', '07': 'Delhi', '08': 'Rajasthan',
  '09': 'Uttar Pradesh', '10': 'Bihar', '18': 'Assam', '19': 'West Bengal',
  '20': 'Jharkhand', '21': 'Odisha', '22': 'Chhattisgarh', '23': 'Madhya Pradesh',
  '24': 'Gujarat', '26': 'Dadra and Nagar Haveli and Daman and Diu', '27': 'Maharashtra',
  '29': 'Karnataka', '30': 'Goa', '32': 'Kerala', '33': 'Tamil Nadu',
  '34': 'Puducherry', '36': 'Telangana', '37': 'Andhra Pradesh',
};

export interface GstinVerifyResult {
  valid: boolean;
  normalizedGstin: string;
  extractedPan: string;
  stateName: string;
  message: string;
}

export function verifyIndianGstin(rawInput: string): GstinVerifyResult {
  const cleaned = rawInput.trim().toUpperCase().replace(/\s+/g, '');
  if (!cleaned) {
    return { valid: false, normalizedGstin: '', extractedPan: '', stateName: '', message: 'Enter a 15-character GSTIN to verify.' };
  }
  const regex = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$/;
  if (!regex.test(cleaned)) {
    return {
      valid: false,
      normalizedGstin: cleaned,
      extractedPan: '',
      stateName: '',
      message: 'Invalid GSTIN format. Expected 15 chars like 24AAKCG2599R1ZP.',
    };
  }
  const stateCode = cleaned.slice(0, 2);
  const pan = cleaned.slice(2, 12);
  const stateName = GST_STATE_CODES[stateCode] || 'India';

  // Mod-36 checksum check
  const chars = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  let sum = 0;
  for (let i = 0; i < 14; i++) {
    const codePoint = chars.indexOf(cleaned[i]);
    if (codePoint < 0) {
      return { valid: false, normalizedGstin: cleaned, extractedPan: pan, stateName, message: 'Unexpected character in GSTIN.' };
    }
    const factor = i % 2 === 0 ? 1 : 2;
    const product = codePoint * factor;
    sum += Math.floor(product / 36) + (product % 36);
  }
  const expectedCheck = chars[(36 - (sum % 36)) % 36];
  const checkMatch = expectedCheck === cleaned[14];

  return {
    valid: true,
    normalizedGstin: cleaned,
    extractedPan: pan,
    stateName,
    message: checkMatch
      ? `Verified GSTIN — State: ${stateName} (${stateCode}) | PAN auto-filled: ${pan}`
      : `Format valid (${stateName}) — PAN: ${pan} (verify last check digit ${cleaned[14]} vs ${expectedCheck})`,
  };
}

export interface PartyContactItem {
  name: string;
  designation: string;
  mobile: string;
  email: string;
}

export interface PartyGstBranchItem {
  gstin: string;
  state: string;
  city: string;
  pincode: string;
  deliveryAddress: string;
}

export interface VendorProcessRateItem {
  processName: string;
  ratePerUnit: string;
  unit: string;
  remark: string;
}

export function parseExtraContacts(raw: string): PartyContactItem[] {
  if (!raw?.trim()) return [];
  return raw
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => {
      const [name = '', designation = '', mobile = '', email = ''] = line.split('|').map((s) => s.trim());
      return { name, designation, mobile, email };
    });
}

export function serializeExtraContacts(items: PartyContactItem[]): string {
  return items.map((c) => [c.name, c.designation, c.mobile, c.email].map((s) => s.replace(/\|/g, ' ').trim()).join(' | ')).join('\n');
}

export function parseGstBranches(raw: string): PartyGstBranchItem[] {
  if (!raw?.trim()) return [];
  return raw
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => {
      const [gstin = '', state = '', city = '', pincode = '', deliveryAddress = ''] = line.split('|').map((s) => s.trim());
      return { gstin, state, city, pincode, deliveryAddress };
    });
}

export function serializeGstBranches(items: PartyGstBranchItem[]): string {
  return items
    .map((b) => [b.gstin, b.state, b.city, b.pincode, b.deliveryAddress].map((s) => s.replace(/\|/g, ' ').trim()).join(' | '))
    .join('\n');
}

export function parseVendorProcesses(raw: string): VendorProcessRateItem[] {
  if (!raw?.trim()) return [];
  return raw
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => {
      const [processName = '', ratePerUnit = '', unit = 'NOS', remark = ''] = line.split('|').map((s) => s.trim());
      return { processName, ratePerUnit, unit: unit || 'NOS', remark };
    });
}

export function serializeVendorProcesses(items: VendorProcessRateItem[]): string {
  return items
    .map((p) => [p.processName, p.ratePerUnit, p.unit, p.remark].map((s) => s.replace(/\|/g, ' ').trim()).join(' | '))
    .join('\n');
}

export const DEFAULT_COMPANY_INFO: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'> = {
  companyName: 'Ghanshyam Valves Private Limited',
  slogan: 'GVPL',
  contactPerson: 'Mr. Hiren Korat',
  email: 'sales@gevalves.in',
  phone: '9327907910',
  country: 'India',
  state: 'Gujarat',
  city: 'Padavala - Rajkot',
  pincode: '360024',
  address: 'Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat',
  deliveryCountry: 'India',
  deliveryState: 'Gujarat',
  deliveryCity: 'Padavala - Rajkot',
  deliveryPincode: '360024',
  deliveryAddress: 'Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat',
  udyamRegNo: 'UDYAM-GJ-20-0107365',
  cinNo: 'U29100GJ2020PTC114820',
  msmeRegNo: 'MSME-GJ-RJT-0107365',
  iecNo: 'AAKCG2599R',
  gstin: '24AAKCG2599R1ZP',
  panNo: 'AAKCG2599R',
  bankName: 'HDFC Bank Ltd.',
  bankBranch: 'Shapar Veraval Industrial Area, Rajkot',
  accountName: 'Ghanshyam Valves Private Limited',
  accountNo: '50200048921044',
  ifscCode: 'HDFC0004821',
  swiftCode: 'HDFCINBBXXX',
  financialYear: '26-27',
  authorizedSignatoryName: 'Mr. Hiren Korat',
  authorizedSignatoryTitle: 'Managing Director / Authorized Signatory',
  exportLutNo: 'AD240326000001A',
  defaultPortOfLoading: 'Mundra Sea Port, Gujarat',
  signatureImageDataUrl: '',
  stampImageDataUrl: '',
  useBuiltInDigitalSeal: true,
  driveRelayUrl: '',
  driveRelaySecret: '',
  driveRelayOwnerEmail: '',
};

export type NewConfigRecord = Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;

function cfg(partial: Partial<NewConfigRecord> & { masterType: string; name: string }): NewConfigRecord {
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

export function authenticConfigDefaults(): NewConfigRecord[] {
  return [
    // Terms
    cfg({ masterType: 'TERMS', code: 'TRM-01', name: 'Payment Terms', category: 'Purchase Order,Sales Quotation,Sales Order,Sales Invoice', details: '100% against Proforma / 30 Days Credit from Invoice Date' }),
    cfg({ masterType: 'TERMS', code: 'TRM-02', name: 'Delivery & Dispatch', category: 'Purchase Order,Sales Order', details: 'Ex-Works Padavala, Shapar-Veraval, Rajkot, Gujarat' }),
    cfg({ masterType: 'TERMS', code: 'TRM-03', name: 'Inspection & MTC', category: 'Purchase Order,Sales Quotation,Sales Order', details: 'EN 10204 3.1 Mill Test Certificate & API 598 Hydro/Pneumatic Test Report mandatory' }),
    // Transport
    cfg({ masterType: 'TRANSPORT', code: 'TRN-01', name: 'CHAUDHARY PARCEL', refCode: '24AABCC1234D1Z5', details: 'Rajkot - Ahmedabad - Mumbai Industrial Route' }),
    cfg({ masterType: 'TRANSPORT', code: 'TRN-02', name: 'VRL LOGISTICS LTD', refCode: '29AABCV2914F1Z2', details: 'Pan-India Heavy Valve Freight & Express Parcel' }),
    cfg({ masterType: 'TRANSPORT', code: 'TRN-03', name: 'TCI FREIGHT', refCode: '24AAACT1289A1Z9', details: 'Full Truck Load & Export Port Delivery' }),
    // HSN Master
    cfg({ masterType: 'HSN', code: '84818030', name: 'Industrial Valves (Gate, Globe, Check, Ball)', category: 'Products', numericA: 18, numericB: 9, numericC: 9, details: 'Industrial Forged & Cast Steel Valves' }),
    cfg({ masterType: 'HSN', code: '72222011', name: 'Stainless Steel Round Bars & Forgings', category: 'Products', numericA: 18, numericB: 9, numericC: 9, details: 'SS 304 / SS 316 / F316 Raw Material' }),
    cfg({ masterType: 'HSN', code: '73269099', name: 'Forged & Cast Valve Body Components', category: 'Products', numericA: 18, numericB: 9, numericC: 9, details: 'A105 / WCB / CF8M Semi-Finished Components' }),
    cfg({ masterType: 'HSN', code: '998821', name: 'Jobwork & CNC Machining Services', category: 'Service', numericA: 12, numericB: 6, numericC: 6, details: 'Outsourced Valve Machining & Forging Jobwork' }),
    // Tax Master
    cfg({ masterType: 'TAX', code: 'CGST', name: 'CGST 9%', category: 'CGST', calcType: 'Percentage', calcOn: 'Net Amount', amountEffect: 'Add', position: 'Before Tax', numericA: 9, ledgerName: 'Output CGST', status: 'ACTIVE' }),
    cfg({ masterType: 'TAX', code: 'SGST', name: 'SGST 9%', category: 'SGST', calcType: 'Percentage', calcOn: 'Net Amount', amountEffect: 'Add', position: 'Before Tax', numericA: 9, ledgerName: 'Output SGST', status: 'ACTIVE' }),
    cfg({ masterType: 'TAX', code: 'IGST', name: 'IGST 18%', category: 'IGST', calcType: 'Percentage', calcOn: 'Net Amount', amountEffect: 'Add', position: 'Before Tax', numericA: 18, ledgerName: 'Output IGST', status: 'ACTIVE' }),
    // Tax Class
    cfg({ masterType: 'TAX_CLASS', code: 'GST-LOCAL', name: 'GST Local 18% (Gujarat)', category: 'Local', entryType: 'Sales', ledgerName: 'Sales GST Local', taxNames: 'CGST 9%, SGST 9%', expenseNames: 'Packing & Forwarding, Freight', flagA: true }),
    cfg({ masterType: 'TAX_CLASS', code: 'GST-INTER', name: 'IGST Interstate 18%', category: 'Interstate', entryType: 'Sales', ledgerName: 'Sales IGST', taxNames: 'IGST 18%', expenseNames: 'Packing & Forwarding, Freight', flagA: false }),
    cfg({ masterType: 'TAX_CLASS', code: 'PUR-LOCAL', name: 'Purchase GST Local 18%', category: 'Local', entryType: 'Purchase', ledgerName: 'Purchase GST Local', taxNames: 'CGST 9%, SGST 9%', expenseNames: 'Freight', flagA: true }),
    // Expense Master
    cfg({ masterType: 'EXPENSE', code: 'EXP-PF', name: 'Packing & Forwarding', entryType: 'Both', calcType: 'Percentage', calcOn: 'Basic Amount', amountEffect: 'Add', position: 'Before Tax', numericA: 2, ledgerName: 'Packing Charges' }),
    cfg({ masterType: 'EXPENSE', code: 'EXP-FRT', name: 'Freight & Cartage', entryType: 'Both', calcType: 'Amount', calcOn: 'Manual', amountEffect: 'Add', position: 'Before Tax', numericA: 0, ledgerName: 'Freight Outward' }),
    // Group Master
    cfg({ masterType: 'GROUP', code: 'GRP-SD', name: 'Sundry Debtors', parentGroup: 'Current Assets', nature: 'Assets', effectIn: 'Balance Sheet' }),
    cfg({ masterType: 'GROUP', code: 'GRP-SC', name: 'Sundry Creditors', parentGroup: 'Current Liabilities', nature: 'Liabilities', effectIn: 'Balance Sheet' }),
    cfg({ masterType: 'GROUP', code: 'GRP-SAL', name: 'Sales Accounts', parentGroup: 'Direct Income', nature: 'Income', effectIn: 'Trading Account' }),
    cfg({ masterType: 'GROUP', code: 'GRP-PUR', name: 'Purchase Accounts', parentGroup: 'Direct Expenses', nature: 'Expenses', effectIn: 'Trading Account' }),
    // Test Type
    cfg({ masterType: 'TEST_TYPE', code: 'TST-HYD', name: 'Hydrostatic Shell & Seat Test (API 598)', category: 'HYDRO_PNEUMATIC', subtitle: 'API 598 / ASME B16.34' }),
    cfg({ masterType: 'TEST_TYPE', code: 'TST-PMI', name: 'Positive Material Identification (PMI)', category: 'NDT', subtitle: 'ASTM E1476 Spectrometer' }),
    cfg({ masterType: 'TEST_TYPE', code: 'TST-MPI', name: 'Magnetic Particle Inspection (MPI)', category: 'NDT', subtitle: 'ASME Sec V Art 7' }),
    cfg({ masterType: 'TEST_TYPE', code: 'TST-RT', name: 'Radiography Test (RT)', category: 'NDT', subtitle: 'ASME B16.34 Mandatory Appendix I' }),
    // Currency Master
    cfg({ masterType: 'CURRENCY', code: 'INR', name: 'India Rupee', symbol: '₹', numericA: 1 }),
    cfg({ masterType: 'CURRENCY', code: 'USD', name: 'US Dollar', symbol: '$', numericA: 84.5 }),
    cfg({ masterType: 'CURRENCY', code: 'EUR', name: 'Euro', symbol: '€', numericA: 91.2 }),
    cfg({ masterType: 'CURRENCY', code: 'AED', name: 'UAE Dirham', symbol: 'AED', numericA: 23.0 }),
  ];
}

export type NewPartyRecord = Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>;

function party(partial: Partial<NewPartyRecord> & { partyType: PartyRecord['partyType']; companyName: string }): NewPartyRecord {
  return {
    partyType: partial.partyType,
    partyCode: partial.partyCode || '',
    companyName: partial.companyName,
    salesExecutive: partial.salesExecutive || '',
    contactPerson: partial.contactPerson || '',
    designation: partial.designation || '',
    mobile: partial.mobile || '',
    whatsapp: partial.whatsapp || '',
    email: partial.email || '',
    gstin: partial.gstin || '',
    pan: partial.pan || '',
    creditDays: partial.creditDays ?? 30,
    registrationType: partial.registrationType || 'Registered',
    currency: partial.currency || 'INR',
    distanceKm: partial.distanceKm ?? 0,
    country: partial.country || 'India',
    state: partial.state || 'Gujarat',
    city: partial.city || 'Rajkot',
    pincode: partial.pincode || '360024',
    address: partial.address || '',
    extraContacts: partial.extraContacts || '',
    gstDetails: partial.gstDetails || '',
    vendorProcesses: partial.vendorProcesses || '',
    active: partial.active ?? true,
  };
}

export function authenticGvplParties(): NewPartyRecord[] {
  return [
    // 6 Customers from GVPL reference ERP screenshots
    party({ partyType: 'CUSTOMER', partyCode: 'NBTL', companyName: 'NATIVEBIT TECHNOLOGIES LLP', contactPerson: 'ANKIT SAVSANI', mobile: '9978985775', currency: 'INR', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'CUSTOMER', companyName: 'Ghanshyam Engineering', currency: 'INR', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'CUSTOMER', companyName: 'HAWA ENGINEERS LTD.', contactPerson: 'Mr. ABDULABHAI', mobile: '9979882386', currency: 'INR', city: 'Ahmedabad', state: 'Gujarat' }),
    party({ partyType: 'CUSTOMER', companyName: 'JSN ENTERPRISE', contactPerson: 'Mr. RUSHI JANI', mobile: '9374275997', currency: 'INR', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'CUSTOMER', companyName: 'J G VALVES & FITTINGS (I) PVT. LTD.', contactPerson: 'Mr. SUNIL CHAVAN', mobile: '9449596935', currency: 'INR', city: 'Belgaum', state: 'Karnataka' }),
    party({ partyType: 'CUSTOMER', companyName: 'CESARE BONETTI INTERNATIONAL PRIVATE LIMITED', contactPerson: 'GANESH GOVAVI', mobile: '7888001294', currency: 'INR', city: 'Pune', state: 'Maharashtra' }),
    // 14 Suppliers from GVPL reference ERP screenshots
    party({ partyType: 'SUPPLIER', companyName: 'STELLOY TECHNOCAST PVT. LTD.', mobile: '7698221076', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'NEON TECHNOCAST PVT.LTD.', mobile: '9737331133', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'ANANDMAYEE FORGINGS PVT. LTD.', mobile: '8860517655', city: 'Faridabad', state: 'Haryana' }),
    party({ partyType: 'SUPPLIER', companyName: 'JAIN STEEL INDUSTRIES', mobile: '9904400506', city: 'Ahmedabad', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'Jalaram Printpack', contactPerson: 'Dhruvin Chandubhai Khunt', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'Multi Pack Packaging', contactPerson: 'Hasmukhbhai Bharatbhai Jiyani', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'PACKLON INDUSTRIES', contactPerson: 'Sachin Ghanshyambhai Patel', mobile: '8866732051', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'R.D. FORGE', mobile: '9427237105', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'MAXICON STEEL INDUSTRIES', contactPerson: 'Anasi Devi Ishwar Lal', mobile: '98204 47851', city: 'Mumbai', state: 'Maharashtra' }),
    party({ partyType: 'SUPPLIER', companyName: 'STEAM SEAL PRODUCTS', city: 'Ahmedabad', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'MADHAV ENTERPRISE', mobile: '8000124800', city: 'Rajkot', state: 'Gujarat' }),
    party({ partyType: 'SUPPLIER', companyName: 'MEHTA METAL CORPORATION', contactPerson: 'Chhaganlal Siremal Mehta', mobile: '9820722080', city: 'Mumbai', state: 'Maharashtra' }),
    party({ partyType: 'SUPPLIER', companyName: 'Suraj Metal Corporation', mobile: '9869557111', city: 'Mumbai', state: 'Maharashtra' }),
    party({ partyType: 'SUPPLIER', companyName: 'LAXCON STEELS LIMITED', contactPerson: 'ajay salunkhe', mobile: '8655470399', city: 'Ahmedabad', state: 'Gujarat' }),
    // 6 Vendors from GVPL reference ERP screenshots
    party({ partyType: 'VENDOR', companyName: 'RADHARAMAN INDUTRIES', contactPerson: 'SANJAYBHAI', mobile: '9825216881', address: 'Shapar Industrial Area, Rajkot, Gujarat', vendorProcesses: 'Ruff Machining | 38 | NOS | Forged Valve Body\nFinish Machining | 55 | NOS | CNC Precision' }),
    party({ partyType: 'VENDOR', companyName: 'HARIKRUSHNA TECHNO FORGE', contactPerson: 'BHARATBHAI', mobile: '9825614585', address: 'Veraval-Shapar, Rajkot, Gujarat', vendorProcesses: 'Forging | 45 | KG | A105 / F316 Valve Body\nHeat Treatment | 18 | KG | Normalizing & Solution Annealing' }),
    party({ partyType: 'VENDOR', companyName: 'SHIV SHAKTI ENGINEERING', contactPerson: 'DEVENDRABHAI', mobile: '9426257118', address: 'Metoda GIDC, Rajkot, Gujarat', vendorProcesses: 'Drilling | 22 | NOS | Multi-flange Drilling\nVMC Machining | 75 | NOS | Bonnet & Wedge' }),
    party({ partyType: 'VENDOR', companyName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.', contactPerson: 'KISHORBHAI', mobile: '9879538444', address: 'Shapar Veraval, Rajkot, Gujarat', vendorProcesses: 'Forging | 48 | KG | Heavy Class 800-1500\nShot Blasting | 12 | KG | Pre-machining finish' }),
    party({ partyType: 'VENDOR', companyName: 'KRISHNA ENGINEERING', contactPerson: 'HITESH PATEL', mobile: '9825096654', address: 'Gondal Road Industrial Estate, Rajkot, Gujarat', vendorProcesses: 'Finish Machining | 60 | NOS | Seat Ring & Stem' }),
    party({ partyType: 'VENDOR', companyName: 'AASHUTOSH ENGINEERING COMPANY', contactPerson: 'DIPAKBHAI', mobile: '9824285625', address: 'Aji GIDC, Rajkot, Gujarat', vendorProcesses: 'Electro Polishing | 35 | NOS | SS316 Trim Parts\nPhosphating | 16 | NOS | Carbon Steel Trim' }),
  ];
}

export function authenticItemMasterDefaults(): NewConfigRecord[] {
  return [
    // 7 Base Root Item Categories (matching Item Category screenshot)
    cfg({ masterType: 'ITEM_CATEGORY', code: 'FG', name: 'Finish Goods', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'CON', name: 'Consumable', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'RM', name: 'Raw Material', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'SF', name: 'Semi Finish', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'MCH', name: 'Machineries', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GAU', name: 'Gauges & Instruments', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'PKG', name: 'Packing Material', parentGroup: 'NA', flagA: false, flagB: false, effectIn: 'No' }),
    // Complete GVPL Industrial Valve & Engineering Sub-Categories
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GV', name: 'GATE VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'KNGV', name: 'KNIFE GATE VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GLV', name: 'GLOBE VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'YGLV', name: 'Y-GLOBE VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'NDLV', name: 'NEEDLE VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BV', name: 'BALL VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'LCV', name: 'LIFT CHECK VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'SWCV', name: 'SWING CHECK VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'WFCV', name: 'WAFER CHECK VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BTFY', name: 'BUTTERFLY VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'STTP', name: 'STEAM TRAP', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'YSTR', name: 'Y-STRAINER', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BSST', name: 'BASKET STRAINER', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'SPRV', name: 'SAFETY RELIEF VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'DPHM', name: 'DIAPHRAGM VALVE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'IGLS', name: 'SIGHT GLASS', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'TSPR', name: 'TEST & SPARE', parentGroup: 'Finish Goods', flagA: true, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'RB', name: 'ROUND BAR', parentGroup: 'Raw Material', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'SB', name: 'SQUARE BAR', parentGroup: 'Raw Material', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'FRG', name: 'RAW FORGING / CASTING', parentGroup: 'Raw Material', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BHK', name: 'SCRAP / BHUKKI BY-PRODUCT', parentGroup: 'Raw Material', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BDY', name: 'BODY', parentGroup: 'Semi Finish', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BNT', name: 'BONNET', parentGroup: 'Semi Finish', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'PLG', name: 'PLUG', parentGroup: 'Semi Finish', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'STM', name: 'GLOBE STEM', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'SRG', name: 'GLOBE SEAT RING', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'Yes' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GSK', name: 'GASKET', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'HBT', name: 'HEX BOLT', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'EBT', name: 'EYE BOLT', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GBS', name: 'GLAND BUSH', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'GFL', name: 'GLAND FLANGED', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BTO', name: 'BOUGHT-OUT FASTENERS & SEALS', parentGroup: 'Consumable', flagA: false, flagB: false, effectIn: 'No' }),
    cfg({ masterType: 'ITEM_CATEGORY', code: 'BOX', name: 'Box', parentGroup: 'Packing Material', flagA: false, flagB: false, effectIn: 'No' }),
    // Scrap Groups (including Bhukki / Turning Chips)
    cfg({ masterType: 'SCRAP_GROUP', code: 'SCR-01', name: 'Scrap & Waste', symbol: 'NOS' }),
    cfg({ masterType: 'SCRAP_GROUP', code: 'SCR-02', name: 'SS Turning / Cutting Bhukki Scrap', symbol: 'KGS' }),
    cfg({ masterType: 'SCRAP_GROUP', code: 'SCR-03', name: 'CS / MS Forging & Bar Cutting Scrap', symbol: 'KGS' }),
    // Authentic GVPL ASTM Material Grades (matching Material Grade screenshot)
    cfg({ masterType: 'MATERIAL_GRADE', code: 'A105', name: 'ASTM A 105', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'F304L', name: 'ASTM A 182 Gr. F-304/L', parentGroup: 'Scrap & Waste', colorCode: 'GREEN' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'F316L', name: 'ASTM A 182 Gr. F-316/L', parentGroup: 'Scrap & Waste', colorCode: 'RED' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'B7', name: 'ASTM A 193 Gr. B7', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'B8', name: 'ASTM A 193 Gr. B8', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: '8M', name: 'ASTM A 194 GR. 8M', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'CA15', name: 'ASTM A 217 GR. CA-15', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'CF8M', name: 'ASTM A 351 GR. CF8M', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'WCB', name: 'ASTM A 216 GR. WCB', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'SS304', name: 'ASTM A 479 TYPE SS304', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'SS410', name: 'ASTM A 479 TYPE SS410', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'INCW', name: 'BRAIDED RING WITH INCONEL WIRE', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'CS', name: 'CARBON STEEL', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'CSZP', name: 'CARBON STEEL WITH ZINK PLATED', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'EN1A', name: 'EN1A', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'GRFL', name: 'GRAFOIL', parentGroup: 'Scrap & Waste', colorCode: '' }),
    cfg({ masterType: 'MATERIAL_GRADE', code: 'MS', name: 'MS', parentGroup: 'Scrap & Waste', colorCode: '' }),
  ];
}

