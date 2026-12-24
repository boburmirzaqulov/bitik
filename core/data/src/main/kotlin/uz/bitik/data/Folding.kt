package uz.bitik.data

import java.util.Locale

/**
 * The form in which names are compared in a search: foldText() of web/index.html, so that the native home screen finds
 * exactly what the web one finds. Lower case, every sign used as an apostrophe as ', no-break space as a space, and the
 * same length as the input. SQLite's own LIKE cannot do it: it knows upper and lower case only for a-z.
 */
internal fun foldForSearch(s: String): String {
    var lower = s.lowercase(Locale.ROOT)
    if (lower.length != s.length) {          // e.g. the Turkish capital I with a dot becomes two characters
        lower = buildString(s.length) { for (c in s) { val l = c.toString().lowercase(Locale.ROOT); append(if (l.length == 1) l[0] else c) } }
    }
    return buildString(lower.length) {
        for (c in lower) append(when (c) { '\u02BB', '\u02BC', '\u2018', '\u2019', '`', '\u00B4' -> '\''; '\u00A0' -> ' '; else -> c })
    }
}
