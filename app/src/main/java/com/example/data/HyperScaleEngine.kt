package com.example.data

import androidx.annotation.Keep
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.yield
import java.util.Date
import java.util.Locale

object HyperScaleLimits {
    const val LIVE_WINDOW_LOGS = 250
    const val LIVE_WINDOW_TXNS = 300
    const val LIVE_WINDOW_MASTERS = 1000
    const val LIVE_WINDOW_CONFIG = 1500
    const val PAGE_SIZE = 200
    const val CLOUD_SEARCH_LIMIT = 60
    const val MAX_IN_MEMORY_ROWS_PER_COLLECTION = 1200
    const val WORKER_EXPORT_CHUNK_SIZE = 400

    private val HIGH_CHURN_LOG_COLLECTIONS = setOf(
        "audit_logs",
        "process_logs",
        "gate_and_audit_records",
        "ibr_logs",
        "team_messages"
    )

    private val MASTER_AND_CONFIG_COLLECTIONS = setOf(
        "company_info",
        "config_masters",
        "members",
        "ai_learning_memory",
        "ai_config",
        "storage_config",
        "presence_sessions",
        "system_counters"
    )

    private val CATALOG_MASTER_COLLECTIONS = setOf(
        "items",
        "parties",
        "employees",
        "bom_definitions",
        "vendor_rates",
        "tooling_assets"
    )

    fun liveWindowLimitFor(collectionName: String): Int = when (collectionName) {
        in HIGH_CHURN_LOG_COLLECTIONS -> LIVE_WINDOW_LOGS
        in MASTER_AND_CONFIG_COLLECTIONS -> LIVE_WINDOW_CONFIG
        in CATALOG_MASTER_COLLECTIONS -> LIVE_WINDOW_MASTERS
        else -> LIVE_WINDOW_TXNS
    }

    fun supportsSingleFieldOrderByUpdatedAt(collectionName: String, hasWhereClause: Boolean): Boolean =
        !hasWhereClause && collectionName != "company_info"
}

