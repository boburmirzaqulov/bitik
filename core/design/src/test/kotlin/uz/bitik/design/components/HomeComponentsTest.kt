package uz.bitik.design.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Test
import uz.bitik.design.BitikColors
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

private val DENSITIES = listOf(2f, 2.5f, 2.625f, 2.75f, 3f, 3.5f)

class HomeComponentsTest {
    @Test fun `a tag is the extension in capitals, five letters at most`() {
        for ((name, tag) in listOf(
            "Hisobot.xlsx" to "XLSX", "a.b.PdF" to "PDF", "data.geojson" to "GEOJS", ".env" to "ENV",
            "Makefile" to "FAYL", "nuqta." to "FAYL", "" to "FAYL", "Hisobot.yakuniy nusxa" to "FAYL", "Шартнома.док" to "FAYL", "a.pdf\n" to "FAYL",
        )) assertEquals(tag, fileTag(name, "Fayl"), name)
        assertEquals("POWER", fileTag("slaydlar", "PowerPoint"))
    }

    /** In a Turkish or Azerbaijani phone "i" would otherwise become "İ". */
    @Test fun `a tag does not depend on the phone's language`() {
        val was = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"))
            assertEquals("TIFF", fileTag("rasm.tiff", "Rasm"))
        } finally { java.util.Locale.setDefault(was) }
    }

    @Test fun `a cover is called by its title or by the file's name without the extension`() {
        for ((name, shown) in listOf("Jadval.xlsx" to "Jadval", "a.b.pdf" to "a.b", "papka/iç/Buyruq.pdf" to "Buyruq", "Makefile" to "Makefile", ".env" to ".env", "p.q/r" to "r"))
            assertEquals(shown, coverName(name), name)
        assertEquals("Uy şartnomasi", coverName("2_5287.pdf", "Uy şartnomasi"))
        assertEquals("2_5287", coverName("2_5287.pdf", ""))
    }

    /** The families are the keys of the web's `FAM`: one that is added there needs its colour here. */
    @Test fun `the families are the web's, each with its own colours`() {
        val html = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "web/index.html") }.first { it.exists() }.readText()
        val fam = html.substringAfter("const FAM = {").substringBefore("\n};")
        val pairs = Regex("""(\w+)\s*:\s*\{ c:'--f-(\w+)'""").findAll(fam).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertEquals(pairs.map { it.first }, pairs.map { it.second })
        assertEquals(FileFamily.entries.map { it.name.lowercase() }.sorted(), pairs.map { it.first }.sorted())
        for (files in listOf(BitikColors.Light.files, BitikColors.Dark.files)) {
            assertEquals(FileFamily.entries.size, FileFamily.entries.map { files.of(it) }.distinct().size)
            assertSame(files.sheet, files.of(FileFamily.Sheet))
            assertSame(files.slide, files.of(FileFamily.Slide))
        }
    }

    /** `clamp(84px,calc((100vw - 58px) / 3.5),100px)`, the first two as Chromium laid them out. */
    @Test fun `three and a half covers fill the screen, within limits`() {
        for ((screen, width) in listOf(320 to 84f, 352 to 84f, 360 to 86.29f, 393 to 95.71f, 412 to 100f, 800 to 100f))
            assertEquals(width, with(Density(2.625f)) { shelfCoverWidth(screen.dp) }.value, .01f, "$screen dp")
    }

    /** The first two as Chromium placed them, from the edge of the tile and of the tag's padding: 11.4 and 0.6 px. */
    @Test fun `the letters of a tag stand in the middle, or start at the edge when they are too wide`() {
        assertEquals(11, tagStart(72, 95, .79f))
        assertEquals(1, tagStart(71, 74, 1.37f))
        assertEquals(0, tagStart(95, 95, .79f))
        assertEquals(0, tagStart(99, 95, .79f))
    }

    @Test fun `three dots follow the last word, or take the place of its end`() {
        val ends = listOf(10f, 20f, 30f)
        assertEquals(30f, clampedEnd(ends, ellipsis = 12f, width = 42f))
        assertEquals(20f, clampedEnd(ends, ellipsis = 12f, width = 41f))
        assertEquals(0f, clampedEnd(ends, ellipsis = 12f, width = 15f))
        assertEquals(0f, clampedEnd(emptyList(), ellipsis = 12f, width = 41f))
        assertEquals(20f, clampedEnd(ends.reversed(), ellipsis = 12f, width = 41f), "from right to left the first letter is the rightmost")
    }

    @Test fun `a line can be broken where a browser breaks it`() {
        for ((text, shown) in listOf(
            "Ariza — 2026-yil" to "Ariza — 2026-~yil", "ABCD-1234" to "ABCD-~1234", "2024-2025" to "2024-~2025", "qayta-qayta" to "qayta-~qayta", "олди-сотди" to "олди-~сотди",
            "bir‐ikki" to "bir‐~ikki", "10–20" to "10–~20", "т–5" to "т–~5",
            // may be a minus
            "т-5" to "т-5", "-5" to "-5", "x -5" to "x -5",
            // nothing to break before
            "a- b" to "a- b", "a--b" to "a--~b", "oxiri-" to "oxiri-",
            "km/soat" to "km/^soat", "a|b!c}d" to "a|^b!^c}^d", "км/соат" to "км/соат",
            "a_b.c,d" to "a_b.c,d", "" to "",
        )) assertEquals(shown, withWebBreaks(text).replace('\u200B', '~').replace('\u2060', '^'), text)
    }

    @Test fun `a hold takes half a second, or less where the phone is set so`() {
        fun phone(ms: Long) = object : ViewConfiguration {
            override val longPressTimeoutMillis = ms
            override val doubleTapTimeoutMillis = 1L
            override val doubleTapMinTimeMillis = 2L
            override val touchSlop = 3f
        }
        assertEquals(500, WebHoldConfiguration(phone(1500)).longPressTimeoutMillis)
        assertEquals(400, WebHoldConfiguration(phone(400)).longPressTimeoutMillis)
        assertEquals(3f, WebHoldConfiguration(phone(400)).touchSlop)
    }

    /** The boxes of the spec sheets of recent-row at 360 and 412 dp: 12, 60, 258.52 and 278.52 dp of 328, the last two 52 dp on. */
    @Test fun `a row puts its things where the browser does`() = with(Density(2.625f)) {
        assertEquals(RowColumns(tile = 32, text = 158, textRoom = 489, star = 679, clock = 731), recentRowColumns(861, star = true, clock = 94))
        assertEquals(RowColumns(tile = 32, text = 158, textRoom = 625, star = 815, clock = 867), recentRowColumns(997, star = true, clock = 94))
        assertEquals(RowLines(147, 28, 78), recentRowLines(name = 48, meta = 41, clock = 41))
    }

    /**
     * The rule of docs/large-text.md: with larger text, star and time go to a line of their own when the texts would have less than
     * half of the row. The clock is "12:48" in 13 sp, 94 px at the normal size (the spec sheet of recent-row), and grows as 13 sp do.
     */
    @Test fun `with larger text a row whose texts would have less than half of it gives star and time a line of their own`() {
        fun crowded(scale: Float, screen: Int, star: Boolean, time: Boolean = true) = with(Density(2.625f, scale)) {
            val row = ((screen - 32) * density).toInt()
            val clock = if (time) ceil(94 * 13.sp.toPx() / (13 * density)).toInt() else null
            recentRowIsCrowded(row, recentRowColumns(row, star, clock).textRoom)
        }
        // at the normal size and below nothing moves, however narrow
        for (scale in listOf(.85f, 1f)) for (screen in listOf(240, 320, 360)) assertFalse(crowded(scale, screen, star = true), "$screen dp at $scale")
        // the case that moved the limit from 40 % to 50 %: 200 % on a 360 dp phone, a time and no star: 41.8 % of the row
        with(Density(2.625f, 2f)) { val row = 861; val room = recentRowColumns(row, false, ceil(94 * 25f / 13).toInt()).textRoom; assertTrue(room > .4f * row && room < .5f * row, "$room of $row") }
        assertTrue(crowded(2f, 360, star = false)); assertTrue(crowded(2f, 360, star = true)); assertTrue(crowded(2f, 320, star = false))
        // a row without star and time has nothing to move
        with(Density(2.625f, 2f)) { assertTrue(recentRowColumns(861, false, null).textRoom > .5f * 861) }
        // 320 dp: a row with star and time has 50.8 % at the normal size, so the first step of larger text moves them; a time alone waits longer
        assertTrue(crowded(1.15f, 320, star = true)); assertFalse(crowded(1.15f, 320, star = false))
        // 412 dp at 130 %: room enough
        assertFalse(crowded(1.3f, 412, star = true))
    }

    /** At every width and density: nothing overlaps, and nothing is more than a pixel from where the CSS has it. */
    @Test fun `a row adds before it rounds`() {
        for (screen in listOf(320, 360, 412, 600)) for (d in DENSITIES) for (star in listOf(true, false)) for (clock in listOf(null, 35.48f)) with(Density(d)) {
            val width = ((screen - 32) * d).roundToInt()
            val c = recentRowColumns(width, star, clock?.let { ceil(it * d).toInt() })
            val say = "$screen dp at $d, star $star, clock $clock: $c"
            val end = width / d - 14
            val clockX = if (clock == null) end else end - clock
            val starX = if (clock == null) end - 14 else clockX - 20
            fun near(want: Float, got: Int) = assertTrue(abs(want * d - got) <= 1f, "$say: wanted ${want * d}, got $got")
            near(12f, c.tile); near(60f, c.text)
            if (clock != null) near(clockX, c.clock)
            if (star) near(starX, c.star)
            val textEnd = (if (star) starX else clockX) - if (star || clock != null) 12 else 0
            assertTrue(c.text + c.textRoom <= textEnd * d + 1.5f && c.textRoom >= (textEnd - 60) * d - 1.5f, say)
        }
    }

    @Test fun `a row and its tile grow with the text`() = with(Density(2.625f, 1.3f)) {
        assertTrue(fileTileSize() > 45.dp, "${fileTileSize()}")
        val small = with(Density(2.625f)) { fileTileSize() }
        assertEquals(36f, small.value, .001f)
        val c = recentRowColumns(861, star = false, clock = null)
        assertTrue(c.text >= c.tile + fileTileSize().roundToPx(), "$c")
        assertTrue(recentRowLines(62, 53, 53).height > 147)
        assertTrue(recentRowLines(1, 1, 1).height >= fileTileSize().toPx() + 52, "the tile keeps its padding")
    }

    /** The spec sheets of fav-cover (two lines) and fav-cover-missing in Karakalpak (one, and a warning of three), 86.29 dp wide. */
    @Test fun `the texts of a cover start where the browser has them`() = with(Density(2.625f)) {
        val page = 112.37f * 2.625f
        assertEquals(CoverLines(height = 389, name = 311, icon = 0, warning = 0), coverLines(page, 39.375f, name = 78, warning = null, icon = 0))
        assertEquals(CoverLines(height = 484, name = 311, icon = 408, warning = 366), coverLines(page, 39.375f, name = 39, warning = 117, icon = 34))
    }

    @Test fun `the open button has room for the text it was made for`() {
        for (d in DENSITIES) for (text in 1..400) with(Density(d)) { assertTrue(openFileTextRoom(openFileWidth(text)) - text in 0..1, "$text px at $d") }
        with(Density(2.625f)) { assertEquals(366, openFileWidth(180)); assertEquals(0, openFileTextRoom(10)) }
    }

    /** `repeat(auto-fill,minmax(84px,1fr))` with a gap of 14 px. */
    @Test fun `all covers share the row`() = with(Density(2.625f)) {
        for ((width, columns, each) in listOf(Triple(288, 3, 86.67f), Triple(328, 3, 100f), Triple(380, 4, 84.5f), Triple(378, 4, 84f), Triple(377, 3, 116.33f), Triple(50, 1, 50f))) {
            assertEquals(columns, allCoversColumns(width.dp), "$width dp")
            assertEquals(each, allCoversWidth(width.dp).value, .01f, "$width dp")
        }
    }

    /** 84 dp are 126 at 200 %: two of them in a row of 288 dp. */
    @Test fun `covers grow by half of what their name grows by, and never get narrower`() {
        for ((scale, growth) in listOf(.85f to 1f, 1f to 1f, 1.3f to 1.15f, 2f to 1.5f)) with(Density(2.625f, scale)) {
            assertEquals(84 * growth, shelfCoverWidth(320.dp).value, .01f, "at $scale")
            assertEquals(100 * growth, shelfCoverWidth(412.dp).value, .01f, "at $scale")
        }
        with(Density(2.625f, 2f)) { assertEquals(2, allCoversColumns(288.dp)); assertEquals(137f, allCoversWidth(288.dp).value, .01f) }
    }

    // The pixels that Chromium painted, read off tests/parity's captures: .fav-cover (227 px wide with 2 px borders) and .fav-cover-table (226).
    @Test fun `lines of text on a cover are where the browser paints them`() = with(Density(2.625f)) {
        val c = coverText(223f)
        near(Rect(24f, 26f, 146.65f, 31f), c.heading!!)
        near(listOf(Rect(24f, 58f, 199.75f, 63f), Rect(24f, 77f, 199.75f, 82f), Rect(24f, 95f, 199.75f, 100f), Rect(24f, 113f, 199.75f, 118.5f)), c.lines)
    }

    @Test fun `the grid on a cover is where the browser paints it`() = with(Density(2.625f)) {
        val c = coverGrid(222f)
        assertEquals(null, c.heading)
        near(
            listOf(Rect(24f, 24f, 198.75f, 26.625f)) +
                listOf(55f to 57f, 86f to 89f, 118f to 120f, 149f to 152f).map { (a, b) -> Rect(24f, a, 198.75f, b) } +
                listOf(24f to 27f, 81f to 84f, 139f to 141f, 196f to 198.75f).map { (a, b) -> Rect(a, 24f, b, 152.625f) },
            c.lines,
        )
    }

    @Test fun `a cover has all its lines at every density`() {
        for (d in listOf(.75f, 1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)) for (width in 84..130) with(Density(d)) {
            val inner = (width - 2).dp.toPx()
            val text = coverText(inner).lines
            val grid = coverGrid(inner).lines
            assertEquals(4 to 9, text.size to grid.size, "$width dp at $d")
            for (r in text + grid) assertTrue(r.width >= .5f && r.height >= .5f && r.right <= inner && r.left >= 0f, "$r in $inner at $d")
        }
    }

    private fun near(want: Rect, got: Rect) = assertTrue(listOf(want.left - got.left, want.top - got.top, want.right - got.right, want.bottom - got.bottom).all { abs(it) < .01f }, "wanted $want, got $got")
    private fun near(want: List<Rect>, got: List<Rect>) {
        assertEquals(want.size, got.size)
        want.zip(got).forEach { (w, g) -> near(w, g) }
    }

    @Test fun `lines are broken by hand where the marked text begins them`() {
        val text = "Hisobot 2026-yil a/b uçun"
        val marked = withWebBreaks(text)
        assertEquals(text.length + 2, marked.length, "two marks: after - and after /")
        fun broken(vararg words: String) = withHardBreaks(text, marked, listOf(0) + words.map { marked.indexOf(it) })
        assertEquals("Hisobot 2026-\nyil a/b uçun", broken("yil"))
        assertEquals("Hisobot\n2026-yil a/b\nuçun", broken("2026", "uçun"), "the space goes, no mark stays")
        assertEquals(text, broken())
        assertEquals("1-\na", withHardBreaks("1-\na", "1-\na", listOf(0, 3)), "a break that is there is not doubled")
    }
}
