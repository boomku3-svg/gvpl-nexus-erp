package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsRepository
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppLockPinGate(
    expectedPinHash: String,
    failedAttempts: Int = 0,
    lockoutUntilMs: Long = 0L,
    onLockoutChanged: (Int, Long) -> Unit = { _, _ -> },
    onUnlocked: () -> Unit,
    onEmergencySignOut: () -> Unit,
    onReauthUnlock: ((onOk: () -> Unit, onErr: (String) -> Unit) -> Unit)? = null
) {
    val t = LocalGvplTheme.current
    val scope = rememberCoroutineScope()
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var reauthing by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lockState = AppSettingsEngine.PinLockoutState(failedAttempts, lockoutUntilMs)
    val remainingMs = AppSettingsEngine.getPinLockoutRemainingMs(lockState, nowMs)
    val isLockedOut = remainingMs > 0L

    LaunchedEffect(isLockedOut, lockoutUntilMs) {
        if (!isLockedOut) return@LaunchedEffect
        while (true) {
            val cur = System.currentTimeMillis()
            nowMs = cur
            if (cur >= lockoutUntilMs) break
            delay(500L)
        }
    }

    fun submitPin() {
        if (checking || reauthing || isLockedOut) return
        if (!AppSettingsEngine.isValidPinDigits(entered)) {
            errorMsg = "Enter your 4 to 6 digit security PIN."
            return
        }
        val candidate = entered
        checking = true
        errorMsg = null
        scope.launch {
            val ok = withContext(Dispatchers.Default) {
                AppSettingsRepository.verifyPinHash(candidate, expectedPinHash)
            }
            checking = false
            if (ok) {
                onLockoutChanged(0, 0L)
                entered = ""
                onUnlocked()
            } else {
                val now = System.currentTimeMillis()
                val nextLock = AppSettingsEngine.recordPinFailure(lockState, now)
                nowMs = now
                onLockoutChanged(nextLock.failedAttempts, nextLock.lockoutUntilMs)
                val rem = AppSettingsEngine.getPinLockoutRemainingMs(nextLock, now)
                errorMsg = if (rem > 0L) {
                    "Too many wrong attempts. Locked for ${AppSettingsEngine.formatLockoutRemaining(rem)}."
                } else {
                    val left = (AppSettingsEngine.PIN_LOCKOUT_FREE_ATTEMPTS - nextLock.failedAttempts).coerceAtLeast(0)
                    if (left > 0) "Incorrect PIN. $left attempt${if (left == 1) "" else "s"} left before lockout."
                    else "Incorrect PIN. Try again."
                }
                entered = ""
            }
        }
    }

    fun pushDigit(d: String) {
        if (checking || reauthing || isLockedOut || entered.length >= 6) return
        entered += d
        errorMsg = null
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                Text(
                    "Enter your 4 to 6 digit security PIN and tap Unlock",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )

                // 6 PIN dots (4 required + 2 optional dashed/subtle)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(6) { idx ->
                        val filled = idx < entered.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        filled -> t.accentPrimary
                                        idx < 4 -> t.headerSurface
                                        else -> t.pageBackground
                                    }
                                )
                        )
                    }
                }

                if (isLockedOut) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = t.dangerBg,
                        border = BorderStroke(1.dp, t.dangerBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Locked due to failed attempts — retry in ${AppSettingsEngine.formatLockoutRemaining(remainingMs)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.dangerInk,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                }

                Spacer(Modifier.height(2.dp))

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { key ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .clickable(enabled = !checking && !reauthing && !isLockedOut) {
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
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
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

                Button(
                    onClick = { submitPin() },
                    enabled = !checking && !reauthing && !isLockedOut && entered.length >= 4,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pin_unlock_submit_btn")
                ) {
                    Text(if (checking) "Verifying PIN..." else "Unlock", fontWeight = FontWeight.Bold)
                }

                if (onReauthUnlock != null) {
                    TextButton(
                        enabled = !checking && !reauthing,
                        onClick = {
                            reauthing = true
                            errorMsg = null
                            onReauthUnlock(
                                {
                                    reauthing = false
                                    onLockoutChanged(0, 0L)
                                    entered = ""
                                    onUnlocked()
                                },
                                { msg ->
                                    reauthing = false
                                    errorMsg = msg
                                }
                            )
                        },
                        modifier = Modifier.testTag("pin_reauth_unlock_btn")
                    ) {
                        Icon(GvplIcons.ShieldLock, contentDescription = null, tint = t.accentPrimary, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (reauthing) "  Verifying Google..." else "  Forgot PIN? Verify with Google",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary
                        )
                    }
                }

                TextButton(
                    onClick = onEmergencySignOut,
                    modifier = Modifier.testTag("pin_forgot_signout_btn")
                ) {
                    Icon(GvplIcons.SignOut, contentDescription = null, tint = t.textMeta, modifier = Modifier.size(16.dp))
                    Text("  Sign out instead", style = MaterialTheme.typography.labelMedium, color = t.textMeta)
                }
            }
        }
    }
}

