package com.example.engine

/**
 * Bijoy Unicode Fixed Keyboard Layout engine.
 * Maps QWERTY keys (normal & shifted) to classic Bijoy Bangla characters,
 * handles the link key 'g' (হসন্ত / ্) for conjuncts and independent vowels,
 * and exposes full keycap labels for rendering the authentic Bijoy layout.
 */
object BijoyLayoutEngine {

    const val LINK_CHAR = '্'

    // Normal layer mapping (QWERTY lowercase -> Bangla Unicode)
    val normalMap: Map<Char, String> = mapOf(
        'q' to "ঙ",
        'w' to "য",
        'e' to "ড",
        'r' to "প",
        't' to "ট",
        'y' to "চ",
        'u' to "জ",
        'i' to "হ",
        'o' to "গ",
        'p' to "ড়",

        'a' to "ৃ",
        's' to "ু",
        'd' to "ি",
        'f' to "া",
        'g' to "্",
        'h' to "ব",
        'j' to "ক",
        'k' to "ত",
        'l' to "দ",

        'z' to "্র",
        'x' to "ো",
        'c' to "ে",
        'v' to "র",
        'b' to "ন",
        'n' to "স",
        'm' to "ম",

        '0' to "০", '1' to "১", '2' to "২", '3' to "৩", '4' to "৪",
        '5' to "৫", '6' to "৬", '7' to "৭", '8' to "৮", '9' to "৯"
    )

    // Shifted layer mapping (QWERTY uppercase -> Bangla Unicode)
    val shiftMap: Map<Char, String> = mapOf(
        'Q' to "ং",
        'W' to "য়",
        'E' to "ঢ",
        'R' to "ফ",
        'T' to "ঠ",
        'Y' to "ছ",
        'U' to "ঝ",
        'I' to "ঞ",
        'O' to "ঘ",
        'P' to "ঢ়",

        'A' to "র্",
        'S' to "ূ",
        'D' to "ী",
        'F' to "অ",
        'G' to "।",
        'H' to "ভ",
        'J' to "খ",
        'K' to "থ",
        'L' to "ধ",

        'Z' to "্য",
        'X' to "ৌ",
        'C' to "ৈ",
        'V' to "ল",
        'B' to "ণ",
        'N' to "ষ",
        'M' to "শ"
    )

