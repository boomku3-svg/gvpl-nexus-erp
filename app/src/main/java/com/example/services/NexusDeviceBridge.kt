package com.example.services

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.AiProviderRepository
import com.example.data.GithubRepoInspection
import com.example.data.GithubRepoSummary
import com.example.data.NexusAgentEngine
import com.example.data.NexusLanDevice
import com.example.data.NexusLanScanResult
import com.example.data.NexusOnlineSearchResult
import com.example.data.NexusSmartTvDevice
import com.example.data.NexusTvDiagnosticReport
import com.example.data.NexusVaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Context.nexusVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gvpl_nexus_agent_vault_v1"
)

data class NexusStepExecutionOutcome(
    val ok: Boolean,
    val log: String,
    val exitCode: Int = if (ok) 0 else 1,
    val lanResult: NexusLanScanResult? = null,
    val tvReport: NexusTvDiagnosticReport? = null,
    val searchResults: List<NexusOnlineSearchResult> = emptyList(),
    val inspection: GithubRepoInspection? = null
)

/**
 * Android Play-compliant bridge for the GVPL Dost Nexus Agent:
 * - Per-user device-local GitHub PAT vault (zero Firestore sync)
 * - Live GitHub API inspection & online research (GitHub, npm, StackOverflow, DuckDuckGo)
 * - Active Wi-Fi / LAN subnet scanner + Router Admin gateway opener
 * - UDP SSDP M-SEARCH Smart TV discovery + YouTube DIAL launch + auto-troubleshooting
 * - Safe native Intents for Phone Dialer, Wi-Fi/Hotspot Settings Panels, & external apps
 */
class NexusDeviceBridge(private val context: Context) {

    private val appContext = context.applicationContext
    private val activeScopeFlow = MutableStateFlow("")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun keyGithubToken(scope: String) =
        stringPreferencesKey(if (scope.isBlank()) "gh_token_default" else "gh_token_u_$scope")

    private fun keyGithubUsername(scope: String) =
        stringPreferencesKey(if (scope.isBlank()) "gh_user_default" else "gh_user_u_$scope")

    private fun keyRouterUrl(scope: String) =
        stringPreferencesKey(if (scope.isBlank()) "router_url_default" else "router_url_u_$scope")

    private fun keyAutoHeal(scope: String) =
        booleanPreferencesKey(if (scope.isBlank()) "auto_heal_default" else "auto_heal_u_$scope")

    val vaultFlow: Flow<NexusVaultState> = combine(
        activeScopeFlow,
        appContext.nexusVaultDataStore.data
    ) { scope, prefs ->
        val rawToken = prefs[keyGithubToken(scope)].orEmpty()
        NexusVaultState(
            githubToken = com.example.data.SecureSecretCipher.decryptSecret(appContext, rawToken),
            githubUsername = prefs[keyGithubUsername(scope)].orEmpty(),
            routerAdminUrl = prefs[keyRouterUrl(scope)].orEmpty(),
            autoHealOnError = prefs[keyAutoHeal(scope)] ?: true
        )
    }

    fun setActiveUserScope(uid: String?, email: String?) {
        activeScopeFlow.value = AiProviderRepository.normalizeUserScopeKey(uid, email)
    }

    suspend fun saveVaultSettings(
        githubToken: String? = null,
        githubUsername: String? = null,
        routerAdminUrl: String? = null,
        autoHealOnError: Boolean? = null
    ) {
        val scope = activeScopeFlow.value
        appContext.nexusVaultDataStore.edit { prefs ->
            githubToken?.let {
                prefs[keyGithubToken(scope)] = com.example.data.SecureSecretCipher.encryptSecret(appContext, it.trim())
            }
            githubUsername?.let { prefs[keyGithubUsername(scope)] = it.trim() }
            routerAdminUrl?.let { prefs[keyRouterUrl(scope)] = it.trim() }
            autoHealOnError?.let { prefs[keyAutoHeal(scope)] = it }
        }
    }

