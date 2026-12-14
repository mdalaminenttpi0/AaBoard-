package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class WordLanguage { EN, BN }

enum class BanglaMode(val label: String, val subtitle: String) {
    AVRO("Avro Phonetic", "Type English letters to get Bangla (e.g. ami -> আমি)"),
    AVRO_EN_BN("বাংলিশ", "Banglish: Bangla phonetic & English words together seamlessly"),
    BIJOY("Bijoy Unicode", "Modern Bijoy layout: consonant then vowel sign (ক + ি = কি)"),
    BIJOY_CLASSIC("বিজয় Classic", "Traditional Bijoy order: ি/ে/ৈ before consonant, link (্), & post-reph (র্)")
}

enum class KeyboardLanguageOption(
    val label: String,
    val language: WordLanguage,
    val banglaMode: BanglaMode?
) {
    ENGLISH("English", WordLanguage.EN, null),
    AVRO("Avro", WordLanguage.BN, BanglaMode.AVRO),
    BANGLISH("বাংলিশ", WordLanguage.BN, BanglaMode.AVRO_EN_BN),
    BIJOY("বিজয়", WordLanguage.BN, BanglaMode.BIJOY),
    BIJOY_CLASSIC("বিজয় Classic", WordLanguage.BN, BanglaMode.BIJOY_CLASSIC);

    fun matches(activeLanguage: WordLanguage, activeBanglaMode: BanglaMode): Boolean {
        return if (language == WordLanguage.EN) {
            activeLanguage == WordLanguage.EN
        } else {
            activeLanguage == WordLanguage.BN && activeBanglaMode == banglaMode
        }
    }
}

enum class KeyStyle(val label: String, val cornerDp: Int) {
    ROUNDED("Soft Rounded", 10),
    PILL("Modern Pill", 18),
    SHARP("Crisp Edge", 4),
    GLASS("Translucent", 12)
}

@Keep
@IgnoreExtraProperties
data class DictionaryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val word: String = "",
    val shortcut: String = "",
    val language: String = WordLanguage.BN.name,
    val frequency: Long = 1L,
    val emojiHint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeLanguage(): WordLanguage =
        enumValues<WordLanguage>().firstOrNull { it.name == language } ?: WordLanguage.BN
}

@Keep
@IgnoreExtraProperties
data class KeyboardSettings(
    val userId: String = "",
    val themeId: String = "bengal_indigo",
    val customPrimaryHex: String = "#3B82F6",
    val customSurfaceHex: String = "#0F172A",
    val customKeyBgHex: String = "#1E293B",
    val customKeyTextHex: String = "#F8FAFC",
    val banglaMode: String = BanglaMode.AVRO.name,
    val autoCorrectEnabled: Boolean = false,
    val emojiSuggestionsEnabled: Boolean = false,
    val voiceTypingEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val keyCornerRadiusDp: Long = 10L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeBanglaMode(): BanglaMode =
        enumValues<BanglaMode>().firstOrNull { it.name == banglaMode } ?: BanglaMode.AVRO
}

data class KeyboardHideConfig(
    val hideQuickEmojiBar: Boolean = true,
    val hideBanglaVowelsKey: Boolean = true,
    val hideTranslateKey: Boolean = false,
    val hideSuggestionBar: Boolean = false,
    val hideBanglaModeKey: Boolean = false,
    val hideStylesKey: Boolean = false,
    val hideVoiceKey: Boolean = false,
    val hideEmojiKey: Boolean = false,
    val hideLanguageKey: Boolean = false,
    val hidePeriodKey: Boolean = false,
    val hideNumberRow: Boolean = false,
    val hideKeyHints: Boolean = false,
    val hideKeyboardDismissKey: Boolean = false,
    val hideLongPressKeys: Boolean = false
)

