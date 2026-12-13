package com.example.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.data.WordLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

sealed interface VoiceTypingState {
    data object Idle : VoiceTypingState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceTypingState
    data object PermissionRequired : VoiceTypingState
    data class Error(val message: String) : VoiceTypingState
}

/**
 * Wraps Android's SpeechRecognizer for bilingual English (en-US) and Bangla (bn-BD) voice typing.
 * Dispatches all SpeechRecognizer operations onto the Android Main Looper, includes EXTRA_CALLING_PACKAGE
 * required by modern Android OEMs inside IME services, supports on-device fallback on API 31+,
 * and automatically retries with device default locale if bn-BD is unavailable.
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
        val localeTag = if (language == WordLanguage.BN) "bn-BD" else "en-US"
        runOnMain {
            startListeningInternal(localeTag = localeTag, allowLocaleFallback = true)
        }
    }

    private fun startListeningInternal(localeTag: String, allowLocaleFallback: Boolean) {
        stopListeningInternal()

        val recognizer = createBestSpeechRecognizer()
        if (recognizer == null) {
            _state.value = VoiceTypingState.Error(
                "এই ডিভাইসে ভয়েস সার্ভিস পাওয়া যায়নি। Google / Speech Services চালু আছে কিনা দেখুন।"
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
                    // Retry once with default locale if requested locale (e.g. bn-BD) isn't installed/supported
                    val isLanguageError = error == 12 || error == 13 || error == SpeechRecognizer.ERROR_CLIENT
                    if (allowLocaleFallback && isLanguageError) {
                        val fallbackLocale = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
                        if (!fallbackLocale.equals(localeTag, ignoreCase = true)) {
                            startListeningInternal(localeTag = fallbackLocale, allowLocaleFallback = false)
                            return
                        }
                    }

                    stopListeningInternal()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "মাইক্রোফোন অডিও সমস্যা হয়েছে — আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ভয়েস টাইপিংয়ের জন্য মাইক্রোফোন অনুমতি দিন"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "নেটওয়ার্ক সমস্যা — ইন্টারনেট চালু করে আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_NO_MATCH -> "কথা বোঝা যায়নি — মাইকে ট্যাপ করে আবার বলুন"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা শোনা যায়নি — আবার চেষ্টা করুন"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ভয়েস সার্ভিস ব্যস্ত — একটু পর আবার ট্যাপ করুন"
                        SpeechRecognizer.ERROR_SERVER -> "ভয়েস সার্ভার সমস্যা — আবার চেষ্টা করুন"
                        else -> "ভয়েস টাইপিং ব্যর্থ হয়েছে (কোড $error) — আবার চেষ্টা করুন"
                    }
                    _state.value = if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        VoiceTypingState.PermissionRequired
                    } else {
                        VoiceTypingState.Error(msg)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    stopListeningInternal()
                    _state.value = VoiceTypingState.Idle
                    if (best.isNotEmpty()) {
                        onFinalResult(best)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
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
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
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
        if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }.getOrNull()?.let { return it }
        }
        // Some OEMs return false from isRecognitionAvailable due to package visibility quirks even when creation works
        return runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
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
}
