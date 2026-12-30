package com.example.data

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

data class TraceSpanRecord(
    val traceId: String,
    val spanName: String,
    val durationMs: Long,
    val ok: Boolean,
    val timestamp: String,
    val attributes: Map<String, String> = emptyMap()
)

data class ListenerHealthSummary(
    val activeListeners: Int,
    val staleListeners: Int,
    val staleNames: List<String>
)

data class ObservabilityEvent(
    val timestamp: String,
    val operation: String,
    val durationMs: Long,
    val ok: Boolean,
    val slow: Boolean,
    val detail: String,
    val traceId: String = ""
)

data class OperationLatencySummary(
    val operation: String,
    val count: Int,
    val errors: Int,
    val slowCount: Int,
    val p50Ms: Long,
    val p95Ms: Long,
    val p99Ms: Long = p95Ms,
    val maxMs: Long
)

data class ObservabilitySnapshot(
    val totalOps: Int,
    val errorOps: Int,
    val slowOps: Int,
    val p50Ms: Long,
    val p95Ms: Long,
    val p99Ms: Long = p95Ms,
    val slowThresholdMs: Long,
    val operations: List<OperationLatencySummary>,
    val recentEvents: List<ObservabilityEvent>,
    val recentSpans: List<TraceSpanRecord> = emptyList(),
    val openCircuits: List<String>,
    val listenerHealth: ListenerHealthSummary = ListenerHealthSummary(0, 0, emptyList())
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
    private val recentSpans = ArrayDeque<TraceSpanRecord>()
    private val listenerHeartbeats = LinkedHashMap<String, Long>()
    private var spanCounter = 0L
    private var totalOps = 0
    private var errorOps = 0
    private var slowOps = 0

    fun recordListenerHeartbeat(listenerName: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = listenerName.trim().take(64)
        if (clean.isEmpty()) return
        synchronized(lock) {
            listenerHeartbeats[clean] = nowMs
        }
    }

    fun recordSpan(
        spanName: String,
        durationMs: Long,
        ok: Boolean,
        traceId: String = "",
        attributes: Map<String, String> = emptyMap(),
        detail: String = ""
    ): TraceSpanRecord {
        val cleanTrace = traceId.trim().ifBlank { nextTraceId() }
        val cleanSpan = spanName.trim().ifBlank { "erp.op" }.take(64)
        val dur = durationMs.coerceAtLeast(0L)
        val scrubbedAttrs = attributes.entries.take(8).associate { (k, v) ->
            k.take(32) to scrubSecrets(v).take(80)
        }
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val rec = TraceSpanRecord(
            traceId = cleanTrace,
            spanName = cleanSpan,
            durationMs = dur,
            ok = ok,
            timestamp = ts,
            attributes = scrubbedAttrs
        )
        synchronized(lock) {
            recentSpans.addFirst(rec)
            while (recentSpans.size > MAX_EVENTS) {
                recentSpans.removeLast()
            }
        }
        recordOperation(cleanSpan, dur, ok, detail, cleanTrace)
        return rec
    }

    private fun nextTraceId(): String = synchronized(lock) {
        spanCounter += 1
        "gvpl-${System.currentTimeMillis().toString(16)}-${spanCounter.toString(16).padStart(4, '0')}"
    }

    fun recordOperation(
        operation: String,
        durationMs: Long,
        ok: Boolean,
        detail: String = "",
        traceId: String = ""
    ) {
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
                        detail = scrubSecrets(detail),
                        traceId = traceId
                    )
                )
                while (recentEvents.size > MAX_EVENTS) {
                    recentEvents.removeLast()
                }
            }
        }
    }

    fun snapshot(
        openCircuits: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        staleListenerThresholdMs: Long = 120_000L
    ): ObservabilitySnapshot {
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
                    p99Ms = computePercentile(list, 99),
                    maxMs = b.maxMs
                )
            }.sortedByDescending { it.p95Ms }

            val staleNames = listenerHeartbeats.entries
                .filter { (_, lastMs) -> nowMs - lastMs > staleListenerThresholdMs }
                .map { it.key }
                .sorted()

            val allSamples = globalSamples.toList()
            return ObservabilitySnapshot(
                totalOps = totalOps,
                errorOps = errorOps,
                slowOps = slowOps,
                p50Ms = computePercentile(allSamples, 50),
                p95Ms = computePercentile(allSamples, 95),
                p99Ms = computePercentile(allSamples, 99),
                slowThresholdMs = slowThresholdMs,
                operations = opList,
                recentEvents = recentEvents.toList(),
                recentSpans = recentSpans.toList(),
                openCircuits = openCircuits.toList(),
                listenerHealth = ListenerHealthSummary(
                    activeListeners = listenerHeartbeats.size,
                    staleListeners = staleNames.size,
                    staleNames = staleNames
                )
            )
        }
    }

    fun reset() {
        synchronized(lock) {
            buckets.clear()
            globalSamples.clear()
            recentEvents.clear()
            recentSpans.clear()
            listenerHeartbeats.clear()
            totalOps = 0
            errorOps = 0
            slowOps = 0
        }
    }

    companion object {
        const val SLOW_OP_THRESHOLD_MS = 800L
        private const val MAX_SAMPLES = 80
        private const val MAX_EVENTS = 40

        fun scrubSecrets(raw: String): String =
            EnterpriseSecurityGuards.scrubSensitiveSecrets(raw).take(180)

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
