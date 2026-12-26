package com.example.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight client-side rate limiter to prevent burst flooding on high-frequency
 * actions (Team Chat sends, Audit log writes, external API probes).
 */
class ActionRateLimiter(
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private data class BucketState(
        var lastAllowedAtMs: Long = 0L,
        val recentTimestampsMs: ArrayDeque<Long> = ArrayDeque()
    )

    private val buckets = ConcurrentHashMap<String, BucketState>()

    fun tryAcquire(
        key: String,
        minIntervalMs: Long = 400L,
        maxPerWindow: Int = 20,
        windowMs: Long = 60_000L
    ): Boolean {
        val now = nowProvider()
        val bucket = buckets.getOrPut(key) { BucketState() }
        synchronized(bucket) {
            if (minIntervalMs > 0L && bucket.lastAllowedAtMs > 0L && (now - bucket.lastAllowedAtMs) < minIntervalMs) {
                return false
            }
            while (bucket.recentTimestampsMs.isNotEmpty() && (now - bucket.recentTimestampsMs.first()) > windowMs) {
                bucket.recentTimestampsMs.removeFirst()
            }
            if (bucket.recentTimestampsMs.size >= maxPerWindow) {
                return false
            }
            bucket.lastAllowedAtMs = now
            bucket.recentTimestampsMs.addLast(now)
            return true
        }
    }

    fun reset(key: String? = null) {
        if (key == null) buckets.clear() else buckets.remove(key)
    }
}
