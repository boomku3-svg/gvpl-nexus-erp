package com.example.data

enum class AiPersonaVibe(val label: String, val shortLabel: String) {
    FUNNY_DOST("GVPL Dost (Funny Hinglish)", "Dost Hinglish"),
    SIMPLE_HINDI("Simple Hindi Guide", "Simple Hindi"),
    EXECUTIVE("Boss Executive Brief", "Boss Brief")
}

enum class AiHumorLevel(val label: String) {
    PLAYFUL("Playful Jokes"),
    SUBTLE("Light Wit"),
    OFF("Serious Only")
}

data class GuideFieldNote(
    val label: String,
    val meaning: String,
    val example: String
)

data class ErpModuleExplainGuide(
    val key: String,
    val title: String,
    val dostLine: String,
    val whatItDoes: String,
    val howToUseSteps: List<String>,
    val keyFields: List<GuideFieldNote>,
    val commonMistakes: List<String>,
    val samplePrompts: List<String>
)

data class ValveGlossaryTerm(
    val id: String,
    val term: String,
    val category: String,
    val simpleHinglish: String,
    val technicalNote: String
)

data class AiPowerCommand(
    val id: String,
    val slash: String,
    val category: String,
    val title: String,
    val description: String,
    val prompt: String,
    val supportsActionCard: Boolean = false
)

object AiKnowledgeCatalog {

    val commandCategories: List<String> = listOf(
        "Explain & Learning",
        "Navigation & Quick Jump",
        "Inventory & Store",
        "Purchase & Vendor AVL",
        "Production & SOP",
        "Outsource Jobwork",
        "Quality, NDT & IBR",
        "Maintenance & PM",
        "Sales, CRM & Dispatch",
        "Accounts, GST & Payroll",
        "Team, Shifts & Audits",
        "Vision, Voice & Dost Fun"
    )

