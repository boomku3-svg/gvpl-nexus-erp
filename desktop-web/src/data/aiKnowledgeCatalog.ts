import type { ErpDestination } from '../types/erp';

export type AiPersonaVibe = 'FUNNY_DOST' | 'SIMPLE_HINDI' | 'EXECUTIVE';
export type AiHumorLevel = 'PLAYFUL' | 'SUBTLE' | 'OFF';

export interface GuideFieldNote {
  label: string;
  meaning: string;
  example: string;
}

export interface ErpModuleExplainGuide {
  key: string;
  title: string;
  dostLine: string;
  whatItDoes: string;
  howToUseSteps: string[];
  keyFields: GuideFieldNote[];
  commonMistakes: string[];
  samplePrompts: string[];
}

export interface ValveGlossaryTerm {
  id: string;
  term: string;
  category: string;
  simpleHinglish: string;
  technicalNote: string;
}

export interface AiPowerCommand {
  id: string;
  slash: string;
  category: string;
  title: string;
  description: string;
  prompt: string;
  supportsActionCard?: boolean;
}

export const AI_COMMAND_CATEGORIES = [
  'Explain & Learning',
  'Navigation & Quick Jump',
  'Inventory & Store',
  'Purchase & Vendor AVL',
  'Production & SOP',
  'Outsource Jobwork',
  'Quality, NDT & IBR',
  'Maintenance & PM',
  'Sales, CRM & Dispatch',
  'Accounts, GST & Payroll',
  'Team, Shifts & Audits',
  'Vision, Voice & Dost Fun',
] as const;

export type AiCommandCategory = (typeof AI_COMMAND_CATEGORIES)[number];

