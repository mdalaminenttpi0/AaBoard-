package com.example.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.data.BornoSyncRepository
import com.example.data.KeyboardLocalCache
import com.example.data.KeyboardSettings
import com.example.data.PresetKeyboardThemes
import com.example.data.WordLanguage
import com.example.data.ensureAppCheckForService
import com.example.engine.BackspaceDeletionHelper
import com.example.engine.FirebaseGeminiTranslator
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android System InputMethodService for AA keyboard.
 * Hosts Jetpack Compose BornoKeyboardView with full lifecycle/savedstate wiring,
 * real InputConnection integration, SpeechRecognizer voice typing, and Firestore dictionary save.
 */
class BornoInputMethodService : InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var cache: KeyboardLocalCache
    private lateinit var controller: KeyboardController
    private lateinit var voiceManager: VoiceTypingManager
    private var syncRepo: BornoSyncRepository? = null
    private var clipboardManager: ClipboardManager? = null
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureLatestClip()
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var voiceActivityFallbackRunnable: Runnable? = null

    private var lastImeEditMillis: Long = 0L

    private val imeTextTarget = object : KeyboardTextTarget {
        private val ic: InputConnection?
            get() = currentInputConnection

        override fun setComposing(text: String) {
            lastImeEditMillis = System.currentTimeMillis()
            ic?.setComposingText(text, 1)
        }

        override fun commitText(text: String) {
            lastImeEditMillis = System.currentTimeMillis()
            ic?.commitText(text, 1)
        }

        override fun finishComposing() {
            lastImeEditMillis = System.currentTimeMillis()
            ic?.finishComposingText()
        }

        override fun deleteBeforeCursor(count: Int) {
            val conn = ic ?: return
            if (count <= 0) return
            lastImeEditMillis = System.currentTimeMillis()
            val selected = conn.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                conn.commitText("", 1)
                return
            }
            if (count == 1) {
                val before = conn.getTextBeforeCursor(24, 0)?.toString().orEmpty()
                val delLen = BackspaceDeletionHelper.computeSingleDeleteLength(before)
                if (delLen > 0) {
                    val deleted = conn.deleteSurroundingText(delLen, 0)
                    if (!deleted) {
                        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
                    }
                } else {
                    conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                    conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
                }
            } else {
                conn.deleteSurroundingText(count, 0)
            }
        }

        override fun getCharBeforeCursor(): Char? {
            return ic?.getTextBeforeCursor(1, 0)?.firstOrNull()
        }

        override fun getTextBeforeCursor(count: Int): String {
            return ic?.getTextBeforeCursor(count, 0)?.toString().orEmpty()
        }

        override fun moveCursor(delta: Int) {
            val conn = ic ?: return
            conn.finishComposingText()
            val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            val steps = kotlin.math.abs(delta).coerceAtMost(12)
            repeat(steps) {
                conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }

        override fun performEnterAction() {
            val info = currentInputEditorInfo
            val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic?.performEditorAction(action)
            } else {
                ic?.commitText("\n", 1)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        ensureAppCheckForService(applicationContext)

        cache = KeyboardLocalCache.get(applicationContext)
        syncRepo = try {
            BornoSyncRepository(applicationContext)
        } catch (_: Exception) {
            null
        }

        val translator = FirebaseGeminiTranslator()
        controller = KeyboardController(
            cache = cache,
            targetProvider = { imeTextTarget },
            onSaveWordToCloud = { word, language ->
                saveLearnedWord(word, language)
            },
            onSettingsSaved = { updated ->
                saveSettingsToCloud(updated)
            },
            scope = serviceScope,
            translator = translator
        )

        voiceManager = VoiceTypingManager(applicationContext) { recognized ->
            controller.onVoiceResult(recognized)
        }

        VoiceInputBridge.setDirectConsumer { recognized ->
            if (currentInputConnection != null && isInputViewShown) {
                controller.onVoiceResult(recognized)
                true
            } else {
                false
            }
        }
        VoiceInputBridge.setFallbackTrigger {
            val lang = controller.uiState.value.activeLanguage
            startInlineVoiceOrRequestPermission(lang)
        }

        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboardManager?.addPrimaryClipChangedListener(clipChangedListener)
        captureLatestClip()
    }

    private fun startInlineVoiceOrRequestPermission(language: WordLanguage) {
        if (!voiceManager.hasMicPermission()) {
            voiceManager.startListening(language)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_REQUEST_MIC_PERMISSION, true)
            }
            runCatching { startActivity(intent) }
        } else {
            voiceManager.startListening(language)
        }
    }

    private fun launchVoiceTyping(language: WordLanguage) {
        voiceActivityFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        voiceActivityFallbackRunnable = null

        if (VoiceInputActivity.canResolveSpeechActivity(applicationContext)) {
            val token = VoiceInputBridge.nextLaunchToken()
            val launchIntent = VoiceInputActivity.createLaunchIntent(this, language, token)
            val launched = runCatching {
                startActivity(launchIntent)
                true
            }.getOrDefault(false)

            if (launched) {
                // If an OEM ROM (e.g., MIUI background popup restriction) silently blocked the activity,
                // automatically fall back to inline SpeechRecognizer after 1.4 seconds.
                val fallbackCheck = Runnable {
                    if (!VoiceInputBridge.wasActivityOpened(token)) {
                        startInlineVoiceOrRequestPermission(language)
                    }
                }
                voiceActivityFallbackRunnable = fallbackCheck
                mainHandler.postDelayed(fallbackCheck, 1_400L)
                return
            }
        }

        startInlineVoiceOrRequestPermission(language)
    }

    private fun consumePendingVoiceResultIfAny() {
        val pending = VoiceInputBridge.consumePendingResult() ?: return
        if (currentInputConnection != null) {
            controller.onVoiceResult(pending)
        } else {
            // Re-queue briefly if InputConnection is still binding
            VoiceInputBridge.deliverResult(pending)
        }
    }

    override fun onCreateInputView(): View {
        val decorView = window?.window?.decorView
        decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }

        return ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(this@BornoInputMethodService)
            setViewTreeViewModelStoreOwner(this@BornoInputMethodService)
            setViewTreeSavedStateRegistryOwner(this@BornoInputMethodService)
            setContent {
                val uiState by controller.uiState.collectAsState()
                val voiceState by voiceManager.state.collectAsState()
                val cachedSettings by cache.settings.collectAsState()
                val cachedCustomThemes by cache.customThemes.collectAsState()
                val cachedBackground by cache.backgroundConfig.collectAsState()
                val cachedErgonomics by cache.ergonomicsConfig.collectAsState()
                val cachedClipboard by cache.clipboardHistory.collectAsState()
                val cachedCustomPhrases by cache.customPhrases.collectAsState()
                LaunchedEffect(
                    cachedSettings,
                    cachedCustomThemes,
                    cachedBackground,
                    cachedErgonomics,
                    cachedClipboard,
                    cachedCustomPhrases
                ) {
                    controller.syncFromCache()
                }
                val palette = PresetKeyboardThemes.resolvePalette(cachedSettings, cachedCustomThemes)

                BornoKeyboardView(
                    uiState = uiState,
                    voiceState = voiceState,
                    palette = palette,
                    controller = controller,
                    applyNavigationInsets = true,
                    onVoiceTap = {
                        when (voiceState) {
                            is VoiceTypingState.Listening -> voiceManager.finishListening()
                            is VoiceTypingState.Transcribing -> voiceManager.stopListening()
                            else -> launchVoiceTyping(uiState.activeLanguage)
                        }
                    },
                    onRequestMicPermissionClick = {
                        val intent = Intent(this@BornoInputMethodService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(EXTRA_REQUEST_MIC_PERMISSION, true)
                        }
                        startActivity(intent)
                    },
                    onHideKeyboardClick = {
                        voiceManager.stopListening()
                        controller.resetSession()
                        requestHideSelf(0)
                    },
                    onOpenStudioThemesClick = {
                        val intent = Intent(this@BornoInputMethodService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(EXTRA_OPEN_THEMES_TAB, true)
                        }
                        startActivity(intent)
                    },
                    onCopyTranslatedText = { translated ->
                        clipboardManager?.setPrimaryClip(ClipData.newPlainText("AA keyboard Translation", translated))
                        cache.addClipboardText(translated)
                    }
                )
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        controller.syncFromCache()
        controller.resetSession()
        consumePendingVoiceResultIfAny()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        consumePendingVoiceResultIfAny()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val hasCandidates = candidatesStart != -1 && candidatesEnd != -1
        val cursorOutsideCandidates = hasCandidates &&
            (newSelStart < candidatesStart || newSelEnd > candidatesEnd || newSelStart != newSelEnd)
        val hasComposingInController = controller.uiState.value.composingRaw.isNotEmpty()
        val selectionMovedExternally = newSelStart != oldSelStart || newSelEnd != oldSelEnd

        if (cursorOutsideCandidates) {
            // Critical: clear the editor's stale composing span BEFORE clearing controller state.
            // Without finishComposingText(), typing in the middle of a sentence replaces the old
            // composing span at the right end and snaps the cursor back to the right.
            currentInputConnection?.finishComposingText()
            controller.onExternalSelectionChanged()
        } else if (hasComposingInController && newSelStart != newSelEnd) {
            currentInputConnection?.finishComposingText()
            controller.onExternalSelectionChanged()
        } else if (hasComposingInController && !hasCandidates &&
            System.currentTimeMillis() - lastImeEditMillis > 80L
        ) {
            currentInputConnection?.finishComposingText()
            controller.onExternalSelectionChanged()
        } else if (!hasComposingInController && !hasCandidates && selectionMovedExternally) {
            controller.onExternalSelectionChanged()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        voiceManager.stopListening()
        controller.resetSession()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    }

    override fun onDestroy() {
        voiceActivityFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        voiceActivityFallbackRunnable = null
        VoiceInputBridge.setDirectConsumer(null)
        VoiceInputBridge.setFallbackTrigger(null)
        clipboardManager?.removePrimaryClipChangedListener(clipChangedListener)
        voiceManager.destroy()
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    private fun captureLatestClip() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount > 0) {
                val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
                if (text.isNotBlank()) {
                    cache.addClipboardText(text)
                    controller.onClipboardCopied(text)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveLearnedWord(word: String, language: WordLanguage) {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        val repo = syncRepo
        if (uid == null || repo == null) {
            cache.addLocalDictionaryEntry(
                word = word,
                shortcut = "",
                language = language,
                emojiHint = ""
            )
            return
        }
        serviceScope.launch {
            repo.addDictionaryEntry(
                userId = uid,
                word = word,
                shortcut = "",
                language = language,
                emojiHint = ""
            )
        }
    }

    private fun saveSettingsToCloud(updated: KeyboardSettings) {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return
        val repo = syncRepo ?: return
        serviceScope.launch {
            repo.saveKeyboardSettings(uid, updated)
        }
    }

    companion object {
        const val EXTRA_REQUEST_MIC_PERMISSION = "extra_request_mic_permission"
        const val EXTRA_OPEN_THEMES_TAB = "extra_open_themes_tab"
    }
}
