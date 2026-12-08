package com.example

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.TalkSendAiService
import com.example.audio.AudioEngine
import com.example.contacts.ContactsService
import com.example.data.model.UserSettings
import com.example.data.model.VoiceSampleType
import com.example.data.repository.TalkSendRepository
import com.example.firebase.configureAppCheck
import com.example.ui.FirestoreUiState
import com.example.ui.TalkSendViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.TermsAndConditionsScreen
import com.example.ui.auth.signOut
import com.example.ui.modals.ContactDisambiguationSheet
import com.example.ui.modals.LiveConversationSheet
import com.example.ui.modals.MessagePreviewSheet
import com.example.ui.modals.PersonalVoiceConsentDialog
import com.example.ui.modals.VerifyTargetAppDialog
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceHistoryScreen
import com.example.ui.screens.VoicesAndPocScreen
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.DeepPlumSurface
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.MidnightPlum
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SoftLavender
import com.example.ui.theme.TalkSendTheme
import com.example.whatsapp.WhatsAppDispatcher
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

private enum class TalkSendTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    HISTORY("history", "History", Icons.Rounded.History, Icons.Outlined.History),
    CONTACTS("contacts", "Contacts", Icons.Rounded.Contacts, Icons.Outlined.Contacts),
    VOICES_POC("voices_poc", "Studio", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModel, or Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            TalkSendTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(authOverride: FirebaseAuth? = null) {
    val authState by produceState(initialValue = authOverride) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { Firebase.auth }
        }
    }
    val auth = authState
    if (auth == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid)
        )
        return
    }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                // authStateFlow updates automatically once Firebase.auth.currentUser is populated.
            }
        )
    } else {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var termsAccepted by remember(user.uid) {
            mutableStateOf(AudioEngine.hasAcceptedTerms(context, user.uid))
        }
        if (!termsAccepted) {
            TermsAndConditionsScreen(
                userDisplayName = user.displayName.orEmpty().ifBlank {
                    user.email?.substringBefore("@").orEmpty().ifBlank { "TalkSend User" }
                },
                userEmail = user.email.orEmpty(),
                onAcceptTerms = {
                    AudioEngine.saveTermsAccepted(context, user.uid, true)
                    termsAccepted = true
                },
                onDeclineAndSignOut = {
                    signOut(
                        credentialManager = CredentialManager.create(context),
                        scope = scope
                    )
                }
            )
        } else {
            key(user.uid) {
                TalkSendShell(
                    currentUserId = user.uid,
                    currentUserDisplayName = user.displayName.orEmpty().ifBlank {
                        user.email?.substringBefore("@").orEmpty().ifBlank { "Friend" }
                    }
                )
            }
        }
    }
}