    // When link key (্) immediately precedes a vowel sign (kar), convert to independent vowel
    private val linkToIndependentVowel: Map<String, String> = mapOf(
        "া" to "আ",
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

    // Row definitions matching standard Bijoy QWERTY geometry
    val row1Normal = listOf("ঙ", "য", "ড", "প", "ট", "চ", "জ", "হ", "গ", "ড়")
    val row1Shift = listOf("ং", "য়", "ঢ", "ফ", "ঠ", "ছ", "ঝ", "ঞ", "ঘ", "ঢ়")

    val row2Normal = listOf("ৃ", "ু", "ি", "া", "্", "ব", "ক", "ত", "দ")
    val row2Shift = listOf("র্", "ূ", "ী", "অ", "।", "ভ", "খ", "থ", "ধ")

    val row3Normal = listOf("্র", "ো", "ে", "র", "ন", "স", "ম")
    val row3Shift = listOf("্য", "ৌ", "ৈ", "ল", "ণ", "ষ", "শ")

    // Classic Bijoy top utility row: Bangla numerals + classic missing glyphs (ৎ, ঃ, ঁ)
    val classicExtraRow = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০", "ৎ", "ঃ", "ঁ")

    private val preKarTokens = setOf("ি", "ে", "ৈ")
    private val vowelKarTokens = setOf("া", "ি", "ী", "ু", "ূ", "ৃ", "ে", "ৈ", "ো", "ৌ", "ৗ")
    private val postPholaTokens = setOf("্র", "্য")
    private const val REPH_TOKEN = "র্"
    private const val LINK_TOKEN = "্"

    private fun isBanglaConsonantChar(ch: Char): Boolean =
        ch in '\u0995'..'\u09B9' || ch == '\u09DC' || ch == '\u09DD' || ch == '\u09DF'

    private fun isBanglaConsonantToken(token: String): Boolean =
        token.length == 1 && isBanglaConsonantChar(token[0])

    /**
     * Resolves a Bijoy Unicode glyph tap against the text immediately before the cursor.
     * Returns Pair(deleteBeforeCursorCount, textToCommit).
     */
    fun resolveInput(glyph: String, charBeforeCursor: Char?): Pair<Int, String> {
        // Independent vowel synthesis: if previous char was hasanta (্) and user taps a kar
        if (charBeforeCursor == LINK_CHAR) {
            val independent = linkToIndependentVowel[glyph]
            if (independent != null) {
                return 1 to independent
            }
        }
        // Ro-phola ("্র") and Jo-phola ("্য") already start with ্, so commit directly
        return 0 to glyph
    }

    /**
     * Converts a sequence of Bijoy Classic keystrokes into proper normalized Bangla Unicode:
     * - Link key (্) + vowel sign after non-consonant -> independent vowel (e.g. ্ + া -> আ)
     * - Pre-base vowel signs (ি, ে, ৈ) typed before consonant/conjunct move after cluster (ি + ক -> কি)
     * - ে + consonant cluster + া -> ও-কার (ে + ক + া -> কো), and ে + cluster + ৗ -> ৌ
     * - Post-consonant Reph (র্) typed after consonant moves before that consonant cluster (স + ূ + য + র্ -> সূর্য)
     */
    fun classicTokensToUnicode(tokens: List<String>): String {
        if (tokens.isEmpty()) return ""
        val out = StringBuilder()
        var i = 0
        var lastConsonantClusterStart = -1
        var lastClusterEndedWithConsonant = false

        while (i < tokens.size) {
            val tok = tokens[i]

            // 1. Link key + kar -> independent vowel when not following an unlinked consonant
            if (tok == LINK_TOKEN && i + 1 < tokens.size && !lastClusterEndedWithConsonant) {
                val indep = linkToIndependentVowel[tokens[i + 1]]
                if (indep != null) {
                    out.append(indep)
                    lastConsonantClusterStart = -1
                    lastClusterEndedWithConsonant = false
                    i += 2
                    continue
                }
            }

            // 2. Pre-base vowel signs (ি, ে, ৈ) typed before a consonant cluster
            if (tok in preKarTokens) {
                if (i + 1 < tokens.size && isBanglaConsonantToken(tokens[i + 1])) {
                    val clusterStart = out.length
                    var j = i + 1
                    val cluster = StringBuilder(tokens[j])
                    j++

                    // Consume conjuncts: (্ + consonant)*
                    while (j + 1 < tokens.size &&
                        tokens[j] == LINK_TOKEN &&
                        isBanglaConsonantToken(tokens[j + 1])
                    ) {
                        cluster.append(LINK_TOKEN).append(tokens[j + 1])
                        j += 2
                    }

                    // Consume trailing pholas (্র, ্য)
                    while (j < tokens.size && tokens[j] in postPholaTokens) {
                        cluster.append(tokens[j])
                        j++
                    }

                    // If user typed ্ at the very end awaiting another consonant (e.g. ি + ক + ্),
                    // keep pre-kar visually in front until the conjunct's final consonant is typed.
                    if (j == tokens.size - 1 && tokens[j] == LINK_TOKEN) {
                        out.append(tok).append(cluster).append(LINK_TOKEN)
                        lastConsonantClusterStart = -1
                        lastClusterEndedWithConsonant = true
                        i = j + 1
                        continue
                    }

                    out.append(cluster)

                    // Optional post-cluster Reph (র্) before attaching the vowel sign (e.g. ি + ত + র্ -> র্তি)
                    if (j < tokens.size && tokens[j] == REPH_TOKEN) {
                        out.insert(clusterStart, REPH_TOKEN)
                        j++
                    }

                    // Check ে + cluster + া -> ও-কার, or ে + cluster + ৗ -> ৌ
                    if (tok == "ে" && j < tokens.size && tokens[j] == "া") {
                        out.append("ো")
                        j++
                    } else if (tok == "ে" && j < tokens.size && tokens[j] == "ৗ") {
                        out.append("ৌ")
                        j++
                    } else {
                        out.append(tok)
                    }

                    lastConsonantClusterStart = clusterStart
                    lastClusterEndedWithConsonant = false
                    i = j
                    continue
                } else {
                    // Dangling pre-kar before consonant is typed: render visually as-is
                    out.append(tok)
                    lastConsonantClusterStart = -1
                    lastClusterEndedWithConsonant = false
                    i++
                    continue
                }
            }

            // 3. Post-consonant Reph (র্) moves to the start of the preceding consonant cluster
            if (tok == REPH_TOKEN && lastConsonantClusterStart in 0 until out.length) {
                out.insert(lastConsonantClusterStart, REPH_TOKEN)
                lastConsonantClusterStart = -1
                lastClusterEndedWithConsonant = false
                i++
                continue
            }

            // 4. Standalone consonant cluster (C (+ ্ + C)* (+ ্র/্য)*)
            if (isBanglaConsonantToken(tok)) {
                val clusterStart = out.length
                var j = i + 1
                out.append(tok)

                while (j + 1 < tokens.size &&
                    tokens[j] == LINK_TOKEN &&
                    isBanglaConsonantToken(tokens[j + 1])
                ) {
                    out.append(LINK_TOKEN).append(tokens[j + 1])
                    j += 2
                }

                while (j < tokens.size && tokens[j] in postPholaTokens) {
                    out.append(tokens[j])
                    j++
                }

                lastConsonantClusterStart = clusterStart
                lastClusterEndedWithConsonant = j == i + 1 || (j > i + 1 && tokens[j - 1] !in postPholaTokens)
                i = j
                continue
            }

            // 5. Link key following an active consonant (waiting for next consonant)
            if (tok == LINK_TOKEN && lastConsonantClusterStart >= 0) {
                out.append(tok)
                lastClusterEndedWithConsonant = true
                i++
                continue
            }

            // 6. Regular vowel, sign, digit, or punctuation
            out.append(tok)
            if (tok !in vowelKarTokens && tok != "ঁ" && tok != "ঃ") {
                lastConsonantClusterStart = -1
            }
            lastClusterEndedWithConsonant = false
            i++
        }

        return out.toString()
    }

    fun mapHardwareKey(ch: Char, charBeforeCursor: Char?): Pair<Int, String>? {
        val mapped = normalMap[ch] ?: shiftMap[ch] ?: return null
        return resolveInput(mapped, charBeforeCursor)
    }
}
