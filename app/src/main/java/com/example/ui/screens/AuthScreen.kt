package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.data.WorkspaceMember
import com.example.ui.components.BadgeTone
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.CrispCardSurface
import com.example.ui.theme.DeepCharcoalInk
import com.example.ui.theme.GvplBlueContainer
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.MutedCrimson
import com.example.ui.theme.MutedCrimsonBg
import com.example.ui.theme.MutedSlateInk
import com.example.ui.theme.SlatePaperBg
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.SubtleMetaInk

@Composable
fun AuthSignInScreen(
    onSignedIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var isBusy by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isBusy = false
                onSignedIn()
            },
            onUnauthenticated = {
                isBusy = false
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg)
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(10.dp),
            color = CrispCardSurface,
            border = BorderStroke(1.dp, StructuralBorder)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GvplBlueContainer,
                    border = BorderStroke(1.dp, StructuralBorder),
                    modifier = Modifier.size(76.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.gvpl_logo),
                        contentDescription = "Ghanshyam Valves Pvt Ltd Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "GVPL Nexus ERP",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DeepCharcoalInk
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Ghanshyam Valves Private Limited",
                    style = MaterialTheme.typography.titleMedium,
                    color = GvplRoyalBlue
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Padavala - Rajkot 360024 | Forged & Cast Valve Manufacturing",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlateInk,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = StructuralBorder)
                Spacer(Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthFeatureRow("Cloud-Synced Store, Purchase, PRC Production & QC/NDT")
                    AuthFeatureRow("Shared Company Workspace with Role-Based Access Control")
                    AuthFeatureRow("QR Production Tracking, PDF Test Sheets & CSV Export")
                }

                Spacer(Modifier.height(22.dp))

                if (errorMessage != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = MutedCrimsonBg,
                        border = BorderStroke(1.dp, MutedCrimson.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = GvplIcons.AlertTriangle,
                                contentDescription = "Error",
                                tint = MutedCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedCrimson
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        errorMessage = null
                        isBusy = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isBusy = false
                                onSignedIn()
                            },
                            onAuthError = { msg ->
                                isBusy = false
                                errorMessage = msg
                            },
                            onAuthCancelled = {
                                isBusy = false
                            },
                            scope = scope
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("google_sign_in_button"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Authenticating with Google...")
                    } else {
                        Icon(
                            imageVector = GvplIcons.KeyLock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Authorized GVPL personnel only. All ERP transactions are encrypted and logged in Cloud Firestore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleMetaInk,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = GvplIcons.Check,
            contentDescription = null,
            tint = GvplRoyalBlue,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = DeepCharcoalInk
        )
    }
}

@Composable
fun PendingApprovalScreen(
    member: WorkspaceMember?,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SlatePaperBg)
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GvplCard(
            modifier = Modifier.widthIn(max = 480.dp),
            contentPadding = PaddingValues(24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = GvplIcons.ClockPending,
                    contentDescription = null,
                    tint = GvplRoyalBlue,
                    modifier = Modifier.size(26.dp)
                )
                Column {
                    Text(
                        text = if (errorMessage != null) "Workspace Connection Issue" else "Pending Admin Approval",
                        style = MaterialTheme.typography.titleLarge,
                        color = DeepCharcoalInk
                    )
                    StatusBadge(
                        label = if (errorMessage != null) "CONNECTION ERROR" else "ACCESS REQUESTED",
                        tone = if (errorMessage != null) BadgeTone.DANGER else BadgeTone.WARNING
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = errorMessage
                    ?: "Your Google account has requested access to the Ghanshyam Valves Pvt Ltd shared ERP workspace. Ask your GVPL ERP Administrator to activate your account in User Master & RBAC.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSlateInk
            )
            if (member != null) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = StructuralBorder)
                Spacer(Modifier.height(10.dp))
                KeyValueLine("Account Name", member.displayName)
                KeyValueLine("Email", member.email, isMono = true)
                KeyValueLine("Request UID", member.uid, isMono = true)
            }
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pending_sign_out_btn"),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, StructuralBorder)
                ) {
                    Text("Sign Out", color = DeepCharcoalInk)
                }
                Button(
                    onClick = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pending_refresh_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) {
                    Text("Check Status")
                }
            }
        }
    }
}
