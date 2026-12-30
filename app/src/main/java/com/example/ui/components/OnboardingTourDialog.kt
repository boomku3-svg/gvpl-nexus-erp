package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ErpDestination
import com.example.data.OnboardingIconKey
import com.example.data.OnboardingTourEngine
import com.example.data.OnboardingTourProfile
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@Composable
fun OnboardingTourDialog(
    profile: OnboardingTourProfile,
    onJumpToDestination: (ErpDestination) -> Unit,
    onSkipOrComplete: () -> Unit
) {
    val t = LocalGvplTheme.current
    val steps = remember(profile) { OnboardingTourEngine.buildTourSteps(profile) }
    var currentIndex by remember(profile) { mutableIntStateOf(0) }
    val step = steps[currentIndex.coerceIn(0, steps.lastIndex)]
    val isFirst = currentIndex == 0
    val isLast = currentIndex == steps.lastIndex

    Dialog(
        onDismissRequest = onSkipOrComplete,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 520.dp)
                .testTag("onboarding_tour_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border),
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.headerSurface)
                        .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ROLE TOUR: ${profile.label.uppercase()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                        Text(
                            text = "Step ${currentIndex + 1} of ${steps.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onSkipOrComplete,
                        modifier = Modifier.testTag("onboarding_close_btn")
                    ) {
                        Icon(
                            imageVector = GvplIcons.CloseX,
                            contentDescription = "Skip onboarding tour",
                            tint = t.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = t.border)

                // Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(t.accentContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconForOnboardingKey(step.iconKey),
                                contentDescription = step.title,
                                tint = t.accentPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            Text(
                                text = step.shortcutHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = t.accentPrimary
                            )
                        }
                    }

                    Text(
                        text = step.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = t.textSecondary
                    )

                    OutlinedButton(
                        onClick = {
                            onJumpToDestination(step.targetDestination)
                            onSkipOrComplete()
                        },
                        modifier = Modifier.testTag("onboarding_jump_btn"),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Icon(
                            imageVector = GvplIcons.ChevronRight,
                            contentDescription = null,
                            tint = t.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = step.actionLabel,
                            color = t.textPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    // Step progress indicators
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        steps.forEachIndexed { idx, _ ->
                            Box(
                                modifier = Modifier
                                    .weight(if (idx == currentIndex) 2f else 1f)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            idx == currentIndex -> t.accentPrimary
                                            idx < currentIndex -> t.accentPrimary.copy(alpha = 0.45f)
                                            else -> t.border
                                        }
                                    )
                            )
                        }
                    }
                }

                HorizontalDivider(color = t.border)

                // Footer Controls (all preserve >= 48dp touch height)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onSkipOrComplete,
                        modifier = Modifier.testTag("onboarding_skip_btn")
                    ) {
                        Text("Skip", color = t.textSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isFirst) {
                            OutlinedButton(
                                onClick = { currentIndex = OnboardingTourEngine.prevStepIndex(currentIndex) },
                                modifier = Modifier.testTag("onboarding_back_btn"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, t.border)
                            ) {
                                Text("Back", color = t.textPrimary)
                            }
                        }
                        Button(
                            onClick = {
                                if (isLast) {
                                    onSkipOrComplete()
                                } else {
                                    currentIndex = OnboardingTourEngine.nextStepIndex(currentIndex, steps.size)
                                }
                            },
                            modifier = Modifier.testTag("onboarding_next_btn"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = t.accentPrimary,
                                contentColor = t.cardSurface
                            )
                        ) {
                            Text(if (isLast) "Finish" else "Next")
                        }
                    }
                }
            }
        }
    }
}

private fun iconForOnboardingKey(key: OnboardingIconKey): ImageVector = when (key) {
    OnboardingIconKey.DASHBOARD -> GvplIcons.Dashboard
    OnboardingIconKey.SHIELD_LOCK -> GvplIcons.ShieldLock
    OnboardingIconKey.STORE -> GvplIcons.Store
    OnboardingIconKey.PRODUCTION -> GvplIcons.Production
    OnboardingIconKey.QUALITY_NDT -> GvplIcons.QualityNdt
    OnboardingIconKey.ACCOUNTS -> GvplIcons.Accounts
    OnboardingIconKey.PURCHASE -> GvplIcons.Purchase
    OnboardingIconKey.PACKING_DISPATCH -> GvplIcons.PackingDispatch
    OnboardingIconKey.QR_SCAN -> GvplIcons.QrScan
    OnboardingIconKey.SEARCH -> GvplIcons.Search
    OnboardingIconKey.BELL_ALERT -> GvplIcons.BellAlert
    OnboardingIconKey.SETTINGS_GEAR -> GvplIcons.SettingsGear
    OnboardingIconKey.AI_ASSISTANT -> GvplIcons.AiAssistant
    OnboardingIconKey.AUDIT_HISTORY -> GvplIcons.AuditHistory
}