    val moduleExplainGuides: Map<String, ErpModuleExplainGuide> = mapOf(
        "DASHBOARD" to ErpModuleExplainGuide(
            key = "DASHBOARD",
            title = "GVPL Executive Dashboard",
            dostLine = "Namaste Boss! Yeh aapke poore factory ka X-ray hai — subah chai ke saath 30 second mein sab dikh jaata hai.",
            whatItDoes = "Dashboard poore plant ki live health dikhata hai: open Sales Orders, low-stock items, Production PRC stages, OEE aur Defect rate.",
            howToUseSteps = listOf(
                "Upar KPI cards dekho — Red ya Amber number matlab turant dhyan dena hai.",
                "Kisi bhi KPI card ya Quick Action chip par tap karke seedha us module mein jao.",
                "Neeche Smart Alerts aur Delayed Dispatch list check karke subah ki priority set karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Net Shortage", "Order demand + Min Stock minus (Stock + WIP + Open PO).", "+20 matlab 20 pcs aur mangwane ya banane padenge."),
                GuideFieldNote("OEE %", "Machine availability aur quality output ka combined score.", "82% badhiya hai, 60% se neeche breakdown check karo."),
                GuideFieldNote("Delay Dispatches", "Orders jinki target date nikal chuki hai par DC abhi pending hai.", "Sales -> Monitor mein follow-up karein.")
            ),
            commonMistakes = listOf(
                "Galat Financial Year select rakhna — top bar mein FY 26-27 ya 25-26 check karo.",
                "Min Stock 0 chhod dena — warna reorder alert time par nahi milega."
            ),
            samplePrompts = listOf(
                "Aaj subah sabse pehle mujhe kya 3 kaam niptaane chahiye?",
                "Dashboard ke red alerts aur urgent bottlenecks ko explain karo."
            )
        ),
        "ITEM_MASTER" to ErpModuleExplainGuide(
            key = "ITEM_MASTER",
            title = "Item Master & 6-Tab Engineering Workbench",
            dostLine = "Yahan factory ka har part, valve, casting aur bolt rehta hai — naam sahi rakho toh poora ERP makkhan chalega!",
            whatItDoes = "Finish Goods, Semi-Finish, Raw Material, Consumable, Packing aur Valve BOM/Drawings ko store karta hai with 6-Tab Workbench & Inspection PDF.",
            howToUseSteps = listOf(
                "Category tabs chuno: Finish Goods, Raw Material, Semi Finish, Valve BOM.",
                "+ Add Item dabakar Item Code, Grade (CF8M/WCB), UOM aur HSN bharo.",
                "Kisi bhi item par tap karke 6-Tab Workbench (BOM, Drawings, Inspection PDF, Stock, History, QR) kholo."
            ),
            keyFields = listOf(
                GuideFieldNote("Item Code", "Unique part number jo QR aur PO mein use hota hai.", "GV-GV2-CF8M-150"),
                GuideFieldNote("Material Grade", "Casting/forging alloy specification.", "ASTM A351 CF8M, WCB, SS 316"),
                GuideFieldNote("Min Stock Qty", "Safety stock level jiske neeche MRP alert bajta hai.", "25 NOS")
            ),
            commonMistakes = listOf(
                "Ek hi item ko do alag spelling se banana.",
                "HSN Code ya GST % khali chhod dena."
            ),
            samplePrompts = listOf(
                "Kaunse items mein HSN Code, Item Code ya Grade missing hai?",
                "Naya Item Master draft karne ka Action Preview Card banao."
            )
        ),
        "PURCHASE" to ErpModuleExplainGuide(
            key = "PURCHASE",
            title = "Purchase Suite (Indent -> RFQ -> PO -> Vendor AVL)",
            dostLine = "Sahi daam, sahi vendor aur time par maal — Purchase module aapki jeb aur line dono bachata hai!",
            whatItDoes = "Material mangwane ka poora cycle chalata hai: Indent -> RFQ rate comparison -> Approved PO -> Vendor AVL Scorecard.",
            howToUseSteps = listOf(
                "Stock kam hai toh pehle Purchase Indent banao (ya AI Dost se 1-tap draft banwao).",
                "Indent se RFQ banakar vendors ke rates compare karo.",
                "Best vendor par PO approve karo taaki Store mein GRN ho sake."
            ),
            keyFields = listOf(
                GuideFieldNote("Indent", "Store/Production ki internal demand parchi.", "IND-26-0041"),
                GuideFieldNote("Pending Qty", "Order Qty minus Store mein receive hua GRN Qty.", "Order 100 - Rec 60 = 40 Pending"),
                GuideFieldNote("AVL Scorecard", "Approved Vendor List delivery aur quality rating.", "Grade A Vendor")
            ),
            commonMistakes = listOf(
                "Bina PO approve kiye Store GRN dhoondhna.",
                "CGST+SGST vs IGST galat select karna."
            ),
            samplePrompts = listOf(
                "Kaunse POs overdue hain aur kaunsa Indent urgent PO mein convert hona chahiye?",
                "Low stock items ke liye Purchase Indent Preview Cards banao."
            )
        ),
        "STORE" to ErpModuleExplainGuide(
            key = "STORE",
            title = "Store & Inventory Control (GRN, Batch/Location & QR)",
            dostLine = "Store mein ek nut-bolt bhi bina entry ke idhar-udhar hua toh Dost pakad lega! Heat Number aur Location sab track hota hai.",
            whatItDoes = "GRN inward, RM/SF Issue with Location/Batch QR scan, Tool Issue, Inspection, Rejection, Out Challan, Client Forging, Gate RGP/NRGP aur Audit manage karta hai.",
            howToUseSteps = listOf(
                "Maal gate par aaye toh GRN mein PO select karke Qty, Location/Rack aur Heat/Batch No bharo.",
                "Production ko dete waqt RM/SF Issue mein Location/Batch table ya Live QR scan se batch chuno.",
                "Damaged maal ke liye Manual Rejection ya Vendor return par Out Challan dalo."
            ),
            keyFields = listOf(
                GuideFieldNote("Heat / Batch No", "Foundry melt traceability ID jo MTC se match hoti hai.", "HT-8841-CF8M"),
                GuideFieldNote("Location / Rack", "Godown rack ya bay code.", "RACK-A2 / BAY-04"),
                GuideFieldNote("Returnable (RGP)", "Jo maal kaam ke baad wapas factory aana hai.", "Jobwork machining body")
            ),
            commonMistakes = listOf(
                "Heat/Batch No khali chhodna — QC aur IBR certificate mein problem hoti hai.",
                "Inspection pending GRN ko final usable stock maan lena."
            ),
            samplePrompts = listOf(
                "Pending inspection GRNs aur low batch stock check karo.",
                "Store RM Issue aur GRN step-by-step explain karo."
            )
        ),
        "PRODUCTION" to ErpModuleExplainGuide(
            key = "PRODUCTION",
            title = "Production Control (MRP, SOP Desk, PRC & QR Log)",
            dostLine = "Yahan kacha casting chamakta hua finished valve banta hai! Har PRC ka stage aur rejection yahin track hota hai.",
            whatItDoes = "Order Demand se MRP nikalta hai, SOP Desk se PRC release karta hai, aur Production Log / QR scan se har operation record karta hai.",
            howToUseSteps = listOf(
                "MRP tab dekhkar pata lagao kis Sales Order ke liye PRC banana zaroori hai.",
                "SOP Desk se Product, Qty, Batch/Heat No aur route chunkar PRC release karo.",
                "Operators har stage ki OK/Rejected qty log karein."
            ),
            keyFields = listOf(
                GuideFieldNote("PRC No", "Process Route Card — batch ka shop-floor passport.", "PRC-26-0118"),
                GuideFieldNote("Current Stage", "Batch abhi kis machine/operation par hai.", "Finish Machining -> Line Inspection"),
                GuideFieldNote("Pend QC Qty", "Final Inspection (FIR) ke liye ready qty.", "15 NOS")
            ),
            commonMistakes = listOf(
                "Stage OK qty total PRC qty se zyada dalna.",
                "Rejection reason code chhod dena."
            ),
            samplePrompts = listOf(
                "Kaunsi PRCs target date miss karne wali hain ya stuck hain?",
                "Naya PRC plan karne ka Action Preview Card banao."
            )
        ),
        "OUTSOURCE" to ErpModuleExplainGuide(
            key = "OUTSOURCE",
            title = "Outsource Jobwork Challans",
            dostLine = "Bahar jobwork par gaya maal bhool mat jaana Boss — Outsource Challan batata hai kis vendor ke paas kitne pieces pade hain!",
            whatItDoes = "VMC, Heat Treatment, Polishing ya NDT ke liye vendors ko bheje gaye PRC pieces aur wapas aaye OK/Rej/Scrap weight track karta hai.",
            howToUseSteps = listOf(
                "PRC No, Vendor, Process aur Qty/Weight dalkar Challan banao.",
                "Maal wapas aaye toh OK, Reject aur Scrap reconcile karke balance close karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Pending Qty", "Bheji Qty minus (OK + Rej + WP Return).", "50 bheje, 35 aaye = 15 Pending"),
                GuideFieldNote("Process Lost", "Machining turning ya weight loss.", "1.8 KG")
            ),
            commonMistakes = listOf(
                "Outsource challan close kiye bina PRC finish mark kar dena."
            ),
            samplePrompts = listOf(
                "Sabse purane pending Outsource Challans vendor-wise dikhao."
            )
        ),
        "QUALITY_NDT" to ErpModuleExplainGuide(
            key = "QUALITY_NDT",
            title = "Quality, NDT, Hydrostatic Testing & IBR Vault",
            dostLine = "GVPL ki izzat yahan banti hai! Zero leakage aur pakka MTC test — chalo check karte hain koi lot hold par toh nahi.",
            whatItDoes = "Inward GRN QC, Line/Final Inspection, Hydrostatic Shell/Seat Pressure Tests, NDT, Calibration, CAPA aur IBR records manage karta hai.",
            howToUseSteps = listOf(
                "Inward QC, Hydro/NDT, Rejection Review ya IBR sub-tab chuno.",
                "Hydro test mein Shell Bar, Seat Bar aur Hold Time seconds bharo.",
                "FAIL/HOLD lot par CAPA aur corrective action link karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Shell vs Seat Pressure", "Body strength (1.5x) aur seat tightness (1.1x) test bar.", "Shell 30 Bar / Seat 22 Bar"),
                GuideFieldNote("Hold Time", "Zero-leakage verify karne ka hold duration.", "60 sec")
            ),
            commonMistakes = listOf(
                "Heat Number ya Inspector Name khali chhodna."
            ),
            samplePrompts = listOf(
                "Pending GRN QC aur FIR inspection lots ki list do.",
                "Hydrostatic test log karne ka Action Preview Card banao."
            )
        ),
        "MAINTENANCE" to ErpModuleExplainGuide(
            key = "MAINTENANCE",
            title = "Machine Maintenance & Preventive Plan (PM)",
            dostLine = "Machine ko time par oil-grease aur service do, warna urgent order ke din woh chutti par chali jaati hai!",
            whatItDoes = "CNC/VMC breakdowns, downtime minutes, spare costs aur recurring Preventive Maintenance (PM) schedules track karta hai.",
            howToUseSteps = listOf(
                "Breakdown hote hi Machine, Category aur Root Cause log karo.",
                "PM schedules set rakho taaki due date se pehle alert mile."
            ),
            keyFields = listOf(
                GuideFieldNote("Downtime Min", "Machine band rehne ka total samay — OEE kam karta hai.", "90 min"),
                GuideFieldNote("Workflow Stage", "DUE -> PLANNED -> HANDOVER -> COMPLETED.", "PLANNED")
            ),
            commonMistakes = listOf(
                "Repair ke baad status OPEN chhod dena."
            ),
            samplePrompts = listOf(
                "Kis machine ka downtime sabse zyada raha hai?",
                "Machine breakdown ya PM task log karne ka Action Card banao."
            )
        ),
        "SALES" to ErpModuleExplainGuide(
            key = "SALES",
            title = "Sales Commercial Suite (Enquiry -> Quote -> SO -> CRM)",
            dostLine = "Dhandha yahin se aata hai Boss! Customer enquiry se pakka Sales Order aur CRM follow-up sab ek jagah hai.",
            whatItDoes = "Sales Enquiry (SE), Quotation (SQ), Sales Order (SO), Order Monitor, CRM Follow-ups aur Warranty/Service tickets manage karta hai.",
            howToUseSteps = listOf(
                "Enquiry (SE) enter karo; custom design ho toh NPD feasibility par bhejo.",
                "SE se Quotation (SQ) aur confirmed order par Sales Order (SO) banao."
            ),
            keyFields = listOf(
                GuideFieldNote("GST Type", "Gujarat LOCAL (CGST+SGST) vs bahar INTERSTATE (IGST).", "INTERSTATE"),
                GuideFieldNote("Source Doc", "Enquiry -> Quote -> SO chain traceability.", "SQ-26-0019")
            ),
            commonMistakes = listOf(
                "Customer GSTIN/State verify kiye bina Quote finalize karna."
            ),
            samplePrompts = listOf(
                "Overdue Sales Orders aur dispatch backlog dikhao.",
                "Nayi Sales Enquiry ya CRM follow-up ka Action Card banao."
            )
        ),
        "ACCOUNTS_BILLING" to ErpModuleExplainGuide(
            key = "ACCOUNTS_BILLING",
            title = "Accounts, GST Billing, Vouchers, PDC & TDS",
            dostLine = "Paisa bolta hai! Tax Invoice, E-Invoice IRN, PDC Cheque aur TDS ek rupaye ke mismatch ke bina yahin sambhalta hai.",
            whatItDoes = "Vouchers, Factory expenses, GST breakup, IRN E-Invoice, Payroll/Upad, PDC Cheques, Bank Recon aur TDS compliance manage karta hai.",
            howToUseSteps = listOf(
                "Sales/Expense voucher enter karo aur GST ledger verify karo.",
                "Banking tab mein PDC cheques aur TDS entries reconcile karo."
            ),
            keyFields = listOf(
                GuideFieldNote("IRN No", "GST E-Invoice portal se mila reference hash.", "64-char NIC hash"),
                GuideFieldNote("TDS Section", "194C (jobwork) ya 194J (technical).", "194C")
            ),
            commonMistakes = listOf(
                "CGST+SGST aur IGST mix kar dena."
            ),
            samplePrompts = listOf(
                "GST LOCAL vs INTERSTATE aur TDS rules explain karo.",
                "Ek Factory Expense ya Voucher draft Action Card banao."
            )
        ),
        "NPD" to ErpModuleExplainGuide(
            key = "NPD",
            title = "New Product Development (NPD & Sample PRC)",
            dostLine = "Naya valve design banana hai? Pehle engineering check hogi — feasible hai ya nahi, phir sample banega!",
            whatItDoes = "New valve enquiries ki technical feasibility review, drawing link aur Sample PRC launch manage karta hai.",
            howToUseSteps = listOf(
                "Pending NPD enquiries dekho aur material/tooling feasibility check karo.",
                "Feasible mark karke Sample PRC release karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Feasible Status", "PENDING, FEASIBLE ya NOT_FEASIBLE.", "FEASIBLE")
            ),
            commonMistakes = listOf(
                "Drawing/material grade confirm kiye bina feasible mark karna."
            ),
            samplePrompts = listOf(
                "Pending NPD enquiries aur missing Sample PRCs check karo."
            )
        ),
        "PACKING_DISPATCH" to ErpModuleExplainGuide(
            key = "PACKING_DISPATCH",
            title = "Packing & Delivery Challan Dispatch",
            dostLine = "Maal ready hai? Wooden box gino, LR No dalo aur truck rawana karo — customer khush toh hum khush!",
            whatItDoes = "Box-wise Packing List, Net/Gross weight, Delivery Challan (DC), Transporter/LR tracking aur photo proof manage karta hai.",
            howToUseSteps = listOf(
                "SO aur ready PRC chunkar Box Count aur Net/Gross weight dalo.",
                "DC mein Vehicle No aur LR No dalkar dispatch close karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Net vs Gross Wt", "Valve weight (Net) vs wooden box ke saath weight (Gross).", "420 kg / 465 kg")
            ),
            commonMistakes = listOf(
                "SO link kiye bina DC print kar dena."
            ),
            samplePrompts = listOf(
                "Ready-to-dispatch PRCs aur delayed Delivery Challans dikhao."
            )
        ),
        "REPORTS" to ErpModuleExplainGuide(
            key = "REPORTS",
            title = "GVPL 26-Report Hub",
            dostLine = "Auditors ya Boss ne report maangi? Tension mat lo — 26 ready-made PDF/CSV reports ek click par hain!",
            whatItDoes = "Sales, Purchase, Store Ledger, PRC WIP, Outsource Aging, QC Rejections aur Compliance ki 26 structured reports generate karta hai.",
            howToUseSteps = listOf(
                "Category chuno aur report card tap karke PDF ya CSV export karo."
            ),
            keyFields = listOf(
                GuideFieldNote("FY Scope", "Selected Financial Year ke hisaab se data filter hota hai.", "26-27")
            ),
            commonMistakes = listOf(
                "User Master mein report permission na hona."
            ),
            samplePrompts = listOf(
                "Aaj ke liye kaunsi top 5 management reports sabse zaroori hain?"
            )
        ),
        "OPERATIONS_LOG" to ErpModuleExplainGuide(
            key = "OPERATIONS_LOG",
            title = "Shift Attendance, Downtime & Audit Trail",
            dostLine = "Kaun aaya, kisne overtime kiya, aur kisne ERP mein kya badla — sabka pakka hisaab yahan hai.",
            whatItDoes = "Daily Shift Attendance (Present/Late/Overtime), Machine Downtime aur immutable Audit Logs track karta hai.",
            howToUseSteps = listOf(
                "Attendance entry mein Employee, Shift, Status aur OT Hours dalo.",
                "Audit Log tab mein kisi bhi change ki history dekho."
            ),
            keyFields = listOf(
                GuideFieldNote("OT Hours", "Extra kaam ke ghante.", "2.5 hrs")
            ),
            commonMistakes = listOf(
                "OT ke saath status OVERTIME mark na karna."
            ),
            samplePrompts = listOf(
                "Shift attendance log karne ka Action Preview Card banao."
            )
        ),
        "ENGINEERING_TOOLS" to ErpModuleExplainGuide(
            key = "ENGINEERING_TOOLS",
            title = "Valve Engineering Calculators & Standards",
            dostLine = "ASME charts aur unit converters dhoondhne ki zaroorat nahi — sab jugaad ekdum scientific tareeke se yahan hai!",
            whatItDoes = "Valve weight calculator, pressure Bar/PSI conversions aur ASME Class ratings provide karta hai.",
            howToUseSteps = listOf(
                "Calculator chuno, Size/Class/Grade dalo aur result dekho."
            ),
            keyFields = listOf(
                GuideFieldNote("Class Rating", "ASME B16.34 pressure rating (#150 - #2500).", "Class 150 = ~19.6 Bar WCB")
            ),
            commonMistakes = listOf(
                "PSI aur Bar mix karna (1 Bar = 14.5038 PSI)."
            ),
            samplePrompts = listOf(
                "ASME Class 150, 300 aur 600 ke Hydro Shell test pressure explain karo."
            )
        ),
        "TEAM_CHAT" to ErpModuleExplainGuide(
            key = "TEAM_CHAT",
            title = "GVPL Team Chat & Department Channels",
            dostLine = "WhatsApp par kaam mat bhatkao — factory ki har urgent baat channels mein pakki rahegi!",
            whatItDoes = "General, Production, Quality, Dispatch channels aur Direct staff chat with Urgent priority tags.",
            howToUseSteps = listOf(
                "Channel chuno ya AI Dost se Shift Handover broadcast draft karwao."
            ),
            keyFields = listOf(
                GuideFieldNote("Priority", "NORMAL vs URGENT alert tag.", "URGENT")
            ),
            commonMistakes = listOf(
                "Urgent message sahi department channel mein na bhejna."
            ),
            samplePrompts = listOf(
                "Aaj ke low stock aur urgent PRCs par Team Chat message draft karo."
            )
        ),
        "ALERTS_CENTER" to ErpModuleExplainGuide(
            key = "ALERTS_CENTER",
            title = "Smart Alerts & Health Diagnostics",
            dostLine = "Yeh factory ka smoke detector hai — problem badhne se pehle ghanti bajata hai!",
            whatItDoes = "Low stock, Overdue PO, Delayed PRC, QC Hold aur Data Integrity issues ki live list dikhata hai.",
            howToUseSteps = listOf(
                "Alert par tap karke direct module par jump karo ya Auto-Fix run karo."
            ),
            keyFields = listOf(
                GuideFieldNote("Severity", "CRITICAL vs WARNING vs INFO.", "CRITICAL")
            ),
            commonMistakes = listOf(
                "Diagnostics warnings ignore karna."
            ),
            samplePrompts = listOf(
                "Saare Critical alerts solve karne ka priority plan banao."
            )
        ),
        "ACCOUNT_MASTER" to ErpModuleExplainGuide(
            key = "ACCOUNT_MASTER",
            title = "Account Master (Customers, Suppliers & Vendors)",
            dostLine = "Party ka GSTIN, State aur Credit Days pakka bhar do, phir har PO aur Bill automatic sahi banega!",
            whatItDoes = "Customers, Suppliers, Jobwork Vendors aur Leads ke contact, GSTIN, PAN aur Credit terms store karta hai.",
            howToUseSteps = listOf(
                "+ Add Party se type chuno aur GSTIN, State, Mobile bharo."
            ),
            keyFields = listOf(
                GuideFieldNote("GSTIN", "15-char GST ID — pehle 2 digit State code (Gujarat = 24).", "24AABCG1234F1Z5")
            ),
            commonMistakes = listOf(
                "State khali chhodna."
            ),
            samplePrompts = listOf(
                "Kis party ka GSTIN ya mobile missing hai?",
                "Naya Vendor ya Customer add karne ka Action Card banao."
            )
        ),
        "USER_MASTER" to ErpModuleExplainGuide(
            key = "USER_MASTER",
            title = "User Master, Approvals & Permissions",
            dostLine = "Kaun dekhega, kaun edit karega — poori factory ki chabi Admin ke haath mein yahan hai.",
            whatItDoes = "Staff approvals, Roles (Admin/Manager/Staff/Operator/QC) aur module-wise R/W/M/D permissions set karta hai.",
            howToUseSteps = listOf(
                "Pending users verify karke role do aur User Permission tab mein R/W/M/D tick karo."
            ),
            keyFields = listOf(
                GuideFieldNote("R / W / M / D", "Read, Write, Modify, Delete permissions.", "RWM")
            ),
            commonMistakes = listOf(
                "Staff ko Read-Only ya Pending chhod dena."
            ),
            samplePrompts = listOf(
                "Kitne users pending approval hain aur permissions kaise set karein?"
            )
        ),
        "CONFIGURATION" to ErpModuleExplainGuide(
            key = "CONFIGURATION",
            title = "Company Configuration & Financial Masters",
            dostLine = "Company ka naam, GSTIN, Bank details aur Digital Stamp — poore app ki neev yahin se banti hai!",
            whatItDoes = "Company profile, Bank info, Authorized Signatory/Seal, Currency rates, Units aur Tax Slabs configure karta hai.",
            howToUseSteps = listOf(
                "Company profile, Bank details aur Digital Stamp update rakho."
            ),
            keyFields = listOf(
                GuideFieldNote("Digital Seal", "PO aur Invoices par print hone wala stamp.", "Enabled")
            ),
            commonMistakes = listOf(
                "Bank IFSC ya Account No update na rakhna."
            ),
            samplePrompts = listOf(
                "Company configuration mein kaunsi important detail missing hai?"
            )
        ),
        "AI_ASSISTANT" to ErpModuleExplainGuide(
            key = "AI_ASSISTANT",
            title = "AI ERP Agent, Nexus CLI & Auto-Fix Hub",
            dostLine = "Main hoon GVPL Dost 3.0! Factory alerts, Auto-Fix scanner, Train My AI, aur Nexus Device Hub sab yahin se chalao.",
            whatItDoes = "Full-screen AI Command Center jahan aap Plant Copilot se poochh sakte ho, 1-Tap ERP entries bana sakte ho, Auto-Fix diagnostics chala sakte ho, aur Train My AI rules manage kar sakte ho.",
            howToUseSteps = listOf(
                "Prompt likho ya 108 AI Powers picker se quick ERP action chalao.",
                "Top icons se Nexus Device Hub, Train My AI, Guideline ya AI Settings kholo."
            ),
            keyFields = listOf(
                GuideFieldNote("108 AI Powers", "Direct Purchase, Store, PRC, Quality, Dispatch & Billing action drafts.", "Ready")
            ),
            commonMistakes = listOf(
                "Read-only account se write draft save karne ki koshish karna."
            ),
            samplePrompts = listOf(
                "Open breakdown, pending IQC aur low stock items ka summary do."
            )
        ),
        "AI_SETTINGS" to ErpModuleExplainGuide(
            key = "AI_SETTINGS",
            title = "AI Settings, GVPL Dost Vibe & Keys",
            dostLine = "Mere jokes kam ya zyada karne hain? Ya Firebase AI Logic / Key mode set karna hai? Sab yahan hai!",
            whatItDoes = "Firebase AI Logic vs Personal/Workspace key preference, Model choice, GVPL Dost Persona Vibe aur Humor Level control karta hai.",
            howToUseSteps = listOf(
                "Auto / Firebase AI Logic rakho (zero-key!) ya Personal key test karke Save karo.",
                "Dost Vibe (Funny Hinglish / Simple Hindi / Boss Brief) chuno."
            ),
            keyFields = listOf(
                GuideFieldNote("Firebase AI Logic", "Built-in key-free Gemini engine with App Check.", "Active")
            ),
            commonMistakes = listOf(
                "Setting change karne ke baad Save na dabana."
            ),
            samplePrompts = listOf(
                "Mera active AI model aur connection mode kya hai?"
            )
        ),
        "APP_SETTINGS" to ErpModuleExplainGuide(
            key = "APP_SETTINGS",
            title = "App Settings, 5 TB Drive Relay & Cloud Backup",
            dostLine = "Theme badalni hai, 5 TB Google Drive Relay set karna hai, ya JSON backup lena hai? Sab setting yahan safe hai.",
            whatItDoes = "Theme, Company 5 TB Drive Relay setup, Cloud Backup/Restore aur App Updates manage karta hai.",
            howToUseSteps = listOf(
                "Storage & Plans Hub mein 5 TB Drive Relay URL test karke save karo.",
                "Regular JSON Backup download rakho."
            ),
            keyFields = listOf(
                GuideFieldNote("5 TB Drive Relay", "Staff ke uploads ko Admin ke central 5 TB Drive mein bhejne ka bridge.", "Connected")
            ),
            commonMistakes = listOf(
                "Apps Script deploy mein 'Anyone' access select na karna."
            ),
            samplePrompts = listOf(
                "Company 5 TB Drive Relay kaise kaam karta hai explain karo."
            )
        )
    )

    val valveGlossary: List<ValveGlossaryTerm> = listOf(
        ValveGlossaryTerm("heat_no", "Heat Number (Heat / Batch No)", "Traceability", "Casting ya forging kis furnace melt se bani uska Janam-Kundli number. Bina Heat No ke MTC 3.1 invalid maana jaata hai.", "Links foundry chemical/mechanical test reports to finished valve serials."),
        ValveGlossaryTerm("mtc_31", "MTC (EN 10204 3.1)", "Quality", "Material Test Certificate — saboot ki steel asli grade (CF8M/WCB) ka hai, duplicate nahi.", "QA-certified test certificate mandatory for IBR and process-plant valves."),
        ValveGlossaryTerm("hydro_shell", "Hydrostatic Shell Test", "Testing", "Valve body mein 1.5x pressure paani bharkar body strength aur sweating check karna.", "API 598 / BS EN 12266-1 body test at 1.5x CWP rating."),
        ValveGlossaryTerm("hydro_seat", "Hydrostatic / Pneumatic Seat Test", "Testing", "Valve band karke check karna ki aage-peechhe se ek boond paani ya bubble bhi leak na ho.", "Closure tightness test at 1.1x working pressure or 6 Bar air."),
        ValveGlossaryTerm("ibr", "IBR (Indian Boiler Regulations)", "Compliance", "Steam boiler valves ke liye sarkari Boiler Inspector stamp aur Form III-C dossier.", "Requires IBR-approved foundry MTC, witnessed tests, and Form III-C."),
        ValveGlossaryTerm("prc", "PRC (Process Route Card)", "Production", "Shop-floor batch ka passport — Cutting se Final Testing tak har stage is par likha jaata hai.", "Tracks qty, accept/reject counts, operator/machine logs, and pending FIR."),
        ValveGlossaryTerm("sop_desk", "SOP Desk", "Production", "Order demand dekhkar naya Production PRC release karne ki main khidki.", "Converts Sales/MRP demands into scheduled route cards."),
        ValveGlossaryTerm("net_shortage", "MRP Net Shortage Formula", "Planning", "Kitna maal chahiye = (Demand + Min Stock) - (Stock + WIP + Open PO).", "Positive value triggers Purchase Indent (RM) or PRC (FG/SF)."),
        ValveGlossaryTerm("grn", "GRN (Goods Receipt Note)", "Store", "Supplier ka maal factory gate par aane par storekeeper ki pakki aamad parchi.", "Reconciles supplier challan against PO and posts into Location/QC."),
        ValveGlossaryTerm("rgp_nrgp", "RGP vs NRGP Gate Pass", "Store", "RGP matlab jo maal wapas aana hai (jobwork). NRGP matlab hamesha ke liye bahar gaya.", "Tracks returnable vendor goods vs non-returnable scrap/dispatch."),
        ValveGlossaryTerm("outsource", "Outsource Jobwork Challan", "Outsource", "Bahar VMC, Heat Treatment ya Polishing ke liye bheje PRC maal aur scrap loss ka hisaab.", "Tracks vendor OK, Reject, Scrap, and Pending return balance."),
        ValveGlossaryTerm("fir", "FIR (Final Inspection Report)", "Quality", "Dispatch se pehle aakhri checkup — dimension, torque aur hydro pass hone par dispatch chutti.", "Converts PRC Pend QC qty into dispatchable finished stock."),
        ValveGlossaryTerm("ndt", "NDT (RT / UT / MPI / DP / PMI)", "Quality", "Part tode bina andar ki crack ya metal grade pakadne ke 5 tests.", "Non-Destructive Testing per ASME Sec V/VIII."),
        ValveGlossaryTerm("capa", "CAPA (Corrective & Preventive Action)", "Quality", "Galti kyun hui (Root Cause) aur agli baar na ho iska pakka ilaj.", "Audit closure workflow for complaints, rejections, and defects."),
        ValveGlossaryTerm("avl", "AVL (Approved Vendor List)", "Purchase", "Suppliers ka report card — kaun time par aur zero-rejection maal deta hai.", "Scores vendors on On-Time Delivery % and Quality Acceptance %."),
        ValveGlossaryTerm("bom", "Valve BOM (Bill of Materials)", "Engineering", "Ek valve assemble karne mein kaunse child parts kitni qty lagenge uski recipe.", "Drives MRP child-material explosion and costing."),
        ValveGlossaryTerm("client_forging", "Client Forging Ledger", "Store", "Customer ke free-issue forging par sirf machining karne ka alag stock ledger.", "Separates customer-owned material from GVPL purchased inventory."),
        ValveGlossaryTerm("oee", "OEE (Overall Equipment Effectiveness)", "Dashboard", "Machine ki real productivity score = Availability x Performance x Quality.", "Penalizes machine downtime and rejection scrap."),
        ValveGlossaryTerm("tpi", "TPI (Third-Party Inspection)", "Quality", "Customer ka bahari engineer (TUV/Lloyd/BV) hamare saamne testing witness karta hai.", "Generates TPI Release Notes prior to dispatch."),
        ValveGlossaryTerm("hsn_sac", "HSN / SAC Code", "Accounts", "Har product/service ka sarkari GST code (Valves = 8481).", "Determines GST slab and GSTR-1 HSN summary."),
        ValveGlossaryTerm("irn", "E-Invoice IRN", "Accounts", "GST portal se mila 64-char digital thappa aur QR code.", "Generated via NIC IRP before goods dispatch."),
        ValveGlossaryTerm("pdc", "PDC (Post-Dated Cheque)", "Accounts", "Aage ki date wala cheque — expiry/clearance track karta hai.", "Tracked in Banking Compliance module."),
        ValveGlossaryTerm("tds_tcs", "TDS / TCS", "Accounts", "Payment/Sale par kaata gaya Income Tax hissa (194C, 194J, 194Q).", "Tracked in PO/Vouchers & TDS ledger."),
        ValveGlossaryTerm("wcb_cf8m", "WCB vs CF8 / CF8M", "Metallurgy", "WCB = Carbon Steel body; CF8 = SS304; CF8M = SS316 corrosion/steam king.", "ASTM A216 Gr. WCB vs ASTM A351 CF8/CF8M."),
    )

    val powerCommands: List<AiPowerCommand> = listOf(
        // Explain & Learning
        AiPowerCommand("exp_screen", "/guideline", "Explain & Learning", "Guideline: Active Screen", "Is screen par kya aur kaise karna hai step-by-step guide.", "Explain step-by-step what the current active screen does, what the main buttons and fields are, and how to complete the workflow accurately."),
        AiPowerCommand("exp_mistakes", "/mistakes", "Explain & Learning", "Catch Mistakes on Screen", "Missing fields, anomalies ya risks pakdo.", "Is active screen ka live data check karo aur batao kya koi field missing hai ya koi galti hone wali hai. Agar fix possible ho toh Action Preview Card do.", true),
        AiPowerCommand("exp_morning", "/morning", "Explain & Learning", "Aaj Kya Karna Hai? (Morning Brief)", "Poore factory ki aaj ki top 5 priorities.", "Good morning! Analyze the live factory data and give me today's Top 5 priorities with an Action Card for each critical item.", true),
        AiPowerCommand("exp_glossary", "/glossary", "Explain & Learning", "Valve Terms Crash Course", "Heat No, MTC, Hydro Shell/Seat, PRC, RGP ek saath.", "Explain the 8 essential factory terms (Heat No, MTC, PRC, GRN, Hydro Shell/Seat, Outsource Challan, RGP, Net Shortage) clearly with practical shop-floor examples."),
        AiPowerCommand("exp_sop_flow", "/erp-flow", "Explain & Learning", "Enquiry to Dispatch Full Flow", "GVPL ERP ka A-to-Z flow map guideline.", "Explain the complete GVPL ERP flow step-by-step from Sales Enquiry to NPD, BOM, Indent, GRN, PRC Production, Outsource, Hydro QC, and Dispatch."),
        AiPowerCommand("exp_new_joinee", "/training", "Explain & Learning", "New Staff 2-Min Checklist", "Naye staff ke liye 5-step practical checklist.", "Main naya staff hoon — is active module ko chalane ke liye 5-step practical checklist banao aur batao kya galti bilkul nahi karni hai."),
        AiPowerCommand("exp_audit_ready", "/audit-check", "Explain & Learning", "ISO / TPI Audit Readiness", "Check karo kahan documentation ya Heat No missing hai.", "Live ERP data dekhkar ISO 9001 / Customer TPI audit ke hisaab se batao kahan documentation, QC, Heat No ya GSTIN missing hai."),
        AiPowerCommand("exp_fy_help", "/fy-guideline", "Explain & Learning", "Financial Year Switch Guideline", "FY filter masters aur transactions par kaise kaam karta hai.", "Explain how Financial Year selection (26-27 vs 25-26) in GVPL ERP affects masters and transactions."),
        AiPowerCommand("exp_hindi", "/hindi", "Explain & Learning", "Explain in Pure Simple Hindi", "Screen ki poori report shuddh aasaan Hindi mein.", "Is screen ka saara data aur karne wale kaam ekdum aasaan Hindi mein batao."),
        AiPowerCommand("exp_boss_en", "/boss-brief", "Explain & Learning", "Formal English Management Brief", "Director / Client ke liye crisp English summary.", "Prepare a formal English Executive Summary table from the active screen metrics and open exceptions."),

        // Navigation & Quick Jump
        AiPowerCommand("nav_dash", "/go-dashboard", "Navigation & Quick Jump", "Jump to Dashboard", "Action Card se Dashboard par jao.", "Mujhe Dashboard par le chalo aur aaj ke main KPIs batao.", true),
        AiPowerCommand("nav_purchase", "/go-purchase", "Navigation & Quick Jump", "Open Purchase Indents / PO", "Purchase module mein jump karo.", "Purchase Indents aur Open POs check karke mujhe Purchase screen kholne ka Action Card do.", true),
        AiPowerCommand("nav_store", "/go-store", "Navigation & Quick Jump", "Open Store & GRN", "Store Stock Register / GRN par jao.", "Store ke stock status check karke Store screen kholne ka Action Card do.", true),
        AiPowerCommand("nav_prod", "/go-prc", "Navigation & Quick Jump", "Open Production SOP / MRP", "Production PRC ya MRP kholo.", "Active PRCs review karke Production SOP Desk kholne ka Action Card do.", true),
        AiPowerCommand("nav_qc", "/go-qc", "Navigation & Quick Jump", "Open Quality & NDT", "QC / Hydrostatic / IBR desk kholo.", "Pending QC aur Hydro testing dekhkar Quality module kholne ka Action Card do.", true),
        AiPowerCommand("nav_qr", "/qr", "Navigation & Quick Jump", "Launch QR / Barcode Lookup", "Universal QR scanner & lookup kholo.", "Mujhe Universal QR Lookup / Scanner kholne ka 1-click Action Card do.", true),
        AiPowerCommand("nav_dark", "/theme", "Navigation & Quick Jump", "Switch Light / Dark Theme", "Theme toggle Action Card.", "App theme Light ya Dark mein switch karne ka Action Card do.", true),
        AiPowerCommand("nav_fy", "/switch-fy", "Navigation & Quick Jump", "Switch Financial Year", "FY 26-27 ya 25-26 switch card.", "Financial Year switch karne ke liye Action Card (26-27 aur 25-26) do.", true),
        AiPowerCommand("nav_autofix", "/autofix", "Navigation & Quick Jump", "Run ERP Health & Auto-Fix", "PO-GRN, Stock drift & orphan links repair.", "Poore ERP ke data diagnostic issues scan karo aur Auto-Fix kholne ka Action Card do.", true),

        // Inventory & Store
        AiPowerCommand("inv_low", "/low-stock", "Inventory & Store", "Low Stock & Shortage Radar", "Min stock se neeche gaye items + Indent cards.", "Sabhi Low Stock aur Net Shortage items ki table banao aur urgent items ke liye CREATE_PURCHASE_INDENT Action Preview Cards do.", true),
        AiPowerCommand("inv_dead", "/dead-stock", "Inventory & Store", "Slow / Zero-Movement Stock", "High stock par kam movement wale items.", "Store ledger aur Item Master compare karke aise high-stock items batao jin par recent movement kam hai."),
        AiPowerCommand("inv_grn_pend", "/pending-grn", "Inventory & Store", "Pending Inspection GRNs", "Inward QC ke liye pending lots.", "Store mein kaunse GRNs abhi inspection ya completion ke liye pending hain unki table banao."),
        AiPowerCommand("inv_grn_draft", "/new-grn", "Inventory & Store", "Draft Store GRN Card", "1-click editable GRN Preview Card.", "Open POs ya active items dekhkar ek Store GRN (LOG_STORE_GRN) Action Preview Card draft karo.", true),
        AiPowerCommand("inv_issue_draft", "/issue-rm", "Inventory & Store", "Draft RM / SF Issue Card", "PRC ke liye Raw Material Issue card.", "Active PRCs ke liye Store RM/SF Issue (LOG_RM_ISSUE) Action Preview Card draft karo.", true),
        AiPowerCommand("inv_rej_draft", "/log-rejection", "Inventory & Store", "Log Store Manual Rejection", "Damaged/rejected stock entry card.", "Manual Store Rejection (LOG_MANUAL_REJECTION) ke liye ek editable Action Preview Card banao.", true),
        AiPowerCommand("inv_out_challan", "/out-challan", "Inventory & Store", "Draft Store Out Challan", "Vendor/Returnable Out Challan card.", "Store Out Challan (LOG_OUT_CHALLAN) draft karne ka Action Preview Card banao.", true),
        AiPowerCommand("inv_item_new", "/new-item", "Inventory & Store", "Create New Item Master Card", "Code, Grade, UOM, HSN ke saath item draft.", "Naya Item Master record (CREATE_ITEM_DRAFT) banane ke liye editable Action Preview Card taiyaar karo.", true),
        AiPowerCommand("inv_min_stock", "/set-min-stock", "Inventory & Store", "Suggest & Update Min Stock", "Demand ke hisaab se safety stock set karo.", "Jin items ka Min Stock 0 hai par demand/usage hai, unke liye UPDATE_ITEM_MIN_STOCK Action Card do.", true),
        AiPowerCommand("inv_missing_hsn", "/missing-hsn", "Inventory & Store", "Audit Missing HSN / Codes", "Adhoore Item Master records ki safai list.", "Item Master mein kaunse items ke Item Code, HSN Code ya Material Grade missing hain table banao."),

        // Purchase & Vendor AVL
        AiPowerCommand("pur_indent", "/new-indent", "Purchase & Vendor AVL", "Create Purchase Indent Card", "Shortage item ke liye 1-click Indent.", "Top shortage item ke liye CREATE_PURCHASE_INDENT Action Preview Card banao.", true),
        AiPowerCommand("pur_rfq", "/new-rfq", "Purchase & Vendor AVL", "Create RFQ Draft Card", "Vendor se rate mangwane ke liye RFQ draft.", "Low stock item ke liye CREATE_RFQ_DRAFT Action Preview Card banao.", true),
        AiPowerCommand("pur_po", "/new-po", "Purchase & Vendor AVL", "Create Purchase Order Card", "Supplier PO draft Preview Card.", "Supplier ke liye CREATE_PO_DRAFT Action Preview Card taiyaar karo.", true),
        AiPowerCommand("pur_overdue", "/overdue-po", "Purchase & Vendor AVL", "Overdue PO Follow-Up List", "Delivery date nikal chuke POs + reminder msg.", "Saare Open/Overdue POs ki table do aur vendors ko bhejne ke liye follow-up message likho."),
        AiPowerCommand("pur_vendor_risk", "/vendor-score", "Purchase & Vendor AVL", "Vendor Performance & Risk", "Supplier delay aur rejection analysis.", "Purchase Orders aur Store GRN dekhkar batao kaunse vendors time par aur quality maal de rahe hain."),
        AiPowerCommand("pur_rfq_mail", "/rfq-email", "Purchase & Vendor AVL", "Write Supplier RFQ Email", "Professional RFQ email/WhatsApp draft.", "Hamare low-stock valve casting/bar material ke liye supplier ko bhejne layak crisp RFQ email/WhatsApp draft likho."),
        AiPowerCommand("pur_negotiate", "/negotiate", "Purchase & Vendor AVL", "Rate Negotiation Script", "Vendor se bhaav-taav karne ke smart points.", "Recent Purchase rates dekhkar vendor se rate negotiation aur credit days badhane ke 5 solid arguments do."),
        AiPowerCommand("pur_party", "/new-vendor", "Purchase & Vendor AVL", "Add New Supplier / Vendor Card", "GSTIN, City, Mobile ke saath Party draft.", "Naya Supplier/Vendor add karne ke liye CREATE_PARTY_DRAFT Action Preview Card banao.", true),
        AiPowerCommand("pur_gst_audit", "/party-gst-audit", "Purchase & Vendor AVL", "Missing Party GSTIN Audit", "Account Master mein adhoori GSTIN list.", "Account Master mein kin suppliers aur customers ka GSTIN, State ya Mobile missing hai list do."),

        // Production & SOP
        AiPowerCommand("prd_mrp", "/mrp-plan", "Production & SOP", "MRP & PRC Planning Brief", "Demand vs stock dekhkar PRC plan karo.", "Open Sales Orders aur Item shortages compare karke batao kis product ka naya PRC banana chahiye aur PLAN_PRC_ORDER Action Card do.", true),
        AiPowerCommand("prd_new_prc", "/new-prc", "Production & SOP", "Plan New PRC Card", "Product, Qty, Target Date ke saath PRC draft.", "Naya Production PRC release karne ke liye PLAN_PRC_ORDER Action Preview Card banao.", true),
        AiPowerCommand("prd_stage", "/log-stage", "Production & SOP", "Log Production Stage Qty", "PRC stage OK / Reject qty record card.", "Active PRC ke stage ko aage badhane ke liye LOG_PRODUCTION_STAGE Action Preview Card taiyaar karo.", true),
        AiPowerCommand("prd_stuck", "/bottleneck", "Production & SOP", "Shop-Floor Bottleneck Detector", "Kis stage par sabse zyada PRCs atki hain?", "Saare active PRCs analyze karke batao kis stage par sabse zyada batch jama hain aur kaise clear karein."),
        AiPowerCommand("prd_delayed", "/delayed-prc", "Production & SOP", "Delayed & On-Hold PRCs", "Target date miss kar rahi PRCs + Team alert.", "Target date miss karne wali ya ON_HOLD PRCs ki table do aur Team Chat alert bhejne ka Action Card banao.", true),
        AiPowerCommand("prd_bom_check", "/bom-calc", "Production & SOP", "Batch Material Requirement", "X qty valve ke liye RM estimate.", "Active PRCs ya selected Finish Good ke liye Bill of Materials requirement estimate explain karo."),
        AiPowerCommand("prd_shift_target", "/shift-target", "Production & SOP", "Today Shift Production Target", "Shop-floor ke liye shift target note.", "Active PRCs ke hisaab se aaj ke A/B shift operators ke liye clear shift target brief banao."),
        AiPowerCommand("prd_route_explain", "/route-guide", "Production & SOP", "Machining & Assembly SOP Guide", "Valve stages ka sahi order guideline.", "Casting inward se Cutting, Ruff/Finish Machining, Drilling, NDT, Assembly aur Testing tak SOP route explain karo."),
        AiPowerCommand("prd_rejection_reduce", "/scrap-control", "Production & SOP", "Rejection & Rework Control", "High-rejection PRCs par practical fixes.", "PRCs aur QC records mein jahan rejection zyada hai unka root-cause analysis aur 4 practical shop-floor tips do."),

        // Outsource Jobwork
        AiPowerCommand("out_pend", "/pending-outsource", "Outsource Jobwork", "Pending Outsource Aging", "Vendor-wise pending jobwork challans table.", "Sabhi Pending Outsource Challans ko vendor aur process ke hisaab se table mein dikhao."),
        AiPowerCommand("out_new", "/new-outsource", "Outsource Jobwork", "Create Outsource Challan Card", "PRC jobwork bahar bhejne ka draft card.", "Active PRC ke liye CREATE_OUTSOURCE_CHALLAN Action Preview Card banao.", true),
        AiPowerCommand("out_followup", "/vendor-followup", "Outsource Jobwork", "Jobwork Vendor Reminder Msg", "Vendor ko bhejne ki call/WhatsApp script.", "Pending Outsource Challans ke vendors ko bhejne ke liye polite Hinglish WhatsApp reminder taiyaar karo."),
        AiPowerCommand("out_wt_loss", "/weight-loss", "Outsource Jobwork", "Weight & Scrap Reconciliation", "Outsource return mein scrap weight check.", "Outsource challans mein Bheja Weight vs Wapas Weight aur Scrap accounting kaise check karein explain karo."),
        AiPowerCommand("out_balance", "/reconcile-outsource", "Outsource Jobwork", "PRC vs Outsource Sync Audit", "Challan aur PRC qty mismatch check.", "Check karo ki active PRCs aur Outsource Challans ke beech quantity mismatch toh nahi hai."),
        AiPowerCommand("out_process_cost", "/jobwork-cost", "Outsource Jobwork", "Process Cost Summary", "VMC, HT, Polishing spend breakdown.", "Outsource challans mein kis process par kitna kharch ho raha hai table do."),
        AiPowerCommand("out_vendor_split", "/vendor-load", "Outsource Jobwork", "Vendor Workload Balance", "Kis vendor par sabse zyada load hai?", "Outsource workload kis vendor ke paas sabse zyada pending hai batao."),

        // Quality, NDT & IBR
        AiPowerCommand("qc_pend", "/pending-qc", "Quality, NDT & IBR", "Pending Inward & FIR Queue", "Inspection ka intezaar kar rahe GRNs & PRCs.", "Kitne Store GRNs aur Production PRCs (FIR) abhi QC ke liye pending hain unki priority list do."),
        AiPowerCommand("qc_log", "/log-qc", "Quality, NDT & IBR", "Log QC Inspection Card", "Inspected / Accepted / Rejected entry card.", "QC Inspection record (LOG_QC_INSPECTION) banane ke liye Action Preview Card draft karo.", true),
        AiPowerCommand("qc_hydro", "/log-hydro", "Quality, NDT & IBR", "Log Hydrostatic Test Card", "Shell Bar, Seat Bar & Hold Time entry card.", "Hydrostatic Shell/Seat Pressure Test (LOG_HYDRO_TEST) record karne ke liye Action Preview Card taiyaar karo.", true),
        AiPowerCommand("qc_holds", "/qc-holds", "Quality, NDT & IBR", "FAIL & HOLD Lots Analysis", "Ruke hue lots aur CAPA recommendations.", "Sabhi FAIL aur HOLD QC reports ka table banao aur CAPA action suggest karo."),
        AiPowerCommand("qc_ibr", "/ibr-guide", "Quality, NDT & IBR", "IBR Dossier & MTC Checklist", "Boiler valve dispatch se pehle checks.", "IBR valve order ke liye Heat No, MTC 3.1, Form III-C aur witnessed testing checklist explain karo."),
        AiPowerCommand("qc_api598", "/api598", "Quality, NDT & IBR", "API 598 Test Pressure Coach", "Shell, Seat aur Pneumatic test guide.", "API 598 ke hisaab se Shell, Backseat aur Seat test pressure aur hold time kaise karte hain explain karo."),
        AiPowerCommand("qc_ndt_pick", "/ndt-guide", "Quality, NDT & IBR", "NDT Method Selector", "RT, UT, MPI, DP, PMI kab use karein?", "Radiography, Ultrasonic, MPI, DP aur PMI kab aur kis metal par use hota hai step-by-step explain karo."),
        AiPowerCommand("qc_tpi_prep", "/tpi-prep", "Quality, NDT & IBR", "Customer TPI Visit Checklist", "Inspector aane se pehle 10 checks.", "Customer TPI visit se pehle gauges, MTC, hydro bench aur drawings ke 10 check-points do."),
        AiPowerCommand("qc_calib", "/gauge-check", "Quality, NDT & IBR", "Gauge Calibration Guide", "Vernier, Micrometer aur Pressure Gauge checks.", "Quality gauges ki calibration aur audit checks kaise maintain karein batao."),

        // Maintenance & PM
        AiPowerCommand("mnt_down", "/downtime", "Maintenance & PM", "Machine Downtime Pareto", "Kaunsi machine sabse zyada band rahi?", "Machine Downtime records analyze karke top downtime machines aur root causes batao."),
        AiPowerCommand("mnt_log", "/log-breakdown", "Maintenance & PM", "Log Machine Breakdown Card", "1-click breakdown entry Preview Card.", "Machine Breakdown record (LOG_MACHINE_BREAKDOWN) karne ke liye Action Preview Card taiyaar karo.", true),
        AiPowerCommand("mnt_pm", "/schedule-pm", "Maintenance & PM", "Schedule Preventive PM Card", "Weekly/Monthly service schedule draft.", "Machine Preventive Maintenance schedule (SCHEDULE_PM_TASK) karne ke liye Action Preview Card banao.", true),
        AiPowerCommand("mnt_due", "/due-pm", "Maintenance & PM", "Due & Overdue PM Alerts", "Pending preventive maintenance list.", "Kaunsi machines ka Preventive Maintenance DUE ya PLANNED hai list do."),
        AiPowerCommand("mnt_checklist", "/cnc-check", "Maintenance & PM", "CNC / VMC Daily 5-Point Check", "Shift start machine inspection.", "CNC aur VMC operators ke liye subah shift start par 5-point check list do."),
        AiPowerCommand("mnt_spares", "/spare-audit", "Maintenance & PM", "Critical Spares Stock Alert", "Consumables & spares stock check.", "Consumables aur Maintenance spares mein kaunse items low stock par hain check karo aur Indent suggest karo.", true),
        AiPowerCommand("mnt_mttr", "/oee-boost", "Maintenance & PM", "Boost Shop-Floor OEE Plan", "Downtime kam karke output badhao.", "Current downtime aur OEE dekhkar 5 practical tips do jisse machine shop productivity bade."),
        AiPowerCommand("mnt_safety", "/safety-talk", "Maintenance & PM", "5-Min Floor Safety Briefing", "Grinding, crane aur hydro safety rules.", "Aaj ki shop-floor safety toolbox talk ke liye 6 zaroori points Hinglish mein likho."),

        // Sales, CRM & Dispatch
        AiPowerCommand("sls_enq", "/new-enquiry", "Sales, CRM & Dispatch", "Create Sales Enquiry Card", "Customer enquiry 1-click preview draft.", "Nayi Sales Enquiry (CREATE_SALES_ENQUIRY) record karne ke liye Action Preview Card banao.", true),
        AiPowerCommand("sls_quot", "/new-quote", "Sales, CRM & Dispatch", "Create Quotation Draft Card", "Customer quotation preview draft.", "Sales Quotation (CREATE_QUOTATION_DRAFT) banane ke liye Action Preview Card taiyaar karo.", true),
        AiPowerCommand("sls_crm", "/crm-followup", "Sales, CRM & Dispatch", "Log CRM Call Follow-Up Card", "Quotation follow-up reminder draft.", "Customer follow-up (LOG_CRM_FOLLOWUP) log karne ke liye Action Preview Card banao.", true),
        AiPowerCommand("sls_warranty", "/warranty-ticket", "Sales, CRM & Dispatch", "Log Service / Warranty Ticket", "Site complaint / service ticket draft.", "Customer Warranty / Service ticket (LOG_WARRANTY_TICKET) log karne ke liye Action Preview Card banao.", true),
        AiPowerCommand("sls_overdue", "/overdue-orders", "Sales, CRM & Dispatch", "Overdue Sales Orders", "Late delivery risk wale orders table.", "Open Sales Orders mein kaunse orders overdue hain aur dispatch status kya hai table do."),
        AiPowerCommand("sls_quote_mail", "/quote-cover", "Sales, CRM & Dispatch", "Draft Quotation Cover Email", "Customer ko bhejne ka email.", "Ghanshyam Valves Pvt. Ltd. ki taraf se customer ko Quotation bhejne ka professional cover email likho."),
        AiPowerCommand("sls_delay_msg", "/delay-update", "Sales, CRM & Dispatch", "Polite Dispatch Delay Update", "Order delay par bharosa rakhne wala msg.", "Agar testing ya machining se 2-3 din delay ho raha ho toh customer ko bhejne ke liye polite update message likho."),
        AiPowerCommand("sls_win_rate", "/conversion", "Sales, CRM & Dispatch", "Enquiry to Order Conversion", "Conversion analysis aur open quotes.", "Sales Enquiries, Quotations aur Sales Orders compare karke conversion analysis batao."),
        AiPowerCommand("sls_dispatch_ready", "/dispatch-plan", "Sales, CRM & Dispatch", "Today Dispatch & Packing Plan", "Ready PRCs aur pending Delivery Challans.", "Kaunse orders packing/dispatch ke liye ready hain aur box/LR check kya pending hai batao."),
        AiPowerCommand("sls_new_cust", "/new-customer", "Sales, CRM & Dispatch", "Add New Customer Card", "Customer GSTIN, City, Credit days draft.", "Naya Customer Account Master mein add karne ke liye CREATE_PARTY_DRAFT Action Preview Card banao.", true),

        // Accounts, GST & Payroll
        AiPowerCommand("acc_voucher", "/new-voucher", "Accounts, GST & Payroll", "Draft Finance / Expense Voucher", "Payment, Receipt ya Expense entry card.", "Finance / Expense Voucher (CREATE_FINANCE_VOUCHER_DRAFT) log karne ke liye Action Preview Card taiyaar karo.", true),
        AiPowerCommand("acc_gst_guide", "/gst-check", "Accounts, GST & Payroll", "CGST+SGST vs IGST Rules", "Gujarat (24) vs Outside state GST rules.", "PO aur Sales Invoices mein kab CGST+SGST aur kab IGST ya Export LUT lagta hai explain karo."),
        AiPowerCommand("acc_tds_guide", "/tds-check", "Accounts, GST & Payroll", "TDS Sections Quick Reference", "194C, 194J, 194Q kab aur kitna %.", "Jobwork (194C), Technical (194J) aur Goods purchase (194Q) par TDS rules explain karo."),
        AiPowerCommand("acc_einvoice", "/einvoice-help", "Accounts, GST & Payroll", "E-Invoice & E-Way Checklist", "IRN aur E-Way distance check.", "Tax Invoice dispatch se pehle E-Invoice IRN, E-Way distance aur HSN check list do."),
        AiPowerCommand("acc_stock_val", "/stock-value", "Accounts, GST & Payroll", "Inventory Valuation Breakdown", "Raw vs Semi vs Finish stock value.", "Item Master stock quantities aur price dekhkar category-wise estimated stock value table banao."),
        AiPowerCommand("acc_po_spend", "/spend-summary", "Accounts, GST & Payroll", "Vendor-Wise Purchase Spend", "Top vendors aur PO totals.", "Purchase Orders dekhkar top vendors aur unka total net order value table mein dikhao."),
        AiPowerCommand("acc_payroll_guide", "/payroll-help", "Accounts, GST & Payroll", "Payroll, Upad & OT Guide", "Salary slip aur advance deduction guide.", "Accounts module mein Employee Payroll Slip, Advance/Upad deduction aur OT kaise calculate karein explain karo."),
        AiPowerCommand("acc_credit", "/credit-control", "Accounts, GST & Payroll", "Party Credit & Cashflow Check", "High credit days aur open SO review.", "Account Master credit days aur high-value open Sales Orders dekhkar cashflow suggestions do."),

        // Team, Shifts & Audits
        AiPowerCommand("tm_chat_send", "/announce", "Team, Shifts & Audits", "Draft Team Chat Broadcast", "Channel post preview & confirm.", "Aaj ke urgent updates par Team Chat mein post karne ke liye SEND_TEAM_CHAT_MESSAGE Action Preview Card banao.", true),
        AiPowerCommand("tm_att_log", "/attendance", "Team, Shifts & Audits", "Log Shift Attendance Card", "Present/Late/Overtime entry card.", "Staff ki daily Shift Attendance (LOG_SHIFT_ATTENDANCE) record karne ke liye Action Preview Card banao.", true),
        AiPowerCommand("tm_handover", "/handover", "Team, Shifts & Audits", "Shift Handover Note", "Next shift supervisor ke liye brief.", "Active PRCs, breakdowns aur Pending QC dekhkar Night/Next shift ke liye crisp Shift Handover Note likho."),
        AiPowerCommand("tm_users", "/pending-users", "Team, Shifts & Audits", "Pending User Approvals", "Staff role & online status summary.", "User Master mein kitne members pending approval, online ya read-only hain summary table do."),
        AiPowerCommand("tm_ot_audit", "/ot-summary", "Team, Shifts & Audits", "Overtime & Attendance Audit", "Shift attendance aur OT hours summary.", "Shift Attendance logs se department-wise Present, Late, Absent aur OT hours table do."),
        AiPowerCommand("tm_drive_help", "/drive-relay", "Team, Shifts & Audits", "5 TB Drive Relay Guide", "Sabhi staff uploads admin drive mein kaise jayein.", "Explain clearly how the Company 5 TB Drive Relay works and how uploads complete without 403 errors."),
        AiPowerCommand("tm_sync_health", "/cloud-health", "Team, Shifts & Audits", "Cloud Sync & Health Check", "Collections health aur backup advice.", "Live workspace records aur diagnostics dekhkar batao saare collections healthy hain ya Auto-Fix chahiye."),
        AiPowerCommand("tm_role_sop", "/role-duties", "Team, Shifts & Audits", "Department Daily Duty Chart", "Har department ke 3 golden ERP rules.", "Har department (Store, Purchase, Production, QC, Maintenance, Dispatch) ke liye roz ke 3 golden ERP rules banao."),

        // Vision, Voice & Dost Fun
        AiPowerCommand("vis_slip", "/scan-slip", "Vision, Voice & Dost Fun", "Slip / Challan Photo to ERP", "Attach photo -> Action Preview Card.", "Is attached photo/slip/challan/note ko padho: Party, Item, Qty, Heat/Batch No, Date extract karke table aur Action Preview Card (GRN / Indent / QC) banao.", true),
        AiPowerCommand("vis_mtc", "/scan-mtc", "Vision, Voice & Dost Fun", "MTC / Test Report Reader", "Attach MTC -> Grade & Heat No check.", "Is attached MTC / inspection report se Heat Number, Grade, chemical/mechanical values extract karke check karo."),
        AiPowerCommand("vis_defect", "/scan-defect", "Vision, Voice & Dost Fun", "Valve Defect Photo Analyst", "Crack/porosity root cause + Rejection card.", "Is attached valve/casting defect photo ko analyze karke probable defect type, root cause aur LOG_MANUAL_REJECTION / LOG_QC_INSPECTION Action Card suggest karo.", true),
        AiPowerCommand("vis_invoice", "/scan-bill", "Vision, Voice & Dost Fun", "Supplier Bill Photo Extractor", "Bill se GSTIN, Invoice No & Total nikalo.", "Is attached bill/invoice photo se Supplier, GSTIN, Invoice No, Qty aur Amount extract karke GRN ya Voucher Action Card banao.", true),
        AiPowerCommand("fun_roast", "/roast-data", "Vision, Voice & Dost Fun", "Funny Audit of Messy Data", "Dost pyaar se adhoora data pakdega.", "Dost mode ON! Is screen ya poore ERP ke adhoore fields aur pending kaam par funny Hinglish banter maaro aur solve karne ke Action Cards do.", true),
        AiPowerCommand("fun_chai", "/chai-break", "Vision, Voice & Dost Fun", "30-Sec Chai Break Joke + Tip", "Rajkot factory humor + ERP shortcut.", "Ek funny Rajkot manufacturing / valve shop-floor joke sunao aur active screen ke liye ek super-useful shortcut tip do!"),
        AiPowerCommand("fun_motivate", "/josh", "Vision, Voice & Dost Fun", "Shift Josh & Pep Talk", "Team GVPL ke liye friendly Hinglish boost.", "Aaj pressure wale din ke liye Dost style mein ek energetic, funny Hinglish team pep talk likho."),
        AiPowerCommand("fun_translate_en", "/to-english", "Vision, Voice & Dost Fun", "Hinglish to Formal English", "Rough Hinglish ko classy English banao.", "Upar diye ya mere agle message ko polished business English mein convert karo (no emojis)."),
        AiPowerCommand("fun_translate_hi", "/to-hindi", "Vision, Voice & Dost Fun", "Technical Note Simplifier", "Technical jargon ko simple bhasha mein explain karo.", "Active screen ke technical data ya jargon ko ekdum aasaan aur clear language mein translate karke explain karo."),
        AiPowerCommand("fun_voice_ready", "/sunao-brief", "Vision, Voice & Dost Fun", "Hands-Free Audio Summary", "Sunao button ke liye short bolne layak brief.", "Give a crisp 4-line spoken summary of this screen without tables or markdown symbols so it sounds natural when read aloud.")
    )

    fun resolveGuide(destination: ErpDestination, subSection: String = ""): ErpModuleExplainGuide {
        val cleanSub = subSection.trim().uppercase()
        if (cleanSub.isNotEmpty()) {
            moduleExplainGuides["${destination.name}:$cleanSub"]?.let { return it }
            moduleExplainGuides[cleanSub]?.let { return it }
            if (cleanSub.contains("OUTSOURCE")) moduleExplainGuides["OUTSOURCE"]?.let { return it }
            if (cleanSub.contains("PACKING") || cleanSub.contains("DISPATCH")) moduleExplainGuides["PACKING_DISPATCH"]?.let { return it }
        }
        return moduleExplainGuides[destination.name] ?: moduleExplainGuides.getValue("DASHBOARD")
    }

    fun compactGuidesReference(): String = moduleExplainGuides.values.joinToString("\n") { g ->
        "- ${g.key} (${g.title}): ${g.whatItDoes} Fields: ${g.keyFields.joinToString(", ") { it.label }}"
    }
}
