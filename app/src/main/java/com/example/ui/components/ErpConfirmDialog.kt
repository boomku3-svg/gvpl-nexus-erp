package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ConfirmDialogRequest
import com.example.viewmodel.ConfirmTone

@Composable
fun ErpConfirmDialog(
    request: ConfirmDialogRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val headerBg = when (request.tone) {
        ConfirmTone.DANGER -> t.dangerBg
        ConfirmTone.WARNING -> t.warningBg
        ConfirmTone.PRIMARY -> t.accentContainer
    }
    val accentColor = when (request.tone) {
        ConfirmTone.DANGER -> t.dangerInk
        ConfirmTone.WARNING -> t.warningInk
        ConfirmTone.PRIMARY -> t.accentPrimary
    }
    val borderColor = when (request.tone) {
        ConfirmTone.DANGER -> t.dangerBorder
        ConfirmTone.WARNING -> t.warningInk.copy(alpha = 0.55f)
        ConfirmTone.PRIMARY -> t.accentBorder
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .testTag("erp_confirm_dialog"),
                shape = RoundedCornerShape(12.dp),
                color = t.cardSurface,
                border = BorderStroke(1.5.dp, borderColor),
                shadowElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(headerBg)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(accentColor.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (request.tone) {
                                    ConfirmTone.DANGER -> GvplIcons.AlertTriangle
                                    ConfirmTone.WARNING -> GvplIcons.AlertTriangle
                                    ConfirmTone.PRIMARY -> GvplIcons.ShieldLock
                                },
                                contentDescription = request.title,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = request.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = accentColor,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = t.border)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = request.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = t.textPrimary
                        )
                    }

                    HorizontalDivider(color = t.border)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("erp_confirm_no_btn"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, t.border)
                        ) {
                            Text(
                                text = request.cancelLabel,
                                color = t.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = onConfirm,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("erp_confirm_yes_btn"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.White
                            )
                        ) {
                            Text(
                                text = request.confirmLabel,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
