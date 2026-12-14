package com.example.engine

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.example.ui.theme.BalooDa2FontFamily
import com.example.ui.theme.BanglaBodyFontFamily
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.CaveatFontFamily
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.GaladaFontFamily
import com.example.ui.theme.HindSiliguriFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PacificoFontFamily
import com.example.ui.theme.PlayfairFontFamily
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class StyleCategory(val label: String) {
    ENGLISH("English (50)"),
    BANGLA("বাংলা (25)"),
    OTHER("অন্যান্য (25)")
}

enum class VisualFontChoice {
    DEFAULT_BODY,
    DISPLAY_GROTESK,
    PLAYFAIR_SERIF,
    JETBRAINS_MONO,
    PACIFICO_SCRIPT,
    CAVEAT_HAND,
    BANGLA_NOTO,
    BANGLA_HIND,
    BANGLA_BALOO,
    BANGLA_GALADA;

    fun toFontFamily(): FontFamily = when (this) {
        DEFAULT_BODY -> BodyFontFamily
        DISPLAY_GROTESK -> DisplayFontFamily
        PLAYFAIR_SERIF -> PlayfairFontFamily
        JETBRAINS_MONO -> JetBrainsMonoFontFamily
        PACIFICO_SCRIPT -> PacificoFontFamily
        CAVEAT_HAND -> CaveatFontFamily
        BANGLA_NOTO -> BanglaBodyFontFamily
        BANGLA_HIND -> HindSiliguriFontFamily
        BANGLA_BALOO -> BalooDa2FontFamily
        BANGLA_GALADA -> GaladaFontFamily
    }
}

data class CustomTextStyleRecord(
    val id: String,
    val name: String,
    val category: StyleCategory,
    val visualFont: VisualFontChoice = VisualFontChoice.DEFAULT_BODY,
    val prefix: String = "",
    val suffix: String = "",
    val separator: String = "",
    val combiningMarkCodePoint: Int? = null,
    val customFontPath: String? = null
)

data class TextStyleItem(
    val id: String,
    val name: String,
    val category: StyleCategory,
    val visualFont: VisualFontChoice,
    val isWordWrapper: Boolean = false,
    val isCustom: Boolean = false,
    val customFontPath: String? = null,
    private val transformFn: (String) -> String
) {
    fun apply(input: String): String = if (input.isEmpty()) "" else transformFn(input)

    fun resolveFontFamily(): FontFamily = TextStyleEngine.resolveFontFamily(this)
}

/**
 * Provides 100 distinct text & font styles: 50 English + 25 Bangla + 25 Other,
 * plus Normal default. Supports both per-character Unicode font transformations
 * and decorative word/phrase styling paired with visual FontFamilies.
 */
object TextStyleEngine {

    const val NORMAL_STYLE_ID = "normal"

    private const val UPPER_ASCII = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER_ASCII = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS_ASCII = "0123456789"

    private fun mapCodePoints(
        input: String,
        upper: List<String>? = null,
        lower: List<String>? = null,
        digits: List<String>? = null
    ): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            val uIdx = UPPER_ASCII.indexOf(ch)
            val lIdx = LOWER_ASCII.indexOf(ch)
            val dIdx = DIGITS_ASCII.indexOf(ch)
            when {
                uIdx >= 0 && upper != null && uIdx < upper.size -> sb.append(upper[uIdx])
                lIdx >= 0 && lower != null && lIdx < lower.size -> sb.append(lower[lIdx])
                dIdx >= 0 && digits != null && dIdx < digits.size -> sb.append(digits[dIdx])
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun rangeStrings(startCodePoint: Int, count: Int): List<String> =
        (0 until count).map { String(Character.toChars(startCodePoint + it)) }

    private fun splitCodePoints(input: String): List<String> {
        val out = ArrayList<String>(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            out.add(input.substring(i, (i + charCount).coerceAtMost(input.length)))
            i += charCount
        }
        return out
    }

    private fun splitGraphemeClusters(input: String): List<String> {
        val clusters = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val piece = input.substring(i, (i + charCount).coerceAtMost(input.length))
            val isSingleBmp = charCount == 1
            val ch = input[i]
            val isDependent = isSingleBmp && (
                ch in '\u09BE'..'\u09CD' ||
                    ch == '\u0981' || ch == '\u0982' || ch == '\u0983' ||
                    ch == '\u09D7' ||
                    ch in '\u0300'..'\u036F' ||
                    ch == '\uFE0F' || ch == '\u200D'
                )
            val prevEndsWithViramaOrZwj = current.isNotEmpty() &&
                (current.last() == '\u09CD' || current.last() == '\u200D')
            if (current.isEmpty() || isDependent || prevEndsWithViramaOrZwj) {
                current.append(piece)
            } else {
                clusters.add(current.toString())
                current.clear()
                current.append(piece)
            }
            i += charCount
        }
        if (current.isNotEmpty()) clusters.add(current.toString())
        return clusters
    }

