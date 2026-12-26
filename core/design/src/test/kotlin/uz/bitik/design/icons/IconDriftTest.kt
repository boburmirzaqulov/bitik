package uz.bitik.design.icons

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.CssDriftTest.Companion.web

/**
 * The web's SVG is the only source of the icons; BitikIcons.kt is made from it and committed. This test makes it again and
 * compares. When it fails:
 * 1. "new on the web" or "not on the web any more": change the list in WebIconNames.kt and run the test again;
 * 2. "BitikIcons.kt is not what the web draws": the new file is in core/design/build/icons/. Copy it over the old one;
 * 3. draw the gallery's icon sheets again and run tests/web/icons.test.js, which compares them with the browser.
 */
class IconDriftTest {
    @Test fun `the icons are the web's`() {
        val made = source()
        val committed = File(PATH).takeIf { it.isFile }?.readText().orEmpty()
        if (made == committed) return
        val new = File("build/icons/BitikIcons.kt").apply { absoluteFile.parentFile!!.mkdirs(); writeText(made) }
        fun icons(source: String) = source.split("\n\n").associateBy { it.substringAfter("val ", "").substringBefore(' ') }
        val (a, b) = icons(made) to icons(committed)
        throw AssertionError("BitikIcons.kt is not what the web draws. Different: ${(a.keys + b.keys).filter { a[it] != b[it] }}\nLook at it and copy the new file:  cp core/design/$new core/design/$PATH")
    }

    @Test fun `every icon was found`() {
        val icons = WebIcons(web.index, web.scripts).icons()
        assertEquals(ICON_NAMES.map { it.name }.toSet(), icons.map { it.name }.toSet())
        assertTrue(icons.size >= 40 && icons.sumOf { it.picture.elements.size } > 60, "only ${icons.size} icons")
        assertEquals(4, WebIcons(web.index, web.scripts).flags().icons.size)
        // a name may stand for several places, but one drawing has one name: a component would not know which to take
        val twins = icons.groupBy { it.picture }.values.filter { it.size > 1 }.map { g -> g.map { it.name } }
        assertEquals(emptyList(), twins)
    }

    @Test fun `every place shows the icon it did`() {
        val (now, known) = WebIcons(web.index, web.scripts).uses() to ICON_USES.sorted()
        assertTrue(now.size > 30, "only ${now.size} places were found")
        if (now != known) throw AssertionError("The web takes other icons than ICON_USES in WebIconNames.kt says. Do the same on the native screens and in tests/web/icons.test.js, then change the list.\n" +
            "new on the web:\n${more(now, known).joinToString("\n")}\nnot on the web any more:\n${more(known, now).joinToString("\n")}")
    }
    /** What [a] has and [b] has not, or fewer times. */
    private fun more(a: List<String>, b: List<String>) = b.toMutableList().let { rest -> a.filterNot { rest.remove(it) } }

    // ---------- the guard itself: each of these changes of the web must be noticed ----------

    private fun source(index: String = web.index, scripts: Map<String, String> = web.scripts) = WebIcons(index, scripts).let { iconSource(it.icons(), it.flags()) }
    private fun changed(text: String, from: String, to: String): String { assertEquals(2, text.split(from).size, "`$from` must be there exactly once"); return text.replace(from, to) }
    private fun index(from: String, to: String) = source(index = changed(web.index, from, to))
    private fun flags(from: String, to: String) = source(scripts = web.scripts + ("i18n-core.js" to changed(web.scripts.getValue("i18n-core.js"), from, to)))

    private fun differs(icon: String, made: String) {
        val (now, then) = source().split("\n\n") to made.split("\n\n")
        assertEquals(now.size, then.size)
        assertEquals(listOf(icon), now.zip(then).filter { (a, b) -> a != b }.map { it.first.substringAfter("val ").substringBefore(' ') })
    }
    private fun fails(message: String, body: () -> String) { val e = assertFailsWith<SvgError> { body() }; assertTrue(message in e.message!!, "'$message' is not in: ${e.message}") }

