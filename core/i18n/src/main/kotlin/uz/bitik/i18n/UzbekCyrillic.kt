package uz.bitik.i18n

// The rules of cyrUI() and lat2cyr() in web/i18n-core.js. Written as plain character checks, not regular expressions:
// on Android \w and \b mean Unicode letters, in JavaScript (and on the JVM where the tests run) ASCII only.

private const val APOSTROPHES = "ʻʼ'‘’"
private const val LATIN = "abdfghijklmnopqrstuvxyzcwöğşç"
private const val CYRILLIC = "абдфгҳижклмнопқрстувхйзцвўғшч"

/** Brand, format and key names that stay in Latin. (Words all in capitals stay as well: PDF, HTML.) */
private val KEEP = hashSetOf(
    "Word", "Excel", "PowerPoint", "Visio", "Access", "OneNote", "Outlook", "Project", "Publisher", "Microsoft",
    "OpenDocument", "Telegram", "Android", "Google", "Bitik", "Ctrl", "Shift", "Windows", "Aa", "mm", "Times", "Arial",
    "Calibri", "Georgia", "Courier", "New", "Roman", "Serif", "Sans", "Tab", "Enter",
)

internal fun isWordChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

private fun isLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in "ÖöĞğŞşÇç"

/** Where a {placeholder} that starts at [at] ends (just after its brace), or -1 when there is none. */
internal fun placeholderEnd(s: CharSequence, at: Int): Int {
    if (s[at] != '{') return -1
    var i = at + 1
    while (i < s.length && isWordChar(s[i])) i++
    return if (i > at + 1 && i < s.length && s[i] == '}') i + 1 else -1
}

/** The same for a file extension: a dot with 2 to 5 small letters or digits, and no word going on after them. */
private fun extensionEnd(s: String, at: Int): Int {
    if (s[at] != '.') return -1
    var i = at + 1
    while (i < s.length && (s[i] in 'a'..'z' || s[i] in '0'..'9')) i++
    return if (i - at - 1 in 2..5 && (i == s.length || !isWordChar(s[i]))) i else -1
}

object UzbekCyrillic {
    /**
     * Interface text from the 2026 Uzbek Latin alphabet (ö ğ ş ç) into Cyrillic. Placeholders, file extensions, names
     * such as Word and words in capitals are kept. A plain "sh" is two letters here: Ishoq is Исҳоқ.
     */
    fun of(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            var end = placeholderEnd(text, i)
            if (end < 0) end = extensionEnd(text, i)
            if (end < 0) {
                end = i
                while (end < text.length && (isLetter(text[end]) || text[end] in APOSTROPHES)) end++
                if (end > i && !isKept(text, i, end)) {
                    word(text, i, end, out)
                    i = end
                    continue
                }
                if (end == i) end++
            }
            out.append(text, i, end)
            i = end
        }
        return out.toString()
    }

    private fun isKept(s: String, from: Int, to: Int) =
        (from until to).all { s[it] in 'A'..'Z' } || s.substring(from, to) in KEEP

    private fun word(s: String, from: Int, to: Int, out: StringBuilder) {
        var i = from
        while (i < to) {
            val c = s[i]
            val low = c.lowercaseChar()
            val next = if (i + 1 < to) s[i + 1] else ' '
            val afterLetter = i > from && isLetter(s[i - 1])
            var two = true          // the letter is written with two Latin ones
            var cyr = when {
                low == 'o' && next in "ʻ‘" -> 'ў'
                low == 'g' && next in "ʻ‘" -> 'ғ'
                low == 'y' && next.lowercaseChar() == 'o' -> 'ё'
                low == 'y' && next.lowercaseChar() == 'a' -> 'я'
                low == 'y' && next.lowercaseChar() == 'u' -> 'ю'
                low == 'y' && next.lowercaseChar() == 'e' -> 'е'
                else -> {
                    two = false
                    when {
                        low == 'e' -> if (afterLetter) 'е' else 'э'
                        c in APOSTROPHES -> if (afterLetter && isLetter(next)) 'ъ' else c
                        else -> CYRILLIC[LATIN.indexOf(low)]          // a word holds nothing but these letters
                    }
                }
            }
            if (c != low) cyr = cyr.uppercaseChar()
            out.append(cyr)
            i += if (two) 2 else 1
        }
    }
}