@Composable
fun VerifyPinDialog(
    title: String = "Verify Security PIN",
    description: String = "Enter your current 4 to 6 digit PIN to continue.",
    expectedPinHash: String,
    confirmLabel: String = "Verify",
    failedAttempts: Int = 0,
    lockoutUntilMs: Long = 0L,
    onLockoutChanged: (Int, Long) -> Unit = { _, _ -> },
    onReauthVerify: ((onOk: () -> Unit, onErr: (String) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val t = LocalGvplTheme.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var reauthing by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lockState = AppSettingsEngine.PinLockoutState(failedAttempts, lockoutUntilMs)
    val remainingMs = AppSettingsEngine.getPinLockoutRemainingMs(lockState, nowMs)
    val isLockedOut = remainingMs > 0L

    LaunchedEffect(isLockedOut, lockoutUntilMs) {
        if (!isLockedOut) return@LaunchedEffect
        while (true) {
            val cur = System.currentTimeMillis()
            nowMs = cur
            if (cur >= lockoutUntilMs) break
            delay(500L)
        }
    }

    com.example.ui.components.ErpFormDialog(
        title = title,
        confirmLabel = if (checking) "Checking..." else confirmLabel,
        confirmEnabled = !checking && !reauthing && !isLockedOut && pin.length >= 4,
        onDismiss = onDismiss,
        onConfirm = {
            if (checking || isLockedOut) return@ErpFormDialog
            val digits = pin.filter { it.isDigit() }
            if (!AppSettingsEngine.isValidPinDigits(digits)) {
                err = "Enter your 4 to 6 digit PIN."
                return@ErpFormDialog
            }
            checking = true
            scope.launch {
                val ok = withContext(Dispatchers.Default) {
                    AppSettingsRepository.verifyPinHash(digits, expectedPinHash)
                }
                checking = false
                if (!ok) {
                    val now = System.currentTimeMillis()
                    val nextLock = AppSettingsEngine.recordPinFailure(lockState, now)
                    nowMs = now
                    onLockoutChanged(nextLock.failedAttempts, nextLock.lockoutUntilMs)
                    val rem = AppSettingsEngine.getPinLockoutRemainingMs(nextLock, now)
                    err = if (rem > 0L) {
                        "Too many failed attempts. Retry in ${AppSettingsEngine.formatLockoutRemaining(rem)}."
                    } else {
                        val left = (AppSettingsEngine.PIN_LOCKOUT_FREE_ATTEMPTS - nextLock.failedAttempts).coerceAtLeast(0)
                        if (left > 0) "Incorrect PIN. $left attempt${if (left == 1) "" else "s"} left before lockout."
                        else "Incorrect PIN. Try again."
                    }
                    pin = ""
                } else {
                    onLockoutChanged(0, 0L)
                    onVerified()
                }
            }
        }
    ) {
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = t.textSecondary
        )
        OutlinedTextField(
            value = pin,
            enabled = !isLockedOut && !reauthing,
            onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) { pin = it; err = null } },
            label = { Text("Current Security PIN (4 to 6 digits)") },
            placeholder = { Text("******") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_pin_input")
        )
        if (isLockedOut) {
            Text(
                text = "Locked — retry in ${AppSettingsEngine.formatLockoutRemaining(remainingMs)}",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = t.dangerInk
            )
        } else if (err != null) {
            Text(err.orEmpty(), style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
        }
        if (onReauthVerify != null) {
            TextButton(
                enabled = !checking && !reauthing,
                onClick = {
                    reauthing = true
                    err = null
                    onReauthVerify(
                        {
                            reauthing = false
                            onLockoutChanged(0, 0L)
                            onVerified()
                        },
                        { msg ->
                            reauthing = false
                            err = msg
                        }
                    )
                },
                modifier = Modifier.testTag("verify_pin_google_reauth_btn")
            ) {
                Text(
                    text = if (reauthing) "Verifying Google..." else "Confirm with Google instead",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = t.accentPrimary
                )
            }
        }
    }
}

