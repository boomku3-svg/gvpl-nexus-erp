package com.example.data

import kotlinx.coroutines.delay

enum class SagaType(val label: String) {
    GRN_STOCK_PO("GRN -> Stock -> PO"),
    PRODUCTION_STAGE_TRANSITION("Production Stage Transition"),
    DISPATCH_STOCK_SERIAL_GST("Dispatch -> Stock -> Serial -> GST"),
    CLOUD_STORAGE_MIGRATION("Cloud Storage Migration")
}

enum class SagaStatus {
    COMPLETED,
    COMPENSATED_PARKED,
    NEEDS_MANUAL_COMPENSATION,
    RESOLVED
}

data class SagaStep(
    val id: String,
    val label: String,
    val maxRetries: Int = 1,
    val execute: suspend () -> Unit,
    val compensate: suspend () -> Unit
)

data class SagaExecutionRecord(
    val sagaId: String,
    val type: SagaType,
    val referenceId: String,
    val status: SagaStatus,
    val completedSteps: List<String>,
    val compensatedSteps: List<String>,
    val failedStepId: String? = null,
    val errorSummary: String = "",
    val attempts: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class RecoveryQueueSummary(
    val totalParked: Int,
    val needsManualCompensation: Int,
    val compensatedCount: Int,
    val resolvedCount: Int
)

/**
 * Multi-step ERP Saga orchestrator with retry, automatic reverse-order compensation
 * on mid-flight terminal failure, and an Admin Recovery Queue.
 */
class SagaRecoveryEngine(
    private val maxParkedRecords: Int = 100
) {
    private val lock = Any()
    private val recoveryQueue = LinkedHashMap<String, SagaExecutionRecord>()

    suspend fun executeSaga(
        sagaId: String,
        type: SagaType,
        referenceId: String,
        steps: List<SagaStep>,
        retryDelayMs: Long = 0L
    ): SagaExecutionRecord {
        val completed = mutableListOf<SagaStep>()
        var attemptsUsed = 0
        var failedStep: SagaStep? = null
        var failureMessage = ""

        for (step in steps) {
            val allowedAttempts = (step.maxRetries.coerceAtLeast(0)) + 1
            var succeeded = false
            var lastError: Throwable? = null

            for (attempt in 1..allowedAttempts) {
                attemptsUsed += 1
                try {
                    step.execute()
                    succeeded = true
                    break
                } catch (t: Throwable) {
                    lastError = t
                    if (attempt < allowedAttempts && retryDelayMs > 0L) {
                        delay(retryDelayMs * attempt)
                    }
                }
            }

            if (succeeded) {
                completed.add(step)
            } else {
                failedStep = step
                failureMessage = EnterpriseSecurityGuards.scrubSensitiveSecrets(
                    lastError?.message ?: "Step ${step.id} failed"
                ).take(240)
                break
            }
        }

        if (failedStep == null) {
            val record = SagaExecutionRecord(
                sagaId = sagaId,
                type = type,
                referenceId = referenceId,
                status = SagaStatus.COMPLETED,
                completedSteps = completed.map { it.id },
                compensatedSteps = emptyList(),
                attempts = attemptsUsed.coerceAtLeast(1)
            )
            synchronized(lock) {
                recoveryQueue.remove(sagaId)
            }
            return record
        }

        // Compensate prior completed steps in strict reverse order
        val compensatedIds = mutableListOf<String>()
        var compensationFailed = false
        val compErrors = mutableListOf<String>()
        for (prior in completed.asReversed()) {
            try {
                prior.compensate()
                compensatedIds.add(prior.id)
            } catch (t: Throwable) {
                compensationFailed = true
                compErrors.add(
                    "${prior.id}: ${EnterpriseSecurityGuards.scrubSensitiveSecrets(t.message ?: "compensation error").take(100)}"
                )
            }
        }

        val finalStatus = if (compensationFailed) {
            SagaStatus.NEEDS_MANUAL_COMPENSATION
        } else {
            SagaStatus.COMPENSATED_PARKED
        }
        val combinedError = if (compErrors.isEmpty()) {
            failureMessage
        } else {
            "$failureMessage | Compensation errors: ${compErrors.joinToString("; ")}"
        }.take(420)

        val parked = SagaExecutionRecord(
            sagaId = sagaId,
            type = type,
            referenceId = referenceId,
            status = finalStatus,
            completedSteps = completed.map { it.id },
            compensatedSteps = compensatedIds,
            failedStepId = failedStep.id,
            errorSummary = combinedError,
            attempts = attemptsUsed.coerceAtLeast(1)
        )
        parkRecord(parked)
        return parked
    }

    private fun parkRecord(record: SagaExecutionRecord) = synchronized(lock) {
        recoveryQueue[record.sagaId] = record
        while (recoveryQueue.size > maxParkedRecords) {
            val oldestKey = recoveryQueue.keys.firstOrNull() ?: break
            recoveryQueue.remove(oldestKey)
        }
    }

    fun listParkedSagas(includeResolved: Boolean = false): List<SagaExecutionRecord> = synchronized(lock) {
        recoveryQueue.values
            .filter { includeResolved || it.status != SagaStatus.RESOLVED }
            .sortedByDescending { it.updatedAtMs }
    }

    fun markResolved(sagaId: String): Boolean = synchronized(lock) {
        val existing = recoveryQueue[sagaId] ?: return false
        recoveryQueue[sagaId] = existing.copy(
            status = SagaStatus.RESOLVED,
            updatedAtMs = System.currentTimeMillis()
        )
        true
    }

    fun removeFromQueue(sagaId: String): Boolean = synchronized(lock) {
        recoveryQueue.remove(sagaId) != null
    }

    fun summary(): RecoveryQueueSummary = synchronized(lock) {
        val vals = recoveryQueue.values
        val manual = vals.count { it.status == SagaStatus.NEEDS_MANUAL_COMPENSATION }
        val comp = vals.count { it.status == SagaStatus.COMPENSATED_PARKED }
        val res = vals.count { it.status == SagaStatus.RESOLVED }
        RecoveryQueueSummary(
            totalParked = manual + comp,
            needsManualCompensation = manual,
            compensatedCount = comp,
            resolvedCount = res
        )
    }

    fun clearAll() = synchronized(lock) {
        recoveryQueue.clear()
    }
}

object AppSagaRecovery {
    val shared = SagaRecoveryEngine()
}
