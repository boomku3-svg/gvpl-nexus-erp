package com.example.data

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Populates realistic Ghanshyam Valves Pvt Ltd operational data across all ERP modules
 * in Cloud Firestore. Every record is editable or clearable from Configuration.
 */
object GvplSampleSeeder {

    suspend fun seedAll(
        db: FirebaseFirestore,
        workspaceId: String,
        uid: String,
        memberUids: List<String>
    ) {
        val ws = db.collection("workspaces").document(workspaceId)

        // Helper to commit in Firestore batch chunks (max 400 ops per batch)
        val operations = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

        // 1. Company Info
        operations += ws.collection("company_info").document("main") to
            CompanyInfo().toCreateMap(uid, memberUids)

        // 2. Configuration & Reference Masters
        val masters = listOf(
            // HSN Master (exact codes from GVPL ERP)
            ConfigMasterRecord(masterType = "HSN", code = "84818030", name = "Industrial Forged & Cast Valves", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Gate, Globe, Check, Ball Valves"),
            ConfigMasterRecord(masterType = "HSN", code = "84819090", name = "Valve Trim & Spare Parts", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Stems, Seat Rings, Gland Bush, Discs"),
            ConfigMasterRecord(masterType = "HSN", code = "721410", name = "ROUND BAR", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Carbon & Alloy Steel Round Bars"),
            ConfigMasterRecord(masterType = "HSN", code = "720711", name = "RCS / SQUARE BAR", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "ASTM A105 RCS/Square Billets"),
            ConfigMasterRecord(masterType = "HSN", code = "72189990", name = "FORGING", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Stainless Steel Closed-Die Forgings"),
            ConfigMasterRecord(masterType = "HSN", code = "73181500", name = "Fasteners, Studs & Eye Bolts", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "ASTM A193 Gr. B7 / B8 / B8M Bolts"),
            ConfigMasterRecord(masterType = "HSN", code = "73259910", name = "Cast Valve Bodies & Plugs", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Investment & Sand Castings CF8M/CA-15/WCB"),
            ConfigMasterRecord(masterType = "HSN", code = "73261990", name = "Forged Steel Valve Bodies & Bonnets", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "A105 Forged Body & Bonnet Blanks"),
            ConfigMasterRecord(masterType = "HSN", code = "84841090", name = "Gland Packing & Grafoil Rings", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Inconel Wire Reinforced Graphite Packing"),
            ConfigMasterRecord(masterType = "HSN", code = "84849000", name = "SPW GASKET", numericA = 9.0, numericB = 9.0, numericC = 18.0, refCode = "18% GST", details = "Spiral Wound SS316/L + Graphite Gaskets"),

            // Tax Master
            ConfigMasterRecord(masterType = "TAX", code = "CGST-P", name = "CGST (Purchase)", category = "Purchase", refCode = "CGST (I/P)", subtitle = "Basic Amount", flagB = true, numericA = 9.0),
            ConfigMasterRecord(masterType = "TAX", code = "SGST-P", name = "SGST (Purchase)", category = "Purchase", refCode = "SGST (I/P)", subtitle = "Basic Amount", flagB = true, numericA = 9.0),
            ConfigMasterRecord(masterType = "TAX", code = "IGST-P", name = "IGST (Purchase)", category = "Purchase", refCode = "IGST (I/P)", subtitle = "Basic Amount", flagB = true, numericA = 18.0),
            ConfigMasterRecord(masterType = "TAX", code = "TCS-P", name = "TCS on Purchase", category = "Purchase", refCode = "TCS ON PURCHASE", subtitle = "Net Amount", flagB = true, numericA = 0.1),
            ConfigMasterRecord(masterType = "TAX", code = "TDS-P", name = "TDS 94Q Purchase", category = "Purchase", refCode = "TDS PAYABLE A/C (94Q)", subtitle = "Basic Amount", flagB = false, numericA = 0.1),
            ConfigMasterRecord(masterType = "TAX", code = "CGST-S", name = "CGST (Sales)", category = "Sales", refCode = "CGST (O/P)", subtitle = "Basic Amount", flagB = true, numericA = 9.0),
            ConfigMasterRecord(masterType = "TAX", code = "SGST-S", name = "SGST (Sales)", category = "Sales", refCode = "SGST (O/P)", subtitle = "Basic Amount", flagB = true, numericA = 9.0),
            ConfigMasterRecord(masterType = "TAX", code = "IGST-S", name = "IGST (Sales)", category = "Sales", refCode = "IGST (O/P)", subtitle = "Basic Amount", flagB = true, numericA = 18.0),

            // Tax Class
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-LP", name = "GST Local Purchase", category = "Purchase", refCode = "Purchase Account GST", flagA = true),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-CP", name = "GST Central Purchase", category = "Purchase", refCode = "Purchase Account IGST"),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-JWP", name = "Jobwork Local", category = "Purchase", refCode = "Purchase Account GST JOBWORK"),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-LS", name = "GST Local Sales", category = "Sales", refCode = "Sales Account GST", flagA = true),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-CS", name = "GST Central Sales", category = "Sales", refCode = "Sales Account IGST"),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-EXP", name = "Export With Payment", category = "Sales", refCode = "Sales Account IGST"),
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "TC-EXM", name = "Exempted (Nil Rated)", category = "Sales", refCode = "Exempted Sales (Nil Rated)"),

            // Expense Master
            ConfigMasterRecord(masterType = "EXPENSE", code = "EXP-FRT", name = "Freight", category = "Sales", refCode = "FREIGHT CHARGES", numericA = 1.0, subtitle = "Fixed", flagB = true),
            ConfigMasterRecord(masterType = "EXPENSE", code = "EXP-PF", name = "Packing & Forwarding", category = "Sales", refCode = "PACKING AND FORWARDING CHARGES", numericA = 2.0, subtitle = "Fixed", flagB = true),
            ConfigMasterRecord(masterType = "EXPENSE", code = "EXP-RND", name = "ROUNDED OFF", category = "Purchase", refCode = "ROUNDED OFF", numericA = 99.0, subtitle = "Fixed", flagB = true),

            // Group Master
            ConfigMasterRecord(masterType = "GROUP", code = "CP", name = "Capital Account", category = "Liabilities", refCode = "Balance Sheet"),
            ConfigMasterRecord(masterType = "GROUP", code = "CA", name = "Current Assets", category = "Assets", refCode = "Balance Sheet"),
            ConfigMasterRecord(masterType = "GROUP", code = "CL", name = "Current Liabilities", category = "Liabilities", refCode = "Balance Sheet"),
            ConfigMasterRecord(masterType = "GROUP", code = "PA", name = "Purchase Account", category = "Expenses", refCode = "Trading Account"),
            ConfigMasterRecord(masterType = "GROUP", code = "SA", name = "Sales Account", category = "Income", refCode = "Trading Account"),
            ConfigMasterRecord(masterType = "GROUP", code = "ED", name = "Expenses (Direct)", category = "Expenses", refCode = "Trading Account"),

            // Transport & Terms
            ConfigMasterRecord(masterType = "TRANSPORT", code = "24AJUPC6391H2ZV", name = "CHAUDHARY PARCEL", details = "Shapar Veraval Transport Nagar, RAJKOT"),
            ConfigMasterRecord(masterType = "TRANSPORT", code = "24AABCV4510K1Z2", name = "VRL LOGISTICS LTD.", details = "Gondal Road, RAJKOT"),
            ConfigMasterRecord(masterType = "TERMS", code = "TRM-PO-01", name = "Standard Valve Material Purchase Terms", category = "Purchase Order", flagA = true, details = "1. Supply with EN 10204 3.1 MTC.\n2. Heat number must be hard-stamped on each forging/bar.\n3. Payment 30 days from GRN & QC approval."),
            ConfigMasterRecord(masterType = "TERMS", code = "TRM-SO-01", name = "Standard Dispatch & Warranty Terms", category = "Sales / Dispatch", flagA = true, details = "1. Tested as per API 598.\n2. Warranty 12 months from commissioning or 18 months from dispatch."),

            // Test Types
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "TT-HYD", name = "Hydrostatic Shell & Seat Test (API 598)", numericA = 100.0, numericB = 100.0, numericC = 100.0, details = "100% valve testing per API 598"),
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "TT-PMI", name = "Positive Material Identification (PMI)", numericA = 2.0, numericB = 4.0, numericC = 6.0, details = "Alloy spectrometer check per heat batch"),
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "TT-RT", name = "Radiography Examination (ASME B16.34)", numericA = 1.0, numericB = 2.0, numericC = 3.0, details = "Critical casting sections X-Ray / Gamma"),
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "TT-MPI", name = "Magnetic Particle Inspection (MPI)", numericA = 2.0, numericB = 5.0, numericC = 10.0, details = "Surface discontinuity check on A105/WCB"),

