package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.PlaybackState
import com.example.audio.rememberVoiceDictationController
import com.example.contacts.DeviceContact
import com.example.data.model.DefaultCalibrationPrompts
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.RecentContact
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceSampleType
import com.example.data.model.VoiceTrainingStage
import com.example.ui.components.LiveAcousticWave
import com.example.ui.components.formatDurationMs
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

@Composable
fun PersonalVoiceStudioScreen(
    consentGranted: Boolean,
    aiCalibrationConsent: Boolean,
    activeVoiceMode: VoiceMode,
    profiles: List<PersonalVoiceProfile>,
    selectedPersonalProfile: PersonalVoiceProfile?,
    personalAiProfile: PersonalAiVoiceProfile?,
    recentContacts: List<RecentContact>,
    voiceTrainingStage: VoiceTrainingStage,
    voiceTrainingDetail: String,
    isGeneratingAiProfile: Boolean,
    isRecordingPersonal: Boolean,
    recordingAmplitude: Float,
    playbackState: PlaybackState,
    onNavigateBack: (() -> Unit)? = null,
    onOpenConsentDialog: () -> Unit,
    onRevokeConsentAndDelete: () -> Unit,
    onToggleAiCalibrationConsent: (Boolean) -> Unit,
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
    onAddManualContactAndCompose: (name: String, phone: String, typedText: String, directProfile: PersonalVoiceProfile?) -> Unit
) {
    if (onNavigateBack != null) {
        BackHandler { onNavigateBack() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightPlum, ObsidianVoid)))
            .testTag("personal_voice_studio_screen")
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onNavigateBack != null) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("personal_voice_studio_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Navigate back",
                                tint = SoftLavender
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Column {
                        Text(
                            text = "Personal Voice Studio",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Consented voice sampling, calibration & training progress",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftLavender
                        )
                    }
                }
            }

            item {
                VoiceStudioContent(
                    consentGranted = consentGranted,
                    aiCalibrationConsent = aiCalibrationConsent,
                    activeVoiceMode = activeVoiceMode,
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
    }
}

