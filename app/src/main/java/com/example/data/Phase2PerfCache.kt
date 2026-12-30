package com.example.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object Phase2PerfDefaults {
    const val TABLE_PAGE_SIZE = 50
    const val SEARCH_DEBOUNCE_MS = 300L
    const val ARCHIVE_AFTER_DISPATCH_DAYS = 30
    const val WEBP_MAX_DIMENSION_PX = 1280
    const val WEBP_DEFAULT_QUALITY = 78
    const val CACHE_DEFAULT_TTL_MS = 60_000L
    const val CACHE_STALE_FALLBACK_MS = 300_000L
    const val CACHE_MAX_ENTRIES = 200
}

data class CacheStats(
    val hits: Int,
    val misses: Int,
    val coalesced: Int,
    val staleFallbacks: Int,
    val evictions: Int,
    val size: Int,
    val hitRatePercent: Double
)

/**
 * Thread-safe bounded LRU TTL cache with single-flight request deduplication (stampede protection).
 * Concurrent callers asking for the same key share one suspended loader execution.
 */
class SingleFlightTtlCache<T>(
    private val defaultTtlMs: Long = Phase2PerfDefaults.CACHE_DEFAULT_TTL_MS,
    private val staleWhileErrorMs: Long = Phase2PerfDefaults.CACHE_STALE_FALLBACK_MS,
    private val maxEntries: Int = Phase2PerfDefaults.CACHE_MAX_ENTRIES
) {
    private data class Entry<V>(
        val value: V,
        val storedAtMs: Long,
        val expiresAtMs: Long
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, Entry<T>>(16, 0.75f, true)
    private val inFlight = HashMap<String, CompletableDeferred<T>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var hits = 0
    private var misses = 0
    private var coalesced = 0
    private var staleFallbacks = 0
    private var evictions = 0

    fun getFresh(key: String, nowMs: Long = System.currentTimeMillis()): T? = synchronized(lock) {
        val entry = entries[key] ?: return null
        if (nowMs >= entry.expiresAtMs) return null
        entry.value
    }

    fun set(
        key: String,
        value: T,
        ttlMs: Long = defaultTtlMs,
        nowMs: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        entries[key] = Entry(
            value = value,
            storedAtMs = nowMs,
            expiresAtMs = nowMs + max(0L, ttlMs)
        )
        val cap = max(1, maxEntries)
        while (entries.size > cap) {
            val it = entries.entries.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
                evictions += 1
            } else break
        }
    }

    suspend fun getOrLoad(
        key: String,
        ttlMs: Long = defaultTtlMs,
        nowMs: Long = System.currentTimeMillis(),
        loader: suspend () -> T
    ): T {
        val existingDeferred: CompletableDeferred<T>?
        val ownedDeferred: CompletableDeferred<T>?
        synchronized(lock) {
            val entry = entries[key]
            if (entry != null && nowMs < entry.expiresAtMs) {
                hits += 1
                return entry.value
            }
            val current = inFlight[key]
            if (current != null) {
                coalesced += 1
                existingDeferred = current
                ownedDeferred = null
            } else {
                misses += 1
                val created = CompletableDeferred<T>()
                inFlight[key] = created
                existingDeferred = null
                ownedDeferred = created
            }
        }

        if (existingDeferred != null) {
            return existingDeferred.await()
        }

        val deferred = ownedDeferred!!
        try {
            val loaded = loader()
            set(key, loaded, ttlMs, nowMs)
            deferred.complete(loaded)
            return loaded
        } catch (t: Throwable) {
            val stale = synchronized(lock) {
                val e = entries[key]
                if (e != null && (nowMs - e.storedAtMs) <= staleWhileErrorMs) {
                    staleFallbacks += 1
                    e.value
                } else null
            }
            if (stale != null) {
                deferred.complete(stale)
                return stale
            }
            deferred.completeExceptionally(t)
            throw t
        } finally {
            synchronized(lock) {
                inFlight.remove(key)
            }
        }
    }

    fun invalidate(key: String) {
        synchronized(lock) {
            entries.remove(key)
        }
    }

    fun invalidatePrefix(prefix: String): Int = synchronized(lock) {
        val toRemove = entries.keys.filter { it.startsWith(prefix) }
        toRemove.forEach { entries.remove(it) }
        toRemove.size
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        inFlight.clear()
    }

    fun getStats(): CacheStats = synchronized(lock) {
        val total = hits + misses + coalesced
        val hitRate = if (total > 0) ((hits + coalesced).toDouble() / total.toDouble()) * 100.0 else 0.0
        CacheStats(
            hits = hits,
            misses = misses,
            coalesced = coalesced,
            staleFallbacks = staleFallbacks,
            evictions = evictions,
            size = entries.size,
            hitRatePercent = (hitRate * 10.0).roundToInt() / 10.0
        )
    }

    @Suppress("unused")
    fun prefetch(key: String, ttlMs: Long = defaultTtlMs, loader: suspend () -> T) {
        scope.launch {
            runCatching { getOrLoad(key, ttlMs, loader = loader) }
        }
    }
}

enum class OrderArchiveBucket {
    ACTIVE,
    COMPLETED_RECENT,
    ARCHIVED
}

data class OrderArchiveEvaluation(
    val bucket: OrderArchiveBucket,
    val isArchived: Boolean,
    val lastDispatchDate: String,
    val daysSinceLastDispatch: Int?,
    val daysUntilArchive: Int?
)

