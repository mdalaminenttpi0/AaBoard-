package com.example.ime

import com.example.data.BanglaMode
import com.example.data.ClipboardItem
import com.example.data.CustomTheme
import com.example.data.DictionaryEntry
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardErgonomicsConfig
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardLocalCache
import com.example.data.KeyboardSettings
import com.example.data.OneHandedMode
import com.example.data.WordLanguage
import com.example.engine.AvroPhoneticEngine
import com.example.engine.BijoyLayoutEngine
import com.example.engine.BilingualAutoCorrectEngine
import com.example.engine.EmojiSuggestionEngine
import com.example.engine.FirebaseGeminiTranslator
import com.example.engine.GeminiTranslator
import com.example.engine.TextStyleEngine
import com.example.engine.TranslateLanguage
import com.example.engine.TranslateUiState
import com.example.engine.WordSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    val undoDeletedText: String? = null,
    val translateSourceText: String = "",
    val translateSourceLanguage: TranslateLanguage = TranslateLanguage.AUTO,
    val translateTargetLanguage: TranslateLanguage = TranslateLanguage.BANGLA,
    val translateUiState: TranslateUiState = TranslateUiState.Idle,
    val translateCapturedCursorLength: Int = 0
)

/**
 * Shared stateful controller powering both BornoInputMethodService and the in-app Live Sandbox.
 * Handles English QWERTY, Bangla Avro Phonetic, Bangla Bijoy & Bijoy Classic layouts,
 * 100 Unicode & visual font styles, bilingual Auto-Correct, full in-keyboard Settings, Hide-Key controls,
 * live Gemini Translation, and Voice Typing.
 */