@Composable
fun VoiceStudioContent(
    consentGranted: Boolean,
    aiCalibrationConsent: Boolean = true,
    activeVoiceMode: VoiceMode,
    profiles: List<PersonalVoiceProfile>,
    selectedPersonalProfile: PersonalVoiceProfile?,
    personalAiProfile: PersonalAiVoiceProfile?,
    recentContacts: List<RecentContact>,
    voiceTrainingStage: VoiceTrainingStage = VoiceTrainingStage.IDLE,
    voiceTrainingDetail: String = "",
    isGeneratingAiProfile: Boolean,
    isRecordingPersonal: Boolean,
    recordingAmplitude: Float,
    playbackState: PlaybackState,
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
    onAddManualContactAndCompose: (name: String, phone: String, typedText: String, directProfile: PersonalVoiceProfile?) -> Unit
) {
    val context = LocalContext.current
    var sampleType by remember { mutableStateOf(VoiceSampleType.CALIBRATION_PHRASE) }
    var selectedPromptIndex by remember { mutableStateOf(0) }
    var clipLabel by remember { mutableStateOf(DefaultCalibrationPrompts.first().title) }
    var transcript by remember { mutableStateOf(DefaultCalibrationPrompts.first().script) }
    var confirmRevokeDialog by remember { mutableStateOf(false) }
    var customTypedMessage by remember { mutableStateOf("") }
    var selectedRecipientId by remember(recentContacts) {
        mutableStateOf(recentContacts.firstOrNull()?.id)
    }
    var sendUsingDirectEnteredVoice by remember { mutableStateOf(false) }
    var pendingDirectProfileForManualRecipient by remember { mutableStateOf<PersonalVoiceProfile?>(null) }
    var showAddRecipientDialog by remember { mutableStateOf(false) }
    val customMessageDictation = rememberVoiceDictationController { spoken, _ ->
        customTypedMessage = spoken
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartPersonalRecording()
        }
    }

    val audioImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportVoiceUri(
                uri,
                clipLabel.trim().ifBlank { "My Added Voice" },
                transcript.trim()
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        VoiceConsentTogglesCard(
            consentGranted = consentGranted,
            aiCalibrationConsent = aiCalibrationConsent,
            onOpenConsentDialog = onOpenConsentDialog,
            onRequestRevoke = { confirmRevokeDialog = true },
            onToggleAiCalibrationConsent = onToggleAiCalibrationConsent
        )

        if (consentGranted) {
            // Sample Recording Studio Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = DeepPlumSurface,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "1. Add Your Voice (Record or Import)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceSampleType.entries.forEach { type ->
                            FilterChip(
                                selected = sampleType == type,
                                onClick = {
                                    sampleType = type
                                    if (type == VoiceSampleType.CALIBRATION_PHRASE) {
                                        val prompt = DefaultCalibrationPrompts[selectedPromptIndex]
                                        clipLabel = prompt.title
                                        transcript = prompt.script
                                    } else {
                                        clipLabel = "Personal Direct Take"
                                        transcript = "Hey, sending you a quick personal voice message from TalkSend."
                                    }
                                },
                                label = { Text(type.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = AcousticCyan
                                )
                            )
                        }
                    }

                    if (sampleType == VoiceSampleType.CALIBRATION_PHRASE) {
                        Text(
                            text = "Select a calibration script to read naturally:",
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftLavender
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DefaultCalibrationPrompts.size) { index ->
                                val item = DefaultCalibrationPrompts[index]
                                FilterChip(
                                    selected = selectedPromptIndex == index,
                                    onClick = {
                                        selectedPromptIndex = index
                                        clipLabel = item.title
                                        transcript = item.script
                                    },
                                    label = { Text(item.title, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = AcousticCyan
                                    )
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = clipLabel,
                        onValueChange = { clipLabel = it },
                        label = { Text("Sample Label") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricViolet,
                            unfocusedBorderColor = SubtlePlumStroke
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = transcript,
                        onValueChange = { transcript = it },
                        label = { Text("Script / Spoken Phrase") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricViolet,
                            unfocusedBorderColor = SubtlePlumStroke
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    LiveAcousticWave(
                        isAnimating = isRecordingPersonal,
                        amplitude = recordingAmplitude
                    )

                    Button(
                        onClick = {
                            if (isRecordingPersonal) {
                                onStopPersonalRecording(
                                    clipLabel.trim().ifBlank { "Voice Sample" },
                                    sampleType,
                                    transcript.trim()
                                )
                            } else {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    onStartPersonalRecording()
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecordingPersonal) RoseError else ElectricViolet,
                            contentColor = if (isRecordingPersonal) Color.White else Color(0xFF14082E)
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("studio_record_button")
                    ) {
                        Icon(
                            imageVector = if (isRecordingPersonal) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isRecordingPersonal) "Stop & Save Voice Sample" else "Record Voice Sample")
                    }

                    OutlinedButton(
                        onClick = { audioImportLauncher.launch(arrayOf("audio/*")) },
                        enabled = !isRecordingPersonal,
                        border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("studio_import_voice_button")
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = AcousticCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import Audio File From Device", color = AcousticCyan)
                    }
                }
            }

            // Step 2: Voice Training & Multi-Stage Calibration Progress
            VoiceTrainingProgressCard(
                profiles = profiles,
                personalAiProfile = personalAiProfile,
                selectedPersonalProfile = selectedPersonalProfile,
                activeVoiceMode = activeVoiceMode,
                aiCalibrationConsent = aiCalibrationConsent,
                voiceTrainingStage = voiceTrainingStage,
                voiceTrainingDetail = voiceTrainingDetail,
                isGeneratingAiProfile = isGeneratingAiProfile,
                isRecordingPersonal = isRecordingPersonal,
                onGenerateAiProfile = onGenerateAiProfile,
                onActivateAiProfile = onActivateAiProfile,
                onPreviewAiProfile = onPreviewAiProfile
            )

            // Step 3: Send Message Using Entered or Trained Voice
            val selectedRecent = recentContacts.firstOrNull { it.id == selectedRecipientId }
                ?: recentContacts.firstOrNull()
            val activeEnteredVoice = selectedPersonalProfile ?: profiles.firstOrNull()
            val hasAnyVoiceAvailable = personalAiProfile != null || profiles.isNotEmpty()
            val useDirectVoiceClip = sendUsingDirectEnteredVoice && profiles.isNotEmpty()

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(
                    1.dp,
                    if (personalAiProfile != null || activeEnteredVoice != null) ElectricViolet.copy(alpha = 0.65f) else SubtlePlumStroke
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = AcousticCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "3. Send Message Using Your Voice",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useDirectVoiceClip && hasAnyVoiceAvailable,
                            onClick = { sendUsingDirectEnteredVoice = false },
                            enabled = hasAnyVoiceAvailable,
                            label = { Text("Speak Typed Text (My Voice)", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                selectedLabelColor = SoftLavender
                            ),
                            modifier = Modifier.testTag("studio_send_mode_ai")
                        )
                        FilterChip(
                            selected = useDirectVoiceClip,
                            onClick = { sendUsingDirectEnteredVoice = true },
                            enabled = profiles.isNotEmpty(),
                            label = { Text("Send Original Clip As-Is", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                selectedLabelColor = AcousticCyan
                            ),
                            modifier = Modifier.testTag("studio_send_mode_entered")
                        )
                    }

                    if (profiles.isNotEmpty()) {
                        Text(
                            text = if (useDirectVoiceClip) {
                                "Select which entered clip to send directly:"
                            } else {
                                "Active entered voice (click any to calibrate & use):"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftLavender
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(profiles, key = { it.id }) { voiceEntry ->
                                val picked = activeEnteredVoice?.id == voiceEntry.id
                                FilterChip(
                                    selected = picked,
                                    onClick = { onSelectPersonalProfile(voiceEntry) },
                                    label = { Text(voiceEntry.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = AcousticCyan
                                    )
                                )
                            }
                        }
                    }

                    Text(
                        text = when {
                            useDirectVoiceClip && activeEnteredVoice != null ->
                                "Sends your original saved clip \"${activeEnteredVoice.label}\" (${formatDurationMs(activeEnteredVoice.durationMs)}) as-is to WhatsApp or Business."
                            personalAiProfile != null ->
                                "Type or dictate anything below. TalkSend uses your calibrated \"${personalAiProfile.profileName}\" style (${personalAiProfile.toneStyle}) to speak those exact new words."
                            activeEnteredVoice != null ->
                                "Type or dictate anything below. TalkSend will match the pitch and cadence of \"${activeEnteredVoice.label}\" and speak your new words."
                            else ->
                                "Record or import at least 1 voice sample in Step 1 so you can speak anything you type or dictate."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Select Recipient",
                        style = MaterialTheme.typography.labelSmall,
                        color = SoftLavender
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentContacts, key = { it.id }) { contact ->
                            FilterChip(
                                selected = selectedRecent?.id == contact.id,
                                onClick = { selectedRecipientId = contact.id },
                                label = { Text(contact.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = AcousticCyan
                                )
                            )
                        }
                        item {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    pendingDirectProfileForManualRecipient = if (useDirectVoiceClip) activeEnteredVoice else null
                                    showAddRecipientDialog = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Enter Contact") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = false,
                                onClick = onOpenContactsTab,
                                label = { Text("Browse All") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customTypedMessage,
                        onValueChange = { customTypedMessage = it },
                        label = {
                            Text(
                                if (useDirectVoiceClip) "Message note / caption (optional)"
                                else "Type or dictate anything you want your voice note to say"
                            )
                        },
                        placeholder = {
                            Text(
                                if (customMessageDictation.isListening) "Listening... speak what your voice should say"
                                else "e.g. Hey! Just wrapping up a meeting, I'll call you in 15 minutes."
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { customMessageDictation.toggleListening() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("studio_dictate_message_button")
                            ) {
                                Icon(
                                    imageVector = if (customMessageDictation.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = if (customMessageDictation.isListening) "Stop voice dictation" else "Dictate message by voice",
                                    tint = if (customMessageDictation.isListening) RoseError else AcousticCyan
                                )
                            }
                        },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AcousticCyan,
                            unfocusedBorderColor = SubtlePlumStroke,
                            focusedContainerColor = ObsidianVoid.copy(alpha = 0.5f),
                            unfocusedContainerColor = ObsidianVoid.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_custom_message_input")
                    )

                    customMessageDictation.errorMessage?.let { dictErr ->
                        Text(
                            text = dictErr,
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmAmber
                        )
                    }

                    val canSendDirect = useDirectVoiceClip && activeEnteredVoice != null
                    val canSendCalibrated = !useDirectVoiceClip && hasAnyVoiceAvailable && customTypedMessage.isNotBlank()

                    Button(
                        onClick = {
                            val directChoice = if (useDirectVoiceClip) activeEnteredVoice else null
                            if (selectedRecent != null) {
                                val contact = DeviceContact(
                                    id = selectedRecent.id,
                                    displayName = selectedRecent.displayName,
                                    phoneNumber = selectedRecent.phoneNumber,
                                    initials = selectedRecent.initials
                                )
                                if (directChoice != null) {
                                    onSendWithEnteredVoice(contact, directChoice, customTypedMessage)
                                } else {
                                    onComposeCustomText(contact, customTypedMessage, null)
                                }
                            } else {
                                pendingDirectProfileForManualRecipient = directChoice
                                showAddRecipientDialog = true
                            }
                        },
                        enabled = (canSendDirect || canSendCalibrated) && !isGeneratingAiProfile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AcousticCyan,
                            contentColor = Color(0xFF032325)
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("studio_speak_custom_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            when {
                                useDirectVoiceClip && activeEnteredVoice != null && selectedRecent != null ->
                                    "Send Clip \"${activeEnteredVoice.label}\" to ${selectedRecent.displayName}"
                                useDirectVoiceClip && activeEnteredVoice != null ->
                                    "Pick Recipient & Send Clip \"${activeEnteredVoice.label}\""
                                selectedRecent != null ->
                                    "Speak in My Voice for ${selectedRecent.displayName}"
                                else ->
                                    "Pick Recipient & Speak in My Voice"
                            }
                        )
                    }

                    Text(
                        text = "Honesty Note: TalkSend analyzes your entered audio's pitch register and cadence (plus Gemini prosody calibration when enabled) to speak any typed or dictated text—or send your saved clip verbatim via Send Original Clip As-Is.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }

            // Step 4: Entered & Recorded Voices List
            if (profiles.isNotEmpty()) {
                Text(
                    text = "Your Entered Voices (${profiles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = SoftLavender
                )
                profiles.forEach { profile ->
                    val isPlaying = playbackState.activeFileName == profile.localFileName && playbackState.isPlaying
                    val isSelected = activeVoiceMode == VoiceMode.PERSONAL_VOICE &&
                        selectedPersonalProfile?.id == profile.id
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) ElevatedPlumCard else DeepPlumSurface,
                        border = BorderStroke(1.dp, if (isSelected) AcousticCyan else SubtlePlumStroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onSelectPersonalProfile(profile) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onTogglePlayFile(profile.localFileName) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(AcousticCyan.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause sample" else "Play sample",
                                    tint = AcousticCyan
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${profile.parsedSampleType.label} • ${formatDurationMs(profile.durationMs)}" +
                                        if (isSelected) " • Active Voice" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) AcousticCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (selectedRecent != null) {
                                        onSendWithEnteredVoice(
                                            DeviceContact(
                                                id = selectedRecent.id,
                                                displayName = selectedRecent.displayName,
                                                phoneNumber = selectedRecent.phoneNumber,
                                                initials = selectedRecent.initials
                                            ),
                                            profile,
                                            customTypedMessage
                                        )
                                    } else {
                                        onSelectPersonalProfile(profile)
                                        pendingDirectProfileForManualRecipient = profile
                                        showAddRecipientDialog = true
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("studio_send_${profile.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send message with ${profile.label}",
                                    tint = AcousticCyan
                                )
                            }
                            IconButton(
                                onClick = { onSelectPersonalProfile(profile) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = if (isSelected) "Active voice" else "Use ${profile.label}",
                                    tint = if (isSelected) AcousticCyan else SoftLavender.copy(alpha = 0.45f)
                                )
                            }
                            IconButton(
                                onClick = { onDeletePersonalProfile(profile) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("studio_delete_${profile.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete voice sample",
                                    tint = RoseError
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmRevokeDialog) {
        AlertDialog(
            onDismissRequest = { confirmRevokeDialog = false },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = RoseError) },
            title = { Text("Revoke Consent & Wipe Samples?") },
            text = {
                Text("This will revoke Personal Voice consent, clear your generated Personal AI Voice Profile, and delete all local recordings.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRevokeDialog = false
                        onRevokeConsentAndDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White)
                ) {
                    Text("Revoke & Wipe")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevokeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddRecipientDialog) {
        AddManualContactDialog(
            initialName = "",
            onDismiss = {
                pendingDirectProfileForManualRecipient = null
                showAddRecipientDialog = false
            },
            onConfirm = { name, phone ->
                val direct = pendingDirectProfileForManualRecipient
                pendingDirectProfileForManualRecipient = null
                showAddRecipientDialog = false
                val msg = customTypedMessage.trim().ifBlank {
                    if (direct != null) direct.transcript.ifBlank { "Voice message (${direct.label})" }
                    else "Hello $name!"
                }
                onAddManualContactAndCompose(name, phone, msg, direct)
            }
        )
    }
}
