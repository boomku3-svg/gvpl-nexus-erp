package com.example.data

enum class AiConfigReadiness(val badgeLabel: String) {
    READY("READY"),
    FIREBASE_AI("FIREBASE AI"),
    NEEDS_KEY("NO KEY"),
    WARNING("CHECK KEY")
}

data class ApiKeyValidationResult(
    val isBlank: Boolean,
    val isValid: Boolean,
    val isWarningOnly: Boolean = false,
    val message: String = ""
)

data class LegacyFlagDescriptor(
    val key: String,
    val title: String,
    val description: String
)

data class ResolvedAiStatus(
    val credentials: ResolvedAiCredentials,
    val readiness: AiConfigReadiness,
    val warnings: List<String>
)

data class RuleImportCandidate(
    val record: AiLearningRuleRecord,
    val isDuplicate: Boolean,
    val existingId: String = ""
)

data class RulesImportPreview(
    val ok: Boolean,
    val errorMessage: String = "",
    val candidates: List<RuleImportCandidate> = emptyList(),
    val invalidCount: Int = 0,
    val version: Int = 1
) {
    val newCount: Int get() = candidates.count { !it.isDuplicate }
    val duplicateCount: Int get() = candidates.count { it.isDuplicate }
}

/**
 * Pure Kotlin helper for AI Settings validation, dual/split config resolution,
 * model fallback chaining, Train My AI duplicate checks, and JSON backup import/export.
 * Zero Android framework dependencies so every path is JVM unit-testable.
 */
object AiSettingsEngine {

    const val EXPORT_SCHEMA_VERSION = 1
    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val ADMIN_KEY_DOC_ID = "admin_key"
    const val PUBLIC_CONFIG_DOC_ID = "main"

    val MODEL_FALLBACK_CHAIN: List<String> = listOf(
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-4-argon"
    )

    val LEGACY_FLAG_DESCRIPTIONS: List<LegacyFlagDescriptor> = listOf(
        LegacyFlagDescriptor(
            key = "legacyAllYearsUnfiltered",
            title = "Show All Financial Years Combined (Disable FY Filtering)",
            description = "When disabled (recommended), switching 25-26 / 26-27 / 27-28 isolates transactions cleanly per year while keeping all Masters."
        ),
        LegacyFlagDescriptor(
            key = "legacySubstringMrpMatch",
            title = "Legacy Substring MRP Stock Matching",
            description = "When disabled (recommended), MRP uses exact normalized item matching plus Product Group BOM explosion instead of broad substring matching."
        ),
        LegacyFlagDescriptor(
            key = "legacyAdminDeleteBypass",
            title = "Legacy Direct Delete Without Link Guard",
            description = "When disabled (recommended), deleting any master used in items or transactions is blocked and shows all linked records."
        ),
        LegacyFlagDescriptor(
            key = "legacyStaticAiMode",
            title = "Legacy Plain-Text AI Responses (Disable Live Agent Actions)",
            description = "When disabled (recommended), Gemini AI acts as a live agent that navigates, pre-fills forms, and launches Auto-Fix diagnostics."
        )
    )

    fun maskApiKey(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Not set"
        if (clean.length <= 8) return "****"
        return "${clean.take(4)}...${clean.takeLast(4)}"
    }

    fun validateApiKeyFormat(raw: String): ApiKeyValidationResult {
        val clean = raw.trim()
        if (clean.isEmpty()) {
            return ApiKeyValidationResult(isBlank = true, isValid = true)
        }
        if (clean.any { it.isWhitespace() }) {
            return ApiKeyValidationResult(
                isBlank = false,
                isValid = false,
                message = "API key cannot contain spaces or line breaks."
            )
        }
        if (clean.length > 256) {
            return ApiKeyValidationResult(
                isBlank = false,
                isValid = false,
                message = "API key exceeds maximum supported length (256 characters)."
            )
        }
        if (clean.length < 20) {
            return ApiKeyValidationResult(
                isBlank = false,
                isValid = false,
                message = "API key looks too short. Gemini keys are typically ~39 characters starting with AIza."
            )
        }
        if (!clean.startsWith("AIza")) {
            return ApiKeyValidationResult(
                isBlank = false,
                isValid = true,
                isWarningOnly = true,
                message = "Key does not start with 'AIza'. Verify it is a valid Google AI Studio Gemini key."
            )
        }
        return ApiKeyValidationResult(isBlank = false, isValid = true)
    }

