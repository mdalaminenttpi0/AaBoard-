package com.example.engine

/**
 * Hidden superscripts, fractions, subscripts, and math symbols mapped to number keys (1–0 and ১–০).
 */
object NumberHiddenKeys {

    private val variantsByAsciiDigit: Map<Char, List<String>> = mapOf(
        '1' to listOf("¹", "½", "⅓", "¼", "⅕", "⅙", "⅐", "⅛", "⅑", "⅒", "₁"),
        '2' to listOf("²", "⅔", "⅖", "₂"),
        '3' to listOf("³", "¾", "⅗", "⅜", "₃"),
        '4' to listOf("⁴", "⅘", "₄"),
        '5' to listOf("⁵", "⅚", "⅝", "₅"),
        '6' to listOf("⁶", "₆"),
        '7' to listOf("⁷", "⅞", "₇"),
        '8' to listOf("⁸", "₈", "∞"),
        '9' to listOf("⁹", "₉"),
        '0' to listOf("⁰", "ⁿ", "∅", "₀", "°", "‰")
    )

    private val banglaToAsciiDigit: Map<Char, Char> = mapOf(
        '১' to '1', '২' to '2', '৩' to '3', '৪' to '4', '৫' to '5',
        '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9', '০' to '0'
    )

    private val qwertyTopRowToAsciiDigit: Map<Char, Char> = mapOf(
        'q' to '1', 'w' to '2', 'e' to '3', 'r' to '4', 't' to '5',
        'y' to '6', 'u' to '7', 'i' to '8', 'o' to '9', 'p' to '0'
    )

    private val asciiToBanglaDigit: Map<Char, String> = mapOf(
        '1' to "১", '2' to "২", '3' to "৩", '4' to "৪", '5' to "৫",
        '6' to "৬", '7' to "৭", '8' to "৮", '9' to "৯", '0' to "০"
    )

    fun variantsForNumberKey(keyLabel: String): List<String> {
        val ch = keyLabel.firstOrNull() ?: return emptyList()
        val ascii = banglaToAsciiDigit[ch] ?: ch
        return variantsByAsciiDigit[ascii].orEmpty()
    }

    fun hintForNumberKey(keyLabel: String): String? {
        return variantsForNumberKey(keyLabel).firstOrNull()
    }

    fun qwertyHiddenOptions(ch: Char, useBanglaDigit: Boolean): List<String> {
        val ascii = qwertyTopRowToAsciiDigit[ch.lowercaseChar()] ?: return emptyList()
        val primaryDigit = if (useBanglaDigit) asciiToBanglaDigit[ascii] ?: ascii.toString() else ascii.toString()
        return listOf(primaryDigit) + variantsByAsciiDigit[ascii].orEmpty()
    }

    fun bijoyRow1HiddenOptions(index: Int): List<String> {
        val asciiDigits = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')
        val ascii = asciiDigits.getOrNull(index) ?: return emptyList()
        val banglaDigit = asciiToBanglaDigit[ascii] ?: ascii.toString()
        return listOf(banglaDigit) + variantsByAsciiDigit[ascii].orEmpty()
    }

    val banglaIndependentVowels: List<String> = listOf(
        "অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও", "ঔ"
    )

    private val bijoyGlyphVariants: Map<String, List<String>> = mapOf(
        "া" to listOf("আ", "অ", "৳"),
        "অ" to listOf("আ", "অ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও", "ঔ"),
        "ি" to listOf("ই", "ঈ", "ঃ"),
        "ী" to listOf("ঈ", "ই"),
        "ু" to listOf("উ", "ঊ", "ঁ"),
        "ূ" to listOf("ঊ", "উ"),
        "ৃ" to listOf("ঋ", "ৎ"),
        "ে" to listOf("এ", "ঐ"),
        "ৈ" to listOf("ঐ", "এ"),
        "ো" to listOf("ও", "ঔ"),
        "ৌ" to listOf("ঔ", "ও"),
        "্" to listOf("আ", "অ", "ই", "উ", "এ", "ও", "ৎ", "ঃ", "ঁ", "৳")
    )

    private val bijoyGlyphHints: Map<String, String> = mapOf(
        "া" to "আ",
        "অ" to "আ",
        "ি" to "ই",
        "ী" to "ঈ",
        "ু" to "উ",
        "ূ" to "ঊ",
        "ৃ" to "ঋ",
        "ে" to "এ",
        "ৈ" to "ঐ",
        "ো" to "ও",
        "ৌ" to "ঔ"
    )

    fun bijoyHiddenOptionsForGlyph(glyph: String): List<String> =
        bijoyGlyphVariants[glyph].orEmpty()

    fun bijoyHintForGlyph(glyph: String): String? =
        bijoyGlyphHints[glyph]