    private fun combining(input: String, mark: Char, skipSpaces: Boolean = true): String {
        val sb = StringBuilder(input.length * 2)
        for (cluster in splitGraphemeClusters(input)) {
            sb.append(cluster)
            val isWhitespace = cluster.all { it.isWhitespace() }
            if (!(skipSpaces && isWhitespace)) {
                sb.append(mark)
            }
        }
        return sb.toString()
    }

    private fun wrap(prefix: String, suffix: String, innerTransform: (String) -> String = { it }): (String) -> String =
        { input -> "$prefix${innerTransform(input)}$suffix" }

    // --- Unicode Alphabet Tables ---
    private val serifBoldUpper = rangeStrings(0x1D400, 26)
    private val serifBoldLower = rangeStrings(0x1D41A, 26)
    private val serifBoldDigits = rangeStrings(0x1D7CE, 10)

    private val serifItalicUpper = rangeStrings(0x1D434, 26)
    private val serifItalicLower = listOf(
        "𝑎", "𝑏", "𝑐", "𝑑", "𝑒", "𝑓", "𝑔", "ℎ", "𝑖", "𝑗", "𝑘", "𝑙", "𝑚",
        "𝑛", "𝑜", "𝑝", "𝑞", "𝑟", "𝑠", "𝑡", "𝑢", "𝑣", "𝑤", "𝑥", "𝑦", "𝑧"
    )

    private val serifBoldItalicUpper = rangeStrings(0x1D468, 26)
    private val serifBoldItalicLower = rangeStrings(0x1D482, 26)

    private val sansUpper = rangeStrings(0x1D5A0, 26)
    private val sansLower = rangeStrings(0x1D5BA, 26)
    private val sansDigits = rangeStrings(0x1D7E2, 10)

    private val sansBoldUpper = rangeStrings(0x1D5D4, 26)
    private val sansBoldLower = rangeStrings(0x1D5EE, 26)
    private val sansBoldDigits = rangeStrings(0x1D7EC, 10)

    private val sansItalicUpper = rangeStrings(0x1D608, 26)
    private val sansItalicLower = rangeStrings(0x1D622, 26)

    private val sansBoldItalicUpper = rangeStrings(0x1D63C, 26)
    private val sansBoldItalicLower = rangeStrings(0x1D656, 26)

    private val scriptUpper = listOf(
        "𝒜", "ℬ", "𝒞", "𝒟", "ℰ", "ℱ", "𝒢", "ℋ", "ℐ", "𝒥", "𝒦", "ℒ", "ℳ",
        "𝒩", "𝒪", "𝒫", "𝒬", "ℛ", "𝒮", "𝒯", "𝒰", "𝒱", "𝒲", "𝒳", "𝒴", "𝒵"
    )
    private val scriptLower = listOf(
        "𝒶", "𝒷", "𝒸", "𝒹", "ℯ", "𝒻", "ℊ", "𝒽", "𝒾", "𝒿", "𝓀", "𝓁", "𝓂",
        "𝓃", "ℴ", "𝓅", "𝓆", "𝓇", "𝓈", "𝓉", "𝓊", "𝓋", "𝓌", "𝓍", "𝓎", "𝓏"
    )

    private val boldScriptUpper = rangeStrings(0x1D4D0, 26)
    private val boldScriptLower = rangeStrings(0x1D4EA, 26)

    private val frakturUpper = listOf(
        "𝔄", "𝔅", "ℭ", "𝔇", "𝔈", "𝔉", "𝔊", "ℌ", "ℑ", "𝔍", "𝔎", "𝔏", "𝔐",
        "𝔑", "𝔒", "𝔓", "𝔔", "ℜ", "𝔖", "𝔗", "𝔘", "𝔙", "𝔚", "𝔛", "𝔜", "ℨ"
    )
    private val frakturLower = rangeStrings(0x1D51E, 26)

    private val boldFrakturUpper = rangeStrings(0x1D56C, 26)
    private val boldFrakturLower = rangeStrings(0x1D586, 26)