enum class KeyboardBackgroundAnimation(
    val bnLabel: String,
    val enLabel: String,
    val emoji: String
) {
    NONE("বন্ধ", "Off", "🚫"),
    BUTTERFLY("প্রজাপতি", "Butterflies", "🦋"),
    RAIN("বৃষ্টি", "Rain", "🌧️"),
    HEART("হার্ট", "Hearts", "💖"),
    CLOUDS("মেঘ", "Clouds", "☁️"),
    FIREFLIES("জোনাকি", "Fireflies", "✨"),
    SNOW("তুষার", "Snow", "❄️"),
    PETALS("পাপড়ি", "Petals", "🌸"),
    STARS("তারা", "Stars", "🌟")
}

data class KeyboardBackgroundConfig(
    val imagePath: String? = null,
    val overlayAlpha: Float = 0.45f,
    val keyBgAlpha: Float = 0.78f,
    val animationType: KeyboardBackgroundAnimation = KeyboardBackgroundAnimation.NONE,
    val animationIntensity: Float = 0.78f
) {
    val hasCustomImage: Boolean get() = !imagePath.isNullOrBlank()
    val hasAnimation: Boolean get() = animationType != KeyboardBackgroundAnimation.NONE
}

enum class KeyboardHeightPreset(val label: String, val keyHeightDp: Int, val numberRowHeightDp: Int) {
    COMPACT("Compact", 40, 30),
    STANDARD("Standard", 46, 34),
    TALL("Tall", 52, 38)
}

enum class OneHandedMode(val label: String) {
    OFF("Full Width"),
    LEFT("Left Hand"),
    RIGHT("Right Hand")
}

enum class SuggestionCorrectionLevel(
    val label: String,
    val bnLabel: String,
    val maxSuggestions: Int,
    val autoCommitCorrections: Boolean,
    val maxEditDistance: Int
) {
    LOW("Low", "কম", maxSuggestions = 2, autoCommitCorrections = false, maxEditDistance = 1),
    MEDIUM("Medium", "মধ্যম", maxSuggestions = 4, autoCommitCorrections = true, maxEditDistance = 1),
    HIGH("High", "বেশি", maxSuggestions = 6, autoCommitCorrections = true, maxEditDistance = 2)
}

enum class KeyFontSizePreset(val label: String, val bnLabel: String, val deltaSp: Int) {
    SMALL("Small", "ছোট", -2),
    NORMAL("Normal", "সাধারণ", 0),
    LARGE("Large", "বড়", 2)
}

data class KeyboardErgonomicsConfig(
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.STANDARD,
    val oneHandedMode: OneHandedMode = OneHandedMode.OFF,
    val keyPreviewPopupEnabled: Boolean = true,
    val spacebarCursorGlideEnabled: Boolean = true,
    val doubleSpacePunctuationEnabled: Boolean = true,
    val autoSpaceAfterPunctuationEnabled: Boolean = true,
    val tactile3dKeysEnabled: Boolean = true,
    val suggestionLevel: SuggestionCorrectionLevel = SuggestionCorrectionLevel.MEDIUM,
    val keyClickSoundEnabled: Boolean = false,
    val keyFontSizePreset: KeyFontSizePreset = KeyFontSizePreset.NORMAL,
    val enabledLanguages: List<KeyboardLanguageOption> = KeyboardLanguageOption.entries
)

