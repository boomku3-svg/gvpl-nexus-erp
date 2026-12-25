package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ErpRemarkDomain(val label: String) {
    QC("QC & Hydro"),
    STORE_GRN("Store & GRN"),
    REJECTION("Rejection"),
    DISPATCH("Packing & DC"),
    VENDOR("Vendor Follow-Up")
}

data class RemarkVoiceIntent(
    val isRemarkRequest: Boolean,
    val wantsSpeech: Boolean,
    val domain: ErpRemarkDomain
)

data class OfflineBrainInput(
    val prompt: String,
    val screenTitle: String = "GVPL Nexus ERP",
    val destination: ErpDestination = ErpDestination.DASHBOARD,
    val items: List<ItemRecord> = emptyList(),
    val prcs: List<PrcRecord> = emptyList(),
    val purchaseDocs: List<PurchaseDocRecord> = emptyList(),
    val storeTxns: List<StoreTxnRecord> = emptyList(),
    val qcRecords: List<QcRecord> = emptyList(),
    val outsourceChallans: List<OutsourceChallanRecord> = emptyList(),
    val salesDocs: List<SalesDocRecord> = emptyList(),
    val machineDowntime: List<MachineDowntimeRecord> = emptyList(),
    val diagnostics: List<DiagnosticIssue> = emptyList(),
    val persona: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
    val humor: AiHumorLevel = AiHumorLevel.PLAYFUL,
    val languageMode: ScreenCopilotLanguage = ScreenCopilotLanguage.AUTO,
    val learningRules: List<AiLearningRuleRecord> = emptyList(),
    val fallbackReason: String = ""
)

data class Api598PressureResult(
    val nominalBar: Double,
    val shellTestBar: Double,
    val seatHydroBar: Double,
    val seatPneumaticBar: Double,
    val shellTestPsi: Int,
    val seatHydroPsi: Int,
    val recommendedHoldSec: Int
)

data class GstSplitResult(
    val taxable: Double,
    val cgst: Double,
    val sgst: Double,
    val igst: Double,
    val total: Double
)

object OfflineErpBrain {

    val TTS_SPEED_OPTIONS = listOf(0.8f, 1.0f, 1.25f, 1.5f)

    fun buildLearningMemoryPromptBlock(
        rules: List<AiLearningRuleRecord>,
        activeDestination: ErpDestination? = null
    ): String {
        val active = rules
            .filter { it.enabled && it.recordType == "RULE" && it.instruction.isNotBlank() }
            .sortedByDescending { it.helpfulCount }
            .filter { rule ->
                rule.moduleScope.isBlank() ||
                    rule.moduleScope.equals("ALL", ignoreCase = true) ||
                    activeDestination == null ||
                    rule.moduleScope.equals(activeDestination.name, ignoreCase = true)
            }
            .take(14)

        if (active.isEmpty()) return ""
        val lines = active.mapIndexed { idx, r ->
            val scope = r.moduleScope.ifBlank { "ALL" }
            "${idx + 1}. [${r.category} | $scope] ${r.title}: ${r.instruction}"
        }
        return (listOf("LEARNED WORKSPACE RULES & PLANT SOP MEMORY (ALWAYS APPLY WHEN RELEVANT):") + lines)
            .joinToString("\n")
    }

