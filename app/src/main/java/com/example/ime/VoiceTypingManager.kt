package com.example.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.WordLanguage
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.sqrt

sealed interface VoiceTypingState {
    data object Idle : VoiceTypingState
    data class LoadingModel(val language: WordLanguage) : VoiceTypingState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceTypingState
    data class ModelNotDownloaded(val language: WordLanguage, val sizeLabel: String) : VoiceTypingState
    data class DownloadingModel(
        val language: WordLanguage,
        val progress: Float,
        val detail: String
    ) : VoiceTypingState
    data object PermissionRequired : VoiceTypingState
    data class Error(val message: String) : VoiceTypingState
}

/**
 * 100% self-contained, on-device offline streaming voice typing engine powered by Sherpa-ONNX
 * and direct Android [AudioRecord] (16 kHz mono 16-bit PCM).
 *
 * Completely independent of Google Voice, Google Speech Services, Xiaomi/OEM recognizers,
 * and cloud APIs — runs locally with zero internet once the language model is downloaded.
 */
class VoiceTypingManager(
    private val context: Context,
    private val onFinalResult: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val modelManager = OfflineVoiceModelManager.get(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<VoiceTypingState>(VoiceTypingState.Idle)
    val state: StateFlow<VoiceTypingState> = _state.asStateFlow()

    private val recognizerLock = Any()
    private var cachedRecognizer: OnlineRecognizer? = null
    private var cachedLanguage: WordLanguage? = null

    private var activeSessionId: Long = 0L
    private var activeRecordingJob: Job? = null
    private var activeDownloadObserverJob: Job? = null
    private val finishRequested = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isModelReady(language: WordLanguage): Boolean = modelManager.isModelReady(language)

    fun startListening(language: WordLanguage) {
        if (!hasMicPermission()) {
            _state.value = VoiceTypingState.PermissionRequired
            return
        }

        val currentDownloadState = modelManager.states.value[language]
        if (currentDownloadState is OfflineModelDownloadState.Downloading) {
            val sessionId = nextSession()
            observeDownloadAndAutoStart(sessionId, language)
            return
        }

        if (!modelManager.isModelReady(language)) {
            synchronized(recognizerLock) {
                if (cachedLanguage == language) {
                    runCatching { cachedRecognizer?.release() }
                    cachedRecognizer = null
                    cachedLanguage = null
                }
            }
            val spec = OfflineVoiceModelManager.specFor(language)
            _state.value = VoiceTypingState.ModelNotDownloaded(
                language = language,
                sizeLabel = spec.sizeLabel
            )
            return
        }

        val sessionId = nextSession()
        startOfflineStreamingSession(sessionId, language)
    }

    fun downloadModelAndListen(language: WordLanguage) {
        if (!hasMicPermission()) {
            _state.value = VoiceTypingState.PermissionRequired
            return
        }
        val sessionId = nextSession()
        modelManager.downloadModel(language)
        observeDownloadAndAutoStart(sessionId, language)
    }

    fun cancelActiveDownload(language: WordLanguage) {
        nextSession()
        modelManager.cancelDownload(language)
        _state.value = VoiceTypingState.Idle
    }

    /**
     * Gracefully finishes recording, flushes tail silence into Sherpa-ONNX so the last spoken
     * word is decoded accurately, and commits any remaining partial transcript.
     */
    fun finishListening() {
        val current = _state.value
        if (current is VoiceTypingState.Listening) {
            finishRequested.set(true)
        } else {
            stopListening()
        }
    }

    fun stopListening() {
        nextSession()
        _state.value = VoiceTypingState.Idle
    }

    fun dismissError() {
        val current = _state.value
        if (current is VoiceTypingState.Error ||
            current is VoiceTypingState.PermissionRequired ||
            current is VoiceTypingState.ModelNotDownloaded
        ) {
            _state.value = VoiceTypingState.Idle
        }
    }

    fun destroy() {
        nextSession()
        scope.cancel()
        synchronized(recognizerLock) {
            runCatching { cachedRecognizer?.release() }
            cachedRecognizer = null
            cachedLanguage = null
        }
    }

    private fun nextSession(): Long {
        val id = ++activeSessionId
        cancelRequested.set(true)
        finishRequested.set(false)
        activeDownloadObserverJob?.cancel()
        activeDownloadObserverJob = null
        activeRecordingJob?.cancel()
        activeRecordingJob = null
        return id
    }

    private fun observeDownloadAndAutoStart(sessionId: Long, language: WordLanguage) {
        activeDownloadObserverJob?.cancel()
        activeDownloadObserverJob = scope.launch {
            modelManager.states.collect { map ->
                if (sessionId != activeSessionId) return@collect
                when (val dl = map[language]) {
                    is OfflineModelDownloadState.Downloading -> {
                        _state.value = VoiceTypingState.DownloadingModel(
                            language = language,
                            progress = dl.progress,
                            detail = dl.detailLabel
                        )
                    }
                    is OfflineModelDownloadState.Ready -> {
                        startOfflineStreamingSession(sessionId, language)
                        val jobToCancel = activeDownloadObserverJob
                        activeDownloadObserverJob = null
                        jobToCancel?.cancel()
                    }
                    is OfflineModelDownloadState.Error -> {
                        _state.value = VoiceTypingState.Error(dl.message)
                        val jobToCancel = activeDownloadObserverJob
                        activeDownloadObserverJob = null
                        jobToCancel?.cancel()
                    }
                    OfflineModelDownloadState.NotDownloaded -> {
                        if (_state.value is VoiceTypingState.DownloadingModel) {
                            _state.value = VoiceTypingState.Idle
                            val jobToCancel = activeDownloadObserverJob
                            activeDownloadObserverJob = null
                            jobToCancel?.cancel()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startOfflineStreamingSession(sessionId: Long, language: WordLanguage) {
        cancelRequested.set(false)
        finishRequested.set(false)

        activeRecordingJob?.cancel()
        activeRecordingJob = scope.launch {
            var audioRecord: AudioRecord? = null
            var stream: OnlineStream? = null

            try {
                if (sessionId != activeSessionId) return@launch

                val needsLoad = synchronized(recognizerLock) {
                    cachedRecognizer == null || cachedLanguage != language
                }
                if (needsLoad) {
                    _state.value = VoiceTypingState.LoadingModel(language)
                }

                val recognizer = loadOrGetRecognizer(language)
                if (sessionId != activeSessionId || cancelRequested.get()) return@launch
                if (recognizer == null) {
                    _state.value = VoiceTypingState.Error(
                        if (language == WordLanguage.BN) {
                            "অফলাইন বাংলা মডেল লোড করা যায়নি — সেটিংস থেকে আবার ডাউনলোড করুন"
                        } else {
                            "Could not load offline English model — please re-download in Settings"
                        }
                    )
                    return@launch
                }

                audioRecord = createBestAudioRecord()
                if (audioRecord == null) {
                    _state.value = VoiceTypingState.Error(
                        if (language == WordLanguage.BN) {
                            "মাইক্রোফোন চালু করা যায়নি — অন্য কোনো অ্যাপ মাইক ব্যবহার করছে কিনা দেখুন"
                        } else {
                            "Could not open microphone — check if another app is using it"
                        }
                    )
                    return@launch
                }

                stream = recognizer.createStream()
                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    _state.value = VoiceTypingState.Error("মাইক্রোফোন রেকর্ডিং শুরু হয়নি — আবার চেষ্টা করুন")
                    return@launch
                }

                _state.value = VoiceTypingState.Listening(partialText = "", rmsDb = 0f)

                val shortBuffer = ShortArray(CHUNK_SAMPLES)
                val floatBuffer = FloatArray(CHUNK_SAMPLES)
                var latestPartial = ""
                var lastVoiceActivityAt = System.currentTimeMillis()
                var committedAnySegment = false
                val sessionStartedAt = lastVoiceActivityAt

                while (sessionId == activeSessionId && !cancelRequested.get() && !finishRequested.get()) {
                    val readCount = audioRecord.read(shortBuffer, 0, shortBuffer.size)
                    if (readCount <= 0) {
                        if (readCount < 0) {
                            Log.w(TAG, "AudioRecord.read returned error code: $readCount")
                            break
                        }
                        continue
                    }

                    pcm16ToFloat(shortBuffer, readCount, floatBuffer)
                    val rmsDb = computeRmsDb(shortBuffer, readCount)
                    val now = System.currentTimeMillis()
                    if (rmsDb >= VOICE_ACTIVITY_RMS_THRESHOLD) {
                        lastVoiceActivityAt = now
                    }

                    val samplesForEngine = if (readCount == floatBuffer.size) {
                        floatBuffer
                    } else {
                        floatBuffer.copyOf(readCount)
                    }
                    stream.acceptWaveform(samplesForEngine, SAMPLE_RATE)

                    while (recognizer.isReady(stream)) {
                        recognizer.decode(stream)
                    }

                    val rawText = recognizer.getResult(stream).text
                    val cleaned = cleanTranscript(rawText, language)
                    if (cleaned.isNotEmpty()) {
                        latestPartial = cleaned
                        lastVoiceActivityAt = now
                    }

                    if (recognizer.isEndpoint(stream)) {
                        if (latestPartial.isNotEmpty()) {
                            val toCommit = latestPartial
                            latestPartial = ""
                            committedAnySegment = true
                            deliverOnMain(sessionId, toCommit)
                        }
                        recognizer.reset(stream)
                    }

                    if (sessionId == activeSessionId && !cancelRequested.get()) {
                        _state.value = VoiceTypingState.Listening(
                            partialText = latestPartial,
                            rmsDb = rmsDb
                        )
                    }

                    val silentDuration = now - lastVoiceActivityAt
                    val totalDuration = now - sessionStartedAt
                    val shouldAutoStop = (committedAnySegment && latestPartial.isEmpty() && silentDuration >= POST_COMMIT_SILENCE_STOP_MS) ||
                        (!committedAnySegment && latestPartial.isEmpty() && silentDuration >= INITIAL_SILENCE_TIMEOUT_MS) ||
                        totalDuration >= MAX_CONTINUOUS_SESSION_MS
                    if (shouldAutoStop) {
                        break
                    }
                }

                // Flush trailing audio so the final spoken word is cleanly decoded before stopping
                if (sessionId == activeSessionId && !cancelRequested.get()) {
                    val tailPadding = FloatArray(TAIL_PADDING_SAMPLES)
                    stream.acceptWaveform(tailPadding, SAMPLE_RATE)
                    stream.inputFinished()
                    while (recognizer.isReady(stream)) {
                        recognizer.decode(stream)
                    }
                    val finalFlushed = cleanTranscript(recognizer.getResult(stream).text, language)
                    val finalText = finalFlushed.ifEmpty { latestPartial }
                    if (finalText.isNotEmpty()) {
                        committedAnySegment = true
                        deliverOnMain(sessionId, finalText)
                    }

                    if (sessionId == activeSessionId) {
                        if (committedAnySegment || finishRequested.get()) {
                            _state.value = VoiceTypingState.Idle
                        } else {
                            _state.value = VoiceTypingState.Error(
                                if (language == WordLanguage.BN) {
                                    "কোনো কথা শোনা যায়নি — মাইকে ট্যাপ করে পরিষ্কারভাবে বলুন"
                                } else {
                                    "No speech detected — tap mic and speak clearly"
                                }
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Offline Sherpa-ONNX voice session failed", t)
                if (sessionId == activeSessionId && !cancelRequested.get()) {
                    _state.value = VoiceTypingState.Error(
                        if (language == WordLanguage.BN) {
                            "অফলাইন ভয়েস ইঞ্জিন চালু করতে সমস্যা হয়েছে — আবার চেষ্টা করুন"
                        } else {
                            "Offline voice engine error — please try again"
                        }
                    )
                }
            } finally {
                runCatching { stream?.release() }
                runCatching {
                    audioRecord?.let { rec ->
                        if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            rec.stop()
                        }
                        rec.release()
                    }
                }
            }
        }
    }

    private suspend fun loadOrGetRecognizer(language: WordLanguage): OnlineRecognizer? = withContext(Dispatchers.IO) {
        synchronized(recognizerLock) {
            if (cachedRecognizer != null && cachedLanguage == language) {
                return@withContext cachedRecognizer
            }
        }

        val paths = modelManager.getModelPaths(language) ?: return@withContext null
        val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(
                sampleRate = SAMPLE_RATE,
                featureDim = FEATURE_DIM
            ),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = paths.encoderPath,
                    decoder = paths.decoderPath,
                    joiner = paths.joinerPath
                ),
                tokens = paths.tokensPath,
                numThreads = numThreads,
                debug = false,
                provider = "cpu",
                modelType = paths.modelType
            ),
            endpointConfig = EndpointConfig(
                rule1 = EndpointRule(
                    mustContainNonSilence = false,
                    minTrailingSilence = 2.6f,
                    minUtteranceLength = 0f
                ),
                rule2 = EndpointRule(
                    mustContainNonSilence = true,
                    minTrailingSilence = 1.25f,
                    minUtteranceLength = 0f
                ),
                rule3 = EndpointRule(
                    mustContainNonSilence = false,
                    minTrailingSilence = 0f,
                    minUtteranceLength = 20f
                )
            ),
            enableEndpoint = true,
            decodingMethod = "greedy_search"
        )

        val created = runCatching {
            OnlineRecognizer(assetManager = null, config = config)
        }.onFailure { err ->
            Log.e(TAG, "Failed to initialize OnlineRecognizer for $language", err)
        }.getOrNull() ?: return@withContext null

        synchronized(recognizerLock) {
            runCatching { cachedRecognizer?.release() }
            cachedRecognizer = created
            cachedLanguage = language
            return@withContext created
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            return null
        }
        val bufferSize = (minBuf * 2).coerceAtLeast(SAMPLE_RATE)
        val preferredSources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in preferredSources) {
            val record = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (record != null && record.state == AudioRecord.STATE_INITIALIZED) {
                return record
            }
            runCatching { record?.release() }
        }
        return null
    }

    private fun deliverOnMain(sessionId: Long, text: String) {
        mainHandler.post {
            if (sessionId == activeSessionId && !cancelRequested.get()) {
                onFinalResult(text)
            }
        }
    }

    companion object {
        private const val TAG = "OfflineVoiceEngine"
        internal const val SAMPLE_RATE = 16_000
        private const val FEATURE_DIM = 80
        private const val CHUNK_SAMPLES = 1_600 // 100ms chunks at 16 kHz
        private const val TAIL_PADDING_SAMPLES = 5_600 // 350ms trailing silence flush
        private const val VOICE_ACTIVITY_RMS_THRESHOLD = 2.2f
        private const val POST_COMMIT_SILENCE_STOP_MS = 4_500L
        private const val INITIAL_SILENCE_TIMEOUT_MS = 8_000L
        private const val MAX_CONTINUOUS_SESSION_MS = 60_000L

        internal fun pcm16ToFloat(pcm: ShortArray, count: Int, out: FloatArray) {
            val safeCount = count.coerceAtMost(pcm.size).coerceAtMost(out.size)
            for (i in 0 until safeCount) {
                out[i] = pcm[i] / 32768.0f
            }
        }

        internal fun computeRmsDb(pcm: ShortArray, count: Int): Float {
            val safeCount = count.coerceAtMost(pcm.size)
            if (safeCount <= 0) return 0f
            var sumSq = 0.0
            for (i in 0 until safeCount) {
                val sample = pcm[i].toDouble()
                sumSq += sample * sample
            }
            val rms = sqrt(sumSq / safeCount)
            if (rms <= 1.0) return 0f
            val db = 20.0 * log10(rms / 32768.0) // typically -60..0 dB
            return ((db + 55.0) / 55.0 * 12.0).toFloat().coerceIn(0f, 12f)
        }

        internal fun cleanTranscript(raw: String, language: WordLanguage): String {
            val normalized = raw
                .replace("<unk>", " ", ignoreCase = true)
                .replace("<blk>", " ", ignoreCase = true)
                .replace("<sos/eos>", " ", ignoreCase = true)
                .replace("__DUMMY__", " ")
                .replace('\u2581', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (normalized.isEmpty()) return ""
            return if (language == WordLanguage.EN) {
                // English Zipformer-20M outputs ALL-CAPS (e.g. "HELLO WORLD") — convert to natural sentence case
                val isAllCaps = normalized.any { it.isLetter() } && normalized == normalized.uppercase(Locale.US)
                if (isAllCaps) {
                    val lower = normalized.lowercase(Locale.US)
                    lower.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }.replace(Regex("\\bi\\b"), "I")
                } else {
                    normalized
                }
            } else {
                normalized
            }
        }
    }
}
