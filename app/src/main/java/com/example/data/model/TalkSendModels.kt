package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VoiceMode(val label: String) {
    NATURAL_AI("Natural AI Voice"),
    PERSONAL_VOICE("Personal Voice");

    companion object {
        fun fromRaw(raw: String?): VoiceMode =
            entries.firstOrNull { it.name == raw } ?: NATURAL_AI
    }
}

enum class MessageDeliveryStatus(val label: String) {
    DRAFT("Draft"),
    CONFIRMED("Confirmed"),
    DISPATCHED_TO_WHATSAPP("Dispatched to WhatsApp");

    companion object {
        fun fromRaw(raw: String?): MessageDeliveryStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class VoiceSampleType(val label: String) {
    CALIBRATION_PHRASE("Calibration Sample"),
    DIRECT_TAKE("Direct Voice Take");

    companion object {
        fun fromRaw(raw: String?): VoiceSampleType =
            entries.firstOrNull { it.name == raw } ?: DIRECT_TAKE
    }
}

enum class WhatsAppTargetApp(
    val label: String,
    val packageName: String
) {
    WHATSAPP("WhatsApp", "com.whatsapp"),
    WHATSAPP_BUSINESS("WhatsApp Business", "com.whatsapp.w4b"),
    SYSTEM_CHOOSER("Share Chooser", "");

    companion object {
        fun fromRaw(raw: String?): WhatsAppTargetApp =
            entries.firstOrNull { it.name == raw } ?: WHATSAPP
    }
}

enum class PocVariant(
    val title: String,
    val containerFormat: String,
    val mimeType: String,
    val targetPackage: String,
    val description: String
) {
    OGG_OPUS_CODEC_MIME(
        title = "WhatsApp • OGG/Opus (codec MIME)",
        containerFormat = "OGG/Opus",
        mimeType = "audio/ogg; codecs=opus",
        targetPackage = "com.whatsapp",
        description = "16kHz mono Opus bitstream inside an Ogg container sent with explicit codec MIME."
    ),
    OGG_PLAIN_MIME(
        title = "WhatsApp • OGG/Opus (audio/ogg)",
        containerFormat = "OGG/Opus",
        mimeType = "audio/ogg",
        targetPackage = "com.whatsapp",
        description = "16kHz mono Ogg/Opus container sent with audio/ogg MIME to test WhatsApp voice-note parsing."
    ),
    WHATSAPP_BUSINESS_OGG_CODEC(
        title = "WhatsApp Business • OGG/Opus (codec MIME)",
        containerFormat = "OGG/Opus",
        mimeType = "audio/ogg; codecs=opus",
        targetPackage = "com.whatsapp.w4b",
        description = "16kHz mono Ogg/Opus container sent with explicit codec MIME to WhatsApp Business (com.whatsapp.w4b)."
    ),
    WHATSAPP_BUSINESS_OGG(
        title = "WhatsApp Business • OGG/Opus (audio/ogg)",
        containerFormat = "OGG/Opus",
        mimeType = "audio/ogg",
        targetPackage = "com.whatsapp.w4b",
        description = "16kHz mono Ogg/Opus container targeted directly to WhatsApp Business (com.whatsapp.w4b)."
    ),
    M4A_AAC_MIME(
        title = "WhatsApp • M4A AAC Fallback",
        containerFormat = "M4A/AAC",
        mimeType = "audio/mp4",
        targetPackage = "com.whatsapp",
        description = "Hardware-encoded AAC audio in MPEG-4 container; reliable standard audio share."
    ),
    WHATSAPP_BUSINESS_M4A(
        title = "WhatsApp Business • M4A AAC Fallback",
        containerFormat = "M4A/AAC",
        mimeType = "audio/mp4",
        targetPackage = "com.whatsapp.w4b",
        description = "Hardware-encoded AAC audio in MPEG-4 container targeted to WhatsApp Business."
    ),
    CHOOSER_ANY_AUDIO(
        title = "System Chooser (audio/*)",
        containerFormat = "OGG/Opus",
        mimeType = "audio/*",
        targetPackage = "",
        description = "Dispatches Ogg/Opus file through Android system share sheet without package pinning."
    );

    companion object {
        fun fromRaw(raw: String?): PocVariant =
            entries.firstOrNull { it.name == raw } ?: OGG_OPUS_CODEC_MIME
    }
}

enum class PocAudioSource(val label: String, val subtitle: String) {
    SYNTHETIC_16KHZ_SIGNAL(
        label = "16kHz Test Tone",
        subtitle = "Deterministic speech-cadence PCM tone (works offline without TTS)."
    ),
    TEXT_TO_SPEECH(
        label = "Spoken Text",
        subtitle = "Synthesizes custom PoC phrase using voice engine before encoding."
    )
}

enum class PocContainerOption(
    val label: String,
    val extension: String,
    val useOggOpus: Boolean,
    val defaultMimeType: String
) {
    OGG_OPUS_PTT(
        label = "OGG/Opus (.ogg PTT)",
        extension = "ogg",
        useOggOpus = true,
        defaultMimeType = "audio/ogg; codecs=opus"
    ),
    OPUS_EXT(
        label = "OGG/Opus (.opus PTT)",
        extension = "opus",
        useOggOpus = true,
        defaultMimeType = "audio/ogg"
    ),
    M4A_AAC(
        label = "M4A/AAC (.m4a)",
        extension = "m4a",
        useOggOpus = false,
        defaultMimeType = "audio/mp4"
    )
}

enum class PocObservedOutcome(val label: String) {
    PENDING_DEVICE_TEST("Pending Device Check"),
    NATIVE_VOICE_BUBBLE("Native Voice Bubble"),
    AUDIO_ATTACHMENT("Standard Audio Attachment"),
    UNSUPPORTED_OR_FAILED("Rejected / Unsupported");

    companion object {
        fun fromRaw(raw: String?): PocObservedOutcome =
            entries.firstOrNull { it.name == raw } ?: PENDING_DEVICE_TEST
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val voiceMode: String = VoiceMode.NATURAL_AI.name,
    val selectedVoiceId: String = "aria_warm",
    val speakingSpeed: Double = 1.0,
    val personalVoiceConsent: Boolean = false,
    val consentUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedVoiceMode: VoiceMode get() = VoiceMode.fromRaw(voiceMode)
}

@Keep
@IgnoreExtraProperties
data class RecentContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val initials: String = "",
    val usageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VoiceMessageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recipientName: String = "",
    val recipientPhone: String = "",
    val messageText: String = "",
    val voiceMode: String = VoiceMode.NATURAL_AI.name,
    val voiceLabel: String = "",
    val durationMs: Long = 0L,
    val deliveryStatus: String = MessageDeliveryStatus.DRAFT.name,
    val localFileName: String = "",
    val mimeType: String = "",
    val waveformPeaks: List<Double> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedVoiceMode: VoiceMode get() = VoiceMode.fromRaw(voiceMode)
    val parsedStatus: MessageDeliveryStatus get() = MessageDeliveryStatus.fromRaw(deliveryStatus)
}

@Keep
@IgnoreExtraProperties
data class PersonalVoiceProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val sampleType: String = VoiceSampleType.DIRECT_TAKE.name,
    val transcript: String = "",
    val durationMs: Long = 0L,
    val localFileName: String = "",
    val consentGranted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedSampleType: VoiceSampleType get() = VoiceSampleType.fromRaw(sampleType)
}

@Keep
@IgnoreExtraProperties
data class WhatsAppPocRun(
    @DocumentId val id: String = "",
    val userId: String = "",
    val variantId: String = PocVariant.OGG_OPUS_CODEC_MIME.name,
    val containerFormat: String = "OGG/Opus",
    val mimeType: String = "audio/ogg; codecs=opus",
    val targetPackage: String = "com.whatsapp",
    val observedOutcome: String = PocObservedOutcome.PENDING_DEVICE_TEST.name,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedVariant: PocVariant get() = PocVariant.fromRaw(variantId)
    val parsedOutcome: PocObservedOutcome get() = PocObservedOutcome.fromRaw(observedOutcome)
}

data class NaturalVoicePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val pitch: Float,
    val defaultRate: Float,
    val geminiVoiceName: String
)