    fun detectRemarkVoiceIntent(prompt: String): RemarkVoiceIntent {
        val q = prompt.lowercase()
        val isRemarkRequest =
            Regex("\\b(remark|remarks|note|comment|narration|summary note|tippani)\\b").containsMatchIn(q) ||
                q.contains("remark") ||
                q.contains("लिख") ||
                q.contains("बोल")
        val wantsSpeech =
            Regex("\\b(bol|bolna|bolke|speak|voice|read|aloud|sunao|audio)\\b").containsMatchIn(q) ||
                q.contains("bol na") ||
                q.contains("बोल")

        val domain = when {
            Regex("(qc|hydro|ndt|inspection|api\\s*598|mtc|ibr|shell|seat|test)").containsMatchIn(q) -> ErpRemarkDomain.QC
            Regex("(reject|rework|scrap|fail|hold|ncr|capa)").containsMatchIn(q) -> ErpRemarkDomain.REJECTION
            Regex("(dispatch|challan|dc|packing|invoice|lr|vehicle)").containsMatchIn(q) -> ErpRemarkDomain.DISPATCH
            Regex("(vendor|supplier|po|follow\\s*up|indent|rfq|outsource)").containsMatchIn(q) -> ErpRemarkDomain.VENDOR
            else -> ErpRemarkDomain.STORE_GRN
        }
        return RemarkVoiceIntent(isRemarkRequest, wantsSpeech, domain)
    }

    private fun resolveEffectiveLanguage(
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe,
        prompt: String
    ): ScreenCopilotLanguage {
        if (languageMode != ScreenCopilotLanguage.AUTO) return languageMode
        if (prompt.any { it in '\u0A80'..'\u0AFF' }) return ScreenCopilotLanguage.GUJARATI
        if (prompt.any { it in '\u0B80'..'\u0BFF' }) return ScreenCopilotLanguage.TAMIL
        if (prompt.any { it in '\u0900'..'\u097F' }) return ScreenCopilotLanguage.HINDI
        if (persona == AiPersonaVibe.EXECUTIVE) return ScreenCopilotLanguage.ENGLISH
        if (persona == AiPersonaVibe.SIMPLE_HINDI) return ScreenCopilotLanguage.HINDI
        if (Regex("\\b(kya|hai|he|karo|batao|kaun|kitna|bol|sunao|chahiye|nahi)\\b", RegexOption.IGNORE_CASE).containsMatchIn(prompt)) {
            return ScreenCopilotLanguage.HINGLISH
        }
        return ScreenCopilotLanguage.ENGLISH
    }

    private data class LocalizedLabels(
        val header: String,
        val remarkTitle: String,
        val metricsTitle: String,
        val actionsTitle: String,
        val voiceReadyNote: String
    )

    private fun labelsForLang(lang: ScreenCopilotLanguage, strictFormal: Boolean): LocalizedLabels = when (lang) {
        ScreenCopilotLanguage.HINDI -> LocalizedLabels(
            header = if (strictFormal) "## कार्यकारिणी सारांश (ऑफ़लाइन ERP ब्रेन)" else "## लाइव फैक्ट्री रिपोर्ट (ऑफ़लाइन ब्रेन)",
            remarkTitle = "## तैयार ERP रिमार्क (कॉपी और आवाज़ के लिए)",
            metricsTitle = "## मुख्य आंकड़े और विश्लेषण",
            actionsTitle = "## अगले कदम",
            voiceReadyNote = "यह रिमार्क साफ़ पढ़ने और तुरंत आवाज़ (TTS) प्लेबैक के लिए तैयार है।"
        )
        ScreenCopilotLanguage.GUJARATI -> LocalizedLabels(
            header = "## લાઇવ ERP સારાંશ (ઓફલાઇન બ્રેઇન)",
            remarkTitle = "## તૈયાર ERP રિમાર્ક",
            metricsTitle = "## મુખ્ય આંકડા",
            actionsTitle = "## આગળના પગલાં",
            voiceReadyNote = "આ રિમાર્ક કોપી અને વૉઇસ પ્લેબેક માટે તૈયાર છે."
        )
        ScreenCopilotLanguage.MARATHI -> LocalizedLabels(
            header = "## थेट ERP सारांश (ऑफलाइन ब्रेन)",
            remarkTitle = "## तयार ERP रिमार्क",
            metricsTitle = "## मुख्य आकडेवारी",
            actionsTitle = "## पुढील पावले",
            voiceReadyNote = "हा रिमार्क कॉपी आणि व्हॉइस प्लेबॅकसाठी तयार आहे."
        )
        ScreenCopilotLanguage.TAMIL -> LocalizedLabels(
            header = "## நேரடி ERP சுருக்கம் (ஆஃப்லைன் மூளை)",
            remarkTitle = "## தயார் செய்யப்பட்ட ERP குறிப்பு",
            metricsTitle = "## முக்கிய அளவுகள்",
            actionsTitle = "## அடுத்த நடவடிக்கைகள்",
            voiceReadyNote = "இந்த குறிப்பு நகலெடுக்கவும் குரல் வாசிப்பிற்கும் தயாராக உள்ளது."
        )
        ScreenCopilotLanguage.HINGLISH -> LocalizedLabels(
            header = if (strictFormal) "## Executive Summary (Offline ERP Brain)" else "## Live Plant Summary (Offline ERP Brain)",
            remarkTitle = "## Ready-to-Use ERP Remark",
            metricsTitle = "## Key Numbers & Findings",
            actionsTitle = "## Recommended Next Steps",
            voiceReadyNote = "Yeh remark copy aur voice readout dono ke liye ready hai."
        )
        else -> LocalizedLabels(
            header = "## Executive Summary (Offline ERP Brain)",
            remarkTitle = "## Ready-to-Use ERP Remark",
            metricsTitle = "## Live Inventory & Operations Breakdown",
            actionsTitle = "## Recommended Next Actions",
            voiceReadyNote = "Structured for instant copy and clear Text-to-Speech readout."
        )
    }