    private val doubleStruckUpper = listOf(
        "𝔸", "𝔹", "ℂ", "𝔻", "𝔼", "𝔽", "𝔾", "ℍ", "𝕀", "𝕁", "𝕂", "𝕃", "𝕄",
        "ℕ", "𝕆", "ℙ", "ℚ", "ℝ", "𝕊", "𝕋", "𝕌", "𝕍", "𝕎", "𝕏", "𝕐", "ℤ"
    )
    private val doubleStruckLower = rangeStrings(0x1D552, 26)
    private val doubleStruckDigits = rangeStrings(0x1D7D8, 10)

    private val monoUpper = rangeStrings(0x1D670, 26)
    private val monoLower = rangeStrings(0x1D68A, 26)
    private val monoDigits = rangeStrings(0x1D7F6, 10)

    private val smallCapsLower = listOf(
        "ᴀ", "ʙ", "ᴄ", "ᴅ", "ᴇ", "ғ", "ɢ", "ʜ", "ɪ", "ᴊ", "ᴋ", "ʟ", "ᴍ",
        "ɴ", "ᴏ", "ᴘ", "ǫ", "ʀ", "s", "ᴛ", "ᴜ", "ᴠ", "ᴡ", "x", "ʏ", "ᴢ"
    )

    private val fullwidthUpper = rangeStrings(0xFF21, 26)
    private val fullwidthLower = rangeStrings(0xFF41, 26)
    private val fullwidthDigits = rangeStrings(0xFF10, 10)

    private val circledUpper = rangeStrings(0x24B6, 26)
    private val circledLower = rangeStrings(0x24D0, 26)
    private val circledDigits = listOf("⓪", "①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨")

    private val darkCircledUpper = rangeStrings(0x1F150, 26)
    private val darkCircledDigits = listOf("⓿", "❶", "❷", "❸", "❹", "❺", "❻", "❼", "❽", "❾")

    private val squaredUpper = rangeStrings(0x1F130, 26)
    private val darkSquaredUpper = rangeStrings(0x1F170, 26)

    private val parenthesizedLower = rangeStrings(0x249C, 26)
    private val parenthesizedDigits = listOf("(0)", "⑴", "⑵", "⑶", "⑷", "⑸", "⑹", "⑺", "⑻", "⑼")

