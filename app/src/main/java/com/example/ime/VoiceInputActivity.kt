package com.example.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.WordLanguage

/**
 * Thread-safe bridge between translucent [VoiceInputActivity] and [BornoInputMethodService].
 * Handles both instant delivery (when the host app keeps InputConnection alive behind the
 * translucent dialog) and deferred delivery (when the host app rebinds InputConnection on resume).
 */
object VoiceInputBridge {
    private const val RESULT_TTL_MS = 30_000L

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var pendingText: String? = null
    private var pendingTimestampMs: Long = 0L
    private var launchTokenCounter: Long = 0L
    private var openedLaunchToken: Long = 0L
    private var directConsumer: ((String) -> Boolean)? = null
    private var fallbackTrigger: (() -> Unit)? = null

    fun setDirectConsumer(consumer: ((String) -> Boolean)?) {
        synchronized(lock) {
            directConsumer = consumer
        }
    }

    fun setFallbackTrigger(trigger: (() -> Unit)?) {
        synchronized(lock) {
            fallbackTrigger = trigger
        }
    }

    fun nextLaunchToken(): Long = synchronized(lock) {
        ++launchTokenCounter
    }

    fun markActivityOpened(token: Long) {
        synchronized(lock) {
            openedLaunchToken = token
        }
    }

    fun wasActivityOpened(token: Long): Boolean = synchronized(lock) {
        openedLaunchToken == token
    }

    fun deliverResult(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val dispatch = {
            val consumer = synchronized(lock) { directConsumer }
            val consumedImmediately = try {
                consumer?.invoke(cleaned) == true
            } catch (_: Exception) {
                false
            }
            if (!consumedImmediately) {
                synchronized(lock) {
                    pendingText = cleaned
                    pendingTimestampMs = System.currentTimeMillis()
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatch()
        } else {
            synchronized(lock) {
                pendingText = cleaned
                pendingTimestampMs = System.currentTimeMillis()
            }
            mainHandler.post {
                val pending = consumePendingResult() ?: return@post
                val consumer = synchronized(lock) { directConsumer }
                val consumed = try {
                    consumer?.invoke(pending) == true
                } catch (_: Exception) {
                    false
                }
                if (!consumed) {
                    synchronized(lock) {
                        pendingText = pending
                        pendingTimestampMs = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    fun deliverFallbackNeeded() {
        mainHandler.post {
            val trigger = synchronized(lock) { fallbackTrigger }
            trigger?.invoke()
        }
    }

    fun consumePendingResult(nowMillis: Long = System.currentTimeMillis()): String? {
        synchronized(lock) {
            val text = pendingText ?: return null
            val age = nowMillis - pendingTimestampMs
            pendingText = null
            pendingTimestampMs = 0L
            return if (age in 0L..RESULT_TTL_MS) text else null
        }
    }

    fun clear() {
        synchronized(lock) {
            pendingText = null
            pendingTimestampMs = 0L
            openedLaunchToken = 0L
        }
    }
}

/**
 * Translucent, zero-flicker Activity launched from [BornoInputMethodService] to invoke
 * Android's official [RecognizerIntent.ACTION_RECOGNIZE_SPEECH] voice dialog (preferring
 * Google App so Xiaomi/Oppo/Vivo/Huawei OEM Chinese background engines are bypassed completely).
 *
 * Uses `android:taskAffinity=""` and `android:excludeFromRecents="true"` in AndroidManifest.xml
 * so finishing immediately drops the user straight back into WhatsApp or whichever app they were
 * typing in without opening AA keyboard's Studio UI.
 */
class VoiceInputActivity : ComponentActivity() {

    private var requestedLanguage: WordLanguage = WordLanguage.BN

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                .orEmpty()
            val best = VoiceTypingManager.pickBestMatchingTranscript(matches, requestedLanguage)
            if (!best.isNullOrBlank()) {
                VoiceInputBridge.deliverResult(best)
            } else if (matches.any { VoiceTypingManager.containsCjkCharacters(it) }) {
                VoiceInputBridge.deliverFallbackNeeded()
            }
        }
        finishSilently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val token = intent?.getLongExtra(EXTRA_LAUNCH_TOKEN, 0L) ?: 0L
        if (token > 0L) {
            VoiceInputBridge.markActivityOpened(token)
        }

        val langName = intent?.getStringExtra(EXTRA_LANGUAGE_CODE) ?: WordLanguage.BN.name
        requestedLanguage = runCatching { WordLanguage.valueOf(langName) }.getOrDefault(WordLanguage.BN)

        val speechIntent = buildBestSpeechActivityIntent(this, requestedLanguage)
        if (speechIntent == null) {
            VoiceInputBridge.deliverFallbackNeeded()
            finishSilently()
            return
        }

        try {
            speechLauncher.launch(speechIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Primary speech activity launch failed; trying generic recognizer intent", e)
            try {
                speechLauncher.launch(buildRawSpeechIntent(packageName, requestedLanguage))
            } catch (e2: Exception) {
                Log.w(TAG, "Generic speech activity launch failed", e2)
                VoiceInputBridge.deliverFallbackNeeded()
                finishSilently()
            }
        }
    }

    private fun finishSilently() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val TAG = "VoiceInputActivity"
        const val EXTRA_LANGUAGE_CODE = "aa_voice_language"
        const val EXTRA_LAUNCH_TOKEN = "aa_voice_launch_token"

        private val PREFERRED_GOOGLE_VOICE_PACKAGES = listOf(
            "com.google.android.googlequicksearchbox",
            "com.google.android.tts"
        )

        fun createLaunchIntent(
            context: Context,
            language: WordLanguage,
            launchToken: Long
        ): Intent {
            return Intent(context, VoiceInputActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_LANGUAGE_CODE, language.name)
                putExtra(EXTRA_LAUNCH_TOKEN, launchToken)
            }
        }

        fun canResolveSpeechActivity(context: Context): Boolean {
            return buildBestSpeechActivityIntent(context, WordLanguage.EN) != null
        }

        fun buildRawSpeechIntent(packageName: String, language: WordLanguage): Intent {
            val localeTag = if (language == WordLanguage.BN) "bn-BD" else "en-US"
            val prompt = if (language == WordLanguage.BN) {
                "বাংলায় বলুন…"
            } else {
                "Speak in English…"
            }
            return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            }
        }

        /**
         * Builds a [RecognizerIntent.ACTION_RECOGNIZE_SPEECH] Intent targeting Google's voice search
         * Activity when installed (bypassing Xiaomi/Oppo/Vivo OEM Chinese voice dialogs), or falls
         * back to any installed system speech Activity.
         */
        fun buildBestSpeechActivityIntent(context: Context, language: WordLanguage): Intent? {
            val pm = context.packageManager
            val baseIntent = buildRawSpeechIntent(context.packageName, language)

            for (pkg in PREFERRED_GOOGLE_VOICE_PACKAGES) {
                val targeted = Intent(baseIntent).setPackage(pkg)
                if (resolvesToActivity(pm, targeted)) {
                    return targeted
                }
            }

            return if (resolvesToActivity(pm, baseIntent)) baseIntent else null
        }

        private fun resolvesToActivity(pm: PackageManager, intent: Intent): Boolean {
            return try {
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(intent, 0)
                }
                resolved?.activityInfo != null
            } catch (_: Exception) {
                false
            }
        }
    }
}