    fun normalizeSupportedModel(raw: String): String {
        val clean = raw.trim()
        return if (clean in ErpConstants.AI_MODELS) clean else PRIMARY_MODEL
    }

    fun buildCandidateChain(preferredModel: String, firebaseOnly: Boolean): List<String> {
        val clean = preferredModel.trim()
        val first = if (firebaseOnly) normalizeSupportedModel(clean) else clean.ifBlank { PRIMARY_MODEL }
        val ordered = mutableListOf(first)
        if (!firebaseOnly && clean in ErpConstants.LEGACY_AI_MODELS) {
            ordered.addAll(ErpConstants.LEGACY_AI_MODELS.filter { it != clean }.take(2))
        }
        ordered.addAll(MODEL_FALLBACK_CHAIN)
        return ordered.distinct()
    }

    fun resolveCredentials(
        local: AiSettingsState,
        sharedPublic: SharedAiConfig?,
        adminSharedKey: String = ""
    ): ResolvedAiCredentials {
        val personalKey = local.apiKey.trim()
        val sharedEnabled = sharedPublic?.workspaceKeyEnabled == true
        // Prefer dedicated admin-only vault key; fall back to legacy field only when readable (admins).
        val effectiveAdminKey = adminSharedKey.trim().ifBlank {
            sharedPublic?.sharedApiKey?.trim().orEmpty()
        }
        val workspaceKey = if (sharedEnabled) effectiveAdminKey else ""
        val publicModel = normalizeSupportedModel(sharedPublic?.defaultModel.orEmpty())
        val effectiveModel = if (local.selectedModel in ErpConstants.AI_MODELS) local.selectedModel else publicModel

        return when (local.keyPreference) {
            AiKeyPreference.FIREBASE_AI -> ResolvedAiCredentials(
                apiKey = "",
                model = normalizeSupportedModel(effectiveModel),
                sourceLabel = "Firebase AI Logic (Built-in)",
                useFirebaseAi = true
            )
            AiKeyPreference.PERSONAL -> ResolvedAiCredentials(
                apiKey = personalKey,
                model = local.selectedModel.ifBlank { effectiveModel },
                sourceLabel = if (personalKey.isNotBlank()) "Personal Device Key" else "No Personal Key",
                useFirebaseAi = false
            )
            AiKeyPreference.WORKSPACE -> when {
                workspaceKey.isNotBlank() -> ResolvedAiCredentials(
                    apiKey = workspaceKey,
                    model = sharedPublic?.defaultModel?.takeIf { it.isNotBlank() } ?: effectiveModel,
                    sourceLabel = "Workspace Shared Key (Admin)",
                    useFirebaseAi = false
                )
                sharedEnabled -> ResolvedAiCredentials(
                    apiKey = "",
                    model = publicModel,
                    sourceLabel = "Admin Key Vault (Restricted to Admins)",
                    useFirebaseAi = false
                )
                else -> ResolvedAiCredentials(
                    apiKey = "",
                    model = publicModel,
                    sourceLabel = "No Workspace Key",
                    useFirebaseAi = false
                )
            }
            AiKeyPreference.AUTO -> when {
                personalKey.isNotBlank() -> ResolvedAiCredentials(
                    apiKey = personalKey,
                    model = local.selectedModel.ifBlank { effectiveModel },
                    sourceLabel = "Personal Key (Auto)",
                    useFirebaseAi = false
                )
                workspaceKey.isNotBlank() -> ResolvedAiCredentials(
                    apiKey = workspaceKey,
                    model = sharedPublic?.defaultModel?.takeIf { it.isNotBlank() } ?: effectiveModel,
                    sourceLabel = "Workspace Shared Key (Auto)",
                    useFirebaseAi = false
                )
                else -> ResolvedAiCredentials(
                    apiKey = "",
                    model = normalizeSupportedModel(effectiveModel),
                    sourceLabel = "Firebase AI Logic (Built-in)",
                    useFirebaseAi = true
                )
            }
        }
    }

