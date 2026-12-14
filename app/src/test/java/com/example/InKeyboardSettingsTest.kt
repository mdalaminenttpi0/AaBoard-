package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.BanglaMode
import com.example.data.KeyboardHeightPreset
import com.example.data.KeyboardLocalCache
import com.example.data.KeyboardSettings
import com.example.data.OneHandedMode
import com.example.data.WordLanguage
import com.example.ime.KeyboardController
import com.example.ime.KeyboardPanelMode
import com.example.ime.KeyboardTextTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InKeyboardSettingsTest {

    private val dummyTarget = object : KeyboardTextTarget {
        override fun setComposing(text: String) {}
        override fun commitText(text: String) {}
        override fun finishComposing() {}
        override fun deleteBeforeCursor(count: Int) {}
        override fun getCharBeforeCursor(): Char? = null
        override fun getTextBeforeCursor(count: Int): String = ""
        override fun moveCursor(delta: Int) {}
        override fun performEnterAction() {}
    }

    @Test
    fun keyboardController_supportsAllInKeyboardSettingsAndSyncCallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val savedCallbacks = mutableListOf<KeyboardSettings>()

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { dummyTarget },
            onSettingsSaved = { savedCallbacks.add(it) }
        )

        controller.setPanelMode(KeyboardPanelMode.HIDE_KEYS)
        assertEquals(KeyboardPanelMode.HIDE_KEYS, controller.uiState.value.panelMode)

        // Language & Bangla Mode (stayInPanel keeps user inside Settings drawer)
        controller.selectBanglaMode(BanglaMode.BIJOY_CLASSIC, stayInPanel = true)
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.BIJOY_CLASSIC, controller.uiState.value.banglaMode)
        assertEquals(KeyboardPanelMode.HIDE_KEYS, controller.uiState.value.panelMode)

        controller.setLanguage(WordLanguage.EN)
        assertEquals(WordLanguage.EN, controller.uiState.value.activeLanguage)

        // General switches & corner radius
        controller.updateSettings {
            it.copy(
                autoCorrectEnabled = false,
                hapticEnabled = false,
                voiceTypingEnabled = false,
                keyCornerRadiusDp = 16L
            )
        }
        assertFalse(controller.uiState.value.settings.autoCorrectEnabled)
        assertFalse(controller.uiState.value.settings.hapticEnabled)
        assertFalse(controller.uiState.value.settings.voiceTypingEnabled)
        assertEquals(16L, controller.uiState.value.settings.keyCornerRadiusDp)

        // Theme application inside keyboard
        controller.applyTheme("cox_ocean", 12)
        assertEquals("cox_ocean", controller.uiState.value.settings.themeId)
        assertEquals(12L, controller.uiState.value.settings.keyCornerRadiusDp)

        // Pro ergonomics & Hide-Keys inside keyboard
        controller.updateErgonomicsConfig {
            it.copy(
                heightPreset = KeyboardHeightPreset.TALL,
                oneHandedMode = OneHandedMode.LEFT,
                tactile3dKeysEnabled = false,
                keyPreviewPopupEnabled = false
            )
        }
        assertEquals(KeyboardHeightPreset.TALL, controller.uiState.value.ergonomicsConfig.heightPreset)
        assertEquals(OneHandedMode.LEFT, controller.uiState.value.ergonomicsConfig.oneHandedMode)
        assertFalse(controller.uiState.value.ergonomicsConfig.tactile3dKeysEnabled)

        controller.updateHideConfig { it.copy(hideSuggestionBar = true, hideQuickEmojiBar = false) }
        assertTrue(controller.uiState.value.hideConfig.hideSuggestionBar)
        assertFalse(controller.uiState.value.hideConfig.hideQuickEmojiBar)
        assertTrue(controller.uiState.value.hideConfig.hideBanglaVowelsKey)
        assertTrue(controller.uiState.value.settings.emojiSuggestionsEnabled)

        // Ensure Bangla typing functions (including অ / আ) still work normally with অআ hidden
        controller.selectBanglaMode(BanglaMode.AVRO)
        controller.onKeyChar('a')
        assertEquals("আ", controller.uiState.value.composingDisplay)
        controller.onBackspace()
        controller.onKeyChar('o')
        assertEquals("অ", controller.uiState.value.composingDisplay)
        controller.onBackspace()

        // Reset all settings
        controller.resetAllSettings()
        assertEquals("bengal_indigo", controller.uiState.value.settings.themeId)
        assertFalse(controller.uiState.value.settings.autoCorrectEnabled)
        assertTrue(controller.uiState.value.ergonomicsConfig.tactile3dKeysEnabled)
        assertFalse(controller.uiState.value.hideConfig.hideSuggestionBar)
        assertTrue(controller.uiState.value.hideConfig.hideBanglaVowelsKey)
        assertFalse(controller.uiState.value.hideConfig.hideTranslateKey)
        assertTrue(savedCallbacks.isNotEmpty())
    }

    @Test
    fun keyboardController_liveTranslateCaptureSwapAndReplaceWork() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder("Hello friend")

        val editableTarget = object : KeyboardTextTarget {
            override fun setComposing(text: String) {}
            override fun commitText(text: String) {
                buffer.append(text)
            }
            override fun finishComposing() {}
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String {
                return if (buffer.length <= count) buffer.toString() else buffer.takeLast(count).toString()
            }
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val fakeTranslator = object : com.example.engine.GeminiTranslator {
            override fun translateStream(
                sourceText: String,
                sourceLanguage: com.example.engine.TranslateLanguage,
                targetLanguage: com.example.engine.TranslateLanguage
            ) = kotlinx.coroutines.flow.flow {
                emit(com.example.engine.TranslateUiState.Loading)
                val out = when (targetLanguage) {
                    com.example.engine.TranslateLanguage.BANGLA -> "হ্যালো বন্ধু"
                    com.example.engine.TranslateLanguage.ENGLISH -> "Hello friend"
                    else -> "[$targetLanguage] $sourceText"
                }
                emit(com.example.engine.TranslateUiState.Success(out))
            }

            override fun rewriteStream(
                sourceText: String,
                mode: com.example.engine.AiWriteMode
            ) = kotlinx.coroutines.flow.flow {
                emit(com.example.engine.TranslateUiState.Loading)
                emit(com.example.engine.TranslateUiState.Success("[${mode.id}] $sourceText"))
            }
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { editableTarget },
            scope = this,
            translator = fakeTranslator
        )
        controller.setLanguage(WordLanguage.EN)

        // Open Translate grabs "Hello friend", opens inline bar above ALPHA keyboard, and translates to Bangla
        controller.toggleTranslatePanel()
        testScheduler.advanceUntilIdle()

        assertTrue(controller.uiState.value.isTranslateBarOpen)
        assertEquals(KeyboardPanelMode.ALPHA, controller.uiState.value.panelMode)
        assertEquals("Hello friend", controller.uiState.value.translateSourceText)
        assertEquals(12, controller.uiState.value.translateCapturedCursorLength)
        assertEquals(com.example.engine.TranslateLanguage.BANGLA, controller.uiState.value.translateTargetLanguage)
        assertEquals(
            com.example.engine.TranslateUiState.Success("হ্যালো বন্ধু"),
            controller.uiState.value.translateUiState
        )

        // Replace replaces "Hello friend" cleanly and closes translate bar
        assertTrue(controller.applyTranslationToTarget(replaceCaptured = true))
        assertEquals("হ্যালো বন্ধু", buffer.toString())
        assertFalse(controller.uiState.value.isTranslateBarOpen)
        assertEquals(KeyboardPanelMode.ALPHA, controller.uiState.value.panelMode)

        // Direct typing inside Translate bar routes keystrokes to translateSourceText and auto-translates
        buffer.clear()
        controller.toggleTranslatePanel()
        testScheduler.advanceUntilIdle()
        controller.onKeyChar('h')
        controller.onKeyChar('i')
        testScheduler.advanceUntilIdle()
        assertEquals("hi", controller.uiState.value.translateSourceText)
        assertTrue(controller.uiState.value.translateUiState is com.example.engine.TranslateUiState.Success)

        // Voice inside Translate routes dictated text straight to translator
        controller.setTranslateTargetLanguage(com.example.engine.TranslateLanguage.ARABIC)
        testScheduler.advanceUntilIdle()
        controller.onVoiceResult("Good morning")
        testScheduler.advanceUntilIdle()
        assertEquals("Good morning", controller.uiState.value.translateSourceText)
        assertTrue(controller.uiState.value.translateUiState is com.example.engine.TranslateUiState.Success)
    }

    @Test
    fun keyboardController_cyclesAllLanguagesTogglesNumberRowAndAdjustsSuggestionLevel() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val controller = KeyboardController(
            cache = cache,
            targetProvider = { dummyTarget }
        )

        // Full bottom-language-button cycle: EN -> AVRO -> AVRO_EN_BN -> BIJOY -> BIJOY_CLASSIC -> EN
        controller.setLanguage(WordLanguage.EN)
        assertEquals(WordLanguage.EN, controller.uiState.value.activeLanguage)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.AVRO, controller.uiState.value.banglaMode)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.AVRO_EN_BN, controller.uiState.value.banglaMode)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.BIJOY, controller.uiState.value.banglaMode)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.BIJOY_CLASSIC, controller.uiState.value.banglaMode)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.EN, controller.uiState.value.activeLanguage)

        // Quick Number Row toggle right from the writing keyboard
        val initialHideNum = controller.uiState.value.hideConfig.hideNumberRow
        controller.toggleNumberRow()
        assertEquals(!initialHideNum, controller.uiState.value.hideConfig.hideNumberRow)
        controller.toggleNumberRow()
        assertEquals(initialHideNum, controller.uiState.value.hideConfig.hideNumberRow)

        // Adjustable Suggestion/Correction level (কম / মধ্যম / বেশি)
        controller.setSuggestionLevel(com.example.data.SuggestionCorrectionLevel.LOW)
        assertEquals(
            com.example.data.SuggestionCorrectionLevel.LOW,
            controller.uiState.value.ergonomicsConfig.suggestionLevel
        )
        assertTrue(controller.uiState.value.wordSuggestions.size <= 2)

        controller.setSuggestionLevel(com.example.data.SuggestionCorrectionLevel.HIGH)
        assertEquals(
            com.example.data.SuggestionCorrectionLevel.HIGH,
            controller.uiState.value.ergonomicsConfig.suggestionLevel
        )
        assertEquals(6, controller.uiState.value.wordSuggestions.size)
    }

    @Test
    fun keyboardController_supportsRecentEmojisAndKeySound() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val controller = KeyboardController(
            cache = cache,
            targetProvider = { dummyTarget }
        )

        // Recent Emojis tracking
        controller.onEmojiClicked("🚀")
        assertEquals("🚀", controller.uiState.value.recentEmojis.first())

        // Key Click Sound setting persistence
        controller.updateErgonomicsConfig { it.copy(keyClickSoundEnabled = true) }
        assertTrue(controller.uiState.value.ergonomicsConfig.keyClickSoundEnabled)
        assertTrue(cache.ergonomicsConfig.value.keyClickSoundEnabled)
    }

    @Test
    fun keyboardController_backspaceGuardsAutoCorrectUndoAndClearsStaleComposing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder()
        var composing = ""

        val target = object : KeyboardTextTarget {
            override fun setComposing(text: String) {
                composing = text
            }
            override fun commitText(text: String) {
                composing = ""
                buffer.append(text)
            }
            override fun finishComposing() {
                if (composing.isNotEmpty()) {
                    buffer.append(composing)
                    composing = ""
                }
            }
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String {
                return if (buffer.length <= count) buffer.toString() else buffer.takeLast(count).toString()
            }
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { target }
        )
        controller.setLanguage(WordLanguage.EN)
        controller.updateSettings { it.copy(autoCorrectEnabled = true) }
        controller.setSuggestionLevel(com.example.data.SuggestionCorrectionLevel.MEDIUM)

        // Type "teh" + space -> auto-corrects to "the "
        controller.onKeyChar('t')
        controller.onKeyChar('e')
        controller.onKeyChar('h')
        controller.onSpace()
        assertEquals("the ", buffer.toString())

        // Immediate Backspace while text before cursor still matches "the " undoes back into composing "teh"
        controller.onBackspace()
        assertEquals("", buffer.toString())
        assertEquals("teh", composing)
        assertEquals("teh", controller.uiState.value.composingDisplay)

        // Reset and repeat auto-correct, then simulate external edit so buffer no longer ends with "the "
        controller.onExternalSelectionChanged()
        composing = ""
        buffer.clear()
        controller.onKeyChar('t')
        controller.onKeyChar('e')
        controller.onKeyChar('h')
        controller.onSpace()
        assertEquals("the ", buffer.toString())

        buffer.clear()
        buffer.append("hello")
        // Backspace must NOT delete 4 chars for stale "the "; it deletes only 1 char ('o')
        controller.onBackspace()
        assertEquals("hell", buffer.toString())

        // External selection change clears stale composing state so Backspace deletes cleanly from target
        controller.onKeyChar('a')
        controller.onKeyChar('b')
        assertEquals("ab", controller.uiState.value.composingDisplay)
        controller.onExternalSelectionChanged()
        assertEquals("", controller.uiState.value.composingDisplay)
        controller.onBackspace()
        assertEquals("hel", buffer.toString())
    }

    @Test
    fun keyboardController_supportsOtpQuickPasteAutoSpaceAndFontScale() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder()

        val target = object : KeyboardTextTarget {
            override fun setComposing(text: String) {}
            override fun commitText(text: String) {
                buffer.append(text)
            }
            override fun finishComposing() {}
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String {
                return if (buffer.length <= count) buffer.toString() else buffer.takeLast(count).toString()
            }
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { target }
        )

        // Smart OTP Quick-Paste chip
        controller.onClipboardCopied("Your login OTP is 918273")
        assertEquals("918273", controller.uiState.value.quickPasteChip?.pasteText)
        assertTrue(controller.uiState.value.quickPasteChip?.isOtp == true)
        controller.onQuickPasteChipTap()
        assertEquals("918273", buffer.toString())
        assertEquals(null, controller.uiState.value.quickPasteChip)

        // Dismiss quick paste chip
        controller.onClipboardCopied("Quick note")
        assertTrue(controller.uiState.value.quickPasteChip != null)
        controller.dismissQuickPasteChip()
        assertEquals(null, controller.uiState.value.quickPasteChip)

        // Auto-space after punctuation (comma -> letter inserts space automatically)
        buffer.clear()
        buffer.append("hello,")
        controller.setLanguage(WordLanguage.EN)
        controller.updateErgonomicsConfig { it.copy(autoSpaceAfterPunctuationEnabled = true) }
        controller.onKeyChar('w')
        assertEquals("hello, ", buffer.toString())
        assertEquals("w", controller.uiState.value.composingDisplay)

        // Key label font size preset persistence
        controller.updateErgonomicsConfig { it.copy(keyFontSizePreset = com.example.data.KeyFontSizePreset.LARGE) }
        assertEquals(com.example.data.KeyFontSizePreset.LARGE, controller.uiState.value.ergonomicsConfig.keyFontSizePreset)
        assertEquals(com.example.data.KeyFontSizePreset.LARGE, cache.ergonomicsConfig.value.keyFontSizePreset)
    }

    @Test
    fun keyboardController_resetSessionReturnsToMainKeyboardAndAllowsMiddleSentenceEditing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)

        var buffer = "Hello world"
        var cursor = 11
        var composingStart = -1
        var composingEnd = -1

        val middleEditTarget = object : KeyboardTextTarget {
            override fun setComposing(text: String) {
                if (composingStart >= 0 && composingEnd >= composingStart) {
                    buffer = buffer.substring(0, composingStart) + text + buffer.substring(composingEnd)
                    composingEnd = composingStart + text.length
                    cursor = composingEnd
                } else {
                    composingStart = cursor
                    buffer = buffer.substring(0, cursor) + text + buffer.substring(cursor)
                    composingEnd = composingStart + text.length
                    cursor = composingEnd
                }
            }

            override fun commitText(text: String) {
                if (composingStart >= 0 && composingEnd >= composingStart) {
                    buffer = buffer.substring(0, composingStart) + text + buffer.substring(composingEnd)
                    cursor = composingStart + text.length
                    composingStart = -1
                    composingEnd = -1
                } else {
                    buffer = buffer.substring(0, cursor) + text + buffer.substring(cursor)
                    cursor += text.length
                }
            }

            override fun finishComposing() {
                composingStart = -1
                composingEnd = -1
            }

            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(cursor)
                buffer = buffer.removeRange(cursor - remove, cursor)
                cursor -= remove
            }

            override fun getCharBeforeCursor(): Char? = buffer.getOrNull(cursor - 1)
            override fun getTextBeforeCursor(count: Int): String {
                val start = (cursor - count).coerceAtLeast(0)
                return buffer.substring(start, cursor)
            }
            override fun moveCursor(delta: Int) {
                finishComposing()
                cursor = (cursor + delta).coerceIn(0, buffer.length)
            }
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { middleEditTarget }
        )
        controller.setLanguage(WordLanguage.EN)

        // 1. Opening Settings and resetting session (hiding keyboard) MUST return to ALPHA main keyboard
        controller.setPanelMode(KeyboardPanelMode.HIDE_KEYS)
        assertEquals(KeyboardPanelMode.HIDE_KEYS, controller.uiState.value.panelMode)
        controller.resetSession()
        assertEquals(KeyboardPanelMode.ALPHA, controller.uiState.value.panelMode)

        // 2. Compose at end, then user taps middle of sentence (after "Hello") -> finishComposing + external change
        controller.onKeyChar('s')
        assertEquals("Hello worlds", buffer)
        middleEditTarget.finishComposing()
        cursor = 5
        controller.onExternalSelectionChanged()

        // Type " my" right in the middle -> cursor stays in the middle, NOT jumping to right end!
        controller.onSpace()
        controller.onKeyChar('m')
        controller.onKeyChar('y')
        assertEquals("Hello my worlds", buffer)
        assertEquals(8, cursor)
    }

    @Test
    fun keyboardController_doubleSpaceRespectsOneThirdSecondThresholdAndBanglishPunctuation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder()
        var composing = ""
        var nowMs = 1_000L

        val target = object : KeyboardTextTarget {
            override fun setComposing(text: String) {
                composing = text
            }
            override fun commitText(text: String) {
                composing = ""
                buffer.append(text)
            }
            override fun finishComposing() {
                if (composing.isNotEmpty()) {
                    buffer.append(composing)
                    composing = ""
                }
            }
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String {
                return if (buffer.length <= count) buffer.toString() else buffer.takeLast(count).toString()
            }
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { target },
            clockMillis = { nowMs }
        )
        controller.updateErgonomicsConfig { it.copy(doubleSpacePunctuationEnabled = true) }

        // Verify Banglish display label
        assertEquals("বাংলিশ", BanglaMode.AVRO_EN_BN.label)
        assertEquals("বাংলিশ", com.example.data.KeyboardLanguageOption.BANGLISH.label)

        // 1. English: Double-space within 1/3 sec (<= 333 ms) inserts ". "
        controller.setLanguage(WordLanguage.EN)
        controller.onKeyChar('h')
        controller.onKeyChar('i')
        controller.onSpace() // t = 1000 -> "hi "
        assertEquals("hi ", buffer.toString())
        nowMs += 300L // <= 333 ms
        controller.onSpace()
        assertEquals("hi. ", buffer.toString())

        // 2. English: Double-space AFTER 1/3 sec (> 333 ms) inserts a normal space instead of "."
        // (Previous double-space ". " auto-capitalizes the next sentence start: "Ok ")
        buffer.clear()
        controller.onKeyChar('o')
        controller.onKeyChar('k')
        nowMs = 5_000L
        controller.onSpace() // t = 5000 -> "Ok "
        assertEquals("Ok ", buffer.toString())
        nowMs = 5_400L // 400 ms > 333 ms
        controller.onSpace()
        assertEquals("Ok  ", buffer.toString())

        // 3. Bangla Avro: Double-space at exact 333 ms boundary inserts "। "
        buffer.clear()
        controller.selectBanglaMode(BanglaMode.AVRO)
        controller.onKeyChar('a')
        controller.onKeyChar('m')
        controller.onKeyChar('i')
        nowMs = 10_000L
        controller.onSpace() // "আমি "
        nowMs = 10_333L // exactly 1/3 sec -> should insert "। "
        controller.onSpace()
        assertEquals("আমি। ", buffer.toString())

        // 4. Both "।" and "." keys commit directly in Bangla mode without altering "." into "।"
        buffer.clear()
        controller.onSymbolTap("।")
        controller.onSymbolTap(".")
        assertEquals("।.", buffer.toString())
    }

    @Test
    fun keyboardController_cyclesOnlyThroughUserChosenLanguagesAndGuardsLastLanguage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val controller = KeyboardController(
            cache = cache,
            targetProvider = { dummyTarget }
        )
        // Reset to all 5 enabled first
        controller.resetAllSettings()
        assertEquals(
            com.example.data.KeyboardLanguageOption.entries,
            controller.uiState.value.ergonomicsConfig.enabledLanguages
        )

        // User chooses ONLY English and বাংলিশ (disables Avro, Bijoy, Bijoy Classic)
        controller.toggleEnabledLanguage(com.example.data.KeyboardLanguageOption.AVRO)
        controller.toggleEnabledLanguage(com.example.data.KeyboardLanguageOption.BIJOY)
        controller.toggleEnabledLanguage(com.example.data.KeyboardLanguageOption.BIJOY_CLASSIC)

        assertEquals(
            listOf(
                com.example.data.KeyboardLanguageOption.ENGLISH,
                com.example.data.KeyboardLanguageOption.BANGLISH
            ),
            controller.uiState.value.ergonomicsConfig.enabledLanguages
        )

        // Cycling with 🌐 button must visit ONLY English <-> বাংলিশ
        controller.selectLanguageOption(com.example.data.KeyboardLanguageOption.ENGLISH)
        assertEquals(WordLanguage.EN, controller.uiState.value.activeLanguage)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.AVRO_EN_BN, controller.uiState.value.banglaMode)

        controller.cycleLanguageMode()
        assertEquals(WordLanguage.EN, controller.uiState.value.activeLanguage)

        // Disabling the currently active language (English) auto-switches to remaining enabled (বাংলিশ)
        controller.toggleEnabledLanguage(com.example.data.KeyboardLanguageOption.ENGLISH)
        assertEquals(
            listOf(com.example.data.KeyboardLanguageOption.BANGLISH),
            controller.uiState.value.ergonomicsConfig.enabledLanguages
        )
        assertEquals(WordLanguage.BN, controller.uiState.value.activeLanguage)
        assertEquals(BanglaMode.AVRO_EN_BN, controller.uiState.value.banglaMode)

        // Trying to disable the last remaining language (বাংলিশ) is blocked
        controller.toggleEnabledLanguage(com.example.data.KeyboardLanguageOption.BANGLISH)
        assertEquals(
            listOf(com.example.data.KeyboardLanguageOption.BANGLISH),
            controller.uiState.value.ergonomicsConfig.enabledLanguages
        )

        // Restore defaults for cleanliness
        controller.resetAllSettings()
    }

    @Test
    fun keyboardController_supportsUserChosenBackgroundAnimationsAndPersistence() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val controller = KeyboardController(
            cache = cache,
            targetProvider = { dummyTarget }
        )

        // Default is NONE (off)
        controller.resetAllSettings()
        assertEquals(
            com.example.data.KeyboardBackgroundAnimation.NONE,
            controller.uiState.value.backgroundConfig.animationType
        )
        assertFalse(controller.uiState.value.backgroundConfig.hasAnimation)

        // User chooses Butterfly, Rain, Heart, Clouds, etc.
        listOf(
            com.example.data.KeyboardBackgroundAnimation.BUTTERFLY,
            com.example.data.KeyboardBackgroundAnimation.RAIN,
            com.example.data.KeyboardBackgroundAnimation.HEART,
            com.example.data.KeyboardBackgroundAnimation.CLOUDS,
            com.example.data.KeyboardBackgroundAnimation.FIREFLIES,
            com.example.data.KeyboardBackgroundAnimation.SNOW,
            com.example.data.KeyboardBackgroundAnimation.PETALS,
            com.example.data.KeyboardBackgroundAnimation.STARS
        ).forEach { anim ->
            controller.updateBackgroundConfig { it.copy(animationType = anim, animationIntensity = 0.85f) }
            assertEquals(anim, controller.uiState.value.backgroundConfig.animationType)
            assertEquals(anim, cache.backgroundConfig.value.animationType)
            assertTrue(controller.uiState.value.backgroundConfig.hasAnimation)
        }

        // Intensity clamping (0.25f..1.0f)
        controller.updateBackgroundConfig { it.copy(animationIntensity = 0.05f) }
        assertEquals(0.25f, controller.uiState.value.backgroundConfig.animationIntensity, 0.001f)
        controller.updateBackgroundConfig { it.copy(animationIntensity = 2.0f) }
        assertEquals(1.0f, controller.uiState.value.backgroundConfig.animationIntensity, 0.001f)

        // Reset restores animation to NONE
        controller.resetAllSettings()
        assertEquals(
            com.example.data.KeyboardBackgroundAnimation.NONE,
            controller.uiState.value.backgroundConfig.animationType
        )
        assertFalse(controller.uiState.value.backgroundConfig.hasAnimation)
    }

    @Test
    fun keyboardController_doubleSpaceAutoCapsAndNonSpaceResetsTimerAndTranslateEmojiBackspace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder()
        var nowMs = 5_000L

        val target = object : KeyboardTextTarget {
            override fun setComposing(text: String) {}
            override fun commitText(text: String) { buffer.append(text) }
            override fun finishComposing() {}
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String = buffer.takeLast(count).toString()
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { target },
            clockMillis = { nowMs }
        )
        controller.resetAllSettings()
        controller.setLanguage(WordLanguage.EN)

        // Double-space within 333 ms inserts ". " AND auto-capitalizes next English letter
        "hello".forEach { controller.onKeyChar(it) }
        controller.onSpace()
        nowMs += 150L
        controller.onSpace()
        assertEquals("hello. ", buffer.toString())
        assertEquals(com.example.ime.ShiftState.ONCE, controller.uiState.value.shiftState)

        // Intervening non-space action (e.g. cursor glide) resets double-space timer so next space does NOT turn into "."
        buffer.clear()
        "test".forEach { controller.onKeyChar(it) }
        controller.onSpace()
        nowMs += 100L
        controller.onCursorGlide(1)
        nowMs += 50L
        controller.onSpace()
        assertEquals("Test  ", buffer.toString())

        // Translate bar Backspace deletes full surrogate-pair emoji cleanly without orphan surrogate
        buffer.clear()
        controller.toggleTranslatePanel()
        controller.onEmojiClicked("😊")
        assertEquals("😊", controller.uiState.value.translateSourceText)
        controller.onBackspace()
        assertEquals("", controller.uiState.value.translateSourceText)
    }

    @Test
    fun keyboardController_upgradedAiWriteCaseCycleDoubleSpaceUndoSlashTriggersAutoLearnAndCustomPhrases() =
        kotlinx.coroutines.test.runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val cache = KeyboardLocalCache.get(context)
            cache.clearLearnedWords()
            val buffer = StringBuilder()
            var composing = ""
            var nowMs = 1_735_689_600_000L

            val target = object : KeyboardTextTarget {
                override fun setComposing(text: String) {
                    composing = text
                }
                override fun commitText(text: String) {
                    composing = ""
                    buffer.append(text)
                }
                override fun finishComposing() {
                    if (composing.isNotEmpty()) {
                        buffer.append(composing)
                        composing = ""
                    }
                }
                override fun deleteBeforeCursor(count: Int) {
                    val remove = count.coerceAtMost(buffer.length)
                    buffer.delete(buffer.length - remove, buffer.length)
                }
                override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
                override fun getTextBeforeCursor(count: Int): String = buffer.takeLast(count).toString()
                override fun moveCursor(delta: Int) {}
                override fun performEnterAction() {}
            }

            val fakeAi = object : com.example.engine.GeminiTranslator {
                override fun translateStream(
                    sourceText: String,
                    sourceLanguage: com.example.engine.TranslateLanguage,
                    targetLanguage: com.example.engine.TranslateLanguage
                ) = kotlinx.coroutines.flow.flowOf(com.example.engine.TranslateUiState.Success("TR:$sourceText"))

                override fun rewriteStream(
                    sourceText: String,
                    mode: com.example.engine.AiWriteMode
                ) = kotlinx.coroutines.flow.flowOf(
                    com.example.engine.TranslateUiState.Success("POLITE:$sourceText")
                )
            }

            val controller = KeyboardController(
                cache = cache,
                targetProvider = { target },
                scope = this,
                translator = fakeAi,
                clockMillis = { nowMs }
            )
            controller.resetAllSettings()
            controller.setLanguage(WordLanguage.EN)

            // 1. Live word case-cycling on Shift: hello -> Hello -> HELLO -> hello
            "hello".forEach { controller.onKeyChar(it) }
            assertEquals("hello", controller.uiState.value.composingDisplay)
            controller.toggleShift()
            assertEquals("Hello", controller.uiState.value.composingDisplay)
            assertEquals("Hello", composing)
            controller.toggleShift()
            assertEquals("HELLO", controller.uiState.value.composingDisplay)
            controller.toggleShift()
            assertEquals("hello", controller.uiState.value.composingDisplay)
            controller.onSpace()
            assertEquals("hello ", buffer.toString())

            // 2. 1-tap Backspace undo for double-space period (reverts ". " -> " ")
            nowMs += 150L
            controller.onSpace()
            assertEquals("hello. ", buffer.toString())
            assertEquals(com.example.ime.ShiftState.ONCE, controller.uiState.value.shiftState)
            controller.onBackspace()
            assertEquals("hello ", buffer.toString())
            assertEquals(com.example.ime.ShiftState.OFF, controller.uiState.value.shiftState)

            // 3. Dynamic /date slash command suggestion
            buffer.clear()
            "/date".forEach { controller.onKeyChar(it) }
            assertTrue(controller.uiState.value.wordSuggestions.any { it.shortcutTrigger == "/date" })
            val dateChip = controller.uiState.value.wordSuggestions.first { it.shortcutTrigger == "/date" }
            controller.onSuggestionClicked(dateChip)
            assertTrue(buffer.toString().contains(dateChip.text))

            // 4. Auto-learning personal word frequency
            buffer.clear()
            "supernova".forEach { controller.onKeyChar(it) }
            controller.onSpace()
            assertTrue((cache.learnedWords.value["supernova"] ?: 0) >= 1)
            "supern".forEach { controller.onKeyChar(it) }
            assertTrue(controller.uiState.value.wordSuggestions.any { it.text == "supernova" })
            controller.onSpace()

            // 5. AI Smart Rewrite mode inside unified bar
            buffer.clear()
            buffer.append("send file fast")
            controller.toggleTranslatePanel()
            testScheduler.advanceUntilIdle()
            controller.selectAiWriteMode(com.example.engine.AiWriteMode.POLITE)
            testScheduler.advanceUntilIdle()
            assertEquals(com.example.engine.AssistantBarMode.AI_WRITE, controller.uiState.value.assistantBarMode)
            assertEquals(
                com.example.engine.TranslateUiState.Success("POLITE:send file fast"),
                controller.uiState.value.translateUiState
            )
            assertTrue(controller.applyTranslationToTarget(replaceCaptured = true))
            assertEquals("POLITE:send file fast", buffer.toString())

            // 6. Custom Quick Phrases: save from clipboard & delete
            cache.addClipboardText("আসসালামু আলাইকুম, আমি ৫ মিনিটে কল করছি।")
            assertTrue(controller.saveClipboardAsQuickPhrase())
            assertTrue(controller.uiState.value.customPhrases.contains("আসসালামু আলাইকুম, আমি ৫ মিনিটে কল করছি।"))
            controller.deleteCustomPhrase("আসসালামু আলাইকুম, আমি ৫ মিনিটে কল করছি।")
            assertFalse(controller.uiState.value.customPhrases.contains("আসসালামু আলাইকুম, আমি ৫ মিনিটে কল করছি।"))
        }

    @Test
    fun offlineVoiceModelManager_tracksReadinessAndVoiceManagerPromptsDownload() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = com.example.ime.OfflineVoiceModelManager.get(context)
        manager.deleteModel(WordLanguage.BN)
        manager.deleteModel(WordLanguage.EN)

        // 1. Fresh install has no models on disk
        assertFalse(manager.isModelReady(WordLanguage.BN))
        assertEquals(null, manager.getModelPaths(WordLanguage.BN))
        assertEquals(
            com.example.ime.OfflineModelDownloadState.NotDownloaded,
            manager.states.value[WordLanguage.BN]
        )

        // 2. Without RECORD_AUDIO permission, VoiceTypingManager requests permission first
        val voiceManager = com.example.ime.VoiceTypingManager(context) {}
        voiceManager.startListening(WordLanguage.BN)
        assertEquals(com.example.ime.VoiceTypingState.PermissionRequired, voiceManager.state.value)
        voiceManager.dismissError()
        assertEquals(com.example.ime.VoiceTypingState.Idle, voiceManager.state.value)

        // 3. Granting RECORD_AUDIO without downloaded model enters ModelNotDownloaded with size prompt
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        voiceManager.startListening(WordLanguage.BN)
        val notDownloadedState = voiceManager.state.value
        assertTrue(notDownloadedState is com.example.ime.VoiceTypingState.ModelNotDownloaded)
        assertEquals(WordLanguage.BN, (notDownloadedState as com.example.ime.VoiceTypingState.ModelNotDownloaded).language)
        assertTrue(notDownloadedState.sizeLabel.contains("MB"))

        // 4. Writing valid-sized model files marks model ready and returns absolute paths
        val spec = com.example.ime.OfflineVoiceModelManager.specFor(WordLanguage.BN)
        val dir = manager.modelDir(WordLanguage.BN)
        dir.mkdirs()
        spec.allFiles.forEach { fileSpec ->
            val target = java.io.File(dir, fileSpec.fileName)
            val minSize = com.example.ime.OfflineVoiceModelManager.minimumValidSize(fileSpec)
            java.io.RandomAccessFile(target, "rw").use { raf -> raf.setLength(minSize) }
        }
        manager.refreshStates()
        assertTrue(manager.isModelReady(WordLanguage.BN))
        val paths = manager.getModelPaths(WordLanguage.BN)
        assertTrue(paths != null && paths.encoderPath.endsWith("encoder.int8.onnx") && paths.modelType == "zipformer2")
        assertTrue(manager.states.value[WordLanguage.BN] is com.example.ime.OfflineModelDownloadState.Ready)

        // 5. Deleting model cleanly removes files and resets state to NotDownloaded
        manager.deleteModel(WordLanguage.BN)
        assertFalse(manager.isModelReady(WordLanguage.BN))
        assertEquals(
            com.example.ime.OfflineModelDownloadState.NotDownloaded,
            manager.states.value[WordLanguage.BN]
        )
        voiceManager.destroy()
    }

    @Test
    fun dataTransferManager_exportsAndImportsPinnedClipboardLanguageFontsAndOfflineVoiceZip() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val cache = KeyboardLocalCache.get(context)
        val manager = com.example.ime.OfflineVoiceModelManager.get(context)
        val tempRoot = java.io.File(context.cacheDir, "transfer_test_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            // 1. PINNED CLIPBOARD ONLY — unpinned items must NEVER be exported or imported
            val mixedItems = listOf(
                com.example.data.ClipboardItem(id = "p1", text = "পিন করা নোট ১", isPinned = true, timestampMillis = 100L),
                com.example.data.ClipboardItem(id = "u1", text = "সাধারণ অ-পিন আইটেম", isPinned = false, timestampMillis = 200L),
                com.example.data.ClipboardItem(id = "p2", text = "Pinned Address 2", isPinned = true, timestampMillis = 300L)
            )
            val clipJson = com.example.data.DataTransferManager.serializePinnedClipboardJson(mixedItems)
            assertTrue(clipJson.contains("পিন করা নোট ১"))
            assertTrue(clipJson.contains("Pinned Address 2"))
            assertFalse(clipJson.contains("সাধারণ অ-পিন আইটেম"))

            val parsedClips = com.example.data.DataTransferManager.parsePinnedClipboardJson(clipJson)
            assertEquals(2, parsedClips.size)
            assertTrue(parsedClips.all { it.isPinned })

            val incomingWithUnpinned = """
                {
                  "items": [
                    {"text": "New Pinned Item", "isPinned": true},
                    {"text": "Should Be Skipped", "isPinned": false}
                  ]
                }
            """.trimIndent()
            val filteredImport = com.example.data.DataTransferManager.parsePinnedClipboardJson(incomingWithUnpinned)
            assertEquals(1, filteredImport.size)
            assertEquals("New Pinned Item", filteredImport.first().text)
            assertTrue(filteredImport.first().isPinned)

            val addedFirst = cache.importPinnedClipboardItems(filteredImport)
            assertEquals(1, addedFirst)
            assertTrue(cache.getPinnedClipboardItems().any { it.text == "New Pinned Item" && it.isPinned })
            // Deduplication: re-importing same pinned text adds 0 duplicates
            assertEquals(0, cache.importPinnedClipboardItems(filteredImport))

            // 2. FONT STYLES BY LANGUAGE — strictly scoped to chosen language + Base64 TTF round-trip
            val fakeTtfFile = java.io.File(tempRoot, "my_bangla_font.ttf")
            val fakeTtfBytes = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x0C, 0x00, 0x80.toByte(), 0x00, 0x03, 0x00, 0x40, 0x41, 0x42)
            fakeTtfFile.writeBytes(fakeTtfBytes)
            assertTrue(com.example.data.DataTransferManager.isValidFontBytes(fakeTtfBytes))
            assertFalse(com.example.data.DataTransferManager.isValidFontBytes("not a font".toByteArray()))

            val bnCustom = com.example.engine.CustomTextStyleRecord(
                id = "custom_bn_kalpurush",
                name = "কালপুরুষ কাস্টম",
                category = com.example.engine.StyleCategory.BANGLA,
                visualFont = com.example.engine.VisualFontChoice.BANGLA_NOTO,
                prefix = "★ ",
                suffix = " ★",
                customFontPath = fakeTtfFile.absolutePath
            )
            val enCustom = com.example.engine.CustomTextStyleRecord(
                id = "custom_en_serif",
                name = "English Custom Only",
                category = com.example.engine.StyleCategory.ENGLISH,
                visualFont = com.example.engine.VisualFontChoice.DEFAULT_BODY
            )

            val bnFontJson = com.example.data.DataTransferManager.serializeFontStylesJson(
                category = com.example.engine.StyleCategory.BANGLA,
                customStyles = listOf(bnCustom, enCustom),
                activeStyleId = bnCustom.id
            )
            assertTrue(bnFontJson.contains("কালপুরুষ কাস্টম"))
            assertTrue(bnFontJson.contains("fontDataBase64"))
            assertFalse(bnFontJson.contains("English Custom Only"))

            val restoreFontsDir = java.io.File(tempRoot, "restored_fonts")
            val fontPayload = com.example.data.DataTransferManager.parseFontStylesJson(
                rawJson = bnFontJson,
                targetCategory = com.example.engine.StyleCategory.BANGLA,
                customFontsDir = restoreFontsDir
            )
            assertEquals(1, fontPayload.importedStyles.size)
            assertEquals(bnCustom.id, fontPayload.activeStyleIdToApply)
            val restoredStyle = fontPayload.importedStyles.first()
            assertEquals(com.example.engine.StyleCategory.BANGLA, restoredStyle.category)
            assertTrue(restoredStyle.customFontPath != null && java.io.File(restoredStyle.customFontPath!!).exists())
            assertTrue(java.io.File(restoredStyle.customFontPath!!).readBytes().contentEquals(fakeTtfBytes))

            com.example.engine.TextStyleEngine.setCustomStyles(fontPayload.importedStyles)
            assertTrue(
                com.example.engine.TextStyleEngine.stylesForCategory(com.example.engine.StyleCategory.BANGLA)
                    .any { it.id == bnCustom.id && it.isCustom }
            )
            assertEquals("★ বাংলা ★", com.example.engine.TextStyleEngine.applyStyle("বাংলা", bnCustom.id))

            // 3. OFFLINE VOICE MODEL (Sherpa-ONNX) — .zip Export, Import & Zip-Slip/Executable Guard
            manager.deleteModel(WordLanguage.BN)
            val bnSpec = com.example.ime.OfflineVoiceModelManager.specFor(WordLanguage.BN)
            val bnDir = manager.modelDir(WordLanguage.BN).apply { mkdirs() }
            bnSpec.allFiles.forEach { fileSpec ->
                val target = java.io.File(bnDir, fileSpec.fileName)
                val minSize = com.example.ime.OfflineVoiceModelManager.minimumValidSize(fileSpec)
                java.io.RandomAccessFile(target, "rw").use { raf -> raf.setLength(minSize) }
            }
            manager.refreshStates()
            assertTrue(manager.isModelReady(WordLanguage.BN))

            val zipBuffer = java.io.ByteArrayOutputStream()
            val exportedBytes = com.example.data.DataTransferManager.exportOfflineVoiceModelToStream(
                modelManager = manager,
                language = WordLanguage.BN,
                outputStream = zipBuffer
            )
            assertTrue(exportedBytes > 0L)

            // Wipe model from disk and re-import strictly from exported ZIP
            manager.deleteModel(WordLanguage.BN)
            assertFalse(manager.isModelReady(WordLanguage.BN))

            val importResult = com.example.data.DataTransferManager.importOfflineVoiceModelFromStream(
                modelManager = manager,
                targetLanguage = WordLanguage.BN,
                inputStream = java.io.ByteArrayInputStream(zipBuffer.toByteArray())
            )
            assertTrue(importResult.success)
            assertTrue(manager.isModelReady(WordLanguage.BN))

            // Security check: ZIP with Zip-Slip + executable .so must be rejected and never extracted
            val maliciousZip = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(maliciousZip).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("../../evil.so"))
                zos.write("ELF_BAD".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("payload.dex"))
                zos.write("DEX_BAD".toByteArray())
                zos.closeEntry()
            }
            val badResult = com.example.data.DataTransferManager.importOfflineVoiceModelFromStream(
                modelManager = manager,
                targetLanguage = WordLanguage.EN,
                inputStream = java.io.ByteArrayInputStream(maliciousZip.toByteArray())
            )
            assertFalse(badResult.success)
            assertFalse(manager.isModelReady(WordLanguage.EN))
            assertFalse(java.io.File(manager.modelRootDir(), "evil.so").exists())
        } finally {
            com.example.engine.TextStyleEngine.setCustomStyles(emptyList())
            manager.deleteModel(WordLanguage.BN)
            manager.deleteModel(WordLanguage.EN)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun keyboardController_autoCorrectNeverRunsUnlessUserEnablesIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = KeyboardLocalCache.get(context)
        val buffer = StringBuilder()

        val target = object : KeyboardTextTarget {
            override fun setComposing(text: String) {}
            override fun commitText(text: String) { buffer.append(text) }
            override fun finishComposing() {}
            override fun deleteBeforeCursor(count: Int) {
                val remove = count.coerceAtMost(buffer.length)
                buffer.delete(buffer.length - remove, buffer.length)
            }
            override fun getCharBeforeCursor(): Char? = buffer.lastOrNull()
            override fun getTextBeforeCursor(count: Int): String = buffer.takeLast(count).toString()
            override fun moveCursor(delta: Int) {}
            override fun performEnterAction() {}
        }

        val controller = KeyboardController(
            cache = cache,
            targetProvider = { target }
        )
        controller.resetAllSettings()

        // 1. Auto-correct is OFF by default
        assertFalse(controller.uiState.value.settings.autoCorrectEnabled)

        // 2. English: typing "teh" + Space keeps "teh " verbatim (no auto-correct)
        controller.setLanguage(WordLanguage.EN)
        "teh".forEach { controller.onKeyChar(it) }
        assertTrue(controller.uiState.value.wordSuggestions.none { it.isAutoCorrect })
        controller.onSpace()
        assertEquals("teh ", buffer.toString())

        // 3. Banglish (AVRO_EN_BN): typing "teh" + Space does NOT auto-correct to "the"
        buffer.clear()
        controller.selectBanglaMode(BanglaMode.AVRO_EN_BN)
        "teh".forEach { controller.onKeyChar(it) }
        assertTrue(controller.uiState.value.wordSuggestions.none { it.isAutoCorrect })
        controller.onSpace()
        assertFalse(buffer.toString().contains("the"))

        // 4. Bangla Avro: no suggestion flagged isAutoCorrect when OFF
        buffer.clear()
        controller.selectBanglaMode(BanglaMode.AVRO)
        "ami".forEach { controller.onKeyChar(it) }
        assertTrue(controller.uiState.value.wordSuggestions.none { it.isAutoCorrect })
        controller.onSpace()
        assertEquals("আমি ", buffer.toString())

        // 5. When user explicitly enables Auto-Correct, English typo auto-corrects on Space
        buffer.clear()
        controller.setLanguage(WordLanguage.EN)
        controller.updateSettings { it.copy(autoCorrectEnabled = true) }
        "teh".forEach { controller.onKeyChar(it) }
        assertTrue(controller.uiState.value.wordSuggestions.any { it.isAutoCorrect && it.text == "the" })
        controller.onSpace()
        assertEquals("the ", buffer.toString())

        // 6. Turning Auto-Correct OFF again immediately stops auto-correction
        buffer.clear()
        controller.updateSettings { it.copy(autoCorrectEnabled = false) }
        "teh".forEach { controller.onKeyChar(it) }
        assertTrue(controller.uiState.value.wordSuggestions.none { it.isAutoCorrect })
        controller.onSpace()
        assertEquals("teh ", buffer.toString())
    }
}





