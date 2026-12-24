package uz.bitik.design.icons

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.icons.Segment.Close
import uz.bitik.design.icons.Segment.Line
import uz.bitik.design.icons.Segment.Move

class SvgTest {
    private fun shapes(body: String, root: String = "fill=\"currentColor\"") = parseSvg("""<svg viewBox="0 0 24 24" $root>$body</svg>""").elements
    private fun geometry(body: String) = shapes(body).single().geometry
    private fun path(vararg s: Segment) = Geometry.Path(s.toList())

    @Test fun circle() = assertEquals(Geometry.Oval(4.5, 6.0, 1.2, 1.2), geometry("""<circle cx="4.5" cy="6" r="1.2"/>"""))
    @Test fun ellipse() = assertEquals(Geometry.Oval(0.0, 6.0, 1.0, 2.0), geometry("""<ellipse cy="6" rx="1" ry="2"/>"""))
    @Test fun `rect with sharp corners`() = assertEquals(Geometry.Box(0.0, 6.67, 30.0, 6.5, 0.0, 0.0), geometry("""<rect y="6.67" width="30" height="6.5"/>"""))
    @Test fun `rect with round corners`() {
        assertEquals(Geometry.Box(1.0, 2.0, 12.0, 10.0, 2.0, 2.0), geometry("""<rect x="1" y="2" width="12" height="10" rx="2"/>"""))
        assertEquals(Geometry.Box(1.0, 2.0, 12.0, 10.0, 2.0, 2.0), geometry("""<rect x="1" y="2" width="12" height="10" ry="2"/>"""))
        assertEquals(Geometry.Box(1.0, 2.0, 12.0, 10.0, 2.0, 3.0), geometry("""<rect x="1" y="2" width="12" height="10" rx="2" ry="3"/>"""))
        // no more than half of a side, each on its own
        assertEquals(Geometry.Box(0.0, 0.0, 12.0, 4.0, 5.0, 2.0), geometry("""<rect width="12" height="4" rx="5"/>"""))
    }
    @Test fun line() = assertEquals(path(Move(1.0, 0.0), Line(3.0, 4.0)), shapes("""<line x1="1" x2="3" y2="4"/>""", "stroke=\"#000\"").single().geometry)
    @Test fun polyline() = assertEquals(path(Move(1.0, 2.0), Line(3.0, 4.0), Line(-.5, .5)), geometry("""<polyline points="1,2 3,4 -.5.5"/>"""))
    @Test fun polygon() = assertEquals(path(Move(1.0, 2.0), Line(3.0, 4.0), Line(5.0, 0.0), Close), geometry("""<polygon points=" 1 2, 3 4 5 0 "/>"""))
    @Test fun `shapes keep their order`() = assertEquals(listOf("circle", "path", "rect"), shapes("""<circle r="1"/><path d="M0 0h1v1"/> <rect width="1" height="1"/>""").map { it.tag })

    // ---------- paints ----------

    @Test fun `shapes inherit the paints of the svg and override them`() {
        val (a, b) = shapes("""<circle r="1"/><circle r="1" fill="#fff" stroke="none"/>""", """fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"""")
        assertEquals(SvgElement("circle", a.geometry, Paint.None, Paint.Ink, 1.9, "round", "round"), a)
        assertEquals(Paint.Solid(0xFFFFFF) to Paint.None, b.fill to b.stroke)
    }
    @Test fun `the defaults of SVG`() = assertEquals(SvgElement("circle", Geometry.Oval(0.0, 0.0, 1.0, 1.0), Paint.Solid(0), Paint.None, 1.0, "butt", "miter"), shapes("""<circle r="1"/>""", "").single())
    @Test fun `colours`() = assertEquals(listOf(0x12355B, 0xAABBCC), shapes("""<circle r="1" fill="#12355B"/><circle r="1" fill="#abc"/>""").map { (it.fill as Paint.Solid).rgb })
    @Test fun `a straight line has no inside to fill`() {
        assertEquals(listOf(Paint.None, Paint.Ink), shapes("""<path d="M0 0h9M9 9h1"/><path d="M0 0h9v9"/>""", """fill="currentColor" stroke="#000"""").map { it.fill })
    }
    @Test fun `where line ends can be seen`() {
        for ((d, closed) in listOf("M0 0h9v9z" to true, "M0 0h9v9zM1 1h1v1z" to true, "M0 0h9v9" to false, "M0 0h9v9M1 1h1v1z" to false, "M0 0h9v9zM1 1h1v1" to false))
            assertEquals(closed, geometry("""<path d="$d"/>""").isClosed(), d)
        assertTrue(geometry("""<circle r="1"/>""").isClosed())
    }

    // ---------- what is not understood stops the build ----------

    @Test fun `everything else is an error`() {
        for (body in listOf(
            "", "text", "<g><circle r=\"1\"/></g>", """<g fill="none"/>""", """<circle r="1"></circle>""", """<text x="1"/>""", """<use href="#a"/>""", "<!-- a note --><circle r=\"1\"/>",
            """<circle r="1" transform="rotate(9)"/>""", """<path d="M0 0h1v1" fill-rule="evenodd"/>""", """<circle r="1" style="fill:red"/>""", """<circle r="1" opacity=".5"/>""",
            """<circle r="1" stroke-dasharray="1 2"/>""", """<circle r="1" x="3"/>""", """<circle r="1" r="2"/>""",
            """<circle cx="1"/>""", """<circle r="0"/>""", """<circle r="-1"/>""", """<circle r="10%"/>""", """<circle r="1px"/>""", """<rect width="9"/>""", """<rect width="9" height="9" rx="-1"/>""",
            """<path/>""", """<path d=""/>""", """<path d="M0 0h1v1" fill="none"/>""", """<path d="M0 0h1"/>""",
            """<polyline points="1 2"/>""", """<polyline points="1 2 3"/>""", """<polygon/>""",
            """<circle r="1" fill="red"/>""", """<circle r="1" fill="rgba(0,0,0,.5)"/>""", """<circle r="1" fill="var(--ink)"/>""", """<circle r="1" stroke-linecap="x"/>""", """<circle r="1" stroke-linejoin="arcs"/>""",
        )) assertFailsWith<SvgError>("'$body'") { shapes(body) }
        for (svg in listOf(
            """<svg><circle r="1"/></svg>""", """<svg viewBox="0 0 24"><circle r="1"/></svg>""", """<svg viewBox="1 0 24 24"><circle r="1"/></svg>""", """<svg viewBox="0 0 24 24"><circle r="1"/>""",
            """<svg viewBox="0 0 24 24" preserveAspectRatio="none"><circle r="1"/></svg>""", """<svg viewBox="0 0 24 24" style="color:red"><circle r="1"/></svg>""",
        )) assertFailsWith<SvgError>(svg) { parseSvg(svg) }
    }
}
