package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CustomFirebaseConfig(
    val apiKey: String = "",
    val projectId: String = "",
    val appId: String = "",
    val databaseId: String = "(default)",
    val storageBucket: String = ""
) {
    fun isComplete(): Boolean =
        apiKey.trim().isNotBlank() && projectId.trim().isNotBlank() && appId.trim().isNotBlank()

    fun normalizedDatabaseId(): String = databaseId.trim().ifBlank { "(default)" }
}

data class CollectionUsageStat(
    val collection: String,
    val label: String,
    val docCount: Int,
    val estimatedBytes: Long
)

data class StorageUsageReport(
    val totalDocs: Int = 0,
    val estimatedBytes: Long = 0L,
    val sparkQuotaBytes: Long = 1024L * 1024L * 1024L, // 1 GiB Spark free tier
    val stats: List<CollectionUsageStat> = emptyList(),
    val measuredAt: String = "",
    val failedCollections: Map<String, String> = emptyMap()
) {
    val estimatedMb: Double get() = estimatedBytes / (1024.0 * 1024.0)
    val usagePercent: Float get() = ((estimatedBytes.toDouble() / sparkQuotaBytes.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
    val hasPartialFailures: Boolean get() = failedCollections.isNotEmpty()
}

data class StorageTransferProgress(
    val running: Boolean = false,
    val phase: String = "",
    val currentCollection: String = "",
    val collectionIndex: Int = 0,
    val totalCollections: Int = 36,
    val copiedDocs: Int = 0,
    val lastSummary: String = "",
    val errorMessage: String? = null,
    val failedCollections: Map<String, String> = emptyMap()
)

object CloudStorageManager {
    const val PRIMARY_PROJECT_ID = "gen-lang-client-0238064153"
    private const val SECONDARY_APP_NAME = "gvpl-custom-storage"
    private val APPEND_ONLY_COLLECTIONS: Set<String> = setOf("audit_logs", "team_messages")
    private val OPTIONAL_BACKUP_COLLECTIONS: Set<String> = setOf("system_counters", "erp_rollups")
    private val OPTIONAL_BACKUP_COLLECTION_PAIRS: List<Pair<String, String>> = listOf(
        "system_counters" to "System Counters",
        "erp_rollups" to "ERP Rollups"
    )
    private val secondaryLifecycleMutex = Mutex()

    @Volatile
    private var cachedSecondaryConfigKey: String = ""

    @Volatile
    private var cachedSecondaryDb: FirebaseFirestore? = null

    val WORKSPACE_COLLECTIONS: List<Pair<String, String>> = listOf(
        "company_info" to "Company Info",
        "config_masters" to "Config Masters",
        "employees" to "Employees",
        "members" to "Cloud Members",
        "parties" to "Accounts & Parties",
        "items" to "Item Master",
        "purchase_orders" to "Purchase Docs",
        "store_transactions" to "Store Ledger",
        "prcs" to "Production PRCs",
        "process_logs" to "Stage Process Logs",
        "outsource_challans" to "Outsource Challans",
        "qc_records" to "QC & NDT Reports",
        "sales_docs" to "Sales Docs",
        "dispatches" to "Packing & Dispatch",
        "shift_attendance" to "Shift Attendance",
        "machine_downtime" to "Machine Downtime",
        "audit_logs" to "Audit Logs",
        "team_messages" to "Team Messages",
        "finance_vouchers" to "Finance Vouchers",
        "valve_serials" to "Valve Serials",
        "bom_definitions" to "BOM Definitions",
        "capa_records" to "CAPA Records",
        "vendor_rates" to "Vendor Rates",
        "factory_expenses" to "Factory Expenses",
        "payroll_records" to "Payroll Records",
        "gate_and_audit_records" to "Gate & Stock Audits",
        "tooling_assets" to "Tooling & Dies",
        "qa_compliance_records" to "QA Compliance",
        "crm_and_service_records" to "CRM & Warranty",
        "banking_compliance_records" to "Banking & TDS",
        "ibr_mtcs" to "IBR MTC Vault",
        "ibr_logs" to "IBR Usage Logs",
        "ibr_moves" to "IBR Custody Moves",
        "ibr_orders" to "IBR Manual Orders",
        "ai_learning_memory" to "AI Learning Memory",
        "ai_config" to "AI & Workspace Config"
    )

    fun buildFirebaseConsoleUrls(projectId: String): Map<String, String> {
        val safeId = projectId.trim().replace(Regex("[^a-zA-Z0-9\\-]"), "").ifBlank { PRIMARY_PROJECT_ID }
        return mapOf(
            "BILLING" to "https://console.firebase.google.com/project/$safeId/usage/details",
            "FIRESTORE" to "https://console.firebase.google.com/project/$safeId/firestore",
            "STORAGE" to "https://console.firebase.google.com/project/$safeId/storage",
            "GCP_BILLING" to "https://console.cloud.google.com/billing?project=$safeId",
            "AI_STUDIO" to "https://aistudio.google.com/app/apikey"
        )
    }

    /**
     * Validates that the target URL uses HTTPS before launching external browser.
     */
    fun openSafeHttpsUrl(context: Context, url: String): Result<Unit> {
        return try {
            val uri = Uri.parse(url.trim())
            require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
                "Only verified HTTPS billing and console links are permitted."
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isTransientStorageError(t: Throwable): Boolean {
        if (t is FirebaseFirestoreException) {
            return when (t.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
                FirebaseFirestoreException.Code.INTERNAL,
                FirebaseFirestoreException.Code.UNKNOWN -> true
                else -> false
            }
        }
        val msg = (t.message ?: "").lowercase(Locale.US)
        if ("permission_denied" in msg || "permission denied" in msg ||
            "unauthenticated" in msg || "invalid_argument" in msg
        ) {
            return false
        }
        return "timeout" in msg || "unavailable" in msg || "network" in msg || "reset" in msg
    }

    fun formatStorageError(t: Throwable): String {
        if (t is FirebaseFirestoreException) {
            return when (t.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "PERMISSION_DENIED (Firestore rules/auth denied access)"
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "UNAUTHENTICATED (sign-in required on target project)"
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "NOT_FOUND (check database ID or project)"
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    "RESOURCE_EXHAUSTED (Spark/Blaze quota exceeded)"
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "NETWORK_UNAVAILABLE (${t.localizedMessage ?: t.code.name})"
                else -> "${t.code.name}: ${t.localizedMessage ?: "Firestore error"}"
            }
        }
        return t.localizedMessage ?: t.message ?: t::class.java.simpleName
    }

    fun summarizeFailures(failed: Map<String, String>): String {
        if (failed.isEmpty()) return ""
        val preview = failed.entries.take(4).joinToString("; ") { "${it.key}: ${it.value}" }
        val suffix = if (failed.size > 4) " (+${failed.size - 4} more)" else ""
        return "Failed collections (${failed.size}): $preview$suffix"
    }

    internal suspend fun <T> retryWithBackoff(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 250L,
        block: suspend () -> T
    ): T {
        var attempt = 0
        var delayMs = initialDelayMs
        var lastError: Throwable? = null
        while (attempt < maxAttempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
                attempt += 1
                if (attempt >= maxAttempts || !isTransientStorageError(t)) {
                    throw t
                }
                delay(delayMs)
                delayMs = (delayMs * 2L).coerceAtMost(2_000L)
            }
        }
        throw lastError ?: IllegalStateException("Storage operation failed")
    }

    /**
     * Parses a collection node from backup JSON supporting BOTH canonical docId-keyed JSONObject
     * (`{ "docId": { ... } }`) and legacy JSONArray (`[ { "_id": "docId", ... } ]`).
     */
    fun extractRestoreEntries(colName: String, colRaw: Any?): List<Pair<String, Map<String, Any?>>> {
        val entries = mutableListOf<Pair<String, Map<String, Any?>>>()
        when (colRaw) {
            is JSONObject -> {
                val docIds = colRaw.keys()
                while (docIds.hasNext()) {
                    val id = docIds.next().trim()
                    if (id.isEmpty()) continue
                    val docObj = colRaw.optJSONObject(id) ?: continue
                    val map = jsonObjectToFirestoreMap(docObj).toMutableMap()
                    map.remove("_id")
                    entries.add(id to map)
                }
            }
            is JSONArray -> {
                for (i in 0 until colRaw.length()) {
                    val docObj = colRaw.optJSONObject(i) ?: continue
                    val explicitId = docObj.optString("_id").trim()
                        .ifBlank { docObj.optString("id").trim() }
                    val docId = explicitId.ifBlank { "${colName}_rst_${i + 1}" }
                    val map = jsonObjectToFirestoreMap(docObj).toMutableMap()
                    map.remove("_id")
                    entries.add(docId to map)
                }
            }
        }
        return entries
    }

    private fun buildSecondaryConfigKey(cfg: CustomFirebaseConfig): String = listOf(
        cfg.apiKey.trim(),
        cfg.projectId.trim(),
        cfg.appId.trim(),
        cfg.storageBucket.trim(),
        cfg.normalizedDatabaseId()
    ).joinToString("|")

    /**
     * Suspend-safe lifecycle manager that awaits Firestore `terminate()` on an IO thread before
     * calling `FirebaseApp.delete()`, preventing in-flight gRPC/SQLite teardown races.
     */
    suspend fun getOrCreateSecondaryFirestoreAsync(context: Context, cfg: CustomFirebaseConfig): FirebaseFirestore {
        require(cfg.isComplete()) { "Project ID, Web/Android API Key, and App ID are required." }
        val appCtx = context.applicationContext
        val desiredBucket = cfg.storageBucket.trim()
        val desiredDbId = cfg.normalizedDatabaseId()
        val desiredKey = buildSecondaryConfigKey(cfg)

        return secondaryLifecycleMutex.withLock {
            withContext(Dispatchers.IO) {
                val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == SECONDARY_APP_NAME }
                if (existing != null && cachedSecondaryConfigKey == desiredKey && cachedSecondaryDb != null) {
                    return@withContext cachedSecondaryDb!!
                }

                val appOptionsChanged = existing == null ||
                    existing.options.apiKey != cfg.apiKey.trim() ||
                    existing.options.projectId != cfg.projectId.trim() ||
                    existing.options.applicationId != cfg.appId.trim() ||
                    (desiredBucket.isNotBlank() && existing.options.storageBucket != desiredBucket)

                val secondaryApp = if (appOptionsChanged) {
                    val prevDb = cachedSecondaryDb
                    cachedSecondaryDb = null
                    cachedSecondaryConfigKey = ""
                    if (prevDb != null) {
                        runCatching { prevDb.terminate().await() }
                    }
                    if (existing != null) {
                        runCatching { existing.delete() }
                    }
                    val builder = FirebaseOptions.Builder()
                        .setApiKey(cfg.apiKey.trim())
                        .setProjectId(cfg.projectId.trim())
                        .setApplicationId(cfg.appId.trim())
                    if (desiredBucket.isNotBlank()) {
                        builder.setStorageBucket(desiredBucket)
                    }
                    FirebaseApp.initializeApp(appCtx, builder.build(), SECONDARY_APP_NAME)
                } else {
                    existing!!
                }

                val db = if (desiredDbId == "(default)") {
                    FirebaseFirestore.getInstance(secondaryApp)
                } else {
                    FirebaseFirestore.getInstance(secondaryApp, desiredDbId)
                }
                cachedSecondaryConfigKey = desiredKey
                cachedSecondaryDb = db
                db
            }
        }
    }

    suspend fun releaseSecondaryFirestoreAsync(context: Context) {
        val appCtx = context.applicationContext
        secondaryLifecycleMutex.withLock {
            withContext(Dispatchers.IO) {
                val prevDb = cachedSecondaryDb
                cachedSecondaryDb = null
                cachedSecondaryConfigKey = ""
                if (prevDb != null) {
                    runCatching { prevDb.terminate().await() }
                }
                val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == SECONDARY_APP_NAME }
                if (existing != null) {
                    runCatching { existing.delete() }
                }
            }
        }
    }

    /**
     * Initializes or replaces the isolated secondary FirebaseApp ("gvpl-custom-storage")
     * safely without touching the default FirebaseApp (which continues powering Google Auth & Firebase AI Logic).
     */
    @Synchronized
    fun getOrCreateSecondaryFirestore(context: Context, cfg: CustomFirebaseConfig): FirebaseFirestore {
        require(cfg.isComplete()) { "Project ID, Web/Android API Key, and App ID are required." }
        val appCtx = context.applicationContext
        val desiredBucket = cfg.storageBucket.trim()
        val desiredDbId = cfg.normalizedDatabaseId()
        val desiredKey = buildSecondaryConfigKey(cfg)

        val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == SECONDARY_APP_NAME }
        if (existing != null && cachedSecondaryConfigKey == desiredKey && cachedSecondaryDb != null) {
            return cachedSecondaryDb!!
        }

        val appOptionsChanged = existing == null ||
            existing.options.apiKey != cfg.apiKey.trim() ||
            existing.options.projectId != cfg.projectId.trim() ||
            existing.options.applicationId != cfg.appId.trim() ||
            (desiredBucket.isNotBlank() && existing.options.storageBucket != desiredBucket)

        val secondaryApp = if (appOptionsChanged) {
            if (existing != null) {
                val prevDb = cachedSecondaryDb
                cachedSecondaryDb = null
                cachedSecondaryConfigKey = ""
                if (prevDb != null) {
                    runCatching { prevDb.terminate() }.getOrNull()?.addOnCompleteListener {
                        runCatching { existing.delete() }
                    } ?: runCatching { existing.delete() }
                } else {
                    runCatching { existing.delete() }
                }
            }
            val builder = FirebaseOptions.Builder()
                .setApiKey(cfg.apiKey.trim())
                .setProjectId(cfg.projectId.trim())
                .setApplicationId(cfg.appId.trim())
            if (desiredBucket.isNotBlank()) {
                builder.setStorageBucket(desiredBucket)
            }
            FirebaseApp.initializeApp(appCtx, builder.build(), SECONDARY_APP_NAME)
        } else {
            existing!!
        }

        val db = if (desiredDbId == "(default)") {
            FirebaseFirestore.getInstance(secondaryApp)
        } else {
            FirebaseFirestore.getInstance(secondaryApp, desiredDbId)
        }
        cachedSecondaryConfigKey = desiredKey
        cachedSecondaryDb = db
        return db
    }

    @Synchronized
    fun releaseSecondaryFirestore(context: Context) {
        val appCtx = context.applicationContext
        val prevDb = cachedSecondaryDb
        cachedSecondaryDb = null
        cachedSecondaryConfigKey = ""
        val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == SECONDARY_APP_NAME }
        if (prevDb != null && existing != null) {
            runCatching { prevDb.terminate() }.getOrNull()?.addOnCompleteListener {
                runCatching { existing.delete() }
            } ?: runCatching { existing.delete() }
        } else if (existing != null) {
            runCatching { existing.delete() }
        }
    }

    suspend fun testSecondaryConnection(context: Context, cfg: CustomFirebaseConfig): Result<String> {
        return try {
            val targetDb = getOrCreateSecondaryFirestoreAsync(context, cfg)
            val secondaryApp = targetDb.app
            val secondaryAuthUser = runCatching { FirebaseAuth.getInstance(secondaryApp).currentUser }.getOrNull()
            val primaryAuthUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            val snap = retryWithBackoff(maxAttempts = 2) {
                targetDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID).get().await()
            }
            val authNote = when {
                secondaryAuthUser != null -> " (auth: ${secondaryAuthUser.email ?: secondaryAuthUser.uid})"
                primaryAuthUser != null -> " (secondary FirebaseAuth unsigned; rules must permit this project or sign in)"
                else -> " (no FirebaseAuth session active)"
            }
            val status = if (snap.exists()) {
                "Connected to ${cfg.projectId} (${cfg.normalizedDatabaseId()}) - existing GVPL workspace found$authNote."
            } else {
                "Connected to ${cfg.projectId} (${cfg.normalizedDatabaseId()}) - ready for Auto Data Transfer$authNote."
            }
            Result.success(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            val primaryEmail = runCatching { FirebaseAuth.getInstance().currentUser?.email }.getOrNull()
            val secondaryEmail = runCatching {
                FirebaseApp.getApps(context.applicationContext)
                    .firstOrNull { it.name == SECONDARY_APP_NAME }
                    ?.let { FirebaseAuth.getInstance(it).currentUser?.email }
            }.getOrNull()
            val identityNote = if (primaryEmail != null && secondaryEmail == null) {
                " Primary account ($primaryEmail) is signed in, but the secondary FirebaseApp has no FirebaseAuth session."
            } else {
                ""
            }
            val authHint = when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Secondary project '${cfg.projectId.trim()}' denied access (${e.code.name}).$identityNote Ensure its Firestore rules allow authenticated GVPL writes or match your primary project's Firebase Auth/member rules."
                else -> formatStorageError(e)
            }
            Result.failure(IllegalStateException(authHint, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun measureLiveStorageUsage(sourceDb: FirebaseFirestore): Result<StorageUsageReport> {
        return try {
            val wsRef = sourceDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            val stats = mutableListOf<CollectionUsageStat>()
            val failures = linkedMapOf<String, String>()
            var totalDocs = 0
            var totalBytes = 0L

            try {
                val wsSnap = retryWithBackoff(maxAttempts = 2) { wsRef.get().await() }
                if (wsSnap.exists()) {
                    totalDocs += 1
                    totalBytes += estimateMapBytes(wsSnap.data)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failures["workspaces"] = formatStorageError(t)
            }

            for ((col, label) in WORKSPACE_COLLECTIONS) {
                try {
                    val snap = retryWithBackoff(maxAttempts = 2) { wsRef.collection(col).get().await() }
                    val docs = snap.documents
                    var colBytes = 0L
                    docs.forEach { d ->
                        colBytes += 64L + d.id.length + estimateMapBytes(d.data)
                    }
                    totalDocs += docs.size
                    totalBytes += colBytes
                    stats.add(CollectionUsageStat(col, label, docs.size, colBytes))
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    failures[col] = formatStorageError(t)
                    stats.add(CollectionUsageStat(col, label, 0, 0L))
                }
            }

            if (failures.size >= WORKSPACE_COLLECTIONS.size + 1) {
                return Result.failure(
                    IllegalStateException("Storage scan failed across all collections. ${summarizeFailures(failures)}")
                )
            }

            val ts = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
            Result.success(
                StorageUsageReport(
                    totalDocs = totalDocs,
                    estimatedBytes = totalBytes,
                    stats = stats.sortedByDescending { it.estimatedBytes },
                    measuredAt = ts,
                    failedCollections = failures.toMap()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun transferAllWorkspaceData(
        sourceDb: FirebaseFirestore,
        targetDb: FirebaseFirestore,
        onProgress: (StorageTransferProgress) -> Unit
    ): Result<Int> {
        return try {
            val srcWs = sourceDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            val dstWs = targetDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            var copiedTotal = 0
            val failures = linkedMapOf<String, String>()

            val allTransferCollections = WORKSPACE_COLLECTIONS + OPTIONAL_BACKUP_COLLECTION_PAIRS
            val totalCollectionsCount = allTransferCollections.size

            onProgress(
                StorageTransferProgress(
                    running = true,
                    phase = "Copying workspace root metadata...",
                    currentCollection = "workspaces",
                    collectionIndex = 0,
                    totalCollections = totalCollectionsCount,
                    copiedDocs = 0
                )
            )

            try {
                val wsSnap = retryWithBackoff { srcWs.get().await() }
                if (wsSnap.exists() && wsSnap.data != null) {
                    retryWithBackoff { dstWs.set(wsSnap.data!!, SetOptions.merge()).await() }
                    copiedTotal += 1
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failures["workspaces"] = formatStorageError(t)
            }

            allTransferCollections.forEachIndexed { idx, (colName, label) ->
                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Transferring $label (${idx + 1}/$totalCollectionsCount)...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = totalCollectionsCount,
                        copiedDocs = copiedTotal,
                        failedCollections = failures.toMap()
                    )
                )
                try {
                    val snap = retryWithBackoff { srcWs.collection(colName).get().await() }
                    val existingAppendOnlyIds: Set<String> = if (colName in APPEND_ONLY_COLLECTIONS) {
                        runCatching {
                            retryWithBackoff(maxAttempts = 2) {
                                dstWs.collection(colName).get().await().documents.map { it.id }.toSet()
                            }
                        }.getOrDefault(emptySet())
                    } else {
                        emptySet()
                    }
                    val docsToCopy = snap.documents.filter { doc ->
                        doc.data != null && (colName !in APPEND_ONLY_COLLECTIONS || doc.id !in existingAppendOnlyIds)
                    }
                    docsToCopy.chunked(350).forEach { chunk ->
                        retryWithBackoff {
                            val batch = targetDb.batch()
                            chunk.forEach { doc ->
                                val data = doc.data ?: return@forEach
                                if (colName in APPEND_ONLY_COLLECTIONS) {
                                    batch.set(dstWs.collection(colName).document(doc.id), data)
                                } else {
                                    batch.set(dstWs.collection(colName).document(doc.id), data, SetOptions.merge())
                                }
                            }
                            batch.commit().await()
                        }
                        copiedTotal += chunk.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    failures[colName] = formatStorageError(t)
                    onProgress(
                        StorageTransferProgress(
                            running = true,
                            phase = "Failed on $label: ${formatStorageError(t)}",
                            currentCollection = label,
                            collectionIndex = idx + 1,
                            totalCollections = totalCollectionsCount,
                            copiedDocs = copiedTotal,
                            errorMessage = summarizeFailures(failures),
                            failedCollections = failures.toMap()
                        )
                    )
                }
            }

            if (failures.isNotEmpty()) {
                val failureMsg = "Transfer incomplete ($copiedTotal docs copied). ${summarizeFailures(failures)}"
                onProgress(
                    StorageTransferProgress(
                        running = false,
                        phase = "Transfer failed on ${failures.size} collection(s)",
                        currentCollection = "",
                        collectionIndex = totalCollectionsCount,
                        totalCollections = totalCollectionsCount,
                        copiedDocs = copiedTotal,
                        lastSummary = "",
                        errorMessage = failureMsg,
                        failedCollections = failures.toMap()
                    )
                )
                return Result.failure(IllegalStateException(failureMsg))
            }

            val summary = "Transferred $copiedTotal documents across $totalCollectionsCount collections."
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Transfer complete",
                    currentCollection = "",
                    collectionIndex = totalCollectionsCount,
                    totalCollections = totalCollectionsCount,
                    copiedDocs = copiedTotal,
                    lastSummary = summary
                )
            )
            Result.success(copiedTotal)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Transfer failed",
                    errorMessage = formatStorageError(e)
                )
            )
            Result.failure(e)
        }
    }

    suspend fun exportAllCollectionsJson(sourceDb: FirebaseFirestore, activeProfile: String): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val srcWs = sourceDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                val root = JSONObject().apply {
                    put("app", "GVPL Nexus ERP")
                    put("schemaVersion", "GVPL_NEXUS_BACKUP_V4")
                    put("workspaceId", ErpConstants.WORKSPACE_ID)
                    put("storageProfile", activeProfile)
                    put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
                }
                val failures = linkedMapOf<String, String>()

                try {
                    val wsSnap = retryWithBackoff { srcWs.get().await() }
                    if (wsSnap.exists() && wsSnap.data != null) {
                        root.put("workspaceMeta", mapToJsonObject(wsSnap.data!!))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    failures["workspaces"] = formatStorageError(t)
                }

                val colsObj = JSONObject()
                var totalDocs = 0
                val allExportCollections = WORKSPACE_COLLECTIONS + OPTIONAL_BACKUP_COLLECTION_PAIRS
                for ((colName, _) in allExportCollections) {
                    val colMap = JSONObject()
                    try {
                        val snap = retryWithBackoff { srcWs.collection(colName).get().await() }
                        snap.documents.forEach { doc ->
                            val data = doc.data
                            if (data != null) {
                                colMap.put(doc.id, mapToJsonObject(data))
                                totalDocs += 1
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        failures[colName] = formatStorageError(t)
                    }
                    colsObj.put(colName, colMap)
                }

                if (failures.isNotEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("Backup export aborted to prevent partial snapshot. ${summarizeFailures(failures)}")
                    )
                }

                root.put("totalDocuments", totalDocs)
                root.put("collections", colsObj)
                Result.success(root.toString(2))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun restoreAllCollectionsFromJson(
        targetDb: FirebaseFirestore,
        jsonText: String,
        onProgress: (StorageTransferProgress) -> Unit
    ): Result<Int> {
        return try {
            val root = JSONObject(jsonText)
            val colsObj = root.optJSONObject("collections")
                ?: return Result.failure(IllegalArgumentException("Invalid GVPL backup file: missing 'collections' section."))

            val dstWs = targetDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            var restored = 0
            val failures = linkedMapOf<String, String>()

            val wsMeta = root.optJSONObject("workspaceMeta")
            if (wsMeta != null) {
                try {
                    retryWithBackoff {
                        dstWs.set(jsonObjectToFirestoreMap(wsMeta), SetOptions.merge()).await()
                    }
                    restored += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    failures["workspaces"] = formatStorageError(t)
                }
            }

            val allKnownCols = WORKSPACE_COLLECTIONS.map { it.first } + OPTIONAL_BACKUP_COLLECTIONS
            val keys = allKnownCols.distinct().filter { colsObj.has(it) }
            keys.forEachIndexed { idx, colName ->
                val label = WORKSPACE_COLLECTIONS.firstOrNull { it.first == colName }?.second ?: colName
                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Restoring $label (${idx + 1}/${keys.size})...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = keys.size.coerceAtLeast(1),
                        copiedDocs = restored,
                        failedCollections = failures.toMap()
                    )
                )
                val colRaw = colsObj.opt(colName)
                val entries = extractRestoreEntries(colName, colRaw)
                if (entries.isEmpty()) return@forEachIndexed

                try {
                    val existingAppendOnlyIds: Set<String> = if (colName in APPEND_ONLY_COLLECTIONS) {
                        runCatching {
                            retryWithBackoff(maxAttempts = 2) {
                                dstWs.collection(colName).get().await().documents.map { it.id }.toSet()
                            }
                        }.getOrDefault(emptySet())
                    } else {
                        emptySet()
                    }
                    val writeEntries = entries.filter { (docId, _) ->
                        colName !in APPEND_ONLY_COLLECTIONS || docId !in existingAppendOnlyIds
                    }
                    writeEntries.chunked(350).forEach { chunk ->
                        retryWithBackoff {
                            val batch = targetDb.batch()
                            chunk.forEach { (docId, data) ->
                                if (colName in APPEND_ONLY_COLLECTIONS) {
                                    batch.set(dstWs.collection(colName).document(docId), data)
                                } else {
                                    batch.set(dstWs.collection(colName).document(docId), data, SetOptions.merge())
                                }
                            }
                            batch.commit().await()
                        }
                        restored += chunk.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    failures[colName] = formatStorageError(t)
                }
            }

            if (failures.isNotEmpty()) {
                val failureMsg = "Restore completed with ${failures.size} failed collection(s) ($restored docs restored). ${summarizeFailures(failures)}"
                onProgress(
                    StorageTransferProgress(
                        running = false,
                        phase = "Restore failed on ${failures.size} collection(s)",
                        collectionIndex = keys.size,
                        totalCollections = keys.size.coerceAtLeast(1),
                        copiedDocs = restored,
                        errorMessage = failureMsg,
                        failedCollections = failures.toMap()
                    )
                )
                return Result.failure(IllegalStateException(failureMsg))
            }

            val summary = "Restored $restored documents from JSON backup."
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Restore complete",
                    collectionIndex = keys.size,
                    totalCollections = keys.size.coerceAtLeast(1),
                    copiedDocs = restored,
                    lastSummary = summary
                )
            )
            Result.success(restored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Restore failed",
                    errorMessage = formatStorageError(e)
                )
            )
            Result.failure(e)
        }
    }

    private fun estimateMapBytes(map: Map<String, Any?>?): Long {
        if (map == null) return 0L
        var bytes = 0L
        map.forEach { (k, v) ->
            bytes += k.toByteArray().size + 8L + estimateValueBytes(v)
        }
        return bytes
    }

    private fun estimateValueBytes(v: Any?): Long = when (v) {
        null -> 1L
        is String -> v.toByteArray().size.toLong() + 1L
        is Number, is Boolean -> 8L
        is Timestamp -> 8L
        is Date -> 8L
        is List<*> -> v.sumOf { estimateValueBytes(it) } + 8L
        is Map<*, *> -> v.entries.sumOf { (k, mv) -> k.toString().length + 4L + estimateValueBytes(mv) }
        else -> v.toString().toByteArray().size.toLong()
    }

    private fun mapToJsonObject(map: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        map.forEach { (k, v) ->
            obj.put(k, anyToJson(v))
        }
        return obj
    }

    private fun anyToJson(v: Any?): Any? = when (v) {
        null -> JSONObject.NULL
        is Timestamp -> JSONObject().apply {
            put("__ts_sec", v.seconds)
            put("__ts_nano", v.nanoseconds)
        }
        is Date -> JSONObject().apply {
            put("__ts_sec", v.time / 1000L)
            put("__ts_nano", ((v.time % 1000L) * 1_000_000L).toInt())
        }
        is Map<*, *> -> {
            val child = JSONObject()
            v.forEach { (ck, cv) -> if (ck != null) child.put(ck.toString(), anyToJson(cv)) }
            child
        }
        is List<*> -> {
            val arr = JSONArray()
            v.forEach { arr.put(anyToJson(it)) }
            arr
        }
        else -> v
    }

    private fun jsonObjectToFirestoreMap(obj: JSONObject): Map<String, Any?> {
        val out = mutableMapOf<String, Any?>()
        val it = obj.keys()
        while (it.hasNext()) {
            val k = it.next()
            out[k] = jsonToAny(obj.opt(k))
        }
        return out
    }

    private fun jsonToAny(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> {
            if (v.has("__ts_sec")) {
                Timestamp(v.optLong("__ts_sec"), v.optInt("__ts_nano", 0))
            } else {
                jsonObjectToFirestoreMap(v)
            }
        }
        is JSONArray -> {
            val list = mutableListOf<Any?>()
            for (i in 0 until v.length()) {
                list.add(jsonToAny(v.opt(i)))
            }
            list
        }
        else -> v
    }
}