class KeyboardController(
    private val cache: KeyboardLocalCache,
    private val targetProvider: () -> KeyboardTextTarget?,
    private val onSaveWordToCloud: ((word: String, language: WordLanguage) -> Unit)? = null,
    private val onSettingsSaved: ((KeyboardSettings) -> Unit)? = null,
    private val scope: CoroutineScope? = null,
    private val translator: GeminiTranslator? = null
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
            clipboardItems = cache.clipboardHistory.value
        )
    )
    val uiState: StateFlow<KeyboardUiState> = _uiState.asStateFlow()

    private var previousWord: String? = null
    private var lastAutoCorrectedFrom: Pair<String, String>? = null
    private val classicTokens = mutableListOf<String>()
    private var translateJob: Job? = null

    init {
        refreshSuggestions()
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
                clipboardItems = clips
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
        val resetSettings = KeyboardSettings(userId = cache.settings.value.userId)
        cache.updateSettings(resetSettings)
        _uiState.update {
            it.copy(
                settings = resetSettings,
                banglaMode = resetSettings.safeBanglaMode(),
                hideConfig = KeyboardHideConfig(),
                ergonomicsConfig = defaultErgo
            )
        }
        onSettingsSaved?.invoke(resetSettings)
        refreshSuggestions()
    }

    fun updateErgonomicsConfig(transform: (KeyboardErgonomicsConfig) -> KeyboardErgonomicsConfig) {
        val updated = transform(cache.ergonomicsConfig.value)
        cache.updateErgonomicsConfig(updated)
        _uiState.update { it.copy(ergonomicsConfig = updated) }
    }

    fun setOneHandedMode(mode: OneHandedMode) {
        updateErgonomicsConfig { it.copy(oneHandedMode = mode) }
    }

    fun onClipboardItemPaste(item: ClipboardItem) {
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        target.commitText(item.text)
        previousWord = item.text.trim().split(Regex("\\s+")).lastOrNull()
        _uiState.update { it.copy(undoDeletedText = null) }
        refreshSuggestions()
    }

    fun onQuickPhraseTap(phrase: String) {
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        val tail = phrase.lastOrNull()
        val needsSpace = tail != null && (tail.isLetterOrDigit() || tail in '\u0980'..'\u09FF')
        val toCommit = if (needsSpace) "$phrase " else phrase
        target.commitText(toCommit)
        previousWord = phrase.trim().split(Regex("\\s+")).lastOrNull()
        _uiState.update { it.copy(undoDeletedText = null) }
        refreshSuggestions()
    }

    fun onDeleteWordSwipe() {
        val target = targetProvider() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null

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
        val target = targetProvider() ?: return
        val deleted = _uiState.value.undoDeletedText ?: return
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
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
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
            targetProvider()?.setComposing(updatedComposing)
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

    fun toggleBanglaMode() {
        val nextMode = when (_uiState.value.banglaMode) {
            BanglaMode.AVRO -> BanglaMode.BIJOY
            BanglaMode.BIJOY -> BanglaMode.BIJOY_CLASSIC
            BanglaMode.BIJOY_CLASSIC -> BanglaMode.AVRO
        }
        selectBanglaMode(nextMode)
    }

    fun selectBanglaMode(mode: BanglaMode, stayInPanel: Boolean = false) {
        commitCurrentComposingIfAny()
        classicTokens.clear()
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
        _uiState.update { state ->
            val next = when (state.shiftState) {
                ShiftState.OFF -> ShiftState.ONCE
                ShiftState.ONCE -> ShiftState.CAPS
                ShiftState.CAPS -> ShiftState.OFF
            }
            state.copy(shiftState = next)
        }
    }

    fun setPanelMode(mode: KeyboardPanelMode) {
        _uiState.update { it.copy(panelMode = mode) }
    }

    fun toggleTranslatePanel() {
        val state = _uiState.value
        if (state.panelMode == KeyboardPanelMode.TRANSLATE) {
            setPanelMode(KeyboardPanelMode.ALPHA)
            return
        }
        val defaultTarget = FirebaseGeminiTranslator.defaultTargetForKeyboardLanguage(state.activeLanguage)
        commitCurrentComposingIfAny()
        val rawBefore = targetProvider()?.getTextBeforeCursor(400).orEmpty()
        val capturedSlice = rawBefore.trimStart()
        val shouldUseCaptured = capturedSlice.isNotBlank()
        _uiState.update {
            it.copy(
                panelMode = KeyboardPanelMode.TRANSLATE,
                translateTargetLanguage = if (it.translateSourceText.isBlank()) defaultTarget else it.translateTargetLanguage,
                translateSourceText = if (shouldUseCaptured) capturedSlice else it.translateSourceText,
                translateCapturedCursorLength = if (shouldUseCaptured) rawBefore.length else 0,
                translateUiState = if (shouldUseCaptured || it.translateSourceText.isNotBlank()) it.translateUiState else TranslateUiState.Idle
            )
        }
        val currentSource = _uiState.value.translateSourceText
        if (currentSource.isNotBlank()) {
            runTranslation()
        }
    }

    fun grabEditorTextForTranslate() {
        commitCurrentComposingIfAny()
        val rawBefore = targetProvider()?.getTextBeforeCursor(400).orEmpty()
        val capturedSlice = rawBefore.trimStart()
        if (capturedSlice.isBlank()) {
            _uiState.update {
                it.copy(
                    translateSourceText = "",
                    translateCapturedCursorLength = 0,
                    translateUiState = TranslateUiState.Error("এডিটরে কোনো লেখা পাওয়া যায়নি। আগে কিছু লিখুন অথবা পেস্ট/ভয়েস ব্যবহার করুন।")
                )
            }
            return
        }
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
        _uiState.update {
            it.copy(
                translateSourceText = cleaned,
                translateCapturedCursorLength = 0
            )
        }
        runTranslation()
    }

    fun clearTranslate() {
        translateJob?.cancel()
        _uiState.update {
            it.copy(
                translateSourceText = "",
                translateCapturedCursorLength = 0,
                translateUiState = TranslateUiState.Idle
            )
        }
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
        _uiState.update {
            it.copy(
                translateSourceLanguage = newSource,
                translateTargetLanguage = newTarget,
                translateSourceText = currentOutput ?: it.translateSourceText,
                translateCapturedCursorLength = if (currentOutput != null) 0 else it.translateCapturedCursorLength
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
                    translateUiState = TranslateUiState.Error("Translation service unavailable in this context.")
                )
            }
            return
        }
        translateJob?.cancel()
        translateJob = activeScope.launch {
            activeTranslator.translateStream(
                sourceText = state.translateSourceText,
                sourceLanguage = state.translateSourceLanguage,
                targetLanguage = state.translateTargetLanguage
            ).collect { resultState ->
                _uiState.update { it.copy(translateUiState = resultState) }
            }
        }
    }

    fun applyTranslationToTarget(replaceCaptured: Boolean): Boolean {
        val target = targetProvider() ?: return false
        val state = _uiState.value
        val translated = when (val tState = state.translateUiState) {
            is TranslateUiState.Success -> tState.text.trim()
            is TranslateUiState.Streaming -> tState.text.trim()
            else -> ""
        }
        if (translated.isEmpty()) return false

        commitCurrentComposingIfAny()
        lastAutoCorrectedFrom = null
        if (replaceCaptured && state.translateCapturedCursorLength > 0) {
            target.deleteBeforeCursor(state.translateCapturedCursorLength)
        }
        val toCommit = if (replaceCaptured) translated else "$translated "
        target.commitText(toCommit)
        previousWord = translated.split(Regex("\\s+")).lastOrNull()
        _uiState.update {
            it.copy(
                translateCapturedCursorLength = 0,
                panelMode = KeyboardPanelMode.ALPHA
            )
        }
        refreshSuggestions()
        return true
    }

    fun onKeyChar(ch: Char) {
        val target = targetProvider() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        if (state.undoDeletedText != null) {
            _uiState.update { it.copy(undoDeletedText = null) }
        }

        when (state.activeLanguage) {
            WordLanguage.EN -> {
                val actualChar = if (state.shiftState != ShiftState.OFF) ch.uppercaseChar() else ch.lowercaseChar()
                if (actualChar.isLetter() || actualChar == '\'') {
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
                if (state.banglaMode == BanglaMode.AVRO) {
                    val actualChar = if (state.shiftState != ShiftState.OFF) ch.uppercaseChar() else ch.lowercaseChar()
                    if (actualChar.isLetter() || actualChar == '^' || actualChar == ':' || actualChar == '`') {
                        val nextRaw = state.composingRaw + actualChar
                        val baseBangla = AvroPhoneticEngine.transliterate(nextRaw)
                        val styled = applyLivePerCharStyle(baseBangla, state.activeTextStyleId)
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
        val target = targetProvider() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        if (state.undoDeletedText != null) {
            _uiState.update { it.copy(undoDeletedText = null) }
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
        val target = targetProvider() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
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
        val isBijoy = state.activeLanguage == WordLanguage.BN &&
            (state.banglaMode == BanglaMode.BIJOY || state.banglaMode == BanglaMode.BIJOY_CLASSIC)
        if (isBijoy && glyph.any { it in '\u0980'..'\u09FF' }) {
            onBijoyGlyph(glyph)
        } else {
            onSymbolTap(glyph)
        }
    }

    fun onSpace() {
        val target = targetProvider() ?: return
        val state = _uiState.value
        if (state.composingRaw.isEmpty() && state.ergonomicsConfig.doubleSpacePunctuationEnabled) {
            val before = target.getTextBeforeCursor(3)
            if (before.length >= 2 && before.last() == ' ') {
                val prevNonSpace = before[before.length - 2]
                if (!prevNonSpace.isWhitespace() && prevNonSpace !in listOf('.', '।', ',', '!', '?', ':', ';')) {
                    val punct = if (state.activeLanguage == WordLanguage.BN) "। " else ". "
                    target.deleteBeforeCursor(1)
                    target.commitText(punct)
                    previousWord = null
                    refreshSuggestions()
                    return
                }
            }
        }
        commitWithPossibleAutoCorrect(target, trailingChar = " ")
        maybeAutoCapitalizeAfterSentence(target)
    }

    fun onEnter() {
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        target.performEnterAction()
        previousWord = null
        if (_uiState.value.activeLanguage == WordLanguage.EN && _uiState.value.shiftState == ShiftState.OFF) {
            _uiState.update { it.copy(shiftState = ShiftState.ONCE) }
        }
        refreshSuggestions()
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
        val target = targetProvider() ?: return
        val state = _uiState.value

        val undoPair = lastAutoCorrectedFrom
        if (state.composingRaw.isEmpty() && undoPair != null) {
            val (originalRaw, correctedWithSpace) = undoPair
            target.deleteBeforeCursor(correctedWithSpace.length)
            val base = computeBaseDisplay(originalRaw, state.activeLanguage, state.banglaMode)
            val styled = applyLivePerCharStyle(base, state.activeTextStyleId)
            target.setComposing(styled)
            lastAutoCorrectedFrom = null
            _uiState.update {
                it.copy(
                    composingRaw = originalRaw,
                    composingDisplay = styled
                )
            }
            refreshSuggestions()
            return
        }
        lastAutoCorrectedFrom = null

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
        val target = targetProvider() ?: return
        val state = _uiState.value
        lastAutoCorrectedFrom = null
        classicTokens.clear()

        val styled = TextStyleEngine.applyStyle(suggestion.text, state.activeTextStyleId)
        target.commitText("$styled ")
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
            onSaveWordToCloud?.invoke(base, state.activeLanguage)
            commitCurrentComposingIfAny()
            targetProvider()?.commitText(" ")
            refreshSuggestions()
        }
    }

    fun onEmojiClicked(emoji: String) {
        val target = targetProvider() ?: return
        commitCurrentComposingIfAny()
        target.commitText(emoji)
        refreshSuggestions()
    }

    fun onVoiceResult(recognizedText: String) {
        val state = _uiState.value
        val trimmed = recognizedText.trim()
        if (trimmed.isEmpty()) return
        if (state.panelMode == KeyboardPanelMode.TRANSLATE) {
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

    fun resetSession() {
        lastAutoCorrectedFrom = null
        classicTokens.clear()
        translateJob?.cancel()
        _uiState.update { it.copy(composingRaw = "", composingDisplay = "", undoDeletedText = null) }
        refreshSuggestions()
    }

    private fun computeBaseDisplay(raw: String, lang: WordLanguage, banglaMode: BanglaMode): String {
        if (lang != WordLanguage.BN) return raw
        return when (banglaMode) {
            BanglaMode.AVRO -> AvroPhoneticEngine.transliterate(raw)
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
        val target = targetProvider() ?: return
        val state = _uiState.value
        if (state.composingRaw.isNotEmpty()) {
            val base = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)
            val styled = TextStyleEngine.applyStyle(base, state.activeTextStyleId)
            target.commitText(styled)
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
        val autoCorrectCandidate = if (state.settings.autoCorrectEnabled) {
            state.wordSuggestions.firstOrNull { it.isAutoCorrect }?.text
        } else {
            null
        }

        val chosenBase = autoCorrectCandidate ?: baseDisplay
        val finalStyled = TextStyleEngine.applyStyle(chosenBase, state.activeTextStyleId)
        val fullCommit = finalStyled + trailingChar
        target.commitText(fullCommit)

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
        val autoCorrect = state.settings.autoCorrectEnabled
        val baseDisplay = computeBaseDisplay(state.composingRaw, state.activeLanguage, state.banglaMode)

        val words = when (state.activeLanguage) {
            WordLanguage.EN -> BilingualAutoCorrectEngine.suggestEnglish(
                rawToken = state.composingRaw,
                previousWord = previousWord,
                cloudEntries = cloudEntries,
                autoCorrectEnabled = autoCorrect
            )

            WordLanguage.BN -> BilingualAutoCorrectEngine.suggestBangla(
                rawInputToken = state.composingRaw,
                transliteratedToken = baseDisplay,
                previousWord = previousWord,
                cloudEntries = cloudEntries,
                isAvro = state.banglaMode == BanglaMode.AVRO,
                autoCorrectEnabled = autoCorrect
            )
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
}
