package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.GithubRepoSummary
import com.example.data.NexusAgentEngine
import com.example.data.NexusClarifyRequest
import com.example.data.NexusLanScanResult
import com.example.data.NexusOnlineSearchResult
import com.example.data.NexusPlan
import com.example.data.NexusPlanStatus
import com.example.data.NexusPlanStep
import com.example.data.NexusRiskLevel
import com.example.data.NexusStepKind
import com.example.data.NexusStepStatus
import com.example.data.NexusTvDiagnosticReport
import com.example.data.NexusVaultState
import com.example.data.ResolvedPhoneCandidate
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenBg
import com.example.ui.theme.ForestGreenBorder
import com.example.ui.theme.GvplBlueBorder
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedCrimsonBg
import com.example.ui.theme.MutedCrimsonBorder
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.NeutralBadgeBg
import com.example.ui.theme.NeutralBadgeInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TableHeaderSurface
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WarmAmberBg
import com.example.ui.theme.WarmAmberBorder

@Composable
fun NexusClarifyCard(
    clarify: NexusClarifyRequest,
    onOpenUrl: (String) -> Unit,
    onVerifyGithubToken: suspend (String) -> Result<String>,
    onSubmit: (Map<String, String>) -> Unit
) {
    val values = remember(clarify.id) {
        mutableStateMapOf<String, String>().apply {
            clarify.fields.forEach { put(it.key, it.defaultValue) }
        }
    }
    var showGuide by remember(clarify.id) { mutableStateOf(clarify.guideSteps.isNotEmpty()) }
    var revealSecret by remember(clarify.id) { mutableStateOf(false) }
    var verifying by remember(clarify.id) { mutableStateOf(false) }
    var statusText by remember(clarify.id) { mutableStateOf("") }
    var errorText by remember(clarify.id) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val tokenFieldKey = clarify.fields.firstOrNull {
        it.key.contains("token", ignoreCase = true) || it.type == "password"
    }?.key
    val isGithubCard = clarify.storeKeyTarget == "GITHUB_TOKEN" || tokenFieldKey == "githubToken"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nexus_clarify_card"),
        shape = RoundedCornerShape(10.dp),
        color = GvplBlueContainer,
        border = BorderStroke(1.dp, GvplBlueBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(GvplIcons.HelpBook, contentDescription = "Clarification required", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        clarify.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = DeepCharcoalInk
                    )
                }
                if (clarify.guideSteps.isNotEmpty()) {
                    TextButton(
                        onClick = { showGuide = !showGuide },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (showGuide) "Hide Guide" else "How To Get It", style = MaterialTheme.typography.labelSmall, color = GvplRoyalBlue)
                    }
                }
            }

            Text(clarify.rationale, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)

            if (showGuide && clarify.guideSteps.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CrispCardSurface,
                    border = BorderStroke(1.dp, StructuralBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (clarify.guideTitle.isNotBlank()) {
                            Text(clarify.guideTitle, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DeepCharcoalInk)
                        }
                        clarify.guideSteps.forEachIndexed { idx, step ->
                            Text("${idx + 1}. $step", style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                        }
                        if (clarify.guideUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onOpenUrl(clarify.guideUrl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(GvplIcons.GlobeWorld, contentDescription = "Open guide link", tint = GvplRoyalBlue, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Guide in Browser", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            clarify.fields.forEach { field ->
                val cur = values[field.key].orEmpty()
                val isPassword = field.type == "password"
                OutlinedTextField(
                    value = cur,
                    onValueChange = {
                        values[field.key] = it
                        errorText = ""
                    },
                    label = { Text(if (field.required) "${field.label} *" else field.label) },
                    placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                    supportingText = if (field.helperText.isNotBlank()) {
                        { Text(field.helperText) }
                    } else null,
                    visualTransformation = if (isPassword && !revealSecret) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = if (isPassword) {
                        {
                            IconButton(onClick = { revealSecret = !revealSecret }) {
                                Icon(GvplIcons.KeyLock, contentDescription = "Toggle secret visibility", tint = MutedSlateInk, modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (errorText.isNotBlank()) {
                Text(errorText, style = MaterialTheme.typography.labelSmall, color = MutedCrimson)
            }
            if (statusText.isNotBlank()) {
                Text(statusText, style = MaterialTheme.typography.labelSmall, color = ForestGreen)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val missing = clarify.fields.firstOrNull { it.required && values[it.key].orEmpty().isBlank() }
                        if (missing != null) {
                            errorText = "Please enter ${missing.label}."
                        } else {
                            if (isGithubCard && tokenFieldKey != null) {
                                val fmtErr = NexusAgentEngine.validateGithubTokenFormat(values[tokenFieldKey].orEmpty())
                                if (fmtErr != null) {
                                    errorText = fmtErr
                                    return@Button
                                }
                            }
                            onSubmit(values.toMap())
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nexus_clarify_submit_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Icon(GvplIcons.Check, contentDescription = "Save & continue", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save & Continue")
                }

                if (isGithubCard && tokenFieldKey != null) {
                    OutlinedButton(
                        onClick = {
                            val tok = values[tokenFieldKey].orEmpty().trim()
                            if (tok.isBlank()) {
                                errorText = "Enter a GitHub PAT first."
                                return@OutlinedButton
                            }
                            verifying = true
                            errorText = ""
                            statusText = "Checking token..."
                            scope.launch {
                                try {
                                    val res = onVerifyGithubToken(tok)
                                    res.fold(
                                        onSuccess = { user -> statusText = "Verified as @$user" },
                                        onFailure = { err ->
                                            statusText = ""
                                            errorText = err.message ?: "Verification failed."
                                        }
                                    )
                                } finally {
                                    verifying = false
                                }
                            }
                        },
                        enabled = !verifying,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (verifying) "Checking..." else "Verify Token")
                    }
                }
            }
        }
    }
}

@Composable
fun NexusPlanApprovalCard(
    plan: NexusPlan,
    lanScanResult: NexusLanScanResult?,
    tvDiagnosticReport: NexusTvDiagnosticReport?,
    onToggleStep: (String) -> Unit,
    onEditStepCommand: (String, String) -> Unit,
    onApproveAndRun: () -> Unit,
    onApplySelfHeal: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenTvOnIp: (String, String) -> Unit
) {
    val isRunning = plan.status == NexusPlanStatus.RUNNING || plan.status == NexusPlanStatus.SELF_HEALING
    val hasLanStep = plan.steps.any { it.kind == NexusStepKind.LAN_SCAN && it.status == NexusStepStatus.SUCCEEDED }
    val hasTvStep = plan.steps.any { it.kind == NexusStepKind.TV_DISCOVER || it.kind == NexusStepKind.TV_OPEN_YOUTUBE }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nexus_plan_card"),
        shape = RoundedCornerShape(10.dp),
        color = SlatePaperBg,
        border = BorderStroke(1.dp, StructuralBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        plan.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = DeepCharcoalInk
                    )
                    Text(plan.summary, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk)
                }
                NexusStatusChip(label = plan.status.name.replace('_', ' '), status = plan.status)
            }

            plan.steps.forEachIndexed { idx, step ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CrispCardSurface,
                    border = BorderStroke(
                        1.dp,
                        when (step.status) {
                            NexusStepStatus.FAILED -> MutedCrimsonBorder
                            NexusStepStatus.SUCCEEDED -> ForestGreenBorder
                            NexusStepStatus.RUNNING -> GvplBlueBorder
                            else -> StructuralBorder
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(
                                checked = step.enabled,
                                onCheckedChange = { if (!isRunning) onToggleStep(step.id) },
                                enabled = !isRunning
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${idx + 1}. ${step.title}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = DeepCharcoalInk
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(step.kind.name, style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                    Text("|", style = MaterialTheme.typography.labelSmall, color = StructuralBorder)
                                    Text(
                                        step.risk.name,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = when (step.risk) {
                                            NexusRiskLevel.SAFE -> ForestGreen
                                            NexusRiskLevel.INSTALL, NexusRiskLevel.WRITE -> WarmAmber
                                            NexusRiskLevel.SYSTEM -> MutedCrimson
                                        }
                                    )
                                }
                            }
                            if (step.status == NexusStepStatus.RUNNING) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GvplRoyalBlue)
                            } else {
                                Text(
                                    step.status.name,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = when (step.status) {
                                        NexusStepStatus.SUCCEEDED -> ForestGreen
                                        NexusStepStatus.FAILED -> MutedCrimson
                                        NexusStepStatus.SKIPPED -> MutedSlateInk
                                        else -> GvplRoyalBlue
                                    }
                                )
                            }
                        }

                        if (step.kind == NexusStepKind.CLI_COMMAND || step.command.isNotBlank()) {
                            OutlinedTextField(
                                value = step.command,
                                onValueChange = { if (!isRunning) onEditStepCommand(step.id, it) },
                                label = { Text("Command (Editable)") },
                                singleLine = true,
                                readOnly = isRunning,
                                modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    IconButton(onClick = { onCopyCommand(step.command) }) {
                                        Icon(GvplIcons.CopyDoc, contentDescription = "Copy command", tint = GvplRoyalBlue, modifier = Modifier.size(18.dp))
                                    }
                                }
                            )
                        } else if (step.target.isNotBlank()) {
                            Text(
                                "Target: ${step.target}${if (step.param.isNotBlank()) " (${step.param})" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlateInk
                            )
                        }

                        if (step.outputLog.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF0B1120),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = step.outputLog.takeLast(1800),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFFE2E8F0)
                                    ),
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Inline LAN Device Result Panel + Router Block Helper
            if (hasLanStep && lanScanResult != null && lanScanResult.ok) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CrispCardSurface,
                    border = BorderStroke(1.dp, GvplBlueBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Connected Devices (${lanScanResult.devices.size}) on ${lanScanResult.subnet}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = DeepCharcoalInk
                        )
                        if (lanScanResult.note.isNotBlank()) {
                            Text(lanScanResult.note, style = MaterialTheme.typography.labelSmall, color = WarmAmber)
                        }
                        lanScanResult.devices.take(20).forEach { dev ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${dev.ip} [${dev.role}]",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = DeepCharcoalInk
                                    )
                                    Text(
                                        buildString {
                                            append(dev.vendorHint)
                                            if (dev.mac.isNotBlank()) append(" | ${dev.mac}")
                                            if (dev.openPorts.isNotEmpty()) append(" | Ports: ${dev.openPorts.joinToString(",")}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MutedSlateInk
                                    )
                                }
                                if (dev.role != "THIS_DEVICE" && dev.role != "ROUTER" && lanScanResult.routerAdminUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { onOpenUrl(lanScanResult.routerAdminUrl) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Router Block", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            HorizontalDivider(color = StructuralBorder)
                        }
                    }
                }
            }

            // Inline Smart TV Diagnostic Panel
            if (hasTvStep && tvDiagnosticReport != null && plan.status != NexusPlanStatus.AWAITING_APPROVAL) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (tvDiagnosticReport.ok) ForestGreenBg else WarmAmberBg,
                    border = BorderStroke(1.dp, if (tvDiagnosticReport.ok) ForestGreenBorder else WarmAmberBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (tvDiagnosticReport.ok) "Discovered Smart TVs (${tvDiagnosticReport.tvs.size})" else "Smart TV Auto-Diagnostics",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = DeepCharcoalInk
                        )
                        if (tvDiagnosticReport.ok) {
                            tvDiagnosticReport.tvs.forEach { tv ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tv.friendlyName, style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
                                        Text("${tv.ip} | ${tv.youtubeStatus}", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenTvOnIp(tv.ip, tv.applicationUrl) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Open YouTube", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        } else {
                            Text(tvDiagnosticReport.error, style = MaterialTheme.typography.bodySmall, color = WarmAmber)
                            tvDiagnosticReport.probableCauses.forEach { c ->
                                Text("- $c", style = MaterialTheme.typography.labelSmall, color = DeepCharcoalInk)
                            }
                            tvDiagnosticReport.troubleshootingSteps.forEachIndexed { idx, s ->
                                Text("${idx + 1}. $s", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                            }
                        }
                    }
                }
            }

            // Self-Healing Diagnosis Banner
            val diagnosis = plan.diagnosis
            if (diagnosis != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = WarmAmberBg,
                    border = BorderStroke(1.dp, WarmAmberBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Auto-Diagnosis: ${diagnosis.summary}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = WarmAmber
                        )
                        Text(diagnosis.rootCause, style = MaterialTheme.typography.bodySmall, color = DeepCharcoalInk)
                        if (diagnosis.onlineReferences.isNotEmpty()) {
                            Text("Online References:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DeepCharcoalInk)
                            diagnosis.onlineReferences.take(3).forEach { ref ->
                                TextButton(
                                    onClick = { onOpenUrl(ref.url) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("[${ref.source}] ${ref.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (diagnosis.suggestedFixSteps.isNotEmpty()) {
                            Button(
                                onClick = onApplySelfHeal,
                                enabled = !isRunning,
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = WarmAmber)
                            ) {
                                Icon(GvplIcons.WrenchMaintenance, contentDescription = "Apply auto fix", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Apply Fix & Retry: ${diagnosis.suggestedFixTitle}")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onApproveAndRun,
                    enabled = !isRunning && plan.steps.any { it.enabled },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nexus_plan_approve_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) {
                    Icon(GvplIcons.PlayArrow, contentDescription = "Approve and run plan", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            isRunning -> "Running..."
                            plan.status == NexusPlanStatus.COMPLETED -> "Run Approved Steps Again"
                            else -> "Approve & Run Plan"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NexusStatusChip(label: String, status: NexusPlanStatus) {
    val (bg, fg) = when (status) {
        NexusPlanStatus.AWAITING_APPROVAL -> WarmAmberBg to WarmAmber
        NexusPlanStatus.RUNNING, NexusPlanStatus.SELF_HEALING -> GvplBlueContainer to GvplRoyalBlue
        NexusPlanStatus.COMPLETED -> ForestGreenBg to ForestGreen
        NexusPlanStatus.FAILED -> MutedCrimsonBg to MutedCrimson
    }
    Surface(shape = RoundedCornerShape(12.dp), color = bg) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun NexusDeviceHubDialog(
    vault: NexusVaultState,
    lanScanning: Boolean,
    lanResult: NexusLanScanResult?,
    tvDiscovering: Boolean,
    tvReport: NexusTvDiagnosticReport?,
    repos: List<GithubRepoSummary>,
    onlineResults: List<NexusOnlineSearchResult>,
    searchingOnline: Boolean,
    onDismiss: () -> Unit,
    onVerifyAndSaveGithubToken: suspend (String) -> Result<String>,
    onClearGithubToken: () -> Unit,
    onRefreshRepos: () -> Unit,
    onInspectRepoInChat: (String) -> Unit,
    onRunOnlineSearch: (String) -> Unit,
    onScanLan: () -> Unit,
    onDiscoverTvAndLaunchYoutube: (String) -> Unit,
    onLaunchTvIp: (String, String, String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onResolveContacts: (String) -> List<ResolvedPhoneCandidate>,
    onDialNumber: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenWifiHotspot: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var patInput by remember { mutableStateOf(vault.githubToken) }
    var repoSlugInput by remember { mutableStateOf("") }
    var githubFeedback by remember { mutableStateOf("") }
    var verifyingPat by remember { mutableStateOf(false) }
    var tvSearchQuery by remember { mutableStateOf("") }
    var phoneQuery by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val tabs = listOf("GitHub & Search", "LAN & Smart TV", "Call, Apps & Wi-Fi")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .widthIn(max = 680.dp)
                .heightIn(min = 420.dp, max = 740.dp),
            shape = RoundedCornerShape(12.dp),
            color = CrispCardSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TableHeaderSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Nexus CLI, GitHub & Device Hub", style = MaterialTheme.typography.titleMedium, color = DeepCharcoalInk)
                        Text(
                            "GitHub: ${if (vault.githubUsername.isNotBlank()) "@${vault.githubUsername}" else NexusAgentEngine.maskToken(vault.githubToken)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlateInk
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("nexus_hub_close_btn")
                    ) {
                        Icon(GvplIcons.CloseX, contentDescription = "Close Nexus Hub", tint = DeepCharcoalInk, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider(color = StructuralBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlatePaperBg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEachIndexed { idx, title ->
                        val active = selectedTab == idx
                        Surface(
                            onClick = { selectedTab = idx },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) GvplRoyalBlue else CrispCardSurface,
                            border = BorderStroke(1.dp, if (active) GvplRoyalBlue else StructuralBorder),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (active) CrispCardSurface else DeepCharcoalInk
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = StructuralBorder)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            Text("GitHub Account & Repository Inspector", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            OutlinedTextField(
                                value = patInput,
                                onValueChange = { patInput = it; githubFeedback = "" },
                                label = { Text("GitHub Personal Access Token (Device-Local)") },
                                placeholder = { Text("ghp_... or github_pat_...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        verifyingPat = true
                                        githubFeedback = "Verifying token..."
                                        scope.launch {
                                            try {
                                                val r = onVerifyAndSaveGithubToken(patInput)
                                                githubFeedback = r.fold(
                                                    onSuccess = { "Connected as @$it (saved per-user locally)" },
                                                    onFailure = { it.message ?: "Verification failed" }
                                                )
                                            } finally {
                                                verifyingPat = false
                                            }
                                        }
                                    },
                                    enabled = !verifyingPat && patInput.isNotBlank(),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Text(if (verifyingPat) "Verifying..." else "Verify & Save PAT")
                                }
                                if (vault.githubToken.isNotBlank()) {
                                    OutlinedButton(onClick = onRefreshRepos, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Load My Repos")
                                    }
                                    TextButton(onClick = { patInput = ""; onClearGithubToken() }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Disconnect", color = MutedCrimson)
                                    }
                                }
                            }
                            if (githubFeedback.isNotBlank()) {
                                Text(githubFeedback, style = MaterialTheme.typography.labelSmall, color = GvplRoyalBlue)
                            }
                            OutlinedTextField(
                                value = repoSlugInput,
                                onValueChange = { repoSlugInput = it },
                                label = { Text("Inspect Any GitHub Repo (owner/repo or URL)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    TextButton(
                                        onClick = {
                                            if (repoSlugInput.isNotBlank()) {
                                                onInspectRepoInChat(repoSlugInput)
                                                onDismiss()
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Plan Setup")
                                    }
                                }
                            )
                            if (repos.isNotEmpty()) {
                                repos.take(8).forEach { r ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SlatePaperBg,
                                        border = BorderStroke(1.dp, StructuralBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(r.fullName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DeepCharcoalInk)
                                                Text("${r.language.ifBlank { "Code" }} | ${if (r.isPrivate) "Private" else "Public"}", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onInspectRepoInChat(r.fullName)
                                                    onDismiss()
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Setup")
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = StructuralBorder)
                            Text("Live Online Knowledge Search", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search GitHub, npm, StackOverflow & Web") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { if (searchQuery.isNotBlank()) onRunOnlineSearch(searchQuery) },
                                enabled = !searchingOnline && searchQuery.isNotBlank(),
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                            ) {
                                Icon(GvplIcons.Search, contentDescription = "Search online", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (searchingOnline) "Searching..." else "Search Online")
                            }
                            onlineResults.forEach { res ->
                                Surface(
                                    onClick = { onOpenUrl(res.url) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = SlatePaperBg,
                                    border = BorderStroke(1.dp, StructuralBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("[${res.source}] ${res.title}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = GvplRoyalBlue)
                                        Text(res.snippet, style = MaterialTheme.typography.bodySmall, color = MutedSlateInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        1 -> {
                            Text("Wi-Fi / LAN Connected Devices Scanner", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onScanLan,
                                    enabled = !lanScanning,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Icon(GvplIcons.RefreshSync, contentDescription = "Scan network", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (lanScanning) "Scanning..." else "Scan Network Devices")
                                }
                                val adminUrl = lanResult?.routerAdminUrl.orEmpty()
                                if (adminUrl.isNotBlank()) {
                                    OutlinedButton(onClick = { onOpenUrl(adminUrl) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text("Open Router Admin")
                                    }
                                }
                            }
                            if (lanResult != null) {
                                if (!lanResult.ok) {
                                    Text(lanResult.error, style = MaterialTheme.typography.bodySmall, color = MutedCrimson)
                                } else {
                                    Text("Subnet ${lanResult.subnet} | This Phone: ${lanResult.localIp} | Gateway: ${lanResult.gatewayIp}", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                    if (lanResult.note.isNotBlank()) {
                                        Text(lanResult.note, style = MaterialTheme.typography.labelSmall, color = WarmAmber)
                                    }
                                    lanResult.devices.take(25).forEach { dev ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = SlatePaperBg,
                                            border = BorderStroke(1.dp, StructuralBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("${dev.ip} [${dev.role}]", style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
                                                    Text(
                                                        "${dev.vendorHint}${if (dev.mac.isNotBlank()) " | ${dev.mac}" else ""}${if (dev.openPorts.isNotEmpty()) " | Ports ${dev.openPorts.joinToString(",")}" else ""}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MutedSlateInk
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = StructuralBorder)
                            Text("Smart TV Discovery & YouTube Cast", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            OutlinedTextField(
                                value = tvSearchQuery,
                                onValueChange = { tvSearchQuery = it },
                                label = { Text("Optional YouTube Video / Search Query") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onDiscoverTvAndLaunchYoutube(tvSearchQuery) },
                                enabled = !tvDiscovering,
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                            ) {
                                Icon(GvplIcons.PlayArrow, contentDescription = "Open YouTube on TV", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (tvDiscovering) "Discovering TV..." else "Find Smart TV & Open YouTube")
                            }
                            if (tvReport != null) {
                                if (tvReport.ok) {
                                    tvReport.tvs.forEach { tv ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = ForestGreenBg,
                                            border = BorderStroke(1.dp, ForestGreenBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(tv.friendlyName, style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
                                                    Text("${tv.ip} | ${tv.youtubeStatus}", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                                }
                                                OutlinedButton(
                                                    onClick = { onLaunchTvIp(tv.ip, tv.applicationUrl, tvSearchQuery) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text("Open YouTube")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(tvReport.error, style = MaterialTheme.typography.bodySmall, color = WarmAmber)
                                    tvReport.troubleshootingSteps.forEachIndexed { i, step ->
                                        Text("${i + 1}. $step", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                    }
                                }
                            }
                        }

                        else -> {
                            Text("Call ERP Contact or Direct Number", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            OutlinedTextField(
                                value = phoneQuery,
                                onValueChange = { phoneQuery = it },
                                label = { Text("Employee Name, Party Name, or Phone") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val matches = onResolveContacts(phoneQuery)
                            if (matches.isNotEmpty()) {
                                matches.forEach { c ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SlatePaperBg,
                                        border = BorderStroke(1.dp, StructuralBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(c.name, style = MaterialTheme.typography.labelMedium, color = DeepCharcoalInk)
                                                Text("${c.phone} (${c.source})", style = MaterialTheme.typography.labelSmall, color = MutedSlateInk)
                                            }
                                            Button(
                                                onClick = { onDialNumber(c.phone) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                                            ) {
                                                Icon(GvplIcons.MobilePhone, contentDescription = "Dial number", modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Dial")
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = StructuralBorder)
                            Text("Quick Launch External Apps", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("WhatsApp", "YouTube", "Chrome", "Termux", "Gmail", "Calculator", "Settings").forEach { app ->
                                    OutlinedButton(onClick = { onLaunchApp(app) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text(app)
                                    }
                                }
                            }

                            HorizontalDivider(color = StructuralBorder)
                            Text("Wi-Fi & Hotspot Controls (Guided Android Panels)", style = MaterialTheme.typography.titleSmall, color = DeepCharcoalInk)
                            Text(
                                "Android blocks silent Hotspot password edits or background Wi-Fi toggles by third-party apps. Open native panels directly:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSlateInk
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onOpenWifiHotspot("WIFI_PANEL") },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                                ) {
                                    Text("Wi-Fi Quick Panel")
                                }
                                OutlinedButton(
                                    onClick = { onOpenWifiHotspot("HOTSPOT_SETTINGS") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Hotspot & Tethering Settings")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