data class PaginationSlice(
    val page: Int,
    val pageSize: Int,
    val totalItems: Int,
    val totalPages: Int,
    val startIndex: Int,
    val endIndex: Int,
    val displayStart: Int,
    val displayEnd: Int
)

data class ScaledImageDimensions(
    val width: Int,
    val height: Int,
    val scaled: Boolean
)

object Phase2PerfEngine {
    private const val MS_PER_DAY = 86_400_000L
    private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})")
    private val DMY_DATE_REGEX = Regex("^(\\d{2})[-/](\\d{2})[-/](\\d{4})$")

    fun parseDateToUtcDayMs(raw: String?): Long? {
        val s = raw.orEmpty().trim()
        if (s.isEmpty()) return null
        val (y, m, d) = when {
            ISO_DATE_REGEX.find(s) != null -> {
                val match = ISO_DATE_REGEX.find(s)!!
                Triple(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
            }
            DMY_DATE_REGEX.matchEntire(s) != null -> {
                val match = DMY_DATE_REGEX.matchEntire(s)!!
                Triple(match.groupValues[3].toInt(), match.groupValues[2].toInt(), match.groupValues[1].toInt())
            }
            else -> return null
        }
        if (m !in 1..12 || d !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(y, m - 1, d, 0, 0, 0)
        }
        return runCatching {
            val ms = cal.timeInMillis
            if (cal.get(Calendar.YEAR) == y && cal.get(Calendar.MONTH) == m - 1 && cal.get(Calendar.DAY_OF_MONTH) == d) ms else null
        }.getOrNull()
    }

    private fun formatUtcDate(ms: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ms }
        return String.format(
            java.util.Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun evaluateOrderArchiveStatus(
        isFullyCompleted: Boolean,
        dispatchDates: List<String?>,
        nowMs: Long = System.currentTimeMillis(),
        archiveAfterDays: Int = Phase2PerfDefaults.ARCHIVE_AFTER_DISPATCH_DAYS
    ): OrderArchiveEvaluation {
        val safeArchiveDays = max(1, archiveAfterDays)
        val nowCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMs }
        val todayCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(nowCal.get(Calendar.YEAR), nowCal.get(Calendar.MONTH), nowCal.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }
        val todayUtcMs = todayCal.timeInMillis

        var latestMs: Long? = null
        var latestLabel = ""
        for (raw in dispatchDates) {
            val parsed = parseDateToUtcDayMs(raw) ?: continue
            if (latestMs == null || parsed > latestMs) {
                latestMs = parsed
                latestLabel = formatUtcDate(parsed)
            }
        }

        if (!isFullyCompleted) {
            return OrderArchiveEvaluation(
                bucket = OrderArchiveBucket.ACTIVE,
                isArchived = false,
                lastDispatchDate = latestLabel,
                daysSinceLastDispatch = latestMs?.let { max(0, ((todayUtcMs - it) / MS_PER_DAY).toInt()) },
                daysUntilArchive = null
            )
        }

        if (latestMs == null) {
            return OrderArchiveEvaluation(
                bucket = OrderArchiveBucket.COMPLETED_RECENT,
                isArchived = false,
                lastDispatchDate = "",
                daysSinceLastDispatch = null,
                daysUntilArchive = safeArchiveDays
            )
        }

        val daysSince = max(0, ((todayUtcMs - latestMs) / MS_PER_DAY).toInt())
        return if (daysSince >= safeArchiveDays) {
            OrderArchiveEvaluation(
                bucket = OrderArchiveBucket.ARCHIVED,
                isArchived = true,
                lastDispatchDate = latestLabel,
                daysSinceLastDispatch = daysSince,
                daysUntilArchive = 0
            )
        } else {
            OrderArchiveEvaluation(
                bucket = OrderArchiveBucket.COMPLETED_RECENT,
                isArchived = false,
                lastDispatchDate = latestLabel,
                daysSinceLastDispatch = daysSince,
                daysUntilArchive = safeArchiveDays - daysSince
            )
        }
    }

    fun computePaginationSlice(
        totalItems: Int,
        requestedPage: Int,
        pageSize: Int = Phase2PerfDefaults.TABLE_PAGE_SIZE
    ): PaginationSlice {
        val safeTotal = max(0, totalItems)
        val safeSize = max(1, pageSize)
        val totalPages = max(1, ceil(safeTotal.toDouble() / safeSize.toDouble()).toInt())
        val page = requestedPage.coerceIn(1, totalPages)
        val startIdx = (page - 1) * safeSize
        val endIdx = min(startIdx + safeSize, safeTotal)
        return PaginationSlice(
            page = page,
            pageSize = safeSize,
            totalItems = safeTotal,
            totalPages = totalPages,
            startIndex = startIdx,
            endIndex = endIdx,
            displayStart = if (safeTotal == 0) 0 else startIdx + 1,
            displayEnd = endIdx
        )
    }

    fun computeScaledImageDimensions(
        width: Int,
        height: Int,
        maxDimensionPx: Int = Phase2PerfDefaults.WEBP_MAX_DIMENSION_PX
    ): ScaledImageDimensions {
        val w = max(1, width)
        val h = max(1, height)
        val cap = max(64, maxDimensionPx)
        val longest = max(w, h)
        if (longest <= cap) {
            return ScaledImageDimensions(w, h, false)
        }
        val ratio = cap.toDouble() / longest.toDouble()
        return ScaledImageDimensions(
            width = max(1, (w * ratio).roundToInt()),
            height = max(1, (h * ratio).roundToInt()),
            scaled = true
        )
    }
}