data class ClipboardItem(
    val id: String,
    val text: String,
    val isPinned: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Keep
@IgnoreExtraProperties
data class CustomTheme(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val primaryHex: String = "#3B82F6",
    val surfaceHex: String = "#0F172A",
    val keyBgHex: String = "#1E293B",
    val keyTextHex: String = "#F8FAFC",
    val accentHex: String = "#10B981",
    val keyStyle: String = KeyStyle.ROUNDED.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeKeyStyle(): KeyStyle =
        enumValues<KeyStyle>().firstOrNull { it.name == keyStyle } ?: KeyStyle.ROUNDED
}

data class KeyboardThemePalette(
    val id: String,
    val name: String,
    val surfaceHex: String,
    val keyBgHex: String,
    val specialKeyBgHex: String,
    val keyTextHex: String,
    val primaryHex: String,
    val accentHex: String,
    val cornerRadiusDp: Int = 10,
    val isLight: Boolean = false,
    val keyBgAlpha: Float = 1f
) {
    val surfaceColor: Color get() = parseHexColor(surfaceHex, Color(0xFF0F172A))
    val keyBgColor: Color get() = parseHexColor(keyBgHex, Color(0xFF1E293B)).copy(alpha = keyBgAlpha.coerceIn(0.25f, 1f))
    val specialKeyBgColor: Color get() = parseHexColor(specialKeyBgHex, Color(0xFF283548)).copy(alpha = keyBgAlpha.coerceIn(0.25f, 1f))
    val keyTextColor: Color get() = parseHexColor(keyTextHex, Color(0xFFF8FAFC))
    val primaryColor: Color get() = parseHexColor(primaryHex, Color(0xFF3B82F6))
    val accentColor: Color get() = parseHexColor(accentHex, Color(0xFF10B981))
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        val cleaned = hex.trim()
        if (!cleaned.startsWith("#")) return fallback
        val raw = cleaned.substring(1)
        val argb = when (raw.length) {
            6 -> 0xFF000000L or raw.toLong(16)
            8 -> raw.toLong(16)
            else -> return fallback
        }
        Color(argb)
    } catch (_: Exception) {
        fallback
    }
}

object PresetKeyboardThemes {
    val presets: List<KeyboardThemePalette> = listOf(
        KeyboardThemePalette(
            id = "bengal_indigo",
            name = "Bengal Indigo",
            surfaceHex = "#0F172A",
            keyBgHex = "#1E293B",
            specialKeyBgHex = "#2A3852",
            keyTextHex = "#F8FAFC",
            primaryHex = "#3B82F6",
            accentHex = "#22D3EE",
            cornerRadiusDp = 10,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "sundarban_emerald",
            name = "Sundarban",
            surfaceHex = "#062019",
            keyBgHex = "#0F342A",
            specialKeyBgHex = "#17483B",
            keyTextHex = "#ECFDF5",
            primaryHex = "#10B981",
            accentHex = "#34D399",
            cornerRadiusDp = 12,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "padma_terracotta",
            name = "Terracotta",
            surfaceHex = "#F5ECE4",
            keyBgHex = "#FFFFFF",
            specialKeyBgHex = "#E7D8CB",
            keyTextHex = "#292524",
            primaryHex = "#C2410C",
            accentHex = "#EA580C",
            cornerRadiusDp = 10,
            isLight = true
        ),
        KeyboardThemePalette(
            id = "midnight_amoled",
            name = "AMOLED Onyx",
            surfaceHex = "#000000",
            keyBgHex = "#17171A",
            specialKeyBgHex = "#232329",
            keyTextHex = "#F4F4F5",
            primaryHex = "#06B6D4",
            accentHex = "#38BDF8",
            cornerRadiusDp = 8,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "dhaka_sakura",
            name = "Lotus Blush",
            surfaceHex = "#FCEBF0",
            keyBgHex = "#FFFFFF",
            specialKeyBgHex = "#F5D0DB",
            keyTextHex = "#3F1D2B",
            primaryHex = "#E11D48",
            accentHex = "#FB7185",
            cornerRadiusDp = 16,
            isLight = true
        ),
        KeyboardThemePalette(
            id = "cox_ocean",
            name = "Cox's Wave",
            surfaceHex = "#071E26",
            keyBgHex = "#0F313D",
            specialKeyBgHex = "#184656",
            keyTextHex = "#ECFEFF",
            primaryHex = "#06B6D4",
            accentHex = "#2DD4BF",
            cornerRadiusDp = 12,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "dhaka_cyber",
            name = "Dhaka Neon",
            surfaceHex = "#120D1E",
            keyBgHex = "#1E1730",
            specialKeyBgHex = "#2B2044",
            keyTextHex = "#F5F3FF",
            primaryHex = "#A855F7",
            accentHex = "#EC4899",
            cornerRadiusDp = 10,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "sonargaon_gold",
            name = "Royal Gold",
            surfaceHex = "#181512",
            keyBgHex = "#26211B",
            specialKeyBgHex = "#352E24",
            keyTextHex = "#FEF3C7",
            primaryHex = "#D97706",
            accentHex = "#FBBF24",
            cornerRadiusDp = 10,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "padma_sunset",
            name = "Padma Sunset",
            surfaceHex = "#1F1020",
            keyBgHex = "#311B33",
            specialKeyBgHex = "#432546",
            keyTextHex = "#FFF1F2",
            primaryHex = "#F43F5E",
            accentHex = "#FB923C",
            cornerRadiusDp = 12,
            isLight = false
        ),
        KeyboardThemePalette(
            id = "sylhet_tea",
            name = "Sylhet Tea",
            surfaceHex = "#EAF4EE",
            keyBgHex = "#FFFFFF",
            specialKeyBgHex = "#D1E7DA",
            keyTextHex = "#132A1F",
            primaryHex = "#15803D",
            accentHex = "#059669",
            cornerRadiusDp = 12,
            isLight = true
        ),
        KeyboardThemePalette(
            id = "arctic_frost",
            name = "Arctic Frost",
            surfaceHex = "#ECF3FA",
            keyBgHex = "#FFFFFF",
            specialKeyBgHex = "#D6E4F2",
            keyTextHex = "#0F172A",
            primaryHex = "#2563EB",
            accentHex = "#0284C7",
            cornerRadiusDp = 10,
            isLight = true
        ),
        KeyboardThemePalette(
            id = "midnight_crimson",
            name = "Crimson Noir",
            surfaceHex = "#120B0D",
            keyBgHex = "#221518",
            specialKeyBgHex = "#341F24",
            keyTextHex = "#FFE4E6",
            primaryHex = "#DC2626",
            accentHex = "#FB7185",
            cornerRadiusDp = 8,
            isLight = false
        )
    )