    private val superscriptUpper = listOf(
        "ᴬ", "ᴮ", "ᶜ", "ᴰ", "ᴱ", "ᶠ", "ᴳ", "ᴴ", "ᴵ", "ᴶ", "ᴷ", "ᴸ", "ᴹ",
        "ᴺ", "ᴼ", "ᴾ", "ᵠ", "ᴿ", "ˢ", "ᵀ", "ᵁ", "ⱽ", "ᵂ", "ˣ", "ʸ", "ᶻ"
    )
    private val superscriptLower = listOf(
        "ᵃ", "ᵇ", "ᶜ", "ᵈ", "ᵉ", "ᶠ", "ᵍ", "ʰ", "ⁱ", "ʲ", "ᵏ", "ˡ", "ᵐ",
        "ⁿ", "ᵒ", "ᵖ", "ᵠ", "ʳ", "ˢ", "ᵗ", "ᵘ", "ᵛ", "ʷ", "ˣ", "ʸ", "ᶻ"
    )
    private val superscriptDigits = listOf("⁰", "¹", "²", "³", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹")

    private val upsideDownMap: Map<Char, String> = mapOf(
        'a' to "ɐ", 'b' to "q", 'c' to "ɔ", 'd' to "p", 'e' to "ǝ", 'f' to "ɟ",
        'g' to "ƃ", 'h' to "ɥ", 'i' to "ı", 'j' to "ɾ", 'k' to "ʞ", 'l' to "l",
        'm' to "ɯ", 'n' to "u", 'o' to "o", 'p' to "d", 'q' to "b", 'r' to "ɹ",
        's' to "s", 't' to "ʇ", 'u' to "n", 'v' to "ʌ", 'w' to "ʍ", 'x' to "x",
        'y' to "ʎ", 'z' to "z",
        'A' to "∀", 'B' to "𐐒", 'C' to "Ɔ", 'D' to "ᗡ", 'E' to "Ǝ", 'F' to "Ⅎ",
        'G' to "פ", 'H' to "H", 'I' to "I", 'J' to "ſ", 'K' to "ʞ", 'L' to "˥",
        'M' to "W", 'N' to "N", 'O' to "O", 'P' to "Ԁ", 'Q' to "Ό", 'R' to "ᴚ",
        'S' to "S", 'T' to "⊥", 'U' to "∩", 'V' to "Λ", 'W' to "M", 'X' to "X",
        'Y' to "⅄", 'Z' to "Z",
        '1' to "Ɩ", '2' to "ᄅ", '3' to "Ɛ", '4' to "ㄣ", '5' to "ϛ",
        '6' to "9", '7' to "ㄥ", '8' to "8", '9' to "6", '0' to "0",
        '?' to "¿", '!' to "¡", '.' to "˙", ',' to "'"
    )

    private fun upsideDown(input: String): String =
        splitCodePoints(input).asReversed().joinToString("") { token ->
            if (token.length == 1) upsideDownMap[token[0]] ?: token else token
        }

    private fun aestheticSpaced(input: String): String {
        val full = mapCodePoints(input, fullwidthUpper, fullwidthLower, fullwidthDigits)
        return splitGraphemeClusters(full).joinToString(" ")
    }

    private fun banglaSpaced(input: String): String {
        // Group Bangla base char + following vowel kars/virama conjunct clusters cleanly
        return splitGraphemeClusters(input).joinToString(" ")
    }

    // -------------------------------------------------------------------------
    // 50 ENGLISH STYLES
    // -------------------------------------------------------------------------
    val englishStyles: List<TextStyleItem> = listOf(
        TextStyleItem("en_01_serif_bold", "Bold Serif", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF) {
            mapCodePoints(it, serifBoldUpper, serifBoldLower, serifBoldDigits)
        },
        TextStyleItem("en_02_serif_italic", "Italic Serif", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF) {
            mapCodePoints(it, serifItalicUpper, serifItalicLower)
        },
        TextStyleItem("en_03_serif_bold_italic", "Bold Italic", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF) {
            mapCodePoints(it, serifBoldItalicUpper, serifBoldItalicLower)
        },
        TextStyleItem("en_04_sans", "Clean Sans", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it, sansUpper, sansLower, sansDigits)
        },
        TextStyleItem("en_05_sans_bold", "Sans Bold", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it, sansBoldUpper, sansBoldLower, sansBoldDigits)
        },
        TextStyleItem("en_06_sans_italic", "Sans Italic", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it, sansItalicUpper, sansItalicLower)
        },
        TextStyleItem("en_07_sans_bold_italic", "Sans Bold Italic", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it, sansBoldItalicUpper, sansBoldItalicLower)
        },
        TextStyleItem("en_08_script", "Cursive Script", StyleCategory.ENGLISH, VisualFontChoice.PACIFICO_SCRIPT) {
            mapCodePoints(it, scriptUpper, scriptLower)
        },
        TextStyleItem("en_09_bold_script", "Royal Script", StyleCategory.ENGLISH, VisualFontChoice.PACIFICO_SCRIPT) {
            mapCodePoints(it, boldScriptUpper, boldScriptLower)
        },
        TextStyleItem("en_10_fraktur", "Gothic Fraktur", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF) {
            mapCodePoints(it, frakturUpper, frakturLower)
        },
        TextStyleItem("en_11_bold_fraktur", "Bold Gothic", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF) {
            mapCodePoints(it, boldFrakturUpper, boldFrakturLower)
        },
        TextStyleItem("en_12_double_struck", "Double Struck", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it, doubleStruckUpper, doubleStruckLower, doubleStruckDigits)
        },
        TextStyleItem("en_13_monospace", "Typewriter Mono", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO) {
            mapCodePoints(it, monoUpper, monoLower, monoDigits)
        },
        TextStyleItem("en_14_small_caps", "Small Caps", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it, null, smallCapsLower)
        },
        TextStyleItem("en_15_fullwidth", "Vaporwave Wide", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO) {
            mapCodePoints(it, fullwidthUpper, fullwidthLower, fullwidthDigits)
        },
        TextStyleItem("en_16_circled", "Bubble Light", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it, circledUpper, circledLower, circledDigits)
        },
        TextStyleItem("en_17_circled_dark", "Bubble Dark", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it.uppercase(), darkCircledUpper, null, darkCircledDigits)
        },
        TextStyleItem("en_18_squared", "Squared Light", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it.uppercase(), squaredUpper)
        },
        TextStyleItem("en_19_squared_dark", "Squared Dark", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            mapCodePoints(it.uppercase(), darkSquaredUpper)
        },
        TextStyleItem("en_20_parenthesized", "Parenthesized", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it.lowercase(), null, parenthesizedLower, parenthesizedDigits)
        },
        TextStyleItem("en_21_superscript", "Tiny Superscript", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            mapCodePoints(it, superscriptUpper, superscriptLower, superscriptDigits)
        },
        TextStyleItem("en_22_upside_down", "Upside Down", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND) {
            upsideDown(it)
        },
        TextStyleItem("en_23_strikethrough", "Strikethrough", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0336')
        },
        TextStyleItem("en_24_tilde_strike", "Wavy Cross", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0335')
        },
        TextStyleItem("en_25_slash_through", "Slashed Text", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO) {
            combining(it, '\u0337')
        },
        TextStyleItem("en_26_underline", "Underline", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0332')
        },
        TextStyleItem("en_27_double_underline", "Double Underline", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0333')
        },
        TextStyleItem("en_28_overline", "Overline", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0305')
        },
        TextStyleItem("en_29_dot_above", "Starry Dots", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND) {
            combining(it, '\u0307')
        },
        TextStyleItem("en_30_ring_above", "Halo Ring", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND) {
            combining(it, '\u030A')
        },
        TextStyleItem("en_31_wavy_mid", "Glitch Wave", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO) {
            combining(it, '\u0334')
        },
        TextStyleItem("en_32_seagull_below", "Seagull Curve", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND) {
            combining(it, '\u033C')
        },
        TextStyleItem("en_33_bridge_above", "Arch Bridge", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO) {
            combining(it, '\u0346')
        },
        TextStyleItem("en_34_aesthetic_spaced", "Aesthetic Spaced", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK) {
            aestheticSpaced(it)
        },
        TextStyleItem("en_35_sparkle_bold", "Sparkle Serif", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF, true) {
            wrap("✦ ", " ✦") { s -> mapCodePoints(s, serifBoldUpper, serifBoldLower, serifBoldDigits) }(it)
        },
        TextStyleItem("en_36_crown_script", "Crown Script", StyleCategory.ENGLISH, VisualFontChoice.PACIFICO_SCRIPT, true) {
            wrap("👑 ", " 👑") { s -> mapCodePoints(s, boldScriptUpper, boldScriptLower) }(it)
        },
        TextStyleItem("en_37_cyber_mono", "Cyber Frame", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO, true) {
            wrap("『", "』") { s -> mapCodePoints(s, monoUpper, monoLower, monoDigits) }(it)
        },
        TextStyleItem("en_38_royal_gothic", "Royal Gothic", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF, true) {
            wrap("꧁", "꧂") { s -> mapCodePoints(s, boldFrakturUpper, boldFrakturLower) }(it)
        },
        TextStyleItem("en_39_lightning_sans", "Electric Sans", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK, true) {
            wrap("⚡", "⚡") { s -> mapCodePoints(s, sansBoldUpper, sansBoldLower, sansBoldDigits) }(it)
        },
        TextStyleItem("en_40_pixel_shade", "Retro Shade", StyleCategory.ENGLISH, VisualFontChoice.JETBRAINS_MONO, true) {
            wrap("░▒▓ ", " ▓▒░") { s -> mapCodePoints(s, monoUpper, monoLower, monoDigits) }(it)
        },
        TextStyleItem("en_41_arrow_caps", "Arrow Caps", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK, true) {
            wrap("➳ ", " ➳") { s -> mapCodePoints(s, null, smallCapsLower) }(it)
        },
        TextStyleItem("en_42_curly_swirl", "Heart Swirl", StyleCategory.ENGLISH, VisualFontChoice.PACIFICO_SCRIPT, true) {
            wrap("ღ ", " ღ") { s -> mapCodePoints(s, scriptUpper, scriptLower) }(it)
        },
        TextStyleItem("en_43_star_bubble", "Star Bubble", StyleCategory.ENGLISH, VisualFontChoice.DEFAULT_BODY, true) {
            wrap("★ ", " ★") { s -> mapCodePoints(s, circledUpper, circledLower, circledDigits) }(it)
        },
        TextStyleItem("en_44_corner_serif", "Editorial Frame", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF, true) {
            wrap("「", "」") { s -> mapCodePoints(s, serifBoldItalicUpper, serifBoldItalicLower) }(it)
        },
        TextStyleItem("en_45_quote_double", "Double Quote", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK, true) {
            wrap("❝ ", " ❞") { s -> mapCodePoints(s, doubleStruckUpper, doubleStruckLower, doubleStruckDigits) }(it)
        },
        TextStyleItem("en_46_wing_italic", "Winged Italic", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND, true) {
            wrap("༺ ", " ༻") { s -> mapCodePoints(s, sansItalicUpper, sansItalicLower) }(it)
        },
        TextStyleItem("en_47_melody_sans", "Melody Note", StyleCategory.ENGLISH, VisualFontChoice.CAVEAT_HAND, true) {
            wrap("♪ ", " ♫") { s -> mapCodePoints(s, sansBoldItalicUpper, sansBoldItalicLower) }(it)
        },
        TextStyleItem("en_48_diamond_bold", "Diamond Crest", StyleCategory.ENGLISH, VisualFontChoice.PLAYFAIR_SERIF, true) {
            wrap("❖ ", " ❖") { s -> mapCodePoints(s, serifBoldUpper, serifBoldLower, serifBoldDigits) }(it)
        },
        TextStyleItem("en_49_blossom_script", "Floral Cursive", StyleCategory.ENGLISH, VisualFontChoice.PACIFICO_SCRIPT, true) {
            wrap("✿ ", " ✿") { s -> mapCodePoints(s, boldScriptUpper, boldScriptLower) }(it)
        },
        TextStyleItem("en_50_neon_box", "Neon Block", StyleCategory.ENGLISH, VisualFontChoice.DISPLAY_GROTESK, true) {
            wrap("【", "】") { s -> mapCodePoints(s.uppercase(), darkCircledUpper, null, darkCircledDigits) }(it)
        }
    )

    // -------------------------------------------------------------------------
    // 25 BANGLA STYLES
    // -------------------------------------------------------------------------
    val banglaStyles: List<TextStyleItem> = listOf(
        TextStyleItem("bn_01_shonar_galada", "সোনার গ্যালাডা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("✦ ", " ✦")(it)
        },
        TextStyleItem("bn_02_baloo_rounded", "বালু রাউন্ডেড", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO, true) {
            wrap("「", "」")(it)
        },
        TextStyleItem("bn_03_hind_modern", "হিন্দ সিলিগুড়ি", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND, true) {
            wrap("『", "』")(it)
        },
        TextStyleItem("bn_04_underline", "আন্ডারলাইন বাংলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_NOTO) {
            combining(it, '\u0332')
        },
        TextStyleItem("bn_05_double_line", "ডাবল লাইন", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND) {
            combining(it, '\u0333')
        },
        TextStyleItem("bn_06_strike", "ক্রস স্ট্রাইক", StyleCategory.BANGLA, VisualFontChoice.BANGLA_NOTO) {
            combining(it, '\u0336')
        },
        TextStyleItem("bn_07_overline", "ওভারলাইন", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO) {
            combining(it, '\u0305')
        },
        TextStyleItem("bn_08_wavy_tilde", "ঢেউ বাংলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA) {
            combining(it, '\u0334')
        },
        TextStyleItem("bn_09_dotted", "তারা ডট", StyleCategory.BANGLA, VisualFontChoice.BANGLA_NOTO) {
            combining(it, '\u0307')
        },
        TextStyleItem("bn_10_royal_crest", "রাজকীয় বাংলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("꧁༒ ", " ༒꧂")(it)
        },
        TextStyleItem("bn_11_padma_flower", "পদ্ম পুষ্প", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO, true) {
            wrap("✿ ", " ✿")(it)
        },
        TextStyleItem("bn_12_star_shimmer", "তারা ঝিলিক", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("★彡 ", " 彡★")(it)
        },
        TextStyleItem("bn_13_wing_kavya", "কাব্য ডানা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("༺ ", " ༻")(it)
        },
        TextStyleItem("bn_14_diamond_seal", "হীরা সীল", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND, true) {
            wrap("❖ ", " ❖")(it)
        },
        TextStyleItem("bn_15_heart_love", "হৃদয় ঘেরা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO, true) {
            wrap("ღ ", " ღ")(it)
        },
        TextStyleItem("bn_16_quote_kotha", "কথা উদ্ধৃতি", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND, true) {
            wrap("❝ ", " ❞")(it)
        },
        TextStyleItem("bn_17_bold_bracket", "বোল্ড ব্লক", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO, true) {
            wrap("【", "】")(it)
        },
        TextStyleItem("bn_18_sparkle_bijoy", "দীপ্তি স্টাইল", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("✧･ﾟ ", " ･ﾟ✧")(it)
        },
        TextStyleItem("bn_19_green_bengal", "সবুজ বাংলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND, true) {
            wrap("🌿 ", " 🌿")(it)
        },
        TextStyleItem("bn_20_moon_night", "চাঁদ ও তারা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("🌙 ", " ✨")(it)
        },
        TextStyleItem("bn_21_music_gaan", "সুরের ভেলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_BALOO, true) {
            wrap("♪ ", " ♫")(it)
        },
        TextStyleItem("bn_22_crown_nawab", "নবাবী মুকুট", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA, true) {
            wrap("👑 ", " 👑")(it)
        },
        TextStyleItem("bn_23_pixel_retro", "পিক্সেল বর্ডার", StyleCategory.BANGLA, VisualFontChoice.BANGLA_NOTO, true) {
            wrap("░▒▓ ", " ▓▒░")(it)
        },
        TextStyleItem("bn_24_slash", "স্ল্যাশ বাংলা", StyleCategory.BANGLA, VisualFontChoice.BANGLA_HIND) {
            combining(it, '\u0337')
        },
        TextStyleItem("bn_25_spaced_art", "শিল্প স্পেস", StyleCategory.BANGLA, VisualFontChoice.BANGLA_GALADA) {
            banglaSpaced(it)
        }
    )

    // -------------------------------------------------------------------------
    // 25 OTHER STYLES (Symbols, Kaomoji, Decorative, Social & Universal)
    // -------------------------------------------------------------------------
    val otherStyles: List<TextStyleItem> = listOf(
        TextStyleItem("ot_01_kaomoji_smile", "Happy Kaomoji", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "(｡♥‿♥｡) $it"
        },
        TextStyleItem("ot_02_kaomoji_sparkle", "Magic Star", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧ $it"
        },
        TextStyleItem("ot_03_sword_gamer", "Gamer Blade", StyleCategory.OTHER, VisualFontChoice.DISPLAY_GROTESK, true) {
            "▄︻デ $it ══━一"
        },
        TextStyleItem("ot_04_fire_hype", "Fire Hype", StyleCategory.OTHER, VisualFontChoice.DISPLAY_GROTESK, true) {
            "🔥⚡ $it ⚡🔥"
        },
        TextStyleItem("ot_05_wing_angel", "Angel Wings", StyleCategory.OTHER, VisualFontChoice.CAVEAT_HAND, true) {
            "⋆｡°✩ $it ✩°｡⋆"
        },
        TextStyleItem("ot_06_wave_ocean", "Ocean Wave", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "〰️🌊 $it 🌊〰️"
        },
        TextStyleItem("ot_07_heart_arrow", "Cupid Arrow", StyleCategory.OTHER, VisualFontChoice.PACIFICO_SCRIPT, true) {
            "💘➶ $it ➶💘"
        },
        TextStyleItem("ot_08_butterfly", "Butterfly", StyleCategory.OTHER, VisualFontChoice.CAVEAT_HAND, true) {
            "🦋✨ $it ✨🦋"
        },
        TextStyleItem("ot_09_brackets_double", "Double Bar", StyleCategory.OTHER, VisualFontChoice.JETBRAINS_MONO, true) {
            "║█║ $it ║█║"
        },
        TextStyleItem("ot_10_arrow_double", "Chevron Tag", StyleCategory.OTHER, VisualFontChoice.DISPLAY_GROTESK, true) {
            "»——► $it ◄——«"
        },
        TextStyleItem("ot_11_snowflake", "Winter Frost", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "❄️❅ $it ❅❄️"
        },
        TextStyleItem("ot_12_trophy_vip", "VIP Trophy", StyleCategory.OTHER, VisualFontChoice.DISPLAY_GROTESK, true) {
            "🏆♛ $it ♛🏆"
        },
        TextStyleItem("ot_13_rose_bloom", "Rose Bloom", StyleCategory.OTHER, VisualFontChoice.PLAYFAIR_SERIF, true) {
            "🌹❦ $it ❦🌹"
        },
        TextStyleItem("ot_14_star_orbit", "Cosmic Orbit", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "⋆.ೃ࿔*:･ $it ･:*࿔ೃ.⋆"
        },
        TextStyleItem("ot_15_code_tag", "Code Tag", StyleCategory.OTHER, VisualFontChoice.JETBRAINS_MONO, true) {
            "<$it />"
        },
        TextStyleItem("ot_16_hash_banner", "Hash Banner", StyleCategory.OTHER, VisualFontChoice.JETBRAINS_MONO, true) {
            "#══ $it ══#"
        },
        TextStyleItem("ot_17_sun_rays", "Golden Sun", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "☀️❂ $it ❂☀️"
        },
        TextStyleItem("ot_18_diamond_line", "Gem Divider", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY, true) {
            "◈━◈ $it ◈━◈"
        },
        TextStyleItem("ot_19_rainbow_arc", "Rainbow Arc", StyleCategory.OTHER, VisualFontChoice.CAVEAT_HAND, true) {
            "🌈✨ $it ✨🌈"
        },
        TextStyleItem("ot_20_check_verified", "Verified Tag", StyleCategory.OTHER, VisualFontChoice.DISPLAY_GROTESK, true) {
            "☑️ $it ✓"
        },
        TextStyleItem("ot_21_dot_chain", "Dot Chain", StyleCategory.OTHER, VisualFontChoice.JETBRAINS_MONO) {
            splitGraphemeClusters(it).joinToString("•")
        },
        TextStyleItem("ot_22_tilde_chain", "Tilde Chain", StyleCategory.OTHER, VisualFontChoice.CAVEAT_HAND) {
            splitGraphemeClusters(it).joinToString("~")
        },
        TextStyleItem("ot_23_x_below", "Crossed Below", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0353')
        },
        TextStyleItem("ot_24_ring_below", "Circle Below", StyleCategory.OTHER, VisualFontChoice.DEFAULT_BODY) {
            combining(it, '\u0325')
        },
        TextStyleItem("ot_25_plus_below", "Plus Accent", StyleCategory.OTHER, VisualFontChoice.JETBRAINS_MONO) {
            combining(it, '\u031F')
        }
    )

    private val builtInStyles: List<TextStyleItem> = englishStyles + banglaStyles + otherStyles

    private val customTypefaceCache = ConcurrentHashMap<String, FontFamily>()

    @Volatile
    private var registeredCustomRecords: List<CustomTextStyleRecord> = emptyList()

    @Volatile
    private var registeredCustomItems: List<TextStyleItem> = emptyList()

    val allStyles: List<TextStyleItem>
        get() = if (registeredCustomItems.isEmpty()) builtInStyles else builtInStyles + registeredCustomItems

    fun setCustomStyles(records: List<CustomTextStyleRecord>) {
        registeredCustomRecords = records
        registeredCustomItems = records.map { record -> toTextStyleItem(record) }
        val validPaths = records.mapNotNull { it.customFontPath }.toSet()
        customTypefaceCache.keys.retainAll(validPaths)
    }

    fun getCustomStyles(category: StyleCategory? = null): List<CustomTextStyleRecord> {
        val all = registeredCustomRecords
        return if (category == null) all else all.filter { it.category == category }
    }

    fun resolveFontFamily(item: TextStyleItem): FontFamily {
        val path = item.customFontPath
        if (!path.isNullOrBlank()) {
            customTypefaceCache[path]?.let { return it }
            val loaded = runCatching {
                val file = File(path)
                if (file.exists() && file.isFile && file.length() > 128L) {
                    FontFamily(Typeface.createFromFile(file))
                } else {
                    null
                }
            }.getOrNull()
            if (loaded != null) {
                customTypefaceCache[path] = loaded
                return loaded
            }
        }
        return item.visualFont.toFontFamily()
    }

    private fun toTextStyleItem(record: CustomTextStyleRecord): TextStyleItem {
        val markChar = record.combiningMarkCodePoint
            ?.takeIf { it in 0x0300..0x036F }
            ?.toChar()
        val hasWrapper = record.prefix.isNotEmpty() || record.suffix.isNotEmpty()
        return TextStyleItem(
            id = record.id,
            name = record.name,
            category = record.category,
            visualFont = record.visualFont,
            isWordWrapper = hasWrapper,
            isCustom = true,
            customFontPath = record.customFontPath
        ) { input ->
            var transformed = input
            if (markChar != null) {
                transformed = combining(transformed, markChar)
            }
            if (record.separator.isNotEmpty()) {
                transformed = splitGraphemeClusters(transformed).joinToString(record.separator)
            }
            if (hasWrapper) {
                transformed = "${record.prefix}$transformed${record.suffix}"
            }
            transformed
        }
    }

    fun findStyle(styleId: String): TextStyleItem? {
        if (styleId == NORMAL_STYLE_ID || styleId.isBlank()) return null
        return registeredCustomItems.firstOrNull { it.id == styleId }
            ?: builtInStyles.firstOrNull { it.id == styleId }
    }

    fun stylesForCategory(category: StyleCategory): List<TextStyleItem> {
        val customForCat = registeredCustomItems.filter { it.category == category }
        val builtInForCat = when (category) {
            StyleCategory.ENGLISH -> englishStyles
            StyleCategory.BANGLA -> banglaStyles
            StyleCategory.OTHER -> otherStyles
        }
        return if (customForCat.isEmpty()) builtInForCat else customForCat + builtInForCat
    }

    fun applyStyle(text: String, styleId: String): String {
        val style = findStyle(styleId) ?: return text
        return style.apply(text)
    }
}
