package com.example.ime

import com.example.data.BanglaMode
import com.example.data.ClipboardItem
import com.example.data.CustomTheme
import com.example.data.DictionaryEntry
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardErgonomicsConfig
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardLanguageOption
import com.example.data.KeyboardLocalCache
import com.example.data.KeyboardSettings
import com.example.data.OneHandedMode
import com.example.data.SuggestionCorrectionLevel
import com.example.data.WordLanguage
import com.example.engine.AiWriteMode
import com.example.engine.AssistantBarMode
import com.example.engine.AvroPhoneticEngine
import com.example.engine.BackspaceDeletionHelper
import com.example.engine.BijoyLayoutEngine
import com.example.engine.BilingualAutoCorrectEngine
import com.example.engine.EmojiSuggestionEngine
import com.example.engine.FirebaseGeminiTranslator
import com.example.engine.GeminiTranslator
import com.example.engine.QuickPasteSuggestion
import com.example.engine.SmartClipboardHelper
import com.example.engine.SmartTypingHelpers
import com.example.engine.TextStyleEngine
import com.example.engine.TranslateLanguage
import com.example.engine.TranslateUiState
import com.example.engine.WordSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ShiftState { OFF, ONCE, CAPS }
enum class KeyboardPanelMode { ALPHA, SYMBOLS, EMOJI, STYLES, HIDE_KEYS, CLIPBOARD, PHRASES, TRANSLATE }

interface KeyboardTextTarget {
    fun setComposing(text: String)
    fun commitText(text: String)
    fun finishComposing()
    fun deleteBeforeCursor(count: Int)
    fun getCharBeforeCursor(): Char?
    fun getTextBeforeCursor(count: Int): String
    fun moveCursor(delta: Int)
    fun performEnterAction()
}

data class KeyboardUiState(
    val activeLanguage: WordLanguage = WordLanguage.EN,
    val banglaMode: BanglaMode = BanglaMode.AVRO,
    val shiftState: ShiftState = ShiftState.OFF,
    val panelMode: KeyboardPanelMode = KeyboardPanelMode.ALPHA,
    val isTranslateBarOpen: Boolean = false,
    val composingRaw: String = "",
    val composingDisplay: String = "",
    val activeTextStyleId: String = TextStyleEngine.NORMAL_STYLE_ID,
    val wordSuggestions: List<WordSuggestion> = emptyList(),
    val emojiSuggestions: List<String> = emptyList(),
    val settings: KeyboardSettings = KeyboardSettings(),
    val customThemes: List<CustomTheme> = emptyList(),
    val hideConfig: KeyboardHideConfig = KeyboardHideConfig(),
    val backgroundConfig: KeyboardBackgroundConfig = KeyboardBackgroundConfig(),
    val ergonomicsConfig: KeyboardErgonomicsConfig = KeyboardErgonomicsConfig(),
    val clipboardItems: List<ClipboardItem> = emptyList(),
    val customPhrases: List<String> = emptyList(),
    val recentEmojis: List<String> = emptyList(),
    val quickPasteChip: QuickPasteSuggestion? = null,
    val undoDeletedText: String? = null,
    val assistantBarMode: AssistantBarMode = AssistantBarMode.TRANSLATE,
    val aiWriteMode: AiWriteMode = AiWriteMode.FIX_GRAMMAR,
    val translateSourceText: String = "",
    val translateSourceLanguage: TranslateLanguage = TranslateLanguage.AUTO,
    val translateTargetLanguage: TranslateLanguage = TranslateLanguage.BANGLA,
    val translateUiState: TranslateUiState = TranslateUiState.Idle,
    val translateCapturedCursorLength: Int = 0
)

/**
 * Shared stateful controller powering both BornoInputMethodService and the in-app Live Sandbox.
 * Handles English QWERTY, Bangla Avro Phonetic, বাংলিশ (Banglish EN+BN), Bangla Bijoy & Bijoy Classic layouts,
 * user-selectable language cycling, adjustable Suggestion/Auto-Correct intensity (Low/Medium/High),
 * 100 Unicode & visual font styles, full in-keyboard Settings, quick Number Row toggle, live inline Translate Bar, and Voice Typing.
 */