    private fun isLightSurface(hex: String): Boolean {
        val c = parseHexColor(hex, Color(0xFF0F172A))
        val perceivedLuminance = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        return perceivedLuminance > 0.55f
    }

    fun resolvePalette(settings: KeyboardSettings, customThemes: List<CustomTheme> = emptyList()): KeyboardThemePalette {
        presets.firstOrNull { it.id == settings.themeId }?.let { preset ->
            return preset.copy(cornerRadiusDp = settings.keyCornerRadiusDp.toInt().coerceIn(2, 22))
        }
        customThemes.firstOrNull { it.id == settings.themeId }?.let { custom ->
            return KeyboardThemePalette(
                id = custom.id,
                name = custom.name,
                surfaceHex = custom.surfaceHex,
                keyBgHex = custom.keyBgHex,
                specialKeyBgHex = custom.accentHex,
                keyTextHex = custom.keyTextHex,
                primaryHex = custom.primaryHex,
                accentHex = custom.accentHex,
                cornerRadiusDp = custom.safeKeyStyle().cornerDp,
                isLight = isLightSurface(custom.surfaceHex)
            )
        }
        return KeyboardThemePalette(
            id = "custom",
            name = "Custom Studio",
            surfaceHex = settings.customSurfaceHex,
            keyBgHex = settings.customKeyBgHex,
            specialKeyBgHex = settings.customSurfaceHex,
            keyTextHex = settings.customKeyTextHex,
            primaryHex = settings.customPrimaryHex,
            accentHex = settings.customPrimaryHex,
            cornerRadiusDp = settings.keyCornerRadiusDp.toInt().coerceIn(2, 22),
            isLight = isLightSurface(settings.customSurfaceHex)
        )
    }
}