    suspend fun clearGithubToken() {
        val scope = activeScopeFlow.value
        appContext.nexusVaultDataStore.edit { prefs ->
            prefs.remove(keyGithubToken(scope))
            prefs.remove(keyGithubUsername(scope))
        }
    }

    fun workspaceDir(): File = File(appContext.filesDir, "gvpl-nexus-workspace").apply { mkdirs() }

    fun writeWorkspaceFile(relativePath: String, content: String): Result<File> = runCatching {
        val root = workspaceDir().canonicalFile
        val cleanRel = relativePath.trimStart('/').ifBlank { "script_${System.currentTimeMillis()}.sh" }
        val target = File(root, cleanRel).canonicalFile
        require(target.path.startsWith(root.path)) { "Path escapes sandboxed workspace." }
        target.parentFile?.mkdirs()
        target.writeText(content)
        target
    }

    fun readWorkspaceFile(relativePath: String): Result<String> = runCatching {
        val root = workspaceDir().canonicalFile
        val cleanRel = relativePath.trimStart('/')
        val target = File(root, cleanRel).canonicalFile
        require(target.path.startsWith(root.path)) { "Path escapes sandboxed workspace." }
        target.readText().take(20_000)
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    // --- GITHUB API ---

    suspend fun verifyGithubToken(token: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = token.trim()
            val req = Request.Builder()
                .url("https://api.github.com/user")
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                .addHeader("Authorization", "Bearer $clean")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val msg = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
                    error(msg.ifBlank { "GitHub returned HTTP ${res.code}" })
                }
                val json = JSONObject(body)
                val login = json.optString("login")
                val name = json.optString("name").ifBlank { login }
                if (login.isBlank()) error("Invalid GitHub user response.")
                login to name
            }
        }
    }

    suspend fun listGithubRepos(token: String): Result<List<GithubRepoSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = token.trim()
            if (clean.isBlank()) error("Connect your GitHub Personal Access Token first.")
            val req = Request.Builder()
                .url("https://api.github.com/user/repos?sort=updated&per_page=20")
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                .addHeader("Authorization", "Bearer $clean")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) error("GitHub repo list failed (${res.code}).")
                val arr = JSONArray(body)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    GithubRepoSummary(
                        fullName = o.optString("full_name"),
                        htmlUrl = o.optString("html_url"),
                        cloneUrl = o.optString("clone_url"),
                        defaultBranch = o.optString("default_branch").ifBlank { "main" },
                        isPrivate = o.optBoolean("private", false),
                        description = o.optString("description"),
                        language = o.optString("language"),
                        updatedAt = o.optString("updated_at")
                    )
                }
            }
        }
    }

    suspend fun inspectGithubRepoForSetup(repoInput: String, token: String): GithubRepoInspection = withContext(Dispatchers.IO) {
        val slug = NexusAgentEngine.parseGithubRepoSlug(repoInput)
            ?: return@withContext GithubRepoInspection(ok = false, error = "Invalid GitHub URL or owner/repo slug.")
        try {
            val metaReq = Request.Builder()
                .url("https://api.github.com/repos/$slug")
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                .apply { if (token.isNotBlank()) addHeader("Authorization", "Bearer ${token.trim()}") }
                .get()
                .build()
            val (cloneUrl, defaultBranch, desc) = httpClient.newCall(metaReq).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val msg = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
                    return@withContext GithubRepoInspection(
                        ok = false,
                        slug = slug,
                        error = msg.ifBlank { "GitHub returned HTTP ${res.code} for $slug" }
                    )
                }
                val o = JSONObject(body)
                Triple(
                    o.optString("clone_url").ifBlank { "https://github.com/$slug.git" },
                    o.optString("default_branch").ifBlank { "main" },
                    o.optString("description")
                )
            }

            val candidates = listOf("package.json", "requirements.txt", "pyproject.toml", "build.gradle.kts", "Cargo.toml", "pnpm-lock.yaml", "yarn.lock")
            val manifests = mutableMapOf<String, String>()
            coroutineScope {
                candidates.map { filename ->
                    async {
                        runCatching {
                            val fReq = Request.Builder()
                                .url("https://api.github.com/repos/$slug/contents/$filename")
                                .addHeader("Accept", "application/vnd.github+json")
                                .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                                .apply { if (token.isNotBlank()) addHeader("Authorization", "Bearer ${token.trim()}") }
                                .get()
                                .build()
                            httpClient.newCall(fReq).execute().use { fRes ->
                                if (fRes.isSuccessful) {
                                    val j = JSONObject(fRes.body?.string().orEmpty())
                                    val contentB64 = j.optString("content").replace("\n", "")
                                    if (contentB64.isNotBlank()) {
                                        val decoded = String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
                                        synchronized(manifests) { manifests[filename] = decoded }
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            GithubRepoInspection(
                ok = true,
                slug = slug,
                cloneUrl = cloneUrl,
                defaultBranch = defaultBranch,
                description = desc,
                recipe = NexusAgentEngine.analyzeRepoManifests(manifests)
            )
        } catch (e: Exception) {
            GithubRepoInspection(ok = false, slug = slug, error = e.message ?: "Failed to inspect GitHub repo")
        }
    }

    // --- ONLINE RESEARCH ---

    suspend fun runOnlineResearch(query: String, githubToken: String = ""): List<NexusOnlineSearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val results = mutableListOf<NexusOnlineSearchResult>()

        coroutineScope {
            val ghJob = async {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.github.com/search/repositories?q=$encoded&per_page=3")
                        .addHeader("Accept", "application/vnd.github+json")
                        .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                        .apply { if (githubToken.isNotBlank()) addHeader("Authorization", "Bearer ${githubToken.trim()}") }
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val items = JSONObject(res.body?.string().orEmpty()).optJSONArray("items") ?: JSONArray()
                            (0 until items.length()).mapNotNull { i ->
                                val o = items.optJSONObject(i) ?: return@mapNotNull null
                                NexusOnlineSearchResult(
                                    source = "GitHub",
                                    title = o.optString("full_name"),
                                    url = o.optString("html_url"),
                                    snippet = o.optString("description").ifBlank { "Stars: ${o.optInt("stargazers_count")}" }
                                )
                            }
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
            }
            val npmJob = async {
                runCatching {
                    val req = Request.Builder()
                        .url("https://registry.npmjs.org/-/v1/search?text=$encoded&size=3")
                        .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val objs = JSONObject(res.body?.string().orEmpty()).optJSONArray("objects") ?: JSONArray()
                            (0 until objs.length()).mapNotNull { i ->
                                val p = objs.optJSONObject(i)?.optJSONObject("package") ?: return@mapNotNull null
                                val name = p.optString("name")
                                NexusOnlineSearchResult(
                                    source = "npm",
                                    title = "$name@${p.optString("version")}",
                                    url = p.optJSONObject("links")?.optString("npm").orEmpty().ifBlank { "https://www.npmjs.com/package/$name" },
                                    snippet = p.optString("description").ifBlank { "npm package" }
                                )
                            }
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
            }
            val soJob = async {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.stackexchange.com/2.3/search/advanced?order=desc&sort=relevance&q=$encoded&site=stackoverflow&pagesize=3")
                        .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val items = JSONObject(res.body?.string().orEmpty()).optJSONArray("items") ?: JSONArray()
                            (0 until items.length()).mapNotNull { i ->
                                val o = items.optJSONObject(i) ?: return@mapNotNull null
                                NexusOnlineSearchResult(
                                    source = "StackOverflow",
                                    title = o.optString("title"),
                                    url = o.optString("link"),
                                    snippet = "Answers: ${o.optInt("answer_count")} | Score: ${o.optInt("score")}"
                                )
                            }
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
            }
            val ddgJob = async {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                        .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val d = JSONObject(res.body?.string().orEmpty())
                            val list = mutableListOf<NexusOnlineSearchResult>()
                            val abs = d.optString("AbstractText").trim()
                            if (abs.isNotBlank()) {
                                list += NexusOnlineSearchResult(
                                    source = "DuckDuckGo",
                                    title = d.optString("Heading").ifBlank { clean },
                                    url = d.optString("AbstractURL").ifBlank { "https://duckduckgo.com/?q=$encoded" },
                                    snippet = abs.take(240)
                                )
                            }
                            list
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
            }

            results += ddgJob.await()
            results += ghJob.await()
            results += npmJob.await()
            results += soJob.await()
        }
        results.take(10)
    }

    // --- NETWORK / LAN SCANNING ---

    private data class ActiveWifiNetworkInfo(
        val wifiConnected: Boolean,
        val localIp: String,
        val subnetPrefix: String,
        val gatewayIp: String
    )

    private fun readActiveNetworkInfo(): ActiveWifiNetworkInfo {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val isWifiOrLan = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true

        val lp: LinkProperties? = if (activeNetwork != null) cm.getLinkProperties(activeNetwork) else null
        val ipv4 = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }?.address?.hostAddress.orEmpty()
        val routeGateway = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress.orEmpty()

        if (ipv4.isNotBlank()) {
            val parts = ipv4.split(".")
            val prefix = if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else ""
            val gw = routeGateway.ifBlank { if (prefix.isNotBlank()) "$prefix.1" else "" }
            return ActiveWifiNetworkInfo(isWifiOrLan, ipv4, prefix, gw)
        }

        // Fallback via WifiManager dhcpInfo
        @Suppress("DEPRECATION")
        val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val dhcp = wm?.dhcpInfo
        val intIp = dhcp?.ipAddress ?: 0
        if (intIp != 0) {
            val ip = String.format(
                Locale.US,
                "%d.%d.%d.%d",
                intIp and 0xff,
                intIp shr 8 and 0xff,
                intIp shr 16 and 0xff,
                intIp shr 24 and 0xff
            )
            val gwInt = dhcp?.gateway ?: 0
            val gw = if (gwInt != 0) {
                String.format(
                    Locale.US,
                    "%d.%d.%d.%d",
                    gwInt and 0xff,
                    gwInt shr 8 and 0xff,
                    gwInt shr 16 and 0xff,
                    gwInt shr 24 and 0xff
                )
            } else "${ip.substringBeforeLast('.')}.1"
            return ActiveWifiNetworkInfo(true, ip, ip.substringBeforeLast('.'), gw)
        }
        return ActiveWifiNetworkInfo(false, "", "", "")
    }

    private fun readArpTableBestEffort(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val arpFile = File("/proc/net/arp")
            if (arpFile.exists() && arpFile.canRead()) {
                arpFile.readLines().drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size >= 4) {
                        val ip = cols[0]
                        val mac = cols[3].lowercase()
                        if (mac != "00:00:00:00:00:00" && ":" in mac) {
                            map[ip] = mac
                        }
                    }
                }
            }
        }
        return map
    }

    private fun probeTcpPort(ip: String, port: Int, timeoutMs: Int = 280): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    suspend fun scanLocalNetwork(): NexusLanScanResult = withContext(Dispatchers.IO) {
        val info = readActiveNetworkInfo()
        val nowStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        if (info.subnetPrefix.isBlank()) {
            return@withContext NexusLanScanResult(
                ok = false,
                error = "No active Wi-Fi or local Ethernet IPv4 subnet detected. Connect to Wi-Fi and try again."
            )
        }

        val arpBefore = readArpTableBestEffort()
        val probePorts = listOf(8008, 8009, 8080, 5555, 80, 443, 22)
        val sem = Semaphore(36)
        val discovered = mutableListOf<NexusLanDevice>()

        coroutineScope {
            val jobs = (1..254).map { host ->
                val ip = "${info.subnetPrefix}.$host"
                async {
                    sem.withPermit {
                        if (ip == info.localIp) {
                            return@withPermit NexusLanDevice(
                                ip = ip,
                                mac = arpBefore[ip].orEmpty(),
                                vendorHint = "This Android Device",
                                role = "THIS_DEVICE",
                                isReachable = true
                            )
                        }
                        val openPorts = mutableListOf<Int>()
                        for (port in listOf(8008, 8009, 5555, 80, 8080)) {
                            if (probeTcpPort(ip, port, 160)) {
                                openPorts += port
                            }
                        }
                        val reachable = openPorts.isNotEmpty() ||
                            ip == info.gatewayIp ||
                            arpBefore.containsKey(ip) ||
                            runCatching { InetAddress.getByName(ip).isReachable(140) }.getOrDefault(false)
                        if (!reachable) return@withPermit null

                        if (openPorts.isEmpty()) {
                            probePorts.filterNot { it in listOf(8008, 8009, 5555, 80, 8080) }.forEach { port ->
                                if (probeTcpPort(ip, port, 160)) openPorts += port
                            }
                        }
                        val mac = arpBefore[ip].orEmpty()
                        val supportsDial = 8008 in openPorts || 8080 in openPorts
                        val supportsAdb = 5555 in openPorts
                        val role = when {
                            ip == info.gatewayIp -> "ROUTER"
                            supportsDial || supportsAdb -> "SMART_TV"
                            else -> "DEVICE"
                        }
                        val vendor = when {
                            role == "ROUTER" -> "Router / Default Gateway"
                            mac.isNotBlank() -> NexusAgentEngine.lookupOuiVendor(mac)
                            supportsDial -> "Smart TV / Cast Display"
                            else -> "Active LAN Host"
                        }
                        NexusLanDevice(
                            ip = ip,
                            mac = mac,
                            vendorHint = vendor,
                            role = role,
                            openPorts = openPorts.sorted(),
                            isReachable = true,
                            supportsDial = supportsDial,
                            supportsAdb = supportsAdb
                        )
                    }
                }
            }
            discovered += jobs.awaitAll().filterNotNull()
        }

        val sorted = discovered.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 999 }
        val note = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && arpBefore.isEmpty()) {
            "Android 10+ hides raw ARP MAC addresses from non-system apps; showing reachable hosts & open Cast/ADB/HTTP ports. Use Router Admin for MAC blocking."
        } else {
            ""
        }
        NexusLanScanResult(
            ok = true,
            localIp = info.localIp,
            subnet = "${info.subnetPrefix}.0/24",
            gatewayIp = info.gatewayIp,
            routerAdminUrl = if (info.gatewayIp.isNotBlank()) "http://${info.gatewayIp}" else "",
            devices = sorted,
            scannedAt = nowStr,
            note = note
        )
    }

    // --- SMART TV DISCOVERY & YOUTUBE DIAL ---

    private fun inspectDialLocation(locationUrl: String, fallbackIp: String): NexusSmartTvDevice? = runCatching {
        val req = Request.Builder()
            .url(locationUrl)
            .addHeader("User-Agent", "GVPL-Nexus-ERP-Android")
            .get()
            .build()
        httpClient.newCall(req).execute().use { res ->
            val appUrlHeader = res.header("Application-URL").orEmpty().trim()
            val xml = res.body?.string().orEmpty()
            val friendlyName = NexusAgentEngine.parseXmlTag(xml, "friendlyName")
                .ifBlank { "Smart TV ($fallbackIp)" }
            val manufacturer = NexusAgentEngine.parseXmlTag(xml, "manufacturer")
            val modelName = NexusAgentEngine.parseXmlTag(xml, "modelName")
            val ip = runCatching { Uri.parse(locationUrl).host.orEmpty() }.getOrDefault("").ifBlank { fallbackIp }
            val baseAppUrl = appUrlHeader.ifBlank {
                if (ip.isNotBlank()) "http://$ip:8008/apps" else ""
            }.trimEnd('/')
            var ytStatus = "UNKNOWN"
            if (baseAppUrl.isNotBlank()) {
                runCatching {
                    val ytReq = Request.Builder().url("$baseAppUrl/YouTube").get().build()
                    httpClient.newCall(ytReq).execute().use { ytRes ->
                        val ytXml = ytRes.body?.string().orEmpty()
                        ytStatus = NexusAgentEngine.parseXmlTag(ytXml, "state")
                            .ifBlank { if (ytRes.isSuccessful) "INSTALLED" else "HTTP_${ytRes.code}" }
                    }
                }
            }
            NexusSmartTvDevice(
                ip = ip,
                friendlyName = friendlyName,
                manufacturer = manufacturer,
                modelName = modelName,
                applicationUrl = baseAppUrl,
                youtubeStatus = ytStatus,
                supportsDial = baseAppUrl.isNotBlank(),
                supportsAdb = probeTcpPort(ip, 5555, 220)
            )
        }
    }.getOrNull()

    suspend fun discoverSmartTvs(): NexusTvDiagnosticReport = withContext(Dispatchers.IO) {
        val net = readActiveNetworkInfo()
        if (!net.wifiConnected || net.subnetPrefix.isBlank()) {
            return@withContext NexusTvDiagnosticReport(
                ok = false,
                wifiConnected = false,
                localIp = net.localIp,
                subnet = if (net.subnetPrefix.isNotBlank()) "${net.subnetPrefix}.0/24" else "",
                gatewayIp = net.gatewayIp,
                probableCauses = listOf("This Android device is currently not connected to a local Wi-Fi network (or is on mobile data / VPN)."),
                troubleshootingSteps = listOf(
                    "Turn ON Wi-Fi and connect to the exact same Wi-Fi router / SSID as your Smart TV.",
                    "Disable mobile data / VPN temporarily if LAN discovery is blocked.",
                    "Verify your Smart TV is powered on and connected under TV Settings -> Network."
                ),
                error = "Wi-Fi not connected."
            )
        }

        val locations = linkedSetOf<String>()
        var ssdpPackets = 0

        val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wm?.createMulticastLock("gvpl_nexus_ssdp")?.apply { setReferenceCounted(false) }
        try {
            runCatching { lock?.acquire() }
            DatagramSocket().use { socket ->
                socket.soTimeout = 450
                val group = InetAddress.getByName("239.255.255.250")
                val queries = listOf(
                    "urn:dial-multiscreen-org:service:dial:1",
                    "ssdp:all"
                )
                for (st in queries) {
                    val payload = ("M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 2\r\n" +
                        "ST: $st\r\n\r\n").toByteArray(Charsets.UTF_8)
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, group, 1900))
                    }
                }
                val deadline = System.currentTimeMillis() + 2200L
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val got = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                    if (!got) continue
                    ssdpPackets++
                    val txt = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val locMatch = Regex("^LOCATION:\\s*(.+)$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(txt)
                    val loc = locMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    if (loc.startsWith("http", ignoreCase = true)) {
                        locations += loc
                    }
                }
            }
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }

        val tvs = mutableMapOf<String, NexusSmartTvDevice>()
        locations.forEach { loc ->
            val ip = runCatching { Uri.parse(loc).host.orEmpty() }.getOrDefault("")
            val tv = inspectDialLocation(loc, ip)
            if (tv != null && tv.ip.isNotBlank()) {
                tvs[tv.ip] = tv
            }
        }

        // Also scan active subnet fast for Cast / DIAL ports (8008/8009/8080/5555) in case router drops multicast SSDP
        if (tvs.isEmpty() && net.subnetPrefix.isNotBlank()) {
            val lan = scanLocalNetwork()
            lan.devices.filter { it.supportsDial || it.supportsAdb || it.role == "SMART_TV" }.forEach { dev ->
                val eurekaTv = runCatching {
                    val req = Request.Builder().url("http://${dev.ip}:8008/setup/eureka_info").get().build()
                    httpClient.newCall(req).execute().use { r ->
                        if (r.isSuccessful) {
                            val j = JSONObject(r.body?.string().orEmpty())
                            NexusSmartTvDevice(
                                ip = dev.ip,
                                friendlyName = j.optString("name").ifBlank { "Smart TV (${dev.ip})" },
                                manufacturer = "Chromecast / Android TV",
                                modelName = j.optString("model_name"),
                                applicationUrl = "http://${dev.ip}:8008/apps",
                                youtubeStatus = "DIAL_READY",
                                supportsDial = true,
                                supportsAdb = dev.supportsAdb
                            )
                        } else null
                    }
                }.getOrNull()
                tvs[dev.ip] = eurekaTv ?: NexusSmartTvDevice(
                    ip = dev.ip,
                    friendlyName = "${dev.vendorHint} (${dev.ip})",
                    applicationUrl = if (8008 in dev.openPorts) "http://${dev.ip}:8008/apps" else "",
                    youtubeStatus = if (dev.supportsDial) "DIAL_PORT_OPEN" else "ADB_PORT_OPEN",
                    supportsDial = dev.supportsDial,
                    supportsAdb = dev.supportsAdb
                )
            }
        }

        val found = tvs.values.toList()
        if (found.isNotEmpty()) {
            NexusTvDiagnosticReport(
                ok = true,
                wifiConnected = true,
                localIp = net.localIp,
                subnet = "${net.subnetPrefix}.0/24",
                gatewayIp = net.gatewayIp,
                ssdpPacketCount = ssdpPackets,
                tvs = found
            )
        } else {
            NexusTvDiagnosticReport(
                ok = false,
                wifiConnected = true,
                localIp = net.localIp,
                subnet = "${net.subnetPrefix}.0/24",
                gatewayIp = net.gatewayIp,
                ssdpPacketCount = ssdpPackets,
                tvs = emptyList(),
                probableCauses = listOf(
                    "TV and phone may be on separate Wi-Fi SSIDs/bands (e.g., Guest Wi-Fi vs Main 5GHz) or AP/Client Isolation is enabled on the router.",
                    "TV standby mode or disabled Chromecast/DIAL built-in service.",
                    "Router firewall dropping UDP multicast 239.255.255.250:1900 ($ssdpPackets SSDP packets received)."
                ),
                troubleshootingSteps = listOf(
                    "Confirm your TV Wi-Fi IP starts with ${net.subnetPrefix}.x (same subnet as ${net.localIp}).",
                    "Disable Router 'AP Isolation' / 'Client Isolation' so local devices can talk to each other.",
                    "On Android/Google TV: open Settings -> System -> Cast -> Let others control your cast media -> Always.",
                    "If using YouTube Mobile Cast: link via YouTube TV Settings -> Link with TV code as fallback."
                ),
                error = "No Smart TV responded to SSDP or DIAL probes on ${net.subnetPrefix}.0/24."
            )
        }
    }

    suspend fun launchYoutubeOnTv(
        targetIp: String = "",
        applicationUrl: String = "",
        videoQuery: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val report = discoverSmartTvs()
        val tv = when {
            targetIp.isNotBlank() -> report.tvs.firstOrNull { it.ip == targetIp } ?: NexusSmartTvDevice(
                ip = targetIp,
                friendlyName = "Smart TV ($targetIp)",
                applicationUrl = applicationUrl.ifBlank { "http://$targetIp:8008/apps" },
                supportsDial = true
            )
            else -> report.tvs.firstOrNull()
        } ?: return@withContext (false to (report.error.ifBlank { "No Smart TV discovered on ${report.subnet}." }))

        val dialBase = (applicationUrl.ifBlank { tv.applicationUrl }.ifBlank { "http://${tv.ip}:8008/apps" }).trimEnd('/')
        val endpoints = linkedSetOf(
            "$dialBase/YouTube",
            "http://${tv.ip}:8008/apps/YouTube",
            "http://${tv.ip}:8080/ws/app/YouTube"
        )
        val bodies = buildList {
            if (videoQuery.isNotBlank()) add("q=${URLEncoder.encode(videoQuery, "UTF-8")}")
            add("")
        }
        val mediaType = "text/plain; charset=utf-8".toMediaType()
        var okDial = false
        for (ep in endpoints) {
            for (bodyPayload in bodies) {
                val success = runCatching {
                    val req = Request.Builder()
                        .url(ep)
                        .post(bodyPayload.toRequestBody(mediaType))
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        res.isSuccessful || res.code in listOf(200, 201, 204)
                    }
                }.getOrDefault(false)
                if (success) {
                    okDial = true
                    break
                }
            }
            if (okDial) break
        }

        if (okDial) {
            true to "YouTube launch signal sent via DIAL to ${tv.friendlyName} (${tv.ip})."
        } else {
            false to "DIAL endpoint $dialBase/YouTube rejected/ignored launch (some TVs require Cast authentication or YouTube TV Link Code)."
        }
    }

    // --- SAFE OS INTENTS ---

    fun openDialer(phone: String): Result<String> = runCatching {
        val clean = phone.replace(Regex("[^+\\d]"), "")
        require(clean.length >= 3) { "Invalid phone number." }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        "Opened system phone dialer pre-filled with $clean."
    }

    fun openExternalUrl(url: String): Result<String> = runCatching {
        val safeUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        "Opened $safeUrl in browser."
    }

    fun openWifiOrHotspotSettings(target: String): Result<String> = runCatching {
        val isHotspot = target.contains("HOTSPOT", ignoreCase = true) || target.contains("TETHER", ignoreCase = true)
        val candidates = if (isHotspot) {
            listOf(
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
        } else {
            buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_WIFI))
                }
                add(Intent(Settings.ACTION_WIFI_SETTINGS))
                add(Intent(Settings.ACTION_SETTINGS))
            }
        }
        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching { appContext.startActivity(candidate) }.isSuccess
            if (launched) {
                return@runCatching if (isHotspot) "Opened Wireless & Hotspot/Tethering settings." else "Opened Android Wi-Fi settings panel."
            }
        }
        error("No Android connectivity settings screen is available on this device.")
    }

    fun launchAppByName(appName: String): Result<String> = runCatching {
        val normalized = appName.trim().lowercase()
        if (normalized == "settings") {
            val sIntent = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            appContext.startActivity(sIntent)
            return@runCatching "Opened Android Settings."
        }
        if (normalized == "calculator" || normalized == "calc") {
            val calcIntents = listOfNotNull(
                runCatching {
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
                        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                }.getOrNull(),
                appContext.packageManager.getLaunchIntentForPackage("com.google.android.calculator")
                    ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                appContext.packageManager.getLaunchIntentForPackage("com.android.calculator2")
                    ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
            for (ci in calcIntents) {
                if (runCatching { appContext.startActivity(ci) }.isSuccess) {
                    return@runCatching "Launched Calculator."
                }
            }
        }
        val pkg = when (normalized) {
            "whatsapp" -> "com.whatsapp"
            "youtube", "yt" -> "com.google.android.youtube"
            "chrome", "browser" -> "com.android.chrome"
            "termux", "terminal" -> "com.termux"
            "gmail", "mail" -> "com.google.android.gm"
            "calculator", "calc" -> "com.google.android.calculator"
            else -> ""
        }
        if (pkg.isNotBlank()) {
            val launch = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(launch)
                return@runCatching "Launched $appName ($pkg)."
            }
        }
        val fallbackWebUrl = when (normalized) {
            "whatsapp" -> "https://web.whatsapp.com"
            "youtube", "yt" -> "https://www.youtube.com"
            "gmail", "mail" -> "https://mail.google.com"
            "github" -> "https://github.com"
            else -> ""
        }
        // Fallback Play Store or web URL if not installed
        if (pkg.isNotBlank()) {
            val storeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { appContext.startActivity(storeIntent) }.isSuccess) {
                return@runCatching "$appName is not installed locally; opened Google Play listing."
            }
        }
        if (fallbackWebUrl.isNotBlank()) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackWebUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(webIntent)
            return@runCatching "$appName is not installed locally; opened $fallbackWebUrl."
        }
        error("App '$appName' is not mapped for direct launch.")
    }

    companion object {
        private val bridgeReplayGuard = com.example.data.BridgeReplayGuard()

        fun signBridgeEnvelope(
            payloadJson: String,
            sharedSecret: String
        ): com.example.data.SignedBridgeEnvelope =
            com.example.data.EnterpriseSecurityGuards.signBridgeEnvelope(payloadJson, sharedSecret)

        fun verifyBridgeEnvelope(
            envelope: com.example.data.SignedBridgeEnvelope,
            sharedSecret: String
        ): com.example.data.BridgeReplayResult =
            bridgeReplayGuard.verifyEnvelope(envelope, sharedSecret)
    }
}