@Composable
fun TalkSendShell(
    currentUserId: String,
    currentUserDisplayName: String
) {
    val context = LocalContext.current
    val dbState by produceState<FirebaseFirestore?>(initialValue = null, currentUserId) {
        value = withContext(Dispatchers.IO) {
            val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(databaseId)
        }
    }
    val db = dbState
    if (db == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = AcousticCyan)
        }
        return
    }

    val scope = rememberCoroutineScope()

    val viewModel: TalkSendViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                TalkSendViewModel(
                    repository = TalkSendRepository(db),
                    aiService = TalkSendAiService(),
                    audioEngine = AudioEngine(app),
                    contactsService = ContactsService(app),
                    whatsAppDispatcher = WhatsAppDispatcher(app),
                    currentUserId = currentUserId,
                    currentUserDisplayName = currentUserDisplayName
                )
            }
        }
    )

    var selectedTab by remember { mutableStateOf(TalkSendTab.HOME) }
    var selectedStudioSection by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val userSettingsState by viewModel.userSettings.collectAsStateWithLifecycle()
    val recentContactsState by viewModel.recentContacts.collectAsStateWithLifecycle()
    val voiceMessagesState by viewModel.voiceMessages.collectAsStateWithLifecycle()
    val voiceProfilesState by viewModel.voiceProfiles.collectAsStateWithLifecycle()
    val pocRunsState by viewModel.pocRuns.collectAsStateWithLifecycle()

    val commandInput by viewModel.commandInput.collectAsStateWithLifecycle()
    val isInterpreting by viewModel.isInterpretingCommand.collectAsStateWithLifecycle()
    val commandFeedback by viewModel.commandFeedback.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val isLiveSheetOpen by viewModel.isLiveSheetOpen.collectAsStateWithLifecycle()
    val deviceContacts by viewModel.deviceContacts.collectAsStateWithLifecycle()
    val hasContactsPermission by viewModel.hasContactsPermission.collectAsStateWithLifecycle()
    val contactSearchQuery by viewModel.contactSearchQuery.collectAsStateWithLifecycle()
    val disambiguationPrompt by viewModel.disambiguationPrompt.collectAsStateWithLifecycle()
    val activePreview by viewModel.activePreview.collectAsStateWithLifecycle()
    val selectedPersonalProfile by viewModel.selectedPersonalProfile.collectAsStateWithLifecycle()
    val personalAiProfile by viewModel.personalAiProfile.collectAsStateWithLifecycle()
    val aiCalibrationConsent by viewModel.aiCalibrationConsent.collectAsStateWithLifecycle()
    val voiceTrainingStage by viewModel.voiceTrainingStage.collectAsStateWithLifecycle()
    val voiceTrainingDetail by viewModel.voiceTrainingDetail.collectAsStateWithLifecycle()
    val isGeneratingAiProfile by viewModel.isGeneratingAiProfile.collectAsStateWithLifecycle()
    val isRecordingPersonal by viewModel.isRecordingPersonal.collectAsStateWithLifecycle()
    val showConsentDialog by viewModel.showConsentDialog.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val pocState by viewModel.pocState.collectAsStateWithLifecycle()
    val selectedWhatsAppTarget by viewModel.selectedWhatsAppTarget.collectAsStateWithLifecycle()
    val isTargetAppVerified by viewModel.isTargetAppVerified.collectAsStateWithLifecycle()
    val targetVerificationPrompt by viewModel.targetVerificationPrompt.collectAsStateWithLifecycle()

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> viewModel.onContactsPermissionResult(granted) }
    )

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    if (selectedTab != TalkSendTab.HOME) {
        BackHandler { selectedTab = TalkSendTab.HOME }
    }

    val density = LocalDensity.current
    var containerWidthPx by remember { mutableIntStateOf(0) }
    val useRail = with(density) { containerWidthPx.toDp() >= 600.dp }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (containerWidthPx != size.width) {
                    containerWidthPx = size.width
                }
            }
    ) {

        Scaffold(
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MidnightPlum,
                        tonalElevation = 0.dp
                    ) {
                        TalkSendTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    selectedTab = tab
                                    if (tab == TalkSendTab.VOICES_POC) {
                                        viewModel.refreshPocEnvironment()
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AcousticCyan,
                                    selectedTextColor = AcousticCyan,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = SoftLavender.copy(alpha = 0.7f),
                                    unselectedTextColor = SoftLavender.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MidnightPlum,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        TalkSendTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    selectedTab = tab
                                    if (tab == TalkSendTab.VOICES_POC) {
                                        viewModel.refreshPocEnvironment()
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AcousticCyan,
                                    selectedTextColor = AcousticCyan,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = SoftLavender.copy(alpha = 0.7f),
                                    unselectedTextColor = SoftLavender.copy(alpha = 0.7f)
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedTab) {
                        TalkSendTab.HOME -> {
                            val enteredProfiles = (voiceProfilesState as? FirestoreUiState.Success)?.data.orEmpty()
                            HomeScreen(
                                userSettingsState = userSettingsState,
                                recentContactsState = recentContactsState,
                                voiceMessagesState = voiceMessagesState,
                                personalAiProfile = personalAiProfile,
                                enteredVoicesCount = enteredProfiles.size,
                                activeEnteredVoiceLabel = selectedPersonalProfile?.label,
                                commandInput = commandInput,
                                isInterpretingCommand = isInterpreting,
                                commandFeedback = commandFeedback,
                                liveState = liveState,
                                playbackState = playbackState,
                                selectedWhatsAppTarget = selectedWhatsAppTarget,
                                isTargetAppVerified = isTargetAppVerified,
                                whatsAppEnvironment = pocState.environment,
                                onCommandInputChange = viewModel::updateCommandInput,
                                onSubmitInstruction = viewModel::submitInstruction,
                                onComposeCustomMessage = viewModel::composeCustomTextByQuery,
                                onOpenLiveConversation = viewModel::openLiveSheet,
                                onVerifyTargetApp = viewModel::openTargetVerificationDialog,
                                onSelectRecentContact = viewModel::startMessageForContact,
                                onOpenContactsTab = { selectedTab = TalkSendTab.CONTACTS },
                                onOpenVoiceLibraryTab = {
                                    selectedStudioSection = 0
                                    selectedTab = TalkSendTab.VOICES_POC
                                },
                                onOpenVoiceHistoryTab = { selectedTab = TalkSendTab.HISTORY },
                                onOpenSettingsTab = { selectedTab = TalkSendTab.SETTINGS },
                                onOpenMessagePreview = viewModel::openExistingMessagePreview,
                                onToggleMessagePlayback = { msg -> viewModel.toggleAudioFilePlayback(msg.localFileName) },
                                onSeekMessageFraction = { msg, frac ->
                                    viewModel.seekAudioFileFraction(msg.localFileName, msg.durationMs, frac)
                                },
                                onDeleteMessage = viewModel::deleteVoiceMessage
                            )
                        }

                        TalkSendTab.HISTORY -> VoiceHistoryScreen(
                            voiceMessagesState = voiceMessagesState,
                            playbackState = playbackState,
                            onTogglePlayback = { msg -> viewModel.toggleAudioFilePlayback(msg.localFileName) },
                            onSeekFraction = { msg, frac ->
                                viewModel.seekAudioFileFraction(msg.localFileName, msg.durationMs, frac)
                            },
                            onOpenMessagePreview = viewModel::openExistingMessagePreview,
                            onDeleteMessage = viewModel::deleteVoiceMessage,
                            onClearAllHistory = viewModel::clearAllVoiceHistory
                        )

                        TalkSendTab.CONTACTS -> ContactsScreen(
                            hasContactsPermission = hasContactsPermission,
                            deviceContacts = deviceContacts,
                            recentContactsState = recentContactsState,
                            searchQuery = contactSearchQuery,
                            onSearchQueryChange = viewModel::updateContactSearchQuery,
                            onPermissionResult = viewModel::onContactsPermissionResult,
                            onConfirmContact = viewModel::startMessageForContact,
                            onAddManualContact = { name, phone ->
                                viewModel.addManualContactAndDraft(name, phone)
                            }
                        )

                        TalkSendTab.VOICES_POC -> VoicesAndPocScreen(
                            selectedSection = selectedStudioSection,
                            onSelectSection = { section ->
                                selectedStudioSection = section
                                if (section == 2) {
                                    viewModel.refreshPocEnvironment()
                                }
                            },
                            userSettingsState = userSettingsState,
                            voiceProfilesState = voiceProfilesState,
                            recentContactsState = recentContactsState,
                            selectedPersonalProfile = selectedPersonalProfile,
                            personalAiProfile = personalAiProfile,
                            aiCalibrationConsent = aiCalibrationConsent,
                            voiceTrainingStage = voiceTrainingStage,
                            voiceTrainingDetail = voiceTrainingDetail,
                            isGeneratingAiProfile = isGeneratingAiProfile,
                            isRecordingPersonal = isRecordingPersonal,
                            recordingAmplitude = recordingAmplitude,
                            playbackState = playbackState,
                            pocState = pocState,
                            pocRunsState = pocRunsState,
                            onSelectVoiceMode = viewModel::selectVoiceMode,
                            onSelectNaturalVoice = viewModel::selectNaturalVoice,
                            onUpdateSpeakingSpeed = viewModel::updateSpeakingSpeed,
                            onPreviewNaturalVoice = viewModel::previewNaturalVoice,
                            onOpenConsentDialog = viewModel::openConsentDialog,
                            onRevokeConsentAndDelete = viewModel::revokeConsentAndDeleteProfiles,
                            onToggleAiCalibrationConsent = viewModel::setAiCalibrationConsent,
                            onStartPersonalRecording = viewModel::startPersonalVoiceRecording,
                            onStopPersonalRecording = { label, type, transcript ->
                                viewModel.stopAndSavePersonalVoiceRecording(label, type, transcript, false)
                            },
                            onImportVoiceUri = viewModel::importVoiceSampleFromUri,
                            onGenerateAiProfile = viewModel::generatePersonalAiVoiceProfile,
                            onActivateAiProfile = viewModel::activatePersonalAiVoiceProfile,
                            onPreviewAiProfile = viewModel::previewPersonalAiVoiceProfile,
                            onSelectPersonalProfile = viewModel::selectPersonalProfile,
                            onTogglePlayFile = viewModel::toggleAudioFilePlayback,
                            onDeletePersonalProfile = viewModel::deletePersonalProfile,
                            onOpenContactsTab = { selectedTab = TalkSendTab.CONTACTS },
                            onComposeCustomText = { recipient, typedText, directProfile ->
                                viewModel.composeCustomTextMessage(
                                    recipient = recipient,
                                    typedText = typedText,
                                    usePersonalVoice = true,
                                    directVoiceProfile = directProfile
                                )
                            },
                            onSendWithEnteredVoice = viewModel::sendMessageWithEnteredVoice,
                            onAddManualContactAndCompose = viewModel::addManualContactAndComposeCustom,
                            onSelectPocVariant = viewModel::selectPocVariant,
                            onSelectPocTargetApp = viewModel::selectPocTargetApp,
                            onSelectPocAudioSource = viewModel::selectPocAudioSource,
                            onSelectPocContainer = viewModel::selectPocContainerOption,
                            onSelectPocMimeType = viewModel::selectPocMimeType,
                            onUpdatePocSampleText = viewModel::updatePocSampleText,
                            onUpdatePocTargetPhone = viewModel::updatePocTargetPhone,
                            onGeneratePocFile = viewModel::generatePocTestAudioFile,
                            onVerifyPocStructure = viewModel::verifyCurrentPocFileStructure,
                            onTogglePocPlayback = viewModel::togglePocAudioPlayback,
                            onSetupPocIntent = viewModel::setupPocWhatsAppIntent,
                            onLaunchPocIntent = viewModel::launchPreparedPocIntent,
                            onRunPocTest = viewModel::runWhatsAppPocTest,
                            onClearPocDiagnostics = viewModel::clearPocDiagnostics,
                            onUpdatePocOutcome = viewModel::updatePocRunOutcome
                        )

                        TalkSendTab.SETTINGS -> {
                            val msgCount = (voiceMessagesState as? FirestoreUiState.Success)?.data?.size ?: 0
                            val profileCount = (voiceProfilesState as? FirestoreUiState.Success)?.data?.size ?: 0
                            SettingsScreen(
                                userSettingsState = userSettingsState,
                                voiceHistoryCount = msgCount,
                                personalProfilesCount = profileCount,
                                selectedWhatsAppTarget = selectedWhatsAppTarget,
                                isTargetAppVerified = isTargetAppVerified,
                                whatsAppEnvironment = pocState.environment,
                                onOpenVerifyTargetApp = viewModel::openTargetVerificationDialog,
                                onOpenConsentDialog = viewModel::openConsentDialog,
                                onRevokeConsentAndDeleteProfiles = viewModel::revokeConsentAndDeleteProfiles,
                                onClearAllVoiceHistory = viewModel::clearAllVoiceHistory,
                                onSignOut = {
                                    signOut(
                                        credentialManager = CredentialManager.create(context),
                                        scope = scope
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Modals ---

    if (isLiveSheetOpen) {
        LiveConversationSheet(
            liveState = liveState,
            draftCommandText = commandInput,
            onDraftCommandChange = viewModel::updateCommandInput,
            onStartLiveSession = viewModel::startLiveConversation,
            onStopLiveSession = viewModel::stopLiveConversation,
            onInterpretDraftCommand = viewModel::submitInstruction,
            onDismiss = viewModel::closeLiveSheet
        )
    }

    disambiguationPrompt?.let { prompt ->
        ContactDisambiguationSheet(
            prompt = prompt,
            hasContactsPermission = hasContactsPermission,
            onRequestContactsPermission = {
                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onSelectCandidate = viewModel::confirmDisambiguatedRecipient,
            onAddManualContact = { name, phone ->
                viewModel.addManualContactAndDraft(name, phone)
            },
            onDismiss = viewModel::dismissDisambiguation
        )
    }

    activePreview?.let { preview ->
        val settings = (userSettingsState as? FirestoreUiState.Success)?.data ?: UserSettings()
        MessagePreviewSheet(
            preview = preview,
            playbackState = playbackState,
            personalVoiceConsent = settings.personalVoiceConsent,
            isRecordingPersonal = isRecordingPersonal,
            recordingAmplitude = recordingAmplitude,
            selectedWhatsAppTarget = selectedWhatsAppTarget,
            whatsAppEnvironment = pocState.environment,
            onSelectWhatsAppTarget = viewModel::selectWhatsAppTarget,
            onEditTextChange = viewModel::updatePreviewMessageText,
            onRegenerateSpeech = viewModel::synthesizePreviewSpeech,
            onTogglePlayback = viewModel::togglePreviewPlayback,
            onSeekPlayback = viewModel::seekPlayback,
            onStartDirectTake = viewModel::startPersonalVoiceRecording,
            onStopDirectTake = {
                viewModel.stopAndSavePersonalVoiceRecording(
                    label = "Voice Note for ${preview.recipient.displayName}",
                    sampleType = VoiceSampleType.DIRECT_TAKE,
                    transcript = preview.messageText,
                    attachToActivePreview = true
                )
            },
            onOpenConsentDialog = viewModel::openConsentDialog,
            onConfirmAndSend = viewModel::confirmAndDispatchToWhatsApp,
            onDismiss = viewModel::closePreview
        )
    }

    if (showConsentDialog) {
        PersonalVoiceConsentDialog(
            onAccept = viewModel::grantPersonalVoiceConsent,
            onDismiss = viewModel::dismissConsentDialog
        )
    }

    targetVerificationPrompt?.let { prompt ->
        VerifyTargetAppDialog(
            prompt = prompt,
            environment = pocState.environment,
            onRefreshEnvironment = viewModel::refreshPocEnvironment,
            onConfirmTarget = viewModel::confirmTargetAppVerification,
            onDismiss = viewModel::dismissTargetVerificationDialog
        )
    }
}
