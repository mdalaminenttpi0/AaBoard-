package com.example.ime

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.WordLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceTypingState {
    data object Idle : VoiceTypingState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceTypingState
    data object Transcribing : VoiceTypingState
    data object PermissionRequired : VoiceTypingState
    data class Error(val message: String) : VoiceTypingState
}

internal sealed interface RecognizerProvider {
    val id: String
    data class ExplicitComponent(val component: ComponentName, val preferOffline: Boolean = false) : RecognizerProvider {
        override val id: String = "explicit:${component.flattenToShortString()}"
    }
    data object SystemDefault : RecognizerProvider {
        override val id: String = "system_default"
    }
    data object OnDevice : RecognizerProvider {
        override val id: String = "on_device"
    }
}

/**
 * Resilient bilingual Bangla (bn-BD / bn-IN) and English (en-US / en-GB) voice typing manager.
 *
 * Key reliability fixes:
 * - Queries only exported, enabled Google RecognitionServices (prioritizing Google QuickSearchBox
 *   and Google TTS cloud services; excluding non-bindable system-private services like com.google.android.as).
 * - Automatically fails over across providers (Google Cloud -> Google TTS -> System Default -> On-Device)
 *   and locales (bn-BD -> bn-IN -> bn / en-US -> en-GB) whenever an engine errors, hangs on bind,
 *   or returns hijacked CJK/Chinese transcripts.
 * - Drops EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE=true (which broke Google bn-BD recognition on many devices).
 * - Commits captured partial transcripts cleanly on finishListening() or trailing no-match errors.
 * - Falls back automatically to direct AudioRecord + Firebase AI (Gemini) audio transcription if all
 *   system SpeechRecognizer engines fail or are blocked by an OEM ROM.
 */
