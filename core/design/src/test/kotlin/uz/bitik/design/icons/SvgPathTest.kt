package uz.bitik.design.icons

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test
import uz.bitik.design.icons.Segment.Arc
import uz.bitik.design.icons.Segment.Close
import uz.bitik.design.icons.Segment.Cubic
import uz.bitik.design.icons.Segment.Line
import uz.bitik.design.icons.Segment.Move
import uz.bitik.design.icons.Segment.Quad

class SvgPathTest {
    private fun assertPath(d: String, vararg expected: Segment) {
        val actual = parsePath(d)
        assertEquals(expected.map { it::class }, actual.map { it::class }, d)
        expected.zip(actual).forEach { (e, a) -> numbers(e).zip(numbers(a)).forEach { (x, y) -> assertEquals(x, y, 1e-9, "$d: $actual") } }
    }
    private fun numbers(s: Segment) = when (s) {
        is Move -> listOf(s.x, s.y); is Line -> listOf(s.x, s.y); is Quad -> listOf(s.x1, s.y1, s.x, s.y)
        is Cubic -> listOf(s.x1, s.y1, s.x2, s.y2, s.x, s.y); is Arc -> listOf(s.cx, s.cy, s.rx, s.ry, s.start, s.sweep); Close -> emptyList()
    }

    // ---------- commands ----------

    @Test fun `move and line, absolute and relative`() {
        assertPath("M1 2L3 4", Move(1.0, 2.0), Line(3.0, 4.0))
        assertPath("m1 2l3 4", Move(1.0, 2.0), Line(4.0, 6.0))
    }
    @Test fun `horizontal and vertical lines`() {
        assertPath("M1 2H5V7", Move(1.0, 2.0), Line(5.0, 2.0), Line(5.0, 7.0))
        assertPath("M1 2h5v7", Move(1.0, 2.0), Line(6.0, 2.0), Line(6.0, 9.0))
        assertPath("M1 2h5 6", Move(1.0, 2.0), Line(6.0, 2.0), Line(12.0, 2.0))
    }
    @Test fun `points after a move are lines`() {
        assertPath("M1 2 3 4 5 6", Move(1.0, 2.0), Line(3.0, 4.0), Line(5.0, 6.0))
        assertPath("m1 2 3 4 5 6", Move(1.0, 2.0), Line(4.0, 6.0), Line(9.0, 12.0))
        assertPath("M9 9l1 1 1 1", Move(9.0, 9.0), Line(10.0, 10.0), Line(11.0, 11.0))
        assertPath("M9 9m1 1 1 1", Move(9.0, 9.0), Move(10.0, 10.0), Line(11.0, 11.0))
    }
    @Test fun `cubic curves`() {
        assertPath("M1 1C2 3 4 5 6 7", Move(1.0, 1.0), Cubic(2.0, 3.0, 4.0, 5.0, 6.0, 7.0))
        assertPath("M1 1c2 3 4 5 6 7", Move(1.0, 1.0), Cubic(3.0, 4.0, 5.0, 6.0, 7.0, 8.0))
        // every curve of a repeated command starts from the end of the one before
        assertPath("M0 0c1 0 2 0 3 0 1 0 2 0 3 0", Move(0.0, 0.0), Cubic(1.0, 0.0, 2.0, 0.0, 3.0, 0.0), Cubic(4.0, 0.0, 5.0, 0.0, 6.0, 0.0))
    }
    @Test fun `smooth cubic curves mirror the control point`() {
        assertPath("M0 0C1 2 3 4 5 5S8 9 10 10", Move(0.0, 0.0), Cubic(1.0, 2.0, 3.0, 4.0, 5.0, 5.0), Cubic(7.0, 6.0, 8.0, 9.0, 10.0, 10.0))
        assertPath("M0 0c1 2 3 4 5 5s3 4 5 5", Move(0.0, 0.0), Cubic(1.0, 2.0, 3.0, 4.0, 5.0, 5.0), Cubic(7.0, 6.0, 8.0, 9.0, 10.0, 10.0))
        // nothing to mirror: the current point
        assertPath("M1 1S3 4 5 5", Move(1.0, 1.0), Cubic(1.0, 1.0, 3.0, 4.0, 5.0, 5.0))
        assertPath("M0 0Q9 9 1 1S3 4 5 5", Move(0.0, 0.0), Quad(9.0, 9.0, 1.0, 1.0), Cubic(1.0, 1.0, 3.0, 4.0, 5.0, 5.0))
    }
    @Test fun `quadratic curves`() {
        assertPath("M1 1Q2 3 4 5", Move(1.0, 1.0), Quad(2.0, 3.0, 4.0, 5.0))
        assertPath("M1 1q2 3 4 5", Move(1.0, 1.0), Quad(3.0, 4.0, 5.0, 6.0))
        assertPath("M0 0Q1 2 4 4T9 9t1 1", Move(0.0, 0.0), Quad(1.0, 2.0, 4.0, 4.0), Quad(7.0, 6.0, 9.0, 9.0), Quad(11.0, 12.0, 10.0, 10.0))
        assertPath("M1 1T5 5", Move(1.0, 1.0), Quad(1.0, 1.0, 5.0, 5.0))
        assertPath("M0 0C9 9 9 9 1 1T5 5", Move(0.0, 0.0), Cubic(9.0, 9.0, 9.0, 9.0, 1.0, 1.0), Quad(1.0, 1.0, 5.0, 5.0))
    }
    @Test fun `closing returns to the start of the part`() {
        assertPath("M1 1h4v4zm1 1h1", Move(1.0, 1.0), Line(5.0, 1.0), Line(5.0, 5.0), Close, Move(2.0, 2.0), Line(3.0, 2.0))
        // without a move the next part starts where the closed one did
        assertPath("M1 1h4v4Zl1 1", Move(1.0, 1.0), Line(5.0, 1.0), Line(5.0, 5.0), Close, Move(1.0, 1.0), Line(2.0, 2.0))
    }