    private data class DraftedRemark(
        val title: String,
        val remarkText: String,
        val actions: List<AgentAction>
    )

    private fun buildLocalRemark(
        domain: ErpRemarkDomain,
        lang: ScreenCopilotLanguage,
        input: OfflineBrainInput
    ): DraftedRemark {
        val zeroStock = input.items.count { it.stockQty <= 0.0 }
        val lowStock = input.items.count { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }
        val qcFails = input.qcRecords.count { it.result == "FAIL" || it.result == "HOLD" }
        val pendingOut = input.outsourceChallans.count { it.status == "PENDING" }
        val pendingGrn = input.storeTxns.count { it.txnType == "GRN" && it.status == "PENDING_INSPECTION" }
        val topLowItem = input.items.firstOrNull { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }

        return when (domain) {
            ErpRemarkDomain.QC -> {
                val text = when (lang) {
                    ScreenCopilotLanguage.HINDI ->
                        "गुणवत्ता जांच रिमार्क: शेल और सीट परीक्षण API 598 मानक के अनुसार जांचा गया। हीट नंबर और प्रेशर होल्ड समय रिकॉर्ड से सत्यापित है। वर्तमान QC होल्ड/फेल मामले: $qcFails।"
                    ScreenCopilotLanguage.HINGLISH ->
                        "QC Inspection Remark: API 598 shell aur seat pressure hold test check kiya gaya. Heat No aur dimension records verified hain. Abhi $qcFails QC hold/fail record pending hain; pass lot release karein aur failed pcs Rework PRC mein shift karein."
                    else ->
                        "QC Inspection Remark: Inspected dimensional tolerance, Heat No. traceability, and API 598 shell/seat pressure retention. Active QC Hold/Fail count is $qcFails. Release compliant lots for packing and route non-conforming items to Rework PRC."
                }
                DraftedRemark(
                    title = "QC & Hydro Test Remark",
                    remarkText = text,
                    actions = listOf(
                        AgentAction(
                            type = "LOG_QC_INSPECTION",
                            label = "Draft QC Log with Remark",
                            payload = mapOf(
                                "productName" to (topLowItem?.itemName ?: "Industrial Valve Lot"),
                                "inspectedQty" to "10",
                                "acceptedQty" to "10",
                                "rejectedQty" to "0",
                                "result" to "PASS",
                                "remarks" to text.take(240)
                            )
                        )
                    )
                )
            }
            ErpRemarkDomain.REJECTION -> {
                val text = when (lang) {
                    ScreenCopilotLanguage.HINDI ->
                        "अस्वीकृति (रिजेक्शन) रिमार्क: निरीक्षण के दौरान विचलन पाए जाने पर सामग्री को होल्ड-बे में अलग रखा गया है। कारण सत्यापन के बाद रीवर्क PRC, सप्लायर रिटर्न या स्क्रैप रजिस्टर में दर्ज करें। कुल लंबित QC होल्ड: $qcFails।"
                    ScreenCopilotLanguage.HINGLISH ->
                        "Rejection Remark: Material ko inspection hold-bay mein alag rakha gaya hai. Root cause verify karke Rework PRC, Supplier Return ya Scrap Register mein update karein. Active hold/fail count: $qcFails."
                    else ->
                        "Rejection & Non-Conformance Remark: Segregated non-conforming stock in HOLD-BAY pending MRB disposition. Route balance quantity to Rework PRC, Return to Supplier, or Scrap Register (Active QC holds: $qcFails)."
                }
                DraftedRemark(
                    title = "Rejection Disposition Remark",
                    remarkText = text,
                    actions = listOf(
                        AgentAction(
                            type = "LOG_MANUAL_REJECTION",
                            label = "Log Store Rejection with Remark",
                            payload = mapOf(
                                "itemName" to (topLowItem?.itemName ?: "Valve Body Casting"),
                                "qty" to "1",
                                "uom" to (topLowItem?.uom?.ifBlank { "NOS" } ?: "NOS"),
                                "remark" to text.take(240)
                            )
                        )
                    )
                )
            }
            ErpRemarkDomain.DISPATCH -> {
                val text = when (lang) {
                    ScreenCopilotLanguage.HINDI ->
                        "पैकिंग और डिस्पैच रिमार्क: सामग्री अंतिम निरीक्षण (PDI) और IBR MTC सत्यापन के बाद सुरक्षित पैक की गई है। बॉक्स संख्या, शुद्ध वजन और डिलीवरी चालान मिलान पूर्ण है।"
                    ScreenCopilotLanguage.HINGLISH ->
                        "Dispatch & Packing Remark: Material PDI aur IBR MTC verification ke baad securely pack ho chuka hai. Box count, net/gross weight aur Delivery Challan details verified hain."
                    else ->
                        "Packing & Dispatch Remark: Finished valves verified against Final Inspection (PDI) and IBR MTC traceability. Box count, net/gross weight, and Delivery Challan details reconciled for dispatch clearance."
                }
                DraftedRemark(
                    title = "Packing & Dispatch Remark",
                    remarkText = text,
                    actions = listOf(
                        AgentAction(
                            type = "NAVIGATE",
                            label = "Open Packing & Dispatch",
                            destination = ErpDestination.PACKING_DISPATCH
                        )
                    )
                )
            }
            ErpRemarkDomain.VENDOR -> {
                val text = when (lang) {
                    ScreenCopilotLanguage.HINDI ->
                        "वेंडर फॉलो-अप रिमार्क: कृपया लंबित आउटसोर्स/खरीद ऑर्डर सामग्री ($pendingOut लंबित जॉबवर्क चालान, $lowStock कम स्टॉक आइटम) की डिलीवरी तिथि और हीट नंबर MTC के साथ प्राथमिकता पर भेजें।"
                    ScreenCopilotLanguage.HINGLISH ->
                        "Vendor Follow-Up Remark: Pending Outsource Challans ($pendingOut) aur low stock items ($lowStock) ki delivery MTC aur heat number ke saath priority par dispatch karne ka request bheja gaya."
                    else ->
                        "Vendor Follow-Up Remark: Requesting priority dispatch schedule and Heat No. MTC copies for open orders ($pendingOut pending outsource challans, $lowStock items below minimum stock threshold)."
                }
                DraftedRemark(
                    title = "Vendor Follow-Up Remark",
                    remarkText = text,
                    actions = listOf(
                        AgentAction(
                            type = "SEND_TEAM_CHAT_MESSAGE",
                            label = "Post Follow-Up Notice to Team",
                            payload = mapOf(
                                "channel" to "PRODUCTION",
                                "priority" to "NORMAL",
                                "messageText" to text.take(260)
                            )
                        )
                    )
                )
            }
            ErpRemarkDomain.STORE_GRN -> {
                val text = when (lang) {
                    ScreenCopilotLanguage.HINDI ->
                        "स्टोर व GRN रिमार्क (${input.screenTitle}): कुल ${input.items.size} आइटम जांच में $lowStock न्यूनतम स्टॉक से कम और $zeroStock शून्य स्टॉक पर हैं; $pendingGrn GRN निरीक्षण के लिए लंबित हैं। तुरंत रीऑर्डर इंडेंट जारी करें।"
                    ScreenCopilotLanguage.HINGLISH ->
                        "Store & Inventory Remark (${input.screenTitle}): Total ${input.items.size} items mein se $lowStock Min Stock ke neeche aur $zeroStock zero stock par hain, aur $pendingGrn GRN inspection pending hain. Urgent Purchase Indent raise karein."
                    else ->
                        "Store & Inventory Remark (${input.screenTitle}): Verified ${input.items.size} stock records — $lowStock item(s) below minimum stock, $zeroStock zero-stock item(s), and $pendingGrn GRN(s) awaiting inspection. Prioritize replenishment indent and inspection clearance."
                }
                DraftedRemark(
                    title = "Store & GRN Remark",
                    remarkText = text,
                    actions = if (topLowItem != null) {
                        listOf(
                            AgentAction(
                                type = "CREATE_PURCHASE_INDENT",
                                label = "Draft Indent: ${topLowItem.itemName}",
                                payload = mapOf(
                                    "itemName" to topLowItem.itemName,
                                    "qty" to max(10, ceil((topLowItem.minStockQty - topLowItem.stockQty).coerceAtLeast(0.0)).toInt()).toString(),
                                    "uom" to topLowItem.uom.ifBlank { "NOS" },
                                    "remark" to text.take(220)
                                )
                            )
                        )
                    } else {
                        listOf(
                            AgentAction(
                                type = "NAVIGATE",
                                label = "Open Store GRN",
                                destination = ErpDestination.STORE,
                                subSection = "GRN"
                            )
                        )
                    }
                )
            }
        }
    }

