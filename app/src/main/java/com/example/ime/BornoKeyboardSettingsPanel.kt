package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BanglaMode
import com.example.data.KeyFontSizePreset
import com.example.data.KeyboardBackgroundAnimation
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardErgonomicsConfig
import com.example.data.KeyboardHeightPreset
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardLanguageOption
import com.example.data.KeyboardSettings
import com.example.data.KeyboardThemePalette
import com.example.data.OneHandedMode
import com.example.data.PresetKeyboardThemes
import com.example.data.SuggestionCorrectionLevel
import com.example.data.WordLanguage
import com.example.ui.theme.BanglaBodyFontFamily
import kotlin.math.roundToInt

private enum class InKeyboardSettingsTab(val label: String, val tag: String) {
    GENERAL("সাধারণ", "ime_tab_general"),
    PRO("প্রো ও সাইজ", "ime_tab_pro"),
    THEMES("থিম/এনিমেশন", "ime_tab_themes"),
    KEYS("হাইড-কী", "ime_tab_keys")
}

@Composable
internal fun InKeyboardSettingsPanel(
    uiState: KeyboardUiState,
    palette: KeyboardThemePalette,
    onSelectLanguage: (WordLanguage) -> Unit,
    onSelectBanglaMode: (BanglaMode) -> Unit,
    onToggleEnabledLanguage: (KeyboardLanguageOption) -> Unit,
    onUpdateSettings: ((KeyboardSettings) -> KeyboardSettings) -> Unit,
    onApplyTheme: (themeId: String, cornerRadiusDp: Int?) -> Unit,
    onUpdateBackground: ((KeyboardBackgroundConfig) -> KeyboardBackgroundConfig) -> Unit,
    onRemoveBackground: () -> Unit,
    onUpdateHideConfig: ((KeyboardHideConfig) -> KeyboardHideConfig) -> Unit,
    onUpdateErgonomics: ((KeyboardErgonomicsConfig) -> KeyboardErgonomicsConfig) -> Unit,
    onResetHideConfig: () -> Unit,
    onResetAllSettings: () -> Unit,
    onOpenStudioThemesClick: (() -> Unit)?,
    onBackToAlpha: () -> Unit
) {
    var activeTab by remember { mutableStateOf(InKeyboardSettingsTab.GENERAL) }
    val settings = uiState.settings
    val hideConfig = uiState.hideConfig
    val ergo = uiState.ergonomicsConfig
    val bgConfig = uiState.backgroundConfig
    val is3d = ergo.tactile3dKeysEnabled
    val chipRim = if (palette.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)

    Column(modifier = Modifier.fillMaxWidth()) {
        // Header row: ABC return, title, and contextual Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                keyHeight = 36.dp,
                tactile3dEnabled = is3d,
                modifier = Modifier
                    .width(54.dp)
                    .testTag("ime_settings_back_alpha"),
                onClick = onBackToAlpha
            )

            Text(
                text = "AA keyboard সেটিংস",
                color = palette.keyTextColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = BanglaBodyFontFamily
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyBgColor)
                    .then(
                        if (is3d) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                    )
                    .clickable {
                        if (activeTab == InKeyboardSettingsTab.KEYS) {
                            onResetHideConfig()
                        } else {
                            onResetAllSettings()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("ime_settings_reset_button")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = "Reset settings",
                        tint = palette.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Reset",
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 4-tab bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InKeyboardSettingsTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (is3d) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { activeTab = tab }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                        .testTag(tab.tag)
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        when (activeTab) {
            InKeyboardSettingsTab.GENERAL -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        SettingsSectionCard(palette = palette) {
                            val enabledLangs = ergo.enabledLanguages.ifEmpty { KeyboardLanguageOption.entries }
                            Text(
                                text = "পছন্দের ভাষা বাছাই করুন (Choose Languages • 🌐)",
                                color = palette.keyTextColor.copy(alpha = 0.88f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Text(
                                text = "ট্যাপ করে চালু/বন্ধ করুন — 🌐 বাটনে শুধু এগুলোই আসবে",
                                color = palette.keyTextColor.copy(alpha = 0.58f),
                                fontSize = 10.sp,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KeyboardLanguageOption.entries.forEach { option ->
                                    val isEnabled = option in enabledLangs
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isEnabled) palette.primaryColor else palette.specialKeyBgColor)
                                            .border(
                                                width = 1.dp,
                                                color = if (isEnabled) palette.accentColor.copy(alpha = 0.75f) else chipRim,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onToggleEnabledLanguage(option) }
                                            .padding(horizontal = 9.dp, vertical = 6.dp)
                                            .testTag("ime_setting_enable_lang_${option.name.lowercase()}")
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isEnabled) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(Modifier.width(3.dp))
                                            }
                                            Text(
                                                text = option.label,
                                                color = if (isEnabled) Color.White else palette.keyTextColor.copy(alpha = 0.72f),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = BanglaBodyFontFamily,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(palette = palette) {
                            val enabledLangs = ergo.enabledLanguages.ifEmpty { KeyboardLanguageOption.entries }
                            Text(
                                text = "এখন সক্রিয় ভাষা (Active Language Now)",
                                color = palette.keyTextColor.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                enabledLangs.forEach { option ->
                                    val tag = when (option) {
                                        KeyboardLanguageOption.ENGLISH -> "ime_setting_lang_en"
                                        KeyboardLanguageOption.AVRO -> "ime_setting_mode_avro"
                                        KeyboardLanguageOption.BANGLISH -> "ime_setting_mode_avro_en_bn"
                                        KeyboardLanguageOption.BIJOY -> "ime_setting_mode_bijoy"
                                        KeyboardLanguageOption.BIJOY_CLASSIC -> "ime_setting_mode_bijoy_classic"
                                    }
                                    ModePillChip(
                                        label = option.label,
                                        selected = option.matches(uiState.activeLanguage, uiState.banglaMode),
                                        palette = palette,
                                        tag = tag,
                                        onClick = {
                                            if (option.language == WordLanguage.EN) {
                                                onSelectLanguage(WordLanguage.EN)
                                            } else if (option.banglaMode != null) {
                                                onSelectBanglaMode(option.banglaMode)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "3D ক্রিস্টাল গ্লাস কী (3D Crystal Glass Keys)",
                            checked = ergo.tactile3dKeysEnabled,
                            palette = palette,
                            tag = "hide_drawer_3d_chip",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(tactile3dKeysEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = if (settings.autoCorrectEnabled) {
                                "অটো-কারেকশন চালু (Auto-Correct ON)"
                            } else {
                                "অটো-কারেকশন বন্ধ (Auto-Correct OFF)"
                            },
                            checked = settings.autoCorrectEnabled,
                            palette = palette,
                            tag = "ime_setting_autocorrect",
                            onCheckedChange = { checked ->
                                onUpdateSettings { it.copy(autoCorrectEnabled = checked) }
                            }
                        )
                    }

                    item {
                        SettingsSectionCard(palette = palette) {
                            Text(
                                text = "সাজেশন ও কারেকশন মাত্রা (Suggestion / Correction)",
                                color = palette.keyTextColor.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SuggestionCorrectionLevel.entries.forEach { level ->
                                    ModePillChip(
                                        label = "${level.bnLabel} (${level.label})",
                                        selected = ergo.suggestionLevel == level,
                                        palette = palette,
                                        tag = "ime_setting_suggestion_${level.name.lowercase()}",
                                        onClick = {
                                            onUpdateErgonomics { it.copy(suggestionLevel = level) }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "ভাইব্রেশন (Haptic Keypress Feedback)",
                            checked = settings.hapticEnabled,
                            palette = palette,
                            tag = "ime_setting_haptic",
                            onCheckedChange = { checked ->
                                onUpdateSettings { it.copy(hapticEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "কী-ক্লিক সাউন্ড (Keypress Click Sound)",
                            checked = ergo.keyClickSoundEnabled,
                            palette = palette,
                            tag = "ime_setting_key_sound",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(keyClickSoundEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "ভয়েস টাইপিং বাটন (Voice Mic Button)",
                            checked = settings.voiceTypingEnabled,
                            palette = palette,
                            tag = "ime_setting_voice",
                            onCheckedChange = { checked ->
                                onUpdateSettings { it.copy(voiceTypingEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "কুইক ইমোজি সাজেশন বার (Quick Emoji Bar)",
                            checked = !hideConfig.hideQuickEmojiBar && settings.emojiSuggestionsEnabled,
                            palette = palette,
                            tag = "ime_setting_quick_emoji",
                            onCheckedChange = { checked ->
                                onUpdateHideConfig { it.copy(hideQuickEmojiBar = !checked) }
                            }
                        )
                    }
                }
            }

            InKeyboardSettingsTab.PRO -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        SettingsSectionCard(palette = palette) {
                            Text(
                                text = "কীবোর্ড উচ্চতা (Height Preset)",
                                color = palette.keyTextColor.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KeyboardHeightPreset.entries.forEach { preset ->
                                    ModePillChip(
                                        label = preset.label,
                                        selected = ergo.heightPreset == preset,
                                        palette = palette,
                                        tag = "ime_setting_height_${preset.name.lowercase()}",
                                        modifier = Modifier.weight(1f),
                                        onClick = { onUpdateErgonomics { it.copy(heightPreset = preset) } }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(palette = palette) {
                            Text(
                                text = "এক-হাতে টাইপিং (One-Handed Layout)",
                                color = palette.keyTextColor.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OneHandedMode.entries.forEach { hand ->
                                    ModePillChip(
                                        label = hand.label,
                                        selected = ergo.oneHandedMode == hand,
                                        palette = palette,
                                        tag = "ime_setting_hand_${hand.name.lowercase()}",
                                        modifier = Modifier.weight(1f),
                                        onClick = { onUpdateErgonomics { it.copy(oneHandedMode = hand) } }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard(palette = palette) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "কী কর্নার রাউন্ডনেস (Corner Radius)",
                                    color = palette.keyTextColor,
                                    fontSize = 12.sp,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Text(
                                    text = "${settings.keyCornerRadiusDp} dp",
                                    color = palette.accentColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = settings.keyCornerRadiusDp.toFloat().coerceIn(2f, 22f),
                                onValueChange = { value ->
                                    val dp = value.roundToInt().toLong().coerceIn(2L, 22L)
                                    onUpdateSettings { it.copy(keyCornerRadiusDp = dp) }
                                },
                                valueRange = 2f..22f,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.primaryColor,
                                    activeTrackColor = palette.primaryColor,
                                    inactiveTrackColor = palette.specialKeyBgColor
                                ),
                                modifier = Modifier.testTag("ime_setting_corner_slider")
                            )
                        }
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "কী প্রিভিউ পপআপ (Key Preview Popup)",
                            checked = ergo.keyPreviewPopupEnabled,
                            palette = palette,
                            tag = "ime_setting_key_preview",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(keyPreviewPopupEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "স্পেসবার কার্সর গ্লাইড (Spacebar Glide)",
                            checked = ergo.spacebarCursorGlideEnabled,
                            palette = palette,
                            tag = "ime_setting_space_glide",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(spacebarCursorGlideEnabled = checked) }
                            }
                        )
                    }

                    item {
                        SettingsSectionCard(palette = palette) {
                            Text(
                                text = "অক্ষরের সাইজ (Key Label Size)",
                                color = palette.keyTextColor.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KeyFontSizePreset.entries.forEach { preset ->
                                    ModePillChip(
                                        label = "${preset.bnLabel} (${preset.label})",
                                        selected = ergo.keyFontSizePreset == preset,
                                        palette = palette,
                                        tag = "ime_setting_fontsize_${preset.name.lowercase()}",
                                        modifier = Modifier.weight(1f),
                                        onClick = { onUpdateErgonomics { it.copy(keyFontSizePreset = preset) } }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "বিরামচিহ্নের পর অটো-স্পেস (Auto-Space , ! ? ।)",
                            checked = ergo.autoSpaceAfterPunctuationEnabled,
                            palette = palette,
                            tag = "ime_setting_auto_space_punct",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(autoSpaceAfterPunctuationEnabled = checked) }
                            }
                        )
                    }

                    item {
                        InKeyboardSwitchRow(
                            title = "ডাবল-স্পেস দাড়ি/ডট (১/৩ সে. মধ্যে । / .)",
                            checked = ergo.doubleSpacePunctuationEnabled,
                            palette = palette,
                            tag = "ime_setting_double_space",
                            onCheckedChange = { checked ->
                                onUpdateErgonomics { it.copy(doubleSpacePunctuationEnabled = checked) }
                            }
                        )
                    }
                }
            }

            InKeyboardSettingsTab.THEMES -> {
                val customAsPalettes = remember(uiState.customThemes) {
                    uiState.customThemes.map { custom ->
                        KeyboardThemePalette(
                            id = custom.id,
                            name = custom.name,
                            surfaceHex = custom.surfaceHex,
                            keyBgHex = custom.keyBgHex,
                            specialKeyBgHex = custom.accentHex,
                            keyTextHex = custom.keyTextHex,
                            primaryHex = custom.primaryHex,
                            accentHex = custom.accentHex,
                            cornerRadiusDp = custom.safeKeyStyle().cornerDp
                        )
                    }
                }
                val allThemeOptions = remember(customAsPalettes) {
                    PresetKeyboardThemes.presets + customAsPalettes
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        SettingsSectionCard(palette = palette) {
                            Text(
                                text = "ব্যাকগ্রাউন্ড এনিমেশন (Background Animation)",
                                color = palette.keyTextColor.copy(alpha = 0.88f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = BanglaBodyFontFamily
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KeyboardBackgroundAnimation.entries.forEach { anim ->
                                    val isSelected = bgConfig.animationType == anim
                                    ModePillChip(
                                        label = "${anim.emoji} ${anim.bnLabel}",
                                        selected = isSelected,
                                        palette = palette,
                                        tag = "ime_bg_anim_${anim.name.lowercase()}",
                                        onClick = {
                                            onUpdateBackground { it.copy(animationType = anim) }
                                        }
                                    )
                                }
                            }
                            if (bgConfig.hasAnimation) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "এনিমেশন উজ্জ্বলতা: ${(bgConfig.animationIntensity * 100).roundToInt()}%",
                                    color = palette.keyTextColor,
                                    fontSize = 10.sp,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Slider(
                                    value = bgConfig.animationIntensity,
                                    onValueChange = { level ->
                                        onUpdateBackground { it.copy(animationIntensity = level) }
                                    },
                                    valueRange = 0.25f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.primaryColor,
                                        activeTrackColor = palette.primaryColor,
                                        inactiveTrackColor = palette.specialKeyBgColor
                                    ),
                                    modifier = Modifier.testTag("ime_bg_anim_intensity_slider")
                                )
                                if (!bgConfig.hasCustomImage) {
                                    Text(
                                        text = "কী স্বচ্ছতা (Key Opacity): ${(bgConfig.keyBgAlpha * 100).roundToInt()}%",
                                        color = palette.keyTextColor,
                                        fontSize = 10.sp,
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                    Slider(
                                        value = bgConfig.keyBgAlpha,
                                        onValueChange = { alpha ->
                                            onUpdateBackground { it.copy(keyBgAlpha = alpha) }
                                        },
                                        valueRange = 0.30f..0.95f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.primaryColor,
                                            activeTrackColor = palette.primaryColor,
                                            inactiveTrackColor = palette.specialKeyBgColor
                                        )
                                    )
                                }
                            }
                        }
                    }

                    items(allThemeOptions.chunked(2)) { rowThemes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowThemes.forEach { theme ->
                                val selected = settings.themeId == theme.id
                                InKeyboardThemeTile(
                                    theme = theme,
                                    isSelected = selected,
                                    activeBorderColor = palette.primaryColor,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ime_theme_${theme.id}"),
                                    onClick = { onApplyTheme(theme.id, theme.cornerRadiusDp) }
                                )
                            }
                            if (rowThemes.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (bgConfig.hasCustomImage) {
                        item {
                            SettingsSectionCard(palette = palette) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "ব্যাকগ্রাউন্ড ডিম: ${(bgConfig.overlayAlpha * 100).roundToInt()}%",
                                        color = palette.keyTextColor,
                                        fontSize = 11.sp,
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.specialKeyBgColor)
                                            .clickable { onRemoveBackground() }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("ime_bg_remove_button")
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Remove background photo",
                                                tint = palette.accentColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = "Remove Photo",
                                                color = palette.keyTextColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                                Slider(
                                    value = bgConfig.overlayAlpha,
                                    onValueChange = { alpha ->
                                        onUpdateBackground { it.copy(overlayAlpha = alpha) }
                                    },
                                    valueRange = 0f..0.85f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.primaryColor,
                                        activeTrackColor = palette.primaryColor,
                                        inactiveTrackColor = palette.specialKeyBgColor
                                    )
                                )
                                Text(
                                    text = "কী স্বচ্ছতা (Key Opacity): ${(bgConfig.keyBgAlpha * 100).roundToInt()}%",
                                    color = palette.keyTextColor,
                                    fontSize = 11.sp,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Slider(
                                    value = bgConfig.keyBgAlpha,
                                    onValueChange = { alpha ->
                                        onUpdateBackground { it.copy(keyBgAlpha = alpha) }
                                    },
                                    valueRange = 0.30f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.primaryColor,
                                        activeTrackColor = palette.primaryColor,
                                        inactiveTrackColor = palette.specialKeyBgColor
                                    )
                                )
                            }
                        }
                    }

                    if (onOpenStudioThemesClick != null) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.primaryColor.copy(alpha = 0.20f))
                                    .border(
                                        1.dp,
                                        palette.primaryColor.copy(alpha = 0.5f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onOpenStudioThemesClick() }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("ime_open_studio_themes_button")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoLibrary,
                                        contentDescription = null,
                                        tint = palette.accentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (bgConfig.hasCustomImage) {
                                            "গ্যালারি থেকে ছবি বদলান / কাস্টম থিম স্টুডিও"
                                        } else {
                                            "গ্যালারি থেকে ব্যাকগ্রাউন্ড ছবি বা কাস্টম থিম যোগ করুন"
                                        },
                                        color = palette.keyTextColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                }
                            }
                        }
                    }
                }
            }

            InKeyboardSettingsTab.KEYS -> {
                val hideToggleItems: List<Triple<String, Boolean, (Boolean) -> KeyboardHideConfig>> = listOf(
                    Triple("Hide Quick Emoji Bar", hideConfig.hideQuickEmojiBar) { v -> hideConfig.copy(hideQuickEmojiBar = v) },
                    Triple("Hide Bangla Vowels (অআ) Key", hideConfig.hideBanglaVowelsKey) { v -> hideConfig.copy(hideBanglaVowelsKey = v) },
                    Triple("Hide Translate Key", hideConfig.hideTranslateKey) { v -> hideConfig.copy(hideTranslateKey = v) },
                    Triple("Hide Suggestion Toolbar", hideConfig.hideSuggestionBar) { v -> hideConfig.copy(hideSuggestionBar = v) },
                    Triple("Hide Close Keyboard Key", hideConfig.hideKeyboardDismissKey) { v -> hideConfig.copy(hideKeyboardDismissKey = v) },
                    Triple("Hide Voice Mic Key", hideConfig.hideVoiceKey) { v -> hideConfig.copy(hideVoiceKey = v) },
                    Triple("Hide Emoji Picker Key", hideConfig.hideEmojiKey) { v -> hideConfig.copy(hideEmojiKey = v) },
                    Triple("Hide Font Styles (Aa) Key", hideConfig.hideStylesKey) { v -> hideConfig.copy(hideStylesKey = v) },
                    Triple("Hide Language (🌐) Key", hideConfig.hideLanguageKey) { v -> hideConfig.copy(hideLanguageKey = v) },
                    Triple("Hide Period (। / .) Key", hideConfig.hidePeriodKey) { v -> hideConfig.copy(hidePeriodKey = v) },
                    Triple("Hide Number / Extra Row", hideConfig.hideNumberRow) { v -> hideConfig.copy(hideNumberRow = v) },
                    Triple("Hide Keycap Hints", hideConfig.hideKeyHints) { v -> hideConfig.copy(hideKeyHints = v) },
                    Triple("Disable Long-Press Keys", hideConfig.hideLongPressKeys) { v -> hideConfig.copy(hideLongPressKeys = v) }
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(hideToggleItems) { (title, isHidden, updater) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.keyBgColor)
                                .clickable { onUpdateHideConfig { updater(!isHidden) } }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null,
                                    tint = if (isHidden) palette.primaryColor else palette.keyTextColor.copy(alpha = 0.65f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = title,
                                    color = palette.keyTextColor,
                                    fontSize = 12.sp,
                                    fontFamily = BanglaBodyFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isHidden,
                                onCheckedChange = { checked -> onUpdateHideConfig { updater(checked) } }
                            )
                        }
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.specialKeyBgColor)
                                .clickable { onResetHideConfig() }
                                .padding(vertical = 10.dp)
                                .testTag("ime_restore_keys_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Restore Default Key Visibility",
                                color = palette.accentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    palette: KeyboardThemePalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.keyBgColor)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        content()
    }
}

@Composable
private fun InKeyboardSwitchRow(
    title: String,
    checked: Boolean,
    palette: KeyboardThemePalette,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.keyBgColor)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = palette.keyTextColor,
            fontSize = 12.sp,
            fontFamily = BanglaBodyFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun ModePillChip(
    label: String,
    selected: Boolean,
    palette: KeyboardThemePalette,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
            .border(
                width = 1.dp,
                color = if (selected) palette.accentColor.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.keyTextColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = BanglaBodyFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InKeyboardThemeTile(
    theme: KeyboardThemePalette,
    isSelected: Boolean,
    activeBorderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(theme.surfaceColor)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) activeBorderColor else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(theme.primaryColor)
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(theme.keyBgColor)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = theme.name,
                color = theme.keyTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected theme",
                tint = theme.accentColor,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
