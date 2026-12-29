package uz.bitik.design.icons

import uz.bitik.design.Css

/** An icon as the native side needs it. */
class Icon(val name: String, val at: List<String>, val use: String, val picture: SvgPicture)

/** [row]: the size in Settings, [menu]: in the language menu; width and height in CSS px. */
class Flags(val icons: List<Icon>, val row: Pair<Int, Int>, val menu: Pair<Int, Int>)

/**
 * Finds every icon in the web app's sources without running them: the page ([index], uz.bitik.design.WebPage: web/index.html with what became native) and web/\*.js ([scripts], by name).
 * Icons are found where the app keeps them today:
 * - `IC` and `MI`, and constants like `TRASH` that hold only shapes: drawn by `svgI(...)`, whose attributes are read from its
 *   own template;
 * - a whole `<svg>…</svg>` in a constant (`STAR`) or in the HTML. One in the HTML is named by its class (`.h-logo`) or, with
 *   the common class `i`, by the last id before it (`#licRow`, the second one there `#licRow (2)`);
 * - `flag()` in i18n-core.js.
 *
 * Every shape tag in the sources must belong to one of these, every `svgI(...)` must get something known, and the CSS may not
 * have a rule about `fill` or `stroke` that the names do not know. So an icon written in a new way is an error, not a gap.
 *
 * Pictures that are not inline SVG at all (a mask, a glyph in `content`, an .svg file, elements made by a script) are errors too.
 * Which icon a place shows is in [uses]. How large it is, is compared by CssDriftTest and tests/web/icons.test.js.
 *
 * Not looked at: web/editor-src.html (the editor stays in the web engine: docs/native-migration.md, decision 2) and
 * web/licenses.html (a web page; its one icon is the arrow of `#backBtn`).
 */
class WebIcons(private val index: String, private val scripts: Map<String, String>, private val names: List<IconName> = ICON_NAMES, private val flagNames: List<IconName> = FLAG_NAMES) {
    /** Where the shapes of index.html were read, to find those that nobody read. */
    private val read = mutableListOf<IntRange>()
    private val wrapper by lazy { only(Regex("""const svgI = p => `(<svg [^`]*>)\$\{p\}(</svg>)`;"""), index, "svgI") }
    /** Place to the whole `<svg>`. */
    private val found = LinkedHashMap<String, String>()

    private fun only(what: Regex, source: String, name: String): MatchResult {
        val all = what.findAll(source).toList()
        if (all.size != 1) throw SvgError("$name is in the source ${all.size} times (or not in the form that is understood)")
        return all.single()
    }
    private fun put(at: String, svg: String) { if (found.put(at, svg) != null) throw SvgError("two icons at $at") }
    private fun wrapped(shapes: String) = wrapper.groupValues[1] + shapes + wrapper.groupValues[2]

