package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DefaultCalibrationPrompts
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceTrainingProgress
import com.example.data.model.VoiceTrainingStage
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke
import com.example.ui.theme.WarmAmber

@Composable
fun VoiceConsentTogglesCard(
    consentGranted: Boolean,
    aiCalibrationConsent: Boolean,
    onOpenConsentDialog: () -> Unit,
    onRequestRevoke: () -> Unit,
    onToggleAiCalibrationConsent: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (consentGranted) ElevatedPlumCard else DeepPlumSurface,
        border = BorderStroke(
            1.dp,
            if (consentGranted) AcousticCyan.copy(alpha = 0.55f) else WarmAmber.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (consentGranted) AcousticCyan.copy(alpha = 0.16f)
                                else WarmAmber.copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (consentGranted) Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
                            contentDescription = if (consentGranted) "Consent active" else "Consent locked",
                            tint = if (consentGranted) AcousticCyan else WarmAmber
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Privacy & Voice Consent",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (consentGranted) {
                                "Consent Active • On-Device Audio Protected"
                            } else {
                                "Consent Gate Locked • Enable Toggles Below"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (consentGranted) AcousticCyan else WarmAmber
                        )
                    }
                }

                if (consentGranted) {
                    TextButton(
                        onClick = onRequestRevoke,
                        modifier = Modifier.testTag("studio_revoke_consent_button")
                    ) {
                        Text("Revoke", color = RoseError)
                    }
                }
            }

            HorizontalDivider(color = SubtlePlumStroke.copy(alpha = 0.7f))

            ConsentToggleRow(
                title = "Voice Recording & Studio Access",
                subtitle = "Record samples only when you tap Record in this studio.",
                checked = consentGranted,
                enabled = true,
                switchTestTag = "consent_recording_switch",
                onCheckedChange = { shouldEnable ->
                    if (shouldEnable) onOpenConsentDialog() else onRequestRevoke()
                }
            )

            ConsentToggleRow(
                title = "Private On-Device Audio Storage",
                subtitle = "Keep WAV voice samples strictly inside app-private storage.",
                checked = consentGranted,
                enabled = true,
                switchTestTag = "consent_local_storage_switch",
                onCheckedChange = { shouldEnable ->
                    if (shouldEnable) onOpenConsentDialog() else onRequestRevoke()
                }
            )

            ConsentToggleRow(
                title = "AI Acoustic Calibration Training",
                subtitle = "Analyze pitch, pacing, and tone cues via Gemini to build your speaking profile.",
                checked = consentGranted && aiCalibrationConsent,
                enabled = consentGranted,
                switchTestTag = "consent_calibration_switch",
                onCheckedChange = onToggleAiCalibrationConsent
            )

            if (!consentGranted) {
                Button(
                    onClick = onOpenConsentDialog,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AcousticCyan,
                        contentColor = Color(0xFF032325)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("grant_personal_voice_consent_button")
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Review Consent & Unlock Voice Studio")
                }
            }
        }
    }
}

