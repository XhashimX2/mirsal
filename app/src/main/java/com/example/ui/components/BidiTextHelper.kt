package com.example.ui.components

/**
 * BiDi helper for mixed Arabic + English/code text in Jetpack Compose.
 *
 * Ensures:
 * - Each paragraph/line detects its natural base direction (RTL if Arabic-first, LTR otherwise).
 * - Multi-word embedded English spans inside Arabic sentences (and vice versa) are wrapped
 *   in Unicode directional isolates (LRI/PDI, RLI/PDI) so word order never scrambles.
 * - Control characters are stripped cleanly when copying or sending.
 */
object BidiTextHelper {
    private const val LRI = '\u2066'
    private const val RLI = '\u2067'
    private const val PDI = '\u2069'

    private val BIDI_CONTROL_REGEX = Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]")

    // Contiguous Latin/digit/code/URL run that may span multiple words separated by ASCII spaces.
    private val EMBEDDED_LTR_SPAN = Regex(
        """[A-Za-z0-9@#/_~+*=<>|\\`][A-Za-z0-9@#/_~+*=<>|\\`.:,\-?!()\[\]{}'"%&; \t]*[A-Za-z0-9_~*+=<>|\\`)\]}"'!?]|[A-Za-z0-9]+"""
    )

    // Contiguous Arabic/RTL script run that may span multiple words.
    private val EMBEDDED_RTL_SPAN = Regex(
        """[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]+(?:[\s\u060C\u061B\u061F.,!?-]+[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]+)*"""
    )

    fun isRtlParagraph(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            when (Character.getDirectionality(cp)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            }
            i += charCount
        }
        return false
    }

    fun containsRtl(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.getDirectionality(cp)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    fun stripBidiControls(text: String): String {
        return BIDI_CONTROL_REGEX.replace(text, "")
    }

    fun formatBidiDisplay(rawText: String): String {
        val clean = stripBidiControls(rawText)
        if (clean.isEmpty() || !containsRtl(clean)) return clean

        return clean.split("\n").joinToString("\n") { line ->
            if (line.isBlank()) {
                line
            } else if (isRtlParagraph(line)) {
                EMBEDDED_LTR_SPAN.replace(line) { match ->
                    val span = match.value
                    val hasAlphaNum = span.any { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }
                    if (!hasAlphaNum) span else "$LRI$span$PDI"
                }
            } else {
                EMBEDDED_RTL_SPAN.replace(line) { match ->
                    "$RLI${match.value}$PDI"
                }
            }
        }
    }
}
