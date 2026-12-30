package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.random.Random

enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

class CircuitOpenException(
    val serviceKey: String,
    val retryAfterMs: Long,
    lastError: String = ""
) : IOException(
    "$serviceKey is temporarily paused after repeated failures. Auto-retry in ${(retryAfterMs / 1000L).coerceAtLeast(1L)}s" +
        if (lastError.isNotBlank()) " ($lastError)." else "."
)

class CircuitBreakerRegistry(
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private data class Entry(
        var state: CircuitState = CircuitState.CLOSED,
        var consecutiveFailures: Int = 0,
        var openedAtMs: Long = 0L,
        var lastError: String = ""
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    fun getState(serviceKey: String, cooldownMs: Long = 30_000L): CircuitState {
        val e = entries[serviceKey] ?: return CircuitState.CLOSED
        synchronized(e) {
            if (e.state == CircuitState.OPEN && (nowProvider() - e.openedAtMs) >= cooldownMs) {
                e.state = CircuitState.HALF_OPEN
            }
            return e.state
        }
    }

    fun assertCanRequest(serviceKey: String, cooldownMs: Long = 30_000L) {
        val state = getState(serviceKey, cooldownMs)
        if (state == CircuitState.OPEN) {
            val e = entries[serviceKey]
            val remaining = if (e != null) (cooldownMs - (nowProvider() - e.openedAtMs)).coerceAtLeast(0L) else cooldownMs
            throw CircuitOpenException(serviceKey, remaining, e?.lastError.orEmpty())
        }
    }

    fun recordSuccess(serviceKey: String) {
        entries.remove(serviceKey)
    }

    fun recordFailure(
        serviceKey: String,
        message: String,
        failureThreshold: Int = 3
    ): CircuitState {
        val entry = entries.getOrPut(serviceKey) { Entry() }
        synchronized(entry) {
            entry.consecutiveFailures += 1
            val shouldOpen = entry.state == CircuitState.HALF_OPEN || entry.consecutiveFailures >= failureThreshold
            if (shouldOpen) {
                entry.state = CircuitState.OPEN
                entry.openedAtMs = nowProvider()
            }
            entry.lastError = message.take(120)
            return entry.state
        }
    }

    fun openCircuitsSnapshot(cooldownMs: Long = 30_000L): List<String> {
        val active = mutableListOf<String>()
        for ((key, entry) in entries) {
            val state = getState(key, cooldownMs)
            if (state != CircuitState.CLOSED) {
                val suffix = if (entry.lastError.isNotBlank()) " (${entry.lastError})" else ""
                active.add("$key:$state$suffix")
            }
        }
        return active
    }

    fun reset(serviceKey: String? = null) {
        if (serviceKey == null) entries.clear() else entries.remove(serviceKey)
    }
}

object NetworkResilience {
    val circuitBreaker = CircuitBreakerRegistry()
    val sharedConnectionPool: ConnectionPool by lazy {
        ConnectionPool(12, 5, TimeUnit.MINUTES)
    }
    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
    private val TRANSIENT_CODES = setOf(408, 429, 500, 502, 503, 504)

    suspend fun executeWithBackoffAndCircuit(
        client: OkHttpClient,
        request: Request,
        serviceKey: String,
        maxRetries: Int = 2,
        baseDelayMs: Long = 350L,
        failureThreshold: Int = 3,
        cooldownMs: Long = 30_000L,
        breaker: CircuitBreakerRegistry = circuitBreaker
    ): Response {
        val opName = "http:$serviceKey"
        val startedAt = System.currentTimeMillis()
        try {
            breaker.assertCanRequest(serviceKey, cooldownMs)
        } catch (e: CircuitOpenException) {
            AppObservability.tracker.recordOperation(
                opName,
                System.currentTimeMillis() - startedAt,
                false,
                e.localizedMessage ?: "Circuit open"
            )
            throw e
        }
        var lastError: IOException? = null
        for (attempt in 0..maxRetries) {
            try {
                val resp = client.newCall(request).execute()
                if (resp.code in TRANSIENT_CODES && attempt < maxRetries) {
                    resp.close()
                    val delayMs = (baseDelayMs * 2.0.pow(attempt)).toLong() + Random.nextLong(40L, 180L)
                    delay(delayMs)
                    continue
                }
                if (resp.code >= 500 || resp.code == 429) {
                    breaker.recordFailure(serviceKey, "HTTP ${resp.code}", failureThreshold)
                } else {
                    breaker.recordSuccess(serviceKey)
                }
                AppObservability.tracker.recordOperation(
                    opName,
                    System.currentTimeMillis() - startedAt,
                    resp.isSuccessful,
                    if (resp.isSuccessful) "" else "HTTP ${resp.code}"
                )
                return resp
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxRetries) {
                    val delayMs = (baseDelayMs * 2.0.pow(attempt)).toLong() + Random.nextLong(40L, 180L)
                    delay(delayMs)
                    continue
                }
                val errMsg = e.localizedMessage ?: "Network error"
                breaker.recordFailure(serviceKey, errMsg, failureThreshold)
                AppObservability.tracker.recordOperation(
                    opName,
                    System.currentTimeMillis() - startedAt,
                    false,
                    errMsg
                )
                throw e
            }
        }
        throw lastError ?: IOException("Request to $serviceKey failed after retries")
    }
}
