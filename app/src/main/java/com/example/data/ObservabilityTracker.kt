package com.example.data

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

data class ObservabilityEvent(
    val timestamp: String,
    val operation: String,
    val durationMs: Long,
    val ok: Boolean,
    val slow: Boolean,
    val detail: String
)

data class OperationLatencySummary(
    val operation: String,
    val count: Int,
    val errors: Int,
    val slowCount: Int,
    val p50Ms: Long,
    val p95Ms: Long,
    val maxMs: Long
)

data class ObservabilitySnapshot(
    val totalOps: Int,
    val errorOps: Int,
    val slowOps: Int,
    val p50Ms: Long,
    val p95Ms: Long,
    val slowThresholdMs: Long,
    val operations: List<OperationLatencySummary>,
    val recentEvents: List<ObservabilityEvent>,
    val openCircuits: List<String>
)

class ObservabilityTracker(
    private val slowThresholdMs: Long = SLOW_OP_THRESHOLD_MS
) {
    private data class Bucket(
        var count: Int = 0,
        var errors: Int = 0,
        var slowCount: Int = 0,
        var maxMs: Long = 0L,
        val samples: ArrayDeque<Long> = ArrayDeque()
    )

    private val lock = Any()
    private val buckets = LinkedHashMap<String, Bucket>()
    private val globalSamples = ArrayDeque<Long>()
    private val recentEvents = ArrayDeque<ObservabilityEvent>()
    private var totalOps = 0
    private var errorOps = 0
    private var slowOps = 0

    fun recordOperation(operation: String, durationMs: Long, ok: Boolean, detail: String = "") {
        val cleanOp = operation.trim().ifBlank { "unknown" }.take(64)
        val dur = durationMs.coerceAtLeast(0L)
        val isSlow = dur >= slowThresholdMs

        synchronized(lock) {
            totalOps += 1
            if (!ok) errorOps += 1
            if (isSlow) slowOps += 1

            globalSamples.addLast(dur)
            while (globalSamples.size > MAX_SAMPLES) {
                globalSamples.removeFirst()
            }

            val b = buckets.getOrPut(cleanOp) { Bucket() }
            b.count += 1
            if (!ok) b.errors += 1
            if (isSlow) b.slowCount += 1
            if (dur > b.maxMs) b.maxMs = dur
            b.samples.addLast(dur)
            while (b.samples.size > MAX_SAMPLES) {
                b.samples.removeFirst()
            }

            if (!ok || isSlow) {
                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                recentEvents.addFirst(
                    ObservabilityEvent(
                        timestamp = timeStr,
                        operation = cleanOp,
                        durationMs = dur,
                        ok = ok,
                        slow = isSlow,
                        detail = scrubSecrets(detail)
                    )
                )
                while (recentEvents.size > MAX_EVENTS) {
                    recentEvents.removeLast()
                }
            }
        }
    }

    fun snapshot(openCircuits: List<String> = emptyList()): ObservabilitySnapshot {
        synchronized(lock) {
            val opList = buckets.entries.map { (op, b) ->
                val list = b.samples.toList()
                OperationLatencySummary(
                    operation = op,
                    count = b.count,
                    errors = b.errors,
                    slowCount = b.slowCount,
                    p50Ms = computePercentile(list, 50),
                    p95Ms = computePercentile(list, 95),
                    maxMs = b.maxMs
                )
            }.sortedByDescending { it.p95Ms }

            val allSamples = globalSamples.toList()
            return ObservabilitySnapshot(
                totalOps = totalOps,
                errorOps = errorOps,
                slowOps = slowOps,
                p50Ms = computePercentile(allSamples, 50),
                p95Ms = computePercentile(allSamples, 95),
                slowThresholdMs = slowThresholdMs,
                operations = opList,
                recentEvents = recentEvents.toList(),
                openCircuits = openCircuits.toList()
            )
        }
    }

    fun reset() {
        synchronized(lock) {
            buckets.clear()
            globalSamples.clear()
            recentEvents.clear()
            totalOps = 0
            errorOps = 0
            slowOps = 0
        }
    }

    companion object {
        const val SLOW_OP_THRESHOLD_MS = 800L
        private const val MAX_SAMPLES = 80
        private const val MAX_EVENTS = 40

        private val SECRET_PATTERNS = listOf(
            Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
            Regex("""nvapi-[0-9A-Za-z\-_]{16,}"""),
            Regex("""github_pat_[0-9A-Za-z_]{16,}"""),
            Regex("""ghp_[0-9A-Za-z]{16,}"""),
            Regex("""sk-or-v1-[0-9A-Za-z\-_]{8,}"""),
            Regex("""sk-or-[0-9A-Za-z\-_]{8,}"""),
            Regex("""sk-[0-9A-Za-z\-_]{16,}""")
        )
        private val BEARER_PATTERN = Regex("""(?i)(Bearer\s+)[A-Za-z0-9._\-]{12,}""")

        fun scrubSecrets(raw: String): String {
            var s = raw
            for (p in SECRET_PATTERNS) {
                s = s.replace(p, "[REDACTED]")
            }
            s = s.replace(BEARER_PATTERN, "$1[REDACTED]")
            return s.take(180)
        }

        fun computePercentile(samples: List<Long>, percentile: Int): Long {
            if (samples.isEmpty()) return 0L
            val sorted = samples.filter { it >= 0L }.sorted()
            if (sorted.isEmpty()) return 0L
            val clamped = percentile.coerceIn(0, 100)
            if (clamped == 0) return sorted.first()
            val rank = ceil((clamped / 100.0) * sorted.size).toInt().coerceAtLeast(1)
            return sorted[(rank - 1).coerceIn(0, sorted.lastIndex)]
        }
    }
}

object AppObservability {
    val tracker = ObservabilityTracker()
}
