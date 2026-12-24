package uz.bitik.design

import kotlin.math.roundToInt

/** One CSS rule: its selector (white space squeezed), the media query around it ("" for none), its declarations in order. */
class CssRule(val media: String, val selector: String, val declarations: List<Pair<String, String>>) {
    /** How the maps name the rule: "@narrow .v-top" for one inside a media query of [MEDIA], else just the selector. */
    val key: String = if (media.isEmpty()) selector else (MEDIA[media] ?: media) + " " + selector
    operator fun get(property: String): String? = declarations.lastOrNull { it.first == property }?.second
    override fun toString() = if (media.isEmpty()) selector else "$media { $selector }"
}

/**
 * As much of a CSS parser as the design tokens need. It must fail loudly rather than skip what it does not understand:
 * at-rules other than `@media`, `@container` (taken like a media query) and `@keyframes`, and rules nested in rules, are an error.
 */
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
            when {
                head.startsWith("@media") || head.startsWith("@container") -> { require(media.isEmpty()) { "a media query in a media query: $head" }; out += parse(body, head) }
                head.startsWith("@keyframes") -> out += CssRule(media, head, listOf("" to body.trim()))
                else -> {
                    require('@' !in head) { "the test does not understand `$head`" }
                    require('{' !in body) { "the test does not understand rules nested in `$head`" }
                    out += CssRule(media, head, declarations(body))
                }
            }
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

    /** Every number with this unit in a value, in order ("px", "s"). */
    fun numbers(value: String, unit: String): List<Double> =
        Regex("""(?<![\w#.-])(-?(?:\d+\.?\d*|\.\d+))$unit(?![\w.%])""").findAll(value).map { it.groupValues[1].toDouble() }.toList()

    /** One spelling for values that mean the same: `0.50px , 1px` and `.5px,1px`. */
    fun normal(value: String): String = value.trim().replace(Regex("""\s+"""), " ").replace(Regex(""" ?([,/]) ?"""), "$1")
        .replace(Regex("""(?<![\w#.])(\d+\.?\d*|\.\d+)""")) { it.value.toBigDecimal().stripTrailingZeros().toPlainString() }

    /** A length, a percentage or an angle: something with a unit. (`0` alone has none.) */
    fun hasLength(value: String) = LENGTH.containsMatchIn(value)
    private val LENGTH = Regex("""(?<![\w#.])(?:\d+\.?\d*|\.\d+)(?:px|r?em|ex|ch|lh|pt|pc|[cm]m|in|Q|[sld]?v(?:w|h|i|b|min|max)|cq\w+|%|deg|turn|rad)(?![\w])""")
}

/**
 * The web's notation for a text size that follows the phone: `var(--sp15,15px)` is 15 sp (web/textsize.js,
 * docs/large-text.md). The tokens are the sizes at 100 %, so the CSS is compared as it is there: the px behind the comma.
 * A length that follows a text size, `calc(36px * var(--x10,1))`, becomes what it comes to at 100 % too, `36px`.
 */
object CssSp {
    private val SP = Regex("""var\(\s*--(sp|x)(?=[\d,)])([^,()]*?)\s*(?:,\s*([^()]*?)\s*)?\)""")

    /** [text] (a style sheet or a whole page) as it is at 100 %. What is not written as it must be goes to [problem]. */
    fun at100(text: String, problem: (String) -> Unit): String {
        // calc() first, while it can still be seen that it follows a text size
        val out = StringBuilder()
        var from = 0
        while (true) {
            val at = text.indexOf("calc(", from)
            if (at < 0) break
            val end = CssScope.closing(text, at + 4)
            val calc = text.substring(at, end)
            out.append(text, from, at)
            out.append(if (SP.containsMatchIn(calc)) evaluate(plain(calc, problem)) else calc)
            from = end
        }
        return plain(out.append(text.substring(from)).toString(), problem)
    }

