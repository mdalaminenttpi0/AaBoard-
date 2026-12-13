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
        assertTrue(controller.uiState.value.settings.autoCorrectEnabled)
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
}



