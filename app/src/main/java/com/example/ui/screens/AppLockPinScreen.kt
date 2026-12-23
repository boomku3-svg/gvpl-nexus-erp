package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppSettingsRepository
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@Composable
fun AppLockPinGate(
    expectedPinHash: String,
    onUnlocked: () -> Unit,
    onEmergencySignOut: () -> Unit
) {
    val t = LocalGvplTheme.current
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun pushDigit(d: String) {
        if (entered.length >= 4) return
        val next = entered + d
        entered = next
        errorMsg = null
        if (next.length == 4) {
            if (AppSettingsRepository.hashPin(next) == expectedPinHash) {
                onUnlocked()
            } else {
                errorMsg = "Incorrect 4-digit PIN. Try again."
                entered = ""
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = t.accentContainer,
                    border = BorderStroke(1.dp, t.accentBorder),
                    modifier = Modifier.size(56.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.gvpl_logo),
                        contentDescription = "GVPL Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Text("GVPL Nexus ERP Locked", style = MaterialTheme.typography.titleLarge, color = t.textPrimary)
                Text("Enter your 4-digit security PIN to unlock", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)

                // 4 PIN dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { idx ->
                        val filled = idx < entered.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (filled) t.accentPrimary else t.headerSurface)
                                .let { m ->
                                    if (!filled) m else m
                                }
                        )
                    }
                }

                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                }

                Spacer(Modifier.height(4.dp))

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { key ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 54.dp)
                                        .clickable {
                                            when (key) {
                                                "CLR" -> {
                                                    entered = ""
                                                    errorMsg = null
                                                }
                                                "DEL" -> {
                                                    if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                                }
                                                else -> pushDigit(key)
                                            }
                                        }
                                        .testTag("pin_key_${key.lowercase()}"),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (key == "CLR" || key == "DEL") t.headerSurface else t.pageBackground,
                                    border = BorderStroke(1.dp, t.border)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = key,
                                            style = if (key.length == 1) {
                                                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                            } else {
                                                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                            },
                                            color = if (key == "CLR") t.dangerInk else t.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onEmergencySignOut,
                    modifier = Modifier.testTag("pin_forgot_signout_btn")
                ) {
                    Icon(GvplIcons.SignOut, contentDescription = null, tint = t.textMeta, modifier = Modifier.size(16.dp))
                    Text("  Forgot PIN? Sign out", style = MaterialTheme.typography.labelMedium, color = t.textMeta)
                }
            }
        }
    }
}

@Composable
fun VerifyPinDialog(
    title: String = "Verify Security PIN",
    description: String = "Enter your current 4-digit PIN to continue.",
    expectedPinHash: String,
    confirmLabel: String = "Verify",
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val t = LocalGvplTheme.current
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    com.example.ui.components.ErpFormDialog(
        title = title,
        confirmLabel = confirmLabel,
        onDismiss = onDismiss,
        onConfirm = {
            val digits = pin.filter { it.isDigit() }
            when {
                digits.length != 4 -> err = "Enter your 4-digit PIN."
                AppSettingsRepository.hashPin(digits) != expectedPinHash -> {
                    err = "Incorrect PIN. Try again."
                    pin = ""
                }
                else -> onVerified()
            }
        }
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        androidx.compose.material3.OutlinedTextField(
            value = pin,
            onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) { pin = it; err = null } },
            label = { Text("Current 4-Digit PIN") },
            placeholder = { Text("****") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_pin_input")
        )
        if (err != null) {
            Text(err.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
        }
    }
}
