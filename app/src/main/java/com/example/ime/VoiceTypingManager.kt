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
import androidx.core.content.ContextCompat
import com.example.data.WordLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceTypingState {
    data object Idle : VoiceTypingState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceTypingState
    data object PermissionRequired : VoiceTypingState
    data class Error(val message: String) : VoiceTypingState
}

/**
 * Wraps Android's SpeechRecognizer for accurate bilingual Bangla (bn-BD / bn-IN) and English (en-US) voice typing.
 * - Explicitly prefers Google Speech Recognition Services over OEM Chinese/regional engines (Xiaomi/Oppo/Vivo/etc.)
 *   that ignore EXTRA_LANGUAGE and transcribe Bangla/English as Chinese.
 * - Enforces EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE = true and EXTRA_PREFER_OFFLINE = false so bn-BD/en-US are honored.
 * - Filters out accidental CJK/Chinese transcripts when Bangla or English is requested.
 */
class VoiceTypingManager(
    private val context: Context,
    private val onFinalResult: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow<VoiceTypingState>(VoiceTypingState.Idle)
    val state: StateFlow<VoiceTypingState> = _state.asStateFlow()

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
        val localeQueue = if (language == WordLanguage.BN) {
            listOf("bn-BD", "bn-IN")
        } else {
            listOf("en-US", "en-GB")
        }
        runOnMain {
            startListeningInternal(
                requestedLanguage = language,
                localeQueue = localeQueue,
                attemptIndex = 0
            )
        }
    }

    private fun startListeningInternal(
        requestedLanguage: WordLanguage,
        localeQueue: List<String>,
        attemptIndex: Int
    ) {
        stopListeningInternal()

        val localeTag = localeQueue.getOrElse(attemptIndex) {
            if (requestedLanguage == WordLanguage.BN) "bn-BD" else "en-US"
        }

        val recognizer = createBestSpeechRecognizer()
        if (recognizer == null) {
            _state.value = VoiceTypingState.Error(
                "এই ডিভাইসে ভয়েস সার্ভিস পাওয়া যায়নি। Google Speech Services চালু আছে কিনা দেখুন।"
            )
            return
        }

        try {
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.value = VoiceTypingState.Listening()
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val current = _state.value
                    if (current is VoiceTypingState.Listening) {
                        _state.value = current.copy(rmsDb = rmsdB.coerceIn(0f, 12f))
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    // Retry with secondary Bangla/English locale (e.g. bn-BD -> bn-IN) if requested locale is unsupported
                    val isLanguageError = error == 12 || error == 13 || error == SpeechRecognizer.ERROR_CLIENT
                    if (isLanguageError && attemptIndex + 1 < localeQueue.size) {
                        startListeningInternal(
                            requestedLanguage = requestedLanguage,
                            localeQueue = localeQueue,
                            attemptIndex = attemptIndex + 1
                        )
                        return
                    }

                    stopListeningInternal()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "মাইক্রোফোন অডিও সমস্যা হয়েছে — আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ভয়েস টাইপিংয়ের জন্য মাইক্রোফোন অনুমতি দিন"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "নেটওয়ার্ক সমস্যা — ইন্টারনেট চালু করে আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_NO_MATCH -> "কথা বোঝা যায়নি — মাইকে ট্যাপ করে পরিষ্কারভাবে বলুন"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা শোনা যায়নি — আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ভয়েস সার্ভিস ব্যস্ত — একটু পর আবার ট্যাপ করুন"
                        SpeechRecognizer.ERROR_SERVER -> "ভয়েস সার্ভার সমস্যা — আবার চেষ্টা করুন"
                        else -> "ভয়েস টাইপিং ব্যর্থ হয়েছে (কোড $error) — Google Speech Services চালু আছে কিনা দেখুন"
                    }
                    _state.value = if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        VoiceTypingState.PermissionRequired
                    } else {
                        VoiceTypingState.Error(msg)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val best = pickBestMatchingTranscript(matches, requestedLanguage)
                    stopListeningInternal()
                    if (best != null) {
                        _state.value = VoiceTypingState.Idle
                        onFinalResult(best)
                    } else if (matches.any { containsCjkCharacters(it) }) {
                        _state.value = VoiceTypingState.Error(
                            "ডিভাইসের ডিফল্ট ভয়েস ইঞ্জিন অন্য ভাষা দিচ্ছে — ফোনের Settings > Voice Input থেকে Google সিলেক্ট করুন"
                        )
                    } else {
                        _state.value = VoiceTypingState.Idle
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        .orEmpty()
                    val partial = pickBestMatchingTranscript(matches, requestedLanguage).orEmpty()
                    val current = _state.value
                    if (current is VoiceTypingState.Listening && partial.isNotEmpty()) {
                        _state.value = current.copy(partialText = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
            }
            _state.value = VoiceTypingState.Listening()
            recognizer.startListening(intent)
        } catch (e: Exception) {
            stopListeningInternal()
            _state.value = VoiceTypingState.Error(
                e.localizedMessage ?: "ভয়েস টাইপিং চালু করা যায়নি"
            )
        }
    }

    private fun createBestSpeechRecognizer(): SpeechRecognizer? {
        val appContext = context.applicationContext
        // 1. Explicitly prefer Google's RecognitionService so OEM Chinese speech engines don't hijack bn-BD/en-US
        findPreferredGoogleRecognitionComponent(appContext)?.let { googleComponent ->
            runCatching {
                SpeechRecognizer.createSpeechRecognizer(appContext, googleComponent)
            }.getOrNull()?.let { return it }
        }
        // 2. Fall back to system default recognizer
        if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }.getOrNull()?.let { return it }
        }
        return runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
    }

    private fun findPreferredGoogleRecognitionComponent(appContext: Context): ComponentName? {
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
            val preferredPackages = listOf(
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
                "com.google.android.as"
            )
            for (pkg in preferredPackages) {
                val match = services.firstOrNull { it.serviceInfo?.packageName == pkg }
                if (match?.serviceInfo != null) {
                    return ComponentName(match.serviceInfo.packageName, match.serviceInfo.name)
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun stopListening() {
        runOnMain {
            stopListeningInternal()
            _state.value = VoiceTypingState.Idle
        }
    }

    fun dismissError() {
        if (_state.value is VoiceTypingState.Error || _state.value is VoiceTypingState.PermissionRequired) {
            _state.value = VoiceTypingState.Idle
        }
    }

    private fun stopListeningInternal() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    fun destroy() {
        runOnMain {
            stopListeningInternal()
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        fun containsCjkCharacters(text: String): Boolean {
            return text.any { ch ->
                ch in '\u4E00'..'\u9FFF' || // CJK Unified Ideographs
                    ch in '\u3400'..'\u4DBF' || // CJK Extension A
                    ch in '\u3040'..'\u30FF' || // Hiragana / Katakana
                    ch in '\uAC00'..'\uD7AF' // Hangul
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
