package uz.bitik.rules

/** The longest title of a favourite, in UTF-16 units: TITLE_MAX in web/index.html. */
const val TITLE_MAX = 80

/** The longest file name that is taken over from another app. The page has no such limit: see [limitedName]. */
const val NAME_MAX = 1000

/** The file's name without folders and extension, which is what a favourite without a title goes by. baseName() of web/index.html. */
fun baseName(name: String): String {
    val last = name.substringAfterLast('/')
    val dot = last.lastIndexOf('.')
    return if (dot > 0) last.substring(0, dot) else last
}

fun favouriteLabel(name: String, title: String?): String = if (title.isNullOrEmpty()) baseName(name) else title

/** What is kept of a title somebody typed; null for none: nothing typed, or just the file's own name. cleanTitle() of web/index.html. */
fun cleanTitle(typed: String, fileName: String): String? {
    val oneLine = StringBuilder(typed.length)
    for (c in typed) if (!isBlankInJavaScript(c)) oneLine.append(c) else if (oneLine.isNotEmpty() && oneLine.last() != ' ') oneLine.append(' ')
    val title = oneLine.toString().removeSuffix(" ").take(TITLE_MAX)
    return title.takeIf { it.isNotEmpty() && it != baseName(fileName) && it != shownName(baseName(fileName)) }
}

/**
 * The name under which a file from another app enters the lists. Any app can hand over a name of a million characters, and
 * one such record made the whole recent list too long for the native copy. The end stays: the extension says how the file is opened.
 */
fun limitedName(name: String): String {
    if (name.length <= NAME_MAX) return name
    val end = name.takeLast(NAME_MAX)
    return if (end[0].isLowSurrogate()) end.drop(1) else end          // never half of a character
}

/**
 * A name as it may be shown: on one line, and without the characters that turn the direction of writing: with one of them "invoice\u202Efdp.exe" is read
 * as "invoiceexe.pdf". The file itself keeps its name.
 */
fun shownName(name: String): String {
    if (name.none(::isUnseen)) return name
    val out = StringBuilder(name.length)
    for (c in name) if (!isUnseen(c)) out.append(c) else if (c in "\t\n\u000B\u000C\r\u0085\u2028\u2029") out.append(' ')
    return out.toString()
}

private fun isUnseen(c: Char) = c < ' ' || c in '\u007F'..'\u009F' || c == '\u2028' || c == '\u2029' ||
    c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' || c == '\u200E' || c == '\u200F' || c == '\u061C'
