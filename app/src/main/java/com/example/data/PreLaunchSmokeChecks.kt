package com.example.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SmokeCheckStatus {
    PASS,
    WARN,
    FAIL
}

data class SmokeCheckResult(
    val id: String,
    val category: String,
    val name: String,
    val status: String,
    val summary: String,
    val remediation: String,
    val durationMs: Long
)

data class ReadinessMetricsSnapshot(
    val p50Ms: Long,
    val p95Ms: Long,
    val totalOps: Int,
    val slowOps: Int,
    val errorOps: Int,
    val openCircuits: List<String>,
    val idempotencyTracked: Int,
    val idempotencyDedupedHits: Int,
    val idempotencyFailedCount: Int,
    val pendingSyncCount: Int,
    val fromCacheCount: Int
)

data class ReadinessReportSnapshot(
    val generatedAtIso: String,
    val platform: String = "ANDROID",
    val appVersion: String,
    val overallStatus: String,
    val metrics: ReadinessMetricsSnapshot,
    val checks: List<SmokeCheckResult>
)

data class AndroidSmokeCheckInput(
    val valveSerials: List<ValveSerialRecord>,
    val prcs: List<PrcRecord>,
    val outsourceChallans: List<OutsourceChallanRecord>,
    val qcRecords: List<QcRecord>,
    val pendingSyncCount: Int,
    val fromCacheCount: Int,
    val pinLockEnabled: Boolean,
    val syncErrorCount: Int
)

/**
 * Non-destructive, read-only end-to-end reliability & data invariant checks for Android Admin panel.
 */
object PreLaunchSmokeChecks {

