package uz.bitik.design.components

/**
 * [text] with the line breaks of a browser made possible: show the result, and give a screen reader the original.
 *
 * Chromium may break a line after some characters inside a word where Android does not, and the other way round. Both were asked
 * with words of Latin letters, Cyrillic letters and digits on either side of 38 characters (Chromium of tests/parity, the preview
 * renderer; the app's font):
 *  - after `-`, `‐` (U+2010) and `–` only Chromium breaks ("2026-" / "yil"). A zero-width space is put there. Not between `-` and a
 *    digit when no Latin letter or digit stands before it: that may be a minus.
 *  - after `/`, `|`, `!` and `}` Android breaks, Chromium only if the next character is not ASCII. A word joiner is put there.
 *  - after `—`, `?` and `…` both do, after `\ _ . , : ; ( ) + & @ # % = ~ * [ ]` and quotes neither.
 */
internal fun withWebBreaks(text: String): String {
    if (text.none { it in HYPHENS || it in JOINED }) return text
    return buildString(text.length + 8) {
        for (i in text.indices) {
            val c = text[i]
            append(c)
            val next = text.getOrNull(i + 1) ?: break
            if (!next.isLetterOrDigit()) continue
            if (c in JOINED) { if (next.code < 128) append(WORD_JOINER) }
            else if (c in HYPHENS && !(c == '-' && next.isDigit() && !(i > 0 && text[i - 1].isAsciiLetterOrDigit()))) append(ZERO_WIDTH_SPACE)
        }
    }
}

private const val HYPHENS = "-\u2010\u2013"
private const val JOINED = "/|!}"
private const val ZERO_WIDTH_SPACE = '\u200B'
private const val WORD_JOINER = '\u2060'
private fun Char.isAsciiLetterOrDigit() = code < 128 && isLetterOrDigit()