            // Currency Master
            ConfigMasterRecord(masterType = "CURRENCY", code = "INR", name = "Indian Rupee", subtitle = "Rs.", numericA = 1.0),
            ConfigMasterRecord(masterType = "CURRENCY", code = "USD", name = "US Dollar", subtitle = "$", numericA = 84.50),
            ConfigMasterRecord(masterType = "CURRENCY", code = "EUR", name = "Euro", subtitle = "EUR", numericA = 91.20),
            ConfigMasterRecord(masterType = "CURRENCY", code = "AED", name = "UAE Dirham", subtitle = "AED", numericA = 23.00),

            // Item Categories
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "FG", name = "Finish Goods", refCode = "NA", flagA = false, flagB = true),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "CON", name = "Consumable", refCode = "NA"),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "RM", name = "Raw Material", refCode = "NA", flagB = true),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "SF", name = "Semi Finish", refCode = "NA", flagB = true),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "MCH", name = "Machineries", refCode = "NA"),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "GUG", name = "Gauges & Instruments", refCode = "NA", flagB = true),
            ConfigMasterRecord(masterType = "ITEM_CATEGORY", code = "PKG", name = "Packing Material", refCode = "NA"),

            // Material Grades (with colour codes & Scrap Group links)
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-01", name = "ASTM A 105", colorCode = "BLUE", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-02", name = "ASTM A 182 Gr. F-304/L", colorCode = "GREEN", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-03", name = "ASTM A 182 Gr. F-316/L", colorCode = "RED", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-04", name = "ASTM A 193 Gr. B7", colorCode = "YELLOW", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-05", name = "ASTM A 194 GR. 8M", colorCode = "WHITE", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-06", name = "ASTM A 217 GR. CA-15", colorCode = "ORANGE", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-07", name = "ASTM A 351 GR. CF8M", colorCode = "PURPLE", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-08", name = "ASTM A 216 GR. WCB", colorCode = "GREY", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-09", name = "ASTM A 479 TYPE SS304", colorCode = "GREEN", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-10", name = "ASTM A 479 TYPE SS410", colorCode = "BLACK", refCode = "Scrap & Waste"),
            ConfigMasterRecord(masterType = "MATERIAL_GRADE", code = "MG-11", name = "EN1A", colorCode = "BROWN", refCode = "Scrap & Waste"),

            // Scrap Group, Machine Master, Gauges & Instruments
            ConfigMasterRecord(masterType = "SCRAP_GROUP", code = "SCR-01", name = "Scrap & Waste", refCode = "NOS"),
            ConfigMasterRecord(masterType = "SCRAP_GROUP", code = "SCR-02", name = "SS 316/304 Turning Scrap", refCode = "KGS"),
            ConfigMasterRecord(masterType = "MACHINE", code = "MC-01", name = "CNC1", subtitle = "Jyoti DX-200 CNC Turning Center", refCode = "Finish Machining", flagA = true, details = "Installed 04-08-2026 | Preventive Maintenance Active"),
            ConfigMasterRecord(masterType = "MACHINE", code = "MC-02", name = "VMC-01", subtitle = "BFW Agni+ 3-Axis VMC", refCode = "VMC Machining", flagA = true, details = "Body flange & bonnet drilling"),
            ConfigMasterRecord(masterType = "MACHINE", code = "MC-03", name = "HYD-RIG-01", subtitle = "Hydrostatic Valve Test Bench 400 Bar", refCode = "Testing", flagA = true, details = "API 598 Shell & Seat high-pressure rig"),
            ConfigMasterRecord(masterType = "GAUGE", code = "GG-01", name = "Digital Vernier Caliper 0-300mm (Mitutoyo)", category = "Gauges & Instruments", refCode = "90173010", numericA = 18.0, details = "Calibrated till Dec-2027"),
            ConfigMasterRecord(masterType = "GAUGE", code = "GG-02", name = "NPT Thread Plug Gauge 1/2\" to 2\"", category = "Gauges & Instruments", refCode = "90318000", numericA = 18.0, details = "ANSI/ASME B1.20.1 Go / No-Go"),
            ConfigMasterRecord(masterType = "GAUGE", code = "GG-03", name = "Master Pressure Gauge 0-400 Bar (Glycerin)", category = "Gauges & Instruments", refCode = "90262000", numericA = 18.0, details = "NABL Certified"),

            // User Categories, Departments, Designations, Shift
            ConfigMasterRecord(masterType = "USER_CATEGORY", code = "UC-1", name = "Office Staff", flagA = false),
            ConfigMasterRecord(masterType = "USER_CATEGORY", code = "UC-2", name = "Worker", flagA = true),
            ConfigMasterRecord(masterType = "USER_CATEGORY", code = "UC-3", name = "Quality Inspector", flagA = true),
            ConfigMasterRecord(masterType = "DEPARTMENT", code = "DEP-1", name = "Administration", details = "Management, Sales, Purchase & Store"),
            ConfigMasterRecord(masterType = "DEPARTMENT", code = "DEP-2", name = "Production", details = "CNC, VMC, Forging, Assembly & Dispatch"),
            ConfigMasterRecord(masterType = "DEPARTMENT", code = "DEP-3", name = "Quality Assurance", details = "NDT, Line/Final Inspection & Hydrostatic Lab"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-1", name = "Managing Director"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-2", name = "Sales Executive"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-3", name = "Purchase Executive"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-4", name = "Production Supervisor"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-5", name = "Sr. QC Engineer"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-6", name = "Store Executive"),
            ConfigMasterRecord(masterType = "DESIGNATION", code = "DES-7", name = "Dispatch Executive"),
            ConfigMasterRecord(masterType = "SHIFT", code = "SHF-1", name = "Day Shift", subtitle = "08:00:00 - 20:00:00", numericA = 12.0, details = "Lunch: 13:00 - 13:45 | 12.0 Hrs")
        )
        masters.forEachIndexed { idx, rec ->
            operations += ws.collection("config_masters").document("cm_${idx + 1}") to
                rec.toCreateMap(uid, memberUids)
        }

        // 3. Employees (from GVPL legacy User Master)
        val fullPerms = ErpConstants.PERMISSION_MODULES.associateWith { "RWMDA" }
        val employees = listOf(
            EmployeeRecord(empCode = "GVPL1000", name = "Mr. Hiren Korat", category = "Office Staff", department = "Administration", designation = "Managing Director", shift = "Day Shift", phone = "9327907910", email = "sales@gevalves.in", joiningDate = "01-04-2020", role = "admin", permissions = fullPerms),
            EmployeeRecord(empCode = "GVPL1001", name = "Kishan Bhai", category = "Office Staff", department = "Administration", designation = "Sales Executive", shift = "Day Shift", phone = "9327907910", email = "kishan@gevalves.in", joiningDate = "15-05-2022", role = "staff", permissions = mapOf("Account Master" to "RWM", "Production" to "R", "Packing & Dispatch" to "RWM")),
            EmployeeRecord(empCode = "GVPL1011", name = "Jayesh", category = "Worker", department = "Administration", designation = "Store Executive", shift = "Day Shift", phone = "7096636143", email = "store@gevalves.in", joiningDate = "10-08-2023", role = "staff", permissions = mapOf("Store" to "RWMDA", "Item Master" to "RW", "Purchase" to "R")),
            EmployeeRecord(empCode = "GVPL1012", name = "Jaydip", category = "Quality Inspector", department = "Quality Assurance", designation = "Sr. QC Engineer", shift = "Day Shift", phone = "7359306677", email = "qc@gevalves.in", joiningDate = "01-02-2024", role = "qc", permissions = mapOf("Quality & NDT" to "RWMDA", "Production" to "RWM", "Store" to "R")),
            EmployeeRecord(empCode = "GVPL1020", name = "FAIZAL", category = "Office Staff", department = "Administration", designation = "Purchase Executive", shift = "Day Shift", phone = "7096054786", email = "purchase@gevalves.in", joiningDate = "12-01-2025", role = "staff", permissions = mapOf("Purchase" to "RWMDA", "Account Master" to "RWM", "Store" to "R"))
        )
        employees.forEachIndexed { idx, emp ->
            operations += ws.collection("employees").document("emp_${idx + 1}") to
                emp.toCreateMap(uid, memberUids)
        }

        // 4. Account Master — Customers, Suppliers, Vendors (from GVPL ERP screenshots)
        val parties = listOf(
            // Customers
            PartyRecord(partyType = "CUSTOMER", partyCode = "CUST-01", companyName = "HAWA ENGINEERS LTD.", contactPerson = "Mr. ABDULABHAI", mobile = "9979882386", whatsapp = "9979882386", email = "procurement@hawaengineers.com", gstin = "24AAACH1284F1Z2", pan = "AAACH1284F", creditDays = 45, city = "Ahmedabad", pincode = "382445", address = "Plot 129, Phase-II, GIDC Vatva, Ahmedabad, Gujarat"),
            PartyRecord(partyType = "CUSTOMER", partyCode = "CUST-02", companyName = "JSN ENTERPRISE", contactPerson = "Mr. RUSHI JANI", mobile = "9374275997", whatsapp = "9374275997", email = "jsn.enterprise@gmail.com", gstin = "24ABFPJ4421N1Z5", pan = "ABFPJ4421N", creditDays = 30, city = "Vadodara", pincode = "390010", address = "Makarpura GIDC Estate, Vadodara, Gujarat"),
            PartyRecord(partyType = "CUSTOMER", partyCode = "CUST-03", companyName = "J G VALVES & FITTINGS (I) PVT. LTD.", contactPerson = "Mr. SUNIL CHAVAN", mobile = "9449596935", whatsapp = "9449596935", email = "purchase@jgvalves.in", gstin = "27AABCJ8812D1Z9", pan = "AABCJ8812D", creditDays = 45, state = "Maharashtra", city = "Pune", pincode = "411026", address = "MIDC Bhosari Industrial Area, Pune, Maharashtra"),
            PartyRecord(partyType = "CUSTOMER", partyCode = "CUST-04", companyName = "CESARE BONETTI INTERNATIONAL PRIVATE LIMITED", contactPerson = "GANESH GOVAVI", mobile = "7888001294", whatsapp = "7888001294", email = "sourcing@cesarebonetti.in", gstin = "27AAACC9104E1Z1", pan = "AAACC9104E", creditDays = 60, state = "Maharashtra", city = "Mumbai", pincode = "400072", address = "Andheri East Industrial Estate, Mumbai, Maharashtra"),
            // Suppliers
            PartyRecord(partyType = "SUPPLIER", partyCode = "SUP-01", companyName = "NEON TECHNOCAST PVT. LTD.", contactPerson = "Mr. Rajesh Patel", mobile = "9737931133", email = "sales@neontechnocast.com", gstin = "24AADCN6721M1Z8", pan = "AADCN6721M", creditDays = 30, city = "Rajkot", pincode = "360024", address = "Shapar Veraval GIDC, Rajkot, Gujarat"),
            PartyRecord(partyType = "SUPPLIER", partyCode = "SUP-02", companyName = "STELLOY TECHNOCAST PVT. LTD.", contactPerson = "Mr. Nilesh Shah", mobile = "7698221076", email = "dispatch@stelloycast.com", gstin = "24AAGCS4209K1Z3", pan = "AAGCS4209K", creditDays = 30, city = "Rajkot", pincode = "360024", address = "Lodhika Metoda GIDC, Rajkot, Gujarat"),
            PartyRecord(partyType = "SUPPLIER", partyCode = "SUP-03", companyName = "JAIN STEEL INDUSTRIES", contactPerson = "Mr. Suresh Jain", mobile = "9904400506", email = "sales@jainsteel.in", gstin = "24AABCJ3190H1Z7", pan = "AABCJ3190H", creditDays = 30, city = "Ahmedabad", pincode = "380024", address = "Odhav Steel Market, Ahmedabad, Gujarat"),
            PartyRecord(partyType = "SUPPLIER", partyCode = "SUP-04", companyName = "ANANDMAYEE FORGINGS PVT. LTD.", contactPerson = "Mr. Deepak Trivedi", mobile = "8860517655", email = "info@anandmayeeforgings.com", gstin = "24AADCA5512P1Z4", pan = "AADCA5512P", creditDays = 45, city = "Rajkot", pincode = "360024", address = "Veraval Industrial Zone, Rajkot, Gujarat"),
            PartyRecord(partyType = "SUPPLIER", partyCode = "SUP-05", companyName = "PACKLON INDUSTRIES", contactPerson = "Sachin Ghanshyambhai Patel", mobile = "8866792951", email = "packlon.rajkot@gmail.com", gstin = "24ABKPP1904C1Z6", pan = "ABKPP1904C", creditDays = 15, city = "Rajkot", pincode = "360024", address = "Shapar Main Road, Rajkot, Gujarat"),
            // Jobwork Vendors
            PartyRecord(partyType = "VENDOR", partyCode = "VND-01", companyName = "AASHUTOSH ENGINEERING COMPANY", contactPerson = "KAUSHIK BHAI", mobile = "8000699317", gstin = "24AABFA7812R1Z3", pan = "AABFA7812R", creditDays = 15, city = "Rajkot", pincode = "360024", address = "PLOT NO.-6, SUR. NO. 231, SHED NO-3, OPP. AVINASH STEEL, VERAVAL (SHAPAR), DIST. RAJKOT-360024"),
            PartyRecord(partyType = "VENDOR", partyCode = "VND-02", companyName = "HARIKRUSHNA TECHNO FORGE", contactPerson = "RENISHBHAI", mobile = "9998018565", gstin = "24AAFCH3390L1Z1", pan = "AAFCH3390L", creditDays = 30, city = "Rajkot", pincode = "360024", address = "Survey No.-64, Plot No.-11, SIDC Main Road, Nr. Sanjivani Casting, Ta. Kotda Sangani, Rajkot"),
            PartyRecord(partyType = "VENDOR", partyCode = "VND-03", companyName = "RADHARAMAN INDUSTRIES", contactPerson = "NARENDRABHAI", mobile = "9722260041", gstin = "24AABFR6601K1Z8", pan = "AABFR6601K", creditDays = 30, city = "Rajkot", pincode = "360024", address = "SURVEY NO.- 59/1, PLOT NO.- 6, NEAR SHREE AMBIKA RING FORGE, SIDC ROAD, VERAVAL-SHAPAR-360024"),
            PartyRecord(partyType = "VENDOR", partyCode = "VND-04", companyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.", contactPerson = "UTTAM BHAI", mobile = "8140038097", gstin = "24AAGCS8102B1Z2", pan = "AAGCS8102B", creditDays = 30, city = "Rajkot", pincode = "360024", address = "Survey No. 120/1, Plot No. 4, B/H. Ishwar Weighbridge, Padavala Veraval Road, Rajkot-360024")
        )
        parties.forEachIndexed { idx, p ->
            operations += ws.collection("parties").document("party_${idx + 1}") to
                p.toCreateMap(uid, memberUids)
        }

        // 5. Item Master & BOMs
        val items = listOf(
            // Finish Goods
            ItemRecord(itemType = "FINISH_GOODS", itemCode = "FG-GV15-A105", itemName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+FST.6, B7, H/W", category = "GATE VALVE", groupName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD", materialGrade = "ASTM A 105", uom = "NOS", hsnCode = "84818030", gstPercent = 18.0, price = 1850.0, weightKg = 2.15, minStockQty = 50.0, stockQty = 42.0, wipQty = 102.0, demandQty = 200.0, poQty = 0.0, pendingQcQty = 12.0, bomSummary = "15MM BODY 800# A-105|1\n15/20MM BONNET 800# A-105|1\n15/20/25MM GATE STEM 800# SS316|1\n15MM GATE SEAT RING SS316+ST.6|2\n15/20MM GGC GASKET 800# SPW|1\n15/20MM GGC HEX BOLT A193 GR. B7|4"),
            ItemRecord(itemType = "FINISH_GOODS", itemCode = "FG-GL25-A105", itemName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD, TRIM-SS316, B7M, H/W", category = "GLOBE VALVE", groupName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD", materialGrade = "ASTM A 105", uom = "NOS", hsnCode = "84818030", gstPercent = 18.0, price = 2640.0, weightKg = 3.85, minStockQty = 40.0, stockQty = 25.0, wipQty = 280.0, demandQty = 500.0, poQty = 0.0, pendingQcQty = 18.0, bomSummary = "25MM GLOBE BODY 800# A-105|1\n25MM GLOBE BONNET A-105|1\n25MM GLOBE PLUG 800# CF8|1\n25MM GGC GASKET 800# SPW SS316/L|1"),
            ItemRecord(itemType = "FINISH_GOODS", itemCode = "FG-GL25-NPT", itemName = "25MM RB GLOBE VALVE 800# A-105 SE NPT-F, TRIM-SS316+FST.6, B7, H/W", category = "GLOBE VALVE", groupName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD", materialGrade = "ASTM A 105", uom = "NOS", hsnCode = "84818030", gstPercent = 18.0, price = 2780.0, weightKg = 3.90, minStockQty = 30.0, stockQty = 10.0, wipQty = 60.0, demandQty = 200.0, poQty = 0.0, pendingQcQty = 0.0),
            ItemRecord(itemType = "FINISH_GOODS", itemCode = "FG-BV25-F304", itemName = "3PC 25MM FB BALL VALVE 800# F304 TRIM-SS304, SOCKET WELD, PTFE, LEVER OPERATED", category = "BALL VALVE", groupName = "25MM BALL VALVE F304", materialGrade = "ASTM A 182 Gr. F-304/L", uom = "NOS", hsnCode = "84818030", gstPercent = 18.0, price = 3450.0, weightKg = 3.20, minStockQty = 20.0, stockQty = 35.0, wipQty = 40.0, demandQty = 60.0),
            ItemRecord(itemType = "FINISH_GOODS", itemCode = "FG-YS40-WCB", itemName = "40MM Y STRAINER WCB FLANGED 150# RF", category = "STRAINER", groupName = "CAST Y STRAINER WCB", materialGrade = "ASTM A 216 GR. WCB", uom = "NOS", hsnCode = "84818030", gstPercent = 18.0, price = 4250.0, weightKg = 6.40, minStockQty = 10.0, stockQty = 4.0, wipQty = 10.0, demandQty = 24.0),

            // Raw Materials
            ItemRecord(itemType = "RAW_MATERIAL", itemCode = "RM-RCS65-A105", itemName = "65X65MM RCS BAR A-105 (2830/1018)", category = "ROUND BAR", materialGrade = "ASTM A 105", uom = "KGS", hsnCode = "720711", gstPercent = 18.0, price = 78.50, weightKg = 1.0, minStockQty = 500.0, stockQty = 1840.0, demandQty = 2200.0, poQty = 600.0),
            ItemRecord(itemType = "RAW_MATERIAL", itemCode = "RM-RB56-A105", itemName = "56MM ROUND BAR A105 (1018 GRADE)", category = "ROUND BAR", materialGrade = "ASTM A 105", uom = "KGS", hsnCode = "721410", gstPercent = 18.0, price = 76.00, weightKg = 1.0, minStockQty = 400.0, stockQty = 920.0, demandQty = 1200.0, poQty = 500.0),
            ItemRecord(itemType = "RAW_MATERIAL", itemCode = "RM-RB56-316L", itemName = "56MM ROUND BAR SS316/L", category = "ROUND BAR", materialGrade = "ASTM A 182 Gr. F-316/L", uom = "KGS", hsnCode = "72221991", gstPercent = 18.0, price = 345.00, weightKg = 1.0, minStockQty = 250.0, stockQty = 410.0, demandQty = 600.0, poQty = 200.0),
            ItemRecord(itemType = "RAW_MATERIAL", itemCode = "RM-RB70-304L", itemName = "70MM ROUND BAR SS304/L", category = "ROUND BAR", materialGrade = "ASTM A 182 Gr. F-304/L", uom = "KGS", hsnCode = "72221991", gstPercent = 18.0, price = 252.00, weightKg = 1.0, minStockQty = 250.0, stockQty = 315.0, demandQty = 450.0),

            // Semi Finish
            ItemRecord(itemType = "SEMI_FINISH", itemCode = "SF-BD25-A105", itemName = "25MM BODY 800# A-105", category = "BODY", materialGrade = "ASTM A 105", uom = "NOS", hsnCode = "73261990", gstPercent = 18.0, price = 420.0, weightKg = 1.65, minStockQty = 100.0, stockQty = 340.0, wipQty = 450.0, demandQty = 750.0),
            ItemRecord(itemType = "SEMI_FINISH", itemCode = "SF-BN25-A105", itemName = "25MM GLOBE BONNET A-105", category = "BONNET", materialGrade = "ASTM A 105", uom = "NOS", hsnCode = "73261990", gstPercent = 18.0, price = 310.0, weightKg = 1.10, minStockQty = 100.0, stockQty = 210.0, wipQty = 500.0, demandQty = 900.0),
            ItemRecord(itemType = "SEMI_FINISH", itemCode = "SF-PL25-CF8", itemName = "25MM GLOBE PLUG 800# CF8", category = "PLUG", materialGrade = "ASTM A 351 GR. CF8M", uom = "NOS", hsnCode = "73259910", gstPercent = 18.0, price = 185.0, weightKg = 0.28, minStockQty = 100.0, stockQty = 40.0, wipQty = 0.0, demandQty = 280.0, poQty = 250.0),
            ItemRecord(itemType = "SEMI_FINISH", itemCode = "SF-PL25-CA15", itemName = "25MM GLOBE PLUG 800# CA-15", category = "PLUG", materialGrade = "ASTM A 217 GR. CA-15", uom = "NOS", hsnCode = "73259910", gstPercent = 18.0, price = 165.0, weightKg = 0.27, minStockQty = 50.0, stockQty = 500.0, demandQty = 300.0, poQty = 50.0),

            // Consumables
            ItemRecord(itemType = "CONSUMABLE", itemCode = "CN-GSK-SPW", itemName = "15/20MM GGC GASKET 800# SPW SS316/L + GRAPHITE (40 X 30.6 X 3.2MM)", category = "GASKET", materialGrade = "ASTM A 182 Gr. F-316/L", uom = "NOS", hsnCode = "84849000", gstPercent = 18.0, price = 34.0, minStockQty = 300.0, stockQty = 480.0, demandQty = 800.0),
            ItemRecord(itemType = "CONSUMABLE", itemCode = "CN-BLT-B7", itemName = "15/20MM GGC HEX BOLT A193 GR. B7 (M8 X 28MM)", category = "HEX BOLT", materialGrade = "ASTM A 193 Gr. B7", uom = "NOS", hsnCode = "73181500", gstPercent = 18.0, price = 18.0, minStockQty = 500.0, stockQty = 1200.0, demandQty = 2000.0),
            ItemRecord(itemType = "CONSUMABLE", itemCode = "CN-YKB-EN1A", itemName = "15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)", category = "YOKE BUSH", materialGrade = "EN1A", uom = "NOS", hsnCode = "84819090", gstPercent = 18.0, price = 42.0, minStockQty = 200.0, stockQty = 100.0, demandQty = 500.0),

            // Packing Material
            ItemRecord(itemType = "PACKING_MATERIAL", itemCode = "PK-BOX-1811", itemName = "18*11*12 inch Heavy Duty 5-Ply Corrugated Box", category = "Box", uom = "NOS", hsnCode = "48191010", gstPercent = 18.0, price = 85.0, weightKg = 0.75, minStockQty = 100.0, stockQty = 240.0),
            ItemRecord(itemType = "PACKING_MATERIAL", itemCode = "PK-CRT-EXP", itemName = "ISPM-15 Fumigated Wooden Export Crate (36*24*24 inch)", category = "Crate", uom = "NOS", hsnCode = "44151000", gstPercent = 18.0, price = 1450.0, weightKg = 14.5, minStockQty = 15.0, stockQty = 28.0),
            ItemRecord(itemType = "PACKING_MATERIAL", itemCode = "PK-CAP-25R", itemName = "25MM GGCB VALVE SOCKET END CAP (RED COLOUR)", category = "End Cap", uom = "NOS", hsnCode = "39235090", gstPercent = 18.0, price = 6.50, weightKg = 0.02, minStockQty = 500.0, stockQty = 850.0, demandQty = 1000.0),

            // Product Group / BOM
            ItemRecord(itemType = "PRODUCT_GROUP", itemCode = "BOM-GV15", itemName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD (TRIM-16)", category = "BOM Assembly", materialGrade = "ASTM A 105", uom = "SET", hsnCode = "84818030", bomSummary = "15MM BODY 800# A-105|1\n15/20MM BONNET 800# A-105|1\n15MM GATE SEAT RING SS316+ST.6|2\n15/20/25MM GATE STEM 800# SS316|1\n15/20MM GGC GASKET 800# SPW|1\n15/20MM GGC HEX BOLT A193 GR. B7|4\n15MM SOCKET END CAP RED|2"),
            ItemRecord(itemType = "PRODUCT_GROUP", itemCode = "BOM-GL25", itemName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD (TRIM-10)", category = "BOM Assembly", materialGrade = "ASTM A 105", uom = "SET", hsnCode = "84818030", bomSummary = "25MM GLOBE BODY 800# A-105|1\n25MM GLOBE BONNET A-105|1\n25MM GLOBE PLUG 800# CF8|1\n25MM GGC GASKET 800# SPW SS316/L|1\n25MM GGC HEX BOLT B7M|4\n25MM SOCKET END CAP RED|2")
        )
        items.forEachIndexed { idx, itm ->
            operations += ws.collection("items").document("item_${idx + 1}") to
                itm.toCreateMap(uid, memberUids)
        }

        // 6. Purchase Docs (Indent, RFQ, PO)
        val purchaseDocs = listOf(
            PurchaseDocRecord(docType = "PO", docNo = "PO/26-27/5", docDate = "11-12-2026", deliveryDate = "22-12-2026", partyName = "NEON TECHNOCAST PVT. LTD.", gstin = "24AADCN6721M1Z8", refNo = "ge158", itemName = "25MM GLOBE PLUG 800# CF8", uom = "NOS", orderQty = 250.0, receiveQty = 0.0, pendingQty = 250.0, rate = 185.0, cgstPercent = 9.0, sgstPercent = 9.0, subTotal = 46250.0, netAmount = 54575.0, status = "PENDING", remark = "ge158 - Investment casting w/ EN 10204 3.1"),
            PurchaseDocRecord(docType = "PO", docNo = "PO/26-27/6", docDate = "11-12-2026", deliveryDate = "24-12-2026", partyName = "NEON TECHNOCAST PVT. LTD.", gstin = "24AADCN6721M1Z8", refNo = "ge158", itemName = "25MM GLOBE PLUG 800# CA-15", uom = "NOS", orderQty = 50.0, receiveQty = 0.0, pendingQty = 50.0, rate = 165.0, cgstPercent = 9.0, sgstPercent = 9.0, subTotal = 8250.0, netAmount = 9735.0, status = "APPROVED", remark = "Urgent batch for HAWA order"),
            PurchaseDocRecord(docType = "PO", docNo = "PO/26-27/1", docDate = "17-05-2026", deliveryDate = "28-05-2026", partyName = "JAIN STEEL INDUSTRIES", gstin = "24AABCJ3190H1Z7", itemName = "65X65MM RCS BAR A-105 (2830/1018)", uom = "KGS", orderQty = 1500.0, receiveQty = 1500.0, pendingQty = 0.0, rate = 78.50, cgstPercent = 9.0, sgstPercent = 9.0, subTotal = 117750.0, netAmount = 138945.0, status = "COMPLETED", remark = "Heat No. JSI-A105-442"),
            PurchaseDocRecord(docType = "RFQ", docNo = "ENQ/26-27/1", docDate = "12-12-2026", deliveryDate = "26-12-2026", partyName = "STELLOY TECHNOCAST PVT. LTD.", itemName = "40MM Y STRAINER WCB CAST BODY", uom = "NOS", orderQty = 60.0, rate = 1420.0, moq = 25.0, leadTimeDays = 14, status = "QUOTATION_RECEIVED", remark = "RT Level 2 casting quotation received"),
            PurchaseDocRecord(docType = "INDENT", docNo = "IND/26-27/12", docDate = "12-12-2026", deliveryDate = "20-12-2026", itemName = "15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)", uom = "NOS", orderQty = 400.0, status = "PENDING", remark = "Triggered by MRP net shortage")
        )
        purchaseDocs.forEachIndexed { idx, po ->
            operations += ws.collection("purchase_orders").document("po_${idx + 1}") to
                po.toCreateMap(uid, memberUids)
        }

        // 7. Store Locations & Transactions
        val storeTxns = listOf(
            StoreTxnRecord(txnType = "STORE_LOCATION", docNo = "LOC-01", txnDate = "01-04-2026", itemName = "General Store", location = "Main Store", rack = "MS-A1", finalStore = false, status = "COMPLETED", remark = "Consumables, trim parts, gaskets, fasteners"),
            StoreTxnRecord(txnType = "STORE_LOCATION", docNo = "LOC-02", txnDate = "01-04-2026", itemName = "Raw Material Area", location = "Raw Material", rack = "RM A-1", finalStore = false, status = "COMPLETED", remark = "Round bars, RCS billets, forgings, castings"),
            StoreTxnRecord(txnType = "STORE_LOCATION", docNo = "LOC-03", txnDate = "01-04-2026", itemName = "Finished Valve Dispatch Bay", location = "Final Store", rack = "FG-B1", finalStore = true, status = "COMPLETED", remark = "Hydro-tested finished valves ready for packing"),
            StoreTxnRecord(txnType = "GRN", docNo = "GI/26-27/9", txnDate = "11-12-2026", partyName = "JAIN STEEL INDUSTRIES", poNo = "PO/26-27/1", challanInvNo = "INV-JSI-884", itemName = "65X65MM RCS BAR A-105 (2830/1018)", itemCategory = "Raw Material", location = "Raw Material", rack = "RM A-1", heatBatchNo = "HT-A105-442", qty = 1500.0, price = 78.50, status = "COMPLETED", remark = "MTC verified, PMI passed"),
            StoreTxnRecord(txnType = "RM_ISSUE", docNo = "ISU/00079", txnDate = "11-12-2026", prcNo = "PRC/26-27/16", itemName = "25MM GLOBE BONNET A-105", itemCategory = "Semi Finish", location = "Raw Material", rack = "RM A-1", heatBatchNo = "CE002", qty = 500.0, stockBefore = 710.0, issuedTo = "Production Floor - Forging/CNC", status = "ISSUED"),
            StoreTxnRecord(txnType = "TOOL_ISSUE", docNo = "ISU/00033", txnDate = "04-05-2026", prcNo = "PRC/26-27/6", itemName = "15/20/25MM GATE STEM 800# SS316 (14 X 142MM)", itemCategory = "Consumable", location = "Main Store", rack = "MS-A1", heatBatchNo = "CE002", qty = 102.0, issuedTo = "Assembly Line 1", returnable = false, status = "ISSUED"),
            StoreTxnRecord(txnType = "TOOL_ISSUE", docNo = "ISU/00080", txnDate = "11-12-2026", prcNo = "PRC/26-27/14", itemName = "NPT Thread Plug Gauge 1/2\" to 2\"", itemCategory = "Gauges & Instruments", location = "Main Store", rack = "QC-G1", heatBatchNo = "CAL-26", qty = 1.0, issuedTo = "CNC1 Operator", returnable = true, status = "PENDING_RETURN"),
            StoreTxnRecord(txnType = "OUT_CHALLAN", docNo = "OCH/26-27/1", txnDate = "10-12-2026", partyName = "SHIV SHAKTI ENGINEERING", itemName = "25MM BODY 800# A-105 (Fixture Calibration)", location = "Main Store", rack = "MS-A1", qty = 4.0, returnable = true, status = "PENDING_RETURN", remark = "Returnable machining fixture"),
            StoreTxnRecord(txnType = "MANUAL_REJECTION", docNo = "REJ/26-27/1", txnDate = "04-08-2026", itemName = "15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)", location = "Raw Material", rack = "RM A-1", heatBatchNo = "YB-04", qty = 100.0, status = "REJECTED", remark = "Thread pitch oversize during inward check"),
            StoreTxnRecord(txnType = "OPENING_STOCK", docNo = "OPN/26-27/1", txnDate = "25-07-2026", itemName = "25MM GLOBE PLUG 800# CA-15", location = "Raw Material", rack = "RM A-1", heatBatchNo = "OPN-CA15", qty = 500.0, status = "VERIFIED")
        )
        storeTxns.forEachIndexed { idx, st ->
            operations += ws.collection("store_transactions").document("st_${idx + 1}") to
                st.toCreateMap(uid, memberUids)
        }

        // 8. PRCs (Process Route Cards across Forged & Cast valves)
        val prcs = listOf(
            PrcRecord(prcNo = "PRC/26-27/6", prcDate = "23-06-2026", targetDate = "18-12-2026", customerName = "HAWA ENGINEERS LTD.", soNo = "SO/26-27/11", custPoNo = "HEL/PO/26-441", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+FST.6, B7, H/W", valveCategory = "FORGED", mfgRoute = "FORGED_VALVE", batchNo = "C9002", heatNo = "HT-A105-442", qty = 102.0, completedQty = 84.0, rejectedQty = 2.0, currentStage = "Testing", pendingQcQty = 16.0, stageStockQty = 84.0, status = "IN_PROGRESS", orderValue = 188700.0, instruction = "API 598 Shell 207 bar, Seat 152 bar. Stamp heat no. on body."),
            PrcRecord(prcNo = "PRC/26-27/11", prcDate = "21-07-2026", targetDate = "22-12-2026", customerName = "J G VALVES & FITTINGS (I) PVT. LTD.", soNo = "SO/26-27/18", custPoNo = "JGV/26/882", productName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD, TRIM-SS316, B7M, H/W", valveCategory = "FORGED", mfgRoute = "FORGED_VALVE", batchNo = "CE011", heatNo = "HT-A105-451", qty = 280.0, completedQty = 110.0, rejectedQty = 0.0, currentStage = "Assembly", pendingQcQty = 2.0, stageStockQty = 110.0, status = "IN_PROGRESS", orderValue = 739200.0, instruction = "NACE MR0175 B7M bolting & SS316 trim traceability."),
            PrcRecord(prcNo = "PRC/26-27/14", prcDate = "11-12-2026", targetDate = "30-12-2026", customerName = "CESARE BONETTI INTERNATIONAL PRIVATE LIMITED", soNo = "SO/26-27/24", custPoNo = "CB/IND/9042", productName = "25MM RB GLOBE VALVE 800# A-105 SE NPT-F, TRIM-SS316+FST.6, B7, H/W", valveCategory = "FORGED", mfgRoute = "FORGED_VALVE", batchNo = "CE014", heatNo = "HT-A105-468", qty = 200.0, completedQty = 0.0, rejectedQty = 0.0, currentStage = "Cutting", pendingQcQty = 0.0, stageStockQty = 10.0, status = "PLANNING", orderValue = 556000.0, instruction = "Export packing in ISPM-15 wooden crates."),
            PrcRecord(prcNo = "PRC/26-27/16", prcDate = "11-12-2026", targetDate = "26-12-2026", customerName = "SELF", soNo = "STOCK", custPoNo = "INT-16", productName = "25MM GLOBE BONNET A-105", valveCategory = "FORGED", mfgRoute = "FORGED_VALVE", batchNo = "CE016", heatNo = "HT-A105-442", qty = 500.0, completedQty = 410.0, rejectedQty = 0.0, currentStage = "Forging", pendingQcQty = 0.0, stageStockQty = 410.0, status = "IN_PROGRESS", orderValue = 155000.0, instruction = "Stock replenishment for Q4 globe valve assembly."),
            PrcRecord(prcNo = "PRC/26-27/17", prcDate = "09-12-2026", targetDate = "10-12-2026", customerName = "JSN ENTERPRISE", soNo = "SO/26-27/21", custPoNo = "JSN/26/114", productName = "40MM Y STRAINER WCB FLANGED 150# RF", valveCategory = "CAST", mfgRoute = "CAST_VALVE", batchNo = "CS017", heatNo = "HT-WCB-209", qty = 24.0, completedQty = 20.0, rejectedQty = 1.0, currentStage = "Final Inspection", pendingQcQty = 3.0, stageStockQty = 20.0, status = "IN_PROGRESS", orderValue = 102000.0, instruction = "RT + Hydro test before epoxy coating."),
            PrcRecord(prcNo = "PRC/26-27/3", prcDate = "11-06-2026", targetDate = "01-12-2026", customerName = "HAWA ENGINEERS LTD.", soNo = "SO/26-27/04", custPoNo = "HEL/PO/26-210", productName = "3PC 25MM FB BALL VALVE 800# F304 TRIM-SS304, SOCKET WELD, PTFE, LEVER OPERATED", valveCategory = "FORGED", mfgRoute = "FORGED_VALVE", batchNo = "C8801", heatNo = "HT-F304-118", qty = 60.0, completedQty = 60.0, rejectedQty = 0.0, currentStage = "Final Inspection", pendingQcQty = 0.0, stageStockQty = 60.0, status = "COMPLETED", orderValue = 207000.0, instruction = "Completed & cleared for dispatch.")
        )
        prcs.forEachIndexed { idx, prc ->
            operations += ws.collection("prcs").document("prc_${idx + 1}") to
                prc.toCreateMap(uid, memberUids)
        }

        // 9. Process Logs (Stage-by-stage history)
        val logs = listOf(
            ProcessLogRecord(prcId = "prc_1", prcNo = "PRC/26-27/6", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD", batchNo = "C9002", stageName = "Cutting", processFrom = "RM / Forging / Casting Inward", nextStage = "Forging", actionType = "MOVEMENT", logDate = "01-12-2026", acceptedQty = 102.0, rejectedQty = 0.0, pendingQty = 0.0, operatorName = "Ramesh", machineName = "BANDSAW-1"),
            ProcessLogRecord(prcId = "prc_1", prcNo = "PRC/26-27/6", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD", batchNo = "C9002", stageName = "Finish Machining", processFrom = "Ruff Machining", nextStage = "Assembly", actionType = "ACCEPT", logDate = "08-12-2026", acceptedQty = 100.0, rejectedQty = 2.0, pendingQty = 0.0, operatorName = "Mahesh", machineName = "CNC1", remark = "2 pcs bore chatter rejected"),
            ProcessLogRecord(prcId = "prc_2", prcNo = "PRC/26-27/11", productName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD", batchNo = "CE011", stageName = "Assembly", processFrom = "Finish Machining", nextStage = "Testing", actionType = "LOG", logDate = "11-12-2026", acceptedQty = 110.0, rejectedQty = 0.0, pendingQty = 170.0, operatorName = "Suresh", machineName = "ASSY-BENCH-2")
        )
        logs.forEachIndexed { idx, log ->
            operations += ws.collection("process_logs").document("plog_${idx + 1}") to
                log.toCreateMap(uid, memberUids)
        }

        // 10. Outsource Challans (VC)
        val challans = listOf(
            OutsourceChallanRecord(challanNo = "VC/26-27/1", challanDate = "11-06-2026", deliveryDate = "20-12-2026", vendorName = "AASHUTOSH ENGINEERING COMPANY", prcNo = "PRC/26-27/6", productName = "15MM BODY 800# A-105", processName = "Cutting", batchNo = "CE001", challanQty = 102.0, okQty = 0.0, rejQty = 0.0, wpReturnQty = 0.0, pendingQty = 102.0, rate = 18.0, materialWeight = 1.27, materialPrice = 62.50, preProcessCost = 0.0, materialValue = 8096.25, transportName = "CHAUDHARY PARCEL", vehicleNo = "GJ-03-BW-4481", status = "PENDING"),
            OutsourceChallanRecord(challanNo = "VC/26-27/4", challanDate = "05-12-2026", deliveryDate = "16-12-2026", vendorName = "HARIKRUSHNA TECHNO FORGE", prcNo = "PRC/26-27/16", productName = "25MM GLOBE BONNET A-105", processName = "Forging", batchNo = "CE016", challanQty = 500.0, okQty = 410.0, rejQty = 0.0, wpReturnQty = 0.0, pendingQty = 90.0, rate = 42.0, materialWeight = 1.40, materialPrice = 78.50, preProcessCost = 12.0, materialValue = 60950.0, transportName = "CHAUDHARY PARCEL", vehicleNo = "GJ-03-AT-9012", status = "PENDING"),
            OutsourceChallanRecord(challanNo = "VC/26-27/2", challanDate = "24-11-2026", deliveryDate = "02-12-2026", vendorName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.", prcNo = "PRC/26-27/3", productName = "3PC 25MM FB BALL VALVE BODY F304", processName = "Heat Treatment", batchNo = "C8801", challanQty = 60.0, okQty = 60.0, rejQty = 0.0, wpReturnQty = 0.0, pendingQty = 0.0, rate = 35.0, materialWeight = 1.85, materialPrice = 252.0, preProcessCost = 45.0, materialValue = 30672.0, transportName = "CHAUDHARY PARCEL", vehicleNo = "GJ-03-BV-1102", status = "COMPLETED")
        )
        challans.forEachIndexed { idx, vc ->
            operations += ws.collection("outsource_challans").document("vc_${idx + 1}") to
                vc.toCreateMap(uid, memberUids)
        }

        // 11. Quality / NDT & Hydrostatic Testing Records
        val qcRecords = listOf(
            QcRecord(reportNo = "QC/26-27/101", inspectionDate = "11-12-2026", prcNo = "PRC/26-27/6", batchNo = "C9002", heatNo = "HT-A105-442", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD", customerName = "HAWA ENGINEERS LTD.", testCategory = "HYDRO_PNEUMATIC", testMethod = "HYDROSTATIC_SHELL", standardSpec = "API 598 / ASME B16.34", shellPressureBar = 207.0, seatPressureBar = 152.0, pneumaticPressureBar = 6.0, holdTimeSec = 60, inspectedQty = 84.0, acceptedQty = 84.0, rejectedQty = 0.0, inspectorName = "Jaydip (Sr. QC Engineer)", result = "PASS", remarks = "Zero visible leakage during 60s shell & seat hold."),
            QcRecord(reportNo = "QC/26-27/102", inspectionDate = "10-12-2026", prcNo = "PRC/26-27/17", batchNo = "CS017", heatNo = "HT-WCB-209", productName = "40MM Y STRAINER WCB FLANGED 150# RF", customerName = "JSN ENTERPRISE", testCategory = "NDT", testMethod = "RADIOGRAPHY", standardSpec = "ASME Sec V / ASTM E446 Level 2", shellPressureBar = 0.0, seatPressureBar = 0.0, pneumaticPressureBar = 0.0, holdTimeSec = 0, inspectedQty = 24.0, acceptedQty = 23.0, rejectedQty = 1.0, inspectorName = "Jaydip (Sr. QC Engineer)", result = "PASS", remarks = "1 casting rejected for shrinkage porosity near flange neck."),
            QcRecord(reportNo = "QC/26-27/103", inspectionDate = "12-12-2026", prcNo = "PRC/26-27/11", batchNo = "CE011", heatNo = "HT-A105-451", productName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD", customerName = "J G VALVES & FITTINGS (I) PVT. LTD.", testCategory = "NDT", testMethod = "PMI", standardSpec = "ASTM A182 / SS316 Trim Verify", shellPressureBar = 0.0, seatPressureBar = 0.0, pneumaticPressureBar = 0.0, holdTimeSec = 0, inspectedQty = 110.0, acceptedQty = 108.0, rejectedQty = 2.0, inspectorName = "Jaydip (Sr. QC Engineer)", result = "HOLD", remarks = "2 stems segregated for re-check on Mo% content.")
        )
        qcRecords.forEachIndexed { idx, qc ->
            operations += ws.collection("qc_records").document("qc_${idx + 1}") to
                qc.toCreateMap(uid, memberUids)
        }

        // 12. Packing & Dispatch Records
        val dispatches = listOf(
            DispatchRecord(dispatchNo = "DSP/26-27/14", dispatchDate = "12-12-2026", targetDate = "12-12-2026", prcNo = "PRC/26-27/3", customerName = "HAWA ENGINEERS LTD.", soNo = "SO/26-27/04", invoiceNo = "GVPL/26-27/118", packingMaterial = "18*11*12 inch Heavy Duty 5-Ply Corrugated Box", boxCount = 4, totalQty = 60.0, netWeightKg = 192.0, grossWeightKg = 204.5, transportName = "CHAUDHARY PARCEL", vehicleNo = "GJ-03-BW-7741", lrNo = "CP-88412", boxDetailsText = "Box 1: 15 Nos | Net 48.0 kg | Gross 51.1 kg\nBox 2: 15 Nos | Net 48.0 kg | Gross 51.1 kg\nBox 3: 15 Nos | Net 48.0 kg | Gross 51.1 kg\nBox 4: 15 Nos | Net 48.0 kg | Gross 51.2 kg", status = "DISPATCHED", remark = "API 598 Test Certificate & EN 10204 3.1 enclosed in Box 1"),
            DispatchRecord(dispatchNo = "DSP/26-27/15", dispatchDate = "12-12-2026", targetDate = "10-12-2026", prcNo = "PRC/26-27/17", customerName = "JSN ENTERPRISE", soNo = "SO/26-27/21", invoiceNo = "PENDING", packingMaterial = "ISPM-15 Fumigated Wooden Export Crate (36*24*24 inch)", boxCount = 2, totalQty = 20.0, netWeightKg = 128.0, grossWeightKg = 157.0, transportName = "VRL LOGISTICS LTD.", vehicleNo = "PENDING", lrNo = "", boxDetailsText = "Crate 1: 10 Nos | Net 64.0 kg | Gross 78.5 kg\nCrate 2: 10 Nos | Net 64.0 kg | Gross 78.5 kg", status = "DELAYED", remark = "Awaiting final epoxy drying before loading"),
            DispatchRecord(dispatchNo = "DSP/26-27/16", dispatchDate = "12-12-2026", targetDate = "18-12-2026", prcNo = "PRC/26-27/6", customerName = "HAWA ENGINEERS LTD.", soNo = "SO/26-27/11", invoiceNo = "DRAFT", packingMaterial = "18*11*12 inch Heavy Duty 5-Ply Corrugated Box", boxCount = 5, totalQty = 84.0, netWeightKg = 180.6, grossWeightKg = 192.0, transportName = "CHAUDHARY PARCEL", vehicleNo = "TBD", lrNo = "", boxDetailsText = "Box 1-4: 18 Nos each | Box 5: 12 Nos | Red end caps fitted", status = "PACKING", remark = "Partial lot ready post hydro test")
        )
        dispatches.forEachIndexed { idx, dsp ->
            operations += ws.collection("dispatches").document("dsp_${idx + 1}") to
                dsp.toCreateMap(uid, memberUids)
        }

        // Commit in chunks of 350 operations
        operations.chunked(350).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, map) -> batch.set(ref, map) }
            batch.commit().await()
        }

        // Mark workspace as seeded
        ws.update(
            mapOf(
                "seeded" to true,
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
        ).await()
    }
}
