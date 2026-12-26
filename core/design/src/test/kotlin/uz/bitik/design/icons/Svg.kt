package uz.bitik.design.icons

/** An SVG picture: the size of its view box and its shapes in drawing order. */
data class SvgPicture(val width: Double, val height: Double, val elements: List<SvgElement>)

/** One shape with how it is painted. The fill comes first, then the stroke over it, as in SVG. */
data class SvgElement(val tag: String, val geometry: Geometry, val fill: Paint, val stroke: Paint, val width: Double, val cap: String, val join: String)

sealed interface Geometry {
    data class Oval(val cx: Double, val cy: Double, val rx: Double, val ry: Double) : Geometry
    data class Box(val x: Double, val y: Double, val width: Double, val height: Double, val rx: Double, val ry: Double) : Geometry
    data class Path(val segments: List<Segment>) : Geometry
}

sealed interface Paint {
    data object None : Paint
    /** `currentColor`: the colour of the text around the icon; the tint on the native side. */
    data object Ink : Paint
    data class Solid(val rgb: Int) : Paint
}

/** The paint attributes that an element gets from the element around it. */
private data class Style(val fill: Paint = Paint.Solid(0), val stroke: Paint = Paint.None, val width: Double = 1.0, val cap: String = "butt", val join: String = "miter")

private val PAINT_ATTRIBUTES = setOf("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin")
/**
 * What `<svg>` may have. `class`, `aria-hidden`, `width` and `height` are let through without a look: they do not change the
 * drawing, only its size, which native code chooses by itself (compared by CssDriftTest and tests/web/icons.test.js).
 */
private val ROOT_ATTRIBUTES = PAINT_ATTRIBUTES + setOf("viewBox", "class", "aria-hidden", "width", "height")
private val SHAPES = mapOf(
    "path" to setOf("d"), "circle" to setOf("cx", "cy", "r"), "ellipse" to setOf("cx", "cy", "rx", "ry"),
    "rect" to setOf("x", "y", "width", "height", "rx", "ry"), "line" to setOf("x1", "y1", "x2", "y2"),
    "polyline" to setOf("points"), "polygon" to setOf("points"),
)
private val ROOT = Regex("""<svg((?:\s+[\w-]+="[^"]*")*)\s*>(.*)</svg>""", RegexOption.DOT_MATCHES_ALL)
private val ELEMENT = Regex("""\s*<(\w+)((?:\s+[\w-]+="[^"]*")*)\s*/>\s*""")
private val ATTRIBUTE = Regex("""([\w-]+)="([^"]*)"""")

/** A whole `<svg>…</svg>`: a view box from 0 0, then only shapes without children. All the rest (`g`, `transform`, `style`, `opacity`, `fill-rule` …) is an error. */
fun parseSvg(svg: String): SvgPicture {
    val (head, body) = (ROOT.matchEntire(svg.trim()) ?: throw SvgError("not a plain <svg>…</svg>: ${svg.take(120)}")).destructured
    val attributes = attributes("svg", head, ROOT_ATTRIBUTES)
    val box = attributes["viewBox"] ?: throw SvgError("no viewBox: <svg$head>")
    val (x, y, width, height) = box.split(' ').map { it.toDoubleOrNull() ?: throw SvgError("viewBox '$box'") }.also { if (it.size != 4) throw SvgError("viewBox '$box'") }
    if (x != 0.0 || y != 0.0 || width <= 0 || height <= 0) throw SvgError("viewBox '$box': only one that starts at 0 0 is understood")
    return SvgPicture(width, height, parseShapes(body, style(attributes, Style())))
}

private fun parseShapes(body: String, around: Style): List<SvgElement> {
    var at = 0
    val out = mutableListOf<SvgElement>()
    while (at < body.length) {
        val m = ELEMENT.matchAt(body, at) ?: throw SvgError("not a shape without children: ${body.substring(at).take(120)}")
        at = m.range.last + 1
        val (tag, head) = m.destructured
        val own = SHAPES[tag] ?: throw SvgError("<$tag> is not understood")
        val attributes = attributes(tag, head, own + PAINT_ATTRIBUTES)
        val style = style(attributes, around)
        val geometry = geometry(tag, attributes)
        // a straight line has no inside: SVG's default black fill paints nothing there
        val fill = if (geometry is Geometry.Path && geometry.hasNoInside()) Paint.None else style.fill
        val stroke = if (style.width > 0) style.stroke else Paint.None
        if (fill == Paint.None && stroke == Paint.None) throw SvgError("a shape without fill and stroke: <$tag$head>")
        out += SvgElement(tag, geometry, fill, stroke, style.width, style.cap, style.join)
    }
    if (out.isEmpty()) throw SvgError("an <svg> without shapes")
    return out
}

private fun attributes(tag: String, head: String, known: Set<String>): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (m in ATTRIBUTE.findAll(head)) {
        val (name, value) = m.destructured
        if (name !in known) throw SvgError("<$tag $name=\"$value\">: this attribute is not understood")
        if (out.put(name, value) != null) throw SvgError("<$tag> has $name twice")
    }
    return out
}