    // ---------- numbers ----------

    @Test fun `numbers without spaces, with exponents and signs`() {
        assertPath("M-.5.5L1e-3-2", Move(-.5, .5), Line(.001, -2.0))
        assertPath("M+1,2 , 3,4", Move(1.0, 2.0), Line(3.0, 4.0))
        assertPath("M1.5.5.5.25", Move(1.5, .5), Line(.5, .25))
        assertPath("M1E2 2e+1l.5e1-1.5E1", Move(100.0, 20.0), Line(105.0, 5.0))
        assertPath(" \n M 1 2\tL 3 4 ", Move(1.0, 2.0), Line(3.0, 4.0))
    }
    @Test fun `broken data is an error`() {
        for (d in listOf("", "L1 1", "1 1", "M1", "M1 1L2", "M1 1L2 2,", "M1 1,,2 2", "M1 1X2 2", "M1 1L1. 2", "M1 1Lé 2", "M1 1z2 2", "M1 1", "M1 1z", "M1 1A2 2 0 2 0 3 3", "M1 1L,2 2", "M1 1a2 2 0 0"))
            assertFailsWith<SvgError>("'$d'") { parsePath(d) }
    }

    // ---------- arcs ----------

    /** Centre, radii, start and sweep, and that the piece really begins and ends where the path says. */
    private fun assertArc(d: String, vararg expected: Double) {
        val path = parsePath(d)
        assertPath(d, path[0], Arc(expected[0], expected[1], expected[2], expected[3], expected[4], expected[5]))
        val a = path[1] as Arc
        fun at(degrees: Double) = a.cx + a.rx * cos(degrees * PI / 180) to a.cy + a.ry * sin(degrees * PI / 180)
        val end = Regex("""([\d.]+) ([\d.]+)$""").find(d)!!.destructured.let { (x, y) -> x.toDouble() to y.toDouble() }
        val from = path[0] as Move
        for ((p, q) in listOf(at(a.start) to (from.x to from.y), at(a.start + a.sweep) to end)) { assertEquals(q.first, p.first, 1e-9, d); assertEquals(q.second, p.second, 1e-9, d) }
    }
    @Test fun `the flags choose one of four arcs`() {
        // from (4,0) to (0,4) with radius 4: the centre is (0,0) or (4,4), the way a quarter or three, clockwise on the screen if positive
        assertArc("M4 0A4 4 0 0 1 0 4", 0.0, 0.0, 4.0, 4.0, 0.0, 90.0)
        assertArc("M4 0A4 4 0 1 0 0 4", 0.0, 0.0, 4.0, 4.0, 0.0, -270.0)
        assertArc("M4 0A4 4 0 0 0 0 4", 4.0, 4.0, 4.0, 4.0, -90.0, -90.0)
        assertArc("M4 0A4 4 0 1 1 0 4", 4.0, 4.0, 4.0, 4.0, -90.0, 270.0)
    }
    @Test fun `relative arcs, repeated and with flags that stick to the next number`() {
        val quarter = Arc(10.0, 10.0, 4.0, 4.0, 0.0, 90.0)
        assertPath("M14 10a4 4 0 0 1-4 4", Move(14.0, 10.0), quarter)
        assertPath("M14 10a4 4 0 01-4 4", Move(14.0, 10.0), quarter)
        assertPath("M14,10a4,4,0,0,1,-4,4", Move(14.0, 10.0), quarter)
        assertPath("M14 10a4 4 0 01-4 4 4 4 0 01-4-4", Move(14.0, 10.0), quarter, quarter.copy(start = 90.0))
        assertPath("M6 10a4 4 0 014-4h1", Move(6.0, 10.0), quarter.copy(start = 180.0), Line(11.0, 6.0))
    }
    @Test fun `an ellipse`() = assertArc("M16 10A6 2 0 0 1 10 12", 10.0, 10.0, 6.0, 2.0, 0.0, 90.0)
    @Test fun `radii that are too small grow, and their sign means nothing`() {
        assertArc("M0 0A2 2 0 0 1 4 0", 2.0, 0.0, 2.0, 2.0, 180.0, 180.0)
        assertArc("M0 0A1 1 0 0 1 4 0", 2.0, 0.0, 2.0, 2.0, 180.0, 180.0)
        assertArc("M0 0A-2-2 0 0 0 4 0", 2.0, 0.0, 2.0, 2.0, 180.0, -180.0)
        assertArc("M0 0A1 .5 0 0 1 4 0", 2.0, 0.0, 2.0, 1.0, 180.0, 180.0)
    }
    @Test fun `turned axes`() {
        assertPath("M4 0A4 4 30 0 1 0 4", Move(4.0, 0.0), Arc(0.0, 0.0, 4.0, 4.0, 0.0, 90.0))          // of a circle: nothing changes
        assertFailsWith<SvgError> { parsePath("M4 0A4 2 30 0 1 0 4") }
    }
    @Test fun `arcs that are none`() {
        assertPath("M1 1A0 5 0 0 1 4 4", Move(1.0, 1.0), Line(4.0, 4.0))
        assertPath("M1 1A5 5 0 0 1 1 1L2 2", Move(1.0, 1.0), Line(2.0, 2.0))
    }
}
