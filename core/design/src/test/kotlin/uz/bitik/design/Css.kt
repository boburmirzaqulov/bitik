package uz.bitik.design

import kotlin.math.roundToInt

/** One CSS rule: its selector (white space squeezed), the media query around it ("" for none), its declarations in order. */
class CssRule(val media: String, val selector: String, val declarations: List<Pair<String, String>>) {
    /** The last declaration wins, as in the browser. */
    operator fun get(property: String): String? = declarations.lastOrNull { it.first == property }?.second
    override fun toString() = if (media.isEmpty()) selector else "$media { $selector }"
}

/** As much of a CSS parser as the design tokens need. It must fail loudly rather than skip what it does not understand. */
object Css {
    fun parse(css: String): List<CssRule> = parse(css.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), ""), "")

    private fun parse(css: String, media: String): List<CssRule> {
        val out = mutableListOf<CssRule>()
        var i = 0
        while (true) {
            val open = css.indexOf('{', i)
            if (open < 0) { require(css.substring(i).isBlank()) { "text outside a rule: ${css.substring(i).trim().take(80)}" }; return out }
            var depth = 1
            var end = open + 1
            while (depth > 0) {
                require(end < css.length) { "a rule is not closed: ${css.substring(i, open).trim()}" }
                when (css[end++]) { '{' -> depth++; '}' -> depth-- }
            }
            val head = css.substring(i, open).trim().replace(Regex("""\s+"""), " ")
            val body = css.substring(open + 1, end - 1)
            if (head.startsWith("@media")) out += parse(body, head)
            else if (!head.startsWith("@keyframes")) out += CssRule(media, head, declarations(body))
            i = end
        }
    }

    private fun declarations(body: String) = splitTop(body, ';').filter { it.isNotBlank() }.map {
        val colon = it.indexOf(':')
        require(colon > 0) { "not a declaration: $it" }
        it.substring(0, colon).trim() to it.substring(colon + 1).trim().removeSuffix("!important").trim()
    }

    /** Splits at [separator] outside brackets and quotes. */
    fun splitTop(s: String, separator: Char): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var quote: Char? = null
        var from = 0
        s.forEachIndexed { i, c ->
            when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '(' -> depth++
                c == ')' -> depth--
                c == separator && depth == 0 -> { out += s.substring(from, i); from = i + 1 }
            }
        }
        return out + s.substring(from)
    }

    /** Every number with this unit in a value, in order ("px", "s", "" for plain numbers). */
    fun numbers(value: String, unit: String): List<Double> =
        Regex("""(?<![\w#.-])(-?(?:\d+\.?\d*|\.\d+))$unit(?![\w.%])""").findAll(value).map { it.groupValues[1].toDouble() }.toList()
}

/** Resolves values for one theme: `var(--name)`, and the pairs `var(--L,light) var(--D,dark)`. */
class CssScope(private val root: Map<String, String>, private val dark: Boolean) {
    fun resolve(value: String): String {
        var s = value
        while (true) {
            val at = s.indexOf("var(")
            if (at < 0) return s.trim()
            var depth = 0
            var end = at + 3
            do { when (s[end++]) { '(' -> depth++; ')' -> depth-- } } while (depth > 0)
            val args = Css.splitTop(s.substring(at + 4, end - 1), ',')
            val name = args[0].trim()
            val fallback = args.drop(1).joinToString(",")
            val new = when (name) {
                "--L" -> if (dark) "" else fallback
                "--D" -> if (dark) fallback else ""
                else -> root[name] ?: fallback.ifEmpty { error("$name is not defined") }
            }
            s = s.substring(0, at) + new + s.substring(end)
        }
    }

    /** The first colour in a value, as 0xAARRGGBB, rounded to 8 bits as the browser does when it paints. */
    fun color(value: String): Int {
        val v = resolve(value)
        val m = COLOR.find(v) ?: error("no colour in '$v'")
        return parseColor(v, m)
    }

    private fun parseColor(v: String, m: MatchResult): Int {
        val t = m.value
        if (t.startsWith("#")) {
            val h = t.drop(1).let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }
            require(h.length == 6) { "colour $t: only #rgb and #rrggbb are understood" }
            return (0xFF000000 or h.toLong(16)).toInt()
        }
        if (t.startsWith("rgb")) {
            val n = t.substringAfter('(').trimEnd(')').split(',').map { it.trim().toDouble() }
            return argb(if (n.size > 3) n[3] else 1.0, n[0] / 255, n[1] / 255, n[2] / 255)
        }
        // color-mix(in srgb, <a> <p>%, <b>)
        val open = m.range.first + "color-mix".length
        var depth = 0
        var end = open
        do { when (v[end++]) { '(' -> depth++; ')' -> depth-- } } while (depth > 0)
        val args = Css.splitTop(v.substring(open + 1, end - 1), ',').map { it.trim() }
        require(args.size == 3 && args[0] == "in srgb") { "only color-mix(in srgb, a p%, b) is understood: $v" }
        val part = Regex("""([\d.]+)%""").find(args[1])!!.groupValues[1].toDouble() / 100
        val a = color(args[1])
        val b = color(args[2])
        fun mix(shift: Int) = ((a ushr shift and 255) * part + (b ushr shift and 255) * (1 - part)) / 255
        return argb(1.0, mix(16), mix(8), mix(0))
    }

    private fun argb(a: Double, r: Double, g: Double, b: Double): Int {
        fun q(x: Double) = (x * 255).roundToInt()
        return q(a) shl 24 or (q(r) shl 16) or (q(g) shl 8) or q(b)
    }

    companion object {
        /** Everything that is a colour of its own (not a reference to a custom property). */
        val COLOR = Regex("""#[0-9A-Fa-f]{3,8}\b|\b(?:rgb|hsl|hwb|lab|lch|oklab|oklch)a?\([^)]*\)|\bcolor-mix(?=\()""")
    }
}