export const MODULE_EXPLAIN_GUIDES: Record<string, ErpModuleExplainGuide> = {
  DASHBOARD: {
    key: 'DASHBOARD',
    title: 'GVPL Executive Dashboard',
    dostLine:
      'Namaste Boss! Yeh aapke poore factory ka X-ray hai — subah chai ke saath 30 second mein sab dikh jaata hai.',
    whatItDoes:
      'Dashboard poore plant ki live health dikhata hai: kitne Sales Orders open hain, kaunse items ki stock kam pad rahi hai, Production PRC kahan atki hai, aur OEE / Defect rate kitna chal raha hai.',
    howToUseSteps: [
      'Upar KPI cards dekho — Red/Amber number matlab turant dhyan dena hai.',
      'Kisi bhi KPI card ya Quick Action chip par click karke seedha us module mein jao.',
      'Neeche Top Alerts aur Delayed Dispatch list check karke subah ki priority set karo.',
    ],
    keyFields: [
      { label: 'Net Shortage', meaning: 'Order demand + Min Stock minus (Stock + WIP + Open PO).', example: 'Agar +20 hai toh 20 pcs aur mangwane ya banane padenge.' },
      { label: 'OEE %', meaning: 'Machine availability aur output quality ka combined score.', example: '82% matlab badhiya chal raha hai, 60% se neeche breakdown check karo.' },
      { label: 'Delay Dispatches', meaning: 'Aise orders jinki Target Date nikal chuki hai par DC abhi nahi bani.', example: 'Sales -> Order Monitor mein follow-up karo.' },
    ],
    commonMistakes: [
      'Galat Financial Year (FY) select rakhna — top bar mein FY 26-27 ya 25-26 check kar lo.',
      'Min Stock 0 chhod dena — warna shortage alert time par nahi milega.',
    ],
    samplePrompts: [
      'Aaj subah sabse pehle mujhe kya 3 kaam niptaane chahiye?',
      'Dashboard ke red alerts aur urgent bottlenecks ko explain karo.',
    ],
  },
  ITEM_MASTER: {
    key: 'ITEM_MASTER',
    title: 'Item Master & 6-Tab Engineering Workbench',
    dostLine:
      'Yahan factory ka har part, valve, casting aur bolt rehta hai — naam sahi rakho toh poora ERP makkhan chalega!',
    whatItDoes:
      'Finish Goods, Semi-Finish, Raw Material, Consumable, Packing aur Valve BOM/Drawings ko store karta hai. Har item ka Item Code, Material Grade, HSN, Min Stock, QR label aur 6-tab Workbench details yahin manage hoti hain.',
    howToUseSteps: [
      'Left submenu ya tabs se sahi category chuno (Finish Goods, Raw Material, Semi Finish, Valve BOM).',
      'Naya item banane ke liye + Add Item dabao — Item Code, Grade (e.g. CF8M / WCB), UOM aur HSN zaroor bharo.',
      'Kisi bhi row par click karke 6-Tab Workbench kholo: Overview, BOM/Drawings, Inspection PDF, Stock Ledger, Price History, QR Tag.',
    ],
    keyFields: [
      { label: 'Item Code', meaning: 'Unique SKU/Part number jo QR aur PO mein use hota hai.', example: 'GV-GV2-CF8M-150' },
      { label: 'Material Grade', meaning: 'Valve casting/forging alloy specification.', example: 'ASTM A351 CF8M, WCB, SS 316' },
      { label: 'Min Stock Qty', meaning: 'Reorder safety level jiske neeche aate hi MRP alert bajta hai.', example: '25 NOS' },
    ],
    commonMistakes: [
      'Ek hi item ko do alag spelling se bana dena (e.g. "2 inch Gate Valve" aur "2\\" GV").',
      'HSN Code ya GST % khali chhodna — billing ke waqt error aata hai.',
    ],
    samplePrompts: [
      'Kaunse items mein HSN Code, Item Code ya Grade missing hai?',
      'Finish Goods aur Semi Finish ke liye Action Card se naya item draft karo.',
    ],
  },
  'ITEM_MASTER:VALVE_BOM': {
    key: 'ITEM_MASTER:VALVE_BOM',
    title: 'Valve BOM & Drawings',
    dostLine:
      'Jaise biryani ki recipe hoti hai, waise hi Valve BOM batata hai ek valve banane mein kaunsa body, bonnet, stem aur gasket kitna lagega!',
    whatItDoes:
      'Har Finish Good valve ke liye child Raw Material aur Semi-Finish parts ki Bill of Materials (BOM) aur Drawing revision link karta hai. MRP isi formula se shortage ginta hai.',
    howToUseSteps: [
      'Finish Good valve select karo aur child items with Qty-per-Valve add karo.',
      'Scrap/Allowance % aur Drawing Rev No check karke BOM Save karo.',
      'Ab Production -> MRP mein jaoge toh exact child material requirement automatic calculate hogi.',
    ],
    keyFields: [
      { label: 'Parent Valve', meaning: 'Main Finish Good jiske liye BOM ban raha hai.', example: '4" Class 150 Gate Valve CF8M' },
      { label: 'Qty Per Unit', meaning: '1 Finish valve mein child part ki lagat.', example: 'Body = 1, Stud Bolt = 8' },
    ],
    commonMistakes: [
      'UOM mismatch rakhna (BOM mein KG likha ho aur Store mein NOS).',
    ],
    samplePrompts: [
      'Kis Finish Good valve ka BOM abhi adhura ya missing hai?',
      '4 inch Gate Valve ka standard BOM parts breakdown explain karo.',
    ],
  },
  PURCHASE: {
    key: 'PURCHASE',
    title: 'Purchase Suite (Indent -> RFQ -> PO -> Vendor AVL)',
    dostLine:
      'Sahi daam, sahi vendor aur time par maal — Purchase module aapki jeb aur line dono bachata hai!',
    whatItDoes:
      'Material mangwane ka poora cycle handle karta hai: pehle Purchase Indent (demand), phir Vendor ko RFQ (rate mangwana), phir approved PO (order), aur Vendor Scorecard.',
    howToUseSteps: [
      'Stock kam hai toh pehle Purchase Indent banao (ya AI Dost ko bolkar 1-click draft banwao).',
      'Indent se RFQ banakar 2-3 vendors ke rates compare karo.',
      'Best vendor select karke Purchase Order (PO) issue aur Approve karo taaki Store mein GRN ho sake.',
    ],
    keyFields: [
      { label: 'Indent', meaning: 'Store/Production ki internal demand parchi.', example: 'IND-26-0041' },
      { label: 'Pending Qty', meaning: 'Order Qty minus Store mein ab tak receive hua GRN Qty.', example: 'Order 100 - Rec 60 = 40 Pending' },
      { label: 'AVL Scorecard', meaning: 'Approved Vendor List rating (delivery time + QC pass %).', example: 'Grade A Vendor' },
    ],
    commonMistakes: [
      'Bina PO approve kiye Store wale GRN dhoondhte reh jaana.',
      'GST Type (Local CGST+SGST vs Interstate IGST) galat choose karna.',
    ],
    samplePrompts: [
      'Kaunse POs overdue hain aur kaunsa Indent urgent PO mein convert hona chahiye?',
      'Low stock items ke liye Purchase Indent Preview Cards banao.',
    ],
  },
  STORE: {
    key: 'STORE',
    title: 'Store & Inventory Control (GRN, Issues, Batch/Location & QR)',
    dostLine:
      'Store mein ek nut-bolt bhi bina entry ke idhar-udhar hua toh Dost pakad lega! Heat Number aur Location sab yahan track hota hai.',
    whatItDoes:
      'Factory ke 15 store workflows chalata hai: Supplier GRN, RM/SF Production Issue, Tool Issue, Inward Inspection, Location/Batch Stock, Out Challan, Client Forging, Gate RGP/NRGP aur Physical Audit.',
    howToUseSteps: [
      'Material gate par aaye toh GRN tab mein PO select karke Qty, Location/Rack aur Heat/Batch No bharo.',
      'Shop-floor ko material dete waqt RM/SF Issue use karo — Location/Batch stock table aur Live QR scan se exact batch select hoga.',
      'Rejection ya Vendor return ho toh Manual Rejection ya Out Challan entry karo.',
    ],
    keyFields: [
      { label: 'Heat / Batch No', meaning: 'Foundry melt/forging traceability ID jo MTC se match hoti hai.', example: 'HT-8841-CF8M' },
      { label: 'Store Location / Rack', meaning: 'Godown bin ya rack jahan maal rakha hai.', example: 'RACK-A2 / BAY-04' },
      { label: 'Returnable (RGP)', meaning: 'Aisa maal jo kaam ke baad factory wapas aana hai.', example: 'Valve body machining ke liye gaya' },
    ],
    commonMistakes: [
      'Heat/Batch No khali chhod dena — baad mein QC aur IBR certificate mein dikkat aati hai.',
      'Inspection pending GRN ko seedha final stock samajhna.',
    ],
    samplePrompts: [
      'Pending inspection GRNs aur negative/low batch stock check karo.',
      'Store RM Issue ya GRN kaise karein step-by-step explain karo.',
    ],
  },
  PRODUCTION: {
    key: 'PRODUCTION',
    title: 'Production Control (MRP, SOP Desk, PRC & QR Logging)',
    dostLine:
      'Yahan kacha casting chamakta hua finished valve banta hai! Har PRC ka stage aur rejection yahin track hota hai.',
    whatItDoes:
      'Order Demand se MRP run karta hai, SOP Desk se PRC (Process Route Card) release karta hai, Production Log & QR scanning se stage-by-stage qty record karta hai, aur Tooling/Patterns track karta hai.',
    howToUseSteps: [
      'Order Demand aur MRP tabs check karo ki kaunse Sales Orders ke liye naya PRC banana hai.',
      'SOP Desk mein Valve, Qty, Batch/Heat No aur Manufacturing Route chuno aur PRC release karo.',
      'Machine operator Production Log (ya QR tab) se har stage (Cutting -> Machining -> Drilling -> Assembly -> Testing) ki OK/Rej qty log kare.',
    ],
    keyFields: [
      { label: 'PRC No', meaning: 'Process Route Card — shop-floor batch ka passport.', example: 'PRC-26-0118' },
      { label: 'Current Stage', meaning: 'Batch abhi kis operation par khada hai.', example: 'Finish Machining -> Line Inspection' },
      { label: 'Pend QC Qty', meaning: 'Production complete hone ke baad Final Inspection (FIR) ke liye bacha qty.', example: '15 NOS' },
    ],
    commonMistakes: [
      'Stage completion qty total PRC qty se zyada dalna.',
      'Rejection reason select kiye bina qty reject karna.',
      'MRP mein negative Net Shortage ko sirf direct SO samajhna — number par click karke Direct SO + BOM child Demand Breakdown zaroor check karo.',
    ],
    samplePrompts: [
      'Kaunsi PRCs target date ke paas hain ya stage par atki hui hain?',
      'Naya PRC plan karne ka Action Preview Card banao.',
    ],
  },
  OUTSOURCE: {
    key: 'OUTSOURCE',
    title: 'Outsource Jobwork Challans',
    dostLine:
      'Bahar jobwork par gaya maal bhool mat jaana Boss — Outsource Challan batata hai kis vendor ke paas kitne pieces pade hain!',
    whatItDoes:
      'Machining, Heat Treatment, Electro Polishing ya Radiography ke liye bahar vendors ko bheje gaye PRC pieces aur wapas aaye OK/Rej/Scrap weight ko track karta hai.',
    howToUseSteps: [
      'Challan banate waqt PRC No, Vendor, Process Name, Qty aur Weight dalo.',
      'Vendor wapas maal bheje toh Receive / Update karke OK Qty, Rej Qty aur Pending Qty reconcile karo.',
    ],
    keyFields: [
      { label: 'Pending Qty', meaning: 'Bheji gayi Challan Qty minus (OK + Rej + WP Return).', example: '50 bheje, 35 aaye = 15 Pending' },
      { label: 'Process Lost / Scrap', meaning: 'Machining turning ya weight loss reconciliation.', example: '1.8 KG' },
    ],
    commonMistakes: [
      'Vendor challan close kiye bina PRC ko Final Testing par bhej dena.',
    ],
    samplePrompts: [
      'Sabse purane pending Outsource Challans vendor-wise dikhao.',
      'Outsource challan aur Store Out Challan mein kya farak hai?',
    ],
  },
  QUALITY_NDT: {
    key: 'QUALITY_NDT',
    title: 'Quality, NDT, Hydrostatic Testing & IBR Vault',
    dostLine:
      'GVPL ki izzat yahan banti hai! Zero leakage aur pakka MTC test — chalo check karte hain koi lot hold par toh nahi.',
    whatItDoes:
      'Inward GRN QC, Line Inspection, Final Inspection (FIR), Hydrostatic Shell & Seat Pressure Testing, NDT (Radiography, UT, MPI, DP, PMI), Calibration, CAPA aur IBR Boiler Regulation records manage karta hai.',
    howToUseSteps: [
      'Sub-tab chuno: Inward QC (GRN check), Line/Final QC, Hydro/NDT Test, Rejection Review ya IBR Desk.',
      'Pressure test ke liye Shell Bar, Seat Bar, Pneumatic Bar aur Hold Time seconds zaroor bharo.',
      'Fail ya Hold lot par turant CAPA (Corrective Action) ya Rejection entry link karo.',
    ],
    keyFields: [
      { label: 'Shell vs Seat Pressure', meaning: 'API 598 / BS EN ke hisaab se body strength (1.5x) aur valve closure tightness (1.1x) test pressure.', example: 'Shell 30 Bar / Seat 22 Bar' },
      { label: 'Hold Time', meaning: 'Pressure stabilize karke zero-leakage check karne ka duration.', example: '60 sec' },
    ],
    commonMistakes: [
      'Heat Number ya Inspector Name khali chhodna — client TPI audit mein reject ho sakta hai.',
      'Available GRN pending, PRC ya stock qty se zyada inspected qty dalna — system aur GVPL Dost AI dono strict block karte hain.',
    ],
    samplePrompts: [
      'Abhi kaunse GRN aur PRCs Quality Inspection ke liye pending hain?',
      'Hydrostatic Shell aur Seat test pressure pass/fail logs explain karo.',
    ],
  },
  MAINTENANCE: {
    key: 'MAINTENANCE',
    title: 'Machine Maintenance & Preventive Plan (PM)',
    dostLine:
      'Machine ko time par oil-grease aur service do, warna urgent order ke din woh chutti par chali jaati hai!',
    whatItDoes:
      'CNC/VMC/Lathe breakdowns, root cause analysis, downtime minutes, spare cost aur recurring Preventive Maintenance (PM) schedules track karta hai.',
    howToUseSteps: [
      'Machine ruke toh turant Breakdown Log dalo (Machine, Category, Start Time, Root Cause).',
      'PM Plan tab mein weekly/monthly lubrication aur spindle check schedule rakho taaki due date par alert mile.',
    ],
    keyFields: [
      { label: 'Downtime Minutes', meaning: 'Machine band rehne ka total samay — seedha OEE par asar dalta hai.', example: '90 min' },
      { label: 'Workflow Stage', meaning: 'PM cycle status: DUE -> PLANNED -> HANDOVER -> COMPLETED.', example: 'PLANNED' },
    ],
    commonMistakes: [
      'Machine theek hone ke baad status OPEN par chhod dena aur End Time na bharna.',
    ],
    samplePrompts: [
      'Kis machine ka downtime is mahine sabse zyada raha hai?',
      'CNC breakdown ya PM task log karne ka Action Card banao.',
    ],
  },
  SALES: {
    key: 'SALES',
    title: 'Sales Commercial Suite (Enquiry -> Quotation -> Order -> CRM)',
    dostLine:
      'Dhandha yahin se aata hai Boss! Customer enquiry se lekar pakka Sales Order aur follow-up sab ek jagah hai.',
    whatItDoes:
      'Sales Enquiry (SE), Quotation (SQ), Sales Order (SO), Order Monitor, CRM Follow-ups aur Warranty/Service tickets manage karta hai.',
    howToUseSteps: [
      'Nayi enquiry aaye toh SE enter karo; agar new valve design hai toh NPD feasibility ke liye bhejo.',
      'Feasible hone par SE se 1-click Quotation (SQ) banao aur PDF customer ko bhejo.',
      'Order confirm hote hi SO approve karo — automatic Order Demand Production ko dikhne lagegi.',
    ],
    keyFields: [
      { label: 'GST Type', meaning: 'Gujarat ke andar LOCAL (CGST+SGST), bahar INTERSTATE (IGST), ya Export/LUT.', example: 'INTERSTATE' },
      { label: 'Source Doc', meaning: 'Kis Enquiry se Quotation ya kis Quotation se SO bana — chain traceability.', example: 'SQ-26-0019' },
    ],
    commonMistakes: [
      'Customer GSTIN aur State code check kiye bina Quotation bana dena.',
    ],
    samplePrompts: [
      'Open Sales Orders aur overdue delivery dates ki list do.',
      'Nayi Sales Enquiry ya CRM follow-up draft karne ka Action Card banao.',
    ],
  },
  ACCOUNTS_BILLING: {
    key: 'ACCOUNTS_BILLING',
    title: 'Accounts, GST Billing, Vouchers, PDC & TDS',
    dostLine:
      'Paisa bolta hai! Tax Invoice, E-Invoice IRN, PDC Cheque aur TDS ek rupaye ke mismatch ke bina yahin sambhalta hai.',
    whatItDoes:
      'Sales/Purchase vouchers, Factory expenses, GST tax breakup, E-Invoice IRN update, Payroll/Upad, PDC Cheques, Bank Reconciliation aur TDS compliance handle karta hai.',
    howToUseSteps: [
      'Billing/Voucher tab mein Sales ya Expense voucher record karo aur Party/GST validate karo.',
      'Banking Compliance tab mein PDC cheques aur TDS section entries track karo.',
    ],
    keyFields: [
      { label: 'IRN / Ack No', meaning: 'Government GST E-Invoice portal se mila Invoice Reference Number.', example: 'IRN 64-char hash' },
      { label: 'TDS Section', meaning: 'Contractors/Professionals ke liye tax deduction code.', example: '194C / 194J' },
    ],
    commonMistakes: [
      'CGST/SGST aur IGST mix kar dena.',
    ],
    samplePrompts: [
      'Accounts & GST module ka simple workflow aur TDS rules explain karo.',
      'Ek Factory Expense ya Finance Voucher draft Preview Card banao.',
    ],
  },
  NPD: {
    key: 'NPD',
    title: 'New Product Development (NPD & Sample PRC)',
    dostLine:
      'Naya valve design banana hai? Yahan pehle engineering check hogi — feasible hai ya nahi, phir sample banega!',
    whatItDoes:
      'Sales Enquiry se aayi new/custom valve enquiries ki technical feasibility review, drawing attachment, Sample PRC creation aur Finish Good promotion handle karta hai.',
    howToUseSteps: [
      'Pending NPD enquiries check karo aur customer specs/drawing verify karo.',
      'Feasible mark karke Sample PRC launch karo ya Regret reason record karo.',
    ],
    keyFields: [
      { label: 'Feasible Status', meaning: 'Engineering team ka decision: PENDING, FEASIBLE, ya NOT_FEASIBLE.', example: 'FEASIBLE' },
    ],
    commonMistakes: [
      'Drawing ya Material Grade verify kiye bina Feasible approve kar dena.',
    ],
    samplePrompts: [
      'Pending NPD enquiries aur missing Sample PRCs ka audit dikhao.',
    ],
  },
  PACKING_DISPATCH: {
    key: 'PACKING_DISPATCH',
    title: 'Packing & Delivery Challan Dispatch',
    dostLine:
      'Mal ready hai? Wooden box gino, LR No dalo aur truck rawana karo — customer khush toh hum khush!',
    whatItDoes:
      'Final inspected valves ki box-wise Packing List, Net/Gross weight calculation, Delivery Challan (DC), Transporter/LR tracking aur photo proof manage karta hai.',
    howToUseSteps: [
      'Packing tab mein SO aur ready PRC select karke Box Count, Qty/Box aur Weight bharo.',
      'Dispatch ke waqt Delivery Challan mein Vehicle No, Transport Name aur LR No dalkar stock sync karo.',
    ],
    keyFields: [
      { label: 'Net vs Gross Weight', meaning: 'Sirf valves ka wazan (Net) vs wooden box + packing ke saath total wazan (Gross).', example: 'Net 420 kg / Gross 465 kg' },
    ],
    commonMistakes: [
      'Box details aur SO number link kiye bina DC print karna.',
      'Finish Goods ke liye Inward QC PASS kafi nahi hai — Final Inspection / Hydro PASS zaroori hai. Bought-out hardware/consumables (jaise Hex Bolts) ke liye Inward QC PASS accept hota hai.',
    ],
    samplePrompts: [
      'Ready-to-dispatch aur delayed Delivery Challans ki report do.',
    ],
  },
  REPORTS: {
    key: 'REPORTS',
    title: 'GVPL 26-Report Hub',
    dostLine:
      'Auditors ya Boss ne report maangi? Tension mat lo — yahan 26 ready-made PDF/CSV reports ek click par hain!',
    whatItDoes:
      'Sales, Purchase, Store Stock Ledger, PRC WIP, Outsource Aging, QC Rejections, Maintenance Downtime aur Compliance ke 26 structured reports generate karta hai.',
    howToUseSteps: [
      'Module category chuno aur zaroori report card par click karo.',
      'Date/FY filter lagakar Export CSV ya Print PDF dabao.',
    ],
    keyFields: [
      { label: 'FY Filter', meaning: 'Top header se selected Financial Year ke hisaab se data filter hota hai.', example: '26-27' },
    ],
    commonMistakes: [
      'Permission na hone par blank report dikhna — User Master mein report rights check karein.',
    ],
    samplePrompts: [
      'Mere liye abhi sabse zaroori top 5 management reports kaunsi hain?',
    ],
  },
  OPERATIONS_LOG: {
    key: 'OPERATIONS_LOG',
    title: 'Shift Attendance, Downtime & Audit Trail',
    dostLine:
      'Kaun aaya, kisne overtime kiya, aur kisne ERP mein kya badla — sabka pakka hisaab yahan hai.',
    whatItDoes:
      'Daily Shift Attendance (Present/Late/Overtime), Machine Downtime overview aur tamper-evident System Audit Logs dikhata hai.',
    howToUseSteps: [
      'Shift Attendance mein employee, shift aur OT hours log karo.',
      'Audit Log tab mein dekho ki kisi bhi record ko kisne aur kab create/update/delete kiya.',
    ],
    keyFields: [
      { label: 'OT Hours', meaning: 'Shift ke baad extra kaam ke ghante.', example: '2.5 hrs' },
    ],
    commonMistakes: [
      'Overtime dalte waqt status PRESENT chhod dena instead of OVERTIME.',
    ],
    samplePrompts: [
      'Shift attendance log karne ka Action Preview Card banao.',
    ],
  },
  ENGINEERING_TOOLS: {
    key: 'ENGINEERING_TOOLS',
    title: 'Valve Engineering Calculators & Standards',
    dostLine:
      'Calculator aur ASME tables dhoondhne ki zaroorat nahi — sab engineering jugaad ekdum scientific tareeke se yahan hai!',
    whatItDoes:
      'Valve weight estimation, flange dimensions, pressure class conversion (Bar/PSI/#150-#2500), thread/bolt charts aur shop-floor conversions provide karta hai.',
    howToUseSteps: [
      'Required engineering calculator select karo, Valve Size/Class/Material dalo aur instant result lo.',
    ],
    keyFields: [
      { label: 'Class Rating', meaning: 'ASME B16.34 pressure-temperature class (#150, #300, #600, #800).', example: 'Class 150 = ~19.6 Bar @ ambient for WCB' },
    ],
    commonMistakes: [
      'PSI aur Bar units mix kar dena (1 Bar = 14.5038 PSI).',
    ],
    samplePrompts: [
      'ASME Class 150, 300 aur 600 ke Hydro Shell test pressure ka hisaab explain karo.',
    ],
  },
  TEAM_CHAT: {
    key: 'TEAM_CHAT',
    title: 'GVPL Team Chat & Department Channels',
    dostLine:
      'WhatsApp par kaam mat bhatkao — factory ki har urgent baat General, Production, Quality aur Dispatch channels mein pakki rahegi!',
    whatItDoes:
      'Department channels aur 1-to-1 Direct Messages support karta hai with Urgent priority alerts aur AI-drafted broadcasts.',
    howToUseSteps: [
      'Channel chuno (General, Production, Quality, Dispatch) ya Direct Staff select karo.',
      'AI Dost ko bolkar bhi shift handover ya urgent shortage message draft aur confirm kar sakte ho.',
    ],
    keyFields: [
      { label: 'Priority', meaning: 'NORMAL ya URGENT alert tag.', example: 'URGENT for dispatch hold' },
    ],
    commonMistakes: [
      'Urgent production issue General ki jagah Production/Quality channel mein tag na karna.',
    ],
    samplePrompts: [
      'Aaj ke pending low stock aur urgent PRCs par Team Chat announcement draft karo.',
    ],
  },
  ALERTS_CENTER: {
    key: 'ALERTS_CENTER',
    title: 'Smart Alerts & Health Diagnostics',
    dostLine:
      'Yeh factory ka smoke detector hai — aag lagne se pehle hi ghanti bajakar bata deta hai!',
    whatItDoes:
      'Live ERP scan karke Critical & Warning alerts dikhata hai: Low stock, Overdue PO, Delayed PRC, QC Hold, Overdue Calibration/PM aur Data Integrity issues.',
    howToUseSteps: [
      'Critical alerts par click karke seedha us module mein jump karo.',
      'Data mismatch dikhe toh Auto-Fix scanner run karo.',
    ],
    keyFields: [
      { label: 'Severity', meaning: 'CRITICAL (turant action) vs WARNING (dhyan dein) vs INFO.', example: 'CRITICAL' },
    ],
    commonMistakes: [
      'Diagnostics warning ko ignore karna jisse stock ya PO math drift hota hai.',
    ],
    samplePrompts: [
      'Saare Critical alerts ko priority order mein solve karne ka plan banao.',
    ],
  },
  ACCOUNT_MASTER: {
    key: 'ACCOUNT_MASTER',
    title: 'Account Master (Customers, Suppliers & Jobwork Vendors)',
    dostLine:
      'Party ka GSTIN, State aur Credit Days ek baar pakka bhar do, phir har PO aur Bill automatic sahi banega!',
    whatItDoes:
      'Customers, Suppliers, Jobwork Vendors aur Leads ke address, GSTIN, PAN, Credit Days aur Vendor Processes store karta hai.',
    howToUseSteps: [
      '+ Add Party se Customer/Supplier/Vendor chuno.',
      '15-digit GSTIN, State (IGST/CGST logic ke liye) aur Mobile zaroor bharo.',
    ],
    keyFields: [
      { label: 'Party Type', meaning: 'CUSTOMER, SUPPLIER, VENDOR (jobwork), ya BOTH.', example: 'VENDOR' },
      { label: 'GSTIN', meaning: '15-character tax ID — pehle 2 digit State Code batate hain (Gujarat = 24).', example: '24AABCG1234F1Z5' },
    ],
    commonMistakes: [
      'State khali chhodna — GST calculation galat ho sakti hai.',
    ],
    samplePrompts: [
      'Kis party ka GSTIN ya phone number missing hai?',
      'Naya Supplier ya Customer add karne ka Action Preview Card banao.',
    ],
  },
  USER_MASTER: {
    key: 'USER_MASTER',
    title: 'User Master, Approvals & Module Permissions',
    dostLine:
      'Kaun dekh sakta hai, kaun edit karega aur kaun delete — poori factory ki chabi Admin ke haath mein yahan hai.',
    whatItDoes:
      'Naye Google Sign-In users ko approve karta hai, roles (Admin, Manager, Staff, Operator, QC, Viewer) deta hai, aur har module ke R/W/M/D permissions set karta hai.',
    howToUseSteps: [
      'Pending Approval users ko verify karke active role do.',
      'User Permission tab mein module-wise Read (R), Write (W), Modify (M), Delete (D) set karo.',
    ],
    keyFields: [
      { label: 'R / W / M / D', meaning: 'Read (dekhna), Write (naya banana), Modify (edit), Delete (hatana).', example: 'RWM' },
    ],
    commonMistakes: [
      'Staff ko Read-Only ya Pending chhod dena jab unhe entry karni ho.',
    ],
    samplePrompts: [
      'Kitne users abhi approval ke liye pending hain aur permissions kaise set karein?',
    ],
  },
  CONFIGURATION: {
    key: 'CONFIGURATION',
    title: 'Company Configuration & Financial Masters',
    dostLine:
      'Company ka naam, GSTIN, Bank details, Digital Stamp aur Tax Masters — poore app ki neev yahin se banti hai!',
    whatItDoes:
      'Company profile, Bank info, Authorized Signatory/Seal, Currency rates, Units, GST Tax Slabs aur Account Groups configure karta hai.',
    howToUseSteps: [
      'Company Profile mein address, GSTIN, Bank details aur Digital Signature/Stamp upload karo.',
      'Currency aur Tax Masters update rakho.',
    ],
    keyFields: [
      { label: 'Digital Seal', meaning: 'PO, Quotation aur Certificates par print hone wala stamp & signature.', example: 'Enabled' },
    ],
    commonMistakes: [
      'Bank IFSC/Account No update na rakhna jisse Customer Invoices mein purani detail chhap jaati hai.',
    ],
    samplePrompts: [
      'Company configuration mein kaunsi important detail abhi missing hai?',
    ],
  },
  AI_ASSISTANT: {
    key: 'AI_ASSISTANT',
    title: 'GVPL Dost Command Center & Auto-Fix',
    dostLine:
      'Yahan aapka Dost full power mode mein baitha hai — 100+ AI powers, /commands aur poori factory ka dimaag ek chat mein!',
    whatItDoes:
      'Global AI workspace jahan aap poore plant ka cross-module analysis kar sakte ho, /commands se 108 tools chala sakte ho, Action Preview Cards confirm kar sakte ho aur Auto-Fix chala sakte ho.',
    howToUseSteps: [
      'Neeche "/" type karo ya "108 AI Powers" kholkar koi bhi ready command chuno.',
      'Ya voice/text mein seedha Hinglish mein bolo kya banana ya check karna hai.',
    ],
    keyFields: [
      { label: 'Action Preview Card', meaning: 'AI dwara banaya draft jise aap edit karke 1-click Confirm se Firestore mein save karte ho.', example: 'Create Purchase Indent' },
    ],
    commonMistakes: [
      'Action Card ko bina quantities check kiye Confirm karna — hamesha ek nazar dal lo!',
    ],
    samplePrompts: [
      'Poori factory ka A-to-Z Morning Health Brief sunao aur top 3 actions propose karo.',
    ],
  },
  AI_SETTINGS: {
    key: 'AI_SETTINGS',
    title: 'AI Settings, GVPL Dost Vibe & Keys',
    dostLine:
      'Mere jokes thode kam ya zyada karne hain? Ya naya Gemini key set karna hai? Sab tuning yahan hoti hai!',
    whatItDoes:
      'Personal API Key, Admin Shared Workspace Key, Model selection, Dost Persona Vibe (Funny Hinglish / Hindi / Boss), Humor Level aur Legacy Compatibility flags control karta hai.',
    howToUseSteps: [
      'Personal key ya Admin Workspace key configure karke "Test Gemini Connection" dabao.',
      'Apna pasandida Dost Vibe aur Humor Level chuno.',
    ],
    keyFields: [
      { label: 'Workspace Shared Key', meaning: 'Admin dwara set ki gayi key jo saare staff ko automatic AI power deti hai.', example: 'Active' },
    ],
    commonMistakes: [
      'Key paste karne ke baad Save dabana bhool jaana.',
    ],
    samplePrompts: [
      'Mera current AI model aur key status kya hai?',
    ],
  },
  APP_SETTINGS: {
    key: 'APP_SETTINGS',
    title: 'App Settings, 5 TB Drive Relay & Cloud Backup',
    dostLine:
      'Theme badalni hai, 5 TB Google Drive Relay set karna hai, ya poora JSON backup lena hai? Sab setting yahan safe hai.',
    whatItDoes:
      'Light/Dark theme, Accent Palette, Company 5 TB Drive Relay setup, Cloud Backup/Restore, FY Carry Forward aur Desktop App Update check manage karta hai.',
    howToUseSteps: [
      'Admin Storage tab mein Company 5 TB Drive Relay URL aur Secret set karo.',
      'Time-to-time Full JSON Backup download karke safe rakho.',
    ],
    keyFields: [
      { label: '5 TB Drive Relay', meaning: 'Sabhi staff ki PDF/Photos seedha company ke central Google Drive mein upload karne ka bridge.', example: 'Connected' },
    ],
    commonMistakes: [
      'Apps Script mein "Who has access: Anyone" set kiye bina Relay test karna.',
    ],
    samplePrompts: [
      'App Settings aur 5 TB Drive Relay kaise kaam karta hai explain karo.',
    ],
  },
};

