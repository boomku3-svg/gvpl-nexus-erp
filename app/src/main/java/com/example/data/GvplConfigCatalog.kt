package com.example.data

/**
 * Authoritative GVPL Configuration Reference Catalog matching all 10 screens of gvpl.nbterp.com:
 * Company Info, Terms, Transport, HSN Master (19), Tax Master (19), Tax Class (16),
 * Expense Master (4), Group Master (31), Test Type (4), and Currency Master (109 world currencies).
 */
data class CurrencyDef(
    val name: String,
    val code: String,
    val symbol: String,
    val defaultRateInInr: Double = 0.0
)

object GvplConfigCatalog {

    val PRIMARY_CONFIG_SECTIONS: List<Pair<String, String>> = listOf(
        "COMPANY_INFO" to "Company Info",
        "TERMS" to "Terms",
        "TRANSPORT" to "Transport",
        "HSN" to "HSN Master",
        "TAX" to "Tax Master",
        "TAX_CLASS" to "Tax Class",
        "EXPENSE" to "Expense Master",
        "GROUP" to "Group Master",
        "TEST_TYPE" to "Test Type",
        "CURRENCY" to "Currency Master",
        "VALVE_SERIAL" to "Valve Serial Numbers"
    )

    val PLANT_MASTER_SECTIONS: List<Pair<String, String>> = listOf(
        "ITEM_CATEGORY" to "Item Category",
        "MATERIAL_GRADE" to "Material Grade",
        "SCRAP_GROUP" to "Scrap Group",
        "MACHINE" to "Machine Master",
        "GAUGE" to "Gauges & Instruments",
        "USER_CATEGORY" to "User Category",
        "DEPARTMENT" to "Departments",
        "DESIGNATION" to "Designations",
        "SHIFT" to "Shifts",
        "PROCESS_STAGE" to "Process Master"
    )

    val COUNTRIES: List<String> = listOf(
        "India",
        "United Arab Emirates",
        "United States",
        "United Kingdom",
        "Germany",
        "Italy",
        "Saudi Arabia",
        "Qatar",
        "Oman",
        "Singapore",
        "Australia",
        "Canada",
        "Netherlands",
        "France",
        "Japan",
        "South Africa"
    )

    val INDIAN_STATES: List<String> = listOf(
        "Gujarat",
        "Maharashtra",
        "Rajasthan",
        "Madhya Pradesh",
        "Karnataka",
        "Tamil Nadu",
        "Telangana",
        "Andhra Pradesh",
        "Delhi",
        "Haryana",
        "Uttar Pradesh",
        "Punjab",
        "West Bengal",
        "Odisha",
        "Kerala",
        "Chhattisgarh",
        "Jharkhand",
        "Bihar",
        "Assam",
        "Goa",
        "Uttarakhand",
        "Himachal Pradesh",
        "Chandigarh",
        "Dadra & Nagar Haveli and Daman & Diu",
        "Puducherry",
        "Jammu & Kashmir",
        "Other / Outside India"
    )

    val TERMS_TYPES: List<String> = listOf(
        "Purchase Enquiry",
        "Purchase Order",
        "Sales Quotation",
        "Sales Order",
        "Sales Invoice",
        "Jobwork Challan",
        "Delivery Challan"
    )

    val GST_PERCENT_OPTIONS: List<Double> = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    val ENTRY_TYPES: List<String> = listOf("Purchase", "Sales")

    val TAX_CALC_TYPES: List<String> = listOf("Basic Amount", "Total Qty", "Net Amount")

    val ADD_DEDUCT_OPTIONS: List<String> = listOf("Add", "Deduct")

    val TAX_CLASS_CODES: List<String> = listOf(
        "GST_LOCAL_PUR",
        "GST_CENTRAL_PUR",
        "JOBWORK_LOCAL_PUR",
        "JOBWORK_CENTRAL_PUR",
        "IMPORT_PUR",
        "EXEMPT_PUR",
        "GST_LOCAL_SALE",
        "GST_CENTRAL_SALE",
        "EXPORT_WITH_PAY",
        "EXPORT_WITHOUT_PAY",
        "SEZ_SALE",
        "EXEMPT_SALE"
    )

