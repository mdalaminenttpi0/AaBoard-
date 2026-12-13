package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_launchesAndNavigatesAllTabsAndPanelsWithoutCrashing() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("enable_ime_button").assertExists()
        composeRule.onNodeWithTag("sandbox_output_box").performScrollTo().assertIsDisplayed()

        // Verify all in-keyboard panels inside the scrollable sandbox open without layout constraint crashes
        composeRule.onNodeWithTag("ime_translate_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_translate_panel").assertExists()

        composeRule.onNodeWithTag("ime_hide_keys_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_tab_pro").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_tab_themes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_tab_keys").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ime_styles_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_clipboard_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ime_phrases_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Navigate across all 5 Studio tabs
        composeRule.onNodeWithTag("nav_styles").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("style_preview_input").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_themes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("custom_theme_name_input").assertExists()

        composeRule.onNodeWithTag("nav_dictionary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_dictionary_word_fab").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bangla_mode_avro").assertExists()

        composeRule.onNodeWithTag("nav_studio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("enable_ime_button").assertExists()
    }
}
