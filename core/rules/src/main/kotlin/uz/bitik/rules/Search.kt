package uz.bitik.rules

import java.util.Locale

/**
 * The form in which names are compared in a search: foldText() of web/index.html, so that the native home screen finds
 * exactly what the web one finds. Lower case, every sign used as an apostrophe as ', no-break space as a space, and the
 * same length as the input. SQLite's own LIKE cannot do it: it knows upper and lower case only for a-z.
 */
fun foldForSearch(s: String): String {
    var lower = s.lowercase(Locale.ROOT)
    if (lower.length != s.length) {          // e.g. the Turkish capital I with a dot becomes two characters
        lower = buildString(s.length) { for (c in s) { val l = c.toString().lowercase(Locale.ROOT); append(if (l.length == 1) l[0] else c) } }
    }
    return buildString(lower.length) {
        for (c in lower) append(when (c) { '\u02BB', '\u02BC', '\u2018', '\u2019', '`', '\u00B4' -> '\''; '\u00A0' -> ' '; else -> c })
    }
}

/** What the user typed into the search field, ready to be looked for; [isEmpty]: nothing was asked, everything is shown. */
class Query(typed: String) {
    private val folded = foldForSearch(typed.trim(::isBlankInJavaScript))
    val isEmpty: Boolean get() = folded.isEmpty()

    /** A file is found by its own name or by the title its owner gave it. */
    fun finds(name: String, title: String?): Boolean =
        isEmpty || folded in foldForSearch(name) || (!title.isNullOrEmpty() && folded in foldForSearch(title))
}

/** A recent file that is a favourite goes by the favourite's title too. */
fun findRecentFiles(files: List<RecentFile>, favourites: List<Favourite>, query: Query): List<RecentFile> =
    if (query.isEmpty) files else files.filter { query.finds(it.name, favouriteOf(it.uri, favourites)?.title) }

fun findFavourites(favourites: List<Favourite>, query: Query): List<Favourite> = favourites.filter { query.finds(it.name, it.title) }

/** \s and trim() of JavaScript. Kotlin's own isWhitespace() also takes U+001C..U+001F and leaves U+FEFF. */
internal fun isBlankInJavaScript(c: Char) = c in '\t'..'\r' || c == '\uFEFF' || Character.isSpaceChar(c)