@Keep
@IgnoreExtraProperties
data class ErpRollupRecord(
    @DocumentId val id: String = "",
    val rollupScope: String = "GLOBAL",
    val counts: Map<String, Long> = emptyMap(),
    val sums: Map<String, Double> = emptyMap(),
    val lastBackfillAt: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Date? = null,
    @ServerTimestamp val updatedAt: Date? = null
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): ErpRollupRecord {
            val raw = doc.data ?: return ErpRollupRecord(id = doc.id)
            val rawCounts = (raw["counts"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k as? String ?: return@mapNotNull null
                    val num = (v as? Number)?.toLong() ?: return@mapNotNull null
                    key to num.coerceAtLeast(0L)
                }?.toMap().orEmpty()
            val rawSums = (raw["sums"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k as? String ?: return@mapNotNull null
                    val num = (v as? Number)?.toDouble() ?: return@mapNotNull null
                    key to if (num.isFinite()) num else 0.0
                }?.toMap().orEmpty()
            val members = (raw["memberUids"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
            return ErpRollupRecord(
                id = doc.id,
                rollupScope = (raw["rollupScope"] as? String).orEmpty().ifBlank { "GLOBAL" },
                counts = rawCounts,
                sums = rawSums,
                lastBackfillAt = (raw["lastBackfillAt"] as? String).orEmpty(),
                memberUids = members,
                createdBy = (raw["createdBy"] as? String).orEmpty(),
                createdAt = doc.getDate("createdAt"),
                updatedAt = doc.getDate("updatedAt")
            )
        }
    }
}

data class CollectionWindowMeta(
    val collectionName: String,
    val liveLoadedCount: Int = 0,
    val pagedExtraCount: Int = 0,
    val totalServerCount: Long? = null,
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSearchingCloud: Boolean = false,
    val cloudSearchQuery: String = "",
    val memoryCapped: Boolean = false,
    val lastCursorDoc: DocumentSnapshot? = null
)

object HyperScaleEngine {

    /**
     * Merges a live recent tail window with user-paged historical chunks while preserving order
     * and enforcing a strict O(1) memory cap (LRU eviction of oldest extra pages beyond ceiling).
     */
    fun <T> mergeBoundedWindow(
        liveTail: List<T>,
        pagedHistory: List<T>,
        idOf: (T) -> String,
        maxInMemory: Int = HyperScaleLimits.MAX_IN_MEMORY_ROWS_PER_COLLECTION
    ): Pair<List<T>, Boolean> {
        if (liveTail.isEmpty() && pagedHistory.isEmpty()) return emptyList<T>() to false
        val safeCap = maxInMemory.coerceAtLeast(1)
        val merged = ArrayList<T>(minOf(liveTail.size + pagedHistory.size, safeCap))
        val seen = HashSet<String>(minOf(liveTail.size + pagedHistory.size, safeCap) * 2)

        for (item in liveTail) {
            val id = idOf(item)
            if (id.isNotBlank() && seen.add(id)) {
                merged.add(item)
                if (merged.size >= safeCap) {
                    return merged to (liveTail.size + pagedHistory.size > safeCap)
                }
            }
        }
        for (item in pagedHistory) {
            val id = idOf(item)
            if (id.isNotBlank() && seen.add(id)) {
                merged.add(item)
                if (merged.size >= safeCap) {
                    return merged to true
                }
            }
        }
        return merged to false
    }

    /**
     * Formats huge scale counts cleanly up to Trillions/Quadrillions+ without overflow or scientific notation.
     */
    fun formatCompactScaleCount(count: Long): String {
        val v = count.coerceAtLeast(0L)
        return when {
            v >= 1_000_000_000_000L -> String.format(Locale.US, "%.2fT", v / 1_000_000_000_000.0)
            v >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", v / 1_000_000_000.0)
            v >= 1_000_000L -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
            v >= 10_000L -> String.format(Locale.US, "%.1fK", v / 1_000.0)
            else -> java.text.NumberFormat.getIntegerInstance(Locale.US).format(v)
        }
    }

    /**
     * Single-pass O(N) normalized lookup table builder to eliminate O(N*M) nested .find() scans.
     */
    fun <T> buildNormalizedLookup(
        records: List<T>,
        primaryKey: (T) -> String,
        secondaryKey: ((T) -> String)? = null
    ): Map<String, T> {
        if (records.isEmpty()) return emptyMap()
        val map = HashMap<String, T>(records.size * 2)
        for (rec in records) {
            val pk = primaryKey(rec).trim()
            if (pk.isNotEmpty()) {
                map.putIfAbsent(pk, rec)
                map.putIfAbsent(pk.lowercase(Locale.US), rec)
            }
            if (secondaryKey != null) {
                val sk = secondaryKey(rec).trim()
                if (sk.isNotEmpty()) {
                    map.putIfAbsent(sk.lowercase(Locale.US), rec)
                }
            }
        }
        return map
    }

    /**
     * Cooperative chunked processing helper so exports & heavy reductions yield between batches
     * and never block the Android main UI looper.
     */
    suspend fun <T, R> mapInCooperativeChunks(
        items: List<T>,
        chunkSize: Int = HyperScaleLimits.WORKER_EXPORT_CHUNK_SIZE,
        transform: (T) -> R
    ): List<R> {
        if (items.isEmpty()) return emptyList()
        val out = ArrayList<R>(items.size)
        val safeChunk = chunkSize.coerceAtLeast(50)
        for (idx in items.indices) {
            out.add(transform(items[idx]))
            if ((idx + 1) % safeChunk == 0) {
                yield()
            }
        }
        return out
    }

    /**
     * Resolves display count from server rollups first, falling back cleanly to live loaded size.
     */
    fun effectiveTotalCount(
        collectionName: String,
        loadedCount: Int,
        rollup: ErpRollupRecord?,
        serverExactCount: Long?
    ): Long {
        val rollupCount = rollup?.counts?.get(collectionName) ?: 0L
        return maxOf(loadedCount.toLong(), rollupCount, serverExactCount ?: 0L)
    }

    fun buildWindowBannerText(meta: CollectionWindowMeta): String {
        val loaded = meta.liveLoadedCount + meta.pagedExtraCount
        val total = maxOf(loaded.toLong(), meta.totalServerCount ?: 0L)
        val prefix = if (meta.cloudSearchQuery.isNotBlank()) {
            "Cloud Search \"${meta.cloudSearchQuery}\": $loaded matches"
        } else if (total > loaded.toLong()) {
            "Loaded $loaded of ${formatCompactScaleCount(total)} entries"
        } else {
            "Showing ${formatCompactScaleCount(total)} entries"
        }
        return if (meta.memoryCapped) "$prefix (LRU RAM Cap Active)" else prefix
    }
}
