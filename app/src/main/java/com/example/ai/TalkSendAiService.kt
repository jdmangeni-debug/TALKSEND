@file:OptIn(PublicPreviewAPI::class)

package com.example.ai

import android.util.Log
import com.example.data.model.DefaultNaturalVoices
import com.example.data.model.PersonalAiVoiceProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class InterpretedCommand(
    val action: String,
    val recipientQuery: String,
    val messageText: String,
    val toneHint: String,
    val clarificationQuestion: String,
    val reasoningSummary: String,
    val targetAppHint: String = "UNSPECIFIED"
)

data class NeuralSpeechPayload(
    val audioBytes: ByteArray,
    val mimeType: String,
    val voiceName: String
)

data class InlineAudioClip(
    val label: String,
    val mimeType: String,
    val bytes: ByteArray
)

class TalkSendAiService {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "action" to Schema.enumeration(
                values = listOf("SEND_VOICE_NOTE", "CLARIFY", "UNSUPPORTED"),
                description = "Whether the instruction is a clear voice note request, needs clarification, or is unrelated."
            ),
            "recipientQuery" to Schema.string(
                description = "Contact name, nickname, or phone number requested by the user. Empty string if missing."
            ),
            "messageText" to Schema.string(
                description = "The exact spoken message content to synthesize for the recipient. Clean and natural."
            ),
            "toneHint" to Schema.string(
                description = "Suggested vocal delivery style, e.g. Warm, Casual, Urgent, Formal."
            ),
            "clarificationQuestion" to Schema.string(
                description = "Question to ask the user if recipient or message content is missing or ambiguous."
            ),
            "reasoningSummary" to Schema.string(
                description = "Short 1-sentence explanation of how the command was parsed."
            ),
            "targetAppHint" to Schema.enumeration(
                values = listOf("WHATSAPP", "WHATSAPP_BUSINESS", "UNSPECIFIED"),
                description = "Which app the user named: WHATSAPP_BUSINESS if they explicitly asked for WhatsApp Business, WHATSAPP if they named regular WhatsApp, else UNSPECIFIED."
            )
        ),
        optionalProperties = listOf("toneHint", "clarificationQuestion", "targetAppHint")
    )

    // Uses gemini-4-carbon with ThinkingLevel.HIGH and NO maxOutputTokens per project requirements.
    private val commandModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = content {
                text(
                    "You are TalkSend's precision command interpreter. " +
                        "Extract the recipient name/query, exact message text, and target app (WhatsApp vs WhatsApp Business) from the user's messaging instruction. " +
                        "Example: 'Send KAX a WhatsApp voice note saying hello.' -> action=SEND_VOICE_NOTE, recipientQuery='KAX', messageText='Hello!', targetAppHint='WHATSAPP'. " +
                        "Example: 'Send Alex a WhatsApp Business voice note saying on my way.' -> action=SEND_VOICE_NOTE, recipientQuery='Alex', messageText='On my way.', targetAppHint='WHATSAPP_BUSINESS'. " +
                        "If the recipient or message body is missing or genuinely unclear, set action=CLARIFY and explain in clarificationQuestion. " +
                        "Never invent a contact name or fabricate message content that the user did not ask to send."
                )
            }
        )
    }

    suspend fun interpretCommand(instruction: String): Result<InterpretedCommand> {
        val trimmed = instruction.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter or speak a messaging instruction first."))
        }
        return try {
            val response = withTimeout(60_000L) {
                commandModel.generateContent(trimmed)
            }
            val jsonString = response.text
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response."))

            val json = JSONObject(jsonString)
            Result.success(
                InterpretedCommand(
                    action = json.optString("action", "CLARIFY"),
                    recipientQuery = json.optString("recipientQuery", "").trim(),
                    messageText = json.optString("messageText", "").trim(),
                    toneHint = json.optString("toneHint", "Natural").ifBlank { "Natural" },
                    clarificationQuestion = json.optString("clarificationQuestion", ""),
                    reasoningSummary = json.optString("reasoningSummary", ""),
                    targetAppHint = json.optString("targetAppHint", "UNSPECIFIED").ifBlank { "UNSPECIFIED" }
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Command interpretation timed out", e)
            Result.failure(IllegalStateException("AI reasoning timed out after 60 seconds. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Command interpretation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Generates lifelike, conversational neural speech via Gemini Flash TTS (`gemini-3.1-flash-tts-preview`)
     * using Firebase AI Logic (`ResponseModality.AUDIO` + `SpeechConfig`), avoiding robotic device TTS cadence.
     */
    suspend fun synthesizeNaturalNeuralSpeech(
        text: String,
        voiceName: String,
        toneHint: String = "Warm and conversational",
        speakingSpeed: Float = 1.0f,
        vocalStyleCue: String = ""
    ): Result<NeuralSpeechPayload> {
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("Message text cannot be empty."))
        }

        val paceDescription = when {
            speakingSpeed <= 0.8f -> "slow, relaxed, and unhurried"
            speakingSpeed <= 0.95f -> "slightly relaxed and thoughtful"
            speakingSpeed >= 1.25f -> "brisk, energetic, and concise"
            else -> "natural, effortless conversational pace"
        }

        val ttsModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = NEURAL_TTS_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(voiceName))
                temperature = 0.7f
            }
        )

        val cueSection = if (vocalStyleCue.isNotBlank()) {
            " Match this speaker style: ${vocalStyleCue.trim()}."
        } else {
            ""
        }

        val prompt = "Speak the following personal voice message aloud in a genuine, human, $toneHint tone " +
            "at a $paceDescription—with natural breathing, realistic micro-pauses, and everyday warmth, " +
            "never sounding robotic or overly formal.$cueSection Say ONLY the message itself:\n\n$cleanText"

        return try {
            val response = withTimeout(45_000L) {
                ttsModel.generateContent(prompt)
            }
            val audioPart = response.inlineDataParts.firstOrNull { part ->
                part.inlineData.isNotEmpty() && part.mimeType.startsWith("audio", ignoreCase = true)
            } ?: response.inlineDataParts.firstOrNull { it.inlineData.isNotEmpty() }

            if (audioPart == null) {
                return Result.failure(IllegalStateException("Gemini neural TTS did not return audio data."))
            }

            Result.success(
                NeuralSpeechPayload(
                    audioBytes = audioPart.inlineData,
                    mimeType = audioPart.mimeType.ifBlank { "audio/L16;codec=pcm;rate=24000" },
                    voiceName = voiceName
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Neural speech generation timed out", e)
            Result.failure(IllegalStateException("Neural speech generation timed out."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini neural TTS unavailable, caller can fallback to on-device TTS", e)
            Result.failure(e)
        }
    }

    /**
     * Generates a personalized AI voice cadence & tone profile by passing the user's consent-gated
     * voice recordings (multimodal inline audio) and scripts to Gemini (`gemini-3.8-flash`).
     */
    suspend fun synthesizePersonalVoiceProfile(
        displayName: String,
        sampleCount: Int,
        totalDurationMs: Long,
        transcripts: List<String>,
        audioClips: List<InlineAudioClip> = emptyList()
    ): Result<PersonalAiVoiceProfile> {
        if (sampleCount <= 0) {
            return Result.failure(IllegalArgumentException("Record at least one voice sample first."))
        }

        val profileSchema = Schema.obj(
            properties = mapOf(
                "profileName" to Schema.string(description = "Short friendly profile name, e.g. 'Alex Personal Voice'."),
                "matchedPresetId" to Schema.enumeration(
                    values = DefaultNaturalVoices.map { it.id },
                    description = "Best matching Gemini neural preset ID among aria_warm(Aoede), orion_deep(Fenrir), nova_crisp(Puck), lyra_calm(Kore), zoe_bright(Zephyr), marcus_deep(Charon) based on vocal pitch and warmth."
                ),
                "recommendedSpeed" to Schema.double(description = "Recommended speaking speed between 0.85 and 1.15."),
                "toneStyle" to Schema.string(description = "Concise 2-4 word tone label, e.g. 'Warm & Relaxed'."),
                "vocalStyleCue" to Schema.string(description = "Detailed 1-2 sentence vocal delivery instruction describing pitch register, cadence, energy, and pause rhythm to reproduce the speaker's style."),
                "deliverySummary" to Schema.string(description = "1-2 sentence summary shown to the user describing how their entered voice was calibrated.")
            )
        )

        val profileModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = profileSchema
            },
            systemInstruction = content {
                text(
                    "You calibrate TalkSend personal AI voice profiles from user-consented voice recordings. " +
                        "When audio recordings are attached, listen closely to vocal pitch depth (deep vs mid vs bright), warmth, articulation, pauses, and speaking pace. " +
                        "Select the closest matching Gemini neural preset ID: " +
                        "aria_warm (Aoede, warm female/mid), zoe_bright (Zephyr, bright upbeat female/mid-high), lyra_calm (Kore, soft reassuring female), " +
                        "orion_deep (Fenrir, calm grounded male/baritone), nova_crisp (Puck, upbeat natural male/tenor), marcus_deep (Charon, deep steadfast bass-baritone). " +
                        "Write a rich vocalStyleCue so generated speech echoes their speaking style cleanly. " +
                        "Be honest and never claim exact biometric voice cloning."
                )
            }
        )

        val wordCount = transcripts.sumOf { it.trim().split(Regex("\\s+")).count { w -> w.isNotBlank() } }
        val durationSec = (totalDurationMs / 1000.0).coerceAtLeast(1.0)
        val wordsPerSec = wordCount / durationSec

        val promptSummary = buildString {
            appendLine("User: ${displayName.ifBlank { "TalkSend User" }}")
            appendLine("Consented samples recorded: $sampleCount")
            appendLine("Total spoken duration: ${String.format("%.1f", durationSec)} seconds")
            appendLine("Estimated cadence: ${String.format("%.2f", wordsPerSec)} words/sec ($wordCount words)")
            appendLine("Sample scripts:")
            transcripts.forEachIndexed { idx, s -> appendLine("${idx + 1}. $s") }
        }

        val requestContent = content {
            text(promptSummary)
            audioClips.take(2).forEach { clip ->
                if (clip.bytes.isNotEmpty()) {
                    text("Voice recording sample (${clip.label}):")
                    inlineData(clip.bytes, clip.mimeType.ifBlank { "audio/wav" })
                }
            }
        }

        return try {
            val response = withTimeout(60_000L) {
                profileModel.generateContent(requestContent)
            }
            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("Gemini returned an empty profile response."))
            val json = JSONObject(jsonText)
            val presetId = json.optString("matchedPresetId", "aria_warm")
            val preset = DefaultNaturalVoices.firstOrNull { it.id == presetId } ?: DefaultNaturalVoices.first()
            val speed = json.optDouble("recommendedSpeed", 1.0).coerceIn(0.85, 1.15)
            Result.success(
                PersonalAiVoiceProfile(
                    profileName = json.optString("profileName", "${displayName.ifBlank { "My" }} Voice Profile").take(60),
                    matchedPresetId = preset.id,
                    matchedVoiceName = preset.geminiVoiceName,
                    recommendedSpeed = speed,
                    toneStyle = json.optString("toneStyle", "Warm & Natural").take(40),
                    vocalStyleCue = json.optString("vocalStyleCue", "").take(260),
                    deliverySummary = json.optString("deliverySummary", "Calibrated from your recorded voice sample.").take(240),
                    sampleCount = sampleCount
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Profile generation timed out", e)
            Result.failure(IllegalStateException("Profile calibration timed out."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Profile calibration failed", e)
            Result.failure(e)
        }
    }

    // Uses gemini-3.8-live via Firebase AI Logic Live API for real-time voice conversations.
    suspend fun connectLiveVoiceSession(voiceName: String = "Aoede"): LiveSession {
        val liveModel = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
            modelName = "gemini-3.8-live",
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(voiceName))
            },
            systemInstruction = content {
                text(
                    "You are TalkSend, a natural, warm, and concise voice messaging assistant. " +
                        "Speak like a helpful human friend—never stiff or robotic. " +
                        "Help the user compose WhatsApp voice notes, ask who they want to message and what they want to say, " +
                        "repeat back the recipient and message clearly so they can confirm, and never assume an ambiguous contact."
                )
            }
        )
        return withTimeout(30_000L) {
            liveModel.connect()
        }
    }

    private companion object {
        const val TAG = "TalkSendAiService"
        const val NEURAL_TTS_MODEL = "gemini-3.1-flash-tts-preview"
    }
}