export const VALVE_ERP_GLOSSARY: ValveGlossaryTerm[] = [
  { id: 'heat_no', term: 'Heat Number (Heat / Batch No)', category: 'Traceability', simpleHinglish: 'Casting ya forging kis furnace melt se bani uska Janam-Kundli number. Bina Heat No ke MTC 3.1 invalid maana jaata hai.', technicalNote: 'Links chemical composition & mechanical test reports from foundry/forge to each finished valve serial.' },
  { id: 'mtc_31', term: 'MTC (EN 10204 3.1)', category: 'Quality', simpleHinglish: 'Material Test Certificate — yeh saboot hai ki steel/casting asli grade (jaise CF8M ya WCB) ka hai, duplicate nahi.', technicalNote: 'Certified by manufacturer QA independent of production; mandatory for IBR and process-plant valves.' },
  { id: 'hydro_shell', term: 'Hydrostatic Shell Test', category: 'Testing', simpleHinglish: 'Valve ki body mein 1.5x pressure paani bhar kar check karna ki kahin body phat toh nahi rahi ya paseena (sweating) toh nahi aa raha.', technicalNote: 'API 598 / BS EN 12266-1 body pressure test at 1.5x CWP rating with valve partially open.' },
  { id: 'hydro_seat', term: 'Hydrostatic / Pneumatic Seat Test', category: 'Testing', simpleHinglish: 'Valve band karke check karna ki aage-peechhe se ek boond paani ya hawa ka bubble bhi leak na ho.', technicalNote: 'Closure tightness test at 1.1x max allowable working pressure (liquid) or 6 Bar air under water.' },
  { id: 'ibr', term: 'IBR (Indian Boiler Regulations)', category: 'Compliance', simpleHinglish: 'Boiler aur high-pressure steam lines ke valves ke liye Sarkari Boiler Inspector ka pakka stamp aur Form III-C certificate.', technicalNote: 'Requires IBR-approved foundry MTC, witnessed inspection stages, and Form III-C dispatch dossier.' },
  { id: 'prc', term: 'PRC (Process Route Card)', category: 'Production', simpleHinglish: 'Factory floor par chalne wale batch ka passport — Cutting se Final Testing tak har step is par likha jaata hai.', technicalNote: 'Tracks batch qty, accepted/rejected counts, stage transfers, operator/machine logs, and pending FIR.' },
  { id: 'sop_desk', term: 'SOP Desk', category: 'Production', simpleHinglish: 'Production shuru karne ki khidki — Order demand dekhkar yahan se naya PRC launch hota hai.', technicalNote: 'Converts Sales Orders / MRP demands into scheduled production route cards with heat/batch binding.' },
  { id: 'net_shortage', term: 'MRP Net Shortage Formula', category: 'Planning', simpleHinglish: 'Kitna maal chahiye = (Customer Demand + Min Stock) minus (Haath mein Stock + Banta hua WIP + Aane wala PO).', technicalNote: 'Positive Net Shortage triggers Purchase Indent (RM) or Production PRC (SF/FG) recommendations.' },
  { id: 'grn', term: 'GRN (Goods Receipt Note)', category: 'Store', simpleHinglish: 'Supplier ki gaadi factory gate par aane par storekeeper jo pakki aamad parchi banata hai.', technicalNote: 'Reconciles supplier challan against approved PO, posts lot into Inward Inspection or Stock Location.' },
  { id: 'rgp_nrgp', term: 'RGP vs NRGP Gate Pass', category: 'Store', simpleHinglish: 'RGP matlab jo maal wapas aana hai (jaise machining jobwork). NRGP matlab jo hamesha ke liye bahar gaya (scrap/sale).', technicalNote: 'Returnable Gate Pass tracks expected return dates; Non-Returnable Gate Pass closes outward movement.' },
  { id: 'outsource_challan', term: 'Outsource Jobwork Challan', category: 'Outsource', simpleHinglish: 'Jab hum apna aadha bana maal bahar VMC, Heat Treatment ya Polishing karwane bhejte hain tab ka hisaab.', technicalNote: 'Links directly to PRC qty and tracks vendor OK, Reject, Scrap loss, and Pending return balance.' },
  { id: 'fir', term: 'FIR (Final Inspection Report)', category: 'Quality', simpleHinglish: 'Packing se pehle aakhri checkup — dimension, torque, paint aur hydro test pass hone ke baad hi dispatch ki chutti milti hai.', technicalNote: 'Mandatory sign-off converting PRC Pend QC qty into Dispatchable Finished Stock.' },
  { id: 'ndt', term: 'NDT (RT / UT / MPI / DP / PMI)', category: 'Quality', simpleHinglish: 'Part ko tode bina andar ki crack ya galat metal grade pakadne ke 5 jaadui tests (X-ray, Ultrasound, Dye, Magnet, Alloy gun).', technicalNote: 'Non-Destructive Testing per ASME Sec V/VIII before machining or final release.' },
  { id: 'capa', term: 'CAPA (Corrective & Preventive Action)', category: 'Quality', simpleHinglish: 'Galti kyun hui (Root Cause) aur agli baar dobara na ho iska pakka ilaj likhna.', technicalNote: 'Audit-compliant closure workflow for customer complaints, inward rejections, and shop-floor defects.' },
  { id: 'avl', term: 'AVL (Approved Vendor List)', category: 'Purchase', simpleHinglish: 'Hamare bharosemand suppliers ka report card — kaun time par aur zero-rejection maal deta hai.', technicalNote: 'Scores vendors on On-Time Delivery %, Quality Acceptance %, and Commercial responsiveness.' },
  { id: 'bom', term: 'Valve BOM (Bill of Materials)', category: 'Engineering', simpleHinglish: 'Ek poora valve assemble karne ke liye kaunse parts, fasteners, packing aur gaskets kitni quantity mein lagenge uski list.', technicalNote: 'Multi-level product structure driving MRP child-item demand explosion and standard costing.' },
  { id: 'client_forging', term: 'Client Forging Ledger', category: 'Store', simpleHinglish: 'Jab customer khud apna raw forging dekar bolta hai "is par sirf machining aur valve banakar do", toh uske free-issue maal ka hisaab.', technicalNote: 'Separates customer-owned material inventory from GVPL purchased stock valuation.' },
  { id: 'oee', term: 'OEE (Overall Equipment Effectiveness)', category: 'Dashboard', simpleHinglish: 'Machine apni poori taqat ka kitna % sahi kaam kar rahi hai — Availability x Performance x Quality.', technicalNote: 'Benchmarks shop-floor productivity by penalizing machine downtime and rejection scrap.' },
  { id: 'tpi', term: 'TPI (Third-Party Inspection)', category: 'Quality', simpleHinglish: 'Customer apna alag engineer (jaise Lloyd, TUV, Bureau Veritas) bhejkar hamare saamne testing witness karwata hai.', technicalNote: 'Generates TPI Release Notes and witness records required prior to dispatch invoicing.' },
  { id: 'hsn_sac', term: 'HSN / SAC Code', category: 'Accounts', simpleHinglish: 'Har product aur service ka sarkari GST code (jaise Valves ke liye zyada-tar 8481) jo bill par likhna zaroori hai.', technicalNote: 'Determines GST slab applicability and GSTR-1 HSN summary reporting.' },
  { id: 'irn', term: 'E-Invoice IRN', category: 'Accounts', simpleHinglish: 'GST portal se mila 64-letter ka digital thappa aur QR code — bade B2B invoices ke liye zaroori.', technicalNote: 'Invoice Reference Number generated via NIC IRP before goods movement with E-Way Bill.' },
  { id: 'pdc', term: 'PDC (Post-Dated Cheque)', category: 'Accounts', simpleHinglish: 'Aage ki date wala cheque — expiry/bounce hone se pehle Bank tab mein remind karwata hai.', technicalNote: 'Tracks inward/outward cheque dates, bank clearing status, and reconciliation.' },
  { id: 'tds_tcs', term: 'TDS / TCS', category: 'Accounts', simpleHinglish: 'Bill payment ya sales ke waqt kaata/joda jaane wala Income Tax hissa (e.g. 194C jobwork, 194Q/206C(1H) goods).', technicalNote: 'Recorded on PO/Vouchers and Banking Compliance ledger for quarterly challan filing.' },
  { id: 'rfq', term: 'RFQ (Request for Quotation)', category: 'Purchase', simpleHinglish: 'Order dene se pehle 3-4 suppliers se rate aur delivery time poochne ki parchi.', technicalNote: 'Enables side-by-side price, lead-time, and MOQ comparison before releasing PO.' },
  { id: 'npd', term: 'NPD (New Product Development)', category: 'Engineering', simpleHinglish: 'Customer ne koi naya size ya custom valve maanga toh pehle check karna ki hum bana sakte hain ya nahi aur sample pass karwana.', technicalNote: 'Bridges Sales Enquiry feasibility sign-off, drawing upload, Sample PRC, and Item Master promotion.' },
  { id: 'wcb_cf8m', term: 'WCB vs CF8 / CF8M', category: 'Metallurgy', simpleHinglish: 'WCB matlab Carbon Steel body (sasta aur mazboot, rust lag sakta hai); CF8 = SS304; CF8M = SS316 (corrosive chemicals aur steam ke liye king).', technicalNote: 'ASTM A216 Gr. WCB (carbon steel) vs ASTM A351 CF8/CF8M (austenitic stainless steel castings).' },
];