class VoiceTypingManager(
    private val context: Context,
    private val onFinalResult: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private val audioFallback = VoiceAudioFallbackTranscriber()

    private val _state = MutableStateFlow<VoiceTypingState>(VoiceTypingState.Idle)
    val state: StateFlow<VoiceTypingState> = _state.asStateFlow()

    private var activeSessionId: Long = 0L
    private var latestPartialText: String = ""
    private var readyReceived: Boolean = false
    private var readyWatchdog: Runnable? = null
    private var finishFallbackRunnable: Runnable? = null
    private var lastWorkingProviderId: String? = null
    private val cjkHijackedProviderIds = mutableSetOf<String>()

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startListening(language: WordLanguage) {
        if (!hasMicPermission()) {
            _state.value = VoiceTypingState.PermissionRequired
            return
        }
        val localeQueue = localesFor(language)
        runOnMain {
            val sessionId = ++activeSessionId
            val providers = buildProviderChain(context.applicationContext)
            val attemptPlan = buildAttemptPlan(providers, localeQueue)
            if (attemptPlan.isEmpty()) {
                startAudioFallback(sessionId = sessionId, language = language)
            } else {
                startAttempt(
                    sessionId = sessionId,
                    requestedLanguage = language,
                    attemptPlan = attemptPlan,
                    attemptIndex = 0
                )
            }
        }
    }

    /**
     * Gracefully finishes an active listening session (used when user taps Stop or Mic again).
     * Flushes final results from SpeechRecognizer or commits captured partial text instead of discarding it.
     */
    fun finishListening() {
        runOnMain {
            if (audioFallback.isRecording) {
                audioFallback.finishRecording()
                return@runOnMain
            }
            val currentSession = activeSessionId
            val recognizer = speechRecognizer
            if (recognizer != null && _state.value is VoiceTypingState.Listening) {
                cancelReadyWatchdog()
                runCatching { recognizer.stopListening() }
                cancelFinishFallback()
                val fallback = Runnable {
                    if (activeSessionId != currentSession) return@Runnable
                    val captured = latestPartialText.trim()
                    stopRecognizerOnly()
                    _state.value = VoiceTypingState.Idle
                    if (captured.isNotEmpty()) {
                        onFinalResult(captured)
                    }
                }
                finishFallbackRunnable = fallback
                mainHandler.postDelayed(fallback, FINISH_FLUSH_TIMEOUT_MS)
            } else {
                stopListeningInternal()
                _state.value = VoiceTypingState.Idle
            }
        }
    }

    fun stopListening() {
        runOnMain {
            activeSessionId++
            stopListeningInternal()
            _state.value = VoiceTypingState.Idle
        }
    }

    fun dismissError() {
        if (_state.value is VoiceTypingState.Error || _state.value is VoiceTypingState.PermissionRequired) {
            _state.value = VoiceTypingState.Idle
        }
    }

    fun destroy() {
        runOnMain {
            activeSessionId++
            stopListeningInternal()
        }
    }

    private fun startAttempt(
        sessionId: Long,
        requestedLanguage: WordLanguage,
        attemptPlan: List<Pair<RecognizerProvider, String>>,
        attemptIndex: Int
    ) {
        if (sessionId != activeSessionId) return
        stopRecognizerOnly()
        audioFallback.cancel()

        if (attemptIndex >= attemptPlan.size) {
            startAudioFallback(sessionId = sessionId, language = requestedLanguage)
            return
        }

        val (provider, localeTag) = attemptPlan[attemptIndex]
        val recognizer = createRecognizerForProvider(context.applicationContext, provider)
        if (recognizer == null) {
            startAttempt(sessionId, requestedLanguage, attemptPlan, attemptIndex + 1)
            return
        }

        latestPartialText = ""
        readyReceived = false

        try {
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (sessionId != activeSessionId) return
                    readyReceived = true
                    cancelReadyWatchdog()
                    _state.value = VoiceTypingState.Listening(partialText = latestPartialText)
                }

                override fun onBeginningOfSpeech() {
                    if (sessionId != activeSessionId) return
                    readyReceived = true
                    cancelReadyWatchdog()
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (sessionId != activeSessionId) return
                    readyReceived = true
                    cancelReadyWatchdog()
                    val current = _state.value
                    if (current is VoiceTypingState.Listening) {
                        val normalized = (rmsdB.coerceIn(-2f, 12f) + 2f) * (12f / 14f)
                        _state.value = current.copy(rmsDb = normalized.coerceIn(0f, 12f))
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (sessionId != activeSessionId) return
                    cancelReadyWatchdog()
                    cancelFinishFallback()

                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        stopRecognizerOnly()
                        _state.value = VoiceTypingState.PermissionRequired
                        return
                    }

                    // If we already captured spoken partial text before NO_MATCH/TIMEOUT/CLIENT, commit it!
                    val capturedPartial = latestPartialText.trim()
                    if (capturedPartial.isNotEmpty() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_CLIENT)
                    ) {
                        lastWorkingProviderId = provider.id
                        stopRecognizerOnly()
                        _state.value = VoiceTypingState.Idle
                        onFinalResult(capturedPartial)
                        return
                    }

                    // Determine whether this error indicates an engine/locale/binding problem that should fail over
                    val shouldFailover = !readyReceived || isEngineOrLocaleFailure(error)
                    if (shouldFailover) {
                        Log.w(TAG, "Recognizer ${provider.id} ($localeTag) failed with code $error; advancing fallback")
                        val nextIndex = nextAttemptIndexAfterError(
                            attemptPlan = attemptPlan,
                            currentIndex = attemptIndex,
                            error = error
                        )
                        if (nextIndex < attemptPlan.size) {
                            startAttempt(sessionId, requestedLanguage, attemptPlan, nextIndex)
                            return
                        }
                        // All SpeechRecognizer candidates failed — seamlessly switch to direct mic + AI audio fallback
                        startAudioFallback(sessionId = sessionId, language = requestedLanguage)
                        return
                    }

                    // User-facing errors after recognizer was ready & listening normally
                    stopRecognizerOnly()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "কথা বোঝা যায়নি — মাইকে ট্যাপ করে পরিষ্কারভাবে বলুন"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা শোনা যায়নি — আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "নেটওয়ার্ক সমস্যা — ইন্টারনেট চালু করে আবার চেষ্টা করুন"
                        else -> "ভয়েস শনাক্ত হয়নি (কোড $error) — আবার চেষ্টা করুন"
                    }
                    _state.value = VoiceTypingState.Error(msg)
                }

                override fun onResults(results: Bundle?) {
                    if (sessionId != activeSessionId) return
                    cancelReadyWatchdog()
                    cancelFinishFallback()

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val best = pickBestMatchingTranscript(matches, requestedLanguage)
                    val fallbackPartial = latestPartialText.trim()

                    if (best != null) {
                        lastWorkingProviderId = provider.id
                        stopRecognizerOnly()
                        _state.value = VoiceTypingState.Idle
                        onFinalResult(best)
                    } else if (fallbackPartial.isNotEmpty()) {
                        lastWorkingProviderId = provider.id
                        stopRecognizerOnly()
                        _state.value = VoiceTypingState.Idle
                        onFinalResult(fallbackPartial)
                    } else if (matches.any { containsCjkCharacters(it) }) {
                        // This provider ignored our locale and returned Chinese — blacklist it and try next provider / AI audio!
                        Log.w(TAG, "Provider ${provider.id} returned CJK transcript; failing over")
                        cjkHijackedProviderIds.add(provider.id)
                        if (lastWorkingProviderId == provider.id) {
                            lastWorkingProviderId = null
                        }
                        val nextProviderIndex = attemptPlan.indexOfFirstIndexed(attemptIndex + 1) { it.first.id != provider.id }
                        if (nextProviderIndex in attemptPlan.indices) {
                            startAttempt(sessionId, requestedLanguage, attemptPlan, nextProviderIndex)
                        } else {
                            startAudioFallback(sessionId = sessionId, language = requestedLanguage)
                        }
                    } else {
                        stopRecognizerOnly()
                        _state.value = VoiceTypingState.Error("কথা বোঝা যায়নি — আবার চেষ্টা করুন")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (sessionId != activeSessionId) return
                    readyReceived = true
                    cancelReadyWatchdog()

                    val matches = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        .orEmpty()
                    val partial = pickBestMatchingTranscript(matches, requestedLanguage).orEmpty()
                    if (partial.isNotEmpty()) {
                        latestPartialText = partial
                        val current = _state.value
                        if (current is VoiceTypingState.Listening) {
                            _state.value = current.copy(partialText = partial)
                        }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = buildRecognizerIntent(
                packageName = context.packageName,
                localeTag = localeTag,
                preferOffline = provider is RecognizerProvider.OnDevice ||
                    (provider is RecognizerProvider.ExplicitComponent && provider.preferOffline)
            )
            _state.value = VoiceTypingState.Listening()
            recognizer.startListening(intent)

            // Watchdog: if the recognizer hangs without ever becoming ready, fail over automatically
            val watchdog = Runnable {
                if (sessionId != activeSessionId || readyReceived) return@Runnable
                Log.w(TAG, "Recognizer ${provider.id} timed out waiting for ready; failing over")
                val nextProviderIndex = attemptPlan.indexOfFirstIndexed(attemptIndex + 1) { it.first.id != provider.id }
                if (nextProviderIndex in attemptPlan.indices) {
                    startAttempt(sessionId, requestedLanguage, attemptPlan, nextProviderIndex)
                } else {
                    startAudioFallback(sessionId = sessionId, language = requestedLanguage)
                }
            }
            readyWatchdog = watchdog
            mainHandler.postDelayed(watchdog, READY_WATCHDOG_MS)
        } catch (e: Exception) {
            Log.w(TAG, "Exception starting ${provider.id}", e)
            val nextProviderIndex = attemptPlan.indexOfFirstIndexed(attemptIndex + 1) { it.first.id != provider.id }
            if (nextProviderIndex in attemptPlan.indices) {
                startAttempt(sessionId, requestedLanguage, attemptPlan, nextProviderIndex)
            } else {
                startAudioFallback(sessionId = sessionId, language = requestedLanguage)
            }
        }
    }

    private fun startAudioFallback(sessionId: Long, language: WordLanguage) {
        if (sessionId != activeSessionId) return
        stopRecognizerOnly()
        _state.value = VoiceTypingState.Listening(
            partialText = if (language == WordLanguage.BN) {
                "মাইক চালু… বাংলায় বলুন"
            } else {
                "Mic active… Speak now"
            }
        )
        audioFallback.startRecordingAndTranscribe(
            language = language,
            onRmsDb = { rms ->
                runOnMain {
                    if (sessionId != activeSessionId) return@runOnMain
                    val current = _state.value
                    if (current is VoiceTypingState.Listening) {
                        _state.value = current.copy(rmsDb = rms)
                    }
                }
            },
            onTranscribing = {
                runOnMain {
                    if (sessionId != activeSessionId) return@runOnMain
                    _state.value = VoiceTypingState.Transcribing
                }
            },
            onResult = { text ->
                runOnMain {
                    if (sessionId != activeSessionId) return@runOnMain
                    _state.value = VoiceTypingState.Idle
                    onFinalResult(text)
                }
            },
            onError = { message ->
                runOnMain {
                    if (sessionId != activeSessionId) return@runOnMain
                    _state.value = VoiceTypingState.Error(message)
                }
            }
        )
    }

    private fun buildProviderChain(appContext: Context): List<RecognizerProvider> {
        val rawCandidates = mutableListOf<RecognizerProvider>()

        // 1. Exported, enabled Google cloud RecognitionServices (QuickSearchBox first, then Google TTS)
        findPreferredGoogleRecognitionComponents(appContext).forEach { component ->
            rawCandidates.add(RecognizerProvider.ExplicitComponent(component))
        }

        // 2. Always include System Default recognizer (handles Samsung/Pixel/OnePlus/AOSP cleanly)
        if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
            rawCandidates.add(RecognizerProvider.SystemDefault)
        }

        // 3. Android 12+ On-Device recognizer as secondary fallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            rawCandidates.add(RecognizerProvider.OnDevice)
        }

        // Fallback safety if PackageManager query returned nothing due to ROM restrictions
        if (rawCandidates.isEmpty()) {
            rawCandidates.add(RecognizerProvider.SystemDefault)
        }

        val distinct = rawCandidates
            .distinctBy { it.id }
            .filterNot { it.id in cjkHijackedProviderIds }

        val preferredId = lastWorkingProviderId
        return if (preferredId != null && distinct.any { it.id == preferredId }) {
            listOf(distinct.first { it.id == preferredId }) + distinct.filterNot { it.id == preferredId }
        } else {
            distinct
        }
    }

    private fun createRecognizerForProvider(
        appContext: Context,
        provider: RecognizerProvider
    ): SpeechRecognizer? {
        return when (provider) {
            is RecognizerProvider.ExplicitComponent -> runCatching {
                SpeechRecognizer.createSpeechRecognizer(appContext, provider.component)
            }.getOrNull()

            RecognizerProvider.SystemDefault -> runCatching {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }.getOrNull()

            RecognizerProvider.OnDevice -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                }.getOrNull()
            } else {
                null
            }
        }
    }

    private fun findPreferredGoogleRecognitionComponents(appContext: Context): List<ComponentName> {
        return try {
            val queryIntent = Intent(RecognitionService.SERVICE_INTERFACE)
            val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.queryIntentServices(
                    queryIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.queryIntentServices(queryIntent, 0)
            }

            // Google App (QuickSearchBox) first, then Google Speech Services (TTS).
            // Deliberately exclude com.google.android.as (private system service that fails 3P binding).
            val preferredPackages = listOf(
                "com.google.android.googlequicksearchbox",
                "com.google.android.tts"
            )

            val results = mutableListOf<ComponentName>()
            for (pkg in preferredPackages) {
                val matchingServices = services
                    .mapNotNull { it.serviceInfo }
                    .filter { info ->
                        info.packageName == pkg &&
                            info.exported &&
                            info.enabled &&
                            !info.name.contains("OnDevice", ignoreCase = true)
                    }
                val best = matchingServices.firstOrNull {
                    it.name.contains("GoogleRecognitionService", ignoreCase = true)
                } ?: matchingServices.firstOrNull()
                if (best != null) {
                    results.add(ComponentName(best.packageName, best.name))
                }
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun cancelReadyWatchdog() {
        readyWatchdog?.let { mainHandler.removeCallbacks(it) }
        readyWatchdog = null
    }

    private fun cancelFinishFallback() {
        finishFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        finishFallbackRunnable = null
    }

    private fun stopRecognizerOnly() {
        cancelReadyWatchdog()
        cancelFinishFallback()
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun stopListeningInternal() {
        stopRecognizerOnly()
        audioFallback.cancel()
        latestPartialText = ""
        readyReceived = false
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private inline fun <T> List<T>.indexOfFirstIndexed(startIndex: Int, predicate: (T) -> Boolean): Int {
        for (i in startIndex.coerceAtLeast(0) until size) {
            if (predicate(this[i])) return i
        }
        return -1
    }

    companion object {
        private const val TAG = "VoiceTypingManager"
        private const val READY_WATCHDOG_MS = 3_500L
        private const val FINISH_FLUSH_TIMEOUT_MS = 900L

        internal fun localesFor(language: WordLanguage): List<String> {
            return if (language == WordLanguage.BN) {
                listOf("bn-BD", "bn-IN", "bn")
            } else {
                listOf("en-US", "en-GB")
            }
        }

        internal fun buildAttemptPlan(
            providers: List<RecognizerProvider>,
            locales: List<String>
        ): List<Pair<RecognizerProvider, String>> {
            val plan = mutableListOf<Pair<RecognizerProvider, String>>()
            for (provider in providers) {
                // Keep primary + secondary locale per provider so failover stays snappy
                for (locale in locales.take(2)) {
                    plan.add(provider to locale)
                }
            }
            return plan
        }

        internal fun isEngineOrLocaleFailure(error: Int): Boolean {
            return error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_SERVER ||
                error == SpeechRecognizer.ERROR_AUDIO ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == 11 || // ERROR_SERVER_DISCONNECTED
                error == 12 || // ERROR_LANGUAGE_NOT_SUPPORTED
                error == 13 || // ERROR_LANGUAGE_UNAVAILABLE
                error == 14 || // ERROR_CANNOT_CHECK_SUPPORT
                error == 15    // ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS
        }

        internal fun nextAttemptIndexAfterError(
            attemptPlan: List<Pair<RecognizerProvider, String>>,
            currentIndex: Int,
            error: Int
        ): Int {
            val currentProviderId = attemptPlan.getOrNull(currentIndex)?.first?.id ?: return attemptPlan.size
            val isLocaleOnlyError = error == 12 || error == 13
            if (isLocaleOnlyError) {
                // Try the next locale on the same provider first (e.g. bn-BD -> bn-IN)
                return currentIndex + 1
            }
            // For client/server/audio/busy errors, skip directly to the next distinct provider
            for (i in (currentIndex + 1) until attemptPlan.size) {
                if (attemptPlan[i].first.id != currentProviderId) {
                    return i
                }
            }
            return attemptPlan.size
        }

        internal fun buildRecognizerIntent(
            packageName: String,
            localeTag: String,
            preferOffline: Boolean
        ): Intent {
            return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
        }

        fun containsCjkCharacters(text: String): Boolean {
            return text.any { ch ->
                ch in '\u4E00'..'\u9FFF' || // CJK Unified Ideographs
                    ch in '\u3400'..'\u34BF' || // CJK Extension A
                    ch in '\u3040'..'\u30FF' || // Hiragana / Katakana
                    ch in '\uAC00'..'\uD7AF'    // Hangul
            }
        }

        fun pickBestMatchingTranscript(
            candidates: List<String>,
            requestedLanguage: WordLanguage
        ): String? {
            val cleaned = candidates.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleaned.isEmpty()) return null
            // Reject accidental CJK/Chinese output when Bangla or English was explicitly requested
            val nonCjk = cleaned.filterNot { containsCjkCharacters(it) }
            if (nonCjk.isEmpty()) return null

            return if (requestedLanguage == WordLanguage.BN) {
                // Prefer candidates containing Bangla script if available, otherwise accept non-CJK (e.g. English words)
                nonCjk.firstOrNull { cand -> cand.any { it in '\u0980'..'\u09FF' } } ?: nonCjk.first()
            } else {
                nonCjk.first()
            }
        }
    }
}
