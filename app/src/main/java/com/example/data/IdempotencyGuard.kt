package com.example.data

import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class IdempotencyStatus {
    PENDING,
    RETRYING,
    SUCCEEDED,
    DEDUPLICATED,
    FAILED
}

data class IdempotencyLedgerEntry(
    val key: String,
    val targetId: String,
    val status: IdempotencyStatus,
    val attempts: Int,
    val updatedAtMs: Long,
    val lastError: String? = null
)

data class IdempotencySummary(
    val totalTracked: Int,
    val inFlightCount: Int,
    val succeededCount: Int,
    val failedCount: Int,
    val dedupedHits: Int,
    val recentEntries: List<IdempotencyLedgerEntry>
)

interface IdempotencyLedgerStore {
    fun loadAll(): List<IdempotencyLedgerEntry>
    fun saveAll(entries: List<IdempotencyLedgerEntry>)
    fun clear()
}

class InMemoryIdempotencyLedgerStore : IdempotencyLedgerStore {
    private var snapshot: List<IdempotencyLedgerEntry> = emptyList()
    override fun loadAll(): List<IdempotencyLedgerEntry> = snapshot
    override fun saveAll(entries: List<IdempotencyLedgerEntry>) {
        snapshot = entries.toList()
    }
    override fun clear() {
        snapshot = emptyList()
    }
}

/**
 * Deduplicates simultaneous in-flight writes and rapid retries with bounded ledger state
 * so flaky factory Wi-Fi or double taps never create duplicate GRNs, Valve Serials, DCs, or Dispatches.
 */