    val EXPENSE_CALC_TYPES: List<String> = listOf("Fixed", "Percentage")

    val EXPENSE_CALC_ON_OPTIONS: List<String> = listOf(
        "Basic Amount",
        "Net Amount",
        "Total Qty",
        "Gross Weight"
    )

    val EXPENSE_POSITIONS: List<String> = listOf("Before Tax", "After Tax")

    val GROUP_NATURES: List<String> = listOf("Liabilities", "Assets", "Expenses", "Income")

    val GROUP_EFFECT_INS: List<String> = listOf(
        "Balance Sheet",
        "Trading Account",
        "Profit & Loss Account"
    )

    val PAGE_SIZE_OPTIONS: List<Int> = listOf(10, 25, 50, 100, 9999)

    /**
     * Complete 109-currency catalog matching the exact order of gvpl.nbterp.com Currency Master.
     */
    val WORLD_CURRENCIES: List<CurrencyDef> = listOf(
        CurrencyDef("Albania Lek", "ALL", "Lek"),
        CurrencyDef("Afghanistan Afghani", "AFN", "؋"),
        CurrencyDef("Argentina Peso", "ARS", "$"),
        CurrencyDef("Aruba Guilder", "AWG", "ƒ"),
        CurrencyDef("Australia Dollar", "AUD", "$"),
        CurrencyDef("Azerbaijan Manat", "AZN", "₼"),
        CurrencyDef("Bahamas Dollar", "BSD", "$"),
        CurrencyDef("Barbados Dollar", "BBD", "$"),
        CurrencyDef("Belarus Ruble", "BYN", "Br"),
        CurrencyDef("Belize Dollar", "BZD", "BZ$"),
        CurrencyDef("Bermuda Dollar", "BMD", "$"),
        CurrencyDef("Bolivia Bolíviano", "BOB", "\$b"),
        CurrencyDef("Bosnia and Herzegovina Convertible Mark", "BAM", "KM"),
        CurrencyDef("Botswana Pula", "BWP", "P"),
        CurrencyDef("Bulgaria Lev", "BGN", "лв"),
        CurrencyDef("Brazil Real", "BRL", "R$"),
        CurrencyDef("Brunei Darussalam Dollar", "BND", "$"),
        CurrencyDef("Cambodia Riel", "KHR", "៛"),
        CurrencyDef("Canada Dollar", "CAD", "$"),
        CurrencyDef("Cayman Islands Dollar", "KYD", "$"),
        CurrencyDef("Chile Peso", "CLP", "$"),
        CurrencyDef("China Yuan Renminbi", "CNY", "¥"),
        CurrencyDef("Colombia Peso", "COP", "$"),
        CurrencyDef("Costa Rica Colon", "CRC", "₡"),
        CurrencyDef("Croatia Kuna", "HRK", "kn"),
        CurrencyDef("Cuba Peso", "CUP", "₱"),
        CurrencyDef("Czech Republic Koruna", "CZK", "Kč"),
        CurrencyDef("Denmark Krone", "DKK", "kr"),
        CurrencyDef("Dominican Republic Peso", "DOP", "RD$"),
        CurrencyDef("East Caribbean Dollar", "XCD", "$"),
        CurrencyDef("Egypt Pound", "EGP", "£"),
        CurrencyDef("El Salvador Colon", "SVC", "$"),
        CurrencyDef("Euro Member Countries", "EUR", "€"),
        CurrencyDef("Falkland Islands Pound", "FKP", "£"),
        CurrencyDef("Fiji Dollar", "FJD", "$"),
        CurrencyDef("Ghana Cedi", "GHS", "¢"),
        CurrencyDef("Gibraltar Pound", "GIP", "£"),
        CurrencyDef("Guatemala Quetzal", "GTQ", "Q"),
        CurrencyDef("Guernsey Pound", "GGP", "£"),
        CurrencyDef("Guyana Dollar", "GYD", "$"),
        CurrencyDef("Honduras Lempira", "HNL", "L"),
        CurrencyDef("Hong Kong Dollar", "HKD", "$"),
        CurrencyDef("Hungary Forint", "HUF", "Ft"),
        CurrencyDef("Iceland Krona", "ISK", "kr"),
        CurrencyDef("India Rupee", "INR", "₹", 1.0),
        CurrencyDef("Indonesia Rupiah", "IDR", "Rp"),
        CurrencyDef("Iran Rial", "IRR", "﷼"),
        CurrencyDef("Isle of Man Pound", "IMP", "£"),
        CurrencyDef("Israel Shekel", "ILS", "₪"),
        CurrencyDef("Jamaica Dollar", "JMD", "J$"),
        CurrencyDef("Japan Yen", "JPY", "¥"),
        CurrencyDef("Jersey Pound", "JEP", "£"),
        CurrencyDef("Kazakhstan Tenge", "KZT", "лв"),
        CurrencyDef("Korea (North) Won", "KPW", "₩"),
        CurrencyDef("Korea (South) Won", "KRW", "₩"),
        CurrencyDef("Kyrgyzstan Som", "KGS", "лв"),
        CurrencyDef("Laos Kip", "LAK", "₭"),
        CurrencyDef("Lebanon Pound", "LBP", "£"),
        CurrencyDef("Liberia Dollar", "LRD", "$"),
        CurrencyDef("Macedonia Denar", "MKD", "ден"),
        CurrencyDef("Malaysia Ringgit", "MYR", "RM"),
        CurrencyDef("Mauritius Rupee", "MUR", "₨"),
        CurrencyDef("Mexico Peso", "MXN", "$"),
        CurrencyDef("Mongolia Tughrik", "MNT", "₮"),
        CurrencyDef("Mozambique Metical", "MZN", "MT"),
        CurrencyDef("Namibia Dollar", "NAD", "$"),
        CurrencyDef("Nepal Rupee", "NPR", "₨"),
        CurrencyDef("Netherlands Antilles Guilder", "ANG", "ƒ"),
        CurrencyDef("New Zealand Dollar", "NZD", "$"),
        CurrencyDef("Nicaragua Cordoba", "NIO", "C$"),
        CurrencyDef("Nigeria Naira", "NGN", "₦"),
        CurrencyDef("Norway Krone", "NOK", "kr"),
        CurrencyDef("Oman Rial", "OMR", "﷼"),
        CurrencyDef("Pakistan Rupee", "PKR", "₨"),
        CurrencyDef("Panama Balboa", "PAB", "B/."),
        CurrencyDef("Paraguay Guarani", "PYG", "Gs"),
        CurrencyDef("Peru Sol", "PEN", "S/."),
        CurrencyDef("Philippines Peso", "PHP", "₱"),
        CurrencyDef("Poland Zloty", "PLN", "zł"),
        CurrencyDef("Qatar Riyal", "QAR", "﷼"),
        CurrencyDef("Romania Leu", "RON", "lei"),
        CurrencyDef("Russia Ruble", "RUB", "₽"),
        CurrencyDef("Saint Helena Pound", "SHP", "£"),
        CurrencyDef("Saudi Arabia Riyal", "SAR", "﷼"),
        CurrencyDef("Serbia Dinar", "RSD", "Дин."),
        CurrencyDef("Seychelles Rupee", "SCR", "₨"),
        CurrencyDef("Singapore Dollar", "SGD", "$"),
        CurrencyDef("Solomon Islands Dollar", "SBD", "$"),
        CurrencyDef("Somalia Shilling", "SOS", "S"),
        CurrencyDef("South Africa Rand", "ZAR", "R"),
        CurrencyDef("Sri Lanka Rupee", "LKR", "₨"),
        CurrencyDef("Sweden Krona", "SEK", "kr"),
        CurrencyDef("Switzerland Franc", "CHF", "CHF"),
        CurrencyDef("Suriname Dollar", "SRD", "$"),
        CurrencyDef("Syria Pound", "SYP", "£"),
        CurrencyDef("Taiwan New Dollar", "TWD", "NT$"),
        CurrencyDef("Thailand Baht", "THB", "฿"),
        CurrencyDef("Trinidad and Tobago Dollar", "TTD", "TT$"),
        CurrencyDef("Turkey Lira", "TRY", "₺"),
        CurrencyDef("Tuvalu Dollar", "TVD", "$"),
        CurrencyDef("Ukraine Hryvnia", "UAH", "₴"),
        CurrencyDef("United Arab Emirates Dirham", "AED", "د.إ"),
        CurrencyDef("United Kingdom Pound", "GBP", "£"),
        CurrencyDef("United States Dollar", "USD", "$"),
        CurrencyDef("Uruguay Peso", "UYU", "\$U"),
        CurrencyDef("Uzbekistan Som", "UZS", "лв"),
        CurrencyDef("Venezuela Bolívar", "VEF", "Bs"),
        CurrencyDef("Viet Nam Dong", "VND", "₫"),
        CurrencyDef("Yemen Rial", "YER", "﷼")
    )

