package uz.bitik.design.icons

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/** Something in the web's SVG that this converter does not know. It stops instead of drawing something else. */
class SvgError(message: String) : Exception(message)

/** What is left of a path after conversion: absolute coordinates and only what Compose's Path has too. */
sealed interface Segment {
    data class Move(val x: Double, val y: Double) : Segment
    data class Line(val x: Double, val y: Double) : Segment
    data class Quad(val x1: Double, val y1: Double, val x: Double, val y: Double) : Segment
    data class Cubic(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val x: Double, val y: Double) : Segment
    /** From where the path is, along the ellipse around ([cx], [cy]); angles in degrees, clockwise from the right as on the screen. */
    data class Arc(val cx: Double, val cy: Double, val rx: Double, val ry: Double, val start: Double, val sweep: Double) : Segment
    data object Close : Segment
}

/**
 * The `d` attribute of a path. All commands of SVG 1.1; an error in the data is an error here (a browser would quietly
 * draw the part before it).
 */
fun parsePath(d: String): List<Segment> = PathReader(d).read()

/** The `points` attribute of a polyline or polygon: at least two points. */
fun parsePoints(points: String): List<Pair<Double, Double>> {
    val n = Numbers(points)
    n.space()
    val out = mutableListOf<Pair<Double, Double>>()
    while (!n.atEnd) { if (out.isNotEmpty()) n.comma(); out += n.number() to n.run { comma(); number() }; n.space() }
    if (out.size < 2) throw SvgError("fewer than two points: '$points'")
    return out
}

/** Numbers as SVG writes them: `-.5.5` is two, `1e-3` is one, `1.` is none. */
private class Numbers(val text: String) {
    var at = 0
    val atEnd get() = at == text.length

    fun space() { while (at < text.length && text[at] in " \t\r\n") at++ }
    /** What may stand between two numbers: space, one comma, or nothing. */
    fun comma() { space(); if (at < text.length && text[at] == ',') { at++; space() } }

    fun number(): Double {
        val m = NUMBER.matchAt(text, at) ?: fail("a number")
        at = m.range.last + 1
        return m.value.toDouble()
    }
    /** A flag of an arc is one character and needs nothing after it: `a2 2 0 012 2`. */
    fun flag(): Boolean = when (text.getOrNull(at)) { '0' -> false; '1' -> true; else -> fail("0 or 1") }.also { at++ }
    fun startsNumber() = NUMBER.matchesAt(text, at)
    fun fail(expected: String): Nothing = throw SvgError("expected $expected at character $at of '$text'")

    private companion object { val NUMBER = Regex("""[+-]?(?:\d*\.\d+|\d+(?!\.))(?:[eE][+-]?\d+)?""") }
}

private class PathReader(d: String) {
    private val n = Numbers(d)
    private val out = mutableListOf<Segment>()
    private var x = 0.0
    private var y = 0.0
    private var startX = 0.0
    private var startY = 0.0
    /** The last control point of the command before, for S (after C and S) and T (after Q and T). */
    private var control: Pair<Double, Double>? = null
    private var before = ' '

    fun read(): List<Segment> {
        n.space()
        while (!n.atEnd) {
            val c = n.text[n.at]
            if (c !in "MmLlHhVvCcSsQqTtAaZz") n.fail("a command")
            if (out.isEmpty() && c != 'M' && c != 'm') n.fail("M: a path starts with it")
            n.at++
            n.space()
            if (c == 'Z' || c == 'z') { out += Segment.Close; x = startX; y = startY; before = 'Z'; continue }
            command(c)
            n.space()
            while (n.text.getOrNull(n.at).let { it == ',' } || n.startsNumber()) {
                n.comma()
                command(when (c) { 'M' -> 'L'; 'm' -> 'l'; else -> c })        // more points after a move are lines
                n.space()
            }
        }
        if (out.none { it !is Segment.Move && it !is Segment.Close }) throw SvgError("a path that draws nothing: '${n.text}'")
        return out
    }

