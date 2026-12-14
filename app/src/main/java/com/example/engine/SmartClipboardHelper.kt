package com.example.engine

data class QuickPasteSuggestion(
    val pasteText: String,
    val displayLabel: String,
    val isOtp: Boolean,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Extracts 1-tap OTP verification codes or compact quick-paste previews from copied clipboard text.
 */
object SmartClipboardHelper {

    private val PURE_OTP_REGEX = Regex("^[0-9০-৯]{4,8}$")
    private val CONTEXTUAL_OTP_REGEX = Regex(
        pattern = "(?:otp|code|pin|verification|verify|passcode|password|কোড|ওটিপি|পিন|ভেরিফিকেশন)[^0-9০-৯]{0,20}([0-9০-৯]{4,8})",
        option = RegexOption.IGNORE_CASE
    )
    private val TRAILING_OTP_REGEX = Regex(
        pattern = "([0-9০-৯]{4,8})[^0-9০-৯]{0,16}(?:is your|otp|code|pin|কোড|ওটিপি)",
        option = RegexOption.IGNORE_CASE
    )

    fun extractOtpCode(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || trimmed.length > 260) return null
        if (PURE_OTP_REGEX.matches(trimmed)) return trimmed
        CONTEXTUAL_OTP_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        TRAILING_OTP_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    fun buildQuickPaste(
        rawText: String,
        nowMillis: Long = System.currentTimeMillis()
    ): QuickPasteSuggestion? {
        val clean = rawText.trim()
        if (clean.isEmpty()) return null

        val otp = extractOtpCode(clean)
        if (otp != null) {
            return QuickPasteSuggestion(
                pasteText = otp,
                displayLabel = "OTP: $otp",
                isOtp = true,
                capturedAtMillis = nowMillis
            )
        }

        val singleLine = clean.replace(Regex("\\s+"), " ")
        val preview = if (singleLine.length > 18) {
            singleLine.take(17) + "…"
        } else {
            singleLine
        }
        return QuickPasteSuggestion(
            pasteText = clean,
            displayLabel = preview,
            isOtp = false,
            capturedAtMillis = nowMillis
        )
    }
}
