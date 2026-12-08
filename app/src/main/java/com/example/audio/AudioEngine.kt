package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.ai.InlineAudioClip
import com.example.ai.NeuralSpeechPayload
import com.example.data.model.DefaultNaturalVoices
import com.example.data.model.NaturalVoicePreset
import com.example.data.model.PersonalAiVoiceProfile
import com.example.data.model.WhatsAppTargetApp
import com.example.whatsapp.OggOpusMuxer
import com.example.whatsapp.OggOpusVerifier
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class PlaybackState(
    val activeFileName: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L
)

data class SynthesizedAudioResult(
    val fileName: String,
    val file: File,
    val durationMs: Long,
    val waveformPeaks: List<Double>,
    val mimeType: String,
    val isNeuralVoice: Boolean = false
)

class AudioEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val voiceAudioDir: File by lazy {
        File(appContext.filesDir, "voice_audio").apply { mkdirs() }
    }
    private val pocAudioDir: File by lazy {
        File(appContext.cacheDir, "poc_audio").apply { mkdirs() }
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _recordingAmplitude = MutableStateFlow(0f)
    val recordingAmplitude: StateFlow<Float> = _recordingAmplitude.asStateFlow()

    private var audioRecord: AudioRecord? = null
    @Volatile
    private var isRecordingActive = false
    private var recordingThread: Thread? = null
    private var recordingFile: File? = null
    private var recordingStartMs: Long = 0L
    private val recordedPeaks = mutableListOf<Double>()

    fun getVoiceAudioFile(fileName: String): File = File(voiceAudioDir, fileName)
    fun getPocAudioFile(fileName: String): File = File(pocAudioDir, fileName)

    suspend fun ensureTtsInitialized(): Boolean = suspendCancellableCoroutine { cont ->
        if (ttsReady && tts != null) {
            cont.resume(true)
            return@suspendCancellableCoroutine
        }
        val engine = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                ttsReady = true
                if (cont.isActive) cont.resume(true)
            } else {
                Log.e(TAG, "TextToSpeech init failed with status=$status")
                ttsReady = false
                if (cont.isActive) cont.resume(false)
            }
        }
        tts = engine
        cont.invokeOnCancellation {
            // Keep TTS alive across cancellations; released on AudioEngine.release()
        }
    }

    suspend fun synthesizeNaturalSpeech(
        text: String,
        preset: NaturalVoicePreset,
        speakingSpeed: Float,
        fileNamePrefix: String = "tts",
        pitchMultiplier: Float = 1.0f
    ): Result<SynthesizedAudioResult> = withContext(Dispatchers.IO) {
        val ready = withContext(Dispatchers.Main) { ensureTtsInitialized() }
        val engine = tts
        if (!ready || engine == null) {
            return@withContext Result.failure(
                IllegalStateException("Android Text-to-Speech engine is unavailable on this device.")
            )
        }

        val fileName = "${fileNamePrefix}_${UUID.randomUUID()}.wav"
        val outFile = File(voiceAudioDir, fileName)
        val utteranceId = "utt_${UUID.randomUUID()}"

        val synthResult = suspendCancellableCoroutine<Boolean> { cont ->
            engine.setPitch((preset.pitch * pitchMultiplier).coerceIn(0.65f, 1.45f))
            engine.setSpeechRate((preset.defaultRate * speakingSpeed).coerceIn(0.5f, 2.0f))

            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(true)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && cont.isActive) cont.resume(false)
                }
            })

            val params = Bundle()
            val status = engine.synthesizeToFile(text, params, outFile, utteranceId)
            if (status != TextToSpeech.SUCCESS && cont.isActive) {
                cont.resume(false)
            }
        }

        if (!synthResult || !outFile.exists() || outFile.length() <= 44L) {
            return@withContext Result.failure(
                IllegalStateException("Speech synthesis failed to produce an audio file.")
            )
        }

        val durationMs = readAudioDurationMs(outFile)
        val peaks = extractWavWaveform(outFile, targetBars = 48)
        Result.success(
            SynthesizedAudioResult(
                fileName = fileName,
                file = outFile,
                durationMs = durationMs,
                waveformPeaks = peaks,
                mimeType = "audio/wav",
                isNeuralVoice = false
            )
        )
    }

    suspend fun saveNeuralSpeechToWav(
        payload: NeuralSpeechPayload,
        fileNamePrefix: String = "neural"
    ): Result<SynthesizedAudioResult> = withContext(Dispatchers.IO) {
        val bytes = payload.audioBytes
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty neural audio payload."))
        }

        val mime = payload.mimeType.lowercase(Locale.US)
        val isWavHeaderPresent = bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()

        val ext = when {
            isWavHeaderPresent || mime.contains("pcm") || mime.contains("l16") || mime.contains("wav") -> "wav"
            mime.contains("ogg") || mime.contains("opus") -> "ogg"
            mime.contains("mp4") || mime.contains("aac") || mime.contains("m4a") -> "m4a"
            else -> "wav"
        }

        val fileName = "${fileNamePrefix}_${UUID.randomUUID()}.$ext"
        val outFile = File(voiceAudioDir, fileName)

        if (ext == "wav" && !isWavHeaderPresent) {
            val rateMatch = Regex("rate=(\\d+)").find(mime)
            val sampleRate = rateMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8000, 48000)
                ?: 24000
            FileOutputStream(outFile).use { fos ->
                fos.write(ByteArray(44))
                fos.write(bytes)
            }
            writeWavHeader(outFile, bytes.size.toLong(), sampleRate, 1, 16)
        } else {
            outFile.writeBytes(bytes)
        }

        val durationMs = readAudioDurationMs(outFile).let { measured ->
            if (measured > 0L) measured else if (ext == "wav") ((bytes.size.toLong() * 1000L) / (24000L * 2L)) else 1000L
        }
        val peaks = extractAudioWaveform(outFile, targetBars = 48)
        Result.success(
            SynthesizedAudioResult(
                fileName = fileName,
                file = outFile,
                durationMs = durationMs,
                waveformPeaks = peaks,
                mimeType = if (ext == "wav") "audio/wav" else payload.mimeType,
                isNeuralVoice = true
            )
        )
    }

    @SuppressLint("MissingPermission")
    fun startPersonalRecording(filePrefix: String = "personal"): Result<File> {
        if (isRecordingActive) {
            return Result.failure(IllegalStateException("Recording is already in progress."))
        }
        val sampleRate = 16000
        val bufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return Result.failure(IllegalStateException("Microphone hardware failed to initialize."))
        }

        val outFile = File(voiceAudioDir, "${filePrefix}_${UUID.randomUUID()}.wav")
        recordingFile = outFile
        recordedPeaks.clear()
        isRecordingActive = true
        recordingStartMs = System.currentTimeMillis()
        audioRecord = recorder

        recorder.startRecording()
        recordingThread = Thread {
            writeWavStream(recorder, outFile, sampleRate, bufferSize)
        }.apply { start() }

        return Result.success(outFile)
    }

    fun stopPersonalRecording(): SynthesizedAudioResult? {
        if (!isRecordingActive) return null
        isRecordingActive = false
        try {
            audioRecord?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping AudioRecord", e)
        }
        try {
            recordingThread?.join(1500L)
        } catch (_: InterruptedException) {
        }
        audioRecord?.release()
        audioRecord = null
        recordingThread = null
        _recordingAmplitude.value = 0f

        val file = recordingFile ?: return null
        if (!file.exists() || file.length() <= 44L) return null

        val durationMs = (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(
            readAudioDurationMs(file)
        )
        val peaks = extractWavWaveform(file, targetBars = 48)
        return SynthesizedAudioResult(
            fileName = file.name,
            file = file,
            durationMs = durationMs,
            waveformPeaks = peaks,
            mimeType = "audio/wav"
        )
    }

    suspend fun importExternalVoiceSample(
        uri: Uri,
        filePrefix: String = "added_voice"
    ): Result<SynthesizedAudioResult> = withContext(Dispatchers.IO) {
        try {
            val resolver = appContext.contentResolver
            val rawMime = resolver.getType(uri).orEmpty().lowercase(Locale.US)
            val ext = when {
                rawMime.contains("wav") -> "wav"
                rawMime.contains("ogg") -> "ogg"
                rawMime.contains("opus") -> "opus"
                rawMime.contains("mp4") || rawMime.contains("m4a") || rawMime.contains("aac") -> "m4a"
                rawMime.contains("mpeg") || rawMime.contains("mp3") -> "mp3"
                else -> {
                    val last = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase(Locale.US)
                    if (last in setOf("wav", "ogg", "opus", "m4a", "mp3", "aac")) last else "m4a"
                }
            }
            val fileName = "${filePrefix}_${UUID.randomUUID()}.$ext"
            val outFile = File(voiceAudioDir, fileName)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(
                IllegalStateException("Could not open selected audio file.")
            )

            if (!outFile.exists() || outFile.length() <= 16L) {
                outFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Selected audio file is empty.")
                )
            }

            val durationMs = readAudioDurationWithRetriever(outFile)
                .takeIf { it > 0L }
                ?: readAudioDurationMs(outFile).coerceAtLeast(1000L)
            val peaks = extractAudioWaveform(outFile, targetBars = 48)
            val mimeType = when (ext) {
                "wav" -> "audio/wav"
                "ogg", "opus" -> "audio/ogg"
                "mp3" -> "audio/mpeg"
                else -> "audio/mp4"
            }
            Result.success(
                SynthesizedAudioResult(
                    fileName = fileName,
                    file = outFile,
                    durationMs = durationMs,
                    waveformPeaks = peaks,
                    mimeType = mimeType
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import external voice sample", e)
            Result.failure(e)
        }
    }

    suspend fun copyAudioToPocCache(
        sourceFile: File,
        useWhatsAppPttNaming: Boolean = true
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Source audio file missing."))
        }
        val ext = sourceFile.extension.lowercase(Locale.US).ifBlank { "m4a" }
        val targetName = if (useWhatsAppPttNaming && (ext == "ogg" || ext == "opus")) {
            buildWhatsAppPttFileName(ext)
        } else {
            "talksend_voice_${System.currentTimeMillis()}.$ext"
        }
        val dst = File(pocAudioDir, targetName)
        sourceFile.copyTo(dst, overwrite = true)
        Result.success(dst)
    }

    private fun readAudioDurationWithRetriever(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeWavStream(
        recorder: AudioRecord,
        outFile: File,
        sampleRate: Int,
        bufferSize: Int
    ) {
        val pcmBuffer = ShortArray(bufferSize / 2)
        val byteStream = FileOutputStream(outFile)
        // Reserve 44 bytes for RIFF WAV header
        byteStream.write(ByteArray(44))

        var totalPcmBytes = 0L
        try {
            while (isRecordingActive) {
                val readCount = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                if (readCount > 0) {
                    var sumSquares = 0.0
                    val bytes = ByteArray(readCount * 2)
                    for (i in 0 until readCount) {
                        val s = pcmBuffer[i]
                        sumSquares += s.toDouble() * s.toDouble()
                        bytes[i * 2] = (s.toInt() and 0xFF).toByte()
                        bytes[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
                    }
                    byteStream.write(bytes)
                    totalPcmBytes += bytes.size

                    val rms = sqrt(sumSquares / readCount) / 32768.0
                    val normalized = (rms * 3.5).coerceIn(0.05, 1.0).toFloat()
                    _recordingAmplitude.value = normalized
                    if (recordedPeaks.size < 256) {
                        recordedPeaks.add(normalized.toDouble())
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error recording WAV stream", e)
        } finally {
            byteStream.flush()
            byteStream.close()
            writeWavHeader(outFile, totalPcmBytes, sampleRate, 1, 16)
        }
    }

    private fun writeWavHeader(
        file: File,
        totalAudioLen: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8L
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1.toShort()) // PCM format
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate.toInt())
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(totalAudioLen.toInt())

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header.array())
        }
    }

    suspend fun extractAudioWaveform(file: File, targetBars: Int = 48): List<Double> =
        withContext(Dispatchers.IO) {
            if (!file.exists() || file.length() <= 16L) return@withContext List(targetBars) { 0.16 }
            val ext = file.extension.lowercase(Locale.US)
            if (ext == "wav") {
                return@withContext extractWavWaveform(file, targetBars)
            }
            val decoded = decodeAudioFileToWav(file)
            if (decoded.isSuccess) {
                val wav = decoded.getOrThrow()
                try {
                    return@withContext extractWavWaveform(wav, targetBars)
                } finally {
                    wav.delete()
                }
            }
            // Fallback modulated envelope only when codec decoder unavailable (e.g., stripped unit test fixture)
            List(targetBars) { idx ->
                val phase = (idx % 9) / 9.0
                (0.22 + 0.58 * abs(sin(PI * phase))).coerceIn(0.14, 0.88)
            }
        }

    fun extractWavWaveform(file: File, targetBars: Int = 48): List<Double> {
        return try {
            if (!file.exists() || file.length() <= 44L) return List(targetBars) { 0.18 }
            val bytes = file.readBytes()
            val dataOffset = findWavDataOffset(bytes)
            val pcmByteCount = bytes.size - dataOffset
            if (pcmByteCount < 2) return List(targetBars) { 0.18 }
            val totalSamples = pcmByteCount / 2
            val step = (totalSamples / targetBars).coerceAtLeast(1)
            val rawLevels = DoubleArray(targetBars)
            var maxBarLevel = 0.0

            for (bar in 0 until targetBars) {
                val startSample = bar * step
                val endSample = ((bar + 1) * step).coerceAtMost(totalSamples)
                var maxAmp = 0.0
                var sumSquares = 0.0
                var count = 0
                val sampleStride = ((endSample - startSample) / 64).coerceAtLeast(1)
                var idx = startSample
                while (idx < endSample) {
                    val byteIdx = dataOffset + idx * 2
                    if (byteIdx + 1 < bytes.size) {
                        val low = bytes[byteIdx].toInt() and 0xFF
                        val high = bytes[byteIdx + 1].toByte().toInt()
                        val sample = ((high shl 8) or low).toDouble()
                        val absSample = abs(sample)
                        if (absSample > maxAmp) maxAmp = absSample
                        sumSquares += sample * sample
                        count++
                    }
                    idx += sampleStride
                }
                val rms = if (count > 0) sqrt(sumSquares / count) else 0.0
                val blended = 0.65 * rms + 0.35 * maxAmp
                rawLevels[bar] = blended
                if (blended > maxBarLevel) maxBarLevel = blended
            }

            if (maxBarLevel <= 120.0) {
                return List(targetBars) { 0.12 }
            }

            rawLevels.map { level ->
                val rel = (level / maxBarLevel).coerceIn(0.0, 1.0)
                (0.14 + 0.86 * rel.pow(0.72)).coerceIn(0.12, 1.0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Waveform extraction fallback", e)
            List(targetBars) { 0.22 }
        }
    }

    fun readAudioDurationMs(file: File): Long {
        val player = MediaPlayer()
        return try {
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.duration.toLong().coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        } finally {
            player.release()
        }
    }

    suspend fun togglePlayback(
        file: File,
        scopeJob: Job? = null,
        onProgressTick: suspend () -> Unit = {}
    ) {
        val current = _playbackState.value
        if (current.activeFileName == file.name && current.isPlaying) {
            mediaPlayer?.pause()
            _playbackState.value = current.copy(isPlaying = false)
            return
        }
        if (current.activeFileName == file.name && !current.isPlaying && mediaPlayer != null) {
            mediaPlayer?.start()
            _playbackState.value = current.copy(isPlaying = true)
            return
        }
        stopPlayback()

        if (!file.exists()) return
        val player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setDataSource(file.absolutePath)
            prepare()
        }
        mediaPlayer = player
        val duration = player.duration.toLong().coerceAtLeast(1L)
        player.setOnCompletionListener {
            _playbackState.value = PlaybackState(
                activeFileName = file.name,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = duration
            )
        }
        player.start()
        _playbackState.value = PlaybackState(
            activeFileName = file.name,
            isPlaying = true,
            currentPositionMs = 0L,
            durationMs = duration
        )
    }

    fun pollPlaybackProgress() {
        val player = mediaPlayer ?: return
        val current = _playbackState.value
        if (current.isPlaying) {
            try {
                if (player.isPlaying) {
                    _playbackState.value = current.copy(
                        currentPositionMs = player.currentPosition.toLong(),
                        durationMs = player.duration.toLong().coerceAtLeast(1L)
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    fun seekTo(positionMs: Long) {
        try {
            mediaPlayer?.seekTo(positionMs.toInt())
            _playbackState.value = _playbackState.value.copy(currentPositionMs = positionMs)
        } catch (_: Exception) {
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _playbackState.value = PlaybackState()
    }

    /**
     * Generates a clean, deterministic 16kHz 16-bit mono PCM WAV file with three speech-like
     * cadence syllables so the WhatsApp OGG/Opus PoC testing utility can encode and verify
     * files even without device TTS voice packs or network access.
     */
    suspend fun generatePocTestToneWav(
        durationMs: Int = 1800,
        sampleRate: Int = 16000
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val safeDurationMs = durationMs.coerceIn(400, 10_000)
            val safeRate = sampleRate.coerceIn(8000, 48000)
            val totalSamples = (safeRate.toLong() * safeDurationMs / 1000L).toInt()
            val pcmSize = totalSamples * 2L
            val outFile = File(pocAudioDir, "poc_signal_${System.currentTimeMillis()}.wav")

            FileOutputStream(outFile).use { fos ->
                fos.write(ByteArray(44))
                val buf = ByteBuffer.allocate(totalSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / safeRate
                    // Three soft acoustic syllables separated by short pauses
                    val phase = (t * 1.8) % 1.0
                    val syllableGate = if (phase < 0.72) {
                        val env = sin(PI * (phase / 0.72))
                        env * env
                    } else {
                        0.0
                    }
                    val carrier = 0.65 * sin(2.0 * PI * 220.0 * t) + 0.35 * sin(2.0 * PI * 440.0 * t)
                    val sample = (carrier * syllableGate * 13500.0).toInt().coerceIn(-32767, 32767).toShort()
                    buf.putShort(sample)
                }
                fos.write(buf.array())
            }
            writeWavHeader(outFile, pcmSize, safeRate, 1, 16)
            Result.success(outFile)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate deterministic PoC test WAV", e)
            Result.failure(e)
        }
    }

    fun buildWhatsAppPttFileName(extension: String = "ogg"): String {
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val suffix = ((System.currentTimeMillis() / 10L) % 9000L + 1000L).toInt()
        val cleanExt = extension.trim().lowercase(Locale.US).ifBlank { "ogg" }
        return "PTT-$dateStamp-WA$suffix.$cleanExt"
    }

    /**
     * Returns true when a device MediaCodec encoder for audio/opus is available.
     */
    fun isOpusEncoderAvailable(): Boolean {
        return try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) }
            }
        } catch (_: Exception) {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        }
    }

    private fun createPreferredOpusEncoder(): MediaCodec {
        val preferredNames = listOf("c2.android.opus.encoder", "OMX.google.opus.encoder")
        val codecs = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true) }
            }
        } catch (_: Exception) {
            emptyList()
        }
        val preferred = preferredNames.firstNotNullOfOrNull { name ->
            codecs.firstOrNull { it.name.equals(name, ignoreCase = true) }
        }
        return if (preferred != null) {
            MediaCodec.createByCodecName(preferred.name)
        } else {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        }
    }

    /**
     * Packages an audio payload for WhatsApp / WhatsApp Business dispatch & PoC testing.
     * - OGG/Opus encodes 20ms-aligned mono PCM frames via MediaCodec (audio/opus) and writes an
     *   RFC 3533 + RFC 7845 compliant container via [OggOpusMuxer] with verified CRC-32 and
     *   exact 48 kHz granule positions.
     * - M4A/AAC encodes hardware/software AAC into MPEG-4 via MediaMuxer.
     */
    suspend fun transcodeWavForPoc(
        sourceWav: File,
        useOggOpus: Boolean,
        fileExtension: String = if (useOggOpus) "ogg" else "m4a",
        useWhatsAppPttNaming: Boolean = true
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!sourceWav.exists() || sourceWav.length() <= 44L) {
            return@withContext Result.failure(IllegalArgumentException("Source WAV audio is missing."))
        }
        if (useOggOpus && !isOpusEncoderAvailable()) {
            return@withContext Result.failure(
                UnsupportedOperationException("Opus MediaCodec encoder is unavailable on this device (API ${Build.VERSION.SDK_INT}).")
            )
        }

        val (sampleRate, channels, pcmBytes) = readWavPcmData(sourceWav)
            ?: return@withContext Result.failure(IllegalStateException("Could not decode WAV header."))

        val ext = fileExtension.trim().lowercase(Locale.US).ifBlank {
            if (useOggOpus) "ogg" else "m4a"
        }
        val fileName = if (useOggOpus && useWhatsAppPttNaming) {
            buildWhatsAppPttFileName(ext)
        } else {
            "talksend_poc_${System.currentTimeMillis()}.$ext"
        }
        val outFile = File(pocAudioDir, fileName)

        if (useOggOpus) {
            return@withContext encodePcmToVerifiedOggOpus(
                outFile = outFile,
                pcmBytes = pcmBytes,
                sourceSampleRate = sampleRate,
                channels = channels
            )
        }

        val targetSampleRate = sampleRate.coerceIn(16000, 44100)
        val resampledPcm = if (sampleRate != targetSampleRate) {
            resampleMonoPcm16(pcmBytes, sampleRate, targetSampleRate, channels)
        } else {
            if (channels > 1) downmixToMono(pcmBytes, channels) else pcmBytes
        }

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, targetSampleRate, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 64000)
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        return@withContext try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxerStarted = encodePcmWithMuxer(codec, muxer, resampledPcm, targetSampleRate)
            if (!muxerStarted) {
                throw IllegalStateException("MediaMuxer did not start before EOS.")
            }
            muxer.stop()
            muxerStarted = false
            Result.success(outFile)
        } catch (e: Exception) {
            Log.e(TAG, "M4A audio packaging failed", e)
            outFile.delete()
            Result.failure(e)
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            if (muxerStarted) {
                try {
                    muxer?.stop()
                } catch (_: Exception) {
                }
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun encodePcmToVerifiedOggOpus(
        outFile: File,
        pcmBytes: ByteArray,
        sourceSampleRate: Int,
        channels: Int
    ): Result<File> {
        val candidateConfigs = listOf(16000 to 24000, 48000 to 32000)
        var lastError: Throwable? = null

        for ((targetRate, bitRate) in candidateConfigs) {
            val rawResampled = if (sourceSampleRate != targetRate) {
                resampleMonoPcm16(pcmBytes, sourceSampleRate, targetRate, channels)
            } else {
                if (channels > 1) downmixToMono(pcmBytes, channels) else pcmBytes
            }
            if (rawResampled.size < 2) {
                return Result.failure(IllegalArgumentException("PCM audio payload is empty."))
            }
            val resampled = normalizeQuietPcm16(rawResampled)

            // Pad to exact 20ms frame boundary + 2 flush frames so encoder pre-skip/tail drains cleanly
            val frameBytes = (targetRate * 2 * 20) / 1000
            val evenLength = resampled.size and 1.inv()
            val remainder = evenLength % frameBytes
            val padToFrame = if (remainder == 0) 0 else (frameBytes - remainder)
            val paddedPcm = ByteArray(evenLength + padToFrame + frameBytes * 2)
            System.arraycopy(resampled, 0, paddedPcm, 0, evenLength)

            var codec: MediaCodec? = null
            try {
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, targetRate, 1).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, frameBytes * 8)
                }
                codec = createPreferredOpusEncoder()
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()

                val encoded = drainOpusPackets(codec, paddedPcm, targetRate, frameBytes)
                if (encoded.packets.isEmpty()) {
                    throw IllegalStateException("Opus encoder produced zero audio packets at ${targetRate}Hz.")
                }

                OggOpusMuxer.writeOggOpusFile(
                    outputFile = outFile,
                    audioPackets = encoded.packets,
                    inputSampleRateHz = targetRate,
                    channels = 1,
                    preSkip48k = encoded.preSkip48k,
                    vendor = "TalkSend"
                )

                val report = OggOpusVerifier.verifyFile(outFile, "audio/ogg; codecs=opus")
                if (!report.meetsWhatsAppVoiceNoteSpec) {
                    throw IllegalStateException("Generated OGG/Opus failed structural verification: ${report.summary}")
                }
                val retrieverDuration = readAudioDurationWithRetriever(outFile)
                if (outFile.length() <= 64L || (retrieverDuration <= 0L && report.estimatedDurationMs <= 0L)) {
                    throw IllegalStateException("Generated OGG/Opus file has invalid playable duration.")
                }

                return Result.success(outFile)
            } catch (e: Exception) {
                Log.w(TAG, "OGG/Opus encode attempt failed at ${targetRate}Hz", e)
                lastError = e
                outFile.delete()
            } finally {
                try {
                    codec?.stop()
                } catch (_: Exception) {
                }
                try {
                    codec?.release()
                } catch (_: Exception) {
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to encode OGG/Opus voice note.")
        )
    }

    private data class EncodedOpusOutput(
        val packets: List<ByteArray>,
        val preSkip48k: Int
    )

    private fun drainOpusPackets(
        codec: MediaCodec,
        pcm: ByteArray,
        sampleRate: Int,
        frameBytes: Int
    ): EncodedOpusOutput {
        val bufferInfo = MediaCodec.BufferInfo()
        val packets = mutableListOf<ByteArray>()
        var csd0: ByteArray? = null
        var codecDelayNs = 0L
        var offset = 0
        var inputDone = false
        var outputDone = false
        var totalSamplesFed = 0L
        var stallCycles = 0

        while (!outputDone && stallCycles < 600) {
            var madeProgress = false

            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(10_000L)
                if (inputIndex >= 0) {
                    madeProgress = true
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                    inputBuffer?.clear()
                    if (offset >= pcm.size) {
                        val eosPtsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                        codec.queueInputBuffer(
                            inputIndex,
                            0,
                            0,
                            eosPtsUs,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        inputDone = true
                    } else {
                        val capacity = inputBuffer?.remaining() ?: frameBytes
                        val alignedCap = ((capacity / frameBytes).coerceAtLeast(1) * frameBytes)
                            .coerceAtMost(capacity)
                        val chunkSize = minOf(alignedCap, pcm.size - offset)
                        inputBuffer?.put(pcm, offset, chunkSize)
                        val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                        codec.queueInputBuffer(inputIndex, 0, chunkSize, ptsUs, 0)
                        offset += chunkSize
                        totalSamplesFed += chunkSize / 2L
                    }
                }
            }

            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    madeProgress = true
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey("csd-0")) {
                        val buf = outFmt.getByteBuffer("csd-0")
                        if (buf != null) {
                            val dup = buf.duplicate()
                            csd0 = ByteArray(dup.remaining()).also { dup.get(it) }
                        }
                    }
                    if (outFmt.containsKey("csd-1")) {
                        val buf = outFmt.getByteBuffer("csd-1")
                        if (buf != null && buf.remaining() >= 8) {
                            codecDelayNs = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN).long
                        }
                    }
                }
                outIndex >= 0 -> {
                    madeProgress = true
                    val outBuffer = codec.getOutputBuffer(outIndex)
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (outBuffer != null && bufferInfo.size > 0) {
                        val data = ByteArray(bufferInfo.size)
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        outBuffer.get(data)
                        if (isConfig) {
                            if (csd0 == null) csd0 = data
                        } else if (OggOpusMuxer.parseOpusPacketSamples48k(data) > 0) {
                            packets += data
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            stallCycles = if (madeProgress) 0 else stallCycles + 1
        }

        val preSkip48k = OggOpusMuxer.extractPreSkipFromCsd(csd0, codecDelayNs)
        return EncodedOpusOutput(packets = packets, preSkip48k = preSkip48k)
    }

    /**
     * Decodes any Android-supported audio file (.m4a, .mp3, .aac, .ogg, .3gp, etc.) to a
     * mono/original-rate 16-bit PCM WAV file so imported or non-Opus voice clips can be cleanly
     * packaged into WhatsApp-compatible OGG/Opus voice bubbles.
     */
    suspend fun decodeAudioFileToWav(sourceFile: File): Result<File> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Source audio file is missing."))
        }
        val outWav = File(pocAudioDir, "decoded_src_${System.currentTimeMillis()}.wav")
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return@withContext try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrack = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrack < 0 || trackFormat == null) {
                throw IllegalStateException("No audio track found in ${sourceFile.name}.")
            }
            extractor.selectTrack(audioTrack)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Missing audio MIME type.")
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var stallCycles = 0

            while (!outputDone && stallCycles < 600) {
                var madeProgress = false
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        madeProgress = true
                        val inBuf = decoder.getInputBuffer(inIdx)
                        val readBytes = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (readBytes < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            decoder.queueInputBuffer(inIdx, 0, readBytes, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        madeProgress = true
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        madeProgress = true
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
                stallCycles = if (madeProgress) 0 else stallCycles + 1
            }

            val rawPcm = pcmOut.toByteArray()
            if (rawPcm.size < 2) {
                throw IllegalStateException("Decoded PCM output was empty for ${sourceFile.name}.")
            }
            val monoPcm = if (channels > 1) downmixToMono(rawPcm, channels) else rawPcm
            FileOutputStream(outWav).use { fos ->
                fos.write(ByteArray(44))
                fos.write(monoPcm)
            }
            writeWavHeader(outWav, monoPcm.size.toLong(), sampleRate.coerceIn(8000, 48000), 1, 16)
            Result.success(outWav)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode ${sourceFile.name} to WAV", e)
            outWav.delete()
            Result.failure(e)
        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {
            }
            try {
                decoder?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun encodePcmWithMuxer(
        codec: MediaCodec,
        muxer: MediaMuxer,
        pcm: ByteArray,
        sampleRate: Int
    ): Boolean {
        val bufferInfo = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false
        var offset = 0
        var inputDone = false
        var outputDone = false
        var totalSamplesFed = 0L
        var stallCycles = 0

        while (!outputDone && stallCycles < 600) {
            var madeProgress = false
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(10_000L)
                if (inputIndex >= 0) {
                    madeProgress = true
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                    inputBuffer?.clear()
                    val evenPcmSize = pcm.size and 1.inv()
                    if (offset >= evenPcmSize) {
                        codec.queueInputBuffer(
                            inputIndex,
                            0,
                            0,
                            (totalSamplesFed * 1_000_000L) / sampleRate,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        inputDone = true
                    } else {
                        val capacity = (inputBuffer?.remaining() ?: 4096) and 1.inv()
                        val chunkSize = minOf(capacity.coerceAtLeast(2), evenPcmSize - offset)
                        inputBuffer?.put(pcm, offset, chunkSize)
                        val ptsUs = (totalSamplesFed * 1_000_000L) / sampleRate
                        codec.queueInputBuffer(inputIndex, 0, chunkSize, ptsUs, 0)
                        offset += chunkSize
                        totalSamplesFed += chunkSize / 2L
                    }
                }
            }

            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    madeProgress = true
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    madeProgress = true
                    val outBuffer = codec.getOutputBuffer(outIndex)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        bufferInfo.size > 0 &&
                        muxerStarted &&
                        outBuffer != null
                    ) {
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuffer, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
            stallCycles = if (madeProgress) 0 else stallCycles + 1
        }
        return muxerStarted
    }

    private fun findWavDataOffset(bytes: ByteArray): Int {
        if (bytes.size < 44) return 44
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") {
                return (pos + 8).coerceAtMost(bytes.size)
            }
            if (size < 0) break
            pos += 8 + size + (size and 1)
        }
        return 44.coerceAtMost(bytes.size)
    }

    private fun readWavPcmData(wavFile: File): Triple<Int, Int, ByteArray>? {
        FileInputStream(wavFile).use { fis ->
            val allBytes = fis.readBytes()
            if (allBytes.size < 44) return null
            val header = ByteBuffer.wrap(allBytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            val channels = header.getShort(22).toInt().coerceAtLeast(1)
            val sampleRate = header.getInt(24).coerceAtLeast(8000)
            val dataOffset = findWavDataOffset(allBytes)
            val pcm = allBytes.copyOfRange(dataOffset, allBytes.size)
            return Triple(sampleRate, channels, pcm)
        }
    }

    private fun downmixToMono(pcm: ByteArray, channels: Int): ByteArray {
        val frameBytes = channels * 2
        val frameCount = pcm.size / frameBytes
        val out = ByteArray(frameCount * 2)
        val inBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += inBuf.short
            }
            outBuf.putShort((sum / channels).toShort())
        }
        return out
    }

    private fun resampleMonoPcm16(
        pcm: ByteArray,
        srcRate: Int,
        dstRate: Int,
        channels: Int
    ): ByteArray {
        val mono = if (channels > 1) downmixToMono(pcm, channels) else pcm
        val srcSamples = mono.size / 2
        if (srcSamples == 0) return mono
        val dstSamples = ((srcSamples.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        val inBuf = ByteBuffer.wrap(mono).order(ByteOrder.LITTLE_ENDIAN)
        val srcShorts = ShortArray(srcSamples) { inBuf.short }
        val outBytes = ByteArrayOutputStream(dstSamples * 2)
        val sampleBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until dstSamples) {
            val srcPos = (i.toDouble() * srcRate) / dstRate
            val idx0 = srcPos.toInt().coerceIn(0, srcSamples - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcSamples - 1)
            val frac = srcPos - idx0
            val interpolated = (srcShorts[idx0] * (1.0 - frac) + srcShorts[idx1] * frac).toInt().toShort()
            sampleBuf.clear()
            sampleBuf.putShort(interpolated)
            outBytes.write(sampleBuf.array())
        }
        return outBytes.toByteArray()
    }

    private fun normalizeQuietPcm16(pcm: ByteArray): ByteArray {
        val sampleCount = pcm.size / 2
        if (sampleCount == 0) return pcm
        val inBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0
        for (i in 0 until sampleCount) {
            val s = abs(inBuf.short.toInt())
            if (s > peak) peak = s
        }
        if (peak < 200 || peak >= 18000) return pcm
        val gain = (22000.0 / peak.toDouble()).coerceAtMost(5.0)
        val out = ByteArray(sampleCount * 2)
        val readBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val writeBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val scaled = (readBuf.short * gain).toInt().coerceIn(-32767, 32767).toShort()
            writeBuf.putShort(scaled)
        }
        return out
    }

    /**
     * Analyzes an entered/recorded or imported voice sample locally (fundamental pitch F0 & speech cadence)
     * so any entered voice immediately yields a calibrated PersonalAiVoiceProfile capable of speaking any typed text.
     */
    suspend fun analyzeVoiceSampleToProfile(
        file: File,
        sampleLabel: String,
        displayName: String,
        sampleCount: Int
    ): PersonalAiVoiceProfile = withContext(Dispatchers.IO) {
        val ext = file.extension.lowercase(Locale.US)
        var tempWav: File? = null
        val wavFile = if (ext == "wav") {
            file
        } else {
            val decoded = decodeAudioFileToWav(file)
            if (decoded.isSuccess) {
                tempWav = decoded.getOrThrow()
                tempWav
            } else {
                null
            }
        }
        try {
            if (wavFile != null && wavFile.exists() && wavFile.length() > 44L) {
                analyzeWavCharacteristics(
                    wavFile = wavFile,
                    sampleLabel = sampleLabel,
                    displayName = displayName,
                    sampleCount = sampleCount
                )
            } else {
                buildFallbackLocalVoiceProfile(sampleLabel, displayName, sampleCount, estimatedPitchHz = 165.0)
            }
        } finally {
            tempWav?.delete()
        }
    }

    fun analyzeWavCharacteristics(
        wavFile: File,
        sampleLabel: String,
        displayName: String,
        sampleCount: Int
    ): PersonalAiVoiceProfile {
        val pcmTriple = readWavPcmData(wavFile)
            ?: return buildFallbackLocalVoiceProfile(sampleLabel, displayName, sampleCount, 165.0)
        val (srcRate, channels, rawPcm) = pcmTriple
        val mono16k = if (srcRate != 16000) {
            resampleMonoPcm16(rawPcm, srcRate, 16000, channels)
        } else if (channels > 1) {
            downmixToMono(rawPcm, channels)
        } else {
            rawPcm
        }
        val pitchHz = estimateFundamentalPitchHz(mono16k, 16000) ?: 165.0
        return buildFallbackLocalVoiceProfile(sampleLabel, displayName, sampleCount, pitchHz)
    }

    private fun estimateFundamentalPitchHz(monoPcm16: ByteArray, sampleRate: Int): Double? {
        val totalSamples = monoPcm16.size / 2
        if (totalSamples < sampleRate / 4) return null
        val buf = ByteBuffer.wrap(monoPcm16).order(ByteOrder.LITTLE_ENDIAN)
        val samples = DoubleArray(totalSamples) { buf.short.toDouble() / 32768.0 }

        val frameLen = (sampleRate * 40) / 1000 // 40ms frames
        val hop = frameLen / 2
        val minLag = (sampleRate / 300).coerceAtLeast(16)
        val maxLag = (sampleRate / 75).coerceAtMost(frameLen - 1)
        val detectedPitches = mutableListOf<Double>()

        var start = 0
        while (start + frameLen <= totalSamples && detectedPitches.size < 40) {
            var energy = 0.0
            for (i in 0 until frameLen) {
                val s = samples[start + i]
                energy += s * s
            }
            val rms = sqrt(energy / frameLen)
            if (rms > 0.025) {
                val corrs = DoubleArray(maxLag + 1)
                var bestLag = -1
                var bestCorr = 0.0
                for (lag in minLag..maxLag) {
                    var num = 0.0
                    var denomA = 0.0
                    var denomB = 0.0
                    val limit = frameLen - lag
                    for (i in 0 until limit) {
                        val a = samples[start + i]
                        val b = samples[start + i + lag]
                        num += a * b
                        denomA += a * a
                        denomB += b * b
                    }
                    val denom = sqrt(denomA * denomB)
                    if (denom > 1e-9) {
                        val normCorr = num / denom
                        corrs[lag] = normCorr
                        if (normCorr > bestCorr) {
                            bestCorr = normCorr
                            bestLag = lag
                        }
                    }
                }
                if (bestLag > 0 && bestCorr >= 0.45) {
                    val threshold = maxOf(0.55, bestCorr * 0.90)
                    var selectedLag = bestLag
                    for (lag in (minLag + 1) until maxLag) {
                        val c = corrs[lag]
                        if (c >= threshold && c >= corrs[lag - 1] && c >= corrs[lag + 1]) {
                            selectedLag = lag
                            break
                        }
                    }
                    val hz = sampleRate.toDouble() / selectedLag.toDouble()
                    if (hz in 75.0..300.0) {
                        detectedPitches += hz
                    }
                }
            }
            start += hop
        }

        if (detectedPitches.isEmpty()) return null
        val sorted = detectedPitches.sorted()
        return sorted[sorted.size / 2]
    }

    private fun buildFallbackLocalVoiceProfile(
        sampleLabel: String,
        displayName: String,
        sampleCount: Int,
        estimatedPitchHz: Double
    ): PersonalAiVoiceProfile {
        val (presetId, toneStyle, basePitchHz, cue) = when {
            estimatedPitchHz < 112.0 -> Quad(
                "marcus_deep",
                "Deep & Grounded",
                98.0,
                "Deep resonant baritone register (~${estimatedPitchHz.toInt()} Hz) with calm conversational pacing."
            )
            estimatedPitchHz < 142.0 -> Quad(
                "orion_deep",
                "Warm & Steady",
                125.0,
                "Grounded lower-mid vocal register (~${estimatedPitchHz.toInt()} Hz) with relaxed clarity."
            )
            estimatedPitchHz < 172.0 -> Quad(
                "nova_crisp",
                "Clear & Natural",
                156.0,
                "Balanced conversational mid-range register (~${estimatedPitchHz.toInt()} Hz) with crisp articulation."
            )
            estimatedPitchHz < 205.0 -> Quad(
                "aria_warm",
                "Warm & Expressive",
                188.0,
                "Warm expressive mid-high register (~${estimatedPitchHz.toInt()} Hz) with natural phrasing."
            )
            else -> Quad(
                "zoe_bright",
                "Bright & Upbeat",
                222.0,
                "Bright energetic upper register (~${estimatedPitchHz.toInt()} Hz) with lively cadence."
            )
        }
        val preset = DefaultNaturalVoices.firstOrNull { it.id == presetId } ?: DefaultNaturalVoices.first()
        val multiplier = (estimatedPitchHz / basePitchHz).toFloat().coerceIn(0.84f, 1.18f)
        val cleanOwner = displayName.trim().ifBlank { "My" }
        val profileTitle = if (sampleLabel.isNotBlank()) sampleLabel.take(36) else "$cleanOwner Voice"
        return PersonalAiVoiceProfile(
            profileName = profileTitle,
            matchedPresetId = preset.id,
            matchedVoiceName = preset.geminiVoiceName,
            recommendedSpeed = 1.0,
            toneStyle = toneStyle,
            vocalStyleCue = cue,
            deliverySummary = "Acoustic match from your entered voice (~${estimatedPitchHz.toInt()} Hz -> ${preset.name}). Speaks any text you type or dictate.",
            sampleCount = sampleCount.coerceAtLeast(1),
            pitchMultiplier = multiplier
        )
    }

    private data class Quad(
        val presetId: String,
        val toneStyle: String,
        val basePitchHz: Double,
        val cue: String
    )

    fun savePersonalAiVoiceProfile(userId: String, profile: PersonalAiVoiceProfile) {
        if (userId.isBlank()) return
        val json = JSONObject().apply {
            put("profileName", profile.profileName)
            put("matchedPresetId", profile.matchedPresetId)
            put("matchedVoiceName", profile.matchedVoiceName)
            put("recommendedSpeed", profile.recommendedSpeed)
            put("toneStyle", profile.toneStyle)
            put("vocalStyleCue", profile.vocalStyleCue)
            put("deliverySummary", profile.deliverySummary)
            put("sampleCount", profile.sampleCount)
            put("pitchMultiplier", profile.pitchMultiplier.toDouble())
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(profilePrefKey(userId), json.toString())
            .apply()
    }

    fun loadPersonalAiVoiceProfile(userId: String): PersonalAiVoiceProfile? {
        if (userId.isBlank()) return null
        val raw = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(profilePrefKey(userId), null) ?: return null
        return try {
            val json = JSONObject(raw)
            PersonalAiVoiceProfile(
                profileName = json.optString("profileName", ""),
                matchedPresetId = json.optString("matchedPresetId", "aria_warm"),
                matchedVoiceName = json.optString("matchedVoiceName", "Aoede"),
                recommendedSpeed = json.optDouble("recommendedSpeed", 1.0).coerceIn(0.85, 1.15),
                toneStyle = json.optString("toneStyle", "Warm & Conversational"),
                vocalStyleCue = json.optString("vocalStyleCue", ""),
                deliverySummary = json.optString("deliverySummary", ""),
                sampleCount = json.optInt("sampleCount", 0),
                pitchMultiplier = json.optDouble("pitchMultiplier", 1.0).toFloat().coerceIn(0.65f, 1.45f)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadVoiceAudioBytes(fileName: String, maxBytes: Int = 5_000_000): ByteArray? =
        withContext(Dispatchers.IO) {
            if (fileName.isBlank()) return@withContext null
            val file = getVoiceAudioFile(fileName)
            if (!file.exists() || file.length() <= 44L || file.length() > maxBytes) return@withContext null
            try {
                file.readBytes()
            } catch (_: Exception) {
                null
            }
        }

    suspend fun loadVoiceAudioForGemini(
        fileName: String,
        label: String,
        maxBytes: Int = 4_500_000
    ): InlineAudioClip? = withContext(Dispatchers.IO) {
        if (fileName.isBlank()) return@withContext null
        val file = getVoiceAudioFile(fileName)
        if (!file.exists() || file.length() <= 44L || file.length() > maxBytes) return@withContext null
        val ext = file.extension.lowercase(Locale.US)
        val mime = when (ext) {
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            else -> "audio/wav"
        }
        return@withContext try {
            InlineAudioClip(label = label, mimeType = mime, bytes = file.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    fun clearPersonalAiVoiceProfile(userId: String) {
        if (userId.isBlank()) return
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(profilePrefKey(userId))
            .apply()
    }

    private fun profilePrefKey(userId: String): String = "personal_ai_profile_$userId"

    fun saveVerifiedTargetApp(userId: String, target: WhatsAppTargetApp) {
        if (userId.isBlank()) return
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("verified_whatsapp_target_$userId", target.name)
            .apply()
    }

    fun loadVerifiedTargetApp(userId: String): WhatsAppTargetApp? {
        if (userId.isBlank()) return null
        val raw = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("verified_whatsapp_target_$userId", null) ?: return null
        return WhatsAppTargetApp.fromRaw(raw)
    }

    fun saveAiCalibrationOptIn(userId: String, enabled: Boolean) {
        if (userId.isBlank()) return
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("ai_calibration_opt_in_$userId", enabled)
            .apply()
    }

    fun loadAiCalibrationOptIn(userId: String): Boolean {
        if (userId.isBlank()) return true
        return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("ai_calibration_opt_in_$userId", true)
    }

    fun deleteLocalFiles(fileNames: List<String>) {
        fileNames.forEach { name ->
            if (name.isNotBlank()) {
                File(voiceAudioDir, name).delete()
            }
        }
    }

    fun release() {
        stopPlayback()
        if (isRecordingActive) stopPersonalRecording()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ttsReady = false
    }

    companion object {
        private const val TAG = "AudioEngine"
        private const val PREFS_NAME = "talksend_voice_profiles"
        private const val TERMS_VERSION = "v1"

        fun hasAcceptedTerms(context: Context, userId: String): Boolean {
            if (userId.isBlank()) return false
            return context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean("terms_accepted_${TERMS_VERSION}_$userId", false)
        }

        fun saveTermsAccepted(context: Context, userId: String, accepted: Boolean) {
            if (userId.isBlank()) return
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean("terms_accepted_${TERMS_VERSION}_$userId", accepted)
                .apply {
                    if (accepted) {
                        putLong("terms_accepted_at_${TERMS_VERSION}_$userId", System.currentTimeMillis())
                    } else {
                        remove("terms_accepted_at_${TERMS_VERSION}_$userId")
                    }
                }
                .apply()
        }

        fun getTermsAcceptedAt(context: Context, userId: String): Long {
            if (userId.isBlank()) return 0L
            return context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong("terms_accepted_at_${TERMS_VERSION}_$userId", 0L)
        }
    }
}