    fun evaluateStatus(
        local: AiSettingsState,
        sharedPublic: SharedAiConfig?,
        adminSharedKey: String,
        isAdmin: Boolean
    ): ResolvedAiStatus {
        val creds = resolveCredentials(local, sharedPublic, adminSharedKey)
        val warnings = mutableListOf<String>()

        val personalCheck = validateApiKeyFormat(local.apiKey)
        if (!personalCheck.isBlank && (!personalCheck.isValid || personalCheck.isWarningOnly)) {
            warnings += "Personal Key: ${personalCheck.message}"
        }
        var wsKeyCheck: ApiKeyValidationResult? = null
        if (isAdmin) {
            val wsCheck = validateApiKeyFormat(adminSharedKey.ifBlank { sharedPublic?.sharedApiKey.orEmpty() })
            wsKeyCheck = wsCheck
            if (!wsCheck.isBlank && (!wsCheck.isValid || wsCheck.isWarningOnly)) {
                warnings += "Workspace Key: ${wsCheck.message}"
            }
            if (sharedPublic?.workspaceKeyEnabled == true && adminSharedKey.isBlank() && sharedPublic.sharedApiKey.isBlank()) {
                warnings += "Workspace Shared Key is enabled but empty. Add a key or disable sharing."
            }
        }

        when (local.keyPreference) {
            AiKeyPreference.PERSONAL -> {
                if (local.apiKey.isBlank()) {
                    warnings += "Personal Key Only mode is selected, but no personal key is saved. Enter a key or switch to Auto / Firebase AI."
                }
            }
            AiKeyPreference.WORKSPACE -> {
                if (sharedPublic?.workspaceKeyEnabled != true) {
                    warnings += "Workspace Shared Key mode is selected, but Workspace sharing is disabled by Admin."
                } else if (!isAdmin) {
                    warnings += "The Admin Shared Key is stored in the Admin-only vault and is not exposed to staff devices. Switch to Auto or Firebase AI Logic (Built-in)."
                } else if (creds.apiKey.isBlank()) {
                    warnings += "Workspace Shared Key is blank. Save a key in the Admin section below."
                }
            }
            AiKeyPreference.AUTO, AiKeyPreference.FIREBASE_AI -> Unit
        }

        val isPersonalActive = !creds.useFirebaseAi && creds.sourceLabel.startsWith("Personal", ignoreCase = true)
        val isWorkspaceActive = !creds.useFirebaseAi && creds.sourceLabel.startsWith("Workspace Shared Key", ignoreCase = true)
        val activePersonalInvalid = isPersonalActive && !personalCheck.isValid
        val activeWorkspaceInvalid = isWorkspaceActive && wsKeyCheck?.isValid == false
        val readiness = when {
            creds.useFirebaseAi -> AiConfigReadiness.FIREBASE_AI
            creds.apiKey.isBlank() -> AiConfigReadiness.NEEDS_KEY
            activePersonalInvalid || activeWorkspaceInvalid ||
                warnings.any { it.startsWith("Personal Key:") && !personalCheck.isValid } -> AiConfigReadiness.WARNING
            else -> AiConfigReadiness.READY
        }

        return ResolvedAiStatus(creds, readiness, warnings)
    }

    fun isLegacyFlagEnabled(flags: LegacyFeatureFlags, key: String): Boolean = when (key) {
        "legacyAllYearsUnfiltered" -> flags.legacyAllYearsUnfiltered
        "legacySubstringMrpMatch" -> flags.legacySubstringMrpMatch
        "legacyAdminDeleteBypass" -> flags.legacyAdminDeleteBypass
        "legacyStaticAiMode" -> flags.legacyStaticAiMode
        else -> false
    }

