package com.example.engine

import android.util.Log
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

enum class TranslateLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String,
    val promptName: String
) {
    AUTO("auto", "Auto", "অটো", "Auto-detect"),
    BANGLA("bn", "Bangla", "বাংলা", "Bengali (Bangla)"),
    ENGLISH("en", "English", "English", "English"),
    ARABIC("ar", "Arabic", "العربية", "Arabic"),
    HINDI("hi", "Hindi", "हिन्दी", "Hindi"),
    URDU("ur", "Urdu", "اردو", "Urdu"),
    SPANISH("es", "Spanish", "Español", "Spanish"),
    FRENCH("fr", "French", "Français", "French"),
    JAPANESE("ja", "Japanese", "日本語", "Japanese");

    companion object {
        val targetLanguages: List<TranslateLanguage> = entries.filter { it != AUTO }
    }
}

sealed interface TranslateUiState {
    data object Idle : TranslateUiState
    data object Loading : TranslateUiState
    data class Streaming(val text: String) : TranslateUiState
    data class Success(val text: String) : TranslateUiState
    data class Error(val message: String) : TranslateUiState
}

interface GeminiTranslator {
    fun translateStream(
        sourceText: String,
        sourceLanguage: TranslateLanguage,
        targetLanguage: TranslateLanguage
    ): Flow<TranslateUiState>
}

class FirebaseGeminiTranslator : GeminiTranslator {

    private val sharedSystemInstruction = content {
        text(
            "You are a fast, accurate bilingual keyboard translator. " +
                "Translate the user's text faithfully into the requested target language. " +
                "Output ONLY the translated text itself — no quotes, no labels, no explanations, " +
                "no pronunciation guides, and no markdown formatting. " +
                "Preserve original emojis, punctuation style, and line breaks."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW or higher (MINIMAL fails HTTP 400).
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    override fun translateStream(
        sourceText: String,
        sourceLanguage: TranslateLanguage,
        targetLanguage: TranslateLanguage
    ): Flow<TranslateUiState> = flow {
        val trimmed = sourceText.trim()
        if (trimmed.isEmpty()) {
            emit(TranslateUiState.Idle)
            return@flow
        }

        val resolvedTarget = if (targetLanguage == TranslateLanguage.AUTO) {
            TranslateLanguage.BANGLA
        } else {
            targetLanguage
        }
        val prompt = buildTranslatePrompt(trimmed, sourceLanguage, resolvedTarget)

        emit(TranslateUiState.Loading)

        try {
            val translated = runWithFallback { model ->
                val accumulatedText = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulatedText.append(delta)
                        emit(TranslateUiState.Streaming(accumulatedText.toString()))
                    }
                }
                accumulatedText.toString().trim()
            }

            if (translated.isNotBlank()) {
                emit(TranslateUiState.Success(translated))
                return@flow
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Firebase AI translation timed out; trying direct HTTPS translation fallback", e)
            } else {
                throw e
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase AI translation failed (${e.javaClass.simpleName}: ${e.message}); trying HTTPS translation fallback", e)
        }

        // Real HTTPS translation fallback for sideloaded builds where Play Integrity / Debug App Check is unregistered
        val httpsResult = try {
            translateViaPublicHttps(
                text = trimmed,
                sourceLanguage = sourceLanguage,
                targetLanguage = resolvedTarget
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "HTTPS translation fallback failed", e)
            null
        }

        if (!httpsResult.isNullOrBlank()) {
            emit(TranslateUiState.Success(httpsResult))
        } else {
            emit(
                TranslateUiState.Error(
                    "অনুবাদ ব্যর্থ হয়েছে। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
                )
            )
        }
    }

    private suspend fun translateViaPublicHttps(
        text: String,
        sourceLanguage: TranslateLanguage,
        targetLanguage: TranslateLanguage
    ): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val sl = java.net.URLEncoder.encode(sourceLanguage.code, "UTF-8")
        val tl = java.net.URLEncoder.encode(targetLanguage.code, "UTF-8")
        val q = java.net.URLEncoder.encode(text, "UTF-8")
        val endpoint = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$q"
        val connection = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) {
                return@withContext null
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = org.json.JSONArray(body)
            val sentences = root.optJSONArray(0) ?: return@withContext null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val segment = sentences.optJSONArray(i)
                val part = segment?.optString(0).orEmpty()
                sb.append(part)
            }
            sb.toString().trim().takeIf { it.isNotEmpty() }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    companion object {
        private const val TAG = "GeminiTranslator"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun buildTranslatePrompt(
            text: String,
            sourceLanguage: TranslateLanguage,
            targetLanguage: TranslateLanguage
        ): String {
            val sourceClause = if (sourceLanguage == TranslateLanguage.AUTO) {
                "Auto-detect the source language"
            } else {
                "Source language: ${sourceLanguage.promptName}"
            }
            return "$sourceClause. Translate the following text into ${targetLanguage.promptName}:\n\n$text"
        }

        fun defaultTargetForKeyboardLanguage(lang: WordLanguage): TranslateLanguage {
            return if (lang == WordLanguage.BN) TranslateLanguage.ENGLISH else TranslateLanguage.BANGLA
        }
    }
}

private typealias WordLanguage = com.example.data.WordLanguage
