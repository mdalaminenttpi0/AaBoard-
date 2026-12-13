package com.example.engine

/**
 * Computes the exact UTF-16 code unit count to delete on a single Backspace press.
 *
 * - Keeps Bangla consonants/vowel signs (e.g. "কি" = ক + ি) deleting 1 code unit at a time
 *   so users can fix a kar/hasanta without erasing the base consonant.
 * - Deletes complete emojis in one tap: surrogate pairs (😊), variation selectors (❤️ = ❤ + U+FE0F),
 *   skin-tone modifiers (👍🏽), regional indicator flag pairs (🇧🇩), and ZWJ sequences (👨‍👩‍👧).
 */
object BackspaceDeletionHelper {

    private const val ZWJ = '\u200D'
    private const val VARIATION_SELECTOR_16 = '\uFE0F'
    private const val COMBINING_ENCLOSING_KEYCAP = '\u20E3'

    fun computeSingleDeleteLength(textBeforeCursor: String): Int {
        if (textBeforeCursor.isEmpty()) return 0

        var idx = textBeforeCursor.length

        // Handle keycap emojis like 1️⃣ (digit + optional U+FE0F + U+20E3)
        if (textBeforeCursor[idx - 1] == COMBINING_ENCLOSING_KEYCAP) {
            idx--
            if (idx > 0 && textBeforeCursor[idx - 1] == VARIATION_SELECTOR_16) idx--
            if (idx > 0) idx--
            return textBeforeCursor.length - idx
        }

        // Walk backward through a full emoji/ZWJ cluster if present
        var consumedEmojiCluster = false
        while (idx > 0) {
            val prevIdx = stepBackOneEmojiAtom(textBeforeCursor, idx)
            val atomLen = idx - prevIdx
            val isAtomEmojiOrSurrogate = atomLen > 1 ||
                textBeforeCursor[idx - 1] == VARIATION_SELECTOR_16

            if (!consumedEmojiCluster) {
                if (!isAtomEmojiOrSurrogate) {
                    // Normal BMP character (English letter, Bangla letter, Bangla kar, punctuation) -> delete 1 unit
                    return 1
                }
                idx = prevIdx
                consumedEmojiCluster = true
            } else {
                idx = prevIdx
            }

            // If a Regional Indicator pair (flag like 🇧🇩), consume the paired Regional Indicator too
            if (idx >= 2 && isRegionalIndicatorPairAt(textBeforeCursor, idx)) {
                val justConsumedCodePoint = Character.codePointAt(textBeforeCursor, idx)
                if (isRegionalIndicator(justConsumedCodePoint)) {
                    val prevCp = Character.codePointBefore(textBeforeCursor, idx)
                    if (isRegionalIndicator(prevCp)) {
                        idx -= Character.charCount(prevCp)
                        break
                    }
                }
            }

            // Continue walking backward if preceded by a ZWJ (e.g., 👨‍👩‍👧 or 👩‍💻)
            if (idx > 0 && textBeforeCursor[idx - 1] == ZWJ) {
                idx--
                continue
            }
            break
        }

        return (textBeforeCursor.length - idx).coerceAtLeast(1)
    }

    private fun stepBackOneEmojiAtom(text: String, endExclusive: Int): Int {
        var idx = endExclusive
        if (idx <= 0) return 0

        // Strip trailing variation selector (U+FE0F)
        if (text[idx - 1] == VARIATION_SELECTOR_16) {
            idx--
            if (idx <= 0) return 0
        }

        // Consume a skin-tone modifier (U+1F3FB..U+1F3FF) and keep stepping back to its base emoji
        if (idx >= 2) {
            val cp = Character.codePointBefore(text, idx)
            if (cp in 0x1F3FB..0x1F3FF) {
                idx -= Character.charCount(cp)
                if (idx > 0 && text[idx - 1] == VARIATION_SELECTOR_16) {
                    idx--
                }
            }
        }

        if (idx <= 0) return 0
        val baseCp = Character.codePointBefore(text, idx)
        idx -= Character.charCount(baseCp)
        return idx
    }

    private fun isRegionalIndicatorPairAt(text: String, idx: Int): Boolean {
        return idx >= 2 && idx + 1 < text.length
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF
}