    fun generateOfflineBrainReply(input: OfflineBrainInput): AgentResponse {
        val lang = resolveEffectiveLanguage(input.languageMode, input.persona, input.prompt)
        val strictFormal = input.persona == AiPersonaVibe.EXECUTIVE || input.humor == AiHumorLevel.OFF
        val labels = labelsForLang(lang, strictFormal)

        val totalItems = input.items.size
        val lowStockItems = input.items.filter { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }
        val zeroStockItems = input.items.filter { it.stockQty <= 0.0 }
        val activePrcs = input.prcs.filter { it.status != "COMPLETED" && it.status != "SHORT_CLOSED" }
        val openPos = input.purchaseDocs.filter { it.docType == "PO" && it.status != "COMPLETED" && it.status != "CLOSED" }
        val pendingQc = input.qcRecords.filter { it.result == "FAIL" || it.result == "HOLD" }
        val openOut = input.outsourceChallans.filter { it.status == "PENDING" }
        val openSales = input.salesDocs.filter {
            it.docType == "SALES_ORDER" && it.status != "COMPLETED" && it.status != "SHORT_CLOSED" && it.status != "CANCELLED"
        }
        val openDowntime = input.machineDowntime.filter { it.status != "RESOLVED" }

        val remarkIntent = detectRemarkVoiceIntent(input.prompt)
        val activeLearned = input.learningRules.filter { it.enabled && it.recordType == "RULE" }

        val actions = mutableListOf<AgentAction>()
        val lines = mutableListOf(labels.header)

        if (remarkIntent.isRemarkRequest) {
            val drafted = buildLocalRemark(remarkIntent.domain, lang, input)
            lines += ""
            lines += labels.remarkTitle
            lines += "**${drafted.title}:** ${drafted.remarkText}"
            lines += "- ${labels.voiceReadyNote}"
            actions.addAll(drafted.actions)
        }

        lines += ""
        lines += labels.metricsTitle
        lines += "| Metric | Count | Status |"
        lines += "| --- | ---: | --- |"
        lines += "| Total Items | $totalItems | ${zeroStockItems.size} Zero Stock |"
        lines += "| Below Min Stock | ${lowStockItems.size} | ${if (lowStockItems.isNotEmpty()) "Reorder Needed" else "Healthy"} |"
        lines += "| Active PRCs | ${activePrcs.size} | In Shop Floor |"
        lines += "| Open POs | ${openPos.size} | Inbound Pending |"
        lines += "| QC Holds / Fails | ${pendingQc.size} | ${if (pendingQc.isNotEmpty()) "Review Required" else "Clear"} |"
        lines += "| Open Outsource Challans | ${openOut.size} | Jobwork Tracking |"
        lines += "| Open Sales Orders | ${openSales.size} | Dispatch Pipeline |"
        lines += "| Machine Breakdowns / PM | ${openDowntime.size} | Maintenance |"

        if (lowStockItems.isNotEmpty()) {
            val topItems = lowStockItems.take(4)
            lines += ""
            val summary = topItems.joinToString(", ") { "${it.itemName} (${it.stockQty}/${it.minStockQty} ${it.uom})" }
            lines += if (lang == ScreenCopilotLanguage.HINDI) {
                "- कम स्टॉक प्रमुख आइटम: $summary"
            } else {
                "- Top Low-Stock Items: $summary"
            }
            val firstLow = topItems.first()
            if (actions.none { it.type == "CREATE_PURCHASE_INDENT" }) {
                actions.add(
                    AgentAction(
                        type = "CREATE_PURCHASE_INDENT",
                        label = "Indent: ${firstLow.itemName}",
                        payload = mapOf(
                            "itemName" to firstLow.itemName,
                            "qty" to max(10, ceil((firstLow.minStockQty - firstLow.stockQty).coerceAtLeast(0.0)).toInt()).toString(),
                            "uom" to firstLow.uom.ifBlank { "NOS" },
                            "remark" to "Replenishment generated by GVPL Offline ERP Brain"
                        )
                    )
                )
            }
        }

        val wantsHeal = Regex("(error|fail|sync|fix|heal|autofix|bug|repair|issue)", RegexOption.IGNORE_CASE)
            .containsMatchIn(input.prompt)
        if (input.diagnostics.isNotEmpty() || wantsHeal) {
            lines += ""
            if (input.diagnostics.isNotEmpty()) {
                lines += "- Auto-Fix Diagnostics (${input.diagnostics.size}): ${input.diagnostics.take(3).joinToString(" | ") { it.title }}"
            } else {
                lines += "- AI Self-Heal Ready: Can retry failed collection listeners and normalize safe schema records."
            }
            actions.add(
                AgentAction(
                    type = "RUN_AI_SELF_HEAL",
                    label = if (input.diagnostics.isNotEmpty()) {
                        "AI Self-Heal (${input.diagnostics.size} Issue(s) & Sync)"
                    } else {
                        "Run AI Self-Heal & Sync Recovery"
                    }
                )
            )
            if (input.diagnostics.isNotEmpty()) {
                actions.add(
                    AgentAction(
                        type = "OPEN_AUTOFIX",
                        label = "Review ${input.diagnostics.size} Auto-Fix Issue(s)"
                    )
                )
            }
        }

        if (activeLearned.isNotEmpty()) {
            lines += ""
            lines += "- Applied Learned Rules (${activeLearned.size}): ${activeLearned.take(2).joinToString("; ") { it.title }}"
        }

        if (actions.isEmpty()) {
            actions.add(
                AgentAction(
                    type = "NAVIGATE",
                    label = "Open Store Stock Register",
                    destination = ErpDestination.STORE,
                    subSection = "STOCK_REGISTER"
                )
            )
        }

        lines += ""
        lines += labels.actionsTitle
        when (lang) {
            ScreenCopilotLanguage.HINDI -> {
                lines += "- कम स्टॉक आइटम के लिए ऊपर दिए 1-क्लिक इंडेंट कार्ड से तुरंत खरीद मांग बनाएं।"
                lines += "- रिमार्क को सुनने के लिए नीचे प्ले / स्पीड बटन दबाएं।"
            }
            ScreenCopilotLanguage.HINGLISH -> {
                lines += "- Low-stock item ke liye upar diye 1-click Indent card se turant Purchase Indent save karein."
                lines += "- Voice readout ke liye neeche Play / Pause / Speed controls use karein."
            }
            else -> {
                lines += "- Confirm the 1-click ERP Action Card above to draft replenishment or log quality updates."
                lines += "- Use the inline Voice controls below to play, pause, or adjust speech speed."
            }
        }

        val followUps = when (lang) {
            ScreenCopilotLanguage.HINDI -> listOf(
                "कम स्टॉक के लिए परचेज इंडेंट ड्राफ्ट करें",
                "QC और रिजेक्शन रिमार्क तैयार करें"
            )
            ScreenCopilotLanguage.HINGLISH -> listOf(
                "Low stock ke liye Purchase Indent draft karo",
                "QC inspection remark voice ke sath banao"
            )
            else -> listOf(
                "Draft Purchase Indent for low stock items",
                "Generate formal QC inspection remark"
            )
        }

        return AgentResponse(
            text = lines.joinToString("\n"),
            actions = actions.take(3),
            modelUsed = "GVPL Offline ERP Brain",
            followUps = followUps,
            isFallbackOffline = true,
            fallbackReason = input.fallbackReason.ifBlank { "Cloud model busy — served locally from live ERP data" }
        )
    }

