package com.example.ime

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.example.data.WordLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Direct microphone AudioRecord + Firebase AI (Gemini) audio transcription fallback.
 * Activated automatically when a device's system SpeechRecognizer is missing, broken,
 * or hijacked by a Chinese OEM engine that ignores Bangla/English locale requests.
 */
internal class VoiceAudioFallbackTranscriber {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    @Volatile
    private var stopRequested: Boolean = false

    private val systemInstruction = content {
        text(
            "You are a precise bilingual speech-to-text transcriber for an Android keyboard. " +
                "Transcribe the spoken audio accurately into ONLY the requested language script. " +
                "Output ONLY the transcribed words — no quotes, no timestamps, no labels, no commentary. " +
                "If no intelligible speech is heard, return an empty string."
        )
    }

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemInstruction
        )
    }

    val isRecording: Boolean
        get() = activeJob?.isActive == true

    fun startRecordingAndTranscribe(
        language: WordLanguage,
        onRmsDb: (Float) -> Unit,
        onTranscribing: () -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        cancel()
        stopRequested = false

        activeJob = scope.launch {
            val pcmBytes = recordSpeechPcm(onRmsDb = onRmsDb)
            if (!isActive) return@launch

            if (pcmBytes == null || pcmBytes.size < MIN_AUDIO_BYTES) {
                onError("কোনো কথা শোনা যায়নি — মাইকে ট্যাপ করে পরিষ্কারভাবে বলুন")
                return@launch
            }

            onTranscribing()
            val wavBytes = encodePcm16ToWav(pcmBytes, SAMPLE_RATE_HZ, CHANNELS)
            val prompt = buildAudioPrompt(language)

            try {
                val transcript = runWithFallback { model ->
                    val input = content {
                        inlineData(wavBytes, "audio/wav")
                        text(prompt)
                    }
                    model.generateContent(input).text.orEmpty().trim()
                }
                if (!isActive) return@launch

                val cleaned = transcript
                    .trim()
                    .trim('"', '\'', '`', '\n', '\r')
                    .trim()
                if (cleaned.isNotEmpty() && !VoiceTypingManager.containsCjkCharacters(cleaned)) {
                    onResult(cleaned)
                } else {
                    onError("কথা বোঝা যায়নি — আরেকটু পরিষ্কারভাবে বলুন")
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    onError("ভয়েস প্রসেসিং সময় শেষ — ইন্টারনেট চেক করে আবার চেষ্টা করুন")
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.w(TAG, "AI voice audio fallback failed", e)
                val msg = e.message.orEmpty().lowercase()
                val isAuthOrAppCheck = "403" in msg || "app check" in msg || "permission" in msg
                val userMsg = if (isAuthOrAppCheck) {
                    "ভয়েস সার্ভিস পাওয়া যায়নি — ফোনে Google অ্যাপ চালু আছে কিনা দেখুন"
                } else {
                    "ভয়েস শনাক্ত করা যায়নি — আবার চেষ্টা করুন"
                }
                onError(userMsg)
            }
        }
    }

    fun finishRecording() {
        stopRequested = true
    }

    fun cancel() {
        stopRequested = true
        activeJob?.cancel()
        activeJob = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun recordSpeechPcm(
        onRmsDb: (Float) -> Unit
    ): ByteArray? = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@withContext null

        val bufferSize = maxOf(minBuf * 2, SAMPLE_RATE_HZ)
        val audioRecord = createAudioRecord(bufferSize) ?: return@withContext null

        val output = ByteArrayOutputStream()
        val readBuf = ShortArray(FRAME_SAMPLES)
        var heardSpeech = false
        var silenceMs = 0L
        var elapsedMs = 0L

        try {
            audioRecord.startRecording()
            while (isActive && !stopRequested && elapsedMs < MAX_RECORD_MS) {
                val read = audioRecord.read(readBuf, 0, readBuf.size)
                if (read <= 0) continue

                val frameMs = (read * 1000L) / SAMPLE_RATE_HZ
                elapsedMs += frameMs

                var sumSq = 0.0
                var peak = 0
                val byteBuf = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until read) {
                    val sample = readBuf[i]
                    byteBuf.putShort(sample)
                    val s = sample.toDouble()
                    sumSq += s * s
                    val a = abs(sample.toInt())
                    if (a > peak) peak = a
                }
                output.write(byteBuf.array())

                val rms = sqrt(sumSq / read.coerceAtLeast(1))
                val db = if (rms > 1.0) (20.0 * log10(rms / 32768.0)).toFloat() else -60f
                val normalizedRms = ((db + 52f) / 4f).coerceIn(0f, 12f)
                onRmsDb(normalizedRms)

                if (peak >= SPEECH_PEAK_THRESHOLD || rms >= SPEECH_RMS_THRESHOLD) {
                    heardSpeech = true
                    silenceMs = 0L
                } else {
                    silenceMs += frameMs
                }

                // Auto-stop shortly after the user finishes speaking
                if (heardSpeech && silenceMs >= END_OF_SPEECH_SILENCE_MS) {
                    break
                }
                // Stop if completely silent for too long before any speech
                if (!heardSpeech && elapsedMs >= INITIAL_SILENCE_TIMEOUT_MS) {
                    break
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AudioRecord capture error", e)
            return@withContext null
        } finally {
            runCatching { audioRecord.stop() }
            runCatching { audioRecord.release() }
        }

        if (!heardSpeech && !stopRequested) {
            return@withContext null
        }
        output.toByteArray()
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI voice model timed out; trying fallback")
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI voice model transient error; trying fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                "unavailable" in msg || "overloaded" in msg || "quota" in msg || "rate limit" in msg
        }
        return false
    }

    companion object {
        private const val TAG = "VoiceAudioFallback"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val CHANNELS = 1
        private const val FRAME_SAMPLES = 1_600 // 100ms chunks
        private const val MIN_AUDIO_BYTES = 6_400 // ~200ms
        private const val MAX_RECORD_MS = 14_000L
        private const val INITIAL_SILENCE_TIMEOUT_MS = 6_000L
        private const val END_OF_SPEECH_SILENCE_MS = 1_600L
        private const val SPEECH_PEAK_THRESHOLD = 900
        private const val SPEECH_RMS_THRESHOLD = 280.0
        private const val PRIMARY_TIMEOUT_MS = 18_000L
        private const val FALLBACK_TIMEOUT_MS = 24_000L

        fun buildAudioPrompt(language: WordLanguage): String {
            return if (language == WordLanguage.BN) {
                "Transcribe this voice recording accurately in Bengali (Bangla script, bn-BD). " +
                    "Output ONLY the spoken Bangla text (keep English technical words only if spoken in English)."
            } else {
                "Transcribe this voice recording accurately in English. Output ONLY the spoken English text."
            }
        }

        /**
         * Wraps raw 16-bit mono PCM bytes with a valid 44-byte RIFF/WAVE header.
         */
        fun encodePcm16ToWav(
            pcmData: ByteArray,
            sampleRate: Int = SAMPLE_RATE_HZ,
            channels: Int = CHANNELS
        ): ByteArray {
            val bitsPerSample = 16
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val dataSize = pcmData.size
            val chunkSize = 36 + dataSize

            val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
            buffer.putInt(chunkSize)
            buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
            buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
            buffer.putInt(16) // PCM subchunk1 size
            buffer.putShort(1.toShort()) // AudioFormat = PCM
            buffer.putShort(channels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(blockAlign.toShort())
            buffer.putShort(bitsPerSample.toShort())
            buffer.put("data".toByteArray(Charsets.US_ASCII))
            buffer.putInt(dataSize)
            buffer.put(pcmData)
            return buffer.array()
        }
    }
}