class KeyboardController(
    private val cache: KeyboardLocalCache,
    private val targetProvider: () -> KeyboardTextTarget?,
    private val onSaveWordToCloud: ((word: String, language: WordLanguage) -> Unit)? = null,
    private val onSettingsSaved: ((KeyboardSettings) -> Unit)? = null,
    private val scope: CoroutineScope? = null,
    private val translator: GeminiTranslator? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val _uiState = MutableStateFlow(
        KeyboardUiState(
            activeLanguage = cache.activeLanguage.value,
            banglaMode = cache.settings.value.safeBanglaMode(),
            activeTextStyleId = cache.activeTextStyleId.value,
            settings = cache.settings.value,
            customThemes = cache.customThemes.value,
            hideConfig = cache.hideConfig.value,
            backgroundConfig = cache.backgroundConfig.value,
            ergonomicsConfig = cache.ergonomicsConfig.value,
            clipboardItems = cache.clipboardHistory.value,
            customPhrases = cache.customPhrases.value,
            recentEmojis = cache.recentEmojis.value
        )
    )
    val uiState: StateFlow<KeyboardUiState> = _uiState.asStateFlow()

    private var previousWord: String? = null
    private var lastAutoCorrectedFrom: Pair<String, String>? = null
    private var lastDoubleSpacePunctuation: String? = null
    private var lastSpaceTapMillis: Long = 0L
    private val classicTokens = mutableListOf<String>()
    private var translateJob: Job? = null
    private var translateDebounceJob: Job? = null

    // Internal composing buffer used when the inline Live Translate bar is active so users can type directly into Translate
    private val translateBuffer = StringBuilder()
    private var translateComposingStart: Int = -1
    private var translateComposingEnd: Int = -1

    private val translateTextTarget = object : KeyboardTextTarget {
        override fun setComposing(text: String) {
            if (translateComposingStart >= 0 && translateComposingEnd >= translateComposingStart &&
                translateComposingEnd <= translateBuffer.length
            ) {
                translateBuffer.replace(translateComposingStart, translateComposingEnd, text)
                translateComposingEnd = translateComposingStart + text.length
            } else {
                translateComposingStart = translateBuffer.length
                translateBuffer.append(text)
                translateComposingEnd = translateBuffer.length
            }
            if (text.isEmpty()) {
                translateComposingStart = -1
                translateComposingEnd = -1
            }
            syncTranslateBufferToState(scheduleAutoTranslate = true)
        }

        override fun commitText(text: String) {
            if (translateComposingStart >= 0 && translateComposingEnd >= translateComposingStart &&
                translateComposingEnd <= translateBuffer.length
            ) {
                translateBuffer.replace(translateComposingStart, translateComposingEnd, text)
            } else {
                translateBuffer.append(text)
            }
            translateComposingStart = -1
            translateComposingEnd = -1
            syncTranslateBufferToState(scheduleAutoTranslate = true)
        }

        override fun finishComposing() {
            translateComposingStart = -1
            translateComposingEnd = -1
        }

        override fun deleteBeforeCursor(count: Int) {
            if (count <= 0 || translateBuffer.isEmpty()) return
            translateComposingStart = -1
            translateComposingEnd = -1
            val removeCount = if (count == 1) {
                BackspaceDeletionHelper.computeSingleDeleteLength(translateBuffer.toString())
                    .coerceAtLeast(1)
            } else {
                count
            }
            val start = (translateBuffer.length - removeCount).coerceAtLeast(0)
            translateBuffer.delete(start, translateBuffer.length)
            syncTranslateBufferToState(scheduleAutoTranslate = true)
        }

        override fun getCharBeforeCursor(): Char? = translateBuffer.lastOrNull()

        override fun getTextBeforeCursor(count: Int): String {
            if (translateBuffer.isEmpty() || count <= 0) return ""
            val start = (translateBuffer.length - count).coerceAtLeast(0)
            return translateBuffer.substring(start)
        }

        override fun moveCursor(delta: Int) {
            // Translate bar always edits at tail for smooth inline flow
        }

        override fun performEnterAction() {
            val state = _uiState.value
            val hasReadyResult = state.translateUiState is TranslateUiState.Success ||
                state.translateUiState is TranslateUiState.Streaming
            if (hasReadyResult) {
                applyTranslationToTarget(replaceCaptured = state.translateCapturedCursorLength > 0)
            } else if (state.translateSourceText.isNotBlank()) {
                runTranslation()
            }
        }
    }

    init {
        refreshSuggestions()
    }

    private fun activeTarget(): KeyboardTextTarget? {
        return if (_uiState.value.isTranslateBarOpen) translateTextTarget else targetProvider()
    }

    private fun syncTranslateBufferToState(scheduleAutoTranslate: Boolean) {
        val currentText = translateBuffer.toString()
        _uiState.update {
            it.copy(
                translateSourceText = currentText,
                translateUiState = if (currentText.isBlank()) TranslateUiState.Idle else it.translateUiState
            )
        }
        if (currentText.isBlank()) {
            translateDebounceJob?.cancel()
            translateJob?.cancel()
        } else if (scheduleAutoTranslate) {
            scheduleDebouncedTranslation()
        }
    }

    private fun scheduleDebouncedTranslation() {
        val activeScope = scope ?: return
        translateDebounceJob?.cancel()
        translateDebounceJob = activeScope.launch {
            delay(550L)
            if (_uiState.value.isTranslateBarOpen && _uiState.value.translateSourceText.isNotBlank()) {
                runTranslation()
            }
        }
    }

    private fun setTranslateBufferContent(text: String) {
        translateBuffer.clear()
        translateBuffer.append(text)
        translateComposingStart = -1
        translateComposingEnd = -1
    }

    fun syncFromCache() {
        val settings = cache.settings.value
        val customThemes = cache.customThemes.value
        val hideCfg = cache.hideConfig.value
        val bgCfg = cache.backgroundConfig.value
        val ergoCfg = cache.ergonomicsConfig.value
        val clips = cache.clipboardHistory.value
        _uiState.update {
            it.copy(
                activeLanguage = cache.activeLanguage.value,
                banglaMode = settings.safeBanglaMode(),
                activeTextStyleId = cache.activeTextStyleId.value,
                settings = settings,
                customThemes = customThemes,
                hideConfig = hideCfg,
                backgroundConfig = bgCfg,
                ergonomicsConfig = ergoCfg,
                clipboardItems = clips,
                customPhrases = cache.customPhrases.value,
                recentEmojis = cache.recentEmojis.value
            )
        }
        refreshSuggestions()
    }

    fun updateSettings(transform: (KeyboardSettings) -> KeyboardSettings) {
        val updated = transform(cache.settings.value)
        cache.updateSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                banglaMode = updated.safeBanglaMode()
            )
        }
        onSettingsSaved?.invoke(updated)
        refreshSuggestions()
    }

    fun applyTheme(themeId: String, cornerRadiusDp: Int? = null) {
        updateSettings { prev ->
            prev.copy(
                themeId = themeId,
                keyCornerRadiusDp = (cornerRadiusDp?.toLong() ?: prev.keyCornerRadiusDp).coerceIn(2L, 22L)
            )
        }
    }

    fun updateBackgroundConfig(transform: (KeyboardBackgroundConfig) -> KeyboardBackgroundConfig) {
        val updated = transform(cache.backgroundConfig.value)
        cache.updateBackgroundConfig(updated)
        _uiState.update { it.copy(backgroundConfig = cache.backgroundConfig.value) }
    }

    fun removeBackgroundImage() {
        cache.clearBackgroundImage()
        _uiState.update { it.copy(backgroundConfig = cache.backgroundConfig.value) }
    }

    fun setLanguage(language: WordLanguage) {
        if (_uiState.value.activeLanguage == language) return
        commitCurrentComposingIfAny()
        classicTokens.clear()
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        cache.setActiveLanguage(language)
        _uiState.update {
            it.copy(
                activeLanguage = language,
                shiftState = ShiftState.OFF
            )
        }
        refreshSuggestions()
    }

    fun resetAllSettings() {
        cache.resetHideConfig()
        val defaultErgo = KeyboardErgonomicsConfig()
        cache.updateErgonomicsConfig(defaultErgo)
        val resetBg = cache.backgroundConfig.value.copy(
            animationType = com.example.data.KeyboardBackgroundAnimation.NONE,
            animationIntensity = 0.78f
        )
        cache.updateBackgroundConfig(resetBg)
        val resetSettings = KeyboardSettings(userId = cache.settings.value.userId)
        cache.updateSettings(resetSettings)
        _uiState.update {
            it.copy(
                settings = resetSettings,
                banglaMode = resetSettings.safeBanglaMode(),
                hideConfig = KeyboardHideConfig(),
                backgroundConfig = resetBg,
                ergonomicsConfig = defaultErgo
            )
        }
        onSettingsSaved?.invoke(resetSettings)
        refreshSuggestions()
    }

    fun updateErgonomicsConfig(transform: (KeyboardErgonomicsConfig) -> KeyboardErgonomicsConfig) {
        val updated = transform(cache.ergonomicsConfig.value)
        cache.updateErgonomicsConfig(updated)
        val saved = cache.ergonomicsConfig.value
        _uiState.update { it.copy(ergonomicsConfig = saved) }
        refreshSuggestions()
    }

    /**
     * Toggles whether a language/layout option is enabled in the user's chosen keyboard languages.
     * Always keeps at least 1 language enabled; if the currently active language is disabled,
     * switches immediately to the first remaining enabled language.
     */
    fun toggleEnabledLanguage(option: KeyboardLanguageOption) {
        val currentState = _uiState.value
        val currentEnabled = currentState.ergonomicsConfig.enabledLanguages
            .ifEmpty { KeyboardLanguageOption.entries }
        val nextEnabled = if (option in currentEnabled) {
            if (currentEnabled.size <= 1) return
            currentEnabled.filterNot { it == option }
        } else {
            KeyboardLanguageOption.entries.filter { it in currentEnabled || it == option }
        }
        updateErgonomicsConfig { it.copy(enabledLanguages = nextEnabled) }
        if (option !in nextEnabled && option.matches(currentState.activeLanguage, currentState.banglaMode)) {
            selectLanguageOption(nextEnabled.first(), stayInPanel = true)
        }
    }

    fun selectLanguageOption(option: KeyboardLanguageOption, stayInPanel: Boolean = false) {
        commitCurrentComposingIfAny()
        classicTokens.clear()
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        val nextLang = option.language
        val updatedSettings = if (option.banglaMode != null && cache.settings.value.banglaMode != option.banglaMode.name) {
            cache.settings.value.copy(banglaMode = option.banglaMode.name).also {
                cache.updateSettings(it)
                onSettingsSaved?.invoke(it)
            }
        } else {
            cache.settings.value
        }
        cache.setActiveLanguage(nextLang)
        _uiState.update {
            it.copy(
                activeLanguage = nextLang,
                banglaMode = updatedSettings.safeBanglaMode(),
                settings = updatedSettings,
                shiftState = ShiftState.OFF,
                panelMode = if (stayInPanel) it.panelMode else KeyboardPanelMode.ALPHA
            )
        }
        refreshSuggestions()
    }

    fun setSuggestionLevel(level: SuggestionCorrectionLevel) {
        updateErgonomicsConfig { it.copy(suggestionLevel = level) }
    }

    fun setOneHandedMode(mode: OneHandedMode) {
        updateErgonomicsConfig { it.copy(oneHandedMode = mode) }
    }

    fun toggleNumberRow() {
        updateHideConfig { it.copy(hideNumberRow = !it.hideNumberRow) }
    }

    fun onClipboardItemPaste(item: ClipboardItem) {
        val target = activeTarget() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        target.commitText(item.text)
        previousWord = item.text.trim().split(Regex("\\s+")).lastOrNull()
        _uiState.update { it.copy(undoDeletedText = null, quickPasteChip = null) }
        refreshSuggestions()
    }

    fun onClipboardCopied(rawText: String, nowMillis: Long = System.currentTimeMillis()) {
        val suggestion = SmartClipboardHelper.buildQuickPaste(rawText, nowMillis) ?: return
        _uiState.update {
            it.copy(
                clipboardItems = cache.clipboardHistory.value,
                quickPasteChip = suggestion
            )
        }
    }

    fun onQuickPasteChipTap() {
        val chip = _uiState.value.quickPasteChip ?: return
        val target = activeTarget() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        target.commitText(chip.pasteText)
        previousWord = chip.pasteText.trim().split(Regex("\\s+")).lastOrNull()
        _uiState.update { it.copy(quickPasteChip = null, undoDeletedText = null) }
        refreshSuggestions()
    }

    fun dismissQuickPasteChip() {
        _uiState.update { it.copy(quickPasteChip = null) }
    }

    fun onQuickPhraseTap(phrase: String) {
        val target = activeTarget() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        val tail = phrase.lastOrNull()
        val needsSpace = tail != null && (tail.isLetterOrDigit() || tail in '\u0980'..'\u09FF')
        val toCommit = if (needsSpace) "$phrase " else phrase
        target.commitText(toCommit)
        previousWord = phrase.trim().split(Regex("\\s+")).lastOrNull()
        _uiState.update { it.copy(undoDeletedText = null) }
        refreshSuggestions()
    }

    fun saveCustomPhrase(rawPhrase: String): Boolean {
        val added = cache.addCustomPhrase(rawPhrase)
        if (added) {
            _uiState.update { it.copy(customPhrases = cache.customPhrases.value) }
        }
        return added
    }

    fun saveClipboardAsQuickPhrase(): Boolean {
        val latest = cache.clipboardHistory.value
            .maxByOrNull { it.timestampMillis }
            ?.text
            .orEmpty()
        return saveCustomPhrase(latest)
    }

    fun deleteCustomPhrase(phrase: String) {
        cache.deleteCustomPhrase(phrase)
        _uiState.update { it.copy(customPhrases = cache.customPhrases.value) }
    }

    fun onDeleteWordSwipe() {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L

        if (state.composingRaw.isNotEmpty()) {
            val deleted = state.composingDisplay.ifEmpty { state.composingRaw }
            classicTokens.clear()
            target.setComposing("")
            target.finishComposing()
            _uiState.update {
                it.copy(
                    composingRaw = "",
                    composingDisplay = "",
                    undoDeletedText = deleted
                )
            }
            refreshSuggestions()
            return
        }

        val before = target.getTextBeforeCursor(48)
        if (before.isEmpty()) return

        var idx = before.length
        while (idx > 0 && before[idx - 1] == ' ') {
            idx--
        }
        if (idx > 0 && before[idx - 1] == '\n') {
            idx--
        } else {
            while (idx > 0 && !before[idx - 1].isWhitespace()) {
                idx--
            }
        }
        val deleteCount = before.length - idx
        if (deleteCount > 0) {
            val deletedSlice = before.substring(idx)
            target.deleteBeforeCursor(deleteCount)
            _uiState.update { it.copy(undoDeletedText = deletedSlice) }
            refreshSuggestions()
        }
    }

    fun onUndoSwipeDelete() {
        val target = activeTarget() ?: return
        val deleted = _uiState.value.undoDeletedText ?: return
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        target.commitText(deleted)
        _uiState.update { it.copy(undoDeletedText = null) }
        refreshSuggestions()
    }

    fun toggleClipboardPin(itemId: String) {
        cache.toggleClipboardPin(itemId)
        _uiState.update { it.copy(clipboardItems = cache.clipboardHistory.value) }
    }

    fun deleteClipboardItem(itemId: String) {
        cache.deleteClipboardItem(itemId)
        _uiState.update { it.copy(clipboardItems = cache.clipboardHistory.value) }
    }

    fun clearUnpinnedClipboard() {
        cache.clearUnpinnedClipboard()
        _uiState.update { it.copy(clipboardItems = cache.clipboardHistory.value) }
    }

    fun onCursorGlide(steps: Int) {
        if (steps == 0) return
        val target = activeTarget() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        target.moveCursor(steps)
    }

    fun updateHideConfig(transform: (KeyboardHideConfig) -> KeyboardHideConfig) {
        val updatedHide = transform(cache.hideConfig.value)
        cache.updateHideConfig(updatedHide)
        val emojiEnabledChanged = cache.settings.value.emojiSuggestionsEnabled != !updatedHide.hideQuickEmojiBar
        val updatedSettings = if (emojiEnabledChanged) {
            cache.settings.value.copy(emojiSuggestionsEnabled = !updatedHide.hideQuickEmojiBar).also {
                cache.updateSettings(it)
            }
        } else {
            cache.settings.value
        }
        _uiState.update {
            it.copy(
                hideConfig = updatedHide,
                settings = updatedSettings
            )
        }
        if (emojiEnabledChanged) {
            onSettingsSaved?.invoke(updatedSettings)
        }
        refreshSuggestions()
    }

    fun resetHideConfig() {
        cache.resetHideConfig()
        val updatedSettings = cache.settings.value.copy(emojiSuggestionsEnabled = false)
        cache.updateSettings(updatedSettings)
        _uiState.update {
            it.copy(
                hideConfig = KeyboardHideConfig(),
                settings = updatedSettings
            )
        }
        onSettingsSaved?.invoke(updatedSettings)
        refreshSuggestions()
    }

    fun setActiveTextStyle(styleId: String) {
        cache.setActiveTextStyle(styleId)
        val state = _uiState.value
        val updatedComposing = if (state.composingRaw.isNotEmpty()) {
            val base = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)
            applyLivePerCharStyle(base, styleId)
        } else {
            ""
        }
        if (updatedComposing.isNotEmpty()) {
            activeTarget()?.setComposing(updatedComposing)
        }
        _uiState.update {
            it.copy(
                activeTextStyleId = styleId,
                composingDisplay = updatedComposing
            )
        }
    }

    fun toggleLanguage() {
        commitCurrentComposingIfAny()
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        val nextLang = if (_uiState.value.activeLanguage == WordLanguage.EN) {
            WordLanguage.BN
        } else {
            WordLanguage.EN
        }
        cache.setActiveLanguage(nextLang)
        _uiState.update {
            it.copy(
                activeLanguage = nextLang,
                shiftState = ShiftState.OFF,
                panelMode = KeyboardPanelMode.ALPHA
            )
        }
        refreshSuggestions()
    }

    /**
     * Cycles strictly through the user's chosen keyboard languages on each tap of the bottom Language (🌐) key.
     * Defaults to: English -> Avro -> বাংলিশ -> বিজয় -> বিজয় Classic -> English, or any custom subset chosen by the user.
     */
    fun cycleLanguageMode() {
        val state = _uiState.value
        val enabled = state.ergonomicsConfig.enabledLanguages
            .ifEmpty { KeyboardLanguageOption.entries }
        val currentIdx = enabled.indexOfFirst { it.matches(state.activeLanguage, state.banglaMode) }
        val nextOption = if (currentIdx >= 0) {
            enabled[(currentIdx + 1) % enabled.size]
        } else {
            enabled.first()
        }
        selectLanguageOption(nextOption, stayInPanel = false)
    }

    fun toggleBanglaMode() {
        val nextMode = when (_uiState.value.banglaMode) {
            BanglaMode.AVRO -> BanglaMode.AVRO_EN_BN
            BanglaMode.AVRO_EN_BN -> BanglaMode.BIJOY
            BanglaMode.BIJOY -> BanglaMode.BIJOY_CLASSIC
            BanglaMode.BIJOY_CLASSIC -> BanglaMode.AVRO
        }
        selectBanglaMode(nextMode)
    }

    fun selectBanglaMode(mode: BanglaMode, stayInPanel: Boolean = false) {
        commitCurrentComposingIfAny()
        classicTokens.clear()
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        val updatedSettings = cache.settings.value.copy(banglaMode = mode.name)
        cache.updateSettings(updatedSettings)
        cache.setActiveLanguage(WordLanguage.BN)
        _uiState.update {
            it.copy(
                banglaMode = mode,
                settings = updatedSettings,
                activeLanguage = WordLanguage.BN,
                shiftState = ShiftState.OFF,
                panelMode = if (stayInPanel) it.panelMode else KeyboardPanelMode.ALPHA
            )
        }
        onSettingsSaved?.invoke(updatedSettings)
        refreshSuggestions()
    }

    fun toggleShift() {
        val state = _uiState.value
        // Smart live word case-cycle: tapping Shift while composing an English word cycles hello -> Hello -> HELLO -> hello
        if (state.activeLanguage == WordLanguage.EN &&
            state.composingRaw.isNotEmpty() &&
            !state.composingRaw.startsWith("/")
        ) {
            val cycled = SmartTypingHelpers.cycleWordCase(state.composingRaw)
            if (cycled != state.composingRaw) {
                val styled = applyLivePerCharStyle(cycled, state.activeTextStyleId)
                activeTarget()?.setComposing(styled)
                _uiState.update {
                    it.copy(
                        composingRaw = cycled,
                        composingDisplay = styled,
                        shiftState = ShiftState.OFF
                    )
                }
                refreshSuggestions()
                return
            }
        }
        _uiState.update { current ->
            val next = when (current.shiftState) {
                ShiftState.OFF -> ShiftState.ONCE
                ShiftState.ONCE -> ShiftState.CAPS
                ShiftState.CAPS -> ShiftState.OFF
            }
            current.copy(shiftState = next)
        }
    }

    fun setPanelMode(mode: KeyboardPanelMode) {
        if (mode == KeyboardPanelMode.TRANSLATE) {
            if (!_uiState.value.isTranslateBarOpen) {
                toggleTranslatePanel()
            }
            return
        }
        _uiState.update { it.copy(panelMode = mode) }
    }

    fun closeTranslateBar() {
        commitCurrentComposingIfAny()
        translateDebounceJob?.cancel()
        translateJob?.cancel()
        _uiState.update {
            it.copy(
                isTranslateBarOpen = false,
                panelMode = if (it.panelMode == KeyboardPanelMode.TRANSLATE) KeyboardPanelMode.ALPHA else it.panelMode
            )
        }
        refreshSuggestions()
    }

    fun toggleTranslatePanel() {
        val state = _uiState.value
        if (state.isTranslateBarOpen || state.panelMode == KeyboardPanelMode.TRANSLATE) {
            closeTranslateBar()
            return
        }
        val defaultTarget = FirebaseGeminiTranslator.defaultTargetForKeyboardLanguage(state.activeLanguage)
        commitCurrentComposingIfAny()
        val rawBefore = targetProvider()?.getTextBeforeCursor(400).orEmpty()
        val capturedSlice = rawBefore.trimStart()
        val shouldUseCaptured = capturedSlice.isNotBlank()
        val initialSource = if (shouldUseCaptured) capturedSlice else state.translateSourceText
        setTranslateBufferContent(initialSource)
        _uiState.update {
            it.copy(
                isTranslateBarOpen = true,
                panelMode = KeyboardPanelMode.ALPHA,
                translateTargetLanguage = if (it.translateSourceText.isBlank()) defaultTarget else it.translateTargetLanguage,
                translateSourceText = initialSource,
                translateCapturedCursorLength = if (shouldUseCaptured) rawBefore.length else 0,
                translateUiState = if (initialSource.isNotBlank()) it.translateUiState else TranslateUiState.Idle
            )
        }
        if (initialSource.isNotBlank()) {
            runTranslation()
        }
    }

    fun grabEditorTextForTranslate() {
        // Commit into editor first if translate bar wasn't open, or finish any composing inside translate bar
        commitCurrentComposingIfAny()
        val rawBefore = targetProvider()?.getTextBeforeCursor(400).orEmpty()
        val capturedSlice = rawBefore.trimStart()
        if (capturedSlice.isBlank()) {
            setTranslateBufferContent("")
            _uiState.update {
                it.copy(
                    translateSourceText = "",
                    translateCapturedCursorLength = 0,
                    translateUiState = TranslateUiState.Error("এডিটরে কোনো লেখা পাওয়া যায়নি। সরাসরি কীবোর্ডে লিখুন বা পেস্ট করুন।")
                )
            }
            return
        }
        setTranslateBufferContent(capturedSlice)
        _uiState.update {
            it.copy(
                translateSourceText = capturedSlice,
                translateCapturedCursorLength = rawBefore.length
            )
        }
        runTranslation()
    }

    fun useTextForTranslate(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        setTranslateBufferContent(cleaned)
        _uiState.update {
            it.copy(
                translateSourceText = cleaned,
                translateCapturedCursorLength = 0
            )
        }
        runTranslation()
    }

    fun clearTranslate() {
        translateDebounceJob?.cancel()
        translateJob?.cancel()
        classicTokens.clear()
        setTranslateBufferContent("")
        _uiState.update {
            it.copy(
                composingRaw = "",
                composingDisplay = "",
                translateSourceText = "",
                translateCapturedCursorLength = 0,
                translateUiState = TranslateUiState.Idle
            )
        }
        refreshSuggestions()
    }

    fun setTranslateSourceLanguage(lang: TranslateLanguage) {
        val current = _uiState.value
        val nextTarget = if (lang != TranslateLanguage.AUTO && lang == current.translateTargetLanguage) {
            if (lang == TranslateLanguage.BANGLA) TranslateLanguage.ENGLISH else TranslateLanguage.BANGLA
        } else {
            current.translateTargetLanguage
        }
        _uiState.update {
            it.copy(
                translateSourceLanguage = lang,
                translateTargetLanguage = nextTarget
            )
        }
        if (_uiState.value.translateSourceText.isNotBlank()) {
            runTranslation()
        }
    }

    fun setTranslateTargetLanguage(lang: TranslateLanguage) {
        if (lang == TranslateLanguage.AUTO) return
        val current = _uiState.value
        val nextSource = if (lang == current.translateSourceLanguage) {
            TranslateLanguage.AUTO
        } else {
            current.translateSourceLanguage
        }
        _uiState.update {
            it.copy(
                translateSourceLanguage = nextSource,
                translateTargetLanguage = lang
            )
        }
        if (_uiState.value.translateSourceText.isNotBlank()) {
            runTranslation()
        }
    }

    fun swapTranslateLanguages() {
        val current = _uiState.value
        val (newSource, newTarget) = if (current.translateSourceLanguage == TranslateLanguage.AUTO) {
            if (current.translateTargetLanguage == TranslateLanguage.BANGLA) {
                TranslateLanguage.BANGLA to TranslateLanguage.ENGLISH
            } else {
                current.translateTargetLanguage to TranslateLanguage.BANGLA
            }
        } else {
            current.translateTargetLanguage to current.translateSourceLanguage
        }
        val currentOutput = when (val ui = current.translateUiState) {
            is TranslateUiState.Success -> ui.text
            else -> null
        }
        val nextSourceText = currentOutput ?: current.translateSourceText
        setTranslateBufferContent(nextSourceText)
        _uiState.update {
            it.copy(
                translateSourceLanguage = newSource,
                translateTargetLanguage = newTarget,
                translateSourceText = nextSourceText,
                translateCapturedCursorLength = if (currentOutput != null) 0 else it.translateCapturedCursorLength
            )
        }
        if (_uiState.value.translateSourceText.isNotBlank()) {
            runTranslation()
        }
    }

    fun setAssistantBarMode(mode: AssistantBarMode) {
        if (_uiState.value.assistantBarMode == mode) return
        _uiState.update { it.copy(assistantBarMode = mode) }
        if (_uiState.value.translateSourceText.isNotBlank()) {
            runTranslation()
        }
    }

    fun selectAiWriteMode(mode: AiWriteMode) {
        _uiState.update {
            it.copy(
                assistantBarMode = AssistantBarMode.AI_WRITE,
                aiWriteMode = mode
            )
        }
        if (_uiState.value.translateSourceText.isNotBlank()) {
            runTranslation()
        }
    }

    fun runTranslation() {
        val activeTranslator = translator
        val activeScope = scope
        val state = _uiState.value
        if (state.translateSourceText.isBlank()) {
            _uiState.update { it.copy(translateUiState = TranslateUiState.Idle) }
            return
        }
        if (activeTranslator == null || activeScope == null) {
            _uiState.update {
                it.copy(
                    translateUiState = TranslateUiState.Error("AI service unavailable in this context.")
                )
            }
            return
        }
        translateDebounceJob?.cancel()
        translateJob?.cancel()
        translateJob = activeScope.launch {
            val streamFlow = when (state.assistantBarMode) {
                AssistantBarMode.AI_WRITE -> activeTranslator.rewriteStream(
                    sourceText = state.translateSourceText,
                    mode = state.aiWriteMode
                )
                AssistantBarMode.TRANSLATE -> activeTranslator.translateStream(
                    sourceText = state.translateSourceText,
                    sourceLanguage = state.translateSourceLanguage,
                    targetLanguage = state.translateTargetLanguage
                )
            }
            streamFlow.collect { resultState ->
                _uiState.update { it.copy(translateUiState = resultState) }
            }
        }
    }

    fun applyTranslationToTarget(replaceCaptured: Boolean): Boolean {
        val editorTarget = targetProvider() ?: return false
        val state = _uiState.value
        val translated = when (val tState = state.translateUiState) {
            is TranslateUiState.Success -> tState.text.trim()
            is TranslateUiState.Streaming -> tState.text.trim()
            else -> ""
        }
        if (translated.isEmpty()) return false

        translateDebounceJob?.cancel()
        translateJob?.cancel()
        classicTokens.clear()
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        if (replaceCaptured && state.translateCapturedCursorLength > 0) {
            editorTarget.deleteBeforeCursor(state.translateCapturedCursorLength)
        }
        val toCommit = if (replaceCaptured) translated else "$translated "
        editorTarget.commitText(toCommit)
        previousWord = translated.split(Regex("\\s+")).lastOrNull()
        setTranslateBufferContent("")
        _uiState.update {
            it.copy(
                composingRaw = "",
                composingDisplay = "",
                translateSourceText = "",
                translateUiState = TranslateUiState.Idle,
                translateCapturedCursorLength = 0,
                isTranslateBarOpen = false,
                panelMode = KeyboardPanelMode.ALPHA
            )
        }
        refreshSuggestions()
        return true
    }

    fun onKeyChar(ch: Char) {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        if (state.undoDeletedText != null) {
            _uiState.update { it.copy(undoDeletedText = null) }
        }

        when (state.activeLanguage) {
            WordLanguage.EN -> {
                val actualChar = if (state.shiftState != ShiftState.OFF) ch.uppercaseChar() else ch.lowercaseChar()
                val isSlashStart = actualChar == '/' && state.composingRaw.isEmpty()
                if (actualChar.isLetter() || actualChar == '\'' || isSlashStart) {
                    if (state.composingRaw.isEmpty() && actualChar.isLetter()) {
                        maybeInsertAutoSpaceAfterPunctuation(target, state)
                    }
                    val nextRaw = state.composingRaw + actualChar
                    val styled = applyLivePerCharStyle(nextRaw, state.activeTextStyleId)
                    target.setComposing(styled)
                    _uiState.update {
                        it.copy(
                            composingRaw = nextRaw,
                            composingDisplay = styled,
                            shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState
                        )
                    }
                    refreshSuggestions()
                } else {
                    commitWithPossibleAutoCorrect(target, trailingChar = actualChar.toString())
                }
            }

            WordLanguage.BN -> {
                val isAvroLike = state.banglaMode == BanglaMode.AVRO || state.banglaMode == BanglaMode.AVRO_EN_BN
                if (isAvroLike) {
                    val actualChar = if (state.shiftState != ShiftState.OFF) ch.uppercaseChar() else ch.lowercaseChar()
                    val isSlashStart = actualChar == '/' && state.composingRaw.isEmpty()
                    if (actualChar.isLetter() || actualChar == '^' || actualChar == ':' || actualChar == '`' || isSlashStart) {
                        if (state.composingRaw.isEmpty() && actualChar.isLetter()) {
                            maybeInsertAutoSpaceAfterPunctuation(target, state)
                        }
                        val nextRaw = state.composingRaw + actualChar
                        val baseDisplay = computeBaseDisplay(nextRaw, WordLanguage.BN, state.banglaMode)
                        val styled = applyLivePerCharStyle(baseDisplay, state.activeTextStyleId)
                        target.setComposing(styled)
                        _uiState.update {
                            it.copy(
                                composingRaw = nextRaw,
                                composingDisplay = styled,
                                shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState
                            )
                        }
                        refreshSuggestions()
                    } else {
                        val suffix = if (actualChar == '.') "।" else actualChar.toString()
                        commitWithPossibleAutoCorrect(target, trailingChar = suffix)
                    }
                } else {
                    if (ch.isDigit()) {
                        val mapped = BijoyLayoutEngine.normalMap[ch] ?: ch.toString()
                        commitCurrentComposingIfAny()
                        target.commitText(applyLivePerCharStyle(mapped, state.activeTextStyleId))
                        refreshSuggestions()
                    } else {
                        val actualChar = if (state.shiftState != ShiftState.OFF) ch.uppercaseChar() else ch.lowercaseChar()
                        val mappedGlyph = BijoyLayoutEngine.normalMap[actualChar] ?: BijoyLayoutEngine.shiftMap[actualChar]
                        if (mappedGlyph != null) {
                            onBijoyGlyph(mappedGlyph)
                        } else {
                            commitCurrentComposingIfAny()
                            target.commitText(applyLivePerCharStyle(actualChar.toString(), state.activeTextStyleId))
                            refreshSuggestions()
                        }
                    }
                }
            }
        }
    }

    fun onBijoyGlyph(glyph: String) {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        if (state.undoDeletedText != null) {
            _uiState.update { it.copy(undoDeletedText = null) }
        }

        if (state.composingRaw.isEmpty() && glyph != "।" && glyph.any { it in '\u0980'..'\u09FF' && it !in '০'..'৯' }) {
            maybeInsertAutoSpaceAfterPunctuation(target, state)
        }

        if (state.banglaMode == BanglaMode.BIJOY_CLASSIC) {
            if (glyph == "।" || (glyph.length == 1 && glyph[0] in '০'..'৯')) {
                commitCurrentComposingIfAny()
                target.commitText(applyLivePerCharStyle(glyph, state.activeTextStyleId))
                _uiState.update {
                    it.copy(shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState)
                }
                refreshSuggestions()
                return
            }

            classicTokens.add(glyph)
            val nextRaw = classicTokens.joinToString("")
            val baseUnicode = BijoyLayoutEngine.classicTokensToUnicode(classicTokens)
            val styled = applyLivePerCharStyle(baseUnicode, state.activeTextStyleId)
            target.setComposing(styled)
            _uiState.update {
                it.copy(
                    composingRaw = nextRaw,
                    composingDisplay = styled,
                    shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState
                )
            }
            refreshSuggestions()
            return
        }

        val prevChar = state.composingRaw.lastOrNull() ?: target.getCharBeforeCursor()
        val (deleteCount, toAppend) = BijoyLayoutEngine.resolveInput(glyph, prevChar)

        val nextRaw = if (deleteCount > 0 && state.composingRaw.length >= deleteCount) {
            state.composingRaw.dropLast(deleteCount) + toAppend
        } else {
            if (deleteCount > 0) target.deleteBeforeCursor(deleteCount)
            state.composingRaw + toAppend
        }

        val styled = applyLivePerCharStyle(nextRaw, state.activeTextStyleId)
        target.setComposing(styled)
        _uiState.update {
            it.copy(
                composingRaw = nextRaw,
                composingDisplay = styled,
                shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState
            )
        }
        refreshSuggestions()
    }

    fun onSymbolTap(symbol: String) {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        val resolved = if (symbol.length == 1 && symbol[0].isDigit() && state.activeLanguage == WordLanguage.BN) {
            AvroPhoneticEngine.transliterate(symbol)
        } else {
            symbol
        }
        commitCurrentComposingIfAny()
        target.commitText(applyLivePerCharStyle(resolved, state.activeTextStyleId))
        refreshSuggestions()
    }

    fun onBanglaDirectGlyph(glyph: String) {
        val state = _uiState.value
        val isFractionOrDigit = glyph.contains('/') || glyph.contains('\u2044') || glyph.any { it in '০'..'৯' }
        val isBijoy = state.activeLanguage == WordLanguage.BN &&
            (state.banglaMode == BanglaMode.BIJOY || state.banglaMode == BanglaMode.BIJOY_CLASSIC)
        if (isBijoy && !isFractionOrDigit && glyph.any { it in '\u0980'..'\u09FF' }) {
            onBijoyGlyph(glyph)
        } else {
            onSymbolTap(glyph)
        }
    }

    fun onSpace() {
        val target = activeTarget() ?: return
        val state = _uiState.value
        val now = clockMillis()
        val elapsedSinceLastSpace = if (lastSpaceTapMillis > 0L) now - lastSpaceTapMillis else Long.MAX_VALUE
        val withinDoubleSpaceWindow = elapsedSinceLastSpace in 0L..DOUBLE_SPACE_WINDOW_MS

        if (withinDoubleSpaceWindow &&
            state.composingRaw.isEmpty() &&
            state.ergonomicsConfig.doubleSpacePunctuationEnabled
        ) {
            val before = target.getTextBeforeCursor(24)
            if (before.length >= 2 && before.last() == ' ') {
                val prevNonSpace = before[before.length - 2]
                if (!prevNonSpace.isWhitespace() && prevNonSpace !in listOf('.', '।', ',', '!', '?', ':', ';')) {
                    val punct = when {
                        state.activeLanguage == WordLanguage.EN -> ". "
                        state.banglaMode == BanglaMode.AVRO_EN_BN -> {
                            val prevWord = before.dropLast(1).takeLastWhile { !it.isWhitespace() }
                            if (prevWord.any { it in '\u0980'..'\u09FF' }) "। " else ". "
                        }
                        else -> "। "
                    }
                    target.deleteBeforeCursor(1)
                    target.commitText(punct)
                    lastDoubleSpacePunctuation = punct
                    lastSpaceTapMillis = 0L
                    previousWord = null
                    maybeAutoCapitalizeAfterSentence(target)
                    refreshSuggestions()
                    return
                }
            }
        }
        lastDoubleSpacePunctuation = null
        commitWithPossibleAutoCorrect(target, trailingChar = " ")
        lastSpaceTapMillis = now
        maybeAutoCapitalizeAfterSentence(target)
    }

    fun onEnter() {
        val target = activeTarget() ?: return
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        commitCurrentComposingIfAny()
        target.performEnterAction()
        previousWord = null
        if (_uiState.value.activeLanguage == WordLanguage.EN && _uiState.value.shiftState == ShiftState.OFF) {
            _uiState.update { it.copy(shiftState = ShiftState.ONCE) }
        }
        refreshSuggestions()
    }

    private fun maybeInsertAutoSpaceAfterPunctuation(
        target: KeyboardTextTarget,
        state: KeyboardUiState
    ) {
        if (!state.ergonomicsConfig.autoSpaceAfterPunctuationEnabled) return
        val prev = target.getCharBeforeCursor() ?: return
        if (prev in AUTO_SPACE_PUNCTUATION) {
            target.commitText(" ")
        }
    }

    private fun maybeAutoCapitalizeAfterSentence(target: KeyboardTextTarget) {
        val state = _uiState.value
        if (state.activeLanguage != WordLanguage.EN || state.shiftState != ShiftState.OFF) return
        val before = target.getTextBeforeCursor(4)
        val trimmedEnd = before.trimEnd()
        val lastPunct = trimmedEnd.lastOrNull()
        if (before.endsWith(" ") && (lastPunct == '.' || lastPunct == '!' || lastPunct == '?')) {
            _uiState.update { it.copy(shiftState = ShiftState.ONCE) }
        }
    }

    fun onBackspace() {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastSpaceTapMillis = 0L

        val undoPair = lastAutoCorrectedFrom
        if (state.composingRaw.isEmpty() && undoPair != null) {
            val (originalRaw, correctedWithSpace) = undoPair
            val textBefore = target.getTextBeforeCursor(correctedWithSpace.length)
            lastAutoCorrectedFrom = null
            if (textBefore == correctedWithSpace) {
                lastDoubleSpacePunctuation = null
                target.deleteBeforeCursor(correctedWithSpace.length)
                val base = computeBaseDisplay(originalRaw, state.activeLanguage, state.banglaMode)
                val styled = applyLivePerCharStyle(base, state.activeTextStyleId)
                target.setComposing(styled)
                _uiState.update {
                    it.copy(
                        composingRaw = originalRaw,
                        composingDisplay = styled
                    )
                }
                refreshSuggestions()
                return
            }
        } else {
            lastAutoCorrectedFrom = null
        }

        // 1-tap Backspace undo for double-space period (reverts ". " or "। " back to " ")
        val undoDoubleSpace = lastDoubleSpacePunctuation
        if (state.composingRaw.isEmpty() && undoDoubleSpace != null) {
            lastDoubleSpacePunctuation = null
            val textBefore = target.getTextBeforeCursor(undoDoubleSpace.length)
            if (textBefore == undoDoubleSpace) {
                target.deleteBeforeCursor(undoDoubleSpace.length)
                target.commitText(" ")
                _uiState.update {
                    it.copy(shiftState = if (it.shiftState == ShiftState.ONCE) ShiftState.OFF else it.shiftState)
                }
                refreshSuggestions()
                return
            }
        } else {
            lastDoubleSpacePunctuation = null
        }

        if (state.composingRaw.isNotEmpty()) {
            if (state.activeLanguage == WordLanguage.BN &&
                state.banglaMode == BanglaMode.BIJOY_CLASSIC &&
                classicTokens.isNotEmpty()
            ) {
                classicTokens.removeAt(classicTokens.lastIndex)
                if (classicTokens.isEmpty()) {
                    target.setComposing("")
                    target.finishComposing()
                    _uiState.update { it.copy(composingRaw = "", composingDisplay = "") }
                } else {
                    val nextRaw = classicTokens.joinToString("")
                    val base = BijoyLayoutEngine.classicTokensToUnicode(classicTokens)
                    val styled = applyLivePerCharStyle(base, state.activeTextStyleId)
                    target.setComposing(styled)
                    _uiState.update { it.copy(composingRaw = nextRaw, composingDisplay = styled) }
                }
                refreshSuggestions()
                return
            }

            val nextRaw = state.composingRaw.dropLast(1)
            if (nextRaw.isEmpty()) {
                target.setComposing("")
                target.finishComposing()
                _uiState.update { it.copy(composingRaw = "", composingDisplay = "") }
            } else {
                val base = computeBaseDisplay(nextRaw, state.activeLanguage, state.banglaMode)
                val styled = applyLivePerCharStyle(base, state.activeTextStyleId)
                target.setComposing(styled)
                _uiState.update { it.copy(composingRaw = nextRaw, composingDisplay = styled) }
            }
            refreshSuggestions()
        } else {
            target.deleteBeforeCursor(1)
            refreshSuggestions()
        }
    }

    fun onSuggestionClicked(suggestion: WordSuggestion) {
        val target = activeTarget() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        classicTokens.clear()

        val styled = TextStyleEngine.applyStyle(suggestion.text, state.activeTextStyleId)
        target.commitText("$styled ")
        if (suggestion.shortcutTrigger == null) {
            cache.recordLearnedWord(suggestion.text)
        }
        previousWord = suggestion.text
        _uiState.update { it.copy(composingRaw = "", composingDisplay = "") }
        refreshSuggestions()
    }

    fun onSaveComposingWord() {
        val state = _uiState.value
        val base = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)
            .trim()
            .ifBlank { state.composingRaw.trim() }
        if (base.isNotEmpty()) {
            lastDoubleSpacePunctuation = null
            lastSpaceTapMillis = 0L
            onSaveWordToCloud?.invoke(base, state.activeLanguage)
            commitCurrentComposingIfAny()
            activeTarget()?.commitText(" ")
            refreshSuggestions()
        }
    }

    fun onEmojiClicked(emoji: String) {
        val target = activeTarget() ?: return
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        commitCurrentComposingIfAny()
        target.commitText(emoji)
        cache.recordRecentEmoji(emoji)
        _uiState.update { it.copy(recentEmojis = cache.recentEmojis.value) }
        refreshSuggestions()
    }

    fun onVoiceResult(recognizedText: String) {
        val state = _uiState.value
        val trimmed = recognizedText.trim()
        if (trimmed.isEmpty()) return
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        if (state.isTranslateBarOpen || state.panelMode == KeyboardPanelMode.TRANSLATE) {
            useTextForTranslate(trimmed)
            return
        }
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        val styled = TextStyleEngine.applyStyle(trimmed, state.activeTextStyleId)
        target.commitText("$styled ")
        previousWord = trimmed.split(" ").lastOrNull()
        refreshSuggestions()
    }

    fun onExternalSelectionChanged() {
        val state = _uiState.value
        if (state.isTranslateBarOpen || state.panelMode == KeyboardPanelMode.TRANSLATE) return
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        if (state.composingRaw.isNotEmpty() || classicTokens.isNotEmpty()) {
            classicTokens.clear()
            _uiState.update {
                it.copy(
                    composingRaw = "",
                    composingDisplay = ""
                )
            }
            refreshSuggestions()
        }
    }

    fun resetSession() {
        lastAutoCorrectedFrom = null
        lastDoubleSpacePunctuation = null
        lastSpaceTapMillis = 0L
        classicTokens.clear()
        translateDebounceJob?.cancel()
        translateJob?.cancel()
        setTranslateBufferContent("")
        _uiState.update {
            it.copy(
                panelMode = KeyboardPanelMode.ALPHA,
                composingRaw = "",
                composingDisplay = "",
                undoDeletedText = null,
                isTranslateBarOpen = false,
                translateSourceText = "",
                translateUiState = TranslateUiState.Idle,
                translateCapturedCursorLength = 0
            )
        }
        refreshSuggestions()
    }

    private fun computeBaseDisplay(raw: String, lang: WordLanguage, banglaMode: BanglaMode): String {
        if (lang != WordLanguage.BN) return raw
        return when (banglaMode) {
            BanglaMode.AVRO, BanglaMode.AVRO_EN_BN -> {
                if (raw.startsWith("/")) {
                    "/" + AvroPhoneticEngine.transliterate(raw.drop(1))
                } else {
                    AvroPhoneticEngine.transliterate(raw)
                }
            }
            BanglaMode.BIJOY_CLASSIC -> {
                if (classicTokens.isNotEmpty()) BijoyLayoutEngine.classicTokensToUnicode(classicTokens)
                else raw
            }
            BanglaMode.BIJOY -> raw
        }
    }

    private fun applyLivePerCharStyle(baseText: String, styleId: String): String {
        val style = TextStyleEngine.findStyle(styleId) ?: return baseText
        return if (style.isWordWrapper) baseText else style.apply(baseText)
    }

    private fun commitCurrentComposingIfAny() {
        val target = activeTarget() ?: return
        val state = _uiState.value
        if (state.composingRaw.isNotEmpty()) {
            val base = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)
            val styled = TextStyleEngine.applyStyle(base, state.activeTextStyleId)
            target.commitText(styled)
            if (!base.startsWith("/")) {
                cache.recordLearnedWord(base)
            }
            previousWord = base
            classicTokens.clear()
            _uiState.update { it.copy(composingRaw = "", composingDisplay = "") }
        } else {
            classicTokens.clear()
        }
    }

    private fun commitWithPossibleAutoCorrect(target: KeyboardTextTarget, trailingChar: String) {
        val state = _uiState.value
        if (state.composingRaw.isEmpty()) {
            classicTokens.clear()
            target.commitText(trailingChar)
            return
        }

        val baseDisplay = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)
        val isAvroLike = state.activeLanguage == WordLanguage.BN &&
            (state.banglaMode == BanglaMode.AVRO || state.banglaMode == BanglaMode.AVRO_EN_BN)
        val autoCorrectCandidate = if (!state.composingRaw.startsWith("/") && (state.settings.autoCorrectEnabled || isAvroLike)) {
            state.wordSuggestions.firstOrNull { it.isAutoCorrect }?.text
        } else {
            null
        }

        val chosenBase = autoCorrectCandidate ?: baseDisplay
        val finalStyled = TextStyleEngine.applyStyle(chosenBase, state.activeTextStyleId)
        val fullCommit = finalStyled + trailingChar
        target.commitText(fullCommit)

        if (!chosenBase.startsWith("/")) {
            cache.recordLearnedWord(chosenBase)
        }

        if (autoCorrectCandidate != null && autoCorrectCandidate != baseDisplay) {
            lastAutoCorrectedFrom = state.composingRaw to fullCommit
        }

        previousWord = chosenBase
        classicTokens.clear()
        _uiState.update { it.copy(composingRaw = "", composingDisplay = "") }
        refreshSuggestions()
    }

    private fun refreshSuggestions() {
        val state = _uiState.value
        val cloudEntries: List<DictionaryEntry> = cache.dictionary.value
        val learnedWords: Map<String, Int> = cache.learnedWords.value
        val autoCorrect = state.settings.autoCorrectEnabled
        val suggestionLevel = state.ergonomicsConfig.suggestionLevel
        val baseDisplay = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)

        val baseWords = when (state.activeLanguage) {
            WordLanguage.EN -> BilingualAutoCorrectEngine.suggestEnglish(
                rawToken = state.composingRaw,
                previousWord = previousWord,
                cloudEntries = cloudEntries,
                autoCorrectEnabled = autoCorrect,
                suggestionLevel = suggestionLevel,
                learnedWordFrequencies = learnedWords
            )

            WordLanguage.BN -> BilingualAutoCorrectEngine.suggestBangla(
                rawInputToken = state.composingRaw,
                transliteratedToken = baseDisplay,
                previousWord = previousWord,
                cloudEntries = cloudEntries,
                isAvro = state.banglaMode == BanglaMode.AVRO,
                autoCorrectEnabled = autoCorrect,
                suggestionLevel = suggestionLevel,
                isAvroEnBn = state.banglaMode == BanglaMode.AVRO_EN_BN,
                learnedWordFrequencies = learnedWords
            )
        }

        val words = if (state.composingRaw.startsWith("/")) {
            val dynamic = SmartTypingHelpers.dynamicSuggestionsFor(
                rawToken = state.composingRaw,
                transliteratedToken = baseDisplay,
                activeLanguage = state.activeLanguage,
                nowMillis = clockMillis()
            )
            if (dynamic.isNotEmpty()) {
                (dynamic + baseWords).distinctBy { it.text }.take(6)
            } else {
                baseWords
            }
        } else {
            baseWords
        }

        val emojis = if (state.settings.emojiSuggestionsEnabled && !state.hideConfig.hideQuickEmojiBar) {
            EmojiSuggestionEngine.suggestEmojis(
                currentToken = state.composingRaw,
                transliteratedToken = baseDisplay,
                previousWord = previousWord,
                cloudEntries = cloudEntries
            )
        } else {
            emptyList()
        }

        _uiState.update {
            it.copy(
                wordSuggestions = words,
                emojiSuggestions = emojis
            )
        }
    }

    companion object {
        const val DOUBLE_SPACE_WINDOW_MS = 333L
        private val AUTO_SPACE_PUNCTUATION = setOf(',', '!', '?', ';', ':', '।')
    }
}

