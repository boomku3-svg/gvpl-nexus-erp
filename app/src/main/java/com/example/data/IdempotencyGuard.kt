package com.example.data

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/**
 * Deduplicates simultaneous in-flight writes and rapid double-tap retries within a short window
 * so double clicks never create duplicate GRNs, Stock Issues, Challans, or Invoices.
 */
class WriteIdempotencyGuard(
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private data class CompletedEntry(val docId: String, val completedAtMs: Long)

    private val lock = Any()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Result<String>>>()
    private val recentCompleted = ConcurrentHashMap<String, CompletedEntry>()

    suspend fun runDeduped(
        key: String,
        windowMs: Long = 1500L,
        block: suspend () -> Result<String>
    ): Result<String> {
        val existingInFlight: CompletableDeferred<Result<String>>?
        val newlyCreated: CompletableDeferred<Result<String>>
        synchronized(lock) {
            val now = nowProvider()
            recentCompleted.entries.removeIf { (now - it.value.completedAtMs) > windowMs }
            val recent = recentCompleted[key]
            if (recent != null && (now - recent.completedAtMs) <= windowMs) {
                return Result.success(recent.docId)
            }
            existingInFlight = inFlight[key]
            if (existingInFlight != null) {
                newlyCreated = existingInFlight
            } else {
                newlyCreated = CompletableDeferred()
                inFlight[key] = newlyCreated
            }
        }
        if (existingInFlight != null) {
            return existingInFlight.await()
        }
        return try {
            val result = block()
            if (result.isSuccess) {
                val docId = result.getOrNull().orEmpty()
                if (docId.isNotBlank()) {
                    recentCompleted[key] = CompletedEntry(docId, nowProvider())
                }
            }
            newlyCreated.complete(result)
            result
        } catch (t: Throwable) {
            val fail = Result.failure<String>(t)
            newlyCreated.complete(fail)
            throw t
        } finally {
            inFlight.remove(key)
        }
    }

    fun clear() {
        inFlight.clear()
        recentCompleted.clear()
    }
}

fun buildAndroidWriteFingerprint(collectionName: String, docId: String?, data: Map<String, Any?>): String {
    val joined = buildString {
        append(collectionName).append('|').append(docId ?: "NEW")
        data.keys.sorted().forEach { k ->
            if (k != "updatedAt" && k != "createdAt" && k != "memberUids") {
                append('|').append(k).append('=').append(data[k]?.toString()?.take(120).orEmpty())
            }
        }
    }
    var hash = 2166136261L
    for (ch in joined) {
        hash = hash xor ch.code.toLong()
        hash *= 16777619L
    }
    return "$collectionName:${docId ?: "NEW"}:${java.lang.Long.toHexString(hash and 0xFFFFFFFFL)}"
}
