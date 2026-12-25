package com.example.data

import org.json.JSONArray
import org.json.JSONObject

enum class NexusStepKind {
    CLI_COMMAND,
    WRITE_FILE,
    READ_FILE,
    GITHUB_INSPECT,
    ONLINE_SEARCH,
    LAN_SCAN,
    TV_DISCOVER,
    TV_OPEN_YOUTUBE,
    OS_OPEN_APP,
    OS_CALL,
    OS_WIFI_HOTSPOT
}

enum class NexusRiskLevel {
    SAFE,
    INSTALL,
    WRITE,
    SYSTEM
}

enum class NexusStepStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED,
    SKIPPED
}

enum class NexusPlanStatus {
    AWAITING_APPROVAL,
    RUNNING,
    SELF_HEALING,
    COMPLETED,
    FAILED
}

data class NexusClarifyField(
    val key: String,
    val label: String,
    val placeholder: String = "",
    val type: String = "text", // text | password | select
    val required: Boolean = true,
    val defaultValue: String = "",
    val options: List<String> = emptyList(),
    val helperText: String = ""
)

data class NexusClarifyRequest(
    val id: String,
    val title: String,
    val rationale: String,
    val guideTitle: String = "",
    val guideUrl: String = "",
    val guideSteps: List<String> = emptyList(),
    val fields: List<NexusClarifyField> = emptyList(),
    val resumePromptTemplate: String = "",
    val storeKeyTarget: String = "" // GITHUB_TOKEN | WORKSPACE_PATH | ROUTER_URL
)

data class NexusPlanStep(
    val id: String,
    val kind: NexusStepKind,
    val title: String,
    val description: String = "",
    val risk: NexusRiskLevel = NexusRiskLevel.SAFE,
    val enabled: Boolean = true,
    val command: String = "",
    val filePath: String = "",
    val fileContent: String = "",
    val target: String = "",
    val param: String = "",
    val status: NexusStepStatus = NexusStepStatus.PENDING,
    val outputLog: String = "",
    val exitCode: Int? = null
)

data class NexusPlan(
    val id: String,
    val title: String,
    val summary: String,
    val repoUrl: String = "",
    val autoHealEnabled: Boolean = true,
    val status: NexusPlanStatus = NexusPlanStatus.AWAITING_APPROVAL,
    val steps: List<NexusPlanStep> = emptyList(),
    val diagnosis: NexusErrorDiagnosis? = null
)

data class NexusOnlineSearchResult(
    val source: String,
    val title: String,
    val url: String,
    val snippet: String
)

data class NexusErrorDiagnosis(
    val summary: String,
    val rootCause: String,
    val suggestedFixTitle: String,
    val suggestedFixSteps: List<NexusPlanStep> = emptyList(),
    val onlineReferences: List<NexusOnlineSearchResult> = emptyList()
)

data class NexusLanDevice(
    val ip: String,
    val mac: String = "",
    val vendorHint: String = "Unknown Device",
    val role: String = "DEVICE", // ROUTER | SMART_TV | THIS_DEVICE | DEVICE
    val openPorts: List<Int> = emptyList(),
    val isReachable: Boolean = true,
    val supportsDial: Boolean = false,
    val supportsAdb: Boolean = false
)

data class NexusLanScanResult(
    val ok: Boolean,
    val localIp: String = "",
    val subnet: String = "",
    val gatewayIp: String = "",
    val routerAdminUrl: String = "",
    val devices: List<NexusLanDevice> = emptyList(),
    val scannedAt: String = "",
    val note: String = "",
    val error: String = ""
)

data class NexusSmartTvDevice(
    val ip: String,
    val friendlyName: String,
    val manufacturer: String = "",
    val modelName: String = "",
    val applicationUrl: String = "",
    val youtubeStatus: String = "",
    val supportsDial: Boolean = false,
    val supportsAdb: Boolean = false
)

data class NexusTvDiagnosticReport(
    val ok: Boolean,
    val wifiConnected: Boolean,
    val localIp: String = "",
    val subnet: String = "",
    val gatewayIp: String = "",
    val ssdpPacketCount: Int = 0,
    val tvs: List<NexusSmartTvDevice> = emptyList(),
    val probableCauses: List<String> = emptyList(),
    val troubleshootingSteps: List<String> = emptyList(),
    val error: String = ""
)

data class RepoSetupRecipe(
    val detectedStacks: List<String>,
    val installCommands: List<Pair<String, String>>,
    val startCommand: Pair<String, String>? = null,
    val testCommand: Pair<String, String>? = null,
    val notes: List<String> = emptyList()
)

data class NexusParsedBlocks(
    val cleanText: String,
    val clarify: NexusClarifyRequest? = null,
    val plan: NexusPlan? = null
)

data class NexusLocalIntentMatch(
    val replyText: String,
    val clarify: NexusClarifyRequest? = null,
    val plan: NexusPlan? = null,
    val followUps: List<String> = emptyList()
)

