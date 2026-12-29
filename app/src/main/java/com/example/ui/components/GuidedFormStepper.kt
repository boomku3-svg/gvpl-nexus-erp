package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGvplTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FormStepSpec(
    val id: String,
    val label: String,
    val description: String = "",
    val errorCount: Int = 0,
    val completed: Boolean = false
)

/**
 * Compact horizontal guided step bar for long Android ERP forms.
 * Keeps all fields reachable via direct step jumps and enforces >= 48.dp touch targets.
 */
@Composable
fun GuidedFormStepper(
    steps: List<FormStepSpec>,
    activeStep: Int,
    onStepSelected: (Int) -> Unit,
    lastSavedAtMillis: Long = 0L,
    modifier: Modifier = Modifier
) {
    val t = LocalGvplTheme.current
    val safeActive = activeStep.coerceIn(0, (steps.size - 1).coerceAtLeast(0))

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("guided_form_stepper"),
        shape = RoundedCornerShape(8.dp),
        color = t.pageBackground,
        border = BorderStroke(1.dp, t.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                steps.forEachIndexed { idx, step ->
                    val isActive = idx == safeActive
                    val hasErr = step.errorCount > 0
                    val isDone = step.completed && !hasErr && !isActive

                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onStepSelected(idx) }
                            .testTag("form_step_chip_$idx"),
                        shape = RoundedCornerShape(6.dp),
                        color = when {
                            isActive -> t.accentPrimary
                            hasErr -> t.dangerBg
                            isDone -> t.successBg
                            else -> t.cardSurface
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                isActive -> t.accentPrimary
                                hasErr -> t.dangerBorder
                                isDone -> t.successBorder
                                else -> t.border
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isActive -> t.cardSurface.copy(alpha = 0.25f)
                                            hasErr -> t.dangerInk
                                            isDone -> t.successInk
                                            else -> t.pageBackground
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (hasErr) "!" else "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isActive || hasErr || isDone) t.cardSurface else t.textSecondary
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = step.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = when {
                                    isActive -> t.cardSurface
                                    hasErr -> t.dangerInk
                                    isDone -> t.successInk
                                    else -> t.textPrimary
                                }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val active = steps.getOrNull(safeActive)
                Text(
                    text = if (active?.description.isNullOrBlank()) {
                        "Step ${safeActive + 1} of ${steps.size}"
                    } else {
                        "Step ${safeActive + 1}/${steps.size}: ${active?.description}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                if (lastSavedAtMillis > 0L) {
                    val timeLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date(lastSavedAtMillis))
                    StatusBadge(label = "Draft $timeLabel", tone = BadgeTone.SUCCESS)
                }
            }
        }
    }
}