    fun setLegacyFlag(flags: LegacyFeatureFlags, key: String, value: Boolean): LegacyFeatureFlags = when (key) {
        "legacyAllYearsUnfiltered" -> flags.copy(legacyAllYearsUnfiltered = value)
        "legacySubstringMrpMatch" -> flags.copy(legacySubstringMrpMatch = value)
        "legacyAdminDeleteBypass" -> flags.copy(legacyAdminDeleteBypass = value)
        "legacyStaticAiMode" -> flags.copy(legacyStaticAiMode = value)
        else -> flags
    }

    fun sampleVoicePhrase(language: ScreenCopilotLanguage): String = when (language) {
        ScreenCopilotLanguage.HINDI -> "नमस्ते, मैं जीवीपीएल दोस्त हूं। आपका वॉइस सेटअप तैयार है।"
        ScreenCopilotLanguage.HINGLISH -> "Namaste! Main GVPL Dost hoon. Aapka voice speed aur audio setup ekdum ready hai."
        ScreenCopilotLanguage.GUJARATI -> "નમસ્તે, હું જીવીપીએલ દોસ્ત છું. તમારો વોઇસ સેટઅપ તૈયાર છે."
        ScreenCopilotLanguage.MARATHI -> "नमस्कार, मी जीव्हीपीएल दोस्त आहे. तुमचा व्हॉइस सेटअप तयार आहे."
        ScreenCopilotLanguage.TAMIL -> "வணக்கம், நான் ஜிவிபிஎல் தோஸ்த். உங்கள் குரல் அமைப்பு தயாராக உள்ளது."
        ScreenCopilotLanguage.ENGLISH, ScreenCopilotLanguage.AUTO ->
            "Hello from GVPL Dost. Your voice readout language and playback speed are ready."
    }

    fun normalizedRuleKey(title: String, moduleScope: String): String =
        "${moduleScope.trim().uppercase().ifBlank { "ALL" }}::${title.trim().lowercase().replace(Regex("\\s+"), " ")}"

    fun findDuplicateRule(
        existing: List<AiLearningRuleRecord>,
        title: String,
        moduleScope: String,
        excludeId: String = ""
    ): AiLearningRuleRecord? {
        if (title.isBlank()) return null
        val key = normalizedRuleKey(title, moduleScope)
        return existing.firstOrNull { rule ->
            rule.recordType == "RULE" &&
                (excludeId.isBlank() || rule.id != excludeId) &&
                normalizedRuleKey(rule.title, rule.moduleScope) == key
        }
    }

    private fun jsonEscape(value: String): String = buildString(value.length + 8) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    fun buildRulesExportJson(rules: List<AiLearningRuleRecord>, exportedAtIso: String): String {
        val cleanRules = rules.filter { it.recordType == "RULE" }
        val itemsJson = cleanRules.joinToString(",\n") { rule ->
            """    {
      "category": ${jsonEscape(AiLearningCategory.fromId(rule.category).id)},
      "title": ${jsonEscape(rule.title.trim().take(160))},
      "instruction": ${jsonEscape(rule.instruction.trim().take(1500))},
      "moduleScope": ${jsonEscape(rule.moduleScope.trim().ifBlank { "ALL" }.take(80))},
      "languageHint": ${jsonEscape(rule.languageHint.trim().ifBlank { "AUTO" }.take(40))},
      "enabled": ${rule.enabled}
    }"""
        }
        return """{
  "app": "GVPL_NEXUS_ERP",
  "version": $EXPORT_SCHEMA_VERSION,
  "exportedAt": ${jsonEscape(exportedAtIso)},
  "ruleCount": ${cleanRules.size},
  "rules": [
$itemsJson
  ]
}"""
    }

    fun parseRulesImportJson(rawJson: String, existingRules: List<AiLearningRuleRecord>): RulesImportPreview {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return RulesImportPreview(ok = false, errorMessage = "Paste or select a valid JSON backup file first.")
        }
        val root = try {
            SimpleJsonParser(trimmed).parse()
        } catch (e: Exception) {
            return RulesImportPreview(ok = false, errorMessage = "Invalid JSON syntax: ${e.message ?: "parse error"}")
        }