    fun calculateApi598Pressure(classRating: Int, sizeInches: Double): Api598PressureResult {
        val nominalBar = when (classRating) {
            300 -> 51.1
            600 -> 102.1
            800 -> 136.0
            1500 -> 255.3
            else -> 19.6
        }
        val shellTestBar = ((nominalBar * 1.5) * 10.0).roundToInt() / 10.0
        val seatHydroBar = ((nominalBar * 1.1) * 10.0).roundToInt() / 10.0
        val recommendedHoldSec = when {
            sizeInches <= 2.0 -> 15
            sizeInches <= 8.0 -> 60
            else -> 120
        }
        return Api598PressureResult(
            nominalBar = nominalBar,
            shellTestBar = shellTestBar,
            seatHydroBar = seatHydroBar,
            seatPneumaticBar = 6.0,
            shellTestPsi = (shellTestBar * 14.5038).roundToInt(),
            seatHydroPsi = (seatHydroBar * 14.5038).roundToInt(),
            recommendedHoldSec = recommendedHoldSec
        )
    }

    fun calculateGstSplit(
        amount: Double,
        gstPercent: Double,
        isInterstate: Boolean,
        isInclusive: Boolean = false
    ): GstSplitResult {
        val cleanAmt = max(0.0, amount)
        val rate = max(0.0, gstPercent)
        val taxable = if (isInclusive) cleanAmt / (1.0 + rate / 100.0) else cleanAmt
        val taxTotal = taxable * (rate / 100.0)
        val cgst = if (isInterstate) 0.0 else taxTotal / 2.0
        val sgst = if (isInterstate) 0.0 else taxTotal / 2.0
        val igst = if (isInterstate) taxTotal else 0.0
        fun round2(v: Double) = (v * 100.0).roundToInt() / 100.0
        return GstSplitResult(
            taxable = round2(taxable),
            cgst = round2(cgst),
            sgst = round2(sgst),
            igst = round2(igst),
            total = round2(taxable + taxTotal)
        )
    }

