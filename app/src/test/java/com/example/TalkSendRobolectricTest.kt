package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.ai.NeuralSpeechPayload
import com.example.audio.AudioEngine
import com.example.audio.PlaybackState
import com.example.contacts.ContactResolutionResult
import com.example.contacts.ContactsService
import com.example.contacts.DeviceContact
import com.example.data.model.DefaultCalibrationPrompts
import com.example.data.model.DefaultNaturalVoices
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.PocContainerOption
import com.example.data.model.PocObservedOutcome
import com.example.data.model.PocVariant
import com.example.data.model.RecentContact
import com.example.data.model.UserSettings
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.VoiceMessageRecord
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceTrainingProgress
import com.example.data.model.VoiceTrainingStage
import com.example.data.model.WhatsAppTargetApp
import com.example.ui.FirestoreUiState
import com.example.ui.LiveConversationState
import com.example.ui.PocUiState
import com.example.ui.auth.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.VoicesAndPocScreen
import com.example.ui.theme.TalkSendTheme
import com.example.whatsapp.OggOpusCheckStatus
import com.example.whatsapp.OggOpusMuxer
import com.example.whatsapp.OggOpusVerifier
import com.example.whatsapp.WhatsAppDispatcher
import com.example.whatsapp.WhatsAppEnvironmentStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TalkSendRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `contacts service never assumes ambiguous or partial contact and filters digits`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val service = ContactsService(context)
        val deviceContacts = listOf(
            DeviceContact("1", "Alex Morgan", "+1 (555) 010-1234", "AM"),
            DeviceContact("2", "Alex Rivera", "+15550102", "AR"),
            DeviceContact("3", "KAX", "+15550199", "KX")
        )
        val recents = listOf(
            RecentContact(id = "r1", displayName = "KAX Studio", phoneNumber = "+15550188", initials = "KS")
        )

        val exactKax = service.resolveContactQuery("KAX", deviceContacts, recents)
        assertTrue(exactKax is ContactResolutionResult.ExactSingleMatch)
        assertEquals("+15550199", (exactKax as ContactResolutionResult.ExactSingleMatch).contact.phoneNumber)

        val ambiguousAlex = service.resolveContactQuery("Alex", deviceContacts, recents)
        assertTrue(ambiguousAlex is ContactResolutionResult.AmbiguousMatches)
        assertEquals(2, (ambiguousAlex as ContactResolutionResult.AmbiguousMatches).candidates.size)

        val digitFiltered = service.filterContacts(deviceContacts, "0101234")
        assertEquals(1, digitFiltered.size)
        assertEquals("Alex Morgan", digitFiltered.first().displayName)

        val missing = service.resolveContactQuery("Nonexistent", deviceContacts, recents)
        assertTrue(missing is ContactResolutionResult.NotFound)
    }

    @Test
    fun `enum deserialization and neural voice presets are valid`() {
        assertEquals(VoiceMode.NATURAL_AI, VoiceMode.fromRaw("LEGACY_UNKNOWN"))
        assertEquals(MessageDeliveryStatus.DRAFT, MessageDeliveryStatus.fromRaw(null))
        assertEquals(PocVariant.OGG_OPUS_CODEC_MIME, PocVariant.fromRaw("UNKNOWN"))
        assertEquals(PocObservedOutcome.PENDING_DEVICE_TEST, PocObservedOutcome.fromRaw("UNKNOWN"))
        assertEquals(WhatsAppTargetApp.WHATSAPP, WhatsAppTargetApp.fromRaw("UNKNOWN"))
        assertEquals("com.whatsapp.w4b", WhatsAppTargetApp.WHATSAPP_BUSINESS.packageName)
        assertTrue(DefaultNaturalVoices.size >= 4)
    }

    @Test
    fun `audio engine packages Gemini neural PCM bytes into valid RIFF wav and extracts peaks`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)

        val sampleCount = 2400
        val pcmBuffer = ByteBuffer.allocate(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val amp = if (i % 2 == 0) 9000.toShort() else (-9000).toShort()
            pcmBuffer.putShort(amp)
        }

        val result = engine.saveNeuralSpeechToWav(
            payload = NeuralSpeechPayload(
                audioBytes = pcmBuffer.array(),
                mimeType = "audio/L16;codec=pcm;rate=24000",
                voiceName = "Aoede"
            ),
            fileNamePrefix = "test_neural"
        )
        assertTrue(result.isSuccess)
        val audio = result.getOrThrow()
        assertTrue(audio.isNeuralVoice)
        assertTrue(audio.file.exists())
        assertTrue(audio.file.length() == 44L + sampleCount * 2L)
        assertEquals(48, audio.waveformPeaks.size)
        assertTrue(audio.waveformPeaks.all { it in 0.08..1.0 })

        audio.file.delete()
        engine.release()
    }

    @Test
    fun `audio engine extracts waveform peaks from valid PCM wav`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)
        val tempWav = File(context.cacheDir, "test_wave.wav")
        val sampleCount = 1600
        val pcmSize = sampleCount * 2
        val header = ByteBuffer.allocate(44 + pcmSize).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcmSize)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(16000)
        header.putInt(32000)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(pcmSize)
        for (i in 0 until sampleCount) {
            val amp = if (i % 2 == 0) 12000.toShort() else (-12000).toShort()
            header.putShort(amp)
        }
        tempWav.writeBytes(header.array())

        val peaks = engine.extractWavWaveform(tempWav, targetBars = 24)
        assertEquals(24, peaks.size)
        assertTrue(peaks.all { it in 0.08..1.0 })
        tempWav.delete()
        engine.release()
    }

    @Test
    fun `whatsapp dispatcher reports environment and firestore database config exists`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = WhatsAppDispatcher(context)
        val env = dispatcher.inspectEnvironment()
        assertEquals(34, env.apiLevel)
        assertTrue(env.oggMuxerSupported)
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }

    @Test
    fun `personal AI voice profile persists vocalStyleCue and loads audio bytes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)
        assertTrue(DefaultCalibrationPrompts.size >= 3)

        val sampleProfile = PersonalAiVoiceProfile(
            profileName = "Alex Studio",
            matchedPresetId = "orion_deep",
            matchedVoiceName = "Fenrir",
            recommendedSpeed = 0.96,
            toneStyle = "Calm & Grounded",
            vocalStyleCue = "Warm baritone register with relaxed phrasing and natural conversational pauses.",
            deliverySummary = "Steady pacing matched to Fenrir.",
            sampleCount = 3
        )
        engine.savePersonalAiVoiceProfile("uid_test_1", sampleProfile)

        val loaded = engine.loadPersonalAiVoiceProfile("uid_test_1")
        assertEquals("Alex Studio", loaded?.profileName)
        assertEquals("orion_deep", loaded?.matchedPresetId)
        assertEquals(0.96, loaded?.recommendedSpeed ?: 0.0, 0.001)
        assertEquals(
            "Warm baritone register with relaxed phrasing and natural conversational pauses.",
            loaded?.vocalStyleCue
        )
        assertNull(engine.loadPersonalAiVoiceProfile("uid_other"))

        val emptyWav = engine.getVoiceAudioFile("test_corrupt.wav")
        emptyWav.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        assertNull(engine.loadVoiceAudioBytes("test_corrupt.wav"))
        emptyWav.delete()

        val validAudio = engine.getVoiceAudioFile("test_sample_read.wav")
        validAudio.writeBytes(ByteArray(64) { (it % 127).toByte() })
        val readBytes = engine.loadVoiceAudioBytes("test_sample_read.wav")
        assertEquals(64, readBytes?.size)
        assertNull(engine.loadVoiceAudioBytes("missing_file.wav"))
        validAudio.delete()

        engine.clearPersonalAiVoiceProfile("uid_test_1")
        assertNull(engine.loadPersonalAiVoiceProfile("uid_test_1"))
        engine.release()
    }

    @Test
    fun `verified messaging target persists WhatsApp Business vs WhatsApp per user`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)
        val dispatcher = WhatsAppDispatcher(context)

        assertNull(engine.loadVerifiedTargetApp("uid_target_test"))
        engine.saveVerifiedTargetApp("uid_target_test", WhatsAppTargetApp.WHATSAPP_BUSINESS)
        assertEquals(WhatsAppTargetApp.WHATSAPP_BUSINESS, engine.loadVerifiedTargetApp("uid_target_test"))

        engine.saveVerifiedTargetApp("uid_target_test", WhatsAppTargetApp.WHATSAPP)
        assertEquals(WhatsAppTargetApp.WHATSAPP, engine.loadVerifiedTargetApp("uid_target_test"))

        val env = dispatcher.inspectEnvironment()
        assertEquals(false, env.whatsappAudioReady)
        assertEquals(false, env.whatsappBusinessAudioReady)
        engine.release()
    }

    @Test
    fun `ogg opus verifier validates WhatsApp mono 16kHz OGG Opus structure and rejects invalid files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pocDir = File(context.cacheDir, "poc_audio").apply { mkdirs() }

        val opusHead = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray(Charsets.US_ASCII))
            put(1.toByte()) // Opus version 1
            put(1.toByte()) // Mono
            putShort(312.toShort()) // Pre-skip
            putInt(16000) // Input sample rate 16kHz
            putShort(0.toShort()) // Output gain
            put(0.toByte()) // Mapping family 0
        }.array()

        val vendor = "TalkSend".toByteArray(Charsets.UTF_8)
        val opusTags = ByteBuffer.allocate(16 + vendor.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusTags".toByteArray(Charsets.US_ASCII))
            putInt(vendor.size)
            put(vendor)
            putInt(0) // user comment list length
        }.array()

        // Valid RFC 6716 Opus TOC byte 0x48 (config=9 SILK WB 20ms, mono, 1 frame -> 960 samples @ 48kHz)
        val fakeOpusFrame = ByteArray(32) { idx -> if (idx == 0) 0x48.toByte() else (itByte(idx)) }

        val validOggBytes = buildOggPage(headerType = 0x02, pageSeq = 0, payload = opusHead, granulePos = 0L) +
            buildOggPage(headerType = 0x00, pageSeq = 1, payload = opusTags, granulePos = 0L) +
            buildOggPage(headerType = 0x04, pageSeq = 2, payload = fakeOpusFrame, granulePos = 960L)

        val validFile = File(pocDir, "PTT-20261123-WA1234.ogg").apply { writeBytes(validOggBytes) }
        val passReport = OggOpusVerifier.verifyFile(validFile, "audio/ogg; codecs=opus")
        assertTrue(passReport.isValidOggContainer)
        assertTrue(passReport.allCrcValid)
        assertTrue(passReport.granulePositionsValid)
        assertTrue(passReport.meetsWhatsAppVoiceNoteSpec)
        assertEquals(3, passReport.oggPageCount)
        assertTrue(passReport.hasBosFlag)
        assertTrue(passReport.hasEosFlag)
        assertTrue(passReport.hasOpusHead)
        assertTrue(passReport.hasOpusTags)
        assertEquals(1, passReport.channelCount)
        assertEquals(16000, passReport.inputSampleRateHz)
        assertEquals("TalkSend", passReport.vendorString)
        assertEquals(1, passReport.audioDataPacketCount)
        assertTrue(passReport.estimatedDurationMs > 0L)
        assertTrue(passReport.checks.none { it.status == OggOpusCheckStatus.FAIL })
        validFile.delete()

        // Corrupted CRC-32 checksum should fail verification
        val corruptCrcBytes = validOggBytes.copyOf().apply { this[22] = (this[22].toInt() xor 0xFF).toByte() }
        val corruptCrcReport = OggOpusVerifier.verifyBytes("PTT-20261123-WA1235.ogg", corruptCrcBytes)
        assertFalse(corruptCrcReport.allCrcValid)
        assertFalse(corruptCrcReport.meetsWhatsAppVoiceNoteSpec)

        // Zero granulepos on final audio page (common MediaMuxer/OggWriter bug) should fail verification
        val zeroGranuleOgg = buildOggPage(0x02, 0, opusHead, 0L) +
            buildOggPage(0x00, 1, opusTags, 0L) +
            buildOggPage(0x04, 2, fakeOpusFrame, 0L)
        val zeroGranuleReport = OggOpusVerifier.verifyBytes("PTT-20261123-WA1236.ogg", zeroGranuleOgg)
        assertFalse(zeroGranuleReport.granulePositionsValid)
        assertFalse(zeroGranuleReport.meetsWhatsAppVoiceNoteSpec)

        // Stereo OpusHead should fail mono WhatsApp voice-note check
        val stereoHead = opusHead.copyOf().apply { this[9] = 2.toByte() }
        val stereoOgg = buildOggPage(0x02, 0, stereoHead, 0L) +
            buildOggPage(0x00, 1, opusTags, 0L) +
            buildOggPage(0x04, 2, fakeOpusFrame, 960L)
        val stereoReport = OggOpusVerifier.verifyBytes("PTT-20261123-WA2222.ogg", stereoOgg)
        assertTrue(stereoReport.isValidOggContainer)
        assertFalse(stereoReport.meetsWhatsAppVoiceNoteSpec)

        // Non-Ogg RIFF bytes in .ogg file should fail
        val nonOggReport = OggOpusVerifier.verifyBytes(
            "bad.ogg",
            "RIFF0000WAVEfmt 0000000000000000".toByteArray(Charsets.US_ASCII)
        )
        assertFalse(nonOggReport.isValidOggContainer)
        assertFalse(nonOggReport.meetsWhatsAppVoiceNoteSpec)
    }

    @Test
    fun `audio engine generates deterministic 16kHz test WAV and WhatsApp PTT filename`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)

        val wavResult = engine.generatePocTestToneWav(durationMs = 1000, sampleRate = 16000)
        assertTrue(wavResult.isSuccess)
        val wavFile = wavResult.getOrThrow()
        assertTrue(wavFile.exists())
        assertEquals(44L + 16000L * 2L, wavFile.length())
        val peaks = engine.extractWavWaveform(wavFile, targetBars = 24)
        assertEquals(24, peaks.size)
        assertTrue(peaks.max() > peaks.min())
        wavFile.delete()

        val pttName = engine.buildWhatsAppPttFileName("ogg")
        assertTrue(pttName.matches(Regex("^PTT-\\d{8}-WA\\d{4}\\.ogg$")))
        engine.release()
    }

    @Test
    fun `whatsapp dispatcher prepares inspectable ACTION_SEND intents for WhatsApp and WhatsApp Business`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = WhatsAppDispatcher(context)
        val pocDir = File(context.cacheDir, "poc_audio").apply { mkdirs() }
        val testOgg = File(pocDir, "PTT-20261123-WA5678.ogg").apply {
            writeBytes(byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte()))
        }

        val waPrepared = dispatcher.prepareAudioSendIntent(
            audioFile = testOgg,
            mimeType = "audio/ogg; codecs=opus",
            recipientPhone = "+1 (555) 010-9988",
            targetApp = WhatsAppTargetApp.WHATSAPP
        ).getOrThrow()
        assertEquals(Intent.ACTION_SEND, waPrepared.action)
        assertEquals("com.whatsapp", waPrepared.targetPackage)
        assertEquals("com.whatsapp", waPrepared.intent.`package`)
        assertEquals("audio/ogg; codecs=opus", waPrepared.mimeType)
        assertTrue(waPrepared.contentUri.startsWith("content://"))
        assertTrue(waPrepared.hasClipDataUri)
        assertTrue(waPrepared.hasReadUriGrantFlag)
        assertEquals("15550109988@s.whatsapp.net", waPrepared.jidExtra)
        assertEquals("15550109988@s.whatsapp.net", waPrepared.intent.getStringExtra("jid"))

        val diag = waPrepared.diagnosticReport
        assertEquals("PREPARED", diag.phase)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK, diag.rawFlagsValue)
        assertEquals("0x10000001", diag.rawFlagsHex)
        assertTrue("FLAG_GRANT_READ_URI_PERMISSION" in diag.activeFlagNames)
        assertTrue("FLAG_ACTIVITY_NEW_TASK" in diag.activeFlagNames)
        assertTrue(diag.flagDiagnostics.first { it.flagName == "FLAG_GRANT_READ_URI_PERMISSION" }.isSet)
        assertFalse(diag.flagDiagnostics.first { it.flagName == "FLAG_GRANT_WRITE_URI_PERMISSION" }.isSet)
        assertTrue(diag.clipDataAttached)
        assertTrue(diag.formattedLog.contains("FLAG_GRANT_READ_URI_PERMISSION (0x00000001): SET"))
        assertTrue(diag.formattedLog.contains("Intent.flags: 0x10000001"))

        val unflaggedIntent = Intent(Intent.ACTION_SEND).apply { type = "audio/ogg" }
        val unflaggedDiag = dispatcher.buildIntentDiagnosticReport(
            intent = unflaggedIntent,
            phase = "TEST_MISSING_FLAG",
            targetPackage = "com.whatsapp",
            contentUri = android.net.Uri.parse(waPrepared.contentUri),
            fileName = testOgg.name,
            fileSizeBytes = testOgg.length()
        )
        assertFalse(unflaggedDiag.flagDiagnostics.first { it.flagName == "FLAG_GRANT_READ_URI_PERMISSION" }.isSet)
        assertTrue(unflaggedDiag.debugHints.any { it.contains("FLAG_GRANT_READ_URI_PERMISSION is NOT set") })

        val wabPrepared = dispatcher.prepareAudioSendIntent(
            audioFile = testOgg,
            mimeType = "audio/ogg",
            recipientPhone = "+1 555-010-7744",
            targetApp = WhatsAppTargetApp.WHATSAPP_BUSINESS
        ).getOrThrow()
        assertEquals("com.whatsapp.w4b", wabPrepared.targetPackage)
        assertEquals("com.whatsapp.w4b", wabPrepared.intent.`package`)
        assertEquals("audio/ogg", wabPrepared.mimeType)
        assertTrue(wabPrepared.contentUri.startsWith("content://"))
        assertTrue(wabPrepared.hasClipDataUri)
        assertTrue(wabPrepared.hasReadUriGrantFlag)
        assertEquals("15550107744@s.whatsapp.net", wabPrepared.jidExtra)
        assertEquals("0x10000001", wabPrepared.diagnosticReport.rawFlagsHex)

        testOgg.delete()
    }

    @Test
    fun `voice training progress calculates sample collection and stage fractions accurately`() {
        val idle = VoiceTrainingProgress(stage = VoiceTrainingStage.IDLE, sampleCount = 0)
        assertEquals(0.0f, idle.sampleCollectionFraction, 0.001f)
        assertEquals(0.0f, idle.trainingProcessFraction, 0.001f)

        val extracting = VoiceTrainingProgress(stage = VoiceTrainingStage.EXTRACTING_AUDIO, sampleCount = 1)
        assertEquals(1f / 3f, extracting.sampleCollectionFraction, 0.001f)
        assertEquals(0.30f, extracting.trainingProcessFraction, 0.001f)

        val analyzing = VoiceTrainingProgress(stage = VoiceTrainingStage.ANALYZING_PROSODY, sampleCount = 2)
        assertEquals(2f / 3f, analyzing.sampleCollectionFraction, 0.001f)
        assertEquals(0.68f, analyzing.trainingProcessFraction, 0.001f)

        val calibrating = VoiceTrainingProgress(stage = VoiceTrainingStage.CALIBRATING_PROFILE, sampleCount = 3)
        assertEquals(1.0f, calibrating.sampleCollectionFraction, 0.001f)
        assertEquals(0.92f, calibrating.trainingProcessFraction, 0.001f)

        val completed = VoiceTrainingProgress(stage = VoiceTrainingStage.COMPLETED, sampleCount = 5)
        assertEquals(1.0f, completed.sampleCollectionFraction, 0.001f)
        assertEquals(1.0f, completed.trainingProcessFraction, 0.001f)

        val failed = VoiceTrainingProgress(stage = VoiceTrainingStage.FAILED, sampleCount = 2)
        assertEquals(0.0f, failed.trainingProcessFraction, 0.001f)
    }

    @Test
    fun `ai calibration opt in and terms acceptance persist per user and voice import creates playable sample`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)

        // AI Calibration Opt-In defaults true and persists per user
        assertTrue(engine.loadAiCalibrationOptIn("uid_studio_a"))
        engine.saveAiCalibrationOptIn("uid_studio_a", false)
        assertFalse(engine.loadAiCalibrationOptIn("uid_studio_a"))
        assertTrue(engine.loadAiCalibrationOptIn("uid_studio_b"))

        // Terms & Conditions must default false after sign-in until accepted per user
        assertFalse(AudioEngine.hasAcceptedTerms(context, "uid_terms_1"))
        assertEquals(0L, AudioEngine.getTermsAcceptedAt(context, "uid_terms_1"))
        AudioEngine.saveTermsAccepted(context, "uid_terms_1", true)
        assertTrue(AudioEngine.hasAcceptedTerms(context, "uid_terms_1"))
        assertTrue(AudioEngine.getTermsAcceptedAt(context, "uid_terms_1") > 0L)
        assertFalse(AudioEngine.hasAcceptedTerms(context, "uid_terms_2"))

        // External voice import reads a local audio file via ContentResolver URI and copies into voice_audio
        val sourceWav = engine.generatePocTestToneWav(durationMs = 800, sampleRate = 16000).getOrThrow()
        val importedResult = engine.importExternalVoiceSample(Uri.fromFile(sourceWav), filePrefix = "entered_test")
        assertTrue(importedResult.isSuccess)
        val imported = importedResult.getOrThrow()
        assertTrue(imported.file.exists())
        assertTrue(imported.waveformPeaks.size == 48)

        val staged = engine.copyAudioToPocCache(imported.file, useWhatsAppPttNaming = false).getOrThrow()
        assertTrue(staged.exists())
        assertTrue(staged.length() == imported.file.length())

        sourceWav.delete()
        imported.file.delete()
        staged.delete()
        engine.release()
    }

    @Test
    fun `whatsapp poc tester displays OGG Opus requirements help overlay with failure context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val env = WhatsAppDispatcher(context).inspectEnvironment()
        val failedReport = OggOpusVerifier.verifyBytes(
            fileName = "fallback.m4a",
            bytes = "ftypM4A 000000000000000000000000".toByteArray(Charsets.US_ASCII),
            expectedMimeType = "audio/mp4"
        )

        composeTestRule.setContent {
            TalkSendTheme {
                VoicesAndPocScreen(
                    selectedSection = 2,
                    onSelectSection = {},
                    userSettingsState = FirestoreUiState.Success(UserSettings()),
                    voiceProfilesState = FirestoreUiState.Success(emptyList()),
                    recentContactsState = FirestoreUiState.Success(emptyList()),
                    selectedPersonalProfile = null,
                    personalAiProfile = null,
                    isGeneratingAiProfile = false,
                    isRecordingPersonal = false,
                    recordingAmplitude = 0f,
                    playbackState = PlaybackState(),
                    pocState = PocUiState(
                        environment = env,
                        selectedContainer = PocContainerOption.M4A_AAC,
                        lastGeneratedFileName = "fallback.m4a",
                        lastGeneratedFileBytes = 32L,
                        structureReport = failedReport
                    ),
                    pocRunsState = FirestoreUiState.Success(emptyList()),
                    onSelectVoiceMode = {},
                    onSelectNaturalVoice = {},
                    onUpdateSpeakingSpeed = {},
                    onPreviewNaturalVoice = {},
                    onOpenConsentDialog = {},
                    onRevokeConsentAndDelete = {},
                    onStartPersonalRecording = { true },
                    onStopPersonalRecording = { _, _, _ -> },
                    onGenerateAiProfile = {},
                    onActivateAiProfile = {},
                    onPreviewAiProfile = {},
                    onSelectPersonalProfile = {},
                    onTogglePlayFile = {},
                    onDeletePersonalProfile = {},
                    onOpenContactsTab = {},
                    onComposeCustomText = { _, _, _ -> },
                    onAddManualContactAndCompose = { _, _, _, _ -> },
                    onSelectPocVariant = {},
                    onSelectPocTargetApp = {},
                    onSelectPocAudioSource = {},
                    onSelectPocContainer = {},
                    onSelectPocMimeType = {},
                    onUpdatePocSampleText = {},
                    onUpdatePocTargetPhone = {},
                    onGeneratePocFile = {},
                    onVerifyPocStructure = {},
                    onTogglePocPlayback = {},
                    onSetupPocIntent = {},
                    onLaunchPocIntent = {},
                    onRunPocTest = {},
                    onUpdatePocOutcome = { _, _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("poc_ogg_help_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("poc_help_overlay_dialog").assertDoesNotExist()

        composeTestRule.onNodeWithTag("poc_ogg_help_button").performClick()

        composeTestRule.onNodeWithTag("poc_help_overlay_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("OGG/Opus File Requirements").assertIsDisplayed()
        composeTestRule.onNodeWithText("Current File Failed (fallback.m4a)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Required OGG/Opus Spec (9 Checks)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Why Certain Files Fail").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("poc_help_done_button").performClick()
        composeTestRule.onNodeWithTag("poc_help_overlay_dialog").assertDoesNotExist()
    }

    @Test
    fun `ogg opus muxer generates multi-page compliant RFC 7845 file with exact CRC and 48kHz granules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pocDir = File(context.cacheDir, "poc_audio").apply { mkdirs() }
        val outFile = File(pocDir, "PTT-20261208-WA9999.ogg")

        // 50 packets * 20ms (960 samples @ 48kHz) = 1.0 second = 48,000 total samples
        val packets = List(50) { pIdx ->
            ByteArray(40) { bIdx -> if (bIdx == 0) 0x48.toByte() else ((pIdx + bIdx) and 0x7F).toByte() }
        }
        assertEquals(960, OggOpusMuxer.parseOpusPacketSamples48k(packets.first()))

        OggOpusMuxer.writeOggOpusFile(
            outputFile = outFile,
            audioPackets = packets,
            inputSampleRateHz = 16000,
            channels = 1,
            preSkip48k = 312,
            vendor = "TalkSend"
        )

        val report = OggOpusVerifier.verifyFile(outFile, "audio/ogg; codecs=opus")
        assertTrue(report.meetsWhatsAppVoiceNoteSpec)
        assertTrue(report.allCrcValid)
        assertTrue(report.granulePositionsValid)
        assertTrue(report.oggPageCount >= 5)
        assertEquals(50, report.audioDataPacketCount)
        assertEquals(48_000L, report.finalGranulePos)
        assertEquals(((48_000L - 312L) * 1000L) / 48_000L, report.estimatedDurationMs)
        outFile.delete()
    }

    @Test
    fun `quiet modulated WAV produces peak-normalized non-flat vibration waveform`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)
        val quietWav = File(context.cacheDir, "quiet_speech.wav")
        val sampleRate = 16000
        val totalSamples = sampleRate // 1 second
        val pcmBytes = totalSamples * 2
        val buf = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(36 + pcmBytes)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray())
        buf.putInt(pcmBytes)
        for (i in 0 until totalSamples) {
            // Alternating quiet speech syllables (~1800) and pauses (~250)
            val syllable = (i / 1600) % 2 == 0
            val amp = if (syllable) (1800.0 * kotlin.math.sin(2.0 * Math.PI * 180.0 * i / sampleRate)).toInt() else 120
            buf.putShort(amp.toShort())
        }
        quietWav.writeBytes(buf.array())

        val peaks = engine.extractWavWaveform(quietWav, targetBars = 48)
        assertEquals(48, peaks.size)
        val spread = peaks.max() - peaks.min()
        assertTrue("Expected dynamic vibration spread >= 0.30 but got $spread", spread >= 0.30)
        quietWav.delete()
        engine.release()
    }

    @Test
    fun `acoustic analyzer maps deep and bright F0 frequencies to distinct presets and pitch multipliers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AudioEngine(context)

        fun writeToneWav(fileName: String, freqHz: Double): File {
            val file = File(context.cacheDir, fileName)
            val sr = 16000
            val count = sr // 1s
            val buf = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray())
            buf.putInt(36 + count * 2)
            buf.put("WAVE".toByteArray())
            buf.put("fmt ".toByteArray())
            buf.putInt(16)
            buf.putShort(1)
            buf.putShort(1)
            buf.putInt(sr)
            buf.putInt(sr * 2)
            buf.putShort(2)
            buf.putShort(16)
            buf.put("data".toByteArray())
            buf.putInt(count * 2)
            for (i in 0 until count) {
                val s = (12000.0 * kotlin.math.sin(2.0 * Math.PI * freqHz * i / sr)).toInt().toShort()
                buf.putShort(s)
            }
            file.writeBytes(buf.array())
            return file
        }

        val deepWav = writeToneWav("deep_voice.wav", 102.0)
        val brightWav = writeToneWav("bright_voice.wav", 230.0)

        val deepProfile = engine.analyzeWavCharacteristics(deepWav, "Deep Sample", "Alex", 1)
        val brightProfile = engine.analyzeWavCharacteristics(brightWav, "Bright Sample", "Alex", 1)

        assertEquals("marcus_deep", deepProfile.matchedPresetId)
        assertEquals("zoe_bright", brightProfile.matchedPresetId)
        assertTrue(deepProfile.pitchMultiplier in 0.84f..1.18f)
        assertTrue(brightProfile.pitchMultiplier in 0.84f..1.18f)

        deepWav.delete()
        brightWav.delete()
        engine.release()
    }

    @Test
    fun `whatsapp dispatcher resolveBestOggMimeType returns valid ogg mime`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = WhatsAppDispatcher(context)
        val mimeWa = dispatcher.resolveBestOggMimeType(WhatsAppTargetApp.WHATSAPP)
        val mimeW4b = dispatcher.resolveBestOggMimeType(WhatsAppTargetApp.WHATSAPP_BUSINESS)
        assertTrue(mimeWa == "audio/ogg; codecs=opus" || mimeWa == "audio/ogg")
        assertTrue(mimeW4b == "audio/ogg; codecs=opus" || mimeW4b == "audio/ogg")
    }

    @Test
    fun `auth screen renders all three working Google sign-in options`() {
        composeTestRule.setContent {
            TalkSendTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeTestRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_one_tap_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_switch_account_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `home screen renders Audio Message bubble with duration and exact text dictation mic`() {
        val sampleMessage = VoiceMessageRecord(
            id = "msg_1",
            recipientName = "Alex",
            recipientPhone = "+15550199",
            messageText = "Running 5 minutes late",
            voiceMode = VoiceMode.PERSONAL_VOICE.name,
            voiceLabel = "My Voice • Personal AI",
            durationMs = 4000L,
            deliveryStatus = MessageDeliveryStatus.DISPATCHED_TO_WHATSAPP.name,
            localFileName = "msg_1.ogg",
            waveformPeaks = listOf(0.2, 0.85, 0.4, 0.95, 0.3, 0.75)
        )
        composeTestRule.setContent {
            TalkSendTheme {
                HomeScreen(
                    userSettingsState = FirestoreUiState.Success(UserSettings(displayName = "Sam")),
                    recentContactsState = FirestoreUiState.Success(emptyList()),
                    voiceMessagesState = FirestoreUiState.Success(listOf(sampleMessage)),
                    personalAiProfile = null,
                    enteredVoicesCount = 1,
                    activeEnteredVoiceLabel = "My Sample",
                    commandInput = "",
                    isInterpretingCommand = false,
                    commandFeedback = null,
                    liveState = LiveConversationState.Idle,
                    playbackState = PlaybackState(),
                    selectedWhatsAppTarget = WhatsAppTargetApp.WHATSAPP,
                    isTargetAppVerified = true,
                    whatsAppEnvironment = WhatsAppEnvironmentStatus(
                        whatsappInstalled = true,
                        whatsappBusinessInstalled = true,
                        oggMuxerSupported = true,
                        apiLevel = 34
                    ),
                    onCommandInputChange = {},
                    onSubmitInstruction = {},
                    onComposeCustomMessage = { _, _, _, _ -> },
                    onOpenLiveConversation = {},
                    onVerifyTargetApp = {},
                    onSelectRecentContact = {},
                    onOpenContactsTab = {},
                    onOpenVoiceLibraryTab = {},
                    onOpenVoiceHistoryTab = {},
                    onOpenSettingsTab = {},
                    onOpenMessagePreview = {},
                    onToggleMessagePlayback = {},
                    onSeekMessageFraction = { _, _ -> },
                    onDeleteMessage = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_voice_dictation_button"))
        composeTestRule.onNodeWithTag("home_voice_dictation_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_mode_exact_text"))
        composeTestRule.onNodeWithTag("home_mode_exact_text").performClick()
        composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_exact_voice_dictation_button"))
        composeTestRule.onNodeWithTag("home_exact_voice_dictation_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_audio_bubble_msg_1"))
        composeTestRule.onNodeWithTag("home_audio_bubble_msg_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasText("Audio Message • 0:04"))
        composeTestRule.onNodeWithText("Audio Message • 0:04").assertIsDisplayed()
    }

    @Test
    fun `voice studio allows speaking typed or dictated text as soon as voice sample is entered`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val env = WhatsAppDispatcher(context).inspectEnvironment()
        val enteredProfile = PersonalVoiceProfile(
            id = "vp_1",
            userId = "u_1",
            label = "Sam Natural",
            transcript = "Hello world",
            durationMs = 3000L,
            localFileName = "sample.wav",
            consentGranted = true
        )

        composeTestRule.setContent {
            TalkSendTheme {
                VoicesAndPocScreen(
                    selectedSection = 0,
                    onSelectSection = {},
                    userSettingsState = FirestoreUiState.Success(
                        UserSettings(
                            personalVoiceConsent = true,
                            voiceMode = VoiceMode.PERSONAL_VOICE.name
                        )
                    ),
                    voiceProfilesState = FirestoreUiState.Success(listOf(enteredProfile)),
                    recentContactsState = FirestoreUiState.Success(emptyList()),
                    selectedPersonalProfile = enteredProfile,
                    personalAiProfile = null,
                    isGeneratingAiProfile = false,
                    isRecordingPersonal = false,
                    recordingAmplitude = 0f,
                    playbackState = PlaybackState(),
                    pocState = PocUiState(environment = env),
                    pocRunsState = FirestoreUiState.Success(emptyList()),
                    onSelectVoiceMode = {},
                    onSelectNaturalVoice = {},
                    onUpdateSpeakingSpeed = {},
                    onPreviewNaturalVoice = {},
                    onOpenConsentDialog = {},
                    onRevokeConsentAndDelete = {},
                    onStartPersonalRecording = { true },
                    onStopPersonalRecording = { _, _, _ -> },
                    onGenerateAiProfile = {},
                    onActivateAiProfile = {},
                    onPreviewAiProfile = {},
                    onSelectPersonalProfile = {},
                    onTogglePlayFile = {},
                    onDeletePersonalProfile = {},
                    onOpenContactsTab = {},
                    onComposeCustomText = { _, _, _ -> },
                    onAddManualContactAndCompose = { _, _, _, _ -> },
                    onSelectPocVariant = {},
                    onSelectPocTargetApp = {},
                    onSelectPocAudioSource = {},
                    onSelectPocContainer = {},
                    onSelectPocMimeType = {},
                    onUpdatePocSampleText = {},
                    onUpdatePocTargetPhone = {},
                    onGeneratePocFile = {},
                    onVerifyPocStructure = {},
                    onTogglePocPlayback = {},
                    onSetupPocIntent = {},
                    onLaunchPocIntent = {},
                    onRunPocTest = {},
                    onUpdatePocOutcome = { _, _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("studio_send_mode_ai").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("studio_send_mode_entered").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("studio_dictate_message_button").performScrollTo().assertIsDisplayed()
    }

    private fun itByte(idx: Int): Byte = ((idx + 1) and 0x7F).toByte()

    private fun buildOggPage(
        headerType: Int,
        pageSeq: Int,
        payload: ByteArray,
        granulePos: Long = 0L
    ): ByteArray {
        assertTrue(payload.size < 255)
        val out = ByteBuffer.allocate(28 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("OggS".toByteArray(Charsets.US_ASCII))
        out.put(0.toByte()) // stream structure version
        out.put(headerType.toByte())
        out.putLong(granulePos)
        out.putInt(1001) // serial
        out.putInt(pageSeq)
        out.putInt(0) // checksum placeholder
        out.put(1.toByte()) // 1 segment
        out.put(payload.size.toByte()) // segment lacing value
        out.put(payload)
        val page = out.array()
        val crc = OggOpusMuxer.computeOggCrc32(page)
        ByteBuffer.wrap(page, 22, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc)
        return page
    }
}
