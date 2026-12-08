package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.UserSettings
import com.example.data.model.WhatsAppTargetApp
import com.example.ui.FirestoreUiState
import com.example.ui.auth.TermsReviewDialog
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke
import com.example.whatsapp.WhatsAppEnvironmentStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun SettingsScreen(
    userSettingsState: FirestoreUiState<UserSettings>,
    voiceHistoryCount: Int,
    personalProfilesCount: Int,
    selectedWhatsAppTarget: WhatsAppTargetApp,
    isTargetAppVerified: Boolean,
    whatsAppEnvironment: WhatsAppEnvironmentStatus,
    onOpenVerifyTargetApp: () -> Unit,
    onOpenConsentDialog: () -> Unit,
    onRevokeConsentAndDeleteProfiles: () -> Unit,
    onClearAllVoiceHistory: () -> Unit,
    onSignOut: () -> Unit
) {
    val settings = (userSettingsState as? FirestoreUiState.Success)?.data ?: UserSettings()
    val currentUser = Firebase.auth.currentUser
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showRevokeConsentDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightPlum, ObsidianVoid)))
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Settings & Privacy",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Google Account Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DeepPlumSurface,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = currentUser?.displayName ?: settings.displayName.ifBlank { "TalkSend User" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = currentUser?.email ?: "Signed in with Google",
                            style = MaterialTheme.typography.bodySmall,
                            color = AcousticCyan
                        )
                        OutlinedButton(
                            onClick = onSignOut,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = SoftLavender)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign Out", color = SoftLavender)
                        }
                    }
                }
            }

            // AI & Engine Configuration Summary
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ElevatedPlumCard,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AcousticCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Firebase AI Logic Engines",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "• Live Voice Conversations: gemini-3.8-live",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• Command Reasoning: gemini-4-carbon (ThinkingLevel.HIGH)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• Security: Firebase App Check + Zero-Trust Firestore Rules",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // WhatsApp & WhatsApp Business Verification Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DeepPlumSurface,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Messaging App Verification",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Selected: ${selectedWhatsAppTarget.label} (${if (isTargetAppVerified) "Verified" else "Needs Verification"})",
                            style = MaterialTheme.typography.bodySmall,
                            color = AcousticCyan
                        )
                        Text(
                            text = "• WhatsApp (com.whatsapp): ${if (whatsAppEnvironment.whatsappAudioReady) "Installed & Audio Ready" else if (whatsAppEnvironment.whatsappInstalled) "Installed" else "Not Detected"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• WhatsApp Business (com.whatsapp.w4b): ${if (whatsAppEnvironment.whatsappBusinessAudioReady) "Installed & Audio Ready" else if (whatsAppEnvironment.whatsappBusinessInstalled) "Installed" else "Not Detected"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenVerifyTargetApp,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_verify_target_button")
                        ) {
                            Text("Verify / Switch WhatsApp App", color = SoftLavender)
                        }
                    }
                }
            }

            // Privacy Controls
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DeepPlumSurface,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = ElectricViolet)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Privacy & Data Controls",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = "No background recording • No unauthorized voice cloning • No WhatsApp credential collection • Explicit confirmation required before every share.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (settings.personalVoiceConsent) {
                            OutlinedButton(
                                onClick = { showRevokeConsentDialog = true },
                                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.PrivacyTip, contentDescription = null, tint = RoseError)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Revoke Personal Voice Consent ($personalProfilesCount samples)",
                                    color = RoseError
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenConsentDialog,
                                border = BorderStroke(1.dp, SubtlePlumStroke),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Enable Personal Voice Consent", color = SoftLavender)
                            }
                        }

                        OutlinedButton(
                            onClick = { showTermsDialog = true },
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_review_terms_button")
                        ) {
                            Icon(Icons.Rounded.Gavel, contentDescription = null, tint = AcousticCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Review Terms & Conditions", color = SoftLavender)
                        }

                        Button(
                            onClick = { showClearHistoryDialog = true },
                            enabled = voiceHistoryCount > 0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_voice_history_button")
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete All Voice History ($voiceHistoryCount)")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Delete Voice History?") },
            text = {
                Text("This permanently removes all $voiceHistoryCount voice message records from your account and deletes their local audio files.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearAllVoiceHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White)
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRevokeConsentDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeConsentDialog = false },
            title = { Text("Revoke Personal Voice Consent?") },
            text = {
                Text("Revoking consent immediately disables Personal Voice mode and permanently deletes all $personalProfilesCount local voice recordings.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeConsentDialog = false
                        onRevokeConsentAndDeleteProfiles()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White)
                ) {
                    Text("Revoke & Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeConsentDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showTermsDialog) {
        TermsReviewDialog(onDismiss = { showTermsDialog = false })
    }
}