    private fun jsonStr(value: String): String {
        val sb = StringBuilder(value.length + 2).append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format(Locale.US, "\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }

    private fun isVoidSerial(s: ValveSerialRecord): Boolean {
        val remarkUpper = s.remark.uppercase(Locale.US)
        return s.serialMode.equals("NONE", true) ||
            remarkUpper.contains("VOID") ||
            remarkUpper.contains("CANCELLED")
    }

    suspend fun run(input: AndroidSmokeCheckInput): List<SmokeCheckResult> {
        val results = mutableListOf<SmokeCheckResult>()

        // 1. Active Valve Serial Uniqueness
        run {
            val t0 = System.currentTimeMillis()
            val seen = LinkedHashMap<String, Int>()
            val dupes = mutableListOf<String>()
            for (s in input.valveSerials) {
                if (isVoidSerial(s)) continue
                val key = s.serialNo.trim().uppercase(Locale.US)
                if (key.isEmpty()) continue
                val count = (seen[key] ?: 0) + 1
                seen[key] = count
                if (count == 2) dupes += key
            }
            results += SmokeCheckResult(
                id = "smoke_serial_uniqueness",
                category = "INTEGRITY",
                name = "Active Valve Serial Uniqueness",
                status = if (dupes.isNotEmpty()) SmokeCheckStatus.FAIL.name else SmokeCheckStatus.PASS.name,
                summary = if (dupes.isNotEmpty()) {
                    "${dupes.size} duplicate active serial(s): ${dupes.take(5).joinToString(", ")}"
                } else {
                    "Verified ${seen.size} unique active valve serial numbers (void/cancelled ignored)."
                },
                remediation = if (dupes.isNotEmpty()) {
                    "Open Quality -> Valve Serials and void or reassign duplicates before dispatch."
                } else "No action required.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        // 2. PRC / Vendor DC / QC Link Integrity
        run {
            val t0 = System.currentTimeMillis()
            val prcSet = input.prcs.mapNotNull { it.prcNo.trim().uppercase(Locale.US).takeIf { p -> p.isNotEmpty() } }.toSet()
            val brokenQc = if (prcSet.isEmpty()) 0 else input.qcRecords.count { q ->
                val p = q.prcNo.trim().uppercase(Locale.US)
                p.isNotEmpty() && p !in prcSet
            }
            val incompleteDc = input.outsourceChallans.count { it.vendorName.isBlank() || it.processName.isBlank() }
            val issues = brokenQc + incompleteDc
            results += SmokeCheckResult(
                id = "smoke_trace_links",
                category = "INTEGRITY",
                name = "PRC, Vendor DC & QC Link Integrity",
                status = if (issues > 0) SmokeCheckStatus.WARN.name else SmokeCheckStatus.PASS.name,
                summary = if (issues > 0) {
                    "$brokenQc QC link(s) to missing/archived PRCs and $incompleteDc DC(s) missing vendor/process."
                } else {
                    "All ${input.qcRecords.size} QC records and ${input.outsourceChallans.size} DCs have valid links."
                },
                remediation = if (issues > 0) "Review Auto-Fix Scan or complete Vendor/Process fields." else "No action required.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        // 3. Persistent Idempotency Deduplication Self-Test (isolated)
        run {
            val t0 = System.currentTimeMillis()
            val isolated = WriteIdempotencyGuard(nowProvider = { 1_700_000_000_000L })
            var execCount = 0
            val r1 = isolated.runWithRetry("smoke_key", 60_000L) {
                execCount += 1
                Result.success("doc_smoke_1")
            }
            val r2 = isolated.runWithRetry("smoke_key", 60_000L) {
                execCount += 1
                Result.success("doc_smoke_2")
            }
            val ok = execCount == 1 && r1.getOrNull() == "doc_smoke_1" && r2.getOrNull() == "doc_smoke_1" && isolated.getSummary().dedupedHits == 1
            results += SmokeCheckResult(
                id = "smoke_idempotency",
                category = "RELIABILITY",
                name = "Persistent Idempotency Deduplication",
                status = if (ok) SmokeCheckStatus.PASS.name else SmokeCheckStatus.FAIL.name,
                summary = if (ok) {
                    "Repeated identical write returned original ID in 1 network execution."
                } else {
                    "Idempotency guard failed deduplication self-test."
                },
                remediation = if (ok) "No action required." else "Inspect WriteIdempotencyGuard before launch.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        // 4. Priority Background Queue Ordering Self-Test (isolated)
        run {
            val t0 = System.currentTimeMillis()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val queue = PriorityJobQueue(scope)
            val order = mutableListOf<String>()
            queue.enqueue("Low", priority = JobPriority.LOW, autoStart = false) { order += "LOW" }
            queue.enqueue("High", priority = JobPriority.HIGH, autoStart = false) { order += "HIGH" }
            queue.enqueue("Normal", priority = JobPriority.NORMAL, autoStart = false) { order += "NORMAL" }
            queue.drain()
            val ok = order == listOf("HIGH", "NORMAL", "LOW")
            results += SmokeCheckResult(
                id = "smoke_priority_queue",
                category = "RELIABILITY",
                name = "Priority Background Job Ordering",
                status = if (ok) SmokeCheckStatus.PASS.name else SmokeCheckStatus.FAIL.name,
                summary = if (ok) {
                    "Verified strict HIGH -> NORMAL -> LOW background scheduling."
                } else {
                    "Unexpected job order: ${order.joinToString(",")}"
                },
                remediation = if (ok) "No action required." else "Inspect PriorityJobQueue comparator.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        // 5. Spark Quota Guard & Sync Listeners
        run {
            val t0 = System.currentTimeMillis()
            val quotaOk = Phase2PerfDefaults.ARCHIVE_AFTER_DISPATCH_DAYS == 30 && Phase2PerfDefaults.TABLE_PAGE_SIZE == 50
            val status = when {
                !quotaOk -> SmokeCheckStatus.FAIL
                input.syncErrorCount > 0 || input.pendingSyncCount > 15 -> SmokeCheckStatus.WARN
                else -> SmokeCheckStatus.PASS
            }
            results += SmokeCheckResult(
                id = "smoke_quota_sync",
                category = "QUOTA",
                name = "Spark Quota Guard & Listener Health",
                status = status.name,
                summary = if (input.syncErrorCount > 0) {
                    "${input.syncErrorCount} sync error(s), ${input.pendingSyncCount} pending write(s), ${input.fromCacheCount} cached collections."
                } else {
                    "Quota guards active (50 rows/page, 30d archive). ${input.pendingSyncCount} pending writes."
                },
                remediation = if (input.syncErrorCount > 0) {
                    "Review Firestore security rules & indexes deployment."
                } else "Ensure firestore.indexes.json is deployed before rollout.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        // 6. PIN & Security Readiness
        run {
            val t0 = System.currentTimeMillis()
            val weakBlocked = AppSettingsEngine.isWeakPin("1234") && AppSettingsEngine.isWeakPin("0000")
            val status = when {
                !weakBlocked -> SmokeCheckStatus.FAIL
                !input.pinLockEnabled -> SmokeCheckStatus.WARN
                else -> SmokeCheckStatus.PASS
            }
            results += SmokeCheckResult(
                id = "smoke_security",
                category = "SECURITY",
                name = "PIN Policy & Hardened Lock Check",
                status = status.name,
                summary = when {
                    !weakBlocked -> "Weak PIN blocklist check failed."
                    input.pinLockEnabled -> "Weak-PIN blocklist and hardened PIN lock active."
                    else -> "Hardened PIN policy verified; PIN lock is currently OFF."
                },
                remediation = if (!input.pinLockEnabled) {
                    "Enable Security PIN in Settings -> Security & PIN for Admin/Checker devices."
                } else "Confirm GitHub Actions encrypted backup secrets are active.",
                durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            )
        }

        return results
    }

    fun buildScrubbedReport(
        appVersion: String,
        observability: ObservabilitySnapshot,
        idempotencySummary: IdempotencySummary,
        pendingSyncCount: Int,
        fromCacheCount: Int,
        checks: List<SmokeCheckResult>
    ): ReadinessReportSnapshot {
        val hasFail = checks.any { it.status == SmokeCheckStatus.FAIL.name }
        val hasWarn = checks.any { it.status == SmokeCheckStatus.WARN.name }
        val overall = when {
            hasFail -> SmokeCheckStatus.FAIL.name
            hasWarn -> SmokeCheckStatus.WARN.name
            else -> SmokeCheckStatus.PASS.name
        }
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        return ReadinessReportSnapshot(
            generatedAtIso = iso,
            platform = "ANDROID",
            appVersion = appVersion,
            overallStatus = overall,
            metrics = ReadinessMetricsSnapshot(
                p50Ms = observability.p50Ms,
                p95Ms = observability.p95Ms,
                totalOps = observability.totalOps,
                slowOps = observability.slowOps,
                errorOps = observability.errorOps,
                openCircuits = observability.openCircuits.map { ObservabilityTracker.scrubSecrets(it) },
                idempotencyTracked = idempotencySummary.totalTracked,
                idempotencyDedupedHits = idempotencySummary.dedupedHits,
                idempotencyFailedCount = idempotencySummary.failedCount,
                pendingSyncCount = pendingSyncCount,
                fromCacheCount = fromCacheCount
            ),
            checks = checks.map { c ->
                c.copy(
                    summary = ObservabilityTracker.scrubSecrets(c.summary),
                    remediation = ObservabilityTracker.scrubSecrets(c.remediation)
                )
            }
        )
    }

    fun exportReportJson(report: ReadinessReportSnapshot): String = buildString {
        val m = report.metrics
        appendLine("{")
        appendLine("  \"generatedAtIso\": ${jsonStr(report.generatedAtIso)},")
        appendLine("  \"platform\": ${jsonStr(report.platform)},")
        appendLine("  \"appVersion\": ${jsonStr(report.appVersion)},")
        appendLine("  \"overallStatus\": ${jsonStr(report.overallStatus)},")
        appendLine("  \"metrics\": {")
        appendLine("    \"p50Ms\": ${m.p50Ms},")
        appendLine("    \"p95Ms\": ${m.p95Ms},")
        appendLine("    \"totalOps\": ${m.totalOps},")
        appendLine("    \"slowOps\": ${m.slowOps},")
        appendLine("    \"errorOps\": ${m.errorOps},")
        appendLine("    \"openCircuits\": [${m.openCircuits.joinToString(", ") { jsonStr(it) }}],")
        appendLine("    \"idempotencyTracked\": ${m.idempotencyTracked},")
        appendLine("    \"idempotencyDedupedHits\": ${m.idempotencyDedupedHits},")
        appendLine("    \"idempotencyFailedCount\": ${m.idempotencyFailedCount},")
        appendLine("    \"pendingSyncCount\": ${m.pendingSyncCount},")
        appendLine("    \"fromCacheCount\": ${m.fromCacheCount}")
        appendLine("  },")
        appendLine("  \"checks\": [")
        report.checks.forEachIndexed { idx, c ->
            val comma = if (idx < report.checks.lastIndex) "," else ""
            appendLine("    {")
            appendLine("      \"id\": ${jsonStr(c.id)},")
            appendLine("      \"category\": ${jsonStr(c.category)},")
            appendLine("      \"name\": ${jsonStr(c.name)},")
            appendLine("      \"status\": ${jsonStr(c.status)},")
            appendLine("      \"summary\": ${jsonStr(c.summary)},")
            appendLine("      \"remediation\": ${jsonStr(c.remediation)},")
            appendLine("      \"durationMs\": ${c.durationMs}")
            appendLine("    }$comma")
        }
        appendLine("  ]")
        append("}")
    }
}