data class ResolvedPhoneCandidate(
    val name: String,
    val phone: String,
    val source: String
)

data class GithubRepoSummary(
    val fullName: String,
    val htmlUrl: String,
    val cloneUrl: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val description: String = "",
    val language: String = "",
    val updatedAt: String = ""
)

data class GithubRepoInspection(
    val ok: Boolean,
    val slug: String = "",
    val cloneUrl: String = "",
    val defaultBranch: String = "main",
    val description: String = "",
    val recipe: RepoSetupRecipe? = null,
    val error: String = ""
)

data class NexusVaultState(
    val githubToken: String = "",
    val githubUsername: String = "",
    val routerAdminUrl: String = "",
    val autoHealOnError: Boolean = true
)

/**
 * Pure Kotlin domain engine for the GVPL Dost Nexus Agent (100% JVM unit testable).
 * Coordinates structured plan/clarify parsing, GitHub repo setup detection,
 * CLI error self-healing diagnosis, OUI vendor lookup, and contact phone resolution.
 */
object NexusAgentEngine {

    const val GITHUB_PAT_GUIDE_URL = "https://github.com/settings/tokens?type=beta"

    val GITHUB_PAT_GUIDE_STEPS: List<String> = listOf(
        "Open GitHub -> Settings -> Developer settings -> Personal access tokens.",
        "Choose Fine-grained tokens (recommended) or Classic token.",
        "Grant Repository Contents (Read/Write) and Metadata permissions for the repos you want GVPL Dost to manage.",
        "Generate the token, copy it (ghp_... or github_pat_...), and paste it below.",
        "Your token stays strictly on this device under your signed-in account and is never synced to Firestore."
    )

    val NEXUS_SYSTEM_CAPABILITIES_DOC = """
        AUTONOMOUS NEXUS AGENT CAPABILITIES (Clarify First + 1-Tap Plan Approval Gate):
        When the user asks for GitHub repo tasks, CLI/code scripts & package setup, Wi-Fi/Hotspot control, LAN connected device scanning, Smart TV YouTube launch, phone calls, opening external apps, or live online search:
        1. NEVER execute multi-step or system changes silently without user confirmation.
        2. If ANY credential, repository URL, hotspot password, or phone number is missing or ambiguous, respond clearly AND append <NEXUS_CLARIFY>{...}</NEXUS_CLARIFY> with concise fields and optional setup guide steps.
        3. Once inputs are clear, output a 1-Tap Execution Plan inside <NEXUS_PLAN>{...}</NEXUS_PLAN>:
           {
             "title": "Short plan title",
             "summary": "What this plan accomplishes and what permissions it uses",
             "autoHealEnabled": true,
             "steps": [
               {
                 "id": "step_1",
                 "kind": "CLI_COMMAND | WRITE_FILE | READ_FILE | GITHUB_INSPECT | ONLINE_SEARCH | LAN_SCAN | TV_DISCOVER | TV_OPEN_YOUTUBE | OS_OPEN_APP | OS_CALL | OS_WIFI_HOTSPOT",
                 "title": "Step label",
                 "risk": "SAFE | INSTALL | WRITE | SYSTEM",
                 "command": "optional command",
                 "filePath": "optional relative workspace path",
                 "fileContent": "optional content",
                 "target": "repo URL / search query / app name / phone / WIFI_PANEL | HOTSPOT_SETTINGS",
                 "param": "optional video query or extra hint"
               }
             ]
           }
        4. Use ONLY clean text and Markdown. Zero Unicode emojis anywhere.
    """.trimIndent()