    private fun command(c: Char) {
        val relative = c.isLowerCase()
        val fromX = if (relative) x else 0.0
        val fromY = if (relative) y else 0.0
        fun point(): Pair<Double, Double> { val a = n.number(); n.comma(); return fromX + a to fromY + n.number() }
        fun next(): Pair<Double, Double> { n.comma(); return point() }
        /** The control point before, mirrored; the current point if the command before was of another kind. */
        fun mirrored(kinds: String) = control.takeIf { before in kinds }?.let { (a, b) -> 2 * x - a to 2 * y - b } ?: (x to y)

        // after Z a new part starts where the last one did; Compose is told so and does not have to know
        if (before == 'Z' && c != 'M' && c != 'm') out += Segment.Move(x, y)
        val kind = c.uppercaseChar()
        var last: Pair<Double, Double>? = null
        val to: Pair<Double, Double>
        when (kind) {
            'M' -> { to = point(); out += Segment.Move(to.first, to.second); startX = to.first; startY = to.second }
            'L' -> { to = point(); out += Segment.Line(to.first, to.second) }
            'H' -> { to = fromX + n.number() to y; out += Segment.Line(to.first, to.second) }
            'V' -> { to = x to fromY + n.number(); out += Segment.Line(to.first, to.second) }
            'C', 'S' -> {
                val a = if (kind == 'C') point() else mirrored("CS")
                last = if (kind == 'C') next() else point()
                to = next()
                out += Segment.Cubic(a.first, a.second, last.first, last.second, to.first, to.second)
            }
            'Q', 'T' -> {
                last = if (kind == 'Q') point() else mirrored("QT")
                to = if (kind == 'Q') next() else point()
                out += Segment.Quad(last.first, last.second, to.first, to.second)
            }
            else -> {
                val rx = n.number(); n.comma()
                val ry = n.number(); n.comma()
                val turn = n.number(); n.comma()
                val large = n.flag(); n.comma()
                val sweep = n.flag()
                to = next()
                out += arc(x, y, rx, ry, turn, large, sweep, to.first, to.second)
            }
        }
        x = to.first; y = to.second; control = last; before = kind
    }
}

/**
 * An elliptical arc from its end points (SVG 1.1, appendix F.6) as a piece of an ellipse: centre, radii, where it starts and how
 * far it goes. Compose's `arcTo` takes just that and draws it with conic sections, as the browser does: nothing comes near only.
 * An ellipse whose axes are turned has no such form; the web has none, so it is an error. (Turning a circle changes nothing.)
 */
fun arc(x0: Double, y0: Double, rx0: Double, ry0: Double, turn: Double, large: Boolean, sweep: Boolean, x: Double, y: Double): List<Segment> {
    if (x0 == x && y0 == y) return emptyList()
    var rx = abs(rx0)
    var ry = abs(ry0)
    if (rx == 0.0 || ry == 0.0) return listOf(Segment.Line(x, y))
    if (rx != ry && turn % 180 != 0.0) throw SvgError("an arc of an ellipse that is turned by $turn degrees")
    // radii that cannot reach from end to end grow until they do
    val reach = hypot((x0 - x) / 2 / rx, (y0 - y) / 2 / ry)
    if (reach > 1) { rx *= reach; ry *= reach }

    // the ends on the unit circle, and its centre: at the same distance from both, on one side of the line between them
    val ax = x0 / rx
    val ay = y0 / ry
    val bx = x / rx
    val by = y / ry
    val square = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
    val toCentre = sqrt((1 / square - .25).coerceAtLeast(0.0)) * if (sweep == large) -1 else 1
    val cx = (ax + bx) / 2 - toCentre * (by - ay)
    val cy = (ay + by) / 2 + toCentre * (bx - ax)
    val start = atan2(ay - cy, ax - cx)
    var angle = atan2(by - cy, bx - cx) - start
    if (angle < 0 && sweep) angle += 2 * PI else if (angle > 0 && !sweep) angle -= 2 * PI
    return listOf(Segment.Arc(cx * rx, cy * ry, rx, ry, start * 180 / PI, angle * 180 / PI))
}
