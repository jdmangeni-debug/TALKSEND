package com.example.ui.modals

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.PlaybackState
import com.example.audio.rememberVoiceDictationController
import com.example.contacts.ContactResolutionResult
import com.example.contacts.DeviceContact
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceSampleType
import com.example.data.model.WhatsAppTargetApp
import com.example.ui.DisambiguationPrompt
import com.example.ui.LiveConversationState
import com.example.ui.MessageDraftPreview
import com.example.ui.TargetAppVerificationPrompt
import com.example.whatsapp.WhatsAppEnvironmentStatus
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.LiveAcousticWave
import com.example.ui.components.formatDurationMs
import com.example.ui.screens.AddManualContactDialog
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveConversationSheet(
    liveState: LiveConversationState,
    draftCommandText: String,
    onDraftCommandChange: (String) -> Unit,
    onStartLiveSession: () -> Unit,
    onStopLiveSession: () -> Unit,
    onInterpretDraftCommand: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var micDenied by remember { mutableStateOf(false) }
    val draftDictation = rememberVoiceDictationController { spoken, _ ->
        onDraftCommandChange(spoken)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micDenied = false
            onStartLiveSession()
        } else {
            micDenied = true
        }
    }

    LaunchedEffect(Unit) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            onStartLiveSession()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MidnightPlum
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AcousticCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Gemini 3.8 Live Conversation",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Live AI", tint = SoftLavender)
                }
            }

            LiveAcousticWave(
                isAnimating = liveState is LiveConversationState.Active,
                amplitude = if (liveState is LiveConversationState.Active) 0.85f else 0.2f
            )

            when (liveState) {
                LiveConversationState.Connecting -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AcousticCyan)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Connecting to Gemini 3.8 Live...", color = SoftLavender)
                    }
                }
                is LiveConversationState.Active -> {
                    Text(
                        text = "Live session active (${liveState.voiceName}). Speak naturally to compose or refine your voice note.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AcousticCyan
                    )
                }
                is LiveConversationState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = liveState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                LiveConversationState.Idle -> {
                    Text(
                        text = if (micDenied) "Microphone permission is required for live voice dialogue." else "Session paused.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (liveState is LiveConversationState.Active || liveState is LiveConversationState.Connecting) {
                    Button(
                        onClick = onStopLiveSession,
                        colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("End Voice Stream")
                    }
                } else {
                    Button(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) onStartLiveSession() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet, contentColor = Color(0xFF14082E))
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reconnect Live Mic")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DeepPlumSurface,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Handoff Command to Message Preview",
                            style = MaterialTheme.typography.titleSmall,
                            color = SoftLavender
                        )
                        TextButton(
                            onClick = {
                                if (!draftDictation.isListening) {
                                    onStopLiveSession()
                                }
                                draftDictation.toggleListening()
                            },
                            modifier = Modifier.testTag("live_dictate_command_button")
                        ) {
                            Icon(
                                imageVector = if (draftDictation.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (draftDictation.isListening) "Stop dictation" else "Voice dictation to draft",
                                tint = if (draftDictation.isListening) RoseError else AcousticCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (draftDictation.isListening) "Listening..." else "Dictate Draft",
                                color = if (draftDictation.isListening) RoseError else AcousticCyan
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draftCommandText,
                        onValueChange = onDraftCommandChange,
                        placeholder = {
                            Text(
                                if (draftDictation.isListening) "Listening... speak your command"
                                else "e.g. Send KAX a WhatsApp voice note saying hello."
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    draftDictation.errorMessage?.let { dictErr ->
                        Text(
                            text = dictErr,
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmAmber
                        )
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            onInterpretDraftCommand(draftCommandText)
                        },
                        enabled = draftCommandText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Parse & Preview Voice Note")
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDisambiguationSheet(
    prompt: DisambiguationPrompt,
    hasContactsPermission: Boolean,
    onRequestContactsPermission: () -> Unit,
    onSelectCandidate: (DeviceContact) -> Unit,
    onAddManualContact: (name: String, phone: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MidnightPlum
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = WarmAmber)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Confirm Exact Recipient",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "You asked to message \"${prompt.command.recipientQuery}\" saying \"${prompt.command.messageText}\". TalkSend never assumes an ambiguous contact—please confirm who should receive this voice note.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (val res = prompt.resolution) {
                is ContactResolutionResult.AmbiguousMatches -> {
                    res.candidates.forEach { candidate ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ElevatedPlumCard,
                            border = BorderStroke(1.dp, SubtlePlumStroke),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectCandidate(candidate) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(candidate.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(candidate.phoneNumber, style = MaterialTheme.typography.bodySmall, color = AcousticCyan)
                                }
                                Text("Confirm", style = MaterialTheme.typography.labelLarge, color = AcousticCyan)
                            }
                        }
                    }
                }
                is ContactResolutionResult.NotFound,
                is ContactResolutionResult.ExactSingleMatch -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DeepPlumSurface,
                        border = BorderStroke(1.dp, SubtlePlumStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (hasContactsPermission) {
                                "No saved contact matched \"${prompt.command.recipientQuery}\". Add their number below to confirm."
                            } else {
                                "Device contacts access hasn't been granted yet, and no recent contact matched \"${prompt.command.recipientQuery}\"."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (!hasContactsPermission) {
                OutlinedButton(
                    onClick = onRequestContactsPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Allow Contacts Access to Search Device")
                }
            }

            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet, contentColor = Color(0xFF14082E)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Enter \"${prompt.command.recipientQuery}\" Phone Number")
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showAddDialog) {
        AddManualContactDialog(
            initialName = prompt.command.recipientQuery,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, phone ->
                showAddDialog = false
                onAddManualContact(name, phone)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagePreviewSheet(
    preview: MessageDraftPreview,
    playbackState: PlaybackState,
    personalVoiceConsent: Boolean,
    isRecordingPersonal: Boolean,
    recordingAmplitude: Float,
    selectedWhatsAppTarget: WhatsAppTargetApp,
    whatsAppEnvironment: WhatsAppEnvironmentStatus,
    onSelectWhatsAppTarget: (WhatsAppTargetApp) -> Unit,
    onEditTextChange: (String) -> Unit,
    onRegenerateSpeech: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSeekPlayback: (Long) -> Unit,
    onStartDirectTake: () -> Boolean,
    onStopDirectTake: () -> Unit,
    onOpenConsentDialog: () -> Unit,
    onConfirmAndSend: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isEditingText by remember { mutableStateOf(false) }
    var showFinalSendConfirmation by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartDirectTake()
    }

    val isPlayingThis = preview.audio != null &&
        playbackState.activeFileName == preview.audio.fileName &&
        playbackState.isPlaying
    val durationMs = preview.audio?.durationMs ?: 0L
    val progress = if (preview.audio != null &&
        playbackState.activeFileName == preview.audio.fileName &&
        playbackState.durationMs > 0
    ) {
        (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MidnightPlum
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Message Preview",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Preview", tint = SoftLavender)
                }
            }

            // Recipient Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ElevatedPlumCard,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(AcousticCyan.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(preview.recipient.initials, color = AcousticCyan, style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(preview.recipient.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${preview.recipient.phoneNumber} • ${preview.voiceLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftLavender
                        )
                    }
                }
            }

            if (preview.reasoningSummary.isNotBlank()) {
                Text(
                    text = "AI Note: ${preview.reasoningSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AcousticCyan
                )
            }

            // Message Text + Edit toggle
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DeepPlumSurface,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Message Text", style = MaterialTheme.typography.labelLarge, color = SoftLavender)
                        TextButton(onClick = { isEditingText = !isEditingText }) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isEditingText) "Done" else "Edit")
                        }
                    }

                    if (isEditingText) {
                        OutlinedTextField(
                            value = preview.messageText,
                            onValueChange = onEditTextChange,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricViolet,
                                unfocusedBorderColor = SubtlePlumStroke
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("preview_edit_text_input")
                        )
                    } else {
                        Text(
                            text = preview.messageText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Audio Message Bubble Waveform + Play/Pause
            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = 6.dp,
                    bottomEnd = 20.dp
                ),
                color = ObsidianVoid.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, if (isPlayingThis) AcousticCyan.copy(alpha = 0.6f) else SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = AcousticCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Audio Message • ${formatDurationMs(durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = AcousticCyan
                            )
                        }
                        if (isPlayingThis) {
                            Text(
                                text = "${formatDurationMs(playbackState.currentPositionMs)} / ${formatDurationMs(durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftLavender
                            )
                        }
                    }

                    if (preview.isSynthesizing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AcousticCyan, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Generating voice audio...", color = SoftLavender)
                        }
                    } else if (isRecordingPersonal) {
                        LiveAcousticWave(isAnimating = true, amplitude = recordingAmplitude)
                        Button(
                            onClick = onStopDirectTake,
                            colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Stop Personal Recording")
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            IconButton(
                                onClick = onTogglePlayback,
                                enabled = preview.audio != null,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlayingThis) AcousticCyan else ElectricViolet)
                                    .testTag("preview_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlayingThis) "Pause audio message" else "Play audio message",
                                    tint = if (isPlayingThis) Color(0xFF032325) else Color(0xFF14082E)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            AudioWaveformVisualizer(
                                peaks = preview.audio?.waveformPeaks.orEmpty(),
                                progressFraction = progress,
                                isPlaying = isPlayingThis,
                                onSeekFraction = { frac ->
                                    if (durationMs > 0) onSeekPlayback((durationMs * frac).toLong())
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = formatDurationMs(durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = AcousticCyan
                            )
                        }
                    }

                    if (!preview.synthesisError.isNullOrBlank()) {
                        Text(preview.synthesisError, style = MaterialTheme.typography.bodySmall, color = RoseError)
                    }
                }
            }

            // Action Row: Regenerate / Personal Take
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRegenerateSpeech,
                    enabled = !preview.isSynthesizing && !isRecordingPersonal,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("preview_regenerate_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Regenerate")
                }

                OutlinedButton(
                    onClick = {
                        if (!personalVoiceConsent) {
                            onOpenConsentDialog()
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) onStartDirectTake()
                            else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !isRecordingPersonal,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp), tint = AcousticCyan)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Record Take")
                }
            }

            // Destination App: WhatsApp vs WhatsApp Business
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DeepPlumSurface,
                border = BorderStroke(1.dp, SubtlePlumStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Verified App (16kHz Opus-in-OGG)",
                            style = MaterialTheme.typography.labelLarge,
                            color = SoftLavender
                        )
                        val isTargetReady = when (selectedWhatsAppTarget) {
                            WhatsAppTargetApp.WHATSAPP -> whatsAppEnvironment.whatsappAudioReady
                            WhatsAppTargetApp.WHATSAPP_BUSINESS -> whatsAppEnvironment.whatsappBusinessAudioReady
                            WhatsAppTargetApp.SYSTEM_CHOOSER -> true
                        }
                        Text(
                            text = if (isTargetReady) "App Ready" else "App Not Detected",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isTargetReady) AcousticCyan else WarmAmber
                        )
                    }
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(WhatsAppTargetApp.entries) { target ->
                            val isSelected = selectedWhatsAppTarget == target
                            val installedHint = when (target) {
                                WhatsAppTargetApp.WHATSAPP -> if (whatsAppEnvironment.whatsappInstalled) "" else " (N/A)"
                                WhatsAppTargetApp.WHATSAPP_BUSINESS -> if (whatsAppEnvironment.whatsappBusinessInstalled) "" else " (N/A)"
                                WhatsAppTargetApp.SYSTEM_CHOOSER -> ""
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectWhatsAppTarget(target) },
                                label = {
                                    Text(
                                        text = "${target.label}$installedHint",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricViolet.copy(alpha = 0.28f),
                                    selectedLabelColor = AcousticCyan
                                ),
                                modifier = Modifier.testTag("target_app_${target.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = if (selectedWhatsAppTarget == WhatsAppTargetApp.WHATSAPP_BUSINESS) {
                            "Targeted to WhatsApp Business (com.whatsapp.w4b) with explicit FileProvider URI permissions."
                        } else if (selectedWhatsAppTarget == WhatsAppTargetApp.WHATSAPP) {
                            "Targeted to WhatsApp (com.whatsapp) with explicit FileProvider URI permissions."
                        } else {
                            "Opens Android System Share Chooser so you can pick any installed messaging app."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Confirm & Continue
            Button(
                onClick = { showFinalSendConfirmation = true },
                enabled = preview.audio != null && !preview.isSynthesizing && !isRecordingPersonal,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AcousticCyan,
                    contentColor = Color(0xFF032325)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("preview_confirm_continue_button")
            ) {
                Text("Confirm & Transfer to ${selectedWhatsAppTarget.label}", style = MaterialTheme.typography.labelLarge)
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showFinalSendConfirmation) {
        AlertDialog(
            onDismissRequest = { showFinalSendConfirmation = false },
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = WarmAmber) },
            title = { Text("Confirm ${selectedWhatsAppTarget.label} Transfer") },
            text = {
                Text(
                    "TalkSend will transfer this OGG/Opus voice recording for ${preview.recipient.displayName} (${preview.recipient.phoneNumber}) to ${selectedWhatsAppTarget.label} using Android's FileProvider share intent. Note: WhatsApp may display externally shared audio as a standard audio track rather than a native PTT bubble depending on app version."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinalSendConfirmation = false
                        onConfirmAndSend()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet, contentColor = Color(0xFF14082E)),
                    modifier = Modifier.testTag("final_confirm_send_button")
                ) {
                    Text("Transfer to ${selectedWhatsAppTarget.label}")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinalSendConfirmation = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun PersonalVoiceConsentDialog(
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personal Voice Consent") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "By enabling Personal Voice Mode, you confirm:",
                    style = MaterialTheme.typography.titleSmall
                )
                Text("1. You are recording your own voice or have explicit authorization.", style = MaterialTheme.typography.bodySmall)
                Text("2. TalkSend only records when you tap Record—never secretly or in the background.", style = MaterialTheme.typography.bodySmall)
                Text("3. Audio files remain private on your device and can be deleted or consent revoked anytime in Settings.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = AcousticCyan, contentColor = Color(0xFF032325)),
                modifier = Modifier.testTag("accept_consent_button")
            ) {
                Text("I Consent")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Decline") }
        }
    )
}

@Composable
fun VerifyTargetAppDialog(
    prompt: TargetAppVerificationPrompt,
    environment: WhatsAppEnvironmentStatus,
    onRefreshEnvironment: () -> Unit,
    onConfirmTarget: (WhatsAppTargetApp) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTarget by remember(prompt.suggestedTarget) { mutableStateOf(prompt.suggestedTarget) }
    val isPreGeneration = prompt.pendingGeneration != null

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = AcousticCyan
            )
        },
        title = {
            Text(
                if (isPreGeneration) "Verify App Before Generating"
                else "Verify Messaging App"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isPreGeneration) {
                        "Confirm whether TalkSend should generate and prepare this voice note for WhatsApp or WhatsApp Business (${prompt.pendingGeneration?.recipient?.displayName.orEmpty()}):"
                    } else {
                        "Choose and verify which messaging app TalkSend should prepare and target for voice notes:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                WhatsAppTargetApp.entries.forEach { target ->
                    val isSelected = selectedTarget == target
                    val (statusText, statusColor) = when (target) {
                        WhatsAppTargetApp.WHATSAPP -> when {
                            environment.whatsappAudioReady -> "Installed • Audio Ready" to AcousticCyan
                            environment.whatsappInstalled -> "Installed" to SoftLavender
                            else -> "Not Installed on Device" to WarmAmber
                        }
                        WhatsAppTargetApp.WHATSAPP_BUSINESS -> when {
                            environment.whatsappBusinessAudioReady -> "Installed • Audio Ready" to AcousticCyan
                            environment.whatsappBusinessInstalled -> "Installed" to SoftLavender
                            else -> "Not Installed on Device" to WarmAmber
                        }
                        WhatsAppTargetApp.SYSTEM_CHOOSER -> "Always Available (Share Sheet)" to SoftLavender
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) ElevatedPlumCard else DeepPlumSurface,
                        border = BorderStroke(1.dp, if (isSelected) AcousticCyan else SubtlePlumStroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedTarget = target }
                            .testTag("verify_option_${target.name.lowercase()}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = target.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) AcousticCyan else MaterialTheme.colorScheme.onSurface
                                )
                                if (target.packageName.isNotBlank()) {
                                    Text(
                                        text = target.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                    }
                }

                TextButton(
                    onClick = onRefreshEnvironment,
                    modifier = Modifier.testTag("verify_recheck_apps_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = SoftLavender)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-check Installed Apps", color = SoftLavender)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmTarget(selectedTarget) },
                colors = ButtonDefaults.buttonColors(containerColor = AcousticCyan, contentColor = Color(0xFF032325)),
                modifier = Modifier.testTag("confirm_verify_target_button")
            ) {
                Text(
                    if (isPreGeneration) "Verify & Generate"
                    else "Verify ${selectedTarget.label}"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