    /**
     * Authentic GVPL Configuration defaults with deterministic Firestore document IDs
     * so Admin one-tap loading is idempotent and non-destructive.
     */
    fun authenticGvplConfigMasters(): List<Pair<String, ConfigMasterRecord>> {
        val list = mutableListOf<Pair<String, ConfigMasterRecord>>()

        // 1. Terms
        list += "cfg_term_1" to ConfigMasterRecord(
            masterType = "TERMS",
            code = "TRM-PO-01",
            name = "Standard Valve Raw Material & Forging Purchase Terms",
            category = "Purchase Order",
            flagA = true,
            details = "1. Material must be accompanied by EN 10204 3.1 Mill Test Certificate.\n2. Heat number must be hard-stamped on each forging/bar.\n3. Delivery strictly at GVPL Works, Padavala - Shapar, Rajkot.\n4. Payment 30 days from GRN & QC approval."
        )
        list += "cfg_term_2" to ConfigMasterRecord(
            masterType = "TERMS",
            code = "TRM-SO-01",
            name = "Standard Industrial Valve Sales & Warranty Terms",
            category = "Sales Order",
            flagA = true,
            details = "1. All valves hydrostatically tested 100% as per API 598.\n2. Warranty 12 months from commissioning or 18 months from dispatch.\n3. Goods once dispatched are subject to Rajkot jurisdiction."
        )

        // 2. Transport
        list += "cfg_trp_1" to ConfigMasterRecord(
            masterType = "TRANSPORT",
            code = "24AJUPC6391H2ZV",
            name = "CHAUDHARY PARCEL",
            details = "RAJKOT"
        )

        // 3. HSN Master (19 exact GVPL HSN records, all 9 / 9 / 18%)
        val hsnEntries = listOf(
            "84818030" to "Industrial Forged & Cast Valves (Gate, Globe, Check, Ball)",
            "84819090" to "Valve Trim, Stems, Seat Rings & Spare Parts",
            "721410" to "ROUND BAR (Carbon & Alloy Steel Forged Bars)",
            "720711" to "RCS / SQUARE BAR (ASTM A105 Billets)",
            "72189990" to "FORGING (Stainless Steel Closed-Die Forgings)",
            "72221991" to "Stainless Steel Round Bars (SS304/304L/316/316L/410)",
            "73181500" to "Fasteners, Hex Bolts, Studs & Eye Bolts (B7/B8/B8M)",
            "73181600" to "Heavy Hex Nuts (ASTM A194 Gr. 2H / 8M)",
            "73259910" to "Cast Valve Bodies, Bonnets & Plugs (WCB/CF8M/CA-15)",
            "73261990" to "Forged Steel Valve Bodies & Bonnets (ASTM A105)",
            "84841090" to "Gland Packing & Grafoil Rings",
            "84849000" to "SPW GASKET (Spiral Wound SS316/L + Graphite)",
            "84811000" to "Pressure-Reducing & Control Valves",
            "84812000" to "Valves for Pneumatic / Hydraulic Transmission",
            "84813000" to "Check (Non-Return) Valves",
            "84814000" to "Safety or Relief Valves",
            "48191010" to "Heavy Duty Corrugated Packing Boxes",
            "44151000" to "ISPM-15 Fumigated Wooden Export Crates",
            "39235090" to "Valve Socket / Flange Plastic End Caps"
        )
        hsnEntries.forEachIndexed { idx, (code, desc) ->
            list += "cfg_hsn_${idx + 1}" to ConfigMasterRecord(
                masterType = "HSN",
                code = code,
                name = code,
                numericA = 18.0,
                numericB = 9.0,
                numericC = 9.0,
                refCode = "18% GST",
                details = desc
            )
        }

        // 4. Tax Master (19 entries across Purchase & Sales)
        data class TaxSeed(val code: String, val name: String, val entryType: String, val calcType: String, val ledger: String, val effect: String, val active: Boolean = true)
        val taxEntries = listOf(
            TaxSeed("CGST-P", "CGST", "Purchase", "Basic Amount", "CGST (I/P)", "Add"),
            TaxSeed("SGST-P", "SGST", "Purchase", "Basic Amount", "SGST (I/P)", "Add"),
            TaxSeed("IGST-P", "IGST", "Purchase", "Basic Amount", "IGST (I/P)", "Add"),
            TaxSeed("UTGST-P", "UTGST", "Purchase", "Basic Amount", "UTGST (I/P)", "Add"),
            TaxSeed("CESS-P", "CESS", "Purchase", "Basic Amount", "GST CESS (I/P)", "Add"),
            TaxSeed("TCS-P", "TCS", "Purchase", "Net Amount", "TCS ON PURCHASE", "Add"),
            TaxSeed("TDS-P", "TDS", "Purchase", "Basic Amount", "TDS PAYABLE A/C (94Q)", "Deduct"),
            TaxSeed("RCM-CGST-P", "RCM CGST", "Purchase", "Basic Amount", "CGST RCM PAYABLE", "Add"),
            TaxSeed("RCM-SGST-P", "RCM SGST", "Purchase", "Basic Amount", "SGST RCM PAYABLE", "Add"),
            TaxSeed("RCM-IGST-P", "RCM IGST", "Purchase", "Basic Amount", "IGST RCM PAYABLE", "Add"),
            TaxSeed("CGST-S", "CGST", "Sales", "Basic Amount", "CGST (O/P)", "Add"),
            TaxSeed("SGST-S", "SGST", "Sales", "Basic Amount", "SGST (O/P)", "Add"),
            TaxSeed("IGST-S", "IGST", "Sales", "Basic Amount", "IGST (O/P)", "Add"),
            TaxSeed("UTGST-S", "UTGST", "Sales", "Basic Amount", "UTGST (O/P)", "Add"),
            TaxSeed("CESS-S", "CESS", "Sales", "Basic Amount", "GST CESS (O/P)", "Add"),
            TaxSeed("TCS-S", "TCS", "Sales", "Net Amount", "TCS ON SALES (206C)", "Add"),
            TaxSeed("TDS-S", "TDS", "Sales", "Basic Amount", "TDS RECEIVABLE A/C", "Deduct"),
            TaxSeed("ADD-CESS-S", "Additional Cess", "Sales", "Total Qty", "ADDITIONAL CESS (O/P)", "Add", false),
            TaxSeed("IMP-IGST-P", "Import IGST", "Purchase", "Basic Amount", "IGST ON IMPORT (I/P)", "Add")
        )
        taxEntries.forEachIndexed { idx, t ->
            list += "cfg_tax_${idx + 1}" to ConfigMasterRecord(
                masterType = "TAX",
                code = t.code,
                name = t.name,
                category = t.entryType,
                subtitle = t.calcType,
                refCode = t.ledger,
                entryType = t.entryType,
                calcType = t.calcType,
                ledgerName = t.ledger,
                amountEffect = t.effect,
                flagB = t.effect == "Add",
                status = if (t.active) "ACTIVE" else "INACTIVE"
            )
        }

        // 5. Tax Class (16 entries across Purchase & Sales)
        data class TaxClassSeed(
            val code: String,
            val name: String,
            val type: String,
            val ledger: String,
            val taxes: String,
            val expenses: String,
            val isDefault: Boolean = false
        )
        val taxClasses = listOf(
            TaxClassSeed("GST_LOCAL_PUR", "GST Local Purchase", "Purchase", "Purchase Account GST", "CGST, SGST, TDS", "ROUNDED OFF", true),
            TaxClassSeed("GST_CENTRAL_PUR", "GST Central Purchase", "Purchase", "Purchase Account IGST", "IGST, TDS", "ROUNDED OFF"),
            TaxClassSeed("JOBWORK_LOCAL_PUR", "Jobwork Local", "Purchase", "Purchase Account GST JOBWORK", "CGST, SGST", "ROUNDED OFF"),
            TaxClassSeed("JOBWORK_CENTRAL_PUR", "Jobwork Central", "Purchase", "Purchase Account IGST JOBWORK", "IGST", "ROUNDED OFF"),
            TaxClassSeed("IMPORT_PUR", "Import Purchase", "Purchase", "Import Purchase Account", "Import IGST", "ROUNDED OFF"),
            TaxClassSeed("EXEMPT_PUR", "Exempted Purchase (Nil Rated)", "Purchase", "Exempted Purchase Account", "", "ROUNDED OFF"),
            TaxClassSeed("COMP_PUR", "Composition Purchase", "Purchase", "Composition Purchase Account", "", "ROUNDED OFF"),
            TaxClassSeed("UNREG_PUR", "Unregistered Purchase", "Purchase", "Unregistered Purchase Account", "RCM CGST, RCM SGST", "ROUNDED OFF"),
            TaxClassSeed("GST_LOCAL_SALE", "GST Local Sales", "Sales", "Sales Account GST", "CGST, SGST, TCS", "Freight, Packing & Forwarding, ROUNDED OFF", true),
            TaxClassSeed("GST_CENTRAL_SALE", "GST Central Sales", "Sales", "Sales Account IGST", "IGST, TCS", "Freight, Packing & Forwarding, ROUNDED OFF"),
            TaxClassSeed("EXPORT_WITH_PAY", "Export With Payment", "Sales", "Export Sales IGST Account", "IGST", "Freight, Packing & Forwarding, ROUNDED OFF"),
            TaxClassSeed("EXPORT_WITHOUT_PAY", "Export Without Payment (LUT)", "Sales", "Export Sales LUT Account", "", "Freight, Packing & Forwarding, ROUNDED OFF"),
            TaxClassSeed("SEZ_WITH_PAY", "SEZ Sales With Payment", "Sales", "SEZ Sales IGST Account", "IGST", "Freight, Packing & Forwarding, ROUNDED OFF"),
            TaxClassSeed("SEZ_WITHOUT_PAY", "SEZ Sales Without Payment", "Sales", "SEZ Sales LUT Account", "", "Freight, Packing & Forwarding, ROUNDED OFF"),
            TaxClassSeed("EXEMPT_SALE", "Exempted Sales (Nil Rated)", "Sales", "Exempted Sales (Nil Rated)", "", "ROUNDED OFF"),
            TaxClassSeed("JOBWORK_SALE", "Jobwork Sales Local", "Sales", "Jobwork Sales GST Account", "CGST, SGST", "ROUNDED OFF")
        )
        taxClasses.forEachIndexed { idx, tc ->
            list += "cfg_tcls_${idx + 1}" to ConfigMasterRecord(
                masterType = "TAX_CLASS",
                code = tc.code,
                name = tc.name,
                category = tc.type,
                refCode = tc.ledger,
                entryType = tc.type,
                ledgerName = tc.ledger,
                taxNames = tc.taxes,
                expenseNames = tc.expenses,
                flagA = tc.isDefault,
                status = "ACTIVE"
            )
        }

        // 6. Expense Master (exact 4 entries from ExpenseMaster.png)
        list += "cfg_exp_1" to ConfigMasterRecord(
            masterType = "EXPENSE",
            code = "EXP-RND-P",
            name = "ROUNDED OFF",
            category = "Purchase",
            entryType = "Purchase",
            numericA = 99.0,
            calcType = "Fixed",
            subtitle = "Fixed",
            calcOn = "Net Amount",
            ledgerName = "ROUNDED OFF",
            refCode = "ROUNDED OFF",
            amountEffect = "Add",
            position = "After Tax",
            flagB = true,
            status = "ACTIVE"
        )
        list += "cfg_exp_2" to ConfigMasterRecord(
            masterType = "EXPENSE",
            code = "EXP-RND-S",
            name = "ROUNDED OFF",
            category = "Sales",
            entryType = "Sales",
            numericA = 99.0,
            calcType = "Fixed",
            subtitle = "Fixed",
            calcOn = "Net Amount",
            ledgerName = "ROUNDED OFF",
            refCode = "ROUNDED OFF",
            amountEffect = "Add",
            position = "After Tax",
            flagB = true,
            status = "ACTIVE"
        )
        list += "cfg_exp_3" to ConfigMasterRecord(
            masterType = "EXPENSE",
            code = "EXP-FRT-S",
            name = "Freight",
            category = "Sales",
            entryType = "Sales",
            numericA = 1.0,
            calcType = "Fixed",
            subtitle = "Fixed",
            calcOn = "Basic Amount",
            ledgerName = "FREIGHT CHARGES",
            refCode = "FREIGHT CHARGES",
            amountEffect = "Add",
            position = "Before Tax",
            flagB = true,
            status = "ACTIVE"
        )
        list += "cfg_exp_4" to ConfigMasterRecord(
            masterType = "EXPENSE",
            code = "EXP-PF-S",
            name = "Packing & Forwarding",
            category = "Sales",
            entryType = "Sales",
            numericA = 2.0,
            calcType = "Fixed",
            subtitle = "Fixed",
            calcOn = "Basic Amount",
            ledgerName = "PACKING AND FORWARDING CHARGES",
            refCode = "PACKING AND FORWARDING CHARGES",
            amountEffect = "Add",
            position = "Before Tax",
            flagB = true,
            status = "ACTIVE"
        )

        // 7. Group Master (31 standard accounting groups)
        data class GroupSeed(val code: String, val name: String, val parent: String, val nature: String, val effectIn: String)
        val groups = listOf(
            GroupSeed("CP", "Capital Account", "", "Liabilities", "Balance Sheet"),
            GroupSeed("RS", "Reserves & Surplus", "Capital Account", "Liabilities", "Balance Sheet"),
            GroupSeed("LN", "Loans (Liability)", "", "Liabilities", "Balance Sheet"),
            GroupSeed("SL", "Secured Loans", "Loans (Liability)", "Liabilities", "Balance Sheet"),
            GroupSeed("UL", "Unsecured Loans", "Loans (Liability)", "Liabilities", "Balance Sheet"),
            GroupSeed("OD", "Bank OD A/c", "Loans (Liability)", "Liabilities", "Balance Sheet"),
            GroupSeed("CL", "Current Liabilities", "", "Liabilities", "Balance Sheet"),
            GroupSeed("DT", "Duties & Taxes", "Current Liabilities", "Liabilities", "Balance Sheet"),
            GroupSeed("PR", "Provisions", "Current Liabilities", "Liabilities", "Balance Sheet"),
            GroupSeed("SC", "Sundry Creditors", "Current Liabilities", "Liabilities", "Balance Sheet"),
            GroupSeed("JW", "Jobwork Vendors", "Sundry Creditors", "Liabilities", "Balance Sheet"),
            GroupSeed("TR", "Transporters", "Sundry Creditors", "Liabilities", "Balance Sheet"),
            GroupSeed("FA", "Fixed Assets", "", "Assets", "Balance Sheet"),
            GroupSeed("PM", "Plant & Machinery", "Fixed Assets", "Assets", "Balance Sheet"),
            GroupSeed("IV", "Investments", "", "Assets", "Balance Sheet"),
            GroupSeed("CA", "Current Assets", "", "Assets", "Balance Sheet"),
            GroupSeed("SH", "Stock-in-Hand", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("DP", "Deposits (Asset)", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("LA", "Loans & Advances (Asset)", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("SD", "Sundry Debtors", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("CH", "Cash-in-Hand", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("BK", "Bank Accounts", "Current Assets", "Assets", "Balance Sheet"),
            GroupSeed("BD", "Branch / Divisions", "", "Liabilities", "Balance Sheet"),
            GroupSeed("ME", "Misc. Expenses (ASSET)", "", "Assets", "Balance Sheet"),
            GroupSeed("SP", "Suspense A/c", "", "Liabilities", "Balance Sheet"),
            GroupSeed("PA", "Purchase Account", "", "Expenses", "Trading Account"),
            GroupSeed("SA", "Sales Account", "", "Income", "Trading Account"),
            GroupSeed("ED", "Expenses (Direct)", "", "Expenses", "Trading Account"),
            GroupSeed("ID", "Income (Direct)", "", "Income", "Trading Account"),
            GroupSeed("EI", "Expenses (Indirect)", "", "Expenses", "Profit & Loss Account"),
            GroupSeed("II", "Income (Indirect)", "", "Income", "Profit & Loss Account")
        )
        groups.forEachIndexed { idx, g ->
            list += "cfg_grp_${idx + 1}" to ConfigMasterRecord(
                masterType = "GROUP",
                code = g.code,
                name = g.name,
                parentGroup = g.parent,
                nature = g.nature,
                effectIn = g.effectIn,
                category = g.nature,
                refCode = g.effectIn,
                numericA = (idx + 1).toDouble()
            )
        }

        // 8. Test Types (with 3 tonnage sample slabs)
        list += "cfg_tt_1" to ConfigMasterRecord(
            masterType = "TEST_TYPE",
            code = "TT-HYD",
            name = "Hydrostatic Shell & Seat Test (API 598)",
            numericA = 100.0,
            numericB = 100.0,
            numericC = 100.0,
            details = "100% pressure testing per API 598 / ASME B16.34"
        )
        list += "cfg_tt_2" to ConfigMasterRecord(
            masterType = "TEST_TYPE",
            code = "TT-PMI",
            name = "Positive Material Identification (PMI)",
            numericA = 2.0,
            numericB = 4.0,
            numericC = 6.0,
            details = "Spectrometer alloy verification per heat lot"
        )
        list += "cfg_tt_3" to ConfigMasterRecord(
            masterType = "TEST_TYPE",
            code = "TT-RT",
            name = "Radiography Examination (RT)",
            numericA = 1.0,
            numericB = 2.0,
            numericC = 3.0,
            details = "X-Ray / Gamma NDT on critical pressure-retaining castings"
        )
        list += "cfg_tt_4" to ConfigMasterRecord(
            masterType = "TEST_TYPE",
            code = "TT-MPI",
            name = "Magnetic Particle Inspection (MPI)",
            numericA = 2.0,
            numericB = 5.0,
            numericC = 10.0,
            details = "Surface discontinuity inspection on A105 / WCB forgings & castings"
        )

        // 9. All 109 World Currencies
        WORLD_CURRENCIES.forEach { cur ->
            val docId = "cfg_cur_${cur.code.lowercase()}"
            list += docId to ConfigMasterRecord(
                masterType = "CURRENCY",
                code = cur.code,
                name = cur.name,
                symbol = cur.symbol,
                subtitle = cur.symbol,
                numericA = cur.defaultRateInInr,
                status = "ACTIVE"
            )
        }

        return list
    }
}
