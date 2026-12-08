package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke

private val TermsSections = listOf(
    "1. Consented Voice Entry & Ownership" to
        "TalkSend only records microphone audio or imports audio files when you explicitly initiate an action in Voice Studio or Preview. You confirm that any voice sample you add belongs to you or that you hold explicit authorization to use it.",
    "2. AI Voice Calibration & Synthesis" to
        "When you opt into AI Acoustic Calibration, Gemini analyzes sample cadence, pitch register, and phrasing style to generate a calibrated studio speaking profile—never unauthorized biometric voice cloning.",
    "3. Private On-Device Storage & Deletion" to
        "Recorded and imported voice files are stored in app-private storage on your device. You may play, delete individual voice entries, revoke Personal Voice consent, or clear voice history anytime.",
    "4. WhatsApp & WhatsApp Business Transfers" to
        "TalkSend prepares OGG/Opus or M4A audio files and opens Android FileProvider share intents (ACTION_SEND) to your verified WhatsApp or WhatsApp Business app. Final delivery and chat bubble display depend on the receiving app.",
    "5. Responsible & Lawful Use" to
        "You agree not to use TalkSend for impersonation, fraud, harassment, spam, or any deceptive or unlawful communication."
)

@Composable
fun TermsAndConditionsScreen(
    userDisplayName: String,
    userEmail: String,
    onAcceptTerms: () -> Unit,
    onDeclineAndSignOut: () -> Unit
) {
    var agreed by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightPlum, ObsidianVoid)))
            .safeDrawingPadding()
            .testTag("terms_and_conditions_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .align(Alignment.Center)
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ElectricViolet.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Gavel,
                        contentDescription = "Terms and Conditions",
                        tint = AcousticCyan
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Terms & Conditions",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = buildString {
                            append("Signed in as ")
                            append(userDisplayName.ifBlank { "TalkSend User" })
                            if (userEmail.isNotBlank() && userEmail != userDisplayName) {
                                append(" ($userEmail)")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AcousticCyan
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = ElectricViolet,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TalkSend Voice Privacy & Service Agreement (v1.0)",
                            style = MaterialTheme.typography.titleSmall,
                            color = SoftLavender
                        )
                    }

                    HorizontalDivider(color = SubtlePlumStroke.copy(alpha = 0.7f))

                    TermsSections.forEach { (heading, body) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = heading,
                                style = MaterialTheme.typography.titleSmall,
                                color = AcousticCyan
                            )
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DeepPlumSurface,
                border = BorderStroke(
                    1.dp,
                    if (agreed) AcousticCyan.copy(alpha = 0.6f) else SubtlePlumStroke
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { agreed = !agreed }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = agreed,
                        onCheckedChange = { agreed = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = AcousticCyan,
                            checkmarkColor = Color(0xFF032325),
                            uncheckedColor = SoftLavender
                        ),
                        modifier = Modifier.testTag("terms_agree_checkbox")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "I have read and agree to the TalkSend Terms & Conditions and Voice Privacy Policy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAcceptTerms,
                    enabled = agreed,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AcousticCyan,
                        contentColor = Color(0xFF032325)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("terms_accept_button")
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Accept & Continue to TalkSend", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onDeclineAndSignOut,
                    border = BorderStroke(1.dp, RoseError.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("terms_decline_button")
                ) {
                    Text("Decline & Sign Out", color = RoseError)
                }
            }
        }
    }
}

@Composable
fun TermsReviewDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Gavel, contentDescription = null, tint = AcousticCyan) },
        title = { Text("TalkSend Terms & Conditions") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TermsSections.forEach { (heading, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.titleSmall,
                            color = AcousticCyan
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AcousticCyan)
            }
        }
    )
}