    @Test fun `a changed icon`() {
        differs("Down", index("M7 10l5 5 5-5M12 15V3", "M7 10l5 5 5-5M12 15.1V3"))
        differs("Trash", index("M4 7h16M10 11v6", "M4 7h16M10 11v5"))
        differs("Page", index("""page: '<path d="M5 4h14v16H5z"/>""", """page: '<path d="M5 4h14v15H5z"/>"""))
        differs("Play", index("M8 5v14l11-7z", "M8 5v14l12-7z"))
        differs("Logo", index("""<rect x="6.31" y="19.3" width="10.4" height="1.4" rx="0.7" fill="#E0B341"/>""", """<rect x="6.31" y="19.3" width="10.4" height="1.4" rx="0.7" fill="#E0B342"/>"""))
        differs("Uz", flags("[9.6,1.5]", "[9.7,1.5]"))
        differs("Ru", flags("#D52B1E", "#D52B1F"))
        differs("row", flags("w = 22, h = 15", "w = 24, h = 15"))
    }
    @Test fun `every number of every icon counts`() {
        // the drawings alone, with one digit changed: another file, or an error; never the same. Turning a circle's arc is
        // the exception ("a2 2 0 …"): that changes nothing on the web either
        val drawing = Regex("""<svg[^>]*>.*?</svg>|(?<=')<(?:path|circle|rect)[^']*""")
        val same = mutableListOf<String>()
        var tried = 0
        val now = source()
        for (d in drawing.findAll(web.index.substringBefore("const svgI")) + Regex("""const (?:IC|MI) = \{[^}]*}|const (?:STAR|STAR_S|WARN|TRASH) = .*""").findAll(web.index)) {
            for (n in Regex("""(?<=[ "a-zA-Z,.-])\d(?=[\d ."a-zA-Z,-])""").findAll(d.value).filterIndexed { i, _ -> i % 3 == 0 }) {
                val at = d.range.first + n.range.first
                if (Regex("""viewBox="[^"]*$|[aA]([\d.]+) \1 $""").containsMatchIn(web.index.substring(d.range.first, at))) continue
                tried++
                val other = web.index.replaceRange(at, at + 1, ((n.value.toInt() + 1) % 10).toString())
                if (runCatching { source(index = other) }.getOrNull() == now) same += web.index.substring(at - 30, at + 10)
            }
        }
        assertTrue(tried > 200, "only $tried numbers were found")
        assertEquals(emptyList(), same)
    }
    @Test fun `a changed line width`() {
        fails("is not the same drawing", { index("""id="backBtn" aria-label="Orqaga" style="margin-left:-8px"><svg class="i" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"""", """id="backBtn" aria-label="Orqaga" style="margin-left:-8px"><svg class="i" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"""") })
        // of svgI(), which draws IC and MI; the star is written a second time, in STAR
        fails("Star: STAR is not the same drawing as [MI.star]", { index("""`<svg class="i" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"""", """`<svg class="i" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"""") })
    }
    @Test fun `a new icon`() {
        fails("new on the web, without a line in WebIconNames.kt: [IC.bell]", { index("const IC = {", "const IC = { bell:'<path d=\"M1 1h9\"/>',") })
        fails("[BELL]", { index("const TRASH = ", "const BELL = '<path d=\"M1 1h9\"/>';\nconst TRASH = ") })
        fails("[#newBtn (2)]", { index("<path d=\"M14 3v5h5M12 12v6M9 15h6\"/></svg>", "<path d=\"M14 3v5h5M12 12v6M9 15h6\"/></svg><svg class=\"i\" viewBox=\"0 0 24 24\"><circle r=\"9\"/></svg>") })
        fails("an <svg> without a class", { index("const TRASH = ", "const f = n => `<svg viewBox=\"0 0 9 9\"><circle r=\"\${n}\"/></svg>`;\nconst TRASH = ") })
        fails("what it draws is not understood", { index("const TRASH = ", "const f = n => svgI(`<circle r=\"\${n}\"/>`);\nconst TRASH = ") })
        fails("drawings outside the places", { source(scripts = web.scripts + ("new.js" to "x.innerHTML = '<svg viewBox=\"0 0 9 9\"></svg>'")) })
        fails("what it draws is not understood", { index("${'$'}{svgI(IC.music)}", "${'$'}{svgI(pick)}") })
        fails("the languages have the flags", { flags("flag: 'gb'", "flag: 'us'") })
    }
    @Test fun `a removed icon`() {
        fails("MI.moon (Moon in WebIconNames.kt) is not on the web any more", { index("moon: '<path d=\"M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z\"/>',", "") })
        fails("is not on the web any more", { source(index = web.index.replace(Regex("""(id="findNext"[^>]*>)<svg.*?</svg>"""), "$1")) })
    }
    @Test fun `CSS that paints icons`() {
        fails("paints SVG in a way", { index("</style>\n", ".vs-ic svg{stroke-width:3}\n</style>\n") })
        fails("paints SVG in a way", { index(".rr svg path{fill:currentColor}", ".rr svg path{fill:var(--accent)}") })
        fails("the CSS has no rule `.rr svg path", { index(".rr svg path{fill:currentColor}", "") })
    }
    @Test fun `a place that takes another icon`() {
        val now = WebIcons(web.index, web.scripts).uses()
        fun changes(from: String, to: String, gone: List<String>, new: List<String>) {
            val then = WebIcons(changed(web.index, from, to), web.scripts).uses()
            assertEquals(gone to new, more(now, then) to more(then, now))
        }
        changes("row('night', 'moon',", "row('night', 'star',", listOf("row night: MI.moon"), listOf("row night: MI.star"))
        changes("toggleFav, { fill: !!fav }", "toggleFav, {}", listOf("row fav: MI.star, fill: !!fav"), listOf("row fav: MI.star"))
        changes("  search: IC.search, down:", "  search: IC.search, copy: IC.copy, down:", listOf(), listOf("copy: IC.copy"))
        changes("  search: IC.search, down:", "  down:", listOf("search: IC.search"), listOf())
        changes("fav: STAR, unfav", "fav: WARN, unfav", listOf("fav: STAR"), listOf("fav: WARN"))
        changes("${'$'}{svgI(IC.music)}", "${'$'}{svgI(IC.folder)}", listOf("class=\"disc\": svgI(IC.music)"), listOf("class=\"disc\": svgI(IC.folder)"))
        changes("${'$'}{STAR_S}</span>", "${'$'}{STAR}</span>", listOf("class=\"rs\": STAR_S"), listOf("class=\"rs\": STAR"))
        changes("\nconst TRASH = ", "\nconst other = IC;\nconst TRASH = ", listOf(), listOf(": IC"))
    }
    @Test fun `pictures that are not inline SVG`() {
        for (css in listOf(".x{-webkit-mask-image:url(icon.svg)}", ".x{background:url(\"a.png\")}", ".x{background:image-set('a.png' 1x)}")) fails("not inline SVG", { index("</style>\n", "$css\n</style>\n") })
        fails("draws something with `content`", { index("</style>\n", ".x::before{content:\"\\2713\"}\n</style>\n") })
        fails("draws something with `content`", { index(".s-tog::after{content:\"\"", ".s-tog::after{content:\"✓\"") })
        for (js in listOf("x.innerHTML = '<img src=\"logo.svg\">'", "document.createElementNS(NS, 'path')", "i.src = 'data:image/svg+xml,'")) fails("not inline SVG", { source(scripts = web.scripts + ("new.js" to js)) })
        fails("a script moves something", { source(scripts = web.scripts + ("new.js" to "svg.style.transform = 'rotate(9deg)'")) })
        fails("a script moves something", { source(scripts = web.scripts + ("new.js" to "document.querySelector('svg').style.rotate = '9deg'")) })
    }
    @Test fun `the frame of the flags`() = fails("BitikFlag draws its frame", { flags("stroke=\"rgba(0,0,0,.18)\"", "stroke=\"rgba(0,0,0,.2)\"") })

    private companion object { const val PATH = "src/main/kotlin/uz/bitik/design/icons/BitikIcons.kt" }
}