data class PersonalAiVoiceProfile(
    val profileName: String = "",
    val matchedPresetId: String = "aria_warm",
    val matchedVoiceName: String = "Aoede",
    val recommendedSpeed: Double = 1.0,
    val toneStyle: String = "Warm & Conversational",
    val vocalStyleCue: String = "",
    val deliverySummary: String = "",
    val sampleCount: Int = 0,
    val pitchMultiplier: Float = 1.0f
)

data class CalibrationPromptTemplate(
    val id: String,
    val title: String,
    val script: String
)

enum class VoiceTrainingStage(val title: String, val progress: Float) {
    IDLE("Ready to Train", 0.0f),
    EXTRACTING_AUDIO("Extracting Audio Features", 0.30f),
    ANALYZING_PROSODY("Analyzing Cadence & Pitch", 0.68f),
    CALIBRATING_PROFILE("Calibrating Neural Profile", 0.92f),
    COMPLETED("Training Complete", 1.0f),
    FAILED("Training Interrupted", 0.0f)
}

data class VoiceTrainingProgress(
    val stage: VoiceTrainingStage = VoiceTrainingStage.IDLE,
    val sampleCount: Int = 0,
    val recommendedSamples: Int = 3,
    val totalDurationMs: Long = 0L,
    val aiCalibrationOptIn: Boolean = true,
    val detailMessage: String = ""
) {
    val sampleCollectionFraction: Float
        get() = (sampleCount.toFloat() / recommendedSamples.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    val trainingProcessFraction: Float
        get() = when (stage) {
            VoiceTrainingStage.IDLE,
            VoiceTrainingStage.FAILED -> 0.0f
            VoiceTrainingStage.EXTRACTING_AUDIO,
            VoiceTrainingStage.ANALYZING_PROSODY,
            VoiceTrainingStage.CALIBRATING_PROFILE,
            VoiceTrainingStage.COMPLETED -> stage.progress
        }
}

val DefaultCalibrationPrompts = listOf(
    CalibrationPromptTemplate(
        id = "greeting",
        title = "1. Natural Greeting",
        script = "Hey! Just checking in to see how your day is going—let me know when you have a minute to catch up."
    ),
    CalibrationPromptTemplate(
        id = "update",
        title = "2. Conversational Update",
        script = "I am wrapping up here now and should be ready in about fifteen minutes. Send me a quick ping when you head out."
    ),
    CalibrationPromptTemplate(
        id = "expressive",
        title = "3. Expressive Note",
        script = "That sounds awesome! Let's lock that in for tomorrow afternoon and celebrate after."
    )
)

val DefaultNaturalVoices = listOf(
    NaturalVoicePreset("aria_warm", "Aria", "Warm & Conversational (Neural)", 1.02f, 1.0f, "Aoede"),
    NaturalVoicePreset("orion_deep", "Orion", "Calm & Grounded (Neural)", 0.90f, 0.96f, "Fenrir"),
    NaturalVoicePreset("nova_crisp", "Leo", "Upbeat & Natural (Neural)", 1.06f, 1.02f, "Puck"),
    NaturalVoicePreset("lyra_calm", "Maya", "Soft & Reassuring (Neural)", 0.97f, 0.95f, "Kore"),
    NaturalVoicePreset("zoe_bright", "Zoe", "Bright & Effortless (Neural)", 1.04f, 1.0f, "Zephyr"),
    NaturalVoicePreset("marcus_deep", "Marcus", "Deep & Steadfast (Neural)", 0.86f, 0.94f, "Charon")
)
