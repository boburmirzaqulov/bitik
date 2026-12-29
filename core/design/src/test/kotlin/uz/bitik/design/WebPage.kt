package uz.bitik.design

import java.io.File

/**
 * The page that the tokens and the icons are held to: web/index.html, and in it what it had before the home page, Settings and Diagnostika became native.
 * Those are drawn as that page drew them, so their CSS, markup and icons are still the measure; they are kept in tests/parity/reference (its README says how to
 * change them on purpose), and each piece is put back where it stood. All the rest is the page of today, so a rule that disappears from the viewer is missed.
 */
object WebPage {
    /** The tests run in the module's directory; the pages are the repository's. */
    val repository = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    /** A piece of the reference: from [from] up to [to]; it goes before [before] of the page of today. */
    private class Piece(val from: String, val to: String, val before: String = to)

    private const val VIEWER_CSS = "/* ---------- viewer ---------- */\n.v-top{"
    private const val OPENING = "/* ---------- opening ---------- */\n"
    private val pieces = listOf(
        Piece("  --on-tag:", "  /* soft type tints", "  --code-bg:"),
        Piece("  /* soft type tints", "  --code-bg:"),
        Piece("/* ---------- home and settings ----------\n   Two panes", VIEWER_CSS),
        Piece("/* diagnostics: the journal in a box", ".crumbs{display:flex"),
        Piece("<div id=\"home\" ", "<div id=\"viewer\" "),
        // what draws icons and writes styles into the page: the rows, the covers, the sheet of a file's actions, Diagnostika
        Piece("const STAR_S = ", "let homeQ = ", OPENING),
        Piece("function renderRecent(){", "/* starring a recent file", OPENING),
        Piece("const STAR = ", "/* the star lives in", OPENING),
        Piece("function renderFav(){", "async function checkFav(){", OPENING),
        Piece("const TRASH = ", "holdable($('#recent')", OPENING),
        Piece("function openDiag(){", "$('#diagBtn').onclick", OPENING),
    )

    private fun String.at(what: String, name: String): Int {
        val i = indexOf(what)
        require(i >= 0 && indexOf(what, i + 1) < 0) { "`${what.trim()}` is not in $name exactly once: WebPage.kt goes by it" }
        return i
    }

    fun merged(page: String, reference: String): String = pieces.fold(page) { out, p ->
        // a piece that the page has itself again would be there twice, and nobody could say which of the two is meant
        require(p.from !in page) { "web/index.html has `${p.from.trim()}` itself again: take it out of WebPage.kt" }
        val start = reference.at(p.from, "tests/parity/reference/index.html")
        val end = reference.indexOf(p.to, start)
        require(end > start) { "`${p.to.trim()}` does not follow `${p.from.trim()}` in tests/parity/reference/index.html" }
        val i = out.at(p.before, "web/index.html")
        out.substring(0, i) + reference.substring(start, end) + out.substring(i)
    }

    val index: String by lazy { merged(File(repository, "web/index.html").readText(), File(repository, "tests/parity/reference/index.html").readText()) }
}
