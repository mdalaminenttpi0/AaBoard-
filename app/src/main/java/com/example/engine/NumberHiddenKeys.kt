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

    private val variantsByBanglaDigit: Map<Char, List<String>> = mapOf(
        '১' to listOf("১⁄২", "১⁄৩", "১⁄৪", "১⁄৫", "১⁄৬", "১⁄৭", "১⁄৮", "১⁄৯", "১⁄১০", "১ম"),
        '২' to listOf("২⁄৩", "২⁄৫", "২⁄৭", "২⁄৯", "২য়"),
        '৩' to listOf("৩⁄৪", "৩⁄৫", "৩⁄৮", "৩⁄৭", "৩য়"),
        '৪' to listOf("৪⁄৫", "৪⁄৭", "৪⁄৯", "৪র্থ"),
        '৫' to listOf("৫⁄৬", "৫⁄৮", "৫⁄৭", "৫⁄৯", "৫ম"),
        '৬' to listOf("৬⁄৭", "৬⁄৯", "৬ষ্ঠ"),
        '৭' to listOf("৭⁄৮", "৭⁄৯", "৭⁄১০", "৭ম"),
        '৮' to listOf("৮⁄৯", "∞", "৮ম"),
        '৯' to listOf("৯⁄১০", "৯ম"),
        '০' to listOf("°", "‰", "%", "∅", "৳")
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
        variantsByBanglaDigit[ch]?.let { return it }
        return variantsByAsciiDigit[ch].orEmpty()
    }

    fun hintForNumberKey(keyLabel: String): String? {
        return variantsForNumberKey(keyLabel).firstOrNull()
    }

    fun qwertyHiddenOptions(ch: Char, useBanglaDigit: Boolean): List<String> {
        val ascii = qwertyTopRowToAsciiDigit[ch.lowercaseChar()] ?: return emptyList()
        return if (useBanglaDigit) {
            val bnDigit = asciiToBanglaDigit[ascii] ?: ascii.toString()
            val bnVariants = bnDigit.firstOrNull()?.let { variantsByBanglaDigit[it] }.orEmpty()
            listOf(bnDigit) + bnVariants
        } else {
            listOf(ascii.toString()) + variantsByAsciiDigit[ascii].orEmpty()
        }
    }

    fun bijoyRow1HiddenOptions(index: Int): List<String> {
        val asciiDigits = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')
        val ascii = asciiDigits.getOrNull(index) ?: return emptyList()
        val banglaDigit = asciiToBanglaDigit[ascii] ?: ascii.toString()
        val bnVariants = banglaDigit.firstOrNull()?.let { variantsByBanglaDigit[it] }.orEmpty()
        return listOf(banglaDigit) + bnVariants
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
        val numberVariants = qwertyHiddenOptions(lower, useBanglaDigit = true)
        val avroExtra = when (lower) {
            'e' -> listOf("এ", "ঐ", "ে", "ৈ")
            'i' -> listOf("ই", "ঈ", "ি", "ী")
            'o' -> listOf("অ", "ও", "ঔ", "ো", "ৌ")
            'u' -> listOf("উ", "ঊ", "ু", "ূ")
            'r' -> listOf("র", "ড়", "ঢ়", "ঋ", "ৃ")
            't' -> listOf("ত", "ট", "থ", "ঠ", "ৎ")
            else -> emptyList()
        }
        if (numberVariants.isEmpty()) return avroExtra
        return (numberVariants + avroExtra).distinct()
    }

    val commonFractionsRow: List<String> = listOf(
        "½", "⅓", "⅔", "¼", "¾", "⅕", "⅖", "⅗", "⅘", "⅚"
    )

    val commonPowersRow: List<String> = listOf(
        "¹", "²", "³", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹", "⁰"
    )

    val commonSubscriptsRow: List<String> = listOf(
        "₁", "₂", "₃", "₄", "₅", "₆", "₇", "₈", "₉", "₀"
    )

    val banglaFractionsRow1: List<String> = listOf(
        "১⁄২", "১⁄৩", "২⁄৩", "১⁄৪", "৩⁄৪", "১⁄৫", "২⁄৫", "৩⁄৫", "৪⁄৫"
    )

    val banglaFractionsRow2: List<String> = listOf(
        "১⁄৬", "৫⁄৬", "১⁄৭", "১⁄৮", "৩⁄৮", "৫⁄৮", "৭⁄৮", "১⁄৯", "১⁄১০"
    )

    val banglaOrdinalsRow: List<String> = listOf(
        "১ম", "২য়", "৩য়", "৪র্থ", "৫ম", "৬ষ্ঠ", "৭ম", "৮ম", "৯ম"
    )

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
