package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.AndroidSmokeCheckInput
import com.example.data.AppJobQueue
import com.example.data.AppObservability
import com.example.data.AppSagaRecovery
import com.example.data.BackgroundJobStatus
import com.example.data.CrossSystemReconciliation
import com.example.data.JobPriority
import com.example.data.PreLaunchSmokeChecks
import com.example.data.SmokeCheckResult
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import kotlinx.coroutines.launch

/**
 * Admin-gated Live Reliability Diagnostics, Background Job Queue Progress Card,
 * and Read-Only End-to-End Smoke Check Suite for Android Settings.
 * All interactive elements strictly preserve >= 48.dp touch targets and zero emojis.
 */
@Composable
fun AdminDiagnosticsCard(
    isAdmin: Boolean,
    pinLockEnabled: Boolean,
    pendingSyncCount: Int,
    fromCacheCount: Int,
    syncErrorCount: Int,
    idempotencyDedupedHits: Int,
    idempotencyTracked: Int,
    valveSerials: List<com.example.data.ValveSerialRecord>,
    prcs: List<com.example.data.PrcRecord>,
    outsourceChallans: List<com.example.data.OutsourceChallanRecord>,
    qcRecords: List<com.example.data.QcRecord>,
    onNotify: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val jobs by AppJobQueue.shared.jobsFlow.collectAsStateWithLifecycle()

    var running by remember { mutableStateOf(false) }
    var checks by remember { mutableStateOf<List<SmokeCheckResult>>(emptyList()) }
    var obsSnap by remember { mutableStateOf(AppObservability.tracker.snapshot()) }

    if (!isAdmin) {
        GvplCard {
            Text(
                text = "Admin Reliability Diagnostics",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = t.textPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Restricted to verified Plant Admin accounts.",
                style = MaterialTheme.typography.bodySmall,
                color = t.textSecondary
            )
        }
        return
    }

    val activeJobsCount = remember(jobs) {
        jobs.count { it.status == BackgroundJobStatus.RUNNING || it.status == BackgroundJobStatus.QUEUED }
    }

    GvplCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Admin Live Reliability & Pre-Launch QA",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Latency telemetry, idempotency shield, job queue, and read-only smoke checks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                StatusBadge(
                    label = if (syncErrorCount == 0 && obsSnap.openCircuits.isEmpty()) "NOMINAL" else "ATTENTION",
                    tone = if (syncErrorCount == 0 && obsSnap.openCircuits.isEmpty()) BadgeTone.SUCCESS else BadgeTone.WARNING
                )
            }

            // Live Metrics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = t.pageBackground,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Latency p50 / p95 / p99", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        Text(
                            text = "${obsSnap.p50Ms} / ${obsSnap.p95Ms} / ${obsSnap.p99Ms} ms",
                            style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        Text(
                            text = "${obsSnap.totalOps} ops | ${obsSnap.recentSpans.size} spans | ${obsSnap.errorOps} err",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = t.pageBackground,
                    border = BorderStroke(1.dp, t.border)
                ) {
                    val queueLag = remember(jobs) { AppJobQueue.shared.bulkheadMetrics().maxQueueLagMs }
                    val sagaSum = remember(obsSnap) { AppSagaRecovery.shared.summary() }
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Queue, Lag & Saga Recovery", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        Text(
                            text = "$idempotencyDedupedHits blocked / ${queueLag}ms lag",
                            style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                        Text(
                            text = "$activeJobsCount jobs | ${sagaSum.totalParked} parked sagas | $pendingSyncCount sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                }
            }

            // Synthetic Health Probes Strip
            val probes = remember(obsSnap, pendingSyncCount, syncErrorCount) {
                CrossSystemReconciliation.runSyntheticHealthProbes(
                    obsSnapshot = obsSnap,
                    sagaSummary = AppSagaRecovery.shared.summary(),
                    syncErrorCount = syncErrorCount,
                    pendingSyncCount = pendingSyncCount
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = t.pageBackground,
                border = BorderStroke(1.dp, t.border)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Synthetic Health Probes & Listener Health (${obsSnap.listenerHealth.activeListeners} active / ${obsSnap.listenerHealth.staleListeners} stale)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = t.textMeta
                    )
                    probes.forEach { probe ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = probe.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${probe.status} (${probe.detail})",
                                style = MonoCodeStyle,
                                color = when (probe.status) {
                                    "FAIL" -> t.dangerInk
                                    "WARN" -> t.warningInk
                                    else -> t.accentPrimary
                                }
                            )
                        }
                    }
                }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = !running,
                    onClick = {
                        running = true
                        scope.launch {
                            try {
                                val res = PreLaunchSmokeChecks.run(
                                    AndroidSmokeCheckInput(
                                        valveSerials = valveSerials,
                                        prcs = prcs,
                                        outsourceChallans = outsourceChallans,
                                        qcRecords = qcRecords,
                                        pendingSyncCount = pendingSyncCount,
                                        fromCacheCount = fromCacheCount,
                                        pinLockEnabled = pinLockEnabled,
                                        syncErrorCount = syncErrorCount
                                    )
                                )
                                checks = res
                                obsSnap = AppObservability.tracker.snapshot()
                                val failCount = res.count { it.status == "FAIL" }
                                val warnCount = res.count { it.status == "WARN" }
                                onNotify(
                                    if (failCount > 0) "Smoke checks: $failCount FAIL, $warnCount WARN."
                                    else "All ${res.size} smoke checks completed ($warnCount WARN)."
                                )
                            } finally {
                                running = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("android_run_smoke_checks_btn")
                ) {
                    Text(if (running) "Running..." else "Run Smoke Checks")
                }

                OutlinedButton(
                    onClick = {
                        AppJobQueue.shared.enqueue(
                            title = "Build Scrubbed Readiness Report",
                            category = "DIAGNOSTICS",
                            priority = JobPriority.HIGH
                        ) { ctx ->
                            ctx.reportProgress(30, "Running checks...")
                            val activeChecks = checks.ifEmpty {
                                PreLaunchSmokeChecks.run(
                                    AndroidSmokeCheckInput(
                                        valveSerials = valveSerials,
                                        prcs = prcs,
                                        outsourceChallans = outsourceChallans,
                                        qcRecords = qcRecords,
                                        pendingSyncCount = pendingSyncCount,
                                        fromCacheCount = fromCacheCount,
                                        pinLockEnabled = pinLockEnabled,
                                        syncErrorCount = syncErrorCount
                                    )
                                ).also { checks = it }
                            }
                            ctx.reportProgress(75, "Formatting JSON...")
                            val report = PreLaunchSmokeChecks.buildScrubbedReport(
                                appVersion = BuildConfig.VERSION_NAME,
                                observability = AppObservability.tracker.snapshot(),
                                idempotencySummary = com.example.data.IdempotencySummary(
                                    totalTracked = idempotencyTracked,
                                    inFlightCount = 0,
                                    succeededCount = idempotencyTracked,
                                    failedCount = 0,
                                    dedupedHits = idempotencyDedupedHits,
                                    recentEntries = emptyList()
                                ),
                                pendingSyncCount = pendingSyncCount,
                                fromCacheCount = fromCacheCount,
                                checks = activeChecks
                            )
                            val json = PreLaunchSmokeChecks.exportReportJson(report)
                            clipboard.setText(AnnotatedString(json))
                            ctx.reportProgress(100, "Copied scrubbed JSON")
                            onNotify("Readiness report copied to clipboard (secrets scrubbed).")
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("android_copy_readiness_btn")
                ) {
                    Text("Copy Readiness JSON")
                }
            }

            // Priority Queue Progress Card (visible whenever jobs exist)
            if (jobs.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Background Priority Queue (${jobs.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    Text(
                        text = "Clear Done",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.accentPrimary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { AppJobQueue.shared.clearFinished() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                jobs.take(5).forEach { job ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = t.pageBackground,
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "[${job.priority.name}] ${job.title}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusBadge(
                                    label = job.status.name,
                                    tone = when (job.status) {
                                        BackgroundJobStatus.COMPLETED -> BadgeTone.SUCCESS
                                        BackgroundJobStatus.FAILED -> BadgeTone.DANGER
                                        BackgroundJobStatus.CANCELLED -> BadgeTone.WARNING
                                        else -> BadgeTone.INFO
                                    }
                                )
                            }
                            LinearProgressIndicator(
                                progress = { job.progressPct / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = t.accentPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${job.detail} (${job.progressPct}%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.textSecondary
                                )
                                if (job.status == BackgroundJobStatus.QUEUED || job.status == BackgroundJobStatus.RUNNING) {
                                    OutlinedButton(
                                        onClick = { AppJobQueue.shared.cancel(job.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Cancel", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else if (job.status == BackgroundJobStatus.FAILED || job.status == BackgroundJobStatus.CANCELLED) {
                                    OutlinedButton(
                                        onClick = { AppJobQueue.shared.retry(job.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Retry", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Smoke Check Results List
            if (checks.isNotEmpty()) {
                HorizontalDivider(color = t.border)
                Text(
                    text = "Smoke-Check Results (${checks.size})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary
                )
                checks.forEach { c ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = t.pageBackground,
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = c.name,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = t.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusBadge(
                                    label = c.status,
                                    tone = when (c.status) {
                                        "PASS" -> BadgeTone.SUCCESS
                                        "WARN" -> BadgeTone.WARNING
                                        else -> BadgeTone.DANGER
                                    }
                                )
                            }
                            Text(
                                text = c.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            if (c.status != "PASS") {
                                Text(
                                    text = "Action: ${c.remediation}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = t.warningInk
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
