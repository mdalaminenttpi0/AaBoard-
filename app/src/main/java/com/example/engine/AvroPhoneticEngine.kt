package com.example.engine

/**
 * Rule-based Avro Phonetic transliteration engine (Roman ASCII -> Unicode Bangla).
 * Supports greedy multi-character matching, kar/independent vowel context,
 * automatic conjunct (hasanta) ligatures, and Bangla numerals/punctuation.
 */
object AvroPhoneticEngine {

    private data class Rule(val pattern: String, val replacement: String, val isVowel: Boolean = false, val kar: String = "")

    private val independentVowels = linkedMapOf(
        "rri" to ("ঋ" to "ৃ"),
        "ou" to ("ঔ" to "ৌ"),
        "oi" to ("ঐ" to "ৈ"),
        "aa" to ("আ" to "া"),
        "ee" to ("ঈ" to "ী"),
        "oo" to ("ঊ" to "ূ"),
        "au" to ("ঔ" to "ৌ"),
        "ai" to ("ঐ" to "ৈ"),
        "a" to ("আ" to "া"),
        "i" to ("ই" to "ি"),
        "I" to ("ঈ" to "ী"),
        "u" to ("উ" to "ু"),
        "U" to ("ঊ" to "ূ"),
        "e" to ("এ" to "ে"),
        "E" to ("এ" to "ে"),
        "o" to ("অ" to ""),
        "O" to ("ও" to "ো")
    )

    // Ordered longest-first for greedy matching
    private val consonants = linkedMapOf(
        "chh" to "ছ",
        "Chh" to "ছ",
        "kSh" to "ক্ষ",
        "ksh" to "ক্ষ",
        "Sh" to "ষ",
        "sh" to "শ",
        "ch" to "চ",
        "Ch" to "চ",
        "kh" to "খ",
        "gh" to "ঘ",
        "Ng" to "ঙ",
        "NG" to "ঞ",
        "jh" to "ঝ",
        "Th" to "ঠ",
        "Dh" to "ঢ",
        "th" to "থ",
        "dh" to "ধ",
        "ph" to "ফ",
        "bh" to "ভ",
        "Rh" to "ঢ়",
        "ng" to "ং",
        "k" to "ক",
        "c" to "চ",
        "C" to "চ",
        "g" to "গ",
        "G" to "ঘ",
        "j" to "জ",
        "J" to "ঝ",
        "T" to "ট",
        "D" to "ড",
        "N" to "ণ",
        "t`" to "ৎ",
        "t" to "ত",
        "d" to "দ",
        "n" to "ন",
        "p" to "প",
        "f" to "ফ",
        "F" to "ফ",
        "b" to "ব",
        "B" to "ভ",
        "v" to "ভ",
        "V" to "ভ",
        "m" to "ম",
        "M" to "ম",
        "z" to "য",
        "Z" to "্য",
        "r" to "র",
        "l" to "ল",
        "L" to "ল",
        "S" to "শ",
        "s" to "স",
        "h" to "হ",
        "H" to "হ",
        "R" to "ড়",
        "y" to "য়",
        "Y" to "য়",
        "w" to "ও",
        "W" to "ওয়",
        "x" to "ক্স",
        "X" to "ক্স",
        "q" to "ক",
        "Q" to "ক",
        "^" to "ঁ",
        ":" to "ঃ"
    )

    private val digits = mapOf(
        '0' to '০', '1' to '১', '2' to '২', '3' to '৩', '4' to '৪',
        '5' to '৫', '6' to '৬', '7' to '৭', '8' to '৮', '9' to '৯'
    )

    private enum class TokenKind { NONE, VOWEL, CONSONANT, OTHER }