    fun estimateSteelBarWeightKg(
        shape: String,
        outerMm: Double,
        lengthMm: Double,
        wallMm: Double = 0.0,
        densityGcm3: Double = 7.85
    ): Double {
        val d = max(0.0, outerMm)
        val lenCm = max(0.0, lengthMm) / 10.0
        val rCm = d / 20.0
        val areaCm2 = when (shape.uppercase()) {
            "HEX_BAR" -> (sqrt(3.0) / 2.0) * (d / 10.0) * (d / 10.0)
            "PIPE" -> {
                val innerRCm = max(0.0, d - 2.0 * wallMm) / 20.0
                PI * (rCm * rCm - innerRCm * innerRCm)
            }
            else -> PI * rCm * rCm
        }
        val kg = (areaCm2 * lenCm * densityGcm3) / 1000.0
        return (kg * 1000.0).roundToInt() / 1000.0
    }
}

object AiLearningLocalCache {
    private const val PREF_NAME = "gvpl_ai_learning_cache"
    private const val KEY_RULES = "rules_json_v1"

    fun load(context: Context): List<AiLearningRuleRecord> = runCatching {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RULES, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim()
                val instruction = obj.optString("instruction").trim()
                if (id.isNotBlank() && title.isNotBlank() && instruction.isNotBlank()) {
                    add(
                        AiLearningRuleRecord(
                            id = id,
                            recordType = obj.optString("recordType", "RULE"),
                            category = obj.optString("category", "SOP_RULE"),
                            title = title,
                            instruction = instruction,
                            moduleScope = obj.optString("moduleScope", "ALL"),
                            languageHint = obj.optString("languageHint", "AUTO"),
                            enabled = obj.optBoolean("enabled", true),
                            helpfulCount = obj.optLong("helpfulCount", 0L),
                            unhelpfulCount = obj.optLong("unhelpfulCount", 0L),
                            createdByName = obj.optString("createdByName", ""),
                            updatedByName = obj.optString("updatedByName", "")
                        )
                    )
                }
            }
        }
    }.getOrElse { emptyList() }

    fun save(context: Context, rules: List<AiLearningRuleRecord>) {
        runCatching {
            val arr = JSONArray()
            rules.take(120).forEach { r ->
                arr.put(
                    JSONObject().apply {
                        put("id", r.id)
                        put("recordType", r.recordType)
                        put("category", r.category)
                        put("title", r.title)
                        put("instruction", r.instruction)
                        put("moduleScope", r.moduleScope)
                        put("languageHint", r.languageHint)
                        put("enabled", r.enabled)
                        put("helpfulCount", r.helpfulCount)
                        put("unhelpfulCount", r.unhelpfulCount)
                        put("createdByName", r.createdByName)
                        put("updatedByName", r.updatedByName)
                    }
                )
            }
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RULES, arr.toString())
                .apply()
        }
    }

    fun merge(cloudRules: List<AiLearningRuleRecord>, cachedRules: List<AiLearningRuleRecord>): List<AiLearningRuleRecord> {
        val byId = linkedMapOf<String, AiLearningRuleRecord>()
        cachedRules.forEach { if (it.id.isNotBlank()) byId[it.id] = it }
        cloudRules.forEach { if (it.id.isNotBlank()) byId[it.id] = it }
        return byId.values.toList()
    }
}