private fun style(a: Map<String, String>, around: Style) = Style(
    fill = a["fill"]?.let(::paint) ?: around.fill,
    stroke = a["stroke"]?.let(::paint) ?: around.stroke,
    width = a["stroke-width"]?.let { number("stroke-width", it, 0.0) } ?: around.width,
    cap = (a["stroke-linecap"] ?: around.cap).also { if (it !in setOf("butt", "round", "square")) throw SvgError("stroke-linecap '$it'") },
    join = (a["stroke-linejoin"] ?: around.join).also { if (it !in setOf("miter", "round", "bevel")) throw SvgError("stroke-linejoin '$it'") },
)

private fun paint(value: String): Paint = when {
    value == "none" -> Paint.None
    value == "currentColor" -> Paint.Ink
    Regex("#[0-9a-fA-F]{6}").matches(value) -> Paint.Solid(value.drop(1).toInt(16))
    Regex("#[0-9a-fA-F]{3}").matches(value) -> Paint.Solid(value.drop(1).map { "$it$it" }.joinToString("").toInt(16))
    else -> throw SvgError("the colour '$value' is not understood")
}

private fun number(name: String, value: String, least: Double = Double.NEGATIVE_INFINITY): Double {
    val n = if (Regex("""[+-]?(\d*\.\d+|\d+)([eE][+-]?\d+)?""").matches(value)) value.toDouble() else throw SvgError("$name=\"$value\" is not a plain number")
    return if (n >= least) n else throw SvgError("$name=\"$value\" is less than $least")
}

private fun geometry(tag: String, a: Map<String, String>): Geometry {
    fun n(name: String) = a[name]?.let { number(name, it) } ?: 0.0             // SVG's default of every position
    fun size(name: String) = (a[name]?.let { number(name, it, 0.0) } ?: 0.0).also { if (it == 0.0) throw SvgError("<$tag> without a $name draws nothing") }
    return when (tag) {
        "path" -> Geometry.Path(parsePath(a["d"] ?: throw SvgError("<path> without d")))
        "circle" -> Geometry.Oval(n("cx"), n("cy"), size("r"), size("r"))
        "ellipse" -> Geometry.Oval(n("cx"), n("cy"), size("rx"), size("ry"))
        "rect" -> {
            val width = size("width")
            val height = size("height")
            // one radius stands for both, and none is more than half of its side
            val rx = (a["rx"] ?: a["ry"])?.let { number("rx", it, 0.0) } ?: 0.0
            val ry = (a["ry"] ?: a["rx"])?.let { number("ry", it, 0.0) } ?: 0.0
            Geometry.Box(n("x"), n("y"), width, height, rx.coerceAtMost(width / 2), ry.coerceAtMost(height / 2))
        }
        "line" -> Geometry.Path(listOf(Segment.Move(n("x1"), n("y1")), Segment.Line(n("x2"), n("y2"))))
        else -> {
            val points = parsePoints(a["points"] ?: throw SvgError("<$tag> without points"))
            Geometry.Path(points.mapIndexed { i, (x, y) -> if (i == 0) Segment.Move(x, y) else Segment.Line(x, y) } + if (tag == "polygon") listOf(Segment.Close) else emptyList())
        }
    }
}

/** True if no part of the path is more than one straight line. */
private fun Geometry.Path.hasNoInside(): Boolean {
    if (segments.any { it is Segment.Quad || it is Segment.Cubic || it is Segment.Arc }) return false
    var lines = 0
    for (s in segments) when (s) { is Segment.Move -> lines = 0; is Segment.Line -> if (++lines > 1) return false; else -> {} }
    return true
}

/** True if the ends of lines cannot be seen: every part of the outline is closed, so `stroke-linecap` changes nothing. */
fun Geometry.isClosed(): Boolean = this !is Geometry.Path || segments.withIndex().all { (i, s) -> s !is Segment.Move || i == 0 || segments[i - 1] == Segment.Close } && segments.last() == Segment.Close