        val version: Int
        val rulesList: List<Any?>
        when (root) {
            is Map<*, *> -> {
                version = (root["version"] as? Number)?.toInt() ?: 1
                val rawRules = root["rules"]
                if (rawRules !is List<*>) {
                    return RulesImportPreview(ok = false, errorMessage = "JSON object must contain a 'rules' array.")
                }
                rulesList = rawRules
            }
            is List<*> -> {
                version = 1
                rulesList = root
            }
            else -> return RulesImportPreview(ok = false, errorMessage = "Expected a JSON object with 'rules' or a JSON array.")
        }

        val validTrainCategories = AiLearningCategory.entries
            .filter { it != AiLearningCategory.FEEDBACK_LOG }
            .map { it.id }
            .toSet()

        val candidates = mutableListOf<RuleImportCandidate>()
        var invalidCount = 0
        val seenKeys = mutableSetOf<String>()

        for (item in rulesList) {
            val map = item as? Map<*, *>
            if (map == null) {
                invalidCount++
                continue
            }
            val title = (map["title"] as? String)?.trim().orEmpty().take(160)
            val instruction = (map["instruction"] as? String)?.trim().orEmpty().take(1500)
            if (title.isBlank() || instruction.isBlank()) {
                invalidCount++
                continue
            }
            val rawCat = (map["category"] as? String)?.trim()?.uppercase().orEmpty()
            val category = if (rawCat in validTrainCategories) rawCat else AiLearningCategory.SOP_RULE.id
            val moduleScope = (map["moduleScope"] as? String)?.trim()?.uppercase()?.ifBlank { "ALL" }?.take(80) ?: "ALL"
            val languageHint = (map["languageHint"] as? String)?.trim()?.uppercase()?.ifBlank { "AUTO" }?.take(40) ?: "AUTO"
            val enabled = (map["enabled"] as? Boolean) ?: true

            val key = normalizedRuleKey(title, moduleScope)
            if (!seenKeys.add(key)) {
                invalidCount++
                continue
            }

            val existing = findDuplicateRule(existingRules, title, moduleScope)
            candidates += RuleImportCandidate(
                record = AiLearningRuleRecord(
                    id = existing?.id.orEmpty(),
                    recordType = "RULE",
                    category = category,
                    title = title,
                    instruction = instruction,
                    moduleScope = moduleScope,
                    languageHint = languageHint,
                    enabled = enabled,
                    helpfulCount = existing?.helpfulCount ?: 0L,
                    unhelpfulCount = existing?.unhelpfulCount ?: 0L,
                    createdByName = existing?.createdByName.orEmpty()
                ),
                isDuplicate = existing != null,
                existingId = existing?.id.orEmpty()
            )
        }

        if (candidates.isEmpty()) {
            return RulesImportPreview(
                ok = false,
                errorMessage = if (invalidCount > 0) "No valid rules found ($invalidCount invalid entry/entries skipped)." else "Backup contains zero rules.",
                invalidCount = invalidCount,
                version = version
            )
        }
        return RulesImportPreview(ok = true, candidates = candidates, invalidCount = invalidCount, version = version)
    }

    /** Minimal strict RFC-8259 JSON parser with zero Android dependencies. */
    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWs()
            val v = parseValue()
            skipWs()
            if (pos != src.length) throw IllegalArgumentException("Unexpected trailing characters at $pos")
            return v
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '${src[pos]}' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected string key at $pos")
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                map[key] = parseValue()
                skipWs()
                when {
                    pos < src.length && src[pos] == ',' -> pos++
                    pos < src.length && src[pos] == '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWs()
                when {
                    pos < src.length && src[pos] == ',' -> pos++
                    pos < src.length && src[pos] == ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Unknown escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!src.startsWith(literal, pos)) throw IllegalArgumentException("Expected $literal at $pos")
            pos += literal.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }
    }
}