export const AI_POWER_COMMANDS: AiPowerCommand[] = [
  // 1. Explain & Learning (10)
  { id: 'exp_screen', slash: '/guideline', category: 'Explain & Learning', title: 'Guideline: Active Screen', description: 'Is screen par kya aur kaise karna hai step-by-step guide.', prompt: 'Explain step-by-step what the current active screen does, what the main buttons and fields are, and how to complete the workflow accurately.' },
  { id: 'exp_mistakes', slash: '/mistakes', category: 'Explain & Learning', title: 'Catch Mistakes on Screen', description: 'Is screen ke missing fields, galat numbers ya risks pakdo.', prompt: 'Is active screen ka live data check karo aur batao kya koi field missing hai, koi anomaly hai, ya koi galti hone wali hai. Agar fix possible ho toh Action Preview Card do.', supportsActionCard: true },
  { id: 'exp_morning', slash: '/morning', category: 'Explain & Learning', title: 'Aaj Kya Karna Hai? (Morning Brief)', description: 'Aaj ki top 5 priorities action cards ke saath do.', prompt: 'Good morning! Analyze the live factory data and give me today Top 5 priorities with an Action Card for each critical item.', supportsActionCard: true },
  { id: 'exp_glossary', slash: '/glossary', category: 'Explain & Learning', title: 'Valve Terms Crash Course', description: 'Heat No, MTC, Shell/Seat test, PRC, RGP ek saath.', prompt: 'Explain the 8 essential factory terms (Heat No, MTC, PRC, GRN, Hydro Shell/Seat, Outsource Challan, RGP, Net Shortage) clearly with practical shop-floor examples.' },
  { id: 'exp_sop_flow', slash: '/erp-flow', category: 'Explain & Learning', title: 'Enquiry to Dispatch Full Flow', description: 'GVPL Nexus ERP ka A-to-Z flow map guideline.', prompt: 'Explain the complete GVPL ERP flow step-by-step from Sales Enquiry to NPD, Item BOM, Purchase Indent, GRN, PRC Production, Outsource, Hydro QC, and Packing Dispatch.' },
  { id: 'exp_new_joinee', slash: '/training', category: 'Explain & Learning', title: 'New Staff 2-Minute Training', description: 'Naye operator ya storekeeper ke liye checklist.', prompt: 'Main naya staff hoon — is active module ko chalane ke liye 5-step practical checklist banao aur batao kya galti bilkul nahi karni hai.' },
  { id: 'exp_audit_ready', slash: '/audit-check', category: 'Explain & Learning', title: 'ISO / TPI Audit Readiness', description: 'Check karo kaunse records audit mein phas sakte hain.', prompt: 'Live ERP data dekhkar ISO 9001 / Customer TPI audit ke hisaab se batao kahan documentation, QC, Heat No ya GSTIN missing hai.' },
  { id: 'exp_fy_help', slash: '/fy-guideline', category: 'Explain & Learning', title: 'Financial Year Switch Guideline', description: 'FY filter kaise kaam karta hai aur kab switch karein.', prompt: 'Explain how Financial Year selection (26-27 vs 25-26) in GVPL ERP affects masters and transactions.' },
  { id: 'exp_hindi', slash: '/hindi', category: 'Explain & Learning', title: 'Explain in Pure Simple Hindi', description: 'Active screen ki poori report shuddh aasaan Hindi mein do.', prompt: 'Is screen ka saara data aur karne wale kaam ekdum aasaan shuddh Hindi mein batao.' },
  { id: 'exp_boss_en', slash: '/boss-brief', category: 'Explain & Learning', title: 'Formal English Management Brief', description: 'Director / Client ko bhejne layak crisp English report.', prompt: 'Prepare a formal, boardroom-ready English Executive Summary table from the active screen metrics and open exceptions.' },

  // 2. Navigation & Quick Jump (9)
  { id: 'nav_dash', slash: '/go-dashboard', category: 'Navigation & Quick Jump', title: 'Jump to Dashboard', description: 'Action Card se Dashboard par jao.', prompt: 'Mujhe Dashboard par le chalo aur aaj ke main KPIs batao.', supportsActionCard: true },
  { id: 'nav_purchase', slash: '/go-purchase', category: 'Navigation & Quick Jump', title: 'Open Purchase Indents / PO', description: 'Purchase module mein jump karo.', prompt: 'Purchase Indents aur Open POs check karke mujhe Purchase screen par jaane ka Action Card do.', supportsActionCard: true },
  { id: 'nav_store', slash: '/go-store', category: 'Navigation & Quick Jump', title: 'Open Store & GRN', description: 'Store Stock Register / GRN par jao.', prompt: 'Store ke stock status check karke Store screen kholne ka Action Card do.', supportsActionCard: true },
  { id: 'nav_prod', slash: '/go-prc', category: 'Navigation & Quick Jump', title: 'Open Production SOP / MRP', description: 'Production PRC ya MRP kholo.', prompt: 'Active PRCs review karke Production SOP Desk kholne ka Action Card do.', supportsActionCard: true },
  { id: 'nav_qc', slash: '/go-qc', category: 'Navigation & Quick Jump', title: 'Open Quality & NDT', description: 'QC / Hydrostatic / IBR desk kholo.', prompt: 'Pending QC aur Hydro testing dekhkar Quality module kholne ka Action Card do.', supportsActionCard: true },
  { id: 'nav_qr', slash: '/qr', category: 'Navigation & Quick Jump', title: 'Launch QR / Barcode Lookup', description: 'Universal Thermal QR lookup kholne ka card.', prompt: 'Mujhe Universal QR Lookup modal kholne ka 1-click Action Card do.', supportsActionCard: true },
  { id: 'nav_dark', slash: '/theme', category: 'Navigation & Quick Jump', title: 'Switch Light / Dark Theme', description: 'Theme mode toggle Action Card.', prompt: 'App theme Light ya Dark mein switch karne ka Action Card do.', supportsActionCard: true },
  { id: 'nav_fy', slash: '/switch-fy', category: 'Navigation & Quick Jump', title: 'Switch Financial Year', description: 'FY 26-27 ya 25-26 switch card.', prompt: 'Financial Year switch karne ke liye Action Card (26-27 aur 25-26) do.', supportsActionCard: true },
  { id: 'nav_autofix', slash: '/autofix', category: 'Navigation & Quick Jump', title: 'Run ERP Health & Auto-Fix', description: 'PO-GRN, Stock drift & orphan links repair.', prompt: 'Poore ERP ke data diagnostic issues scan karo aur Auto-Fix kholne/apply karne ka Action Card do.', supportsActionCard: true },

  // 3. Inventory & Store (10)
  { id: 'inv_low', slash: '/low-stock', category: 'Inventory & Store', title: 'Low Stock & Shortage Radar', description: 'Min stock se neeche gaye sabhi items + Indent cards.', prompt: 'Sabhi Low Stock aur Net Shortage items ki table banao aur urgent items ke liye CREATE_PURCHASE_INDENT Action Preview Cards do.', supportsActionCard: true },
  { id: 'inv_dead', slash: '/dead-stock', category: 'Inventory & Store', title: 'Slow / Zero-Movement Stock', description: 'Aise items jinka stock rakha hai par recent movement kam hai.', prompt: 'Store ledger aur Item Master compare karke aise high-stock items batao jin par recent movement kam dikh rahi hai.' },
  { id: 'inv_grn_pend', slash: '/pending-grn', category: 'Inventory & Store', title: 'Pending Inspection GRNs', description: 'Store mein aaye par QC clear nahi hue lots.', prompt: 'Store mein kaunse GRNs abhi inspection ya completion ke liye pending hain unki table banao.' },
  { id: 'inv_grn_draft', slash: '/new-grn', category: 'Inventory & Store', title: 'Draft Store GRN Card', description: '1-click editable GRN Preview Card banao.', prompt: 'Open POs ya active items dekhkar ek Store GRN (LOG_STORE_GRN) Action Preview Card draft karo jise main edit karke confirm kar sakoon.', supportsActionCard: true },
  { id: 'inv_issue_draft', slash: '/issue-rm', category: 'Inventory & Store', title: 'Draft RM / SF Issue Card', description: 'PRC ke liye Raw Material Issue card banao.', prompt: 'Active PRCs ke liye Store RM/SF Issue (LOG_RM_ISSUE) Action Preview Card draft karo with Batch/Location placeholder.', supportsActionCard: true },
  { id: 'inv_rej_draft', slash: '/log-rejection', category: 'Inventory & Store', title: 'Log Store Manual Rejection', description: 'Damaged/rejected stock entry card.', prompt: 'Manual Store Rejection (LOG_MANUAL_REJECTION) ke liye ek editable Action Preview Card banao.', supportsActionCard: true },
  { id: 'inv_out_challan', slash: '/out-challan', category: 'Inventory & Store', title: 'Draft Store Out Challan', description: 'Vendor/Returnable Out Challan card.', prompt: 'Store Out Challan (LOG_OUT_CHALLAN) draft karne ka Action Preview Card banao.', supportsActionCard: true },
  { id: 'inv_item_new', slash: '/new-item', category: 'Inventory & Store', title: 'Create New Item Master Card', description: 'Code, Grade, UOM, HSN ke saath item draft.', prompt: 'Naya Item Master record (CREATE_ITEM_DRAFT) banane ke liye editable Action Preview Card taiyaar karo (Raw Material ya Finish Good).', supportsActionCard: true },
  { id: 'inv_min_stock', slash: '/set-min-stock', category: 'Inventory & Store', title: 'Suggest & Update Min Stock', description: 'Demand ke hisaab se reorder level set karo.', prompt: 'Jin items ka Min Stock 0 hai par demand/usage hai, unke liye suggested Min Stock update (UPDATE_ITEM_MIN_STOCK) Action Card do.', supportsActionCard: true },
  { id: 'inv_missing_hsn', slash: '/missing-hsn', category: 'Inventory & Store', title: 'Audit Missing HSN / Codes / Grade', description: 'Adhoore Item Master records ki safai list.', prompt: 'Item Master mein kaunse items ke Item Code, HSN Code ya Material Grade missing hain unki clean table banao.' },

  // 4. Purchase & Vendor AVL (9)
  { id: 'pur_indent', slash: '/new-indent', category: 'Purchase & Vendor AVL', title: 'Create Purchase Indent Card', description: 'Shortage item ke liye 1-click Indent save.', prompt: 'Top shortage item ke liye CREATE_PURCHASE_INDENT Action Preview Card banao with suggested qty aur remark.', supportsActionCard: true },
  { id: 'pur_rfq', slash: '/new-rfq', category: 'Purchase & Vendor AVL', title: 'Create RFQ Draft Card', description: 'Vendor se rate mangwane ke liye RFQ draft.', prompt: 'Pending Indent ya low stock item ke liye CREATE_RFQ_DRAFT Action Preview Card banao.', supportsActionCard: true },
  { id: 'pur_po', slash: '/new-po', category: 'Purchase & Vendor AVL', title: 'Create Purchase Order Card', description: 'Supplier PO draft Preview Card.', prompt: 'Supplier ke liye CREATE_PO_DRAFT Action Preview Card taiyaar karo jisme vendor, item, qty aur rate edit kar sakein.', supportsActionCard: true },
  { id: 'pur_overdue', slash: '/overdue-po', category: 'Purchase & Vendor AVL', title: 'Overdue PO Follow-Up List', description: 'Delivery date nikal chuke POs + vendor reminder msg.', prompt: 'Saare Open/Overdue POs ki table do aur vendors ko WhatsApp/Email par bhejne ke liye polite-but-strict Hinglish/English follow-up message likho.' },
  { id: 'pur_vendor_risk', slash: '/vendor-score', category: 'Purchase & Vendor AVL', title: 'Vendor Performance & Rejection Risk', description: 'Supplier rejection aur delay ka analysis.', prompt: 'Purchase Orders aur Store GRN/Rejections dekhkar batao kaunse vendors time par aur quality maal de rahe hain.' },
  { id: 'pur_rfq_mail', slash: '/rfq-email', category: 'Purchase & Vendor AVL', title: 'Write Supplier RFQ Email', description: 'Professional RFQ request draft with specs.', prompt: 'Hamare low-stock valve casting/bar material ke liye supplier ko bhejne layak crisp RFQ email/WhatsApp draft likho.' },
  { id: 'pur_negotiate', slash: '/negotiate', category: 'Purchase & Vendor AVL', title: 'Rate Negotiation Script', description: 'Vendor se bhaav-taav karne ke smart points.', prompt: 'Recent Purchase rates dekhkar vendor se rate negotiation aur credit days badhane ke 5 solid Hinglish/English arguments do.' },
  { id: 'pur_party', slash: '/new-vendor', category: 'Purchase & Vendor AVL', title: 'Add New Supplier / Vendor Card', description: 'GSTIN, City, Mobile ke saath Party draft.', prompt: 'Naya Supplier/Vendor add karne ke liye CREATE_PARTY_DRAFT Action Preview Card banao.', supportsActionCard: true },
  { id: 'pur_gst_audit', slash: '/party-gst-audit', category: 'Purchase & Vendor AVL', title: 'Missing Supplier GSTIN Audit', description: 'Account Master mein adhoori party details pakdo.', prompt: 'Account Master mein kin suppliers aur customers ka GSTIN, State ya Mobile number missing hai uski list do.' },

  // 5. Production & SOP (9)
  { id: 'prd_mrp', slash: '/mrp-plan', category: 'Production & SOP', title: 'MRP & PRC Planning Brief', description: 'Sales demand vs stock dekhkar PRC plan karo.', prompt: 'Open Sales Orders aur Item shortages compare karke batao kis product ka naya PRC turant plan karna chahiye aur PLAN_PRC_ORDER Action Card do.', supportsActionCard: true },
  { id: 'prd_new_prc', slash: '/new-prc', category: 'Production & SOP', title: 'Plan New PRC Card', description: 'Product, Qty, Target Date ke saath PRC draft.', prompt: 'Naya Production PRC release karne ke liye PLAN_PRC_ORDER Action Preview Card banao.', supportsActionCard: true },
  { id: 'prd_stage', slash: '/log-stage', category: 'Production & SOP', title: 'Log Production Stage Qty', description: 'PRC stage OK / Reject qty record card.', prompt: 'Active PRC ke current stage ko aage badhane ke liye LOG_PRODUCTION_STAGE Action Preview Card taiyaar karo.', supportsActionCard: true },
  { id: 'prd_stuck', slash: '/bottleneck', category: 'Production & SOP', title: 'Shop-Floor Bottleneck Detector', description: 'Kis stage par sabse zyada PRCs atki hain?', prompt: 'Saare active PRCs analyze karke batao kis manufacturing stage par sabse zyada batch jama hain aur kaise clear karein.' },
  { id: 'prd_delayed', slash: '/delayed-prc', category: 'Production & SOP', title: 'Delayed & On-Hold PRC Alert', description: 'Target date miss kar rahi PRCs ki action list.', prompt: 'Target date miss karne wali ya ON_HOLD PRCs ki table do aur Team Chat alert bhejne ka Action Card banao.', supportsActionCard: true },
  { id: 'prd_bom_check', slash: '/bom-calc', category: 'Production & SOP', title: 'Batch Material Requirement Helper', description: 'X quantity valve banane mein kitna RM lagega.', prompt: 'Active PRCs ya selected Finish Good ke liye rough Bill of Materials aur fastener/casting requirement estimate explain karo.' },
  { id: 'prd_shift_target', slash: '/shift-target', category: 'Production & SOP', title: 'Today Shift Production Target', description: 'Shop-floor board ke liye shift target note.', prompt: 'Active PRCs ke hisaab se aaj ke A/B shift operators ke liye clear shift target brief banao.' },
  { id: 'prd_route_explain', slash: '/route-guide', category: 'Production & SOP', title: 'Machining & Assembly SOP Guide', description: 'Valve manufacturing stages ka order guideline.', prompt: 'Casting inward se Cutting, Ruff/Finish Machining, Drilling, NDT, Assembly aur Testing tak SOP route explain karo.' },
  { id: 'prd_rejection_reduce', slash: '/scrap-control', category: 'Production & SOP', title: 'Rejection & Rework Control Plan', description: 'High-rejection PRCs par practical fixes.', prompt: 'PRCs aur QC records mein jahan rejection zyada hai unka root-cause analysis aur 4 practical shop-floor tips do.' },

  // 6. Outsource Jobwork (7)
  { id: 'out_pend', slash: '/pending-outsource', category: 'Outsource Jobwork', title: 'Pending Outsource Aging', description: 'Vendor-wise pending jobwork challans table.', prompt: 'Sabhi Pending Outsource Challans ko vendor aur process ke hisaab se table mein dikhao aur follow-up priority batao.' },
  { id: 'out_new', slash: '/new-outsource', category: 'Outsource Jobwork', title: 'Create Outsource Challan Card', description: 'PRC jobwork bahar bhejne ka draft card.', prompt: 'Active PRC ke liye CREATE_OUTSOURCE_CHALLAN Action Preview Card banao.', supportsActionCard: true },
  { id: 'out_followup', slash: '/vendor-followup', category: 'Outsource Jobwork', title: 'Jobwork Vendor Reminder Msg', description: 'Vendor ko call/WhatsApp par bolne ki script.', prompt: 'Pending Outsource Challans ke vendors ko bhejne ke liye polite Hinglish WhatsApp reminder message taiyaar karo.' },
  { id: 'out_wt_loss', slash: '/weight-loss', category: 'Outsource Jobwork', title: 'Weight & Scrap Reconciliation', description: 'Outsource return mein turning/scrap check.', prompt: 'Outsource challans mein Bheja Weight vs Wapas Weight aur Scrap accounting kaise check karni hai explain karo.' },
  { id: 'out_balance', slash: '/reconcile-outsource', category: 'Outsource Jobwork', title: 'PRC vs Outsource Sync Audit', description: 'Kahin challan aur PRC qty mismatch toh nahi?', prompt: 'Check karo ki active PRCs aur Outsource Challans ke beech quantity mismatch ya stuck pending balance toh nahi hai.' },
  { id: 'out_process_cost', slash: '/jobwork-cost', category: 'Outsource Jobwork', title: 'Process Rate & Cost Summary', description: 'Process-wise jobwork spend breakdown.', prompt: 'Outsource challans mein kis process (VMC, Heat Treatment, Polishing, RT) par kitna kharch ho raha hai table do.' },
  { id: 'out_vendor_split', slash: '/vendor-load', category: 'Outsource Jobwork', title: 'Vendor Workload Balance', description: 'Kis ek vendor par zyada load dala hai?', prompt: 'Outsource workload kis vendor ke paas sabse zyada pending hai batao taaki dusre vendor ko divert kar sakein.' },

  // 7. Quality, NDT & IBR (9)
  { id: 'qc_pend', slash: '/pending-qc', category: 'Quality, NDT & IBR', title: 'Pending Inward & FIR Queue', description: 'Inspection ka intezaar kar rahe GRNs & PRCs.', prompt: 'Kitne Store GRNs aur Production PRCs (FIR) abhi QC ke liye pending hain unki priority list do.' },
  { id: 'qc_log', slash: '/log-qc', category: 'Quality, NDT & IBR', title: 'Log QC / Line Inspection Card', description: 'Inspected / Accepted / Rejected entry card.', prompt: 'QC Inspection record (LOG_QC_INSPECTION) banane ke liye Action Preview Card draft karo.', supportsActionCard: true },
  { id: 'qc_hydro', slash: '/log-hydro', category: 'Quality, NDT & IBR', title: 'Log Hydrostatic Test Card', description: 'Shell Bar, Seat Bar & Hold Time entry card.', prompt: 'Hydrostatic Shell/Seat Pressure Test (LOG_HYDRO_TEST) record karne ke liye Action Preview Card taiyaar karo.', supportsActionCard: true },
  { id: 'qc_holds', slash: '/qc-holds', category: 'Quality, NDT & IBR', title: 'FAIL & HOLD Lots Analysis', description: 'Ruke hue lots aur CAPA recommendations.', prompt: 'Sabhi FAIL aur HOLD QC reports ka table banao aur har failure ke liye practical CAPA action suggest karo.' },
  { id: 'qc_ibr', slash: '/ibr-guide', category: 'Quality, NDT & IBR', title: 'IBR Dossier & MTC Checklist', description: 'Boiler valve dispatch se pehle kya check karein.', prompt: 'IBR valve order ke liye Heat No, MTC 3.1, Form III-C aur witnessed testing checklist explain karo.' },
  { id: 'qc_api598', slash: '/api598', category: 'Quality, NDT & IBR', title: 'API 598 Test Pressure & Hold Coach', description: 'Valve size aur rating ke hisaab se test guide.', prompt: 'API 598 ke hisaab se Shell test, Backseat test, High-pressure closure aur Low-pressure pneumatic test kaise aur kitni der karte hain explain karo.' },
  { id: 'qc_ndt_pick', slash: '/ndt-guide', category: 'Quality, NDT & IBR', title: 'NDT Method Selector (RT/UT/MPI/DP)', description: 'Surface vs internal crack ke liye kaunsa test?', prompt: 'Radiography (RT), Ultrasonic (UT), Magnetic Particle (MPI), Dye Penetrant (DP) aur PMI kab aur kis metal par use hota hai step-by-step explain karo.' },
  { id: 'qc_tpi_prep', slash: '/tpi-prep', category: 'Quality, NDT & IBR', title: 'Customer TPI Visit Checklist', description: 'Inspector aane se pehle 10-point preparation.', prompt: 'Customer TPI (Third Party Inspection) aane se pehle calibration gauges, MTC, hydro bench aur drawings ke 10 check-points do.' },
  { id: 'qc_calib', slash: '/gauge-check', category: 'Quality, NDT & IBR', title: 'Gauge Calibration Reminder', description: 'Vernier, Micrometer aur Pressure Gauge checks.', prompt: 'Quality & Calibration compliance mein kin gauges ki due date aa rahi hai aur audit mein kya dekha jaata hai batao.' },

  // 8. Maintenance & PM (8)
  { id: 'mnt_down', slash: '/downtime', category: 'Maintenance & PM', title: 'Machine Downtime Pareto', description: 'Kaunsi machine sabse zyada baar band hui?', prompt: 'Machine Downtime records analyze karke batao kis machine aur kis root cause (Mechanical/Electrical/Tooling) se sabse zyada minutes waste hue.' },
  { id: 'mnt_log', slash: '/log-breakdown', category: 'Maintenance & PM', title: 'Log Machine Breakdown Card', description: '1-click breakdown entry Preview Card.', prompt: 'Machine Breakdown record (LOG_MACHINE_BREAKDOWN) karne ke liye Action Preview Card taiyaar karo.', supportsActionCard: true },
  { id: 'mnt_pm', slash: '/schedule-pm', category: 'Maintenance & PM', title: 'Schedule Preventive PM Card', description: 'Weekly/Monthly service schedule draft.', prompt: 'Machine Preventive Maintenance schedule (SCHEDULE_PM_TASK) karne ke liye Action Preview Card banao.', supportsActionCard: true },
  { id: 'mnt_due', slash: '/due-pm', category: 'Maintenance & PM', title: 'Due & Overdue PM Alerts', description: 'Pending preventive maintenance ki list.', prompt: 'Kaunsi machines ka Preventive Maintenance DUE ya PLANNED hai aur abhi complete nahi hua unki list do.' },
  { id: 'mnt_checklist', slash: '/cnc-check', category: 'Maintenance & PM', title: 'CNC / VMC Daily 5-Point Check', description: 'Subah machine chalu karne se pehle check.', prompt: 'CNC aur VMC operators ke liye subah shift start par 5-point coolant, chuck pressure, lube oil aur vibration check list do.' },
  { id: 'mnt_spares', slash: '/spare-audit', category: 'Maintenance & PM', title: 'Critical Spares Stock Alert', description: 'Bearings, belts, fuses stock check.', prompt: 'Consumables aur Maintenance spares mein kaunse items low stock par hain check karo aur Indent suggest karo.', supportsActionCard: true },
  { id: 'mnt_mttr', slash: '/oee-boost', category: 'Maintenance & PM', title: 'Boost Shop-Floor OEE Plan', description: 'Downtime kam karke output badhane ke tips.', prompt: 'Current downtime aur OEE dekhkar 5 practical tips do jisse Rajkot machine shop mein bina naye kharch ke production bade.' },
  { id: 'mnt_safety', slash: '/safety-talk', category: 'Maintenance & PM', title: '5-Minute Floor Safety Briefing', description: 'Grinding, lifting aur hydro test safety rules.', prompt: 'Aaj ki shop-floor safety toolbox talk ke liye 6 zaroori points Hinglish mein likho (PPE, hydro shield, crane sling).' },

  // 9. Sales, CRM & Dispatch (10)
  { id: 'sls_enq', slash: '/new-enquiry', category: 'Sales, CRM & Dispatch', title: 'Create Sales Enquiry Card', description: 'Customer enquiry 1-click preview draft.', prompt: 'Nayi Sales Enquiry (CREATE_SALES_ENQUIRY) record karne ke liye editable Action Preview Card banao.', supportsActionCard: true },
  { id: 'sls_quot', slash: '/new-quote', category: 'Sales, CRM & Dispatch', title: 'Create Quotation Draft Card', description: 'Customer quotation preview draft.', prompt: 'Sales Quotation (CREATE_QUOTATION_DRAFT) banane ke liye Action Preview Card taiyaar karo.', supportsActionCard: true },
  { id: 'sls_crm', slash: '/crm-followup', category: 'Sales, CRM & Dispatch', title: 'Log CRM Call Follow-Up Card', description: 'Quotation follow-up reminder draft.', prompt: 'Customer Quotation follow-up (LOG_CRM_FOLLOWUP) log karne ke liye Action Preview Card banao.', supportsActionCard: true },
  { id: 'sls_warranty', slash: '/warranty-ticket', category: 'Sales, CRM & Dispatch', title: 'Log Customer Service/Warranty', description: 'Site complaint / service ticket draft.', prompt: 'Customer Warranty / Service ticket (LOG_WARRANTY_TICKET) log karne ke liye Action Preview Card banao.', supportsActionCard: true },
  { id: 'sls_overdue', slash: '/overdue-orders', category: 'Sales, CRM & Dispatch', title: 'Overdue Sales Orders & Dispatch', description: 'Late delivery risk wale orders table.', prompt: 'Open Sales Orders mein kaunse orders ki delivery date paas hai ya nikal gayi hai, aur dispatch status kya hai table do.' },
  { id: 'sls_quote_mail', slash: '/quote-cover', category: 'Sales, CRM & Dispatch', title: 'Draft Quotation Cover Email', description: 'Customer ko bhejne ke liye classy email.', prompt: 'Ghanshyam Valves Pvt. Ltd. ki taraf se customer ko Quotation bhejne ka polite, confident aur crisp cover email likho.' },
  { id: 'sls_delay_msg', slash: '/delay-update', category: 'Sales, CRM & Dispatch', title: 'Polite Dispatch Update Message', description: 'Order delay hone par bharosa banaye rakhne wala msg.', prompt: 'Agar kisi order mein testing ya machining se 2-3 din ka delay ho raha ho toh customer ko bhejne ke liye respectful aur reassuring WhatsApp/Email update likho.' },
  { id: 'sls_win_rate', slash: '/conversion', category: 'Sales, CRM & Dispatch', title: 'Enquiry to Order Conversion Audit', description: 'Kitni enquiries SO mein badli aur kahan drop hui?', prompt: 'Sales Enquiries, Quotations aur Sales Orders compare karke conversion analysis aur pending follow-ups batao.' },
  { id: 'sls_dispatch_ready', slash: '/dispatch-plan', category: 'Sales, CRM & Dispatch', title: 'Today Dispatch & Packing Plan', description: 'Ready PRCs aur pending Delivery Challans.', prompt: 'Kaunse orders aur finished PRCs packing/dispatch ke liye ready hain aur box/LR check kya pending hai batao.' },
  { id: 'sls_new_cust', slash: '/new-customer', category: 'Sales, CRM & Dispatch', title: 'Add New Customer Card', description: 'Customer GSTIN, City, Credit days draft.', prompt: 'Naya Customer Account Master mein add karne ke liye CREATE_PARTY_DRAFT Action Preview Card banao.', supportsActionCard: true },

  // 10. Accounts, GST & Payroll (8)
  { id: 'acc_voucher', slash: '/new-voucher', category: 'Accounts, GST & Payroll', title: 'Draft Finance / Expense Voucher', description: 'Payment, Receipt ya Expense entry card.', prompt: 'Finance / Expense Voucher (CREATE_FINANCE_VOUCHER_DRAFT) log karne ke liye Action Preview Card taiyaar karo.', supportsActionCard: true },
  { id: 'acc_gst_guide', slash: '/gst-check', category: 'Accounts, GST & Payroll', title: 'CGST+SGST vs IGST Rules', description: 'Gujarat (24) vs Outside state GST checker.', prompt: 'PO aur Sales Invoices mein kab CGST+SGST (Local) aur kab IGST (Interstate) ya Export LUT lagta hai with Rajkot example explain karo.' },
  { id: 'acc_tds_guide', slash: '/tds-check', category: 'Accounts, GST & Payroll', title: 'TDS Sections Quick Reference', description: '194C, 194J, 194Q kab aur kitna % katega.', prompt: 'Jobwork (194C), Technical/Calibration (194J) aur Goods purchase (194Q) par TDS kab aur kitna kat-ta hai step-by-step explain karo.' },
  { id: 'acc_einvoice', slash: '/einvoice-help', category: 'Accounts, GST & Payroll', title: 'E-Invoice & E-Way Bill Checklist', description: 'Dispatch bill par IRN aur distance check.', prompt: 'Tax Invoice dispatch karne se pehle E-Invoice IRN, E-Way Bill distance (km) aur HSN check ki 6-step list do.' },
  { id: 'acc_stock_val', slash: '/stock-value', category: 'Accounts, GST & Payroll', title: 'Inventory Valuation Breakdown', description: 'Raw vs Semi vs Finish stock paisa kitna atka hai.', prompt: 'Item Master ki current stock quantities aur unit price dekhkar category-wise estimated inventory value table banao.' },
  { id: 'acc_po_spend', slash: '/spend-summary', category: 'Accounts, GST & Payroll', title: 'Vendor-Wise Purchase Spend', description: 'Kis supplier ko kitne ka PO diya gaya.', prompt: 'Purchase Orders dekhkar top vendors aur unka total net order value table mein dikhao.' },
  { id: 'acc_payroll_guide', slash: '/payroll-help', category: 'Accounts, GST & Payroll', title: 'Payroll, Upad & OT Guide', description: 'Salary slip, advance aur overtime calculation guide.', prompt: 'Accounts module mein Employee Payroll Slip, Advance/Upad deduction aur Overtime calculate karne ka step-by-step tareeka explain karo.' },
  { id: 'acc_credit', slash: '/credit-control', category: 'Accounts, GST & Payroll', title: 'Party Credit & Payment Hygiene', description: 'High credit days wale customers check.', prompt: 'Account Master mein credit days aur high-value open Sales Orders dekhkar cashflow follow-up suggestions do.' },

  // 11. Team, Shifts & Audits (8)
  { id: 'tm_chat_send', slash: '/announce', category: 'Team, Shifts & Audits', title: 'Draft Team Chat Broadcast', description: 'Channel par bhejne se pehle preview & confirm.', prompt: 'Aaj ke urgent production/store updates par Team Chat mein post karne ke liye SEND_TEAM_CHAT_MESSAGE Action Preview Card banao.', supportsActionCard: true },
  { id: 'tm_att_log', slash: '/attendance', category: 'Team, Shifts & Audits', title: 'Log Shift Attendance Card', description: 'Employee Present/Late/Overtime entry card.', prompt: 'Operator ya staff ki daily Shift Attendance (LOG_SHIFT_ATTENDANCE) record karne ke liye Action Preview Card banao.', supportsActionCard: true },
  { id: 'tm_handover', slash: '/handover', category: 'Team, Shifts & Audits', title: 'Shift Handover Note Generator', description: 'Day shift se Night shift ke liye pakka summary.', prompt: 'Active PRCs, Machine breakdowns aur Pending QC dekhkar Night/Next shift supervisor ke liye crisp Shift Handover Note likho.' },
  { id: 'tm_users', slash: '/pending-users', category: 'Team, Shifts & Audits', title: 'Pending User Approvals & Roles', description: 'Naye join hue staff ki access status check.', prompt: 'User Master mein kitne members pending approval, online ya read-only hain unki summary table do.' },
  { id: 'tm_ot_audit', slash: '/ot-summary', category: 'Team, Shifts & Audits', title: 'Overtime & Absenteeism Check', description: 'Shift attendance aur OT hours summary.', prompt: 'Shift Attendance logs se department-wise Present, Late, Absent aur Overtime hours ka summary table do.' },
  { id: 'tm_drive_help', slash: '/drive-relay', category: 'Team, Shifts & Audits', title: '5 TB Drive Relay Setup Help', description: 'Sabhi staff ki files admin drive mein kaise jayein.', prompt: 'Explain clearly how the Company 5 TB Drive Relay works and what staff should verify so PDFs and photos upload without 403 errors.' },
  { id: 'tm_sync_health', slash: '/cloud-health', category: 'Team, Shifts & Audits', title: 'Cloud Sync & Backup Check', description: 'Database sync, diagnostic alerts & backup tips.', prompt: 'Live workspace records aur diagnostics dekhkar batao kya saare collections healthy hain ya koi Auto-Fix run karna chahiye.' },
  { id: 'tm_role_sop', slash: '/role-duties', category: 'Team, Shifts & Audits', title: 'Department Daily Duty Chart', description: 'Store, Purchase, Production, QC ke roz ke kaam.', prompt: 'Har department (Store, Purchase, Production, QC, Maintenance, Dispatch) ke liye roz subah-shaam ke 3 golden ERP rules banao.' },

  // 12. Vision, Voice & Dost Fun (10)
  { id: 'vis_slip', slash: '/scan-slip', category: 'Vision, Voice & Dost Fun', title: 'Slip / Challan Photo to ERP Card', description: 'Attach photo -> AI fields nikal kar Action Card dega.', prompt: 'Is attached photo/slip/challan/note ko dhyan se padho: Vendor/Party, Item Name, Quantity, Heat/Batch No, Date aur Rate extract karke table dikhao aur sahi Action Preview Card (GRN / Indent / QC / Breakdown) banao.', supportsActionCard: true },
  { id: 'vis_mtc', slash: '/scan-mtc', category: 'Vision, Voice & Dost Fun', title: 'MTC / Test Report Photo Reader', description: 'Attach MTC photo -> Grade, Heat No & Spec check.', prompt: 'Is attached MTC / inspection report photo se Heat Number, Material Grade, Chemical/Mechanical values aur Standard Spec extract karke check karo sab pass hai ya koi discrepancy hai.' },
  { id: 'vis_defect', slash: '/scan-defect', category: 'Vision, Voice & Dost Fun', title: 'Valve Defect / Rejection Photo Check', description: 'Crack, porosity ya machining burr analyze karo.', prompt: 'Is attached valve/casting defect photo ko analyze karke probable defect type (porosity, blowhole, tool chatter, leakage), possible root cause aur LOG_MANUAL_REJECTION / LOG_QC_INSPECTION Action Card suggest karo.', supportsActionCard: true },
  { id: 'vis_invoice', slash: '/scan-bill', category: 'Vision, Voice & Dost Fun', title: 'Supplier Bill / Invoice Extractor', description: 'Bill photo se GSTIN, Invoice No, Qty & Total nikalo.', prompt: 'Is attached bill/invoice image se Supplier Name, GSTIN, Invoice No, Date, Item Qty aur Taxable/Net Amount extract karke table aur LOG_STORE_GRN ya CREATE_FINANCE_VOUCHER_DRAFT Action Card banao.', supportsActionCard: true },
  { id: 'fun_roast', slash: '/roast-data', category: 'Vision, Voice & Dost Fun', title: 'Funny Audit of Messy Data', description: 'Dost pyaar se factory ke adhoore data par mazaak aur fix dega.', prompt: 'Dost mode ON! Is screen ya poore ERP mein jo adhoore fields, pending kaam ya bhooli hui entries hain un par halka-phulka funny Hinglish banter maaro aur saath mein solve karne ke Action Cards do.', supportsActionCard: true },
  { id: 'fun_chai', slash: '/chai-break', category: 'Vision, Voice & Dost Fun', title: '30-Sec Chai Break Factory Trivia', description: 'Kaam ke beech ek mast Rajkot valve joke + smart tip.', prompt: 'Ek chhota sa funny Rajkot manufacturing / valve shop-floor joke sunao aur saath hi is active ERP screen ke liye ek super-useful pro shortcut tip do!' },
  { id: 'fun_motivate', slash: '/josh', category: 'Vision, Voice & Dost Fun', title: 'Shift Josh & Team Pep Talk', description: 'Pressure wale din ke liye friendly Hinglish boost.', prompt: 'Aaj factory mein kaafi pressure hai — Dost style mein ek energetic, funny aur dil se Team GVPL ke liye short Hinglish pep talk likho.' },
  { id: 'fun_translate_en', slash: '/to-english', category: 'Vision, Voice & Dost Fun', title: 'Hinglish to Formal English', description: 'Apne rough Hinglish thought ko classy client English banao.', prompt: 'Mere agle message ya upar diye text ko ekdum polished, polite aur professional business English mein convert karo (no emojis).' },
  { id: 'fun_translate_hi', slash: '/to-hindi', category: 'Vision, Voice & Dost Fun', title: 'Technical Note Simplifier', description: 'Kisi bhi mushkil technical note ko aasaan bhasha mein explain karo.', prompt: 'Active screen ke technical data ya jargon ko ekdum aasaan aur clear language mein translate karke explain karo.' },
  { id: 'fun_voice_ready', slash: '/sunao-brief', category: 'Vision, Voice & Dost Fun', title: 'Hands-Free Audio Summary', description: 'Sunao button ke liye short bolne layak summary.', prompt: 'Give a crisp 4-line spoken summary of this screen without tables or markdown symbols so it sounds natural when read aloud.' },
];

export function resolveModuleExplainGuide(
  destination: ErpDestination,
  subSection?: string
): ErpModuleExplainGuide {
  const cleanSub = (subSection || '').trim().toUpperCase();
  if (cleanSub) {
    const exactKey = `${destination}:${cleanSub}`;
    if (MODULE_EXPLAIN_GUIDES[exactKey]) {
      return MODULE_EXPLAIN_GUIDES[exactKey];
    }
  }
  return MODULE_EXPLAIN_GUIDES[destination] || MODULE_EXPLAIN_GUIDES.DASHBOARD;
}

export function buildAllGuidesCompactReference(): string {
  return Object.values(MODULE_EXPLAIN_GUIDES)
    .map((g) => `${g.key}: ${g.title} — ${g.whatItDoes}`)
    .join('\n');
}
