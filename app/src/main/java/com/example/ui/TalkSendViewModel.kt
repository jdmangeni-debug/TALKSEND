@file:OptIn(PublicPreviewAPI::class)

package com.example.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.InterpretedCommand
import com.example.ai.TalkSendAiService
import com.example.audio.AudioEngine
import com.example.audio.PlaybackState
import com.example.audio.SynthesizedAudioResult
import com.example.contacts.ContactResolutionResult
import com.example.contacts.ContactsService
import com.example.contacts.DeviceContact
import com.example.data.model.DefaultNaturalVoices
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.NaturalVoicePreset
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.PocAudioSource
import com.example.data.model.PocContainerOption
import com.example.data.model.PocObservedOutcome
import com.example.data.model.PocVariant
import com.example.data.model.RecentContact
import com.example.data.model.UserSettings
import com.example.data.model.VoiceMessageRecord
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceSampleType
import com.example.data.model.VoiceTrainingStage
import com.example.data.model.WhatsAppPocRun
import com.example.data.model.WhatsAppTargetApp
import com.example.data.repository.TalkSendRepository
import com.example.whatsapp.IntentDiagnosticReport
import com.example.whatsapp.OggOpusStructureReport
import com.example.whatsapp.OggOpusVerifier
import com.example.whatsapp.PreparedWhatsAppIntent
import com.example.whatsapp.WhatsAppDispatchResult
import com.example.whatsapp.WhatsAppDispatcher
import com.example.whatsapp.WhatsAppEnvironmentStatus
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface FirestoreUiState<out T> {
    data object Loading : FirestoreUiState<Nothing>
    data class Success<T>(val data: T) : FirestoreUiState<T>
    data class Error(val message: String) : FirestoreUiState<Nothing>
}

sealed interface LiveConversationState {
    data object Idle : LiveConversationState
    data object Connecting : LiveConversationState
    data class Active(val voiceName: String) : LiveConversationState
    data class Error(val message: String) : LiveConversationState
}

data class MessageDraftPreview(
    val existingMessageId: String? = null,
    val recipient: DeviceContact,
    val messageText: String,
    val voiceMode: VoiceMode,
    val voiceLabel: String,
    val audio: SynthesizedAudioResult?,
    val isSynthesizing: Boolean = false,
    val synthesisError: String? = null,
    val reasoningSummary: String = "",
    val toneHint: String = "Natural"
)

data class DisambiguationPrompt(
    val command: InterpretedCommand,
    val resolution: ContactResolutionResult
)

data class PendingGenerationPayload(
    val recipient: DeviceContact,
    val messageText: String,
    val reasoningSummary: String = "",
    val toneHint: String = "Natural",
    val sendRawDirectSample: Boolean = false
)

data class TargetAppVerificationPrompt(
    val suggestedTarget: WhatsAppTargetApp,
    val pendingGeneration: PendingGenerationPayload? = null
)

data class PocUiState(
    val environment: WhatsAppEnvironmentStatus,
    val selectedVariant: PocVariant = PocVariant.OGG_OPUS_CODEC_MIME,
    val selectedTargetApp: WhatsAppTargetApp = WhatsAppTargetApp.WHATSAPP,
    val selectedSource: PocAudioSource = PocAudioSource.SYNTHETIC_16KHZ_SIGNAL,
    val selectedContainer: PocContainerOption = PocContainerOption.OGG_OPUS_PTT,
    val selectedMimeType: String = "audio/ogg; codecs=opus",
    val sampleText: String = "TalkSend technical proof of concept voice note check.",
    val targetPhone: String = "",
    val isPreparingPayload: Boolean = false,
    val lastGeneratedFileName: String = "",
    val lastGeneratedFileBytes: Long = 0L,
    val structureReport: OggOpusStructureReport? = null,
    val preparedIntent: PreparedWhatsAppIntent? = null,
    val lastDispatchResult: WhatsAppDispatchResult? = null,
    val latestDiagnosticReport: IntentDiagnosticReport? = null,
    val diagnosticLogs: List<String> = emptyList(),
    val errorMessage: String? = null
)

