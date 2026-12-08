package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackState
import com.example.audio.rememberVoiceDictationController
import com.example.contacts.DeviceContact
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.RecentContact
import com.example.data.model.UserSettings
import com.example.data.model.VoiceMessageRecord
import com.example.data.model.VoiceMode
import com.example.data.model.WhatsAppTargetApp
import com.example.ui.FirestoreUiState
import com.example.ui.LiveConversationState
import com.example.ui.components.AnimatedLiveMicButton
import com.example.ui.components.AsyncDrawableImage
import com.example.ui.components.AudioWaveformVisualizer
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
import com.example.whatsapp.WhatsAppEnvironmentStatus
import java.util.Calendar

@Composable
fun HomeScreen(
    userSettingsState: FirestoreUiState<UserSettings>,
    recentContactsState: FirestoreUiState<List<RecentContact>>,
    voiceMessagesState: FirestoreUiState<List<VoiceMessageRecord>>,
    personalAiProfile: PersonalAiVoiceProfile?,
    enteredVoicesCount: Int = 0,
    activeEnteredVoiceLabel: String? = null,
    commandInput: String,
    isInterpretingCommand: Boolean,
    commandFeedback: String?,
    liveState: LiveConversationState,
    playbackState: PlaybackState,
    selectedWhatsAppTarget: WhatsAppTargetApp,
    isTargetAppVerified: Boolean,
    whatsAppEnvironment: WhatsAppEnvironmentStatus,
    onCommandInputChange: (String) -> Unit,
    onSubmitInstruction: (String) -> Unit,
    onComposeCustomMessage: (
        recipientQuery: String,
        typedText: String,
        selectedRecipient: DeviceContact?,
        usePersonalVoice: Boolean
    ) -> Unit,
    onOpenLiveConversation: () -> Unit,
    onVerifyTargetApp: () -> Unit,
    onSelectRecentContact: (DeviceContact) -> Unit,
    onOpenContactsTab: () -> Unit,
    onOpenVoiceLibraryTab: () -> Unit,
    onOpenVoiceHistoryTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onOpenMessagePreview: (VoiceMessageRecord) -> Unit,
    onToggleMessagePlayback: (VoiceMessageRecord) -> Unit,
    onSeekMessageFraction: (VoiceMessageRecord, Float) -> Unit = { _, _ -> },
    onDeleteMessage: (VoiceMessageRecord) -> Unit
) {
    val settings = (userSettingsState as? FirestoreUiState.Success)?.data
    val displayName = settings?.displayName?.takeIf { it.isNotBlank() } ?: "there"
    val recentContacts = (recentContactsState as? FirestoreUiState.Success)?.data.orEmpty()
    val voiceMessages = (voiceMessagesState as? FirestoreUiState.Success)?.data.orEmpty()
    val hasAnyPersonalVoice = personalAiProfile != null || enteredVoicesCount > 0
    var composeExactMode by remember { mutableStateOf(false) }
    var exactRecipientQuery by remember { mutableStateOf("") }
    var exactTypedText by remember { mutableStateOf("") }
    var selectedExactContactId by remember(recentContacts) { mutableStateOf<String?>(null) }
    var usePersonalVoiceForExact by remember(hasAnyPersonalVoice) {
        mutableStateOf(hasAnyPersonalVoice)
    }
    val commandDictation = rememberVoiceDictationController { spoken, _ ->
        onCommandInputChange(spoken)
    }
    val exactMessageDictation = rememberVoiceDictationController { spoken, _ ->
        exactTypedText = spoken
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MidnightPlum, ObsidianVoid, ObsidianVoid)
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .testTag("home_lazy_column"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. TalkSend Logo, Greeting & Settings shortcut
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncDrawableImage(
                            resId = R.drawable.img_talksend_icon,
                            contentDescription = "TalkSend logo",
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, ElectricViolet.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "TalkSend",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${greetingForHour()}, $displayName",
                                style = MaterialTheme.typography.bodySmall,
                                color = AcousticCyan
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenSettingsTab,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(DeepPlumSurface)
                            .border(1.dp, SubtlePlumStroke, CircleShape)
                            .testTag("home_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Open Settings",
                            tint = SoftLavender
                        )
                    }
                }
            }

            // 2. Large Animated Microphone Hero Card (Always starts Gemini 3.8 Live conversation)
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = DeepPlumSurface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ElectricViolet.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = AcousticCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Gemini 3.8 Live Voice Assistant",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SoftLavender
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        AnimatedLiveMicButton(
                            isActive = liveState is LiveConversationState.Active,
                            onClick = onOpenLiveConversation
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Tap microphone to speak with TalkSend",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Dictate who to message, brainstorm wording, or confirm details live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Text Input: AI Instruction Command OR Type Exact Message
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = ElevatedPlumCard.copy(alpha = 0.85f),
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
                                text = if (composeExactMode) "Type Any Voice Note" else "Instruction Command",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (composeExactMode) {
                                    if (usePersonalVoiceForExact && hasAnyPersonalVoice) "My Voice Ready" else "Exact Text"
                                } else {
                                    "Gemini 4 Carbon"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = AcousticCyan
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !composeExactMode,
                                onClick = { composeExactMode = false },
                                label = { Text("AI Instruction", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                    selectedLabelColor = SoftLavender
                                ),
                                modifier = Modifier.testTag("home_mode_instruction")
                            )
                            FilterChip(
                                selected = composeExactMode,
                                onClick = { composeExactMode = true },
                                label = { Text("Type Any Text", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = AcousticCyan
                                ),
                                modifier = Modifier.testTag("home_mode_exact_text")
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (!composeExactMode) {
                            OutlinedTextField(
                                value = commandInput,
                                onValueChange = onCommandInputChange,
                                placeholder = {
                                    Text(
                                        if (commandDictation.isListening) "Listening... speak your command"
                                        else "Try: \"Send KAX a WhatsApp voice note saying hello.\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                },
                                singleLine = false,
                                maxLines = 3,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { onSubmitInstruction(commandInput) }),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { commandDictation.toggleListening() },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("home_voice_dictation_button")
                                        ) {
                                            Icon(
                                                imageVector = if (commandDictation.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                                contentDescription = if (commandDictation.isListening) "Stop voice input" else "Dictate command by voice",
                                                tint = if (commandDictation.isListening) RoseError else SoftLavender
                                            )
                                        }
                                        IconButton(
                                            onClick = { onSubmitInstruction(commandInput) },
                                            enabled = !isInterpretingCommand,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("home_send_command_button")
                                        ) {
                                            if (isInterpretingCommand) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    color = AcousticCyan,
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                                    contentDescription = "Interpret messaging instruction",
                                                    tint = AcousticCyan
                                                )
                                            }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricViolet,
                                    unfocusedBorderColor = SubtlePlumStroke,
                                    focusedContainerColor = ObsidianVoid.copy(alpha = 0.6f),
                                    unfocusedContainerColor = ObsidianVoid.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_command_input")
                            )

                            commandDictation.errorMessage?.let { dictErr ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = dictErr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmAmber
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val quickPrompts = listOf(
                                    "Send KAX a WhatsApp voice note saying hello.",
                                    "Tell Alex I'm running 10 minutes late."
                                )
                                items(quickPrompts) { prompt ->
                                    AssistChip(
                                        onClick = {
                                            onCommandInputChange(prompt)
                                            onSubmitInstruction(prompt)
                                        },
                                        label = {
                                            Text(
                                                text = prompt,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = DeepPlumSurface,
                                            labelColor = SoftLavender
                                        ),
                                        border = BorderStroke(1.dp, SubtlePlumStroke)
                                    )
                                }
                            }
                        } else {
                            val selectedRecent = recentContacts.firstOrNull { it.id == selectedExactContactId }
                            if (recentContacts.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(recentContacts, key = { it.id }) { contact ->
                                        FilterChip(
                                            selected = selectedExactContactId == contact.id,
                                            onClick = {
                                                selectedExactContactId = if (selectedExactContactId == contact.id) null else contact.id
                                                if (selectedExactContactId != null) {
                                                    exactRecipientQuery = contact.displayName
                                                }
                                            },
                                            label = { Text(contact.displayName, style = MaterialTheme.typography.labelSmall) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                                selectedLabelColor = AcousticCyan
                                            )
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            OutlinedTextField(
                                value = exactRecipientQuery,
                                onValueChange = {
                                    exactRecipientQuery = it
                                    selectedExactContactId = null
                                },
                                label = { Text("Recipient name or number") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ElectricViolet,
                                    unfocusedBorderColor = SubtlePlumStroke,
                                    focusedContainerColor = ObsidianVoid.copy(alpha = 0.6f),
                                    unfocusedContainerColor = ObsidianVoid.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_exact_recipient_input")
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = exactTypedText,
                                onValueChange = { exactTypedText = it },
                                label = { Text("Anything you want your voice note to say") },
                                placeholder = {
                                    Text(
                                        if (exactMessageDictation.isListening) "Listening... speak what your voice should say"
                                        else "Type or dictate exact words for TalkSend to speak..."
                                    )
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { exactMessageDictation.toggleListening() },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("home_exact_voice_dictation_button")
                                    ) {
                                        Icon(
                                            imageVector = if (exactMessageDictation.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                            contentDescription = if (exactMessageDictation.isListening) "Stop voice dictation" else "Dictate message by voice",
                                            tint = if (exactMessageDictation.isListening) RoseError else AcousticCyan
                                        )
                                    }
                                },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AcousticCyan,
                                    unfocusedBorderColor = SubtlePlumStroke,
                                    focusedContainerColor = ObsidianVoid.copy(alpha = 0.6f),
                                    unfocusedContainerColor = ObsidianVoid.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_exact_message_input")
                            )

                            exactMessageDictation.errorMessage?.let { dictErr ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = dictErr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmAmber
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = usePersonalVoiceForExact && hasAnyPersonalVoice,
                                    onClick = {
                                        if (hasAnyPersonalVoice) {
                                            usePersonalVoiceForExact = true
                                        } else {
                                            onOpenVoiceLibraryTab()
                                        }
                                    },
                                    label = {
                                        Text(
                                            if (hasAnyPersonalVoice) {
                                                activeEnteredVoiceLabel ?: personalAiProfile?.profileName ?: "My Voice"
                                            } else {
                                                "Enter Your Voice ->"
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AcousticCyan.copy(alpha = 0.22f),
                                        selectedLabelColor = AcousticCyan
                                    )
                                )
                                FilterChip(
                                    selected = !usePersonalVoiceForExact || !hasAnyPersonalVoice,
                                    onClick = { usePersonalVoiceForExact = false },
                                    label = { Text("Natural AI", style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                        selectedLabelColor = SoftLavender
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = {
                                    val deviceRecipient = selectedRecent?.let {
                                        DeviceContact(it.id, it.displayName, it.phoneNumber, it.initials)
                                    }
                                    onComposeCustomMessage(
                                        exactRecipientQuery,
                                        exactTypedText,
                                        deviceRecipient,
                                        usePersonalVoiceForExact && hasAnyPersonalVoice
                                    )
                                },
                                enabled = exactTypedText.isNotBlank() && (selectedRecent != null || exactRecipientQuery.isNotBlank()),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AcousticCyan,
                                    contentColor = Color(0xFF032325)
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("home_exact_speak_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Speak & Preview Voice Note")
                            }
                        }

                        if (!commandFeedback.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = commandFeedback,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3b. WhatsApp vs WhatsApp Business Verification Card
            item {
                val targetInstalled = when (selectedWhatsAppTarget) {
                    WhatsAppTargetApp.WHATSAPP -> whatsAppEnvironment.whatsappInstalled
                    WhatsAppTargetApp.WHATSAPP_BUSINESS -> whatsAppEnvironment.whatsappBusinessInstalled
                    WhatsAppTargetApp.SYSTEM_CHOOSER -> true
                }
                val accentColor = if (isTargetAppVerified && targetInstalled) AcousticCyan else WarmAmber
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DeepPlumSurface,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onVerifyTargetApp)
                        .testTag("home_verify_target_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Target App: ${selectedWhatsAppTarget.label}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    append(if (isTargetAppVerified) "Verified" else "Tap to verify WhatsApp vs Business")
                                    append(" • WA: ${if (whatsAppEnvironment.whatsappInstalled) "Ready" else "No"}")
                                    append(" • Business: ${if (whatsAppEnvironment.whatsappBusinessInstalled) "Ready" else "No"}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = accentColor
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isTargetAppVerified) "Switch" else "Verify",
                            style = MaterialTheme.typography.labelLarge,
                            color = AcousticCyan
                        )
                    }
                }
            }

            // 4. Voice Studio & AI Voices Shortcut Card
            item {
                val activeVoiceSummary = when {
                    activeEnteredVoiceLabel != null && settings?.parsedVoiceMode == VoiceMode.PERSONAL_VOICE ->
                        "Entered Voice Active: $activeEnteredVoiceLabel • Ready to send"
                    personalAiProfile != null && settings?.parsedVoiceMode == VoiceMode.PERSONAL_VOICE ->
                        "My Voice Active: ${personalAiProfile.profileName} • Speak anything you type"
                    enteredVoicesCount > 0 ->
                        "$enteredVoicesCount entered voice(s) ready • Tap to send or train AI profile"
                    personalAiProfile != null ->
                        "Calibrated: ${personalAiProfile.profileName} • Tap to use or recalibrate"
                    settings?.parsedVoiceMode == VoiceMode.PERSONAL_VOICE ->
                        "Personal Voice Mode • Tap to enter your voice sample"
                    else ->
                        "Enter your voice in Studio so notes speak anything you type"
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = DeepPlumSurface,
                    border = BorderStroke(1.dp, SubtlePlumStroke),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenVoiceLibraryTab)
                        .testTag("home_voice_library_shortcut")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(ElectricViolet.copy(alpha = 0.25f), AcousticCyan.copy(alpha = 0.2f))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = AcousticCyan
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Enter Your Voice • Voice Studio",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = activeVoiceSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Open Voice Library",
                            tint = SoftLavender
                        )
                    }
                }
            }

            // 5. Recent Contacts
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Contacts",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Browse all",
                        style = MaterialTheme.typography.labelLarge,
                        color = AcousticCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenContactsTab)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (recentContacts.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = DeepPlumSurface.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, SubtlePlumStroke),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenContactsTab)
                    ) {
                        Text(
                            text = "No recent recipients yet. Tap here to pick or add a WhatsApp contact.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentContacts, key = { it.id }) { contact ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = ElevatedPlumCard,
                                border = BorderStroke(1.dp, SubtlePlumStroke),
                                modifier = Modifier
                                    .width(126.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        onSelectRecentContact(
                                            DeviceContact(
                                                id = contact.id,
                                                displayName = contact.displayName,
                                                phoneNumber = contact.phoneNumber,
                                                initials = contact.initials
                                            )
                                        )
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(ElectricViolet.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = contact.initials.ifBlank { "?" },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = SoftLavender
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = contact.phoneNumber,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Recent Voice Messages
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Voice Messages",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "View history",
                        style = MaterialTheme.typography.labelLarge,
                        color = AcousticCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenVoiceHistoryTab)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("home_view_history_button")
                    )
                }
            }

            if (voiceMessages.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = DeepPlumSurface.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, SubtlePlumStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Your voice note drafts and dispatched messages will appear here with waveform playback and one-tap deletion.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(voiceMessages, key = { it.id }) { msg ->
                    val isActiveFile = msg.localFileName.isNotBlank() &&
                        playbackState.activeFileName == msg.localFileName
                    val isThisPlaying = isActiveFile && playbackState.isPlaying
                    val effectiveDurationMs = if (isActiveFile && playbackState.durationMs > 0L) {
                        playbackState.durationMs
                    } else {
                        msg.durationMs
                    }
                    val progress = if (isActiveFile && playbackState.durationMs > 0L) {
                        (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val bubbleShape = RoundedCornerShape(
                        topStart = 22.dp,
                        topEnd = 22.dp,
                        bottomStart = 6.dp,
                        bottomEnd = 22.dp
                    )

                    Surface(
                        shape = bubbleShape,
                        color = DeepPlumSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isThisPlaying) AcousticCyan.copy(alpha = 0.65f) else SubtlePlumStroke
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(bubbleShape)
                            .clickable { onOpenMessagePreview(msg) }
                            .testTag("home_audio_bubble_${msg.id}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = AcousticCyan.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, AcousticCyan.copy(alpha = 0.4f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.GraphicEq,
                                                    contentDescription = null,
                                                    tint = AcousticCyan,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Audio Message • ${formatDurationMs(effectiveDurationMs)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AcousticCyan
                                                )
                                            }
                                        }
                                        Text(
                                            text = "To ${msg.recipientName}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${msg.voiceLabel} • ${msg.parsedStatus.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SoftLavender
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteMessage(msg) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete voice message",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = msg.messageText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomStart = 6.dp,
                                    bottomEnd = 18.dp
                                ),
                                color = ElevatedPlumCard.copy(alpha = 0.85f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isThisPlaying) AcousticCyan.copy(alpha = 0.5f) else SubtlePlumStroke
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    IconButton(
                                        onClick = { onToggleMessagePlayback(msg) },
                                        enabled = msg.localFileName.isNotBlank(),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(if (isThisPlaying) AcousticCyan else ElectricViolet.copy(alpha = 0.25f))
                                            .testTag("home_play_${msg.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isThisPlaying) "Pause audio message" else "Play audio message",
                                            tint = if (isThisPlaying) Color(0xFF032325) else SoftLavender
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    AudioWaveformVisualizer(
                                        peaks = msg.waveformPeaks,
                                        progressFraction = progress,
                                        isPlaying = isThisPlaying,
                                        onSeekFraction = { frac -> onSeekMessageFraction(msg, frac) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isActiveFile) {
                                            "${formatDurationMs(playbackState.currentPositionMs)} / ${formatDurationMs(effectiveDurationMs)}"
                                        } else {
                                            formatDurationMs(effectiveDurationMs)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AcousticCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

private fun greetingForHour(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}