    fun icons(): List<Icon> {
        read.clear(); found.clear()
        read += wrapper.range
        map("IC"); map("MI")
        for (m in Regex("""const (\w+) = '(<[a-z][^'\\]*)';""").findAll(index)) {
            val (name, value) = m.destructured
            if (!SHAPE.containsMatchIn(value)) continue
            read += m.range
            put(name, if (value.startsWith("<svg")) value else wrapped(value))
        }
        for (m in Regex("""\bsvgI\(([^()]*)\)""").findAll(index)) {
            val argument = m.groupValues[1]
            when {
                argument.startsWith("'") -> { read += m.range; put(lastId(m.range.first), wrapped(argument.trim('\''))) }
                argument != "MI[r.ic]" && argument !in found -> throw SvgError("svgI($argument): what it draws is not understood")
            }
        }
        for (m in Regex("""<svg\b(?:(?!</svg>)[^`])*</svg>""").findAll(index)) {
            if (read.any { m.range.first in it }) continue
            read += m.range
            val own = Regex("""^<svg[^>]* class="([^"]*)"""").find(m.value)?.groupValues?.get(1) ?: throw SvgError("an <svg> without a class: ${m.value.take(120)}")
            put(if (own == "i") numbered(lastId(m.range.first)) else ".$own", m.value)
        }
        nothingLeft("index.html", index, read)
        scripts.forEach { (file, source) -> if (file != "i18n-core.js") nothingLeft(file, source.replace(THUMBNAIL, ""), emptyList()) }
        paintRules()
        otherPictures()
        return named(names, found.mapValues { (at, svg) -> at(at) { parseSvg(svg) } }).also { if (it.isEmpty()) throw SvgError("no icons were found") }
    }

    /** `const IC = { key:'shapes', other: IC.key … };` */
    private fun map(name: String) {
        val m = only(Regex("""const $name = \{([^{}]*)\};"""), index, name)
        read += m.range
        val body = m.groupValues[1].trim()
        val entry = Regex("""(\w+):\s*(?:'([^'\\]*)'|(\w+\.\w+))\s*(?:,\s*|$)""")
        var at = 0
        while (at < body.length) {
            val (key, shapes, other) = (entry.matchAt(body, at) ?: throw SvgError("$name: not understood: ${body.substring(at).take(80)}")).also { at = it.range.last + 1 }.destructured
            // `search: IC.search`: the same icon again, no name of its own
            if (other.isEmpty()) put("$name.$key", wrapped(shapes)) else if (other !in found) throw SvgError("$name.$key: there is no $other")
        }
        if (at == 0) throw SvgError("$name is empty")
    }

    private fun lastId(before: Int) = "#" + (Regex(""" id="([\w-]+)"""").findAll(index.substring(0, before)).lastOrNull()?.groupValues?.get(1) ?: throw SvgError("an icon before any id"))
    private fun numbered(at: String) = if (at !in found) at else generateSequence(2) { it + 1 }.map { "$at ($it)" }.first { it !in found }

    private fun nothingLeft(file: String, source: String, read: List<IntRange>) {
        val left = SHAPE.findAll(source).filter { s -> read.none { s.range.first in it } }.map { source.substring(it.range.first).lineSequence().first().take(100) }.toList()
        if (left.isNotEmpty()) throw SvgError("web/$file: drawings outside the places this reader knows:\n" + left.joinToString("\n"))
    }

    /** The CSS of the page and of the language menu. */
    private val css by lazy {
        val page = Regex("""<style>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL).findAll(index).joinToString("\n") { it.groupValues[1] }
        Css.parse(page) + Css.parse(only(Regex("""css\.textContent = `([^`]*)`"""), scripts["i18n-core.js"].orEmpty(), "the language menu's CSS").groupValues[1])
    }

    /** The other ways to put a picture on the page. The app uses none; one that appears has to be understood here first. */
    private fun otherPictures() {
        css.forEach { r -> r["content"]?.let { if (it != "\"\"") throw SvgError("the CSS draws something with `content`: $r $it") } }
        for ((file, text) in scripts + ("index.html" to index)) {
            val source = text.replace(THUMBNAIL_IMAGE, "")
            OTHER_PICTURE.find(source)?.let { throw SvgError("web/$file: a picture that is not inline SVG: ${around(source, it.range.first)}") }
            // a bottom sheet that is dragged and a photo that is zoomed; an icon that a script turns would be a third
            MOVED.findAll(source).forEach { if (it.groupValues[1] !in setOf("sheet", "el")) throw SvgError("web/$file: a script moves something: ${around(source, it.range.first)}") }
        }
    }
    private fun around(source: String, at: Int) = source.substring((at - 30).coerceAtLeast(0), (at + 70).coerceAtMost(source.length)).trim()

    /**
     * Every place in the scripts of index.html that takes an icon, as "what is nearest before it on the line: what it takes":
     * each mention of `IC`, `MI`, `svgI` and of a constant that holds an icon, and every row of the viewer's menu. (Icons in the
     * HTML are found by their place anyway, see [IconName.at].)
     */
    fun uses(): List<String> {
        icons()
        val constants = found.keys.filter { it.all { c -> c.isUpperCase() || c == '_' } }
        if (constants.isEmpty()) throw SvgError("no constants with icons")
        val taken = Regex("""\bsvgI\([^()]*\)|\b(?:IC|MI)\b(?:[.\[]['\w.]+]?)?|\b(?:svgI|${constants.joinToString("|")})\b""")
        val out = mutableListOf<String>()
        for (line in index.substring(only(Regex("""const svgI = .*"""), index, "svgI").range.last).lines()) for (m in taken.findAll(line)) {
            val before = line.substring(0, m.range.first)
            if (Regex("""\bconst $""").containsMatchIn(before)) continue             // where it is made
            val near = NEAR.findAll(before).lastOrNull()?.value?.trim(' ', ':', ',') ?: ""
            out += "$near: " + m.value.replace(Regex("""'<.*'"""), "'…'")
        }
        val menu = only(Regex("""function menuRows\(\w*\)\{\n(.*?)\n\}""", RegexOption.DOT_MATCHES_ALL), index, "menuRows()").groupValues[1]
        for (row in menu.split(Regex("""\brow\(""")).drop(1)) {
            val (id, icon) = (Regex("""'(\w+)', '(\w+)',""").matchAt(row, 0) ?: throw SvgError("a row of the menu: not understood: ${row.take(80)}")).destructured
            out += "row $id: MI.$icon" + (Regex("""\bfill: [^,}]+""").find(row)?.let { ", " + it.value.trim() } ?: "")
        }
        return out.sorted()
    }

    /** The rules of the CSS that paint icons: exactly the ones that the names use, and they fill with `currentColor`. */
    private fun paintRules() {
        val rules = css.filter { r -> r.declarations.any { (p, _) -> p == "fill" || p.startsWith("fill-") || p.startsWith("stroke") } }
        val known = names.mapNotNull { it.rule }.toSet()
        for (r in rules) if (r.key !in known || r.declarations != listOf("fill" to "currentColor")) throw SvgError("the CSS paints SVG in a way that is not understood: $r ${r.declarations}")
        (known - rules.map { it.key }.toSet()).forEach { throw SvgError("the CSS has no rule `$it{fill:currentColor}` any more") }
    }

    private fun named(names: List<IconName>, pictures: Map<String, SvgPicture>): List<Icon> {
        val new = pictures.keys - names.map { it.at }.toSet()
        if (new.isNotEmpty()) throw SvgError("new on the web, without a line in WebIconNames.kt: $new")
        val icons = LinkedHashMap<String, Icon>()
        for (n in names) {
            val drawn = pictures[n.at] ?: throw SvgError("${n.at} (${n.name} in WebIconNames.kt) is not on the web any more")
            val picture = sameCaps(if (n.rule == null) drawn else filled(drawn))
            val same = icons[n.name]
            if (same != null && same.picture != picture) throw SvgError("${n.name}: ${n.at} is not the same drawing as ${same.at}")
            val at = n.at + if (n.rule == null) "" else " with `${n.rule}`"
            icons[n.name] = Icon(n.name, same?.at.orEmpty() + at, same?.use ?: n.use, picture)
        }
        return icons.values.toList()
    }

    /** All the rules are about `svg path` and not about other shapes. */
    private fun filled(p: SvgPicture) = p.copy(elements = p.elements.map { if (it.tag == "path") it.copy(fill = Paint.Ink) else it })
    /** Where a cap or a join cannot be seen, it must not make two drawings out of one. */
    private fun sameCaps(p: SvgPicture) = p.copy(elements = p.elements.map {
        if (it.stroke == Paint.None) it.copy(width = 0.0, cap = "butt", join = "miter") else if (it.geometry.isClosed()) it.copy(cap = "butt") else it
    })

    // ---------- flags ----------

    /** `flag()` is compared with its known form word by word; only the drawings and the sizes in it may change. */
    fun flags(): Flags {
        val source = scripts["i18n-core.js"] ?: throw SvgError("web/i18n-core.js is missing")
        val f = only(Regex("""function flag\(code, w = (\d+), h = (\d+)\)\{\n(.*?)\n\}\n""", RegexOption.DOT_MATCHES_ALL), source, "flag()")
        nothingLeft("i18n-core.js", source, listOf(f.range))
        val lines = f.groupValues[3].lines().map { it.trim() }.toMutableList()
        for (known in listOf(FLAG_ID, FLAG_BOX, FLAG_STARS)) if (!lines.remove(known)) throw SvgError("flag() does not have this line any more: $known\nBitikFlag draws its frame and corners: look at both")
        val pictures = LinkedHashMap<String, SvgPicture>()
        lines.forEachIndexed { i, line ->
            val (code, shapes, stars, box) = (FLAG_LINE.matchEntire(line) ?: throw SvgError("flag(): not understood: $line")).destructured
            if ((i == lines.lastIndex) != code.isEmpty()) throw SvgError("flag(): the last flag is the one without a code")
            val circles = STAR_AT.findAll(stars).joinToString("") { (it.destructured).let { (x, y) -> """<circle cx="$x" cy="$y" r=".55" fill="#fff"/>""" } }
            pictures[code.ifEmpty { "else" }] = at("flag $code") { parseSvg("""<svg viewBox="${box.ifEmpty { "0 0 30 20" }}">$shapes$circles</svg>""") }
        }
        val calls = (scripts.values + index).flatMap { s -> Regex("""\bflag\(([^()]*)\)""").findAll(s.replace(f.value, "")).map { it.groupValues[1] } }.toSet()
        val menu = calls.mapNotNull { Regex("""l\.flag, (\d+), (\d+)""").matchEntire(it) }.singleOrNull()
        if (menu == null || calls != setOf("l.flag", menu.groupValues[1].let { menu.value })) throw SvgError("flag() is called in other ways than known: $calls")
        val codes = Regex("""flag: '(\w+)'""").findAll(source).map { it.groupValues[1] }.toSet()
        if (codes != setOf("uz") + pictures.keys - "else") throw SvgError("the languages have the flags $codes, flag() draws ${pictures.keys}")
        fun size(m: MatchResult) = m.groupValues[1].toInt() to m.groupValues[2].toInt()
        return Flags(named(flagNames, pictures), size(f), size(menu))
    }

    private fun <T> at(place: String, body: () -> T): T = try { body() } catch (e: SvgError) { throw SvgError("$place: ${e.message}") }

    private companion object {
        val OTHER_PICTURE = Regex("""\burl\((?!#)|\bimage-set\(|\.svg\b|image/svg|createElementNS\(""")
        val MOVED = Regex("""([\w.\])]+)\.style\.(?:transform|rotate|scale|translate)\b""")
        /** An id, a class or a `data-a` in the HTML, a class set by a script, or the key of an object. */
        val NEAR = Regex(""" id="[^"]*"| class="[^"]*"| data-a="[^"]*"|\bclassName = '[^']*'|[\s,{]\w+:(?= *(?:svgI\()?$)""")
        val SHAPE = Regex("""<(?:svg|path|circle|ellipse|rect|line|polyline|polygon|use|image|g|text|symbol|defs|clipPath|mask|linearGradient|radialGradient)\b""")
        /** thumbs.js photographs a document's page through `<foreignObject>`: a picture of HTML, not an icon. */
        val THUMBNAIL = Regex("""`<svg [^`]*<foreignObject [^`]*</svg>`""")
        const val THUMBNAIL_IMAGE = "'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg)"

        const val FLAG_ID = "const id = 'fl' + (++fid);"
        const val FLAG_BOX = "const box = (inner, vb = '0 0 30 20') => `<svg class=\"bk-flag\" width=\"\${w}\" height=\"\${h}\" viewBox=\"\${vb}\" preserveAspectRatio=\"xMidYMid slice\" aria-hidden=\"true\">" +
            "<defs><clipPath id=\"\${id}\"><rect width=\"100%\" height=\"100%\" rx=\"2\"/></clipPath></defs><g clip-path=\"url(#\${id})\">\${inner}</g>" +
            "<rect width=\"100%\" height=\"100%\" rx=\"2\" fill=\"none\" stroke=\"rgba(0,0,0,.18)\" stroke-width=\".6\"/></svg>`;"
        const val FLAG_STARS = "const stars = (pts) => pts.map(([x, y]) => `<circle cx=\"\${x}\" cy=\"\${y}\" r=\".55\" fill=\"#fff\"/>`).join('');"
        val FLAG_LINE = Regex("""(?:if \(code === '(\w+)'\) )?return box\('([^'\\]*)'(?: \+ stars\(\[((?:\[[\d.]+,[\d.]+],?)+)]\))?(?:, '([^']*)')?\);""")
        val STAR_AT = Regex("""\[([\d.]+),([\d.]+)]""")
    }
}