    private val avroSecondaryOptions: Map<Char, List<String>> = mapOf(
        'a' to listOf("আ", "া", "অ", "ৎ", "@"),
        's' to listOf("স", "শ", "ষ", "ঃ", "#"),
        'd' to listOf("দ", "ড", "ধ", "ঢ", "ঁ", "$"),
        'f' to listOf("ফ", "৳", "%"),
        'g' to listOf("গ", "ঘ", "&"),
        'h' to listOf("হ", "ঃ", "-"),
        'j' to listOf("জ", "ঝ", "ঞ", "+"),
        'k' to listOf("ক", "খ", "ক্ষ", "("),
        'l' to listOf("ল", ")"),
        'z' to listOf("য", "য়", "্য", "*"),
        'x' to listOf("ক্স", "\""),
        'c' to listOf("চ", "ছ", "'"),
        'v' to listOf("ভ", ":"),
        'b' to listOf("ব", "ভ", ";"),
        'n' to listOf("ন", "ণ", "ঙ", "ং", "!"),
        'm' to listOf("ম", "?")
    )

    fun avroHiddenOptionsForChar(ch: Char): List<String> {
        val lower = ch.lowercaseChar()
        avroSecondaryOptions[lower]?.let { return it }
        return when (lower) {
            'e' -> listOf("৩", "এ", "ঐ", "ে", "ৈ")
            'i' -> listOf("৮", "ই", "ঈ", "ি", "ী")
            'o' -> listOf("৯", "অ", "ও", "ঔ", "ো", "ৌ")
            'u' -> listOf("৭", "উ", "ঊ", "ু", "ূ")
            'r' -> listOf("৪", "র", "ড়", "ঢ়", "ঋ", "ৃ")
            't' -> listOf("৫", "ত", "ট", "থ", "ঠ", "ৎ")
            else -> qwertyHiddenOptions(lower, useBanglaDigit = true)
        }
    }

    val banglaCommonConjuncts: List<String> = listOf(
        "ক্ষ", "জ্ঞ", "ত্র", "শ্র", "ঙ্গ", "ঞ্চ", "ঞ্জ", "ন্ত", "ন্দ",
        "ম্প", "স্ত", "স্ব", "ক্ত", "ত্ত", "দ্দ", "দ্ধ", "ন্ন", "ন্ম",
        "হ্ম", "্র", "্য", "র্", "ৎ", "ঃ", "ঁ"
    )

    data class QuickPhraseCategory(
        val id: String,
        val label: String,
        val phrases: List<String>
    )

    val quickPhraseCategories: List<QuickPhraseCategory> = listOf(
        QuickPhraseCategory(
            id = "bn_greetings",
            label = "বাংলা শুভেচ্ছা",
            phrases = listOf(
                "আসসালামু আলাইকুম",
                "ওয়ালাইকুম আসসালাম",
                "কেমন আছেন?",
                "আলহামদুলিল্লাহ, ভালো আছি",
                "ধন্যবাদ ভাই",
                "অনেক অনেক ধন্যবাদ ❤️",
                "শুভ সকাল ☀️",
                "শুভ রাত্রি 🌙",
                "শুভ জন্মদিন 🎉",
                "ঈদ মোবারক ✨",
                "ইনশাআল্লাহ",
                "ভালো থাকবেন"
            )
        ),
        QuickPhraseCategory(
            id = "bn_daily",
            label = "প্রতিদিন",
            phrases = listOf(
                "একটু পরে কল করছি",
                "এখন ব্যস্ত আছি, পরে কথা বলব",
                "পথে আছি, একটু পর পৌঁছাচ্ছি",
                "ঠিক আছে 👍",
                "কোনো সমস্যা নেই",
                "দয়া করে একটু দেখবেন",
                "আপনার সাথে কথা বলে ভালো লাগলো",
                "কাজ শেষ হলে জানাবেন"
            )
        ),
        QuickPhraseCategory(
            id = "en_quick",
            label = "English",
            phrases = listOf(
                "Thank you so much!",
                "On my way!",
                "I'll call you back shortly.",
                "Sounds good to me 👍",
                "Happy Birthday! 🎉",
                "Have a wonderful day!",
                "Let me check and get back to you.",
                "Please let me know."
            )
        ),
        QuickPhraseCategory(
            id = "kaomoji",
            label = "Kaomoji",
            phrases = listOf(
                "(◕‿◕)",
                "¯\\_(ツ)_/¯",
                "(づ｡◕‿‿◕｡)づ",
                "(❤️ ω ❤️)",
                "(☞ﾟヮﾟ)☞",
                "(ง •̀_•́)ง",
                "(╯°□°)╯︵ ┻━┻",
                "✨( ˘ ³˘)♥✨"
            )
        )
    )
}
