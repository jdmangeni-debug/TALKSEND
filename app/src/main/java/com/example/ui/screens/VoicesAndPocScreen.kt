package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.PlaybackState
import com.example.contacts.DeviceContact
import com.example.data.model.DefaultNaturalVoices
import com.example.data.model.NaturalVoicePreset
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.PocAudioSource
import com.example.data.model.PocContainerOption
import com.example.data.model.PocObservedOutcome
import com.example.data.model.PocVariant
import com.example.data.model.RecentContact
import com.example.data.model.UserSettings
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceSampleType
import com.example.data.model.VoiceTrainingStage
import com.example.data.model.WhatsAppPocRun
import com.example.data.model.WhatsAppTargetApp
import com.example.ui.FirestoreUiState
import com.example.ui.PocUiState
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.ElevatedPlumCard
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.SubtlePlumStroke
import com.example.ui.theme.WarmAmber
import com.example.whatsapp.OggOpusCheckStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoicesAndPocScreen(
    selectedSection: Int,
    onSelectSection: (Int) -> Unit,
    userSettingsState: FirestoreUiState<UserSettings>,
    voiceProfilesState: FirestoreUiState<List<PersonalVoiceProfile>>,
    recentContactsState: FirestoreUiState<List<RecentContact>>,
    selectedPersonalProfile: PersonalVoiceProfile?,
    personalAiProfile: PersonalAiVoiceProfile?,
    aiCalibrationConsent: Boolean = true,
    voiceTrainingStage: VoiceTrainingStage = VoiceTrainingStage.IDLE,
    voiceTrainingDetail: String = "",
    isGeneratingAiProfile: Boolean,
    isRecordingPersonal: Boolean,
    recordingAmplitude: Float,
    playbackState: PlaybackState,
    pocState: PocUiState,
    pocRunsState: FirestoreUiState<List<WhatsAppPocRun>>,
    onSelectVoiceMode: (VoiceMode) -> Unit,
    onSelectNaturalVoice: (NaturalVoicePreset) -> Unit,
    onUpdateSpeakingSpeed: (Float) -> Unit,
    onPreviewNaturalVoice: (NaturalVoicePreset) -> Unit,
    onOpenConsentDialog: () -> Unit,
    onRevokeConsentAndDelete: () -> Unit,
    onToggleAiCalibrationConsent: (Boolean) -> Unit = {},
    onStartPersonalRecording: () -> Boolean,
    onStopPersonalRecording: (label: String, type: VoiceSampleType, transcript: String) -> Unit,
    onImportVoiceUri: (uri: Uri, label: String, transcript: String) -> Unit = { _, _, _ -> },
    onGenerateAiProfile: () -> Unit,
    onActivateAiProfile: () -> Unit,
    onPreviewAiProfile: () -> Unit,
    onSelectPersonalProfile: (PersonalVoiceProfile) -> Unit,
    onTogglePlayFile: (String) -> Unit,
    onDeletePersonalProfile: (PersonalVoiceProfile) -> Unit,
    onOpenContactsTab: () -> Unit,
    onComposeCustomText: (recipient: DeviceContact, typedText: String, directProfile: PersonalVoiceProfile?) -> Unit,
    onSendWithEnteredVoice: (recipient: DeviceContact, profile: PersonalVoiceProfile, messageNote: String) -> Unit = { _, _, _ -> },
    onAddManualContactAndCompose: (name: String, phone: String, typedText: String, directProfile: PersonalVoiceProfile?) -> Unit,
    onSelectPocVariant: (PocVariant) -> Unit,
    onSelectPocTargetApp: (WhatsAppTargetApp) -> Unit,
    onSelectPocAudioSource: (PocAudioSource) -> Unit,
    onSelectPocContainer: (PocContainerOption) -> Unit,
    onSelectPocMimeType: (String) -> Unit,
    onUpdatePocSampleText: (String) -> Unit,
    onUpdatePocTargetPhone: (String) -> Unit,
    onGeneratePocFile: () -> Unit,
    onVerifyPocStructure: () -> Unit,
    onTogglePocPlayback: () -> Unit,
    onSetupPocIntent: () -> Unit,
    onLaunchPocIntent: () -> Unit,
    onRunPocTest: () -> Unit,
    onClearPocDiagnostics: () -> Unit = {},
    onUpdatePocOutcome: (runId: String, outcome: PocObservedOutcome, notes: String) -> Unit
) {
    val context = LocalContext.current
    var copiedDiagnosticsFeedback by remember { mutableStateOf(false) }
    var showOggRequirementsHelp by remember { mutableStateOf(false) }
    val settings = (userSettingsState as? FirestoreUiState.Success)?.data ?: UserSettings()
    val profiles = (voiceProfilesState as? FirestoreUiState.Success)?.data.orEmpty()
    val recentContacts = (recentContactsState as? FirestoreUiState.Success)?.data.orEmpty()
    val pocRuns = (pocRunsState as? FirestoreUiState.Success)?.data.orEmpty()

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
                    text = "Voice Studio & Lab",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(12.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val tabs = listOf("Voice Studio", "AI Voices", "WhatsApp PoC")
                    tabs.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = selectedSection == index,
                            onClick = { onSelectSection(index) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                            modifier = Modifier.testTag(
                                when (index) {
                                    0 -> "tab_voice_studio"
                                    1 -> "tab_voice_engine"
                                    else -> "tab_whatsapp_poc"
                                }
                            )
                        ) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            when (selectedSection) {
                0 -> {
                    item {
                        VoiceStudioContent(
                            consentGranted = settings.personalVoiceConsent,
                            aiCalibrationConsent = aiCalibrationConsent,
                            activeVoiceMode = settings.parsedVoiceMode,
                            profiles = profiles,
                            selectedPersonalProfile = selectedPersonalProfile,
                            personalAiProfile = personalAiProfile,
                            recentContacts = recentContacts,
                            voiceTrainingStage = voiceTrainingStage,
                            voiceTrainingDetail = voiceTrainingDetail,
                            isGeneratingAiProfile = isGeneratingAiProfile,
                            isRecordingPersonal = isRecordingPersonal,
                            recordingAmplitude = recordingAmplitude,
                            playbackState = playbackState,
                            onOpenConsentDialog = onOpenConsentDialog,
                            onRevokeConsentAndDelete = onRevokeConsentAndDelete,
                            onToggleAiCalibrationConsent = onToggleAiCalibrationConsent,
                            onStartPersonalRecording = onStartPersonalRecording,
                            onStopPersonalRecording = onStopPersonalRecording,
                            onImportVoiceUri = onImportVoiceUri,
                            onGenerateAiProfile = onGenerateAiProfile,
                            onActivateAiProfile = onActivateAiProfile,
                            onPreviewAiProfile = onPreviewAiProfile,
                            onSelectPersonalProfile = onSelectPersonalProfile,
                            onTogglePlayFile = onTogglePlayFile,
                            onDeletePersonalProfile = onDeletePersonalProfile,
                            onOpenContactsTab = onOpenContactsTab,
                            onComposeCustomText = onComposeCustomText,
                            onSendWithEnteredVoice = onSendWithEnteredVoice,
                            onAddManualContactAndCompose = onAddManualContactAndCompose
                        )
                    }
                }

                1 -> {
                    // --- AI VOICES TAB ---
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Active Voice Mode",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = settings.parsedVoiceMode == VoiceMode.NATURAL_AI,
                                        onClick = { onSelectVoiceMode(VoiceMode.NATURAL_AI) },
                                        label = { Text("Natural AI Voices") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                            selectedLabelColor = SoftLavender
                                        )
                                    )
                                    FilterChip(
                                        selected = settings.parsedVoiceMode == VoiceMode.PERSONAL_VOICE,
                                        onClick = { onSelectVoiceMode(VoiceMode.PERSONAL_VOICE) },
                                        label = { Text("Personal Voice") },
                                        leadingIcon = {
                                            Icon(
                                                if (settings.personalVoiceConsent) Icons.Rounded.Mic else Icons.Rounded.Lock,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                            selectedLabelColor = AcousticCyan
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Speaking Speed Control
                    item {
                        var sliderSpeed by remember(settings.speakingSpeed) {
                            mutableStateOf(settings.speakingSpeed.toFloat().coerceIn(0.5f, 2.0f))
                        }
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Speaking Speed",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${String.format("%.2f", sliderSpeed)}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AcousticCyan
                                    )
                                }
                                Slider(
                                    value = sliderSpeed,
                                    onValueChange = {
                                        sliderSpeed = ((it * 20f).roundToInt() / 20f).coerceIn(0.5f, 2.0f)
                                    },
                                    onValueChangeFinished = { onUpdateSpeakingSpeed(sliderSpeed) },
                                    valueRange = 0.5f..2.0f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AcousticCyan,
                                        activeTrackColor = ElectricViolet
                                    )
                                )
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Natural AI Voices",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    items(DefaultNaturalVoices, key = { it.id }) { preset ->
                        val isSelected = settings.parsedVoiceMode == VoiceMode.NATURAL_AI &&
                            settings.selectedVoiceId == preset.id
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) ElevatedPlumCard else DeepPlumSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) ElectricViolet else SubtlePlumStroke
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onSelectNaturalVoice(preset) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) ElectricViolet.copy(alpha = 0.28f)
                                            else ObsidianVoid.copy(alpha = 0.5f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = null,
                                        tint = if (isSelected) AcousticCyan else SoftLavender
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${preset.subtitle} • Live voice: ${preset.geminiVoiceName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onPreviewNaturalVoice(preset) },
                                    border = BorderStroke(1.dp, SubtlePlumStroke)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ${preset.name}", tint = AcousticCyan)
                                    Text("Preview", color = SoftLavender)
                                }
                            }
                        }
                    }
                }

                else -> {
                    // --- WHATSAPP & WHATSAPP BUSINESS OGG/OPUS VOICE-NOTE POC TESTING UTILITY ---
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = ElevatedPlumCard,
                            border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = WarmAmber)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "WhatsApp OGG/Opus PoC Testing Utility",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = WarmAmber
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OggOpusHelpTriggerButton(
                                        onOpenFullHelp = { showOggRequirementsHelp = true },
                                        compactLabel = "OGG Spec",
                                        buttonTestTag = "poc_ogg_help_button"
                                    )
                                }
                                Text(
                                    text = "Generate an encoded OGG/Opus voice-note test file, inspect its binary container structure against WhatsApp's expected PTT format, and configure + launch an ACTION_SEND Intent to WhatsApp or WhatsApp Business. Note: Android's public ACTION_SEND cannot override how a receiving WhatsApp build renders external shares (green PTT bubble vs audio track).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val env = pocState.environment
                                Text(
                                    text = "API ${env.apiLevel} • WhatsApp: ${if (env.whatsappAudioReady) "Ready" else if (env.whatsappInstalled) "Installed" else "Not Detected"} • Business (w4b): ${if (env.whatsappBusinessAudioReady) "Ready" else if (env.whatsappBusinessInstalled) "Installed" else "Not Detected"} • OGG Muxer: ${if (env.oggMuxerSupported) "API 29+ Ready" else "Needs API 29+"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AcousticCyan
                                )
                            }
                        }
                    }

                    // Step 1: Generate Test Audio File
                    item {
                        val isPlayingPoc = pocState.lastGeneratedFileName.isNotBlank() &&
                            playbackState.activeFileName == pocState.lastGeneratedFileName &&
                            playbackState.isPlaying

                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = AcousticCyan)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "1. Generate Test Audio File",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = "Audio Signal Source",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftLavender
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PocAudioSource.entries.forEach { source ->
                                        val selected = pocState.selectedSource == source
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectPocAudioSource(source) },
                                            label = { Text(source.label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ElectricViolet.copy(alpha = 0.28f),
                                                selectedLabelColor = AcousticCyan
                                            ),
                                            modifier = Modifier.testTag("poc_source_${source.name.lowercase()}")
                                        )
                                    }
                                }
                                Text(
                                    text = pocState.selectedSource.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (pocState.selectedSource == PocAudioSource.TEXT_TO_SPEECH) {
                                    OutlinedTextField(
                                        value = pocState.sampleText,
                                        onValueChange = onUpdatePocSampleText,
                                        label = { Text("PoC Speech Text") },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = ElectricViolet,
                                            unfocusedBorderColor = SubtlePlumStroke
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("poc_sample_text_input")
                                    )
                                }

                                Text(
                                    text = "Container & File Naming",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftLavender
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PocContainerOption.entries.forEach { option ->
                                        val selected = pocState.selectedContainer == option
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectPocContainer(option) },
                                            label = { Text(option.label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                                selectedLabelColor = AcousticCyan
                                            ),
                                            modifier = Modifier.testTag("poc_container_${option.name.lowercase()}")
                                        )
                                    }
                                }

                                if (!pocState.selectedContainer.useOggOpus) {
                                    TextButton(
                                        onClick = { showOggRequirementsHelp = true },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("poc_m4a_warning_help_button")
                                    ) {
                                        Text(
                                            text = "Note: M4A/AAC intentionally fails OGG/Opus check — tap for spec",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WarmAmber
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = onGeneratePocFile,
                                        enabled = !pocState.isPreparingPayload,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricViolet,
                                            contentColor = Color(0xFF14082E)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("poc_generate_file_button")
                                    ) {
                                        if (pocState.isPreparingPayload) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Encoding...")
                                        } else {
                                            Text("Generate Test File")
                                        }
                                    }

                                    if (pocState.lastGeneratedFileName.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = onTogglePocPlayback,
                                            border = BorderStroke(1.dp, SubtlePlumStroke),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("poc_play_file_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isPlayingPoc) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPlayingPoc) "Pause test audio" else "Play test audio",
                                                tint = AcousticCyan
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (isPlayingPoc) "Pause" else "Play", color = SoftLavender)
                                        }
                                    }
                                }

                                if (pocState.lastGeneratedFileName.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, SubtlePlumStroke),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Generated: ${pocState.lastGeneratedFileName} (${pocState.lastGeneratedFileBytes} bytes)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = AcousticCyan,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Step 2: Verify File Structure Meets WhatsApp's Expected Format
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = AcousticCyan)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "2. Verify OGG/Opus Structure",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        OggOpusHelpTriggerButton(
                                            onOpenFullHelp = { showOggRequirementsHelp = true },
                                            buttonTestTag = "poc_step2_help_button"
                                        )
                                        OutlinedButton(
                                            onClick = onVerifyPocStructure,
                                            enabled = pocState.lastGeneratedFileName.isNotBlank() && !pocState.isPreparingPayload,
                                            border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.5f)),
                                            modifier = Modifier.testTag("poc_verify_structure_button")
                                        ) {
                                            Text("Re-Verify", color = AcousticCyan)
                                        }
                                    }
                                }

                                val report = pocState.structureReport
                                if (report == null) {
                                    Text(
                                        text = "Generate a test file in Step 1 to parse OggS page framing, OpusHead (mono 16kHz), OpusTags, BOS/EOS flags, and audio packet count.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid.copy(alpha = 0.7f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (report.meetsWhatsAppVoiceNoteSpec) AcousticCyan.copy(alpha = 0.7f) else WarmAmber.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = report.summary,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (report.meetsWhatsAppVoiceNoteSpec) AcousticCyan else WarmAmber
                                            )
                                            Text(
                                                text = "Pages: ${report.oggPageCount} (BOS=${report.hasBosFlag}, EOS=${report.hasEosFlag}) • OpusHead v${report.opusVersion} • Channels: ${report.channelCount} • Rate: ${report.inputSampleRateHz} Hz • Audio Packets: ${report.audioDataPacketCount}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SoftLavender
                                            )

                                            report.checks.forEach { check ->
                                                val (checkIcon, checkTint) = when (check.status) {
                                                    OggOpusCheckStatus.PASS -> Icons.Rounded.CheckCircle to AcousticCyan
                                                    OggOpusCheckStatus.WARN -> Icons.Rounded.WarningAmber to WarmAmber
                                                    OggOpusCheckStatus.FAIL -> Icons.Rounded.ErrorOutline to RoseError
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.Top,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Icon(
                                                        imageVector = checkIcon,
                                                        contentDescription = check.status.name,
                                                        tint = checkTint,
                                                        modifier = Modifier.size(16.dp).padding(top = 2.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Column {
                                                        Text(
                                                            text = check.label,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = check.detail,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }

                                            if (!report.meetsWhatsAppVoiceNoteSpec) {
                                                OutlinedButton(
                                                    onClick = { showOggRequirementsHelp = true },
                                                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.65f)),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("poc_failure_help_button")
                                                ) {
                                                    Text(
                                                        text = "Why did this fail? View OGG/Opus Requirements",
                                                        color = WarmAmber
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Step 3: Set Up & Launch WhatsApp / WhatsApp Business Intent
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Science, contentDescription = null, tint = AcousticCyan)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "3. Set Up & Send Intent",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = "Target App",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftLavender
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WhatsAppTargetApp.entries.forEach { target ->
                                        val selected = pocState.selectedTargetApp == target
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectPocTargetApp(target) },
                                            label = { Text(target.label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ElectricViolet.copy(alpha = 0.28f),
                                                selectedLabelColor = AcousticCyan
                                            ),
                                            modifier = Modifier.testTag("poc_target_${target.name.lowercase()}")
                                        )
                                    }
                                }

                                Text(
                                    text = "Intent MIME Type",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftLavender
                                )
                                val mimeOptions = listOf(
                                    "audio/ogg; codecs=opus",
                                    "audio/ogg",
                                    "audio/mp4",
                                    "audio/*"
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    mimeOptions.forEach { mime ->
                                        val selected = pocState.selectedMimeType == mime
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectPocMimeType(mime) },
                                            label = { Text(mime, style = MaterialTheme.typography.labelSmall) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                                selectedLabelColor = AcousticCyan
                                            )
                                        )
                                    }
                                }

                                Text(
                                    text = "Quick Preset Matrix",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftLavender
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PocVariant.entries.forEach { variant ->
                                        val selected = pocState.selectedVariant == variant
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectPocVariant(variant) },
                                            label = { Text(variant.title, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = pocState.targetPhone,
                                    onValueChange = onUpdatePocTargetPhone,
                                    label = { Text("Optional Recipient Phone (adds jid extra)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ElectricViolet,
                                        unfocusedBorderColor = SubtlePlumStroke
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("poc_target_phone_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onSetupPocIntent,
                                        enabled = pocState.lastGeneratedFileName.isNotBlank() && !pocState.isPreparingPayload,
                                        border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("poc_setup_intent_button")
                                    ) {
                                        Text("Set Up Intent", color = AcousticCyan)
                                    }

                                    Button(
                                        onClick = onLaunchPocIntent,
                                        enabled = pocState.lastGeneratedFileName.isNotBlank() && !pocState.isPreparingPayload,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AcousticCyan,
                                            contentColor = Color(0xFF032325)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("poc_send_intent_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Send Intent")
                                    }
                                }

                                Button(
                                    onClick = onRunPocTest,
                                    enabled = !pocState.isPreparingPayload,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricViolet,
                                        contentColor = Color(0xFF14082E)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("run_whatsapp_poc_button")
                                ) {
                                    if (pocState.isPreparingPayload) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("Encoding & Verifying...")
                                    } else {
                                        Text("1-Tap: Generate, Verify & Send to ${pocState.selectedTargetApp.label}")
                                    }
                                }

                                pocState.preparedIntent?.let { prepared ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.6f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "Prepared Intent Inspector",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = ElectricViolet
                                            )
                                            Text(
                                                text = "Action: ${prepared.action}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SoftLavender
                                            )
                                            Text(
                                                text = "Package: ${prepared.targetPackage.ifBlank { "System Share Chooser" }} • Installed=${prepared.targetAppInstalled} • ActivityResolves=${prepared.canResolveTargetActivity}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (prepared.canResolveTargetActivity) AcousticCyan else WarmAmber
                                            )
                                            Text(
                                                text = "MIME: ${prepared.mimeType} • ClipData=${prepared.hasClipDataUri} • GrantReadFlag=${prepared.hasReadUriGrantFlag}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SoftLavender
                                            )
                                            Text(
                                                text = "EXTRA_STREAM: ${prepared.contentUri}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            prepared.jidExtra?.let { jid ->
                                                Text(
                                                    text = "jid extra: $jid",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AcousticCyan
                                                )
                                            }
                                        }
                                    }
                                }

                                if (!pocState.errorMessage.isNullOrBlank()) {
                                    Text(
                                        text = pocState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RoseError
                                    )
                                }

                                pocState.lastDispatchResult?.let { dispatch ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "Dispatch Result (${dispatch.targetPackage})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AcousticCyan
                                            )
                                            Text(
                                                text = dispatch.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Step 4: Intent Flag & Compatibility Diagnostics Output
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("poc_diagnostics_card")
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Rounded.BugReport, contentDescription = null, tint = AcousticCyan)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "4. Intent Flag & Version Diagnostics",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (pocState.diagnosticLogs.isNotEmpty()) {
                                        TextButton(
                                            onClick = onClearPocDiagnostics,
                                            modifier = Modifier.testTag("poc_clear_diagnostics_button")
                                        ) {
                                            Text("Clear", color = SoftLavender)
                                        }
                                    }
                                }

                                val diag = pocState.latestDiagnosticReport
                                if (diag == null) {
                                    Text(
                                        text = "Tap Set Up Intent or Send Intent above to inspect active Intent flags (including FLAG_GRANT_READ_URI_PERMISSION), ClipData grants, MIME resolution, and target WhatsApp version.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "Phase: ${diag.phase} @ ${diag.timestampLabel} • Flags Bitmask: ${diag.rawFlagsHex} (${diag.rawFlagsValue})",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = AcousticCyan
                                            )
                                            Text(
                                                text = "Target: ${diag.targetPackage.ifBlank { "System Chooser" }} • Version: ${diag.targetAppVersionName ?: "Not Installed"} (${diag.targetAppVersionCode ?: -1L})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SoftLavender
                                            )
                                            Text(
                                                text = "MIME Match: exact=${diag.exactMimeMatches}, base=${diag.baseMimeMatches} • grantUriPermission(attempted=${diag.explicitGrantAttempted}, ok=${diag.explicitGrantSucceeded})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (diag.resolvedActivities.isNotEmpty()) {
                                                Text(
                                                    text = "Resolved Activity: ${diag.resolvedActivities.joinToString()}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = AcousticCyan
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "Inspected Intent Flags",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SoftLavender
                                    )
                                    diag.flagDiagnostics.forEach { flag ->
                                        val isCriticalUnset = !flag.isSet && flag.flagName == "FLAG_GRANT_READ_URI_PERMISSION"
                                        val badgeColor = when {
                                            isCriticalUnset -> RoseError
                                            flag.isSet -> AcousticCyan
                                            else -> SoftLavender.copy(alpha = 0.55f)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    isCriticalUnset -> Icons.Rounded.ErrorOutline
                                                    flag.isSet -> Icons.Rounded.CheckCircle
                                                    else -> Icons.Rounded.WarningAmber
                                                },
                                                contentDescription = if (flag.isSet) "Set" else "Unset",
                                                tint = badgeColor,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .padding(top = 2.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${flag.flagName} (${flag.hexMask}) — ${if (flag.isSet) "SET" else "UNSET"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = badgeColor
                                                )
                                                Text(
                                                    text = flag.note,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    diag.debugHints.forEach { hint ->
                                        Text(
                                            text = "• $hint",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (hint.startsWith("CRITICAL") || hint.startsWith("MIME")) WarmAmber else SoftLavender
                                        )
                                    }
                                }

                                if (pocState.diagnosticLogs.isNotEmpty()) {
                                    val combinedLogs = pocState.diagnosticLogs.joinToString("\n\n")
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Raw Diagnostic Output (${pocState.diagnosticLogs.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = SoftLavender
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("TalkSend Intent Diagnostics", combinedLogs))
                                                copiedDiagnosticsFeedback = true
                                            },
                                            border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.5f)),
                                            modifier = Modifier.testTag("poc_copy_diagnostics_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = AcousticCyan)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (copiedDiagnosticsFeedback) "Copied" else "Copy Log", color = AcousticCyan)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = ObsidianVoid,
                                        border = BorderStroke(1.dp, SubtlePlumStroke),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = combinedLogs,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = SoftLavender,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Empirical Device Verification Log (${pocRuns.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = SoftLavender
                        )
                    }

                    items(pocRuns, key = { it.id }) { run ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = DeepPlumSurface,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = run.parsedVariant.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = run.parsedOutcome.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AcousticCyan
                                    )
                                }
                                Text(
                                    text = run.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Log observed result on your device:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SoftLavender
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        PocObservedOutcome.NATIVE_VOICE_BUBBLE to "Voice Bubble",
                                        PocObservedOutcome.AUDIO_ATTACHMENT to "Audio File",
                                        PocObservedOutcome.UNSUPPORTED_OR_FAILED to "Failed"
                                    ).forEach { (outcome, label) ->
                                        FilterChip(
                                            selected = run.parsedOutcome == outcome,
                                            onClick = { onUpdatePocOutcome(run.id, outcome, run.notes) },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }

        if (showOggRequirementsHelp) {
            OggOpusRequirementsHelpOverlay(
                selectedContainer = pocState.selectedContainer,
                oggMuxerSupported = pocState.environment.oggMuxerSupported,
                apiLevel = pocState.environment.apiLevel,
                currentReport = pocState.structureReport,
                onDismiss = { showOggRequirementsHelp = false }
            )
        }
    }
}