    private fun plain(text: String, problem: (String) -> Unit) = SP.replace(text) { m ->
        val (kind, name, px) = m.destructured
        if (kind == "x") {
            if (!Regex("""\d+(?:-5)?""").matches(name) || px != "1") problem("`${m.value}`: how much larger a text of N sp is must be written like var(--x15-5,1)")
            "1"
        } else if (Regex("""\d+(?:\.5)?px""").matches(px) && name == px.removeSuffix("px").replace('.', '-')) px
        else { problem("`${m.value}`: the name and the size at 100 % must be the same number, like var(--sp15-5,15.5px)"); px.ifEmpty { "0px" } }
    }

    /** A sum of px and plain numbers, worked out; anything else (`100%`, `env()`, `vw`) stays as it is written. */
    private fun evaluate(calc: String): String {
        val s = calc.removePrefix("calc")
        if (!Regex("""(?:[\d.]+(?:px)?|[-+*/()\s])+""").matches(s)) return calc
        var i = 0
        fun space() { while (i < s.length && s[i].isWhitespace()) i++ }
        lateinit var sum: () -> Double
        fun value(): Double {
            space()
            if (s[i] == '-') { i++; return -value() }
            if (s[i] == '(') { i++; val v = sum(); space(); require(s[i++] == ')') { calc }; return v }
            val m = requireNotNull(Regex("""([\d.]+)(?:px)?""").matchAt(s, i)) { calc }
            i = m.range.last + 1
            return m.groupValues[1].toDouble()
        }
        fun product(): Double {
            var v = value()
            while (true) { space(); when (s.getOrNull(i)) { '*' -> { i++; v *= value() }; '/' -> { i++; v /= value() }; else -> return v } }
        }
        sum = { var v = product(); while (true) { space(); when (s.getOrNull(i)) { '+' -> { i++; v += product() }; '-' -> { i++; v -= product() }; else -> break } }; v }
        val v = sum()
        space()
        require(i == s.length) { "not understood: $calc" }
        return v.toBigDecimal().setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "px"
    }
}

/** Resolves values for one theme: `var(--name)`, and the pairs `var(--L,light) var(--D,dark)`. */
class CssScope(private val root: Map<String, String>, private val dark: Boolean) {
    fun resolve(value: String): String = replace(value) { name, fallback -> side(name, fallback) ?: root[name] ?: fallback.ifEmpty { error("$name is not defined") } }

    /** Only the theme switch: other `var(--name)` stay as they are. */
    fun pairs(value: String): String = replace(value) { name, fallback -> side(name, fallback) }

    private fun side(name: String, fallback: String) = when (name) {
        "--L" -> if (dark) "" else fallback
        "--D" -> if (dark) fallback else ""
        else -> null
    }

    private fun replace(value: String, with: (name: String, fallback: String) -> String?): String {
        var s = value
        var from = 0
        while (true) {
            val at = s.indexOf("var(", from)
            if (at < 0) return s.trim()
            val end = closing(s, at + 3)
            val args = Css.splitTop(s.substring(at + 4, end - 1), ',')
            val new = with(args[0].trim(), args.drop(1).joinToString(","))
            if (new == null) from = at + 4 else s = s.substring(0, at) + new + s.substring(end)
        }
    }

    /** Every colour in a value that is written there and not referred to, for this theme, as 0xAARRGGBB. */
    fun literalColors(value: String): List<Int> { val v = pairs(value); return COLOR.findAll(v).map { parseColor(v, it) }.toList() }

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
        val end = closing(v, open)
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
        /** The end of the bracket that opens at [open]. */
        fun closing(s: String, open: Int): Int {
            var depth = 0
            var end = open
            do { when (s[end++]) { '(' -> depth++; ')' -> depth-- } } while (depth > 0)
            return end
        }

        /** Everything that is a colour of its own (not a reference to a custom property). */
        val COLOR = Regex("""#[0-9A-Fa-f]{3,8}\b|\b(?:rgb|hsl|hwb|lab|lch|oklab|oklch)a?\([^)]*\)|\bcolor-mix(?=\()""")
    }
}