    fun transliterate(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder()
        var idx = 0
        var prevKind = TokenKind.NONE
        var prevConsonantPattern = ""

        while (idx < input.length) {
            val ch = input[idx]

            // Handle digits
            val banglaDigit = digits[ch]
            if (banglaDigit != null) {
                sb.append(banglaDigit)
                prevKind = TokenKind.OTHER
                idx++
                continue
            }

            // Handle dari (.) unless between digits
            if (ch == '.') {
                val prevIsDigit = idx > 0 && input[idx - 1].isDigit()
                val nextIsDigit = idx + 1 < input.length && input[idx + 1].isDigit()
                sb.append(if (prevIsDigit && nextIsDigit) '.' else '।')
                prevKind = TokenKind.OTHER
                idx++
                continue
            }

            // Special case: "ng" followed by vowel should become "ঙ" + vowel kar, e.g. bangali -> বাঙালি
            if (input.startsWith("ng", idx) && !input.startsWith("ngk", idx)) {
                val afterIdx = idx + 2
                val followedByVowel = afterIdx < input.length && matchPrefix(input, afterIdx, independentVowels.keys) != null
                if (followedByVowel) {
                    if (prevKind == TokenKind.CONSONANT) {
                        sb.append('্')
                    }
                    sb.append('ঙ')
                    prevKind = TokenKind.CONSONANT
                    prevConsonantPattern = "Ng"
                    idx += 2
                    continue
                }
            }

            // Special case: "x" at word start -> জ / এক্স, inside word -> ক্স
            if ((ch == 'x' || ch == 'X') && prevKind == TokenKind.NONE) {
                sb.append("এক্স")
                prevKind = TokenKind.CONSONANT
                prevConsonantPattern = "s"
                idx++
                continue
            }

            // Match consonant first for multi-char clusters like "rri" vs "r"
            val matchedVowelKey = matchPrefix(input, idx, independentVowels.keys)
            val matchedConsKey = matchPrefix(input, idx, consonants.keys)

            // Prefer vowel if longer or equal and it's 'rri' after consonant (e.g., krri -> কৃ)
            val useVowel = when {
                matchedVowelKey == null -> false
                matchedConsKey == null -> true
                matchedVowelKey.length > matchedConsKey.length -> true
                else -> false
            }

            if (useVowel && matchedVowelKey != null) {
                val (indep, kar) = independentVowels.getValue(matchedVowelKey)
                if (prevKind == TokenKind.CONSONANT) {
                    // Special: 'o' after consonant is inherent vowel (no kar), 'O' is 'ো'
                    sb.append(kar)
                } else {
                    sb.append(indep)
                }
                prevKind = TokenKind.VOWEL
                prevConsonantPattern = ""
                idx += matchedVowelKey.length
            } else if (matchedConsKey != null) {
                val glyph = consonants.getValue(matchedConsKey)
                val isAnusvaraOrVisarga = glyph == "ং" || glyph == "ঃ" || glyph == "ঁ" || glyph == "ৎ"
                if (prevKind == TokenKind.CONSONANT && !isAnusvaraOrVisarga && prevConsonantPattern != "ং") {
                    // Handle 'y' after consonant as jo-phola (্য) when preceded by consonant and followed by vowel or end
                    if (matchedConsKey == "y" || matchedConsKey == "Z") {
                        sb.append("্য")
                    } else {
                        sb.append('্')
                        sb.append(glyph)
                    }
                } else {
                    sb.append(glyph)
                }
                prevKind = if (isAnusvaraOrVisarga) TokenKind.VOWEL else TokenKind.CONSONANT
                prevConsonantPattern = matchedConsKey
                idx += matchedConsKey.length
            } else {
                sb.append(ch)
                prevKind = TokenKind.OTHER
                prevConsonantPattern = ""
                idx++
            }
        }
        return sb.toString()
    }

    /**
     * Generates top phonetic variations for a Roman input token (e.g. "bhalo" -> ["ভাল", "ভালো"]).
     */
    fun generateCandidates(romanToken: String): List<String> {
        if (romanToken.isBlank()) return emptyList()
        val primary = transliterate(romanToken)
        val results = linkedSetOf(primary)

        // Common phonetic ending variants: trailing 'o' -> 'ো' (e.g., bhalo -> ভালো)
        if (romanToken.endsWith("o") && romanToken.length >= 2) {
            val withOkar = transliterate(romanToken.dropLast(1) + "O")
            results.add(withOkar)
        }
        // Trailing 'a' -> 'া' vs 'য়'
        if (romanToken.contains("s") && !romanToken.contains("sh")) {
            results.add(transliterate(romanToken.replace("s", "sh")))
        }
        if (romanToken.contains("t") && !romanToken.contains("T")) {
            results.add(transliterate(romanToken.replaceFirst("t", "T")))
        }
        if (romanToken.contains("d") && !romanToken.contains("D")) {
            results.add(transliterate(romanToken.replaceFirst("d", "D")))
        }
        return results.filter { it.isNotBlank() }.take(4)
    }

    private fun matchPrefix(input: String, startIndex: Int, keys: Set<String>): String? {
        for (key in keys) {
            if (input.startsWith(key, startIndex)) {
                return key
            }
        }
        return null
    }
}