    fun stripNexusStructuredTagsForStreaming(raw: String): String {
        val markers = listOf("<NEXUS_CLARIFY", "<NEXUS_PLAN", "<ACTIONS", "<FOLLOWUPS")
        val upper = raw.uppercase()
        val cutAt = markers.map { upper.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: -1
        return (if (cutAt >= 0) raw.substring(0, cutAt) else raw).trim()
    }

    fun parseNexusAgentBlocks(rawText: String, nowMs: Long = System.currentTimeMillis()): NexusParsedBlocks {
        var cleanText = rawText
        var clarify: NexusClarifyRequest? = null
        var plan: NexusPlan? = null

        val clarifyMatch = Regex("<NEXUS_CLARIFY>([\\s\\S]*?)</NEXUS_CLARIFY>", RegexOption.IGNORE_CASE).find(cleanText)
        if (clarifyMatch != null) {
            cleanText = cleanText.replace(clarifyMatch.value, "").trim()
            runCatching {
                val obj = JSONObject(clarifyMatch.groupValues[1].trim())
                val title = obj.optString("title").trim()
                val arr = obj.optJSONArray("fields")
                if (title.isNotBlank() && arr != null && arr.length() > 0) {
                    val fields = (0 until arr.length()).mapNotNull { i ->
                        val f = arr.optJSONObject(i) ?: return@mapNotNull null
                        val key = f.optString("key").trim().ifBlank { "field_$i" }
                        val label = f.optString("label").trim().ifBlank { "Value" }
                        val optsArr = f.optJSONArray("options")
                        val options = if (optsArr != null) {
                            (0 until optsArr.length()).mapNotNull { j -> optsArr.optString(j).takeIf { it.isNotBlank() } }
                        } else emptyList()
                        NexusClarifyField(
                            key = key,
                            label = label,
                            placeholder = f.optString("placeholder"),
                            type = f.optString("type").ifBlank { "text" },
                            required = f.optBoolean("required", true),
                            defaultValue = f.optString("defaultValue"),
                            options = options,
                            helperText = f.optString("helperText")
                        )
                    }
                    val stepsArr = obj.optJSONArray("guideSteps")
                    val guideSteps = if (stepsArr != null) {
                        (0 until stepsArr.length()).mapNotNull { i -> stepsArr.optString(i).takeIf { it.isNotBlank() } }
                    } else emptyList()
                    clarify = NexusClarifyRequest(
                        id = obj.optString("id").ifBlank { "clarify_$nowMs" },
                        title = title,
                        rationale = obj.optString("rationale").ifBlank { "Additional details are required before executing." },
                        guideTitle = obj.optString("guideTitle"),
                        guideUrl = obj.optString("guideUrl"),
                        guideSteps = guideSteps,
                        fields = fields,
                        resumePromptTemplate = obj.optString("resumePromptTemplate"),
                        storeKeyTarget = obj.optString("storeKeyTarget")
                    )
                }
            }
        }

        val planMatch = Regex("<NEXUS_PLAN>([\\s\\S]*?)</NEXUS_PLAN>", RegexOption.IGNORE_CASE).find(cleanText)
        if (planMatch != null) {
            cleanText = cleanText.replace(planMatch.value, "").trim()
            runCatching {
                val obj = JSONObject(planMatch.groupValues[1].trim())
                val title = obj.optString("title").trim()
                val arr = obj.optJSONArray("steps")
                if (title.isNotBlank() && arr != null && arr.length() > 0) {
                    val steps = (0 until arr.length()).mapNotNull { idx ->
                        val s = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val kind = runCatching {
                            NexusStepKind.valueOf(s.optString("kind").uppercase().trim())
                        }.getOrDefault(NexusStepKind.CLI_COMMAND)
                        val risk = runCatching {
                            NexusRiskLevel.valueOf(s.optString("risk").uppercase().trim())
                        }.getOrDefault(NexusRiskLevel.SAFE)
                        NexusPlanStep(
                            id = s.optString("id").ifBlank { "step_${idx + 1}" },
                            kind = kind,
                            title = s.optString("title").trim().ifBlank { "Step ${idx + 1}" },
                            description = s.optString("description"),
                            risk = risk,
                            enabled = s.optBoolean("enabled", true),
                            command = s.optString("command"),
                            filePath = s.optString("filePath"),
                            fileContent = s.optString("fileContent"),
                            target = s.optString("target"),
                            param = s.optString("param"),
                            status = NexusStepStatus.PENDING
                        )
                    }
                    if (steps.isNotEmpty()) {
                        plan = NexusPlan(
                            id = obj.optString("id").ifBlank { "plan_$nowMs" },
                            title = title,
                            summary = obj.optString("summary").ifBlank { "Review and approve each step before execution." },
                            repoUrl = obj.optString("repoUrl"),
                            autoHealEnabled = obj.optBoolean("autoHealEnabled", true),
                            status = NexusPlanStatus.AWAITING_APPROVAL,
                            steps = steps
                        )
                    }
                }
            }
        }

        return NexusParsedBlocks(cleanText = cleanText, clarify = clarify, plan = plan)
    }

    fun validateGithubTokenFormat(token: String): String? {
        val clean = token.trim()
        if (clean.isBlank()) return "GitHub Personal Access Token cannot be empty."
        if (clean.length < 16) return "Token appears too short."
        if (!Regex("^(ghp_|github_pat_|gho_|ghu_)").containsMatchIn(clean)) {
            return "GitHub tokens usually start with ghp_ or github_pat_."
        }
        return null
    }

    fun maskToken(token: String): String {
        val clean = token.trim()
        if (clean.isBlank()) return "Not configured"
        if (clean.length <= 8) return "****"
        return "${clean.take(4)}...${clean.takeLast(4)}"
    }

    fun parseGithubRepoSlug(input: String): String? {
        val clean = input.trim().removeSuffix(".git")
        val urlMatch = Regex("github\\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)", RegexOption.IGNORE_CASE).find(clean)
        if (urlMatch != null) return urlMatch.groupValues[1]
        val slugMatch = Regex("^([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)$").find(clean)
        return slugMatch?.groupValues?.get(1)
    }

    fun analyzeRepoManifests(manifests: Map<String, String>): RepoSetupRecipe {
        val stacks = mutableListOf<String>()
        val installs = mutableListOf<Pair<String, String>>()
        var startCmd: Pair<String, String>? = null
        var testCmd: Pair<String, String>? = null
        val notes = mutableListOf<String>()

        manifests["package.json"]?.let { rawPkg ->
            stacks += "Node.js / JavaScript"
            val hasLockPnpm = manifests.containsKey("pnpm-lock.yaml")
            val hasLockYarn = manifests.containsKey("yarn.lock")
            when {
                hasLockPnpm -> installs += "Install Node packages (pnpm)" to "pnpm install"
                hasLockYarn -> installs += "Install Node packages (yarn)" to "yarn install"
                else -> installs += "Install Node packages (npm)" to "npm install"
            }
            runCatching {
                val pkg = JSONObject(rawPkg)
                val scripts = pkg.optJSONObject("scripts")
                if (scripts != null) {
                    val startKey = listOf("dev", "start", "serve").firstOrNull { scripts.has(it) }
                    if (startKey != null) {
                        val runner = if (hasLockPnpm) "pnpm" else if (hasLockYarn) "yarn" else "npm run"
                        startCmd = "Run script ($startKey)" to "$runner $startKey"
                    }
                    if (scripts.has("test")) {
                        testCmd = "Run project tests" to "npm test"
                    }
                }
            }
        }

        if (manifests.containsKey("requirements.txt") || manifests.containsKey("pyproject.toml")) {
            stacks += "Python"
            if (manifests.containsKey("requirements.txt")) {
                installs += "Create Python venv & install requirements.txt" to
                    "python3 -m venv .venv && .venv/bin/pip install -r requirements.txt"
            } else {
                installs += "Install Python package (pyproject.toml)" to "pip install -e ."
            }
            val pyText = manifests["pyproject.toml"] ?: manifests["requirements.txt"].orEmpty()
            if ("fastapi" in pyText || "uvicorn" in pyText) {
                notes += "Detected FastAPI/Uvicorn entry stack."
                if (startCmd == null) startCmd = "Start Uvicorn server" to "uvicorn main:app --reload"
            }
        }

        if (manifests.containsKey("build.gradle.kts") || manifests.containsKey("build.gradle")) {
            stacks += "Android / Gradle"
            installs += "Resolve Gradle dependencies" to "./gradlew assembleDebug"
            testCmd = "Run Gradle unit tests" to "./gradlew testDebugUnitTest"
        }

        if (manifests.containsKey("Cargo.toml")) {
            stacks += "Rust / Cargo"
            installs += "Build Rust crate" to "cargo build"
            if (startCmd == null) startCmd = "Run Cargo binary" to "cargo run"
        }

        if (stacks.isEmpty()) {
            notes += "No standard package manifest found at repo root; inspect README.md before running."
        }

        return RepoSetupRecipe(stacks, installs, startCmd, testCmd, notes)
    }

    fun diagnoseCliFailure(command: String, outputText: String): NexusErrorDiagnosis {
        val out = outputText
        if (Regex("EACCES|permission denied", RegexOption.IGNORE_CASE).containsMatchIn(out)) {
            return NexusErrorDiagnosis(
                summary = "Permission denied while executing step.",
                rootCause = "Missing execute permission or Termux/workspace folder ownership restriction.",
                suggestedFixTitle = "Grant executable permissions (+x) and retry",
                suggestedFixSteps = listOf(
                    NexusPlanStep(
                        id = "fix_perm",
                        kind = NexusStepKind.CLI_COMMAND,
                        title = "Make script executable and retry",
                        risk = NexusRiskLevel.WRITE,
                        command = "chmod +x gradlew 2>/dev/null || true && $command"
                    )
                )
            )
        }
        val missingNodeMod = Regex("Cannot find module ['\"]([^'\"]+)['\"]", RegexOption.IGNORE_CASE).find(out)
        if (missingNodeMod != null) {
            val pkg = missingNodeMod.groupValues[1].split("/").let { parts ->
                if (parts.first().startsWith("@") && parts.size >= 2) "${parts[0]}/${parts[1]}" else parts.first()
            }
            return NexusErrorDiagnosis(
                summary = "Missing Node.js package: $pkg",
                rootCause = "Dependency '$pkg' is missing from node_modules.",
                suggestedFixTitle = "Install $pkg and retry",
                suggestedFixSteps = listOf(
                    NexusPlanStep(
                        id = "fix_npm",
                        kind = NexusStepKind.CLI_COMMAND,
                        title = "Install missing package $pkg",
                        risk = NexusRiskLevel.INSTALL,
                        command = "npm install $pkg"
                    ),
                    NexusPlanStep(
                        id = "fix_retry_npm",
                        kind = NexusStepKind.CLI_COMMAND,
                        title = "Retry command",
                        risk = NexusRiskLevel.WRITE,
                        command = command
                    )
                )
            )
        }
        val missingPyMod = Regex("No module named ['\"]([^'\"]+)['\"]", RegexOption.IGNORE_CASE).find(out)
        if (missingPyMod != null) {
            val pkg = missingPyMod.groupValues[1].split(".").first()
            return NexusErrorDiagnosis(
                summary = "Missing Python module: $pkg",
                rootCause = "Python environment is missing '$pkg'.",
                suggestedFixTitle = "pip install $pkg & retry",
                suggestedFixSteps = listOf(
                    NexusPlanStep(
                        id = "fix_pip",
                        kind = NexusStepKind.CLI_COMMAND,
                        title = "Install Python package $pkg",
                        risk = NexusRiskLevel.INSTALL,
                        command = "pip install $pkg"
                    ),
                    NexusPlanStep(
                        id = "fix_retry_pip",
                        kind = NexusStepKind.CLI_COMMAND,
                        title = "Retry command",
                        risk = NexusRiskLevel.WRITE,
                        command = command
                    )
                )
            )
        }
        val portBusy = Regex("EADDRINUSE|address already in use.*?:(\\d+)", RegexOption.IGNORE_CASE).find(out)
        if (portBusy != null) {
            val port = portBusy.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "target port"
            return NexusErrorDiagnosis(
                summary = "Network port $port is already occupied.",
                rootCause = "Another running process is bound to $port.",
                suggestedFixTitle = "Search resolution & free conflicting process",
                suggestedFixSteps = listOf(
                    NexusPlanStep(
                        id = "fix_port_search",
                        kind = NexusStepKind.ONLINE_SEARCH,
                        title = "Research EADDRINUSE fix for port $port",
                        risk = NexusRiskLevel.SAFE,
                        target = "EADDRINUSE port $port kill process"
                    )
                )
            )
        }
        return NexusErrorDiagnosis(
            summary = "Step reported a runtime or build error.",
            rootCause = out.lines().takeLast(4).joinToString(" ").ifBlank { "Non-zero exit status." },
            suggestedFixTitle = "Research error online & verify prerequisites",
            suggestedFixSteps = listOf(
                NexusPlanStep(
                    id = "fix_online",
                    kind = NexusStepKind.ONLINE_SEARCH,
                    title = "Search online solutions for this error",
                    risk = NexusRiskLevel.SAFE,
                    target = out.lines().lastOrNull { it.isNotBlank() }?.take(120) ?: command
                )
            )
        )
    }

    fun lookupOuiVendor(mac: String): String {
        val clean = mac.lowercase().replace('-', ':').trim()
        val prefix = clean.split(':').take(3).joinToString(":")
        return when (prefix) {
            "b8:27:eb", "dc:a6:32", "e4:5f:01" -> "Raspberry Pi"
            "00:1a:11", "3c:28:6d", "f4:f5:d8", "54:60:09" -> "Google / Chromecast / Android TV"
            "dc:ef:ca", "24:4c:e3", "74:c6:3b", "fc:65:de" -> "Amazon Fire TV / Echo"
            "cc:6e:a4", "50:85:69", "8c:79:f5", "00:16:6c" -> "Samsung Smart TV / Mobile"
            "38:8c:50", "c4:36:6c", "a8:23:fe", "00:e0:91" -> "LG webOS Smart TV"
            "04:5d:4b", "30:52:cb", "b0:c5:59" -> "Sony Bravia TV"
            "64:9a:63", "28:6c:07", "34:ce:00" -> "Xiaomi / Mi TV"
            "3c:5a:b4", "a4:77:33" -> "Apple Device"
            else -> "Network Device"
        }
    }

    fun parseXmlTag(xml: String, tagName: String): String {
        val regex = Regex("<$tagName[^>]*>([^<]+)</$tagName>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    fun resolvePhoneForCall(
        query: String,
        employees: List<EmployeeRecord>,
        parties: List<PartyRecord>
    ): List<ResolvedPhoneCandidate> {
        val digitsOnly = query.replace(Regex("[^+\\d]"), "")
        if (digitsOnly.length >= 6) {
            return listOf(ResolvedPhoneCandidate(name = query.trim(), phone = digitsOnly, source = "Direct Number"))
        }
        val clean = query.lowercase()
            .replace(Regex("\\b(call|dial|phone|ring|please|karo|lagao|ko)\\b"), " ")
            .trim()
        if (clean.length < 2) return emptyList()
        val matches = mutableListOf<ResolvedPhoneCandidate>()
        employees.forEach { emp ->
            val phone = emp.phone.ifBlank { emp.emergencyContact }.trim()
            if (phone.isNotBlank() && emp.name.lowercase().contains(clean)) {
                matches += ResolvedPhoneCandidate(emp.name, phone, "Employee (${emp.department})")
            }
        }
        parties.forEach { p ->
            val phone = p.mobile.ifBlank { p.whatsapp }.trim()
            val matchesParty = p.companyName.lowercase().contains(clean) || p.contactPerson.lowercase().contains(clean)
            if (phone.isNotBlank() && matchesParty) {
                val label = listOf(p.companyName, p.contactPerson).filter { it.isNotBlank() }.joinToString(" - ")
                matches += ResolvedPhoneCandidate(label, phone, "Party (${p.partyType})")
            }
        }
        return matches.distinctBy { it.phone }.take(6)
    }

    fun shouldUseNexusToolsPrompt(prompt: String): Boolean = Regex(
        "\\b(github|git|repo|repository|install|npm|pip|yarn|pnpm|python|node|code|script|cli|terminal|command|run|wifi|wi-fi|hotspot|password|network|devices|connected|kick|block|remove user|tv|youtube|cast|call|dial|whatsapp|chrome|vscode|termux|search online|find online|internet|packet|package)\\b",
        RegexOption.IGNORE_CASE
    ).containsMatchIn(prompt)

    fun tryBuildLocalNexusIntent(
        prompt: String,
        vault: NexusVaultState,
        employees: List<EmployeeRecord>,
        parties: List<PartyRecord>,
        nowMs: Long = System.currentTimeMillis()
    ): NexusLocalIntentMatch? {
        val q = prompt.trim()
        if (q.isBlank()) return null

        // 1. TV YouTube Discovery & Launch
        if (Regex("\\b(tv|smart tv|television)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) &&
            Regex("\\b(youtube|yt|open|play|connect|cast|chalu|kholo)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
        ) {
            val queryMatch = Regex("(?:play|search|watch)\\s+[\"']?([^\"'\\n]+?)[\"']?\\s+(?:on|in)\\s+(?:my\\s+)?tv", RegexOption.IGNORE_CASE).find(q)
            val videoQuery = queryMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            return NexusLocalIntentMatch(
                replyText = listOf(
                    "## Smart TV YouTube Connection Plan",
                    "I will scan your current Wi-Fi network via SSDP DIAL multicast and Cast TCP probes (ports 8008, 8009, 8080, 5555) to locate your Smart TV and open YouTube.",
                    "- If no TV responds, I will run automatic diagnostics (Wi-Fi frequency/AP-isolation check, multicast probe count, gateway check) and show exact fix steps."
                ).joinToString("\n\n"),
                plan = NexusPlan(
                    id = "plan_tv_$nowMs",
                    title = if (videoQuery.isNotBlank()) "Open YouTube ($videoQuery) on Smart TV" else "Discover Smart TV & Launch YouTube",
                    summary = "Discover Smart TV over Wi-Fi SSDP DIAL, open YouTube, or generate full connection diagnostics.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "tv_step_1",
                            kind = NexusStepKind.TV_DISCOVER,
                            title = "Scan Wi-Fi for Smart TVs (SSDP DIAL + Cast)",
                            risk = NexusRiskLevel.SAFE
                        ),
                        NexusPlanStep(
                            id = "tv_step_2",
                            kind = NexusStepKind.TV_OPEN_YOUTUBE,
                            title = if (videoQuery.isNotBlank()) "Open YouTube ($videoQuery) on TV" else "Open YouTube on discovered TV",
                            risk = NexusRiskLevel.SYSTEM,
                            param = videoQuery
                        )
                    )
                ),
                followUps = listOf("Scan all connected LAN devices", "Run TV Wi-Fi diagnostics")
            )
        }

        // 2. Network Device Scan / Remove User
        if ((Regex("\\b(network|wifi|wi-fi|router|lan)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) &&
                    Regex("\\b(device|devices|user|users|connected|list|scan|kitne|kitane|jude|kaun)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)) ||
            Regex("\\b(remove|kick|block|hata|disconnect)\\b.*\\b(user|device|ip|mac)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
        ) {
            val isKick = Regex("\\b(remove|kick|block|hata|disconnect)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
            return NexusLocalIntentMatch(
                replyText = if (isKick) {
                    "## Connected Network Scan & Router Removal Helper\n\nI will first scan your local Wi-Fi subnet and gateway to identify active devices (IP/MAC/ports). Because Android does not allow third-party apps to silently kick Wi-Fi clients without router admin auth, I will open a direct Router Admin Block Helper for your selected device."
                } else {
                    "## Local Network Connected Device Scan\n\nTap **Approve & Run Plan** below to inspect your active Wi-Fi subnet, detect your router gateway, and list responsive devices."
                },
                plan = NexusPlan(
                    id = "plan_lan_$nowMs",
                    title = if (isKick) "Scan Network Devices & Open Router Block Helper" else "Scan Connected Wi-Fi / LAN Devices",
                    summary = "Probe active local subnet + ports + gateway admin URL.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "lan_step_1",
                            kind = NexusStepKind.LAN_SCAN,
                            title = "Scan connected devices on local Wi-Fi subnet",
                            risk = NexusRiskLevel.SAFE
                        )
                    )
                ),
                followUps = listOf("Check if Smart TV is on this Wi-Fi", "Open Router Admin Gateway")
            )
        }

        // 3. GitHub Connect or Repo Setup
        if (Regex("\\b(github|git clone|install.*repo|connect.*github|setup.*repo)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)) {
            val slug = parseGithubRepoSlug(q)
            if (vault.githubToken.isBlank() && slug == null) {
                return NexusLocalIntentMatch(
                    replyText = "## Connect Your GitHub Account (Device-Local Vault)\n\nTo browse private repositories and generate repository install steps, enter your **GitHub Personal Access Token (PAT)**. It stays encrypted/isolated in this device's per-user storage and never syncs to Firestore.",
                    clarify = NexusClarifyRequest(
                        id = "clarify_gh_$nowMs",
                        title = "GitHub Personal Access Token Needed",
                        rationale = "Enter your GitHub PAT (and optional owner/repo slug) so GVPL Dost can inspect your repositories.",
                        guideTitle = "How to Create a GitHub Personal Access Token",
                        guideUrl = GITHUB_PAT_GUIDE_URL,
                        guideSteps = GITHUB_PAT_GUIDE_STEPS,
                        storeKeyTarget = "GITHUB_TOKEN",
                        resumePromptTemplate = "Inspect and prepare GitHub repository {{repoUrl}}",
                        fields = listOf(
                            NexusClarifyField(
                                key = "githubToken",
                                label = "GitHub Personal Access Token (PAT)",
                                placeholder = "ghp_... or github_pat_...",
                                type = "password",
                                required = true,
                                helperText = "Stored strictly on this device per user."
                            ),
                            NexusClarifyField(
                                key = "repoUrl",
                                label = "Target Repository URL or owner/repo (Optional)",
                                placeholder = "https://github.com/owner/repo",
                                type = "text",
                                required = false
                            )
                        )
                    ),
                    followUps = listOf("How do I get a GitHub token?", "Open Nexus CLI & Devices Hub")
                )
            }
            if (slug == null) {
                return NexusLocalIntentMatch(
                    replyText = "## Select Target GitHub Repository\n\nGitHub token detected (`${maskToken(vault.githubToken)}`). Tell me which `owner/repo` or URL to inspect and prepare.",
                    clarify = NexusClarifyRequest(
                        id = "clarify_repo_$nowMs",
                        title = "Target GitHub Repository Required",
                        rationale = "Enter a repository URL or owner/repo slug so I can read its manifests and prepare install/start steps.",
                        resumePromptTemplate = "Inspect and install GitHub repository {{repoUrl}}",
                        fields = listOf(
                            NexusClarifyField(
                                key = "repoUrl",
                                label = "GitHub Repository URL or owner/repo",
                                placeholder = "https://github.com/owner/repo",
                                type = "text",
                                required = true
                            )
                        )
                    ),
                    followUps = listOf("List my GitHub repositories")
                )
            }
            val cloneUrl = "https://github.com/$slug.git"
            val termuxCmd = "git clone $cloneUrl && cd ${slug.substringAfter('/')} && ls -la"
            return NexusLocalIntentMatch(
                replyText = "## GitHub Repository Inspection & Setup Plan: `$slug`\n\nI will inspect `https://github.com/$slug` via GitHub API, read its dependency manifests (`package.json`, `requirements.txt`, `build.gradle.kts`, `Cargo.toml`), prepare clean setup commands (for Desktop CLI or Termux on Android), and auto-diagnose any dependency errors.",
                plan = NexusPlan(
                    id = "plan_repo_$nowMs",
                    title = "Inspect & Prepare GitHub Repo: $slug",
                    summary = "Inspect GitHub manifests online and build exact install/run steps.",
                    repoUrl = "https://github.com/$slug",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "repo_step_1",
                            kind = NexusStepKind.GITHUB_INSPECT,
                            title = "Inspect repository files & dependencies on GitHub",
                            risk = NexusRiskLevel.SAFE,
                            target = slug
                        ),
                        NexusPlanStep(
                            id = "repo_step_2",
                            kind = NexusStepKind.CLI_COMMAND,
                            title = "Prepare Clone & Workspace Command (Termux / Desktop CLI)",
                            risk = NexusRiskLevel.INSTALL,
                            command = termuxCmd,
                            target = slug
                        )
                    )
                ),
                followUps = listOf("Search online docs for $slug")
            )
        }

        // 4. Wi-Fi & Hotspot Controls
        if (Regex("\\b(wifi|wi-fi|hotspot|tether|tethering)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) &&
            Regex("\\b(on|off|enable|disable|toggle|password|pass|change|set|badal|chalu|band|open)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
        ) {
            val isHotspot = Regex("\\b(hotspot|tether|tethering)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
            val isPassChange = Regex("\\b(password|pass|badal|change)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
            val targetMode = if (isHotspot) "HOTSPOT_SETTINGS" else "WIFI_PANEL"
            return NexusLocalIntentMatch(
                replyText = if (isHotspot || isPassChange) {
                    "## Android Hotspot & Wi-Fi Guided Control\n\nAndroid restricts silent background modification of Hotspot state or Wi-Fi passwords for third-party apps. Tap **Approve & Run Plan** to jump straight into your device's **Hotspot & Tethering Settings** panel."
                } else {
                    "## Android Wi-Fi Quick Panel\n\nTap **Approve & Run Plan** below to open Android's native Wi-Fi Quick Toggle panel immediately."
                },
                plan = NexusPlan(
                    id = "plan_wifi_$nowMs",
                    title = if (isHotspot) "Open Android Hotspot & Tethering Settings" else "Open Android Wi-Fi Quick Control Panel",
                    summary = "Launches Android's official Connectivity Panel / Settings cleanly within OS policy.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "wifi_step_1",
                            kind = NexusStepKind.OS_WIFI_HOTSPOT,
                            title = if (isHotspot) "Open Hotspot & Tethering Settings" else "Open Wi-Fi Quick Panel",
                            risk = NexusRiskLevel.SYSTEM,
                            target = targetMode
                        )
                    )
                ),
                followUps = listOf("Scan connected devices on my Wi-Fi")
            )
        }

        // 5. Phone Call Control
        val isErpFalsePhoneQuery = Regex(
            "\\b(call log|call report|call history|phone list|phone directory|ring joint|ring gasket|o-ring|ring type)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(q)
        if (!isErpFalsePhoneQuery && (
                Regex("^\\s*(?:call|dial)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q) ||
                Regex("\\b(?:call|dial|phone)\\s+(?:karo|lagao|please|to|\\+?\\d)", RegexOption.IGNORE_CASE).containsMatchIn(q) ||
                Regex("\\bko\\s+call\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
            )
        ) {
            val candidates = resolvePhoneForCall(q, employees, parties)
            if (candidates.isEmpty()) {
                return NexusLocalIntentMatch(
                    replyText = "## Phone Call Number Needed\n\nI could not find a matching Employee or Party phone number for that query. Enter a number below to open your phone dialer.",
                    clarify = NexusClarifyRequest(
                        id = "clarify_call_$nowMs",
                        title = "Confirm Phone Number to Dial",
                        rationale = "Provide the phone number to open in Android's native dialer.",
                        resumePromptTemplate = "Call {{phoneNumber}}",
                        fields = listOf(
                            NexusClarifyField(
                                key = "phoneNumber",
                                label = "Phone Number",
                                placeholder = "+91 98XXXXXXXX",
                                type = "text",
                                required = true
                            )
                        )
                    ),
                    followUps = listOf("Search party contacts")
                )
            }
            val top = candidates.first()
            return NexusLocalIntentMatch(
                replyText = "## Open Dialer: ${top.name}\n\nMatched **${top.name}** (${top.source}) -> `${top.phone}`. Approve below to open the dialer.",
                plan = NexusPlan(
                    id = "plan_call_$nowMs",
                    title = "Open Phone Dialer for ${top.name}",
                    summary = "Pre-fills ${top.phone} in your system dialer so you can place the call.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "call_step_1",
                            kind = NexusStepKind.OS_CALL,
                            title = "Dial ${top.name} (${top.phone})",
                            risk = NexusRiskLevel.SYSTEM,
                            target = top.phone
                        )
                    )
                ),
                followUps = listOf("Find another contact")
            )
        }

        // 6. Launch External App
        val openAppMatch = Regex("\\b(open|launch|start|kholo)\\s+(whatsapp|youtube|chrome|gmail|termux|settings|calculator)\\b", RegexOption.IGNORE_CASE).find(q)
        if (openAppMatch != null) {
            val appName = openAppMatch.groupValues[2].trim()
            return NexusLocalIntentMatch(
                replyText = "## Launch External App: $appName\n\nApprove below to open **$appName** on this device.",
                plan = NexusPlan(
                    id = "plan_app_$nowMs",
                    title = "Open $appName",
                    summary = "Launches $appName via Android PackageManager / Intent.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "app_step_1",
                            kind = NexusStepKind.OS_OPEN_APP,
                            title = "Launch $appName",
                            risk = NexusRiskLevel.SYSTEM,
                            target = appName
                        )
                    )
                )
            )
        }

        // 7. Live Online Web Search
        if (Regex("\\b(search online|search the web|find online|google|look up online)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)) {
            return NexusLocalIntentMatch(
                replyText = "## Live Online Research Plan\n\nApprove below to search live online sources (GitHub, npm, StackOverflow, DuckDuckGo) for your query.",
                plan = NexusPlan(
                    id = "plan_search_$nowMs",
                    title = "Search Online Knowledge Sources",
                    summary = "Queries public technical & web APIs without leaving GVPL Nexus ERP.",
                    autoHealEnabled = true,
                    steps = listOf(
                        NexusPlanStep(
                            id = "search_step_1",
                            kind = NexusStepKind.ONLINE_SEARCH,
                            title = "Search online for: ${q.take(60)}",
                            risk = NexusRiskLevel.SAFE,
                            target = q
                        )
                    )
                )
            )
        }

        return null
    }
}