@Composable
private fun ConsentToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    switchTestTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF032325),
                checkedTrackColor = AcousticCyan,
                uncheckedThumbColor = SoftLavender,
                uncheckedTrackColor = ObsidianVoid.copy(alpha = 0.7f),
                uncheckedBorderColor = SubtlePlumStroke
            ),
            modifier = Modifier.testTag(switchTestTag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceTrainingProgressCard(
    profiles: List<PersonalVoiceProfile>,
    personalAiProfile: PersonalAiVoiceProfile?,
    selectedPersonalProfile: PersonalVoiceProfile?,
    activeVoiceMode: VoiceMode,
    aiCalibrationConsent: Boolean,
    voiceTrainingStage: VoiceTrainingStage,
    voiceTrainingDetail: String,
    isGeneratingAiProfile: Boolean,
    isRecordingPersonal: Boolean,
    onGenerateAiProfile: () -> Unit,
    onActivateAiProfile: () -> Unit,
    onPreviewAiProfile: () -> Unit
) {
    val trainingProgress = VoiceTrainingProgress(
        stage = voiceTrainingStage,
        sampleCount = profiles.size,
        totalDurationMs = profiles.sumOf { it.durationMs },
        aiCalibrationOptIn = aiCalibrationConsent,
        detailMessage = voiceTrainingDetail
    )
    val animatedSampleFraction by animateFloatAsState(
        targetValue = trainingProgress.sampleCollectionFraction,
        label = "sample_collection_progress"
    )
    val animatedTrainingFraction by animateFloatAsState(
        targetValue = trainingProgress.trainingProcessFraction,
        label = "training_process_progress"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ElevatedPlumCard,
        border = BorderStroke(
            1.dp,
            when {
                voiceTrainingStage == VoiceTrainingStage.FAILED -> RoseError.copy(alpha = 0.6f)
                personalAiProfile != null || voiceTrainingStage == VoiceTrainingStage.COMPLETED ->
                    AcousticCyan.copy(alpha = 0.55f)
                else -> SubtlePlumStroke
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AcousticCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "2. Voice Training & Progress",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${profiles.size}/${trainingProgress.recommendedSamples} • ${formatDurationMs(trainingProgress.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AcousticCyan
                )
            }

            // Sample Collection Progress
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Sample Collection",
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftLavender
                    )
                    Text(
                        text = "${(animatedSampleFraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = SoftLavender
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedSampleFraction },
                    color = ElectricViolet,
                    trackColor = ObsidianVoid.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("sample_collection_progress_bar")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DefaultCalibrationPrompts.forEach { prompt ->
                        val recorded = profiles.any {
                            it.label.equals(prompt.title, ignoreCase = true) ||
                                it.transcript.contains(prompt.script.take(24), ignoreCase = true)
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (recorded) AcousticCyan.copy(alpha = 0.16f) else ObsidianVoid.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (recorded) AcousticCyan.copy(alpha = 0.55f) else SubtlePlumStroke
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (recorded) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (recorded) "${prompt.title} recorded" else "${prompt.title} pending",
                                    tint = if (recorded) AcousticCyan else SoftLavender.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = prompt.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (recorded) AcousticCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Multi-Stage Training Process Progress Indicator
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianVoid.copy(alpha = 0.55f),
                border = BorderStroke(
                    1.dp,
                    when (voiceTrainingStage) {
                        VoiceTrainingStage.FAILED -> RoseError.copy(alpha = 0.55f)
                        VoiceTrainingStage.COMPLETED -> AcousticCyan.copy(alpha = 0.5f)
                        VoiceTrainingStage.IDLE -> SubtlePlumStroke
                        else -> ElectricViolet.copy(alpha = 0.65f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("training_process_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (voiceTrainingStage == VoiceTrainingStage.FAILED) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "Training error",
                                    tint = RoseError,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = voiceTrainingStage.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = when (voiceTrainingStage) {
                                    VoiceTrainingStage.FAILED -> RoseError
                                    VoiceTrainingStage.COMPLETED -> AcousticCyan
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        Text(
                            text = "${(animatedTrainingFraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (voiceTrainingStage == VoiceTrainingStage.FAILED) RoseError else AcousticCyan
                        )
                    }

                    LinearProgressIndicator(
                        progress = { animatedTrainingFraction },
                        color = if (voiceTrainingStage == VoiceTrainingStage.FAILED) RoseError else AcousticCyan,
                        trackColor = DeepPlumSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("training_process_progress_bar")
                    )

                    val stageMilestones = listOf(
                        VoiceTrainingStage.EXTRACTING_AUDIO to "1. Audio",
                        VoiceTrainingStage.ANALYZING_PROSODY to "2. Prosody",
                        VoiceTrainingStage.CALIBRATING_PROFILE to "3. Calibrate",
                        VoiceTrainingStage.COMPLETED to "4. Ready"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        stageMilestones.forEach { (stepStage, stepLabel) ->
                            val reached = voiceTrainingStage != VoiceTrainingStage.FAILED &&
                                voiceTrainingStage.progress >= stepStage.progress &&
                                voiceTrainingStage != VoiceTrainingStage.IDLE
                            Text(
                                text = stepLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (reached) AcousticCyan else SoftLavender.copy(alpha = 0.5f)
                            )
                        }
                    }

                    val statusDetail = when {
                        !aiCalibrationConsent -> "Enable the AI Acoustic Calibration Training toggle above to train your voice profile."
                        voiceTrainingDetail.isNotBlank() -> voiceTrainingDetail
                        profiles.isEmpty() -> "Record at least 1 voice sample above (3 calibration scripts recommended) to start training."
                        else -> "${profiles.size} sample(s) ready. Tap below to run acoustic calibration."
                    }
                    Text(
                        text = statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!aiCalibrationConsent) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (personalAiProfile != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianVoid.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = personalAiProfile.profileName.ifBlank { "My AI Voice Profile" },
                                style = MaterialTheme.typography.titleSmall,
                                color = AcousticCyan
                            )
                            if (activeVoiceMode == VoiceMode.PERSONAL_VOICE && selectedPersonalProfile == null) {
                                Text(
                                    text = "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AcousticCyan
                                )
                            }
                        }
                        Text(
                            text = "Tone: ${personalAiProfile.toneStyle} • Speed: ${String.format("%.2f", personalAiProfile.recommendedSpeed)}x • Base: ${personalAiProfile.matchedVoiceName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftLavender
                        )
                        if (personalAiProfile.vocalStyleCue.isNotBlank()) {
                            Text(
                                text = "Voice Cue: ${personalAiProfile.vocalStyleCue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AcousticCyan.copy(alpha = 0.9f)
                            )
                        }
                        if (personalAiProfile.deliverySummary.isNotBlank()) {
                            Text(
                                text = personalAiProfile.deliverySummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPreviewAiProfile,
                                border = BorderStroke(1.dp, SubtlePlumStroke),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("preview_voice_profile_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = AcousticCyan)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Preview", color = SoftLavender)
                            }
                            Button(
                                onClick = onActivateAiProfile,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AcousticCyan,
                                    contentColor = Color(0xFF032325)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("activate_voice_profile_button")
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Use Profile")
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onGenerateAiProfile,
                enabled = profiles.isNotEmpty() && aiCalibrationConsent && !isGeneratingAiProfile && !isRecordingPersonal,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricViolet,
                    contentColor = Color(0xFF14082E)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("generate_voice_profile_button")
            ) {
                if (isGeneratingAiProfile) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color(0xFF14082E),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("${voiceTrainingStage.title}...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        when {
                            !aiCalibrationConsent -> "Enable AI Calibration Toggle to Train"
                            personalAiProfile == null -> "Train Personal AI Voice Profile"
                            else -> "Retrain Personal AI Voice Profile"
                        }
                    )
                }
            }
        }
    }
}
