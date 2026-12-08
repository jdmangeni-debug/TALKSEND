package com.example.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Locale

class VoiceDictationController(
    private val context: Context,
    private val requestPermission: () -> Unit,
    private val onTranscriptUpdate: (String, Boolean) -> Unit
) {
    var isListening by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var recognizer: SpeechRecognizer? = null

    fun toggleListening() {
        if (isListening) {
            stopListening()
        } else {
            startListeningWithPermissionCheck()
        }
    }

    fun startListeningWithPermissionCheck() {
        errorMessage = null
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            requestPermission()
            return
        }
        startRecognizerInternal()
    }

    internal fun startRecognizerInternal() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            errorMessage = "Speech recognition service is unavailable on this device."
            isListening = false
            return
        }
        try {
            recognizer?.destroy()
            val instance = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = instance
            instance.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    errorMessage = null
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    isListening = false
                    errorMessage = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio capture error while listening."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network unavailable for voice dictation."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch speech—tap mic and try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy; try again."
                        SpeechRecognizer.ERROR_CLIENT -> null
                        else -> "Voice input error ($error)."
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isNotEmpty()) {
                        onTranscriptUpdate(spoken, true)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        onTranscriptUpdate(partial, false)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            isListening = true
            instance.startListening(intent)
        } catch (e: Exception) {
            isListening = false
            errorMessage = e.localizedMessage ?: "Failed to start voice dictation."
        }
    }

    fun stopListening() {
        isListening = false
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    fun release() {
        isListening = false
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }
}

@Composable
fun rememberVoiceDictationController(
    onTranscript: (text: String, isFinal: Boolean) -> Unit
): VoiceDictationController {
    val context = LocalContext.current
    val latestCallback by rememberUpdatedState(onTranscript)
    var controllerRef by remember { mutableStateOf<VoiceDictationController?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            controllerRef?.startRecognizerInternal()
        }
    }

    val controller = remember(context) {
        VoiceDictationController(
            context = context,
            requestPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onTranscriptUpdate = { text, isFinal -> latestCallback(text, isFinal) }
        )
    }
    controllerRef = controller

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }
    return controller
}
