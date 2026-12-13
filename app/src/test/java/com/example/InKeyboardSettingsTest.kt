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

        // Open Translate grabs "Hello friend" and translates to Bangla
        controller.toggleTranslatePanel()
        testScheduler.advanceUntilIdle()

        assertEquals(KeyboardPanelMode.TRANSLATE, controller.uiState.value.panelMode)
        assertEquals("Hello friend", controller.uiState.value.translateSourceText)
        assertEquals(12, controller.uiState.value.translateCapturedCursorLength)
        assertEquals(com.example.engine.TranslateLanguage.BANGLA, controller.uiState.value.translateTargetLanguage)
        assertEquals(
            com.example.engine.TranslateUiState.Success("হ্যালো বন্ধু"),
            controller.uiState.value.translateUiState
        )

        // Replace replaces "Hello friend" cleanly and closes panel back to ALPHA
        assertTrue(controller.applyTranslationToTarget(replaceCaptured = true))
        assertEquals("হ্যালো বন্ধু", buffer.toString())
        assertEquals(KeyboardPanelMode.ALPHA, controller.uiState.value.panelMode)

        // Voice inside Translate routes dictated text straight to translator
        controller.toggleTranslatePanel()
        testScheduler.advanceUntilIdle()
        controller.setTranslateTargetLanguage(com.example.engine.TranslateLanguage.ARABIC)
        testScheduler.advanceUntilIdle()
        controller.onVoiceResult("Good morning")
        testScheduler.advanceUntilIdle()
        assertEquals("Good morning", controller.uiState.value.translateSourceText)
        assertTrue(controller.uiState.value.translateUiState is com.example.engine.TranslateUiState.Success)
    }
}
