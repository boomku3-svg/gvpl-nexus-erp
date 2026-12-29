package com.example.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class JobPriority(val weight: Int) {
    HIGH(3),
    NORMAL(2),
    LOW(1)
}

enum class BackgroundJobStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class BackgroundJobRecord(
    val id: String,
    val seq: Long,
    val title: String,
    val category: String,
    val priority: JobPriority,
    val status: BackgroundJobStatus,
    val progressPct: Int,
    val detail: String,
    val attempts: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long? = null,
    val error: String? = null
)

class BackgroundJobContext(
    private val cancelledFlag: AtomicBoolean,
    private val onProgress: (Int, String?) -> Unit
) {
    val isCancelled: Boolean get() = cancelledFlag.get()
    fun reportProgress(pct: Int, detail: String? = null) {
        onProgress(pct.coerceIn(0, 100), detail)
    }
    suspend fun yieldTurn() {
        yield()
    }
}

/**
 * Device-local priority background queue (Spark-compatible) for CSV exports,
 * MTC bundle generation, and audit summaries with cancel and retry controls.
 */
class PriorityJobQueue(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    private val seqCounter = AtomicLong(0L)
    private val drainMutex = Mutex()
    private val jobs = ConcurrentHashMap<String, BackgroundJobRecord>()
    private val executors = ConcurrentHashMap<String, suspend (BackgroundJobContext) -> Unit>()
    private val abortFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private val _snapshot = MutableStateFlow<List<BackgroundJobRecord>>(emptyList())
    val jobsFlow: StateFlow<List<BackgroundJobRecord>> = _snapshot.asStateFlow()

    private fun publish() {
        _snapshot.value = jobs.values.sortedWith(
            compareByDescending<BackgroundJobRecord> {
                when (it.status) {
                    BackgroundJobStatus.RUNNING -> 2
                    BackgroundJobStatus.QUEUED -> 1
                    else -> 0
                }
            }.thenByDescending {
                if (it.status == BackgroundJobStatus.QUEUED) it.priority.weight else 0
            }.thenBy { it.seq }
        )
    }

    fun enqueue(
        title: String,
        category: String = "EXPORT",
        priority: JobPriority = JobPriority.NORMAL,
        initialDetail: String = "Queued",
        autoStart: Boolean = true,
        block: suspend (BackgroundJobContext) -> Unit
    ): String {
        val seq = seqCounter.incrementAndGet()
        val id = "job_${System.currentTimeMillis()}_$seq"
        jobs[id] = BackgroundJobRecord(
            id = id,
            seq = seq,
            title = title.trim().ifBlank { "Background Task" },
            category = category.trim().ifBlank { "EXPORT" },
            priority = priority,
            status = BackgroundJobStatus.QUEUED,
            progressPct = 0,
            detail = initialDetail
        )
        executors[id] = block
        pruneDone()
        publish()
        if (autoStart) {
            scope.launch { drain() }
        }
        return id
    }

    fun cancel(jobId: String): Boolean {
        val job = jobs[jobId] ?: return false
        return when (job.status) {
            BackgroundJobStatus.QUEUED -> {
                jobs[jobId] = job.copy(
                    status = BackgroundJobStatus.CANCELLED,
                    detail = "Cancelled before start",
                    completedAtMs = System.currentTimeMillis()
                )
                publish()
                true
            }
            BackgroundJobStatus.RUNNING -> {
                abortFlags[jobId]?.set(true)
                jobs[jobId] = job.copy(detail = "Cancelling...")
                publish()
                true
            }
            else -> false
        }
    }

    fun retry(jobId: String, autoStart: Boolean = true): Boolean {
        val job = jobs[jobId] ?: return false
        if (executors[jobId] == null) return false
        if (job.status != BackgroundJobStatus.FAILED && job.status != BackgroundJobStatus.CANCELLED) return false
        jobs[jobId] = job.copy(
            status = BackgroundJobStatus.QUEUED,
            progressPct = 0,
            detail = "Re-queued for retry",
            error = null,
            completedAtMs = null
        )
        publish()
        if (autoStart) {
            scope.launch { drain() }
        }
        return true
    }

    fun clearFinished() {
        jobs.entries.removeIf {
            val st = it.value.status
            val done = st == BackgroundJobStatus.COMPLETED || st == BackgroundJobStatus.FAILED || st == BackgroundJobStatus.CANCELLED
            if (done) {
                executors.remove(it.key)
                abortFlags.remove(it.key)
            }
            done
        }
        publish()
    }

    private fun pickNextQueued(): BackgroundJobRecord? {
        return jobs.values
            .filter { it.status == BackgroundJobStatus.QUEUED }
            .sortedWith(compareByDescending<BackgroundJobRecord> { it.priority.weight }.thenBy { it.seq })
            .firstOrNull()
    }

    private fun pruneDone() {
        val done = jobs.values
            .filter { it.status == BackgroundJobStatus.COMPLETED || it.status == BackgroundJobStatus.FAILED || it.status == BackgroundJobStatus.CANCELLED }
            .sortedBy { it.completedAtMs ?: it.createdAtMs }
        if (done.size > 25) {
            done.take(done.size - 25).forEach {
                jobs.remove(it.id)
                executors.remove(it.id)
                abortFlags.remove(it.id)
            }
        }
    }

    suspend fun drain() {
        drainMutex.withLock {
            while (true) {
                val next = pickNextQueued() ?: break
                val exec = executors[next.id]
                if (exec == null) {
                    jobs.remove(next.id)
                    continue
                }
                val flag = AtomicBoolean(false)
                abortFlags[next.id] = flag
                jobs[next.id] = next.copy(
                    status = BackgroundJobStatus.RUNNING,
                    attempts = next.attempts + 1,
                    detail = "Running..."
                )
                publish()

                try {
                    val ctx = BackgroundJobContext(flag) { pct, detail ->
                        val curr = jobs[next.id] ?: return@BackgroundJobContext
                        if (curr.status == BackgroundJobStatus.RUNNING) {
                            jobs[next.id] = curr.copy(
                                progressPct = pct,
                                detail = detail ?: curr.detail
                            )
                            publish()
                        }
                    }
                    exec(ctx)
                    val latest = jobs[next.id]
                    if (latest != null) {
                        jobs[next.id] = if (flag.get()) {
                            latest.copy(
                                status = BackgroundJobStatus.CANCELLED,
                                detail = "Cancelled by user",
                                completedAtMs = System.currentTimeMillis()
                            )
                        } else {
                            latest.copy(
                                status = BackgroundJobStatus.COMPLETED,
                                progressPct = 100,
                                detail = if (latest.detail == "Running...") "Completed" else latest.detail,
                                completedAtMs = System.currentTimeMillis()
                            )
                        }
                    }
                } catch (t: Throwable) {
                    val latest = jobs[next.id]
                    if (latest != null) {
                        jobs[next.id] = latest.copy(
                            status = if (flag.get()) BackgroundJobStatus.CANCELLED else BackgroundJobStatus.FAILED,
                            detail = if (flag.get()) "Cancelled" else "Failed",
                            error = if (flag.get()) null else (t.message ?: "Job failed").take(160),
                            completedAtMs = System.currentTimeMillis()
                        )
                    }
                } finally {
                    abortFlags.remove(next.id)
                    pruneDone()
                    publish()
                }
            }
        }
    }
}

object AppJobQueue {
    val shared = PriorityJobQueue()
}
