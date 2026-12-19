package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
    val measuredAt: String = ""
) {
    val estimatedMb: Double get() = estimatedBytes / (1024.0 * 1024.0)
    val usagePercent: Float get() = ((estimatedBytes.toDouble() / sparkQuotaBytes.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
}

data class StorageTransferProgress(
    val running: Boolean = false,
    val phase: String = "",
    val currentCollection: String = "",
    val collectionIndex: Int = 0,
    val totalCollections: Int = 36,
    val copiedDocs: Int = 0,
    val lastSummary: String = "",
    val errorMessage: String? = null
)

object CloudStorageManager {
    const val PRIMARY_PROJECT_ID = "gen-lang-client-0238064153"
    private const val SECONDARY_APP_NAME = "gvpl-custom-storage"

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

    /**
     * Initializes or replaces the isolated secondary FirebaseApp ("gvpl-custom-storage")
     * without touching the default FirebaseApp (which continues powering Google Auth & Firebase AI Logic).
     */
    @Synchronized
    fun getOrCreateSecondaryFirestore(context: Context, cfg: CustomFirebaseConfig): FirebaseFirestore {
        require(cfg.isComplete()) { "Project ID, Web/Android API Key, and App ID are required." }
        val appCtx = context.applicationContext
        val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == SECONDARY_APP_NAME }
        val desiredBucket = cfg.storageBucket.trim()
        val needsRecreate = existing == null ||
            existing.options.apiKey != cfg.apiKey.trim() ||
            existing.options.projectId != cfg.projectId.trim() ||
            existing.options.applicationId != cfg.appId.trim() ||
            (desiredBucket.isNotBlank() && existing.options.storageBucket != desiredBucket)

        val secondaryApp = if (needsRecreate) {
            runCatching { existing?.delete() }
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

        val dbId = cfg.normalizedDatabaseId()
        return if (dbId == "(default)") {
            FirebaseFirestore.getInstance(secondaryApp)
        } else {
            FirebaseFirestore.getInstance(secondaryApp, dbId)
        }
    }

    suspend fun testSecondaryConnection(context: Context, cfg: CustomFirebaseConfig): Result<String> {
        return try {
            val targetDb = getOrCreateSecondaryFirestore(context, cfg)
            val snap = targetDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID).get().await()
            val status = if (snap.exists()) {
                "Connected to ${cfg.projectId} (${cfg.normalizedDatabaseId()}) - existing GVPL workspace found."
            } else {
                "Connected to ${cfg.projectId} (${cfg.normalizedDatabaseId()}) - ready for Auto Data Transfer."
            }
            Result.success(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun measureLiveStorageUsage(sourceDb: FirebaseFirestore): Result<StorageUsageReport> {
        return try {
            val wsRef = sourceDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            val stats = mutableListOf<CollectionUsageStat>()
            var totalDocs = 0
            var totalBytes = 0L

            val wsSnap = runCatching { wsRef.get().await() }.getOrNull()
            if (wsSnap != null && wsSnap.exists()) {
                totalDocs += 1
                totalBytes += estimateMapBytes(wsSnap.data)
            }

            for ((col, label) in WORKSPACE_COLLECTIONS) {
                val snap = runCatching { wsRef.collection(col).get().await() }.getOrNull()
                val docs = snap?.documents ?: emptyList()
                var colBytes = 0L
                docs.forEach { d ->
                    // Firestore doc overhead (~32 bytes + doc name + fields)
                    colBytes += 64L + d.id.length + estimateMapBytes(d.data)
                }
                totalDocs += docs.size
                totalBytes += colBytes
                stats.add(CollectionUsageStat(col, label, docs.size, colBytes))
            }

            val ts = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
            Result.success(
                StorageUsageReport(
                    totalDocs = totalDocs,
                    estimatedBytes = totalBytes,
                    stats = stats.sortedByDescending { it.estimatedBytes },
                    measuredAt = ts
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

            onProgress(
                StorageTransferProgress(
                    running = true,
                    phase = "Copying workspace root metadata...",
                    currentCollection = "workspaces",
                    collectionIndex = 0,
                    totalCollections = WORKSPACE_COLLECTIONS.size,
                    copiedDocs = 0
                )
            )

            val wsSnap = srcWs.get().await()
            if (wsSnap.exists() && wsSnap.data != null) {
                dstWs.set(wsSnap.data!!, SetOptions.merge()).await()
                copiedTotal += 1
            }

            WORKSPACE_COLLECTIONS.forEachIndexed { idx, (colName, label) ->
                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Transferring $label (${idx + 1}/${WORKSPACE_COLLECTIONS.size})...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = WORKSPACE_COLLECTIONS.size,
                        copiedDocs = copiedTotal
                    )
                )
                val snap = runCatching { srcWs.collection(colName).get().await() }.getOrNull()
                val docs = snap?.documents ?: emptyList()
                docs.chunked(350).forEach { chunk ->
                    val batch = targetDb.batch()
                    chunk.forEach { doc ->
                        val data = doc.data
                        if (data != null) {
                            batch.set(dstWs.collection(colName).document(doc.id), data, SetOptions.merge())
                        }
                    }
                    batch.commit().await()
                    copiedTotal += chunk.size
                }
            }

            val summary = "Transferred $copiedTotal documents across ${WORKSPACE_COLLECTIONS.size} collections."
            onProgress(
                StorageTransferProgress(
                    running = false,
                    phase = "Transfer complete",
                    currentCollection = "",
                    collectionIndex = WORKSPACE_COLLECTIONS.size,
                    totalCollections = WORKSPACE_COLLECTIONS.size,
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
                    errorMessage = e.localizedMessage ?: "Transfer failed"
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
                    put("schemaVersion", 2)
                    put("workspaceId", ErpConstants.WORKSPACE_ID)
                    put("storageProfile", activeProfile)
                    put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
                }
                val wsSnap = runCatching { srcWs.get().await() }.getOrNull()
                if (wsSnap != null && wsSnap.exists() && wsSnap.data != null) {
                    root.put("workspaceMeta", mapToJsonObject(wsSnap.data!!))
                }
                val colsObj = JSONObject()
                var totalDocs = 0
                for ((colName, _) in WORKSPACE_COLLECTIONS) {
                    val snap = runCatching { srcWs.collection(colName).get().await() }.getOrNull()
                    val colMap = JSONObject()
                    snap?.documents?.forEach { doc ->
                        val data = doc.data
                        if (data != null) {
                            colMap.put(doc.id, mapToJsonObject(data))
                            totalDocs += 1
                        }
                    }
                    colsObj.put(colName, colMap)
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

            val wsMeta = root.optJSONObject("workspaceMeta")
            if (wsMeta != null) {
                dstWs.set(jsonObjectToFirestoreMap(wsMeta), SetOptions.merge()).await()
                restored += 1
            }

            val keys = WORKSPACE_COLLECTIONS.map { it.first }.filter { colsObj.has(it) }
            keys.forEachIndexed { idx, colName ->
                val label = WORKSPACE_COLLECTIONS.firstOrNull { it.first == colName }?.second ?: colName
                onProgress(
                    StorageTransferProgress(
                        running = true,
                        phase = "Restoring $label (${idx + 1}/${keys.size})...",
                        currentCollection = label,
                        collectionIndex = idx + 1,
                        totalCollections = keys.size.coerceAtLeast(1),
                        copiedDocs = restored
                    )
                )
                val colJson = colsObj.optJSONObject(colName) ?: return@forEachIndexed
                val entries = mutableListOf<Pair<String, Map<String, Any?>>>()
                val docIds = colJson.keys()
                while (docIds.hasNext()) {
                    val id = docIds.next()
                    val docObj = colJson.optJSONObject(id) ?: continue
                    entries.add(id to jsonObjectToFirestoreMap(docObj))
                }
                entries.chunked(350).forEach { chunk ->
                    val batch = targetDb.batch()
                    chunk.forEach { (docId, data) ->
                        batch.set(dstWs.collection(colName).document(docId), data, SetOptions.merge())
                    }
                    batch.commit().await()
                    restored += chunk.size
                }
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
                    errorMessage = e.localizedMessage ?: "Restore failed"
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
