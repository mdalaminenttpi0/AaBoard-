package com.example.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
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
 * Wraps Android's SpeechRecognizer for bilingual English (en-US) and Bangla (bn-BD) voice typing.
 * Must be created and controlled on the Android Main thread.
 */
class VoiceTypingManager(
    private val context: Context,
    private val onFinalResult: (String) -> Unit
) {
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
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = VoiceTypingState.Error("Speech recognition service unavailable on this device.")
            return
        }

        stopListeningInternal()

        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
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
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Network error during voice recognition"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — tap mic to try again"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                        else -> "Voice typing unavailable (code $error)"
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

            val localeTag = if (language == WordLanguage.BN) "bn-BD" else "en-US"
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            _state.value = VoiceTypingState.Listening()
            recognizer.startListening(intent)
        } catch (e: Exception) {
            _state.value = VoiceTypingState.Error(e.localizedMessage ?: "Failed to start voice typing")
        }
    }

    fun stopListening() {
        stopListeningInternal()
        _state.value = VoiceTypingState.Idle
    }

    fun dismissError() {
        if (_state.value is VoiceTypingState.Error || _state.value is VoiceTypingState.PermissionRequired) {
            _state.value = VoiceTypingState.Idle
        }
    }

    private fun stopListeningInternal() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    fun destroy() {
        stopListeningInternal()
    }
}
