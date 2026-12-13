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
}