class WriteIdempotencyGuard(
    private val store: IdempotencyLedgerStore = InMemoryIdempotencyLedgerStore(),
    private val maxEntries: Int = 200,
    private val ttlMs: Long = 24L * 60L * 60L * 1000L,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Result<String>>>()
    private val entries = ConcurrentHashMap<String, IdempotencyLedgerEntry>()
    private val dedupedHits = AtomicInteger(0)

    init {
        val now = nowProvider()
        store.loadAll().forEach { entry ->
            if ((now - entry.updatedAtMs) <= ttlMs) {
                val safeStatus = if (entry.status == IdempotencyStatus.PENDING || entry.status == IdempotencyStatus.RETRYING) {
                    IdempotencyStatus.FAILED
                } else {
                    entry.status
                }
                entries[entry.key] = entry.copy(status = safeStatus)
            }
        }
        enforceCapLocked()
    }

    private fun enforceCapLocked() {
        val cutoff = nowProvider() - ttlMs
        entries.entries.removeIf { it.value.updatedAtMs < cutoff }
        if (entries.size > maxEntries) {
            val sorted = entries.values.sortedBy { it.updatedAtMs }
            val excess = entries.size - maxEntries
            for (i in 0 until excess) {
                entries.remove(sorted[i].key)
            }
        }
        store.saveAll(entries.values.sortedByDescending { it.updatedAtMs }.take(maxEntries))
    }

    suspend fun runDeduped(
        key: String,
        windowMs: Long = 1500L,
        block: suspend () -> Result<String>
    ): Result<String> = runWithRetry(key = key, windowMs = windowMs, maxRetries = 0, block = block)

    suspend fun runWithRetry(
        key: String,
        windowMs: Long = 1500L,
        maxRetries: Int = 0,
        onStatus: ((IdempotencyStatus, Int) -> Unit)? = null,
        block: suspend () -> Result<String>
    ): Result<String> {
        val existingInFlight: CompletableDeferred<Result<String>>?
        val newlyCreated: CompletableDeferred<Result<String>>
        synchronized(lock) {
            val now = nowProvider()
            val recent = entries[key]
            if (recent != null &&
                (recent.status == IdempotencyStatus.SUCCEEDED || recent.status == IdempotencyStatus.DEDUPLICATED) &&
                recent.targetId.isNotBlank() &&
                (now - recent.updatedAtMs) <= windowMs
            ) {
                dedupedHits.incrementAndGet()
                entries[key] = recent.copy(status = IdempotencyStatus.DEDUPLICATED, updatedAtMs = now)
                enforceCapLocked()
                onStatus?.invoke(IdempotencyStatus.DEDUPLICATED, recent.attempts)
                return Result.success(recent.targetId)
            }
            existingInFlight = inFlight[key]
            if (existingInFlight != null) {
                dedupedHits.incrementAndGet()
                onStatus?.invoke(IdempotencyStatus.DEDUPLICATED, 1)
                newlyCreated = existingInFlight
            } else {
                newlyCreated = CompletableDeferred()
                inFlight[key] = newlyCreated
            }
        }
        if (existingInFlight != null) {
            return existingInFlight.await()
        }

        val cappedRetries = maxRetries.coerceIn(0, 3)
        var attempts = 0
        return try {
            var finalResult: Result<String> = Result.failure(IllegalStateException("Unstarted"))
            while (attempts <= cappedRetries) {
                attempts += 1
                val stepStatus = if (attempts == 1) IdempotencyStatus.PENDING else IdempotencyStatus.RETRYING
                synchronized(lock) {
                    entries[key] = IdempotencyLedgerEntry(
                        key = key,
                        targetId = "",
                        status = stepStatus,
                        attempts = attempts,
                        updatedAtMs = nowProvider()
                    )
                }
                onStatus?.invoke(stepStatus, attempts)

                val result = block()
                if (result.isSuccess) {
                    val docId = result.getOrNull().orEmpty()
                    synchronized(lock) {
                        if (docId.isNotBlank()) {
                            entries[key] = IdempotencyLedgerEntry(
                                key = key,
                                targetId = docId,
                                status = IdempotencyStatus.SUCCEEDED,
                                attempts = attempts,
                                updatedAtMs = nowProvider()
                            )
                            enforceCapLocked()
                        }
                    }
                    onStatus?.invoke(IdempotencyStatus.SUCCEEDED, attempts)
                    finalResult = result
                    break
                } else {
                    finalResult = result
                    if (attempts > cappedRetries) {
                        val errMsg = result.exceptionOrNull()?.message?.take(140) ?: "Write failed"
                        synchronized(lock) {
                            entries[key] = IdempotencyLedgerEntry(
                                key = key,
                                targetId = "",
                                status = IdempotencyStatus.FAILED,
                                attempts = attempts,
                                updatedAtMs = nowProvider(),
                                lastError = errMsg
                            )
                            enforceCapLocked()
                        }
                        onStatus?.invoke(IdempotencyStatus.FAILED, attempts)
                    }
                }
            }
            newlyCreated.complete(finalResult)
            finalResult
        } catch (t: Throwable) {
            synchronized(lock) {
                entries[key] = IdempotencyLedgerEntry(
                    key = key,
                    targetId = "",
                    status = IdempotencyStatus.FAILED,
                    attempts = attempts.coerceAtLeast(1),
                    updatedAtMs = nowProvider(),
                    lastError = t.message?.take(140) ?: "Exception"
                )
                enforceCapLocked()
            }
            onStatus?.invoke(IdempotencyStatus.FAILED, attempts.coerceAtLeast(1))
            val fail = Result.failure<String>(t)
            newlyCreated.complete(fail)
            throw t
        } finally {
            inFlight.remove(key)
        }
    }

    fun getEntry(key: String): IdempotencyLedgerEntry? = entries[key]

    fun clearFailed(key: String) {
        synchronized(lock) {
            if (entries[key]?.status == IdempotencyStatus.FAILED) {
                entries.remove(key)
                enforceCapLocked()
            }
        }
    }

    fun getSummary(): IdempotencySummary = synchronized(lock) {
        val list = entries.values.sortedByDescending { it.updatedAtMs }
        IdempotencySummary(
            totalTracked = list.size,
            inFlightCount = inFlight.size,
            succeededCount = list.count { it.status == IdempotencyStatus.SUCCEEDED || it.status == IdempotencyStatus.DEDUPLICATED },
            failedCount = list.count { it.status == IdempotencyStatus.FAILED },
            dedupedHits = dedupedHits.get(),
            recentEntries = list.take(15)
        )
    }

    fun clear() {
        synchronized(lock) {
            inFlight.clear()
            entries.clear()
            dedupedHits.set(0)
            store.clear()
        }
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