class TalkSendViewModel(
    private val repository: TalkSendRepository,
    private val aiService: TalkSendAiService,
    private val audioEngine: AudioEngine,
    private val contactsService: ContactsService,
    private val whatsAppDispatcher: WhatsAppDispatcher,
    val currentUserId: String,
    private val currentUserDisplayName: String
) : ViewModel() {

    val userSettings: StateFlow<FirestoreUiState<UserSettings>> =
        repository.observeUserSettings(currentUserId)
            .map<UserSettings?, FirestoreUiState<UserSettings>> { settings ->
                FirestoreUiState.Success(
                    settings ?: UserSettings(
                        userId = currentUserId,
                        displayName = currentUserDisplayName
                    )
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing userSettings", root)
                emit(FirestoreUiState.Error(root.message ?: "Failed to load settings"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirestoreUiState.Loading
            )

    val recentContacts: StateFlow<FirestoreUiState<List<RecentContact>>> =
        repository.observeRecentContacts(currentUserId)
            .map<List<RecentContact>, FirestoreUiState<List<RecentContact>>> { FirestoreUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing recentContacts", root)
                emit(FirestoreUiState.Error(root.message ?: "Failed to load recent contacts"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirestoreUiState.Loading
            )

    val voiceMessages: StateFlow<FirestoreUiState<List<VoiceMessageRecord>>> =
        repository.observeVoiceMessages(currentUserId)
            .map<List<VoiceMessageRecord>, FirestoreUiState<List<VoiceMessageRecord>>> { FirestoreUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing voiceMessages", root)
                emit(FirestoreUiState.Error(root.message ?: "Failed to load voice history"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirestoreUiState.Loading
            )

    val voiceProfiles: StateFlow<FirestoreUiState<List<PersonalVoiceProfile>>> =
        repository.observeVoiceProfiles(currentUserId)
            .map<List<PersonalVoiceProfile>, FirestoreUiState<List<PersonalVoiceProfile>>> { FirestoreUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing voiceProfiles", root)
                emit(FirestoreUiState.Error(root.message ?: "Failed to load voice profiles"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirestoreUiState.Loading
            )

    val pocRuns: StateFlow<FirestoreUiState<List<WhatsAppPocRun>>> =
        repository.observePocRuns(currentUserId)
            .map<List<WhatsAppPocRun>, FirestoreUiState<List<WhatsAppPocRun>>> { FirestoreUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing pocRuns", root)
                emit(FirestoreUiState.Error(root.message ?: "Failed to load PoC logs"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirestoreUiState.Loading
            )

    private val _commandInput = MutableStateFlow("")
    val commandInput: StateFlow<String> = _commandInput.asStateFlow()

    private val _isInterpretingCommand = MutableStateFlow(false)
    val isInterpretingCommand: StateFlow<Boolean> = _isInterpretingCommand.asStateFlow()

    private val _commandFeedback = MutableStateFlow<String?>(null)
    val commandFeedback: StateFlow<String?> = _commandFeedback.asStateFlow()

    private val _liveState = MutableStateFlow<LiveConversationState>(LiveConversationState.Idle)
    val liveState: StateFlow<LiveConversationState> = _liveState.asStateFlow()

    private val _isLiveSheetOpen = MutableStateFlow(false)
    val isLiveSheetOpen: StateFlow<Boolean> = _isLiveSheetOpen.asStateFlow()

    private val _deviceContacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val deviceContacts: StateFlow<List<DeviceContact>> = _deviceContacts.asStateFlow()

    private val _hasContactsPermission = MutableStateFlow(contactsService.hasContactsPermission())
    val hasContactsPermission: StateFlow<Boolean> = _hasContactsPermission.asStateFlow()

    private val _contactSearchQuery = MutableStateFlow("")
    val contactSearchQuery: StateFlow<String> = _contactSearchQuery.asStateFlow()

    private val _disambiguationPrompt = MutableStateFlow<DisambiguationPrompt?>(null)
    val disambiguationPrompt: StateFlow<DisambiguationPrompt?> = _disambiguationPrompt.asStateFlow()

    private val _activePreview = MutableStateFlow<MessageDraftPreview?>(null)
    val activePreview: StateFlow<MessageDraftPreview?> = _activePreview.asStateFlow()

    private val _selectedPersonalProfile = MutableStateFlow<PersonalVoiceProfile?>(null)
    val selectedPersonalProfile: StateFlow<PersonalVoiceProfile?> = _selectedPersonalProfile.asStateFlow()

    private val _personalAiProfile = MutableStateFlow<PersonalAiVoiceProfile?>(null)
    val personalAiProfile: StateFlow<PersonalAiVoiceProfile?> = _personalAiProfile.asStateFlow()

    private val _isGeneratingAiProfile = MutableStateFlow(false)
    val isGeneratingAiProfile: StateFlow<Boolean> = _isGeneratingAiProfile.asStateFlow()

    private val _voiceTrainingStage = MutableStateFlow(VoiceTrainingStage.IDLE)
    val voiceTrainingStage: StateFlow<VoiceTrainingStage> = _voiceTrainingStage.asStateFlow()

    private val _voiceTrainingDetail = MutableStateFlow("")
    val voiceTrainingDetail: StateFlow<String> = _voiceTrainingDetail.asStateFlow()

    private val _aiCalibrationConsent = MutableStateFlow(true)
    val aiCalibrationConsent: StateFlow<Boolean> = _aiCalibrationConsent.asStateFlow()

    private val _isRecordingPersonal = MutableStateFlow(false)
    val isRecordingPersonal: StateFlow<Boolean> = _isRecordingPersonal.asStateFlow()

    private val _showConsentDialog = MutableStateFlow(false)
    val showConsentDialog: StateFlow<Boolean> = _showConsentDialog.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = audioEngine.playbackState
    val recordingAmplitude: StateFlow<Float> = audioEngine.recordingAmplitude

    private val _pocState = MutableStateFlow(
        PocUiState(
            environment = WhatsAppEnvironmentStatus(
                whatsappInstalled = false,
                whatsappBusinessInstalled = false,
                oggMuxerSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                apiLevel = Build.VERSION.SDK_INT
            )
        )
    )
    val pocState: StateFlow<PocUiState> = _pocState.asStateFlow()

    private val _selectedWhatsAppTarget = MutableStateFlow(WhatsAppTargetApp.WHATSAPP)
    val selectedWhatsAppTarget: StateFlow<WhatsAppTargetApp> = _selectedWhatsAppTarget.asStateFlow()

    private val _isTargetAppVerified = MutableStateFlow(false)
    val isTargetAppVerified: StateFlow<Boolean> = _isTargetAppVerified.asStateFlow()

    private val _targetVerificationPrompt = MutableStateFlow<TargetAppVerificationPrompt?>(null)
    val targetVerificationPrompt: StateFlow<TargetAppVerificationPrompt?> = _targetVerificationPrompt.asStateFlow()

    private var liveSession: LiveSession? = null
    private var playbackTickerJob: Job? = null
    private val repairedMessageIds = mutableSetOf<String>()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val loadedProfile = audioEngine.loadPersonalAiVoiceProfile(currentUserId)
            _personalAiProfile.value = loadedProfile
            _aiCalibrationConsent.value = audioEngine.loadAiCalibrationOptIn(currentUserId)
            if (loadedProfile != null) {
                _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
                _voiceTrainingDetail.value = "Calibrated profile: ${loadedProfile.profileName}"
            }
            val savedTarget = audioEngine.loadVerifiedTargetApp(currentUserId)
            val env = whatsAppDispatcher.inspectEnvironment()
            val resolvedInitialTarget = savedTarget ?: if (!env.whatsappInstalled && env.whatsappBusinessInstalled) {
                WhatsAppTargetApp.WHATSAPP_BUSINESS
            } else {
                WhatsAppTargetApp.WHATSAPP
            }
            _pocState.value = _pocState.value.copy(
                environment = env,
                selectedTargetApp = resolvedInitialTarget
            )
            if (savedTarget != null) {
                _selectedWhatsAppTarget.value = savedTarget
                _isTargetAppVerified.value = true
            } else if (!env.whatsappInstalled && env.whatsappBusinessInstalled) {
                _selectedWhatsAppTarget.value = WhatsAppTargetApp.WHATSAPP_BUSINESS
            }
            if (contactsService.hasContactsPermission()) {
                _hasContactsPermission.value = true
                _deviceContacts.value = contactsService.loadDeviceContacts()
            }
            repository.ensureUserSettings(currentUserDisplayName).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to initialize user profile."
            }
        }
        startPlaybackTicker()
        observeAndRepairLegacyWaveforms()
    }

    private fun observeAndRepairLegacyWaveforms() {
        viewModelScope.launch(Dispatchers.IO) {
            voiceMessages.collectLatest { state ->
                val records = (state as? FirestoreUiState.Success)?.data ?: return@collectLatest
                for (record in records) {
                    if (record.id.isBlank() || record.id in repairedMessageIds) continue
                    if (record.localFileName.isBlank()) {
                        repairedMessageIds.add(record.id)
                        continue
                    }
                    val file = audioEngine.getVoiceAudioFile(record.localFileName)
                    if (!file.exists()) {
                        repairedMessageIds.add(record.id)
                        continue
                    }
                    val maxPeak = record.waveformPeaks.maxOrNull() ?: 0.0
                    val minPeak = record.waveformPeaks.minOrNull() ?: 0.0
                    val isFlatOrEmpty = record.waveformPeaks.isEmpty() || (maxPeak - minPeak) < 0.08
                    val needsDuration = record.durationMs <= 0L
                    if (!isFlatOrEmpty && !needsDuration) {
                        repairedMessageIds.add(record.id)
                        continue
                    }
                    repairedMessageIds.add(record.id)
                    val peaks = if (isFlatOrEmpty) {
                        audioEngine.extractAudioWaveform(file, targetBars = 48)
                    } else {
                        record.waveformPeaks
                    }
                    val durationMs = if (needsDuration) {
                        audioEngine.readAudioDurationMs(file)
                    } else {
                        record.durationMs
                    }
                    repository.saveVoiceMessage(
                        messageId = record.id,
                        recipientName = record.recipientName,
                        recipientPhone = record.recipientPhone,
                        messageText = record.messageText,
                        voiceMode = record.parsedVoiceMode,
                        voiceLabel = record.voiceLabel,
                        durationMs = durationMs,
                        deliveryStatus = record.parsedStatus,
                        localFileName = record.localFileName,
                        mimeType = record.mimeType,
                        waveformPeaks = peaks
                    )
                }
            }
        }
    }

    private fun startPlaybackTicker() {
        playbackTickerJob?.cancel()
        playbackTickerJob = viewModelScope.launch {
            playbackState
                .map { it.isPlaying }
                .distinctUntilChanged()
                .collectLatest { isPlaying ->
                    while (isPlaying) {
                        audioEngine.pollPlaybackProgress()
                        delay(80L)
                    }
                }
        }
    }

    fun updateCommandInput(text: String) {
        _commandInput.value = text
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun clearCommandFeedback() {
        _commandFeedback.value = null
    }

    // --- Live AI Conversation (gemini-3.8-live) ---

    fun openLiveSheet() {
        _isLiveSheetOpen.value = true
    }

    fun closeLiveSheet() {
        stopLiveConversation()
        _isLiveSheetOpen.value = false
    }

    @SuppressLint("MissingPermission")
    fun startLiveConversation() {
        if (_liveState.value is LiveConversationState.Connecting ||
            _liveState.value is LiveConversationState.Active
        ) return

        val preset = currentVoicePreset()
        viewModelScope.launch {
            _liveState.value = LiveConversationState.Connecting
            try {
                val session = aiService.connectLiveVoiceSession(preset.geminiVoiceName)
                liveSession = session
                session.startAudioConversation()
                _liveState.value = LiveConversationState.Active(preset.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live AI session failed", e)
                liveSession = null
                _liveState.value = LiveConversationState.Error(
                    e.localizedMessage ?: "Unable to start Gemini Live conversation."
                )
            }
        }
    }

    fun stopLiveConversation() {
        viewModelScope.launch {
            try {
                liveSession?.stopAudioConversation()
                liveSession?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing LiveSession", e)
            } finally {
                liveSession = null
                _liveState.value = LiveConversationState.Idle
            }
        }
    }

    // --- Command Interpretation (gemini-4-carbon with ThinkingLevel.HIGH) ---

    fun submitInstruction(instruction: String = _commandInput.value) {
        val clean = instruction.trim()
        if (clean.isBlank()) {
            _commandFeedback.value = "Type an instruction like \"Send KAX a WhatsApp voice note saying hello.\""
            return
        }
        viewModelScope.launch {
            _isInterpretingCommand.value = true
            _commandFeedback.value = null
            val result = aiService.interpretCommand(clean)
            _isInterpretingCommand.value = false

            result.onSuccess { cmd ->
                when (cmd.action) {
                    "SEND_VOICE_NOTE" -> {
                        if (cmd.recipientQuery.isBlank() || cmd.messageText.isBlank()) {
                            _commandFeedback.value = cmd.clarificationQuestion.ifBlank {
                                "Please specify both the recipient and message text."
                            }
                        } else {
                            handleInterpretedCommand(cmd)
                        }
                    }
                    else -> {
                        _commandFeedback.value = cmd.clarificationQuestion.ifBlank {
                            cmd.reasoningSummary.ifBlank {
                                "Could not identify a clear recipient and voice message. Try: \"Send KAX a WhatsApp voice note saying hello.\""
                            }
                        }
                    }
                }
            }.onFailure { error ->
                _commandFeedback.value = error.localizedMessage ?: "AI interpretation failed."
            }
        }
    }

    private fun handleInterpretedCommand(cmd: InterpretedCommand) {
        val recent = (recentContacts.value as? FirestoreUiState.Success)?.data.orEmpty()
        val resolution = contactsService.resolveContactQuery(
            query = cmd.recipientQuery,
            deviceContacts = _deviceContacts.value,
            recentContacts = recent
        )

        val hintedTarget = when (cmd.targetAppHint) {
            "WHATSAPP_BUSINESS" -> WhatsAppTargetApp.WHATSAPP_BUSINESS
            "WHATSAPP" -> WhatsAppTargetApp.WHATSAPP
            else -> null
        }

        when (resolution) {
            is ContactResolutionResult.ExactSingleMatch -> {
                openMessagePreviewForRecipient(
                    recipient = resolution.contact,
                    messageText = cmd.messageText,
                    reasoningSummary = cmd.reasoningSummary,
                    toneHint = cmd.toneHint,
                    hintedTarget = hintedTarget
                )
            }
            is ContactResolutionResult.AmbiguousMatches,
            is ContactResolutionResult.NotFound -> {
                // Never assume an ambiguous contact is the right recipient!
                _disambiguationPrompt.value = DisambiguationPrompt(cmd, resolution)
            }
        }
    }

    fun dismissDisambiguation() {
        _disambiguationPrompt.value = null
    }

    fun confirmDisambiguatedRecipient(contact: DeviceContact) {
        val prompt = _disambiguationPrompt.value ?: return
        _disambiguationPrompt.value = null
        val hintedTarget = when (prompt.command.targetAppHint) {
            "WHATSAPP_BUSINESS" -> WhatsAppTargetApp.WHATSAPP_BUSINESS
            "WHATSAPP" -> WhatsAppTargetApp.WHATSAPP
            else -> null
        }
        openMessagePreviewForRecipient(
            recipient = contact,
            messageText = prompt.command.messageText,
            reasoningSummary = prompt.command.reasoningSummary,
            toneHint = prompt.command.toneHint,
            hintedTarget = hintedTarget
        )
    }

    // --- Contacts ---

    fun onContactsPermissionResult(granted: Boolean) {
        _hasContactsPermission.value = granted
        if (granted) {
            refreshDeviceContacts()
        }
    }

    fun refreshDeviceContacts() {
        viewModelScope.launch {
            _hasContactsPermission.value = contactsService.hasContactsPermission()
            if (_hasContactsPermission.value) {
                _deviceContacts.value = contactsService.loadDeviceContacts()
            }
        }
    }

    fun updateContactSearchQuery(query: String) {
        _contactSearchQuery.value = query
    }

    fun addManualContactAndDraft(displayName: String, phoneNumber: String, draftText: String = "") {
        val cleanName = displayName.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isBlank() || cleanPhone.isBlank()) {
            _bannerMessage.value = "Enter both a contact name and phone number."
            return
        }
        viewModelScope.launch {
            repository.upsertRecentContact(cleanName, cleanPhone).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save contact."
            }
            val contact = DeviceContact(
                id = cleanPhone,
                displayName = cleanName,
                phoneNumber = cleanPhone,
                initials = cleanName.split(" ").filter { it.isNotBlank() }.take(2)
                    .joinToString("") { it.first().uppercase() }.ifBlank { "?" }
            )
            val prompt = _disambiguationPrompt.value
            if (prompt != null) {
                _disambiguationPrompt.value = null
                val hintedTarget = when (prompt.command.targetAppHint) {
                    "WHATSAPP_BUSINESS" -> WhatsAppTargetApp.WHATSAPP_BUSINESS
                    "WHATSAPP" -> WhatsAppTargetApp.WHATSAPP
                    else -> null
                }
                openMessagePreviewForRecipient(
                    recipient = contact,
                    messageText = prompt.command.messageText,
                    reasoningSummary = prompt.command.reasoningSummary,
                    toneHint = prompt.command.toneHint,
                    hintedTarget = hintedTarget
                )
            } else {
                openMessagePreviewForRecipient(
                    recipient = contact,
                    messageText = draftText.ifBlank { "Hello $cleanName!" }
                )
            }
        }
    }

    fun startMessageForContact(contact: DeviceContact) {
        openMessagePreviewForRecipient(
            recipient = contact,
            messageText = "Hey ${contact.displayName}, just sending you a quick voice note!"
        )
    }

    // --- Target App Verification (WhatsApp vs WhatsApp Business) ---

    fun openTargetVerificationDialog() {
        refreshPocEnvironment()
        _targetVerificationPrompt.value = TargetAppVerificationPrompt(
            suggestedTarget = _selectedWhatsAppTarget.value,
            pendingGeneration = null
        )
    }

    fun dismissTargetVerificationDialog() {
        _targetVerificationPrompt.value = null
    }

    fun confirmTargetAppVerification(target: WhatsAppTargetApp) {
        val prompt = _targetVerificationPrompt.value
        _targetVerificationPrompt.value = null
        _selectedWhatsAppTarget.value = target
        _isTargetAppVerified.value = true
        audioEngine.saveVerifiedTargetApp(currentUserId, target)

        val pending = prompt?.pendingGeneration
        if (pending != null) {
            proceedWithMessageGeneration(
                recipient = pending.recipient,
                messageText = pending.messageText,
                reasoningSummary = pending.reasoningSummary,
                toneHint = pending.toneHint,
                sendRawDirectSample = pending.sendRawDirectSample
            )
        } else {
            _bannerMessage.value = "Verified messaging app: ${target.label}"
        }
    }

    // --- Message Preview & Speech Generation ---

    fun openMessagePreviewForRecipient(
        recipient: DeviceContact,
        messageText: String,
        reasoningSummary: String = "",
        toneHint: String = "Natural",
        hintedTarget: WhatsAppTargetApp? = null,
        sendRawDirectSample: Boolean = false
    ) {
        val needsVerification = !_isTargetAppVerified.value ||
            (hintedTarget != null && hintedTarget != _selectedWhatsAppTarget.value)

        if (needsVerification) {
            refreshPocEnvironment()
            _targetVerificationPrompt.value = TargetAppVerificationPrompt(
                suggestedTarget = hintedTarget ?: _selectedWhatsAppTarget.value,
                pendingGeneration = PendingGenerationPayload(
                    recipient = recipient,
                    messageText = messageText,
                    reasoningSummary = reasoningSummary,
                    toneHint = toneHint,
                    sendRawDirectSample = sendRawDirectSample
                )
            )
            return
        }

        proceedWithMessageGeneration(
            recipient = recipient,
            messageText = messageText,
            reasoningSummary = reasoningSummary,
            toneHint = toneHint,
            sendRawDirectSample = sendRawDirectSample
        )
    }

    private fun proceedWithMessageGeneration(
        recipient: DeviceContact,
        messageText: String,
        reasoningSummary: String = "",
        toneHint: String = "Natural",
        sendRawDirectSample: Boolean = false
    ) {
        val settings = currentSettings()
        val mode = settings.parsedVoiceMode
        val directTakeProfile = _selectedPersonalProfile.value
        val aiProfile = _personalAiProfile.value

        val directTakeFile = directTakeProfile?.let { audioEngine.getVoiceAudioFile(it.localFileName) }
        val useRawDirectSample = sendRawDirectSample &&
            mode == VoiceMode.PERSONAL_VOICE &&
            directTakeProfile != null &&
            directTakeFile != null &&
            directTakeFile.exists()

        val effectiveVoiceLabel = when {
            useRawDirectSample && directTakeProfile != null -> directTakeProfile.label
            mode == VoiceMode.PERSONAL_VOICE && aiProfile != null -> "${aiProfile.profileName.ifBlank { "Personal AI" }} • Calibrated"
            mode == VoiceMode.PERSONAL_VOICE && directTakeProfile != null -> "${directTakeProfile.label} • Spoken"
            else -> currentVoicePreset().name
        }
        val effectiveTone = if (mode == VoiceMode.PERSONAL_VOICE && aiProfile != null && toneHint == "Natural") {
            aiProfile.toneStyle
        } else {
            toneHint
        }

        _activePreview.value = MessageDraftPreview(
            recipient = recipient,
            messageText = messageText,
            voiceMode = mode,
            voiceLabel = effectiveVoiceLabel,
            audio = null,
            isSynthesizing = !useRawDirectSample,
            reasoningSummary = reasoningSummary,
            toneHint = effectiveTone
        )

        if (useRawDirectSample && directTakeProfile != null && directTakeFile != null) {
            viewModelScope.launch {
                val peaks = audioEngine.extractAudioWaveform(directTakeFile, targetBars = 48)
                val ext = directTakeFile.extension.lowercase()
                val directMime = when (ext) {
                    "ogg", "opus" -> "audio/ogg"
                    "mp3" -> "audio/mpeg"
                    "m4a", "aac" -> "audio/mp4"
                    else -> "audio/wav"
                }
                val durationMs = if (directTakeProfile.durationMs > 0L) {
                    directTakeProfile.durationMs
                } else {
                    audioEngine.readAudioDurationMs(directTakeFile)
                }
                _activePreview.value = _activePreview.value?.copy(
                    audio = SynthesizedAudioResult(
                        fileName = directTakeProfile.localFileName,
                        file = directTakeFile,
                        durationMs = durationMs,
                        waveformPeaks = peaks,
                        mimeType = directMime
                    ),
                    isSynthesizing = false
                )
            }
        } else {
            synthesizePreviewSpeech()
        }
    }

    fun openExistingMessagePreview(record: VoiceMessageRecord) {
        val file = audioEngine.getVoiceAudioFile(record.localFileName)
        val hasFile = record.localFileName.isNotBlank() && file.exists()
        val audio = if (hasFile) {
            SynthesizedAudioResult(
                fileName = record.localFileName,
                file = file,
                durationMs = record.durationMs,
                waveformPeaks = record.waveformPeaks.ifEmpty {
                    if (file.extension.equals("wav", ignoreCase = true)) audioEngine.extractWavWaveform(file) else emptyList()
                },
                mimeType = record.mimeType.ifBlank { "audio/wav" }
            )
        } else null

        _activePreview.value = MessageDraftPreview(
            existingMessageId = record.id,
            recipient = DeviceContact(
                id = record.id,
                displayName = record.recipientName,
                phoneNumber = record.recipientPhone,
                initials = record.recipientName.take(2).uppercase()
            ),
            messageText = record.messageText,
            voiceMode = record.parsedVoiceMode,
            voiceLabel = record.voiceLabel,
            audio = audio,
            isSynthesizing = false
        )

        if (hasFile && (record.waveformPeaks.isEmpty() ||
                (record.waveformPeaks.maxOrNull() ?: 0.0) - (record.waveformPeaks.minOrNull() ?: 0.0) < 0.08 ||
                record.durationMs <= 0L)
        ) {
            viewModelScope.launch {
                val freshPeaks = audioEngine.extractAudioWaveform(file, targetBars = 48)
                val freshDur = if (record.durationMs > 0L) record.durationMs else audioEngine.readAudioDurationMs(file)
                val cur = _activePreview.value
                if (cur != null && cur.existingMessageId == record.id && cur.audio != null) {
                    _activePreview.value = cur.copy(
                        audio = cur.audio.copy(
                            waveformPeaks = freshPeaks,
                            durationMs = freshDur
                        )
                    )
                }
            }
        }
    }

    fun updatePreviewMessageText(newText: String) {
        _activePreview.value = _activePreview.value?.copy(messageText = newText)
    }

    fun synthesizePreviewSpeech() {
        val preview = _activePreview.value ?: return
        val text = preview.messageText.trim()
        if (text.isBlank()) {
            _activePreview.value = preview.copy(
                isSynthesizing = false,
                synthesisError = "Message text cannot be empty."
            )
            return
        }

        val settings = currentSettings()
        val storedProfiles = (voiceProfiles.value as? FirestoreUiState.Success)?.data.orEmpty()
        val wantPersonal = settings.parsedVoiceMode == VoiceMode.PERSONAL_VOICE ||
            preview.voiceMode == VoiceMode.PERSONAL_VOICE

        viewModelScope.launch {
            var aiProfile = _personalAiProfile.value
            if (wantPersonal && aiProfile == null) {
                val fallbackSample = _selectedPersonalProfile.value ?: storedProfiles.firstOrNull()
                if (fallbackSample != null) {
                    val sampleFile = audioEngine.getVoiceAudioFile(fallbackSample.localFileName)
                    if (sampleFile.exists()) {
                        aiProfile = audioEngine.analyzeVoiceSampleToProfile(
                            file = sampleFile,
                            sampleLabel = fallbackSample.label,
                            displayName = currentUserDisplayName,
                            sampleCount = storedProfiles.size.coerceAtLeast(1)
                        )
                        audioEngine.savePersonalAiVoiceProfile(currentUserId, aiProfile)
                        _personalAiProfile.value = aiProfile
                        _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
                        _voiceTrainingDetail.value = "Acoustic match ready (${aiProfile.profileName})."
                    }
                }
            }

            val usePersonalAi = wantPersonal && aiProfile != null
            val preset = if (usePersonalAi && aiProfile != null) {
                DefaultNaturalVoices.firstOrNull { it.id == aiProfile.matchedPresetId } ?: currentVoicePreset()
            } else {
                currentVoicePreset()
            }
            val speed = if (usePersonalAi && aiProfile != null) {
                aiProfile.recommendedSpeed.toFloat()
            } else {
                settings.speakingSpeed.toFloat()
            }
            val pitchMult = if (usePersonalAi && aiProfile != null) {
                aiProfile.pitchMultiplier
            } else {
                1.0f
            }
            val baseLabel = if (usePersonalAi && aiProfile != null) {
                aiProfile.profileName.ifBlank { "Personal AI" }
            } else {
                preset.name
            }
            val vocalCue = if (usePersonalAi && aiProfile != null) aiProfile.vocalStyleCue else ""

            _activePreview.value = _activePreview.value?.copy(
                isSynthesizing = true,
                synthesisError = null,
                voiceMode = if (usePersonalAi) VoiceMode.PERSONAL_VOICE else VoiceMode.NATURAL_AI,
                voiceLabel = "$baseLabel • Neural"
            )
            val result = synthesizeSpeechWithNeuralPriority(
                text = text,
                preset = preset,
                toneHint = preview.toneHint,
                speakingSpeed = speed,
                vocalStyleCue = vocalCue,
                pitchMultiplier = pitchMult,
                fileNamePrefix = "msg"
            )
            result.onSuccess { audioResult ->
                val engineSuffix = if (usePersonalAi) {
                    "Personal AI"
                } else if (audioResult.isNeuralVoice) {
                    "Gemini Neural"
                } else {
                    "Device TTS"
                }
                _activePreview.value = _activePreview.value?.copy(
                    audio = audioResult,
                    voiceLabel = "$baseLabel • $engineSuffix",
                    isSynthesizing = false,
                    synthesisError = null
                )
            }.onFailure { err ->
                _activePreview.value = _activePreview.value?.copy(
                    isSynthesizing = false,
                    synthesisError = err.localizedMessage ?: "Speech generation failed."
                )
            }
        }
    }

    private suspend fun synthesizeSpeechWithNeuralPriority(
        text: String,
        preset: NaturalVoicePreset,
        toneHint: String,
        speakingSpeed: Float,
        vocalStyleCue: String = "",
        pitchMultiplier: Float = 1.0f,
        fileNamePrefix: String
    ): Result<SynthesizedAudioResult> {
        val neuralResult = aiService.synthesizeNaturalNeuralSpeech(
            text = text,
            voiceName = preset.geminiVoiceName,
            toneHint = toneHint,
            speakingSpeed = speakingSpeed,
            vocalStyleCue = vocalStyleCue
        )
        if (neuralResult.isSuccess) {
            val saved = audioEngine.saveNeuralSpeechToWav(
                payload = neuralResult.getOrThrow(),
                fileNamePrefix = "${fileNamePrefix}_neural"
            )
            if (saved.isSuccess) return saved
        }
        return audioEngine.synthesizeNaturalSpeech(
            text = text,
            preset = preset,
            speakingSpeed = speakingSpeed,
            fileNamePrefix = fileNamePrefix,
            pitchMultiplier = pitchMultiplier
        )
    }

    fun selectWhatsAppTarget(target: WhatsAppTargetApp) {
        _selectedWhatsAppTarget.value = target
        _isTargetAppVerified.value = true
        audioEngine.saveVerifiedTargetApp(currentUserId, target)
    }

    fun attachDirectTakeToPreview(audio: SynthesizedAudioResult) {
        _activePreview.value = _activePreview.value?.copy(
            voiceMode = VoiceMode.PERSONAL_VOICE,
            voiceLabel = "Personal Voice Take",
            audio = audio,
            isSynthesizing = false,
            synthesisError = null
        )
    }

    fun togglePreviewPlayback() {
        val file = _activePreview.value?.audio?.file ?: return
        viewModelScope.launch {
            audioEngine.togglePlayback(file)
        }
    }

    fun toggleAudioFilePlayback(fileName: String) {
        if (fileName.isBlank()) return
        val file = audioEngine.getVoiceAudioFile(fileName)
        if (!file.exists()) {
            _bannerMessage.value = "Audio file is no longer stored on this device."
            return
        }
        viewModelScope.launch {
            audioEngine.togglePlayback(file)
        }
    }

    fun seekPlayback(positionMs: Long) {
        audioEngine.seekTo(positionMs)
    }

    fun seekAudioFileFraction(fileName: String, durationMs: Long, fraction: Float) {
        if (fileName.isBlank()) return
        val current = playbackState.value
        if (current.activeFileName == fileName && current.durationMs > 0L) {
            audioEngine.seekTo((current.durationMs * fraction.coerceIn(0f, 1f)).toLong())
        } else {
            toggleAudioFilePlayback(fileName)
        }
    }

    fun closePreview() {
        audioEngine.stopPlayback()
        _activePreview.value = null
    }

    fun confirmAndDispatchToWhatsApp() {
        val preview = _activePreview.value ?: return
        val audio = preview.audio
        if (audio == null || !audio.file.exists()) {
            _bannerMessage.value = "Generate or record audio before sending."
            return
        }

        viewModelScope.launch {
            audioEngine.stopPlayback()
            val env = whatsAppDispatcher.inspectEnvironment()
            val canEncodeOgg = env.oggMuxerSupported || audioEngine.isOpusEncoderAvailable()
            val sourceExt = audio.file.extension.lowercase()
            val fileToShare: File
            val mimeType: String

            val resolvedOggMime = whatsAppDispatcher.resolveBestOggMimeType(_selectedWhatsAppTarget.value)

            suspend fun packageWavToShare(wavSource: File): Pair<File, String> {
                val packagedResult = audioEngine.transcodeWavForPoc(
                    sourceWav = wavSource,
                    useOggOpus = canEncodeOgg,
                    fileExtension = if (canEncodeOgg) "ogg" else "m4a",
                    useWhatsAppPttNaming = true
                )
                if (packagedResult.isSuccess) {
                    val out = packagedResult.getOrThrow()
                    val ext = out.extension.lowercase()
                    val outMime = if (ext == "ogg" || ext == "opus") resolvedOggMime else "audio/mp4"
                    return out to outMime
                }
                val m4aFallback = audioEngine.transcodeWavForPoc(
                    sourceWav = wavSource,
                    useOggOpus = false,
                    fileExtension = "m4a",
                    useWhatsAppPttNaming = false
                )
                return if (m4aFallback.isSuccess) {
                    m4aFallback.getOrThrow() to "audio/mp4"
                } else {
                    wavSource to "audio/wav"
                }
            }

            if (sourceExt == "wav") {
                val (packagedFile, packagedMime) = packageWavToShare(audio.file)
                fileToShare = packagedFile
                mimeType = packagedMime
            } else if ((sourceExt == "ogg" || sourceExt == "opus") &&
                OggOpusVerifier.verifyFile(audio.file).meetsWhatsAppVoiceNoteSpec
            ) {
                val copiedResult = audioEngine.copyAudioToPocCache(
                    sourceFile = audio.file,
                    useWhatsAppPttNaming = true
                )
                fileToShare = copiedResult.getOrElse { audio.file }
                mimeType = resolvedOggMime
            } else {
                // Decode imported/non-WAV or non-compliant OGG audio to PCM WAV and re-encode to valid OGG/Opus
                val decodedWav = audioEngine.decodeAudioFileToWav(audio.file)
                if (decodedWav.isSuccess) {
                    val tempWav = decodedWav.getOrThrow()
                    val (packagedFile, packagedMime) = packageWavToShare(tempWav)
                    tempWav.delete()
                    fileToShare = packagedFile
                    mimeType = packagedMime
                } else {
                    val copiedResult = audioEngine.copyAudioToPocCache(
                        sourceFile = audio.file,
                        useWhatsAppPttNaming = false
                    )
                    fileToShare = copiedResult.getOrElse { audio.file }
                    mimeType = when (fileToShare.extension.lowercase()) {
                        "mp3" -> "audio/mpeg"
                        "m4a", "aac" -> "audio/mp4"
                        else -> audio.mimeType.ifBlank { "audio/*" }
                    }
                }
            }

            val dispatch = whatsAppDispatcher.shareAudioToWhatsApp(
                audioFile = fileToShare,
                mimeType = mimeType,
                recipientPhone = preview.recipient.phoneNumber,
                targetApp = _selectedWhatsAppTarget.value,
                useChooserFallback = true
            )

            val status = if (dispatch.launched) {
                MessageDeliveryStatus.DISPATCHED_TO_WHATSAPP
            } else {
                MessageDeliveryStatus.CONFIRMED
            }

            val savedDurationMs = if (audio.durationMs > 0L) {
                audio.durationMs
            } else {
                audioEngine.readAudioDurationMs(fileToShare)
            }
            val savedPeaks = audio.waveformPeaks.ifEmpty {
                audioEngine.extractAudioWaveform(audio.file, targetBars = 48)
            }

            repository.upsertRecentContact(preview.recipient.displayName, preview.recipient.phoneNumber)
            repository.saveVoiceMessage(
                messageId = preview.existingMessageId,
                recipientName = preview.recipient.displayName,
                recipientPhone = preview.recipient.phoneNumber,
                messageText = preview.messageText,
                voiceMode = preview.voiceMode,
                voiceLabel = preview.voiceLabel,
                durationMs = savedDurationMs,
                deliveryStatus = status,
                localFileName = audio.fileName,
                mimeType = mimeType,
                waveformPeaks = savedPeaks
            ).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save message record."
            }

            _bannerMessage.value = dispatch.message
            _activePreview.value = null
        }
    }

    // --- Voice Engine & Consent-Gated Personal Voice ---

    fun selectVoiceMode(mode: VoiceMode) {
        val settings = currentSettings()
        if (mode == VoiceMode.PERSONAL_VOICE && !settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return
        }
        viewModelScope.launch {
            repository.updateVoicePreferences(
                voiceMode = mode,
                selectedVoiceId = settings.selectedVoiceId,
                speakingSpeed = settings.speakingSpeed
            ).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to update voice mode."
            }
        }
    }

    fun selectNaturalVoice(preset: NaturalVoicePreset) {
        val settings = currentSettings()
        viewModelScope.launch {
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.NATURAL_AI,
                selectedVoiceId = preset.id,
                speakingSpeed = settings.speakingSpeed
            ).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to select voice."
            }
        }
    }

    fun updateSpeakingSpeed(speed: Float) {
        val settings = currentSettings()
        viewModelScope.launch {
            repository.updateVoicePreferences(
                voiceMode = settings.parsedVoiceMode,
                selectedVoiceId = settings.selectedVoiceId,
                speakingSpeed = speed.toDouble().coerceIn(0.5, 2.0)
            ).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save speaking speed."
            }
        }
    }

    fun previewNaturalVoice(preset: NaturalVoicePreset) {
        val settings = currentSettings()
        viewModelScope.launch {
            _bannerMessage.value = "Synthesizing ${preset.name} neural preview..."
            val result = synthesizeSpeechWithNeuralPriority(
                text = "Hey, it's ${preset.name} on TalkSend! Everything sounds natural and ready to send.",
                preset = preset,
                toneHint = "Warm and conversational",
                speakingSpeed = settings.speakingSpeed.toFloat(),
                fileNamePrefix = "preview"
            )
            result.onSuccess { audio ->
                _bannerMessage.value = if (audio.isNeuralVoice) {
                    "Playing ${preset.name} (Gemini Neural Voice)"
                } else {
                    "Playing ${preset.name} (Offline Device TTS Fallback)"
                }
                audioEngine.togglePlayback(audio.file)
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not preview voice."
            }
        }
    }

    fun openConsentDialog() {
        _showConsentDialog.value = true
    }

    fun dismissConsentDialog() {
        _showConsentDialog.value = false
    }

    fun grantPersonalVoiceConsent() {
        _showConsentDialog.value = false
        val settings = currentSettings()
        viewModelScope.launch {
            repository.setPersonalVoiceConsent(true).onSuccess {
                repository.updateVoicePreferences(
                    voiceMode = VoiceMode.PERSONAL_VOICE,
                    selectedVoiceId = settings.selectedVoiceId,
                    speakingSpeed = settings.speakingSpeed
                )
                _bannerMessage.value = "Personal Voice consent granted. Recordings stay private on your device."
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save consent."
            }
        }
    }

    fun revokeConsentAndDeleteProfiles() {
        viewModelScope.launch {
            audioEngine.stopPlayback()
            if (_isRecordingPersonal.value) {
                audioEngine.stopPersonalRecording()
                _isRecordingPersonal.value = false
            }
            _selectedPersonalProfile.value = null
            _personalAiProfile.value = null
            _voiceTrainingStage.value = VoiceTrainingStage.IDLE
            _voiceTrainingDetail.value = ""
            audioEngine.clearPersonalAiVoiceProfile(currentUserId)
            repository.clearAllVoiceProfiles().onSuccess { files ->
                audioEngine.deleteLocalFiles(files)
            }
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.NATURAL_AI,
                selectedVoiceId = currentSettings().selectedVoiceId,
                speakingSpeed = currentSettings().speakingSpeed
            )
            repository.setPersonalVoiceConsent(false).onSuccess {
                _bannerMessage.value = "Personal Voice consent revoked and all local voice samples deleted."
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to revoke consent."
            }
        }
    }

    fun startPersonalVoiceRecording(): Boolean {
        val settings = currentSettings()
        if (!settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return false
        }
        val started = audioEngine.startPersonalRecording("personal_take")
        return if (started.isSuccess) {
            _isRecordingPersonal.value = true
            true
        } else {
            _bannerMessage.value = started.exceptionOrNull()?.localizedMessage ?: "Could not start recording."
            false
        }
    }

    fun stopAndSavePersonalVoiceRecording(
        label: String,
        sampleType: VoiceSampleType,
        transcript: String,
        attachToActivePreview: Boolean = false
    ) {
        val result = audioEngine.stopPersonalRecording()
        _isRecordingPersonal.value = false
        if (result == null) {
            _bannerMessage.value = "Recording was too short or empty."
            return
        }
        if (attachToActivePreview && _activePreview.value != null) {
            attachDirectTakeToPreview(result)
        }
        viewModelScope.launch {
            repository.saveVoiceProfile(
                label = label,
                sampleType = sampleType,
                transcript = transcript,
                durationMs = result.durationMs,
                localFileName = result.fileName
            ).onSuccess { savedId ->
                val newProfile = PersonalVoiceProfile(
                    id = savedId,
                    userId = currentUserId,
                    label = label,
                    sampleType = sampleType.name,
                    transcript = transcript,
                    durationMs = result.durationMs,
                    localFileName = result.fileName,
                    consentGranted = true
                )
                if (!attachToActivePreview) {
                    _selectedPersonalProfile.value = newProfile
                    autoCalibrateEnteredSample(newProfile)
                } else {
                    _bannerMessage.value = "Saved personal voice recording locally."
                }
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to save recording metadata."
            }
        }
    }

    fun importVoiceSampleFromUri(
        uri: Uri,
        label: String,
        transcript: String
    ) {
        val settings = currentSettings()
        if (!settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return
        }
        viewModelScope.launch {
            val importResult = audioEngine.importExternalVoiceSample(uri, filePrefix = "entered_voice")
            importResult.onSuccess { imported ->
                val cleanLabel = label.trim().ifBlank { "My Added Voice" }
                repository.saveVoiceProfile(
                    label = cleanLabel,
                    sampleType = VoiceSampleType.DIRECT_TAKE,
                    transcript = transcript.trim(),
                    durationMs = imported.durationMs,
                    localFileName = imported.fileName
                ).onSuccess { savedId ->
                    val newProfile = PersonalVoiceProfile(
                        id = savedId,
                        userId = currentUserId,
                        label = cleanLabel,
                        sampleType = VoiceSampleType.DIRECT_TAKE.name,
                        transcript = transcript.trim(),
                        durationMs = imported.durationMs,
                        localFileName = imported.fileName,
                        consentGranted = true
                    )
                    _selectedPersonalProfile.value = newProfile
                    autoCalibrateEnteredSample(newProfile)
                }.onFailure { err ->
                    _bannerMessage.value = err.localizedMessage ?: "Failed to save added voice."
                }
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Could not import selected audio file."
            }
        }
    }

    private suspend fun autoCalibrateEnteredSample(newProfile: PersonalVoiceProfile) {
        val sampleFile = audioEngine.getVoiceAudioFile(newProfile.localFileName)
        val existing = (voiceProfiles.value as? FirestoreUiState.Success)?.data.orEmpty()
        val combined = (listOf(newProfile) + existing.filterNot { it.id == newProfile.id })

        _voiceTrainingStage.value = VoiceTrainingStage.EXTRACTING_AUDIO
        _voiceTrainingDetail.value = "Analyzing pitch & cadence of \"${newProfile.label}\"..."

        val localProfile = audioEngine.analyzeVoiceSampleToProfile(
            file = sampleFile,
            sampleLabel = newProfile.label,
            displayName = currentUserDisplayName,
            sampleCount = combined.size
        )
        audioEngine.savePersonalAiVoiceProfile(currentUserId, localProfile)
        _personalAiProfile.value = localProfile
        _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
        _voiceTrainingDetail.value = "Ready: \"${localProfile.profileName}\" (${localProfile.toneStyle}) will speak any text you type."

        repository.updateVoicePreferences(
            voiceMode = VoiceMode.PERSONAL_VOICE,
            selectedVoiceId = localProfile.matchedPresetId,
            speakingSpeed = localProfile.recommendedSpeed
        )
        _bannerMessage.value = "Added \"${newProfile.label}\" — calibrated to speak anything you type!"

        if (_aiCalibrationConsent.value) {
            calibrateWithGeminiInternal(
                profiles = combined,
                measuredPitchMultiplier = localProfile.pitchMultiplier,
                silentUpgrade = true
            )
        }
    }

    fun selectPersonalProfile(profile: PersonalVoiceProfile) {
        _selectedPersonalProfile.value = profile
        val settings = currentSettings()
        viewModelScope.launch {
            autoCalibrateEnteredSample(profile)
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.PERSONAL_VOICE,
                selectedVoiceId = _personalAiProfile.value?.matchedPresetId ?: settings.selectedVoiceId,
                speakingSpeed = _personalAiProfile.value?.recommendedSpeed ?: settings.speakingSpeed
            )
        }
    }

    fun setAiCalibrationConsent(enabled: Boolean) {
        _aiCalibrationConsent.value = enabled
        audioEngine.saveAiCalibrationOptIn(currentUserId, enabled)
        _bannerMessage.value = if (enabled) {
            "AI Acoustic Calibration enabled for voice profile training."
        } else {
            "AI Acoustic Calibration paused. Recordings stay strictly local without AI analysis."
        }
    }

    fun generatePersonalAiVoiceProfile() {
        val settings = currentSettings()
        if (!settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return
        }
        if (!_aiCalibrationConsent.value) {
            _bannerMessage.value = "Enable AI Acoustic Calibration consent toggle to train your profile."
            return
        }
        val profiles = (voiceProfiles.value as? FirestoreUiState.Success)?.data.orEmpty()
        if (profiles.isEmpty()) {
            _bannerMessage.value = "Record at least one voice sample before generating your AI profile."
            return
        }
        if (_isGeneratingAiProfile.value) return

        viewModelScope.launch {
            val primarySample = _selectedPersonalProfile.value ?: profiles.first()
            val primaryFile = audioEngine.getVoiceAudioFile(primarySample.localFileName)
            val measuredLocal = audioEngine.analyzeVoiceSampleToProfile(
                file = primaryFile,
                sampleLabel = primarySample.label,
                displayName = currentUserDisplayName,
                sampleCount = profiles.size
            )
            calibrateWithGeminiInternal(
                profiles = profiles,
                measuredPitchMultiplier = measuredLocal.pitchMultiplier,
                silentUpgrade = false
            )
        }
    }

    private suspend fun calibrateWithGeminiInternal(
        profiles: List<PersonalVoiceProfile>,
        measuredPitchMultiplier: Float,
        silentUpgrade: Boolean
    ) {
        if (_isGeneratingAiProfile.value) return
        _isGeneratingAiProfile.value = true
        _voiceTrainingStage.value = VoiceTrainingStage.EXTRACTING_AUDIO
        _voiceTrainingDetail.value = "Reading ${profiles.size} local sample(s) and waveform features..."

        val audioClips = profiles.take(2).mapNotNull { sample ->
            audioEngine.loadVoiceAudioForGemini(sample.localFileName, sample.label)
        }

        _voiceTrainingStage.value = VoiceTrainingStage.ANALYZING_PROSODY
        _voiceTrainingDetail.value = "Analyzing pitch register, cadence & prosody via Gemini..."

        val result = aiService.synthesizePersonalVoiceProfile(
            displayName = currentUserDisplayName,
            sampleCount = profiles.size,
            totalDurationMs = profiles.sumOf { it.durationMs },
            transcripts = profiles.map { it.transcript.ifBlank { it.label } },
            audioClips = audioClips
        )

        result.onSuccess { rawProfile ->
            val profile = rawProfile.copy(pitchMultiplier = measuredPitchMultiplier)
            _voiceTrainingStage.value = VoiceTrainingStage.CALIBRATING_PROFILE
            _voiceTrainingDetail.value = "Saving calibrated profile (${profile.matchedVoiceName} • ${profile.toneStyle})..."
            audioEngine.savePersonalAiVoiceProfile(currentUserId, profile)
            _personalAiProfile.value = profile
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.PERSONAL_VOICE,
                selectedVoiceId = profile.matchedPresetId,
                speakingSpeed = profile.recommendedSpeed
            )
            _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
            _voiceTrainingDetail.value = "Training complete: ${profile.profileName} is active."
            _isGeneratingAiProfile.value = false
            if (!silentUpgrade) {
                _bannerMessage.value = "Personal AI voice profile calibrated: ${profile.profileName}"
            }
        }.onFailure { error ->
            _isGeneratingAiProfile.value = false
            if (!silentUpgrade) {
                _voiceTrainingStage.value = VoiceTrainingStage.FAILED
                _voiceTrainingDetail.value = error.localizedMessage ?: "Training interrupted."
                _bannerMessage.value = error.localizedMessage ?: "Failed to calibrate personal voice profile."
            } else {
                _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
                _voiceTrainingDetail.value = "Local acoustic voice profile ready (Gemini enhancement skipped offline)."
            }
        }
    }

    fun activatePersonalAiVoiceProfile() {
        val profile = _personalAiProfile.value ?: return
        val settings = currentSettings()
        if (!settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return
        }
        viewModelScope.launch {
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.PERSONAL_VOICE,
                selectedVoiceId = profile.matchedPresetId,
                speakingSpeed = profile.recommendedSpeed
            ).onSuccess {
                _bannerMessage.value = "Activated ${profile.profileName} for new voice notes."
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to activate profile."
            }
        }
    }

    fun sendMessageWithEnteredVoice(
        recipient: DeviceContact,
        profile: PersonalVoiceProfile,
        messageNote: String = ""
    ) {
        val settings = currentSettings()
        if (!settings.personalVoiceConsent) {
            _showConsentDialog.value = true
            return
        }
        _selectedPersonalProfile.value = profile
        val noteText = messageNote.trim()
            .ifBlank { profile.transcript.trim() }
            .ifBlank { "Voice message (${profile.label})" }
        viewModelScope.launch {
            repository.updateVoicePreferences(
                voiceMode = VoiceMode.PERSONAL_VOICE,
                selectedVoiceId = profile.id,
                speakingSpeed = settings.speakingSpeed
            )
            openMessagePreviewForRecipient(
                recipient = recipient,
                messageText = noteText,
                reasoningSummary = "Sending original entered clip \"${profile.label}\" as-is.",
                toneHint = "Natural",
                sendRawDirectSample = true
            )
        }
    }

    fun composeCustomTextMessage(
        recipient: DeviceContact,
        typedText: String,
        usePersonalVoice: Boolean = true,
        directVoiceProfile: PersonalVoiceProfile? = null
    ) {
        if (directVoiceProfile != null) {
            sendMessageWithEnteredVoice(
                recipient = recipient,
                profile = directVoiceProfile,
                messageNote = typedText
            )
            return
        }
        val cleanText = typedText.trim()
        if (cleanText.isBlank()) {
            _bannerMessage.value = "Type what you want your voice note to say."
            return
        }
        val settings = currentSettings()
        val profiles = (voiceProfiles.value as? FirestoreUiState.Success)?.data.orEmpty()

        if (usePersonalVoice) {
            if (!settings.personalVoiceConsent) {
                _showConsentDialog.value = true
                return
            }
            if (_personalAiProfile.value == null && profiles.isEmpty()) {
                _bannerMessage.value = "Record or import a voice in Studio first."
                return
            }
        }

        viewModelScope.launch {
            var aiProfile = _personalAiProfile.value
            if (usePersonalVoice && aiProfile == null) {
                val sample = _selectedPersonalProfile.value ?: profiles.first()
                val sampleFile = audioEngine.getVoiceAudioFile(sample.localFileName)
                aiProfile = audioEngine.analyzeVoiceSampleToProfile(
                    file = sampleFile,
                    sampleLabel = sample.label,
                    displayName = currentUserDisplayName,
                    sampleCount = profiles.size.coerceAtLeast(1)
                )
                audioEngine.savePersonalAiVoiceProfile(currentUserId, aiProfile)
                _personalAiProfile.value = aiProfile
                _voiceTrainingStage.value = VoiceTrainingStage.COMPLETED
                _voiceTrainingDetail.value = "Acoustic match ready (${aiProfile.profileName})."
            }

            if (usePersonalVoice && aiProfile != null && settings.parsedVoiceMode != VoiceMode.PERSONAL_VOICE) {
                repository.updateVoicePreferences(
                    voiceMode = VoiceMode.PERSONAL_VOICE,
                    selectedVoiceId = aiProfile.matchedPresetId,
                    speakingSpeed = aiProfile.recommendedSpeed
                )
            }
            val tone = if (usePersonalVoice && aiProfile != null) aiProfile.toneStyle else "Natural"
            val summary = if (usePersonalVoice && aiProfile != null) {
                "Speaking your typed text using your ${aiProfile.profileName} voice calibration."
            } else {
                "Speaking your typed text with ${currentVoicePreset().name}."
            }
            openMessagePreviewForRecipient(
                recipient = recipient,
                messageText = cleanText,
                reasoningSummary = summary,
                toneHint = tone,
                sendRawDirectSample = false
            )
        }
    }

    fun composeCustomTextByQuery(
        recipientQuery: String,
        typedText: String,
        selectedRecipient: DeviceContact?,
        usePersonalVoice: Boolean
    ) {
        val cleanText = typedText.trim()
        if (cleanText.isBlank()) {
            _commandFeedback.value = "Type what you want your voice note to say."
            return
        }
        if (selectedRecipient != null) {
            composeCustomTextMessage(
                recipient = selectedRecipient,
                typedText = cleanText,
                usePersonalVoice = usePersonalVoice
            )
            return
        }
        val cleanQuery = recipientQuery.trim()
        if (cleanQuery.isBlank()) {
            _commandFeedback.value = "Pick a contact or enter a recipient name."
            return
        }
        val settings = currentSettings()
        val aiProfile = _personalAiProfile.value
        val profiles = (voiceProfiles.value as? FirestoreUiState.Success)?.data.orEmpty()

        if (usePersonalVoice) {
            if (!settings.personalVoiceConsent) {
                _showConsentDialog.value = true
                return
            }
            if (aiProfile == null && profiles.isEmpty()) {
                _commandFeedback.value = "Record or add your voice in Studio first, or switch to Natural AI."
                return
            }
        }

        val recent = (recentContacts.value as? FirestoreUiState.Success)?.data.orEmpty()
        val resolution = contactsService.resolveContactQuery(
            query = cleanQuery,
            deviceContacts = _deviceContacts.value,
            recentContacts = recent
        )
        when (resolution) {
            is ContactResolutionResult.ExactSingleMatch -> {
                composeCustomTextMessage(
                    recipient = resolution.contact,
                    typedText = cleanText,
                    usePersonalVoice = usePersonalVoice
                )
            }
            is ContactResolutionResult.AmbiguousMatches,
            is ContactResolutionResult.NotFound -> {
                val tone = if (usePersonalVoice && aiProfile != null) aiProfile.toneStyle else "Natural"
                _disambiguationPrompt.value = DisambiguationPrompt(
                    command = InterpretedCommand(
                        action = "SEND_VOICE_NOTE",
                        recipientQuery = cleanQuery,
                        messageText = cleanText,
                        toneHint = tone,
                        clarificationQuestion = "",
                        reasoningSummary = "Exact typed message"
                    ),
                    resolution = resolution
                )
            }
        }
    }

    fun addManualContactAndComposeCustom(
        displayName: String,
        phoneNumber: String,
        typedText: String,
        directVoiceProfile: PersonalVoiceProfile? = null
    ) {
        val settings = currentSettings()
        val aiProfile = _personalAiProfile.value
        viewModelScope.launch {
            if (directVoiceProfile != null) {
                _selectedPersonalProfile.value = directVoiceProfile
                if (settings.personalVoiceConsent) {
                    repository.updateVoicePreferences(
                        voiceMode = VoiceMode.PERSONAL_VOICE,
                        selectedVoiceId = directVoiceProfile.id,
                        speakingSpeed = settings.speakingSpeed
                    )
                }
                repository.upsertRecentContact(displayName.trim(), phoneNumber.trim())
                val contact = DeviceContact(
                    id = phoneNumber.trim(),
                    displayName = displayName.trim(),
                    phoneNumber = phoneNumber.trim(),
                    initials = displayName.trim().split(" ").filter { it.isNotBlank() }.take(2)
                        .joinToString("") { it.first().uppercase() }.ifBlank { "?" }
                )
                openMessagePreviewForRecipient(
                    recipient = contact,
                    messageText = typedText.ifBlank { directVoiceProfile.transcript.ifBlank { "Voice message" } },
                    reasoningSummary = "Sending original entered clip \"${directVoiceProfile.label}\" as-is.",
                    sendRawDirectSample = true
                )
            } else {
                if (aiProfile != null && settings.personalVoiceConsent && settings.parsedVoiceMode != VoiceMode.PERSONAL_VOICE) {
                    repository.updateVoicePreferences(
                        voiceMode = VoiceMode.PERSONAL_VOICE,
                        selectedVoiceId = aiProfile.matchedPresetId,
                        speakingSpeed = aiProfile.recommendedSpeed
                    )
                }
                addManualContactAndDraft(displayName, phoneNumber, typedText)
            }
        }
    }

    fun previewPersonalAiVoiceProfile() {
        val profile = _personalAiProfile.value ?: return
        val preset = DefaultNaturalVoices.firstOrNull { it.id == profile.matchedPresetId } ?: currentVoicePreset()
        viewModelScope.launch {
            _bannerMessage.value = "Synthesizing preview for ${profile.profileName}..."
            val result = synthesizeSpeechWithNeuralPriority(
                text = "Hey there! This is ${profile.profileName}, calibrated to a ${profile.toneStyle} delivery on TalkSend.",
                preset = preset,
                toneHint = profile.toneStyle,
                speakingSpeed = profile.recommendedSpeed.toFloat(),
                vocalStyleCue = profile.vocalStyleCue,
                pitchMultiplier = profile.pitchMultiplier,
                fileNamePrefix = "personal_ai_preview"
            )
            result.onSuccess { audio ->
                _bannerMessage.value = "Playing ${profile.profileName}"
                audioEngine.togglePlayback(audio.file)
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Could not preview personal AI profile."
            }
        }
    }

    fun deletePersonalProfile(profile: PersonalVoiceProfile) {
        viewModelScope.launch {
            audioEngine.stopPlayback()
            audioEngine.deleteLocalFiles(listOf(profile.localFileName))
            if (_selectedPersonalProfile.value?.id == profile.id) {
                _selectedPersonalProfile.value = null
            }
            repository.deleteVoiceProfile(profile.id).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to delete recording."
            }
        }
    }

    // --- Privacy & Voice History Deletion ---

    fun deleteVoiceMessage(record: VoiceMessageRecord) {
        viewModelScope.launch {
            audioEngine.stopPlayback()
            audioEngine.deleteLocalFiles(listOf(record.localFileName))
            repository.deleteVoiceMessage(record.id).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to delete message."
            }
        }
    }

    fun clearAllVoiceHistory() {
        viewModelScope.launch {
            audioEngine.stopPlayback()
            repository.clearAllVoiceMessages().onSuccess { files ->
                audioEngine.deleteLocalFiles(files)
                _bannerMessage.value = "All voice message history and local audio files deleted."
            }.onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to clear voice history."
            }
        }
    }

    // --- WhatsApp / WhatsApp Business OGG/Opus Voice-Note PoC Testing Utility ---

    fun selectPocVariant(variant: PocVariant) {
        val targetApp = when (variant.targetPackage) {
            WhatsAppDispatcher.WHATSAPP_BUSINESS_PACKAGE -> WhatsAppTargetApp.WHATSAPP_BUSINESS
            WhatsAppDispatcher.WHATSAPP_PACKAGE -> WhatsAppTargetApp.WHATSAPP
            else -> WhatsAppTargetApp.SYSTEM_CHOOSER
        }
        val container = if (variant.containerFormat.contains("M4A", ignoreCase = true)) {
            PocContainerOption.M4A_AAC
        } else {
            PocContainerOption.OGG_OPUS_PTT
        }
        _pocState.value = _pocState.value.copy(
            selectedVariant = variant,
            selectedTargetApp = targetApp,
            selectedContainer = container,
            selectedMimeType = variant.mimeType,
            preparedIntent = null,
            errorMessage = null
        )
    }

    fun selectPocTargetApp(targetApp: WhatsAppTargetApp) {
        val current = _pocState.value
        val matchingVariant = resolvePocVariant(targetApp, current.selectedContainer, current.selectedMimeType)
        _pocState.value = current.copy(
            selectedTargetApp = targetApp,
            selectedVariant = matchingVariant,
            preparedIntent = null,
            errorMessage = null
        )
    }

    fun selectPocAudioSource(source: PocAudioSource) {
        _pocState.value = _pocState.value.copy(
            selectedSource = source,
            errorMessage = null
        )
    }

    fun selectPocContainerOption(container: PocContainerOption) {
        val current = _pocState.value
        val nextMime = container.defaultMimeType
        val matchingVariant = resolvePocVariant(current.selectedTargetApp, container, nextMime)
        _pocState.value = current.copy(
            selectedContainer = container,
            selectedMimeType = nextMime,
            selectedVariant = matchingVariant,
            preparedIntent = null,
            errorMessage = null
        )
    }

    fun selectPocMimeType(mimeType: String) {
        val current = _pocState.value
        val matchingVariant = resolvePocVariant(current.selectedTargetApp, current.selectedContainer, mimeType)
        _pocState.value = current.copy(
            selectedMimeType = mimeType,
            selectedVariant = matchingVariant,
            preparedIntent = null,
            errorMessage = null
        )
    }

    fun updatePocSampleText(text: String) {
        _pocState.value = _pocState.value.copy(sampleText = text)
    }

    fun updatePocTargetPhone(phone: String) {
        _pocState.value = _pocState.value.copy(targetPhone = phone, preparedIntent = null)
    }

    fun refreshPocEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            val env = whatsAppDispatcher.inspectEnvironment()
            _pocState.value = _pocState.value.copy(environment = env)
        }
    }

    fun generatePocTestAudioFile() {
        viewModelScope.launch {
            generateAndVerifyPocFileInternal()
        }
    }

    fun verifyCurrentPocFileStructure() {
        val current = _pocState.value
        if (current.lastGeneratedFileName.isBlank()) {
            _pocState.value = current.copy(errorMessage = "Generate a test audio file first.")
            return
        }
        val file = audioEngine.getPocAudioFile(current.lastGeneratedFileName)
        if (!file.exists()) {
            _pocState.value = current.copy(errorMessage = "Generated file ${current.lastGeneratedFileName} is no longer in cache.")
            return
        }
        val report = OggOpusVerifier.verifyFile(file, current.selectedMimeType)
        _pocState.value = current.copy(
            structureReport = report,
            errorMessage = null
        )
    }

    fun togglePocAudioPlayback() {
        val fileName = _pocState.value.lastGeneratedFileName
        if (fileName.isBlank()) {
            _bannerMessage.value = "Generate a PoC test audio file first."
            return
        }
        val file = audioEngine.getPocAudioFile(fileName)
        if (!file.exists()) {
            _bannerMessage.value = "Generated PoC audio file is missing from cache."
            return
        }
        viewModelScope.launch {
            audioEngine.togglePlayback(file)
        }
    }

    fun setupPocWhatsAppIntent() {
        val current = _pocState.value
        if (current.lastGeneratedFileName.isBlank()) {
            _pocState.value = current.copy(errorMessage = "Step 1 required: Generate a test audio file before setting up the Intent.")
            return
        }
        val file = audioEngine.getPocAudioFile(current.lastGeneratedFileName)
        val prepared = whatsAppDispatcher.prepareAudioSendIntent(
            audioFile = file,
            mimeType = current.selectedMimeType,
            recipientPhone = current.targetPhone,
            targetApp = current.selectedTargetApp,
            targetPackageOverride = current.selectedTargetApp.packageName
        )
        if (prepared.isSuccess) {
            val intentInfo = prepared.getOrThrow()
            _pocState.value = current.copy(
                preparedIntent = intentInfo,
                latestDiagnosticReport = intentInfo.diagnosticReport,
                diagnosticLogs = appendDiagnosticEntry(current.diagnosticLogs, intentInfo.diagnosticReport.formattedLog),
                errorMessage = null
            )
        } else {
            _pocState.value = current.copy(
                preparedIntent = null,
                errorMessage = prepared.exceptionOrNull()?.localizedMessage ?: "Failed to prepare Intent."
            )
        }
    }

    fun launchPreparedPocIntent() {
        val current = _pocState.value
        val existingPrepared = current.preparedIntent
        if (existingPrepared != null) {
            dispatchPreparedPocIntent(existingPrepared)
            return
        }
        if (current.lastGeneratedFileName.isBlank()) {
            runWhatsAppPocTest()
            return
        }
        val file = audioEngine.getPocAudioFile(current.lastGeneratedFileName)
        val prepared = whatsAppDispatcher.prepareAudioSendIntent(
            audioFile = file,
            mimeType = current.selectedMimeType,
            recipientPhone = current.targetPhone,
            targetApp = current.selectedTargetApp,
            targetPackageOverride = current.selectedTargetApp.packageName
        )
        if (prepared.isSuccess) {
            val intentInfo = prepared.getOrThrow()
            _pocState.value = _pocState.value.copy(
                preparedIntent = intentInfo,
                latestDiagnosticReport = intentInfo.diagnosticReport,
                diagnosticLogs = appendDiagnosticEntry(_pocState.value.diagnosticLogs, intentInfo.diagnosticReport.formattedLog)
            )
            dispatchPreparedPocIntent(intentInfo)
        } else {
            _pocState.value = current.copy(
                errorMessage = prepared.exceptionOrNull()?.localizedMessage ?: "Failed to prepare Intent."
            )
        }
    }

    fun runWhatsAppPocTest() {
        viewModelScope.launch {
            val generatedFile = generateAndVerifyPocFileInternal() ?: return@launch
            val state = _pocState.value
            val prepared = whatsAppDispatcher.prepareAudioSendIntent(
                audioFile = generatedFile,
                mimeType = state.selectedMimeType,
                recipientPhone = state.targetPhone,
                targetApp = state.selectedTargetApp,
                targetPackageOverride = state.selectedTargetApp.packageName
            )
            if (prepared.isFailure) {
                _pocState.value = _pocState.value.copy(
                    errorMessage = prepared.exceptionOrNull()?.localizedMessage ?: "Intent setup failed."
                )
                return@launch
            }
            val intentInfo = prepared.getOrThrow()
            _pocState.value = _pocState.value.copy(
                preparedIntent = intentInfo,
                latestDiagnosticReport = intentInfo.diagnosticReport,
                diagnosticLogs = appendDiagnosticEntry(_pocState.value.diagnosticLogs, intentInfo.diagnosticReport.formattedLog)
            )
            dispatchPreparedPocIntent(intentInfo)
        }
    }

    fun clearPocDiagnostics() {
        _pocState.value = _pocState.value.copy(
            diagnosticLogs = emptyList()
        )
    }

    private suspend fun generateAndVerifyPocFileInternal(): File? {
        val current = _pocState.value
        val container = current.selectedContainer
        val text = current.sampleText.trim().ifBlank { "TalkSend OGG Opus delivery proof of concept." }

        _pocState.value = current.copy(
            isPreparingPayload = true,
            errorMessage = null,
            preparedIntent = null,
            lastDispatchResult = null
        )

        val wavResult = when (current.selectedSource) {
            PocAudioSource.SYNTHETIC_16KHZ_SIGNAL -> audioEngine.generatePocTestToneWav()
            PocAudioSource.TEXT_TO_SPEECH -> {
                val tts = audioEngine.synthesizeNaturalSpeech(
                    text = text,
                    preset = currentVoicePreset(),
                    speakingSpeed = 1.0f,
                    fileNamePrefix = "poc_src"
                )
                if (tts.isSuccess) tts else audioEngine.generatePocTestToneWav().map { file ->
                    SynthesizedAudioResult(
                        fileName = file.name,
                        file = file,
                        durationMs = 1800L,
                        waveformPeaks = emptyList(),
                        mimeType = "audio/wav"
                    )
                }
            }
        }

        if (wavResult.isFailure) {
            _pocState.value = _pocState.value.copy(
                isPreparingPayload = false,
                errorMessage = wavResult.exceptionOrNull()?.localizedMessage ?: "Failed to create source WAV."
            )
            return null
        }

        val wavFile = when (val value = wavResult.getOrThrow()) {
            is File -> value
            is SynthesizedAudioResult -> value.file
            else -> null
        }
        if (wavFile == null) {
            _pocState.value = _pocState.value.copy(
                isPreparingPayload = false,
                errorMessage = "Source WAV handle was invalid."
            )
            return null
        }

        val packaged = audioEngine.transcodeWavForPoc(
            sourceWav = wavFile,
            useOggOpus = container.useOggOpus,
            fileExtension = container.extension,
            useWhatsAppPttNaming = true
        )
        wavFile.delete()

        if (packaged.isFailure) {
            val msg = packaged.exceptionOrNull()?.localizedMessage
                ?: "Failed to package ${container.label} audio."
            _pocState.value = _pocState.value.copy(
                isPreparingPayload = false,
                errorMessage = msg
            )
            return null
        }

        val pocFile = packaged.getOrThrow()
        val report = OggOpusVerifier.verifyFile(pocFile, current.selectedMimeType)

        _pocState.value = _pocState.value.copy(
            isPreparingPayload = false,
            lastGeneratedFileName = pocFile.name,
            lastGeneratedFileBytes = pocFile.length(),
            structureReport = report,
            errorMessage = null
        )
        return pocFile
    }

    private fun dispatchPreparedPocIntent(prepared: PreparedWhatsAppIntent) {
        val state = _pocState.value
        val dispatch = whatsAppDispatcher.launchPreparedIntent(
            prepared = prepared,
            useChooserFallback = true
        )
        val report = dispatch.diagnosticReport ?: prepared.diagnosticReport
        _pocState.value = state.copy(
            lastDispatchResult = dispatch,
            latestDiagnosticReport = report,
            diagnosticLogs = appendDiagnosticEntry(state.diagnosticLogs, report.formattedLog),
            errorMessage = if (dispatch.launched) null else dispatch.message
        )

        val specSummary = state.structureReport?.let {
            if (it.meetsWhatsAppVoiceNoteSpec) "OGG/Opus Spec PASS (${it.oggPageCount}p)" else "Spec Warn (${it.fileName})"
        } ?: "Unverified"
        val flagsSummary = "Flags=${report.rawFlagsHex} (${report.activeFlagNames.joinToString(",")}) • AppVer=${report.targetAppVersionName ?: "N/A"}"

        viewModelScope.launch {
            repository.recordPocRun(
                variant = state.selectedVariant,
                notes = "${dispatch.message} | $specSummary | $flagsSummary | File=${prepared.fileName} (${prepared.fileSizeBytes} bytes)"
            )
        }
    }

    private fun appendDiagnosticEntry(existing: List<String>, entry: String): List<String> {
        return (listOf(entry) + existing).take(12)
    }

    private fun resolvePocVariant(
        targetApp: WhatsAppTargetApp,
        container: PocContainerOption,
        mimeType: String
    ): PocVariant {
        if (targetApp == WhatsAppTargetApp.SYSTEM_CHOOSER) return PocVariant.CHOOSER_ANY_AUDIO
        val isBusiness = targetApp == WhatsAppTargetApp.WHATSAPP_BUSINESS
        if (!container.useOggOpus || mimeType.contains("mp4")) {
            return if (isBusiness) PocVariant.WHATSAPP_BUSINESS_M4A else PocVariant.M4A_AAC_MIME
        }
        val hasCodecParam = mimeType.contains("codecs=opus", ignoreCase = true)
        return if (isBusiness) {
            if (hasCodecParam) PocVariant.WHATSAPP_BUSINESS_OGG_CODEC else PocVariant.WHATSAPP_BUSINESS_OGG
        } else {
            if (hasCodecParam) PocVariant.OGG_OPUS_CODEC_MIME else PocVariant.OGG_PLAIN_MIME
        }
    }

    fun updatePocRunOutcome(runId: String, outcome: PocObservedOutcome, notes: String) {
        viewModelScope.launch {
            repository.updatePocOutcome(runId, outcome, notes).onFailure {
                _bannerMessage.value = it.localizedMessage ?: "Failed to update PoC result."
            }
        }
    }

    private fun currentSettings(): UserSettings =
        (userSettings.value as? FirestoreUiState.Success)?.data ?: UserSettings(
            userId = currentUserId,
            displayName = currentUserDisplayName
        )

    private fun currentVoicePreset(): NaturalVoicePreset {
        val id = currentSettings().selectedVoiceId
        return DefaultNaturalVoices.firstOrNull { it.id == id } ?: DefaultNaturalVoices.first()
    }

    override fun onCleared() {
        super.onCleared()
        playbackTickerJob?.cancel()
        val session = liveSession
        liveSession = null
        if (session != null) {
            CoroutineScope(Dispatchers.IO + NonCancellable).launch {
                try {
                    session.stopAudioConversation()
                    session.close()
                } catch (_: Exception) {
                }
            }
        }
        audioEngine.release()
    }

    private companion object {
        const val TAG = "TalkSendVM"
    }
}
