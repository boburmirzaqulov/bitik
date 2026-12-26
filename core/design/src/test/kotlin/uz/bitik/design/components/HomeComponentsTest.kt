package uz.bitik.design.components

import android.annotation.SuppressLint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import org.junit.Test
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikType
import uz.bitik.design.phoneDensity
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
    /** 507.375 px in the middle of 1200 are painted from 346 to 854: 508. What does not know where it will stand is painted by its height alone. */
    @Test fun `a panel in the middle of the window is painted from edge to edge`() {
        val panel = ExactHeight()
        assertEquals(507, panel.painted(507.375f))
        panel.room = 1200
        assertEquals(508, panel.painted(507.375f))
        assertEquals(741 + 1, panel.painted(741.3125f))
        assertEquals(740, panel.painted(740f))
        panel.room = 1201
        assertEquals(507, panel.painted(507.375f))
    }

    /** The rows of a lazy list stand on whole pixels; a browser adds the fractions. A hundred rows may not drift from it. */
    @Test fun `rows begin where the sum of those before them is`() {
        val rows = HomeRows()
        rows.show(List(100) { it })
        rows.begins = .25f
        for (i in 0 until 100) rows.tell(i, 157.5f)
        assertEquals(.25f + 99 * 157.5f, rows.top(99))
        assertEquals(.25f, rows.top(0))
        // a row that goes takes its height with it, one that is not known yet begins the sum anew, and none may ask for a place that is not there
        rows.show(listOf(0, 2, 200, 3))
        assertEquals(.25f + 2 * 157.5f, rows.top(2))
        assertEquals(0f, rows.top(3))
        assertEquals(0f, rows.top(50))
    }

    @Test fun `a text in one line has no line breaks and no double spaces, as in a browser`() {
        for ((text, shown) in listOf("a\nb" to "a b", "a \t\r\n b" to "a b", "  a  b " to "a b", "\n" to "", "" to "", "a\u00A0\u00A0b" to "a\u00A0\u00A0b"))
            assertEquals(shown, asOneLine(text))
        val usual = "Hisobot.xlsx"
        assertSame(usual, asOneLine(usual))
    }

    /** The drawing on a cover that begins on a part of a pixel: read off the browser's picture at 2.625. */
    @Test fun `the lines of a cover are where its exact beginning puts them`() {
        with(Density(2.625f)) {
            val whole = coverText(258.5f).lines.map { it.top }
            assertTrue(coverText(258.5f, 0f, .49f).lines[0].top - whole[0] in 0f..1f)
            assertTrue(whole[0] - coverText(258.5f, 0f, -.49f).lines[0].top in 0f..1f)
            assertTrue(DENSITIES.any { d -> with(Density(d)) { coverText(258.5f, 0f, -.49f).lines[0].top != coverText(258.5f, 0f, .49f).lines[0].top } })
        }
    }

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

    /**
     * As Chromium placed them (the spec sheets of recent-row and viewer-top): "DOCX" is 78.06 px wide on a tile of 94.5 at 2.625, with
     * the space after its last letter, and begins 8.22 px behind the tile's edge.
     */
    @Test fun `the letters of a tag stand in the middle, or start at the edge when they are too wide`() {
        assertEquals(8, tagStart(94.5f, 78.06f))
        assertEquals(9, tagStart(94.5f, 78.06f, begins = .4f), "from where the tile really begins")
        assertEquals(0, tagStart(94.5f, 94.5f))
        assertEquals(0, tagStart(94.5f, 99f))
        assertEquals(115.5f, tagWidth(word = 71.3f, least = 115.5f, padding = 21f)); assertEquals(179.13f, tagWidth(word = 137.13f, least = 115.5f, padding = 21f), .001f)
    }

    /** Tiles of recent-row (the letters' box from the tile's top): 31.13 px at 100 %, 40.37 at 130 %, 38.25 at 3.25 px per dp; the tag of the bar at 3.25: 28.5. */
    @Test fun `the letters of a tag are higher than their line, and begin a whole number of pixels above it`() {
        assertEquals(-3, halfLeading(26.25f, 32)); assertEquals(-4, halfLeading(34.125f, 41)); assertEquals(-4, halfLeading(32.5f, 39)); assertEquals(1, halfLeading(50.7f, 47)); assertEquals(2, halfLeading(51f, 47))
        assertEquals(31, tagTop(94.5f, 26.25f, 32)); assertEquals(40, tagTop(122.85f, 34.125f, 41)); assertEquals(38, tagTop(117f, 32.5f, 39)); assertEquals(29, tagTop(97.5f, 32.5f, 39))
        assertEquals(28, tagTop(97.5f, 32.5f, 39, begins = -.25f))
    }

    @Test fun `three dots follow the last word, or take the place of its end`() {
        val ends = listOf(10f, 20f, 30f)
        assertEquals(30f, clampedEnd(ends, ellipsis = 12f, width = 42f))
        assertEquals(20f, clampedEnd(ends, ellipsis = 12f, width = 41f))
        assertEquals(0f, clampedEnd(ends, ellipsis = 12f, width = 15f))
        assertEquals(0f, clampedEnd(emptyList(), ellipsis = 12f, width = 41f))
        assertEquals(20f, clampedEnd(ends.reversed(), ellipsis = 12f, width = 41f), "from right to left the first letter is the rightmost")
        // the width counts with its part of a pixel: a cover of 468.2 px has room for a word that one of 468 has not
        assertEquals(392.5f, clampedEnd(listOf(347.875f, 392.5f), ellipsis = 75.625f, width = 468.2f)); assertEquals(347.875f, clampedEnd(listOf(347.875f, 392.5f), ellipsis = 75.625f, width = 468f))
    }

    /** What is hidden behind the cut is what stands there, whatever its place in the name. */
    @Test fun `the letters behind a cut are found by where they stand`() {
        fun hidden(text: String, x: Float, vararg ends: Float) = hiddenLetters(text, ends.toList(), x).map { if (it) 'x' else '.' }.joinToString("")
        assertEquals("...xx", hidden("Fayl1", 30f, 10f, 20f, 30f, 40f, 50f))
        assertEquals("xx...", hidden("\u05D0\u05D1\u05D2\u05D3\u05D4", 30f, 50f, 40f, 30f, 20f, 10f), "Hebrew: its first letters stand on the right")
        assertEquals("..xx..", hidden("ab\u05D0\u05D1\u05D2\u05D3", 40f, 10f, 20f, 60f, 50f, 40f, 30f), "after two Latin letters the Hebrew ones run back towards them")
        // an accent of its own has no width: it says the edge of its letter where the line goes on, on the left in Arabic, and goes with the letter
        assertEquals("xx..", hidden("\u0628\u064E\u062A\u0627", 20f, 30f, 20f, 20f, 10f)); assertEquals("...xx", hidden("a\u0301b\uD83D\uDE00", 20f, 10f, 10f, 20f, 40f, 20f))
        assertEquals("", hidden("", 0f))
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
    /** The owner's phone at 180 %: the texts begin at 211.25 px, the star is 45.5 px wide and the gap 19.5. */
    @Test fun `the time under the texts stands behind the star by exact lengths`() = with(Density(3.25f, 1.8f)) {
        assertEquals(276, timeUnder(211.25f, star = true)); assertEquals(211, timeUnder(211.25f, star = false))
    }

    @Test fun `a row puts its things where the browser does`() = with(Density(2.625f)) {
        assertEquals(RowColumns(tile = 32, textExact = 157.5f, textRoom = 489.5f, star = 679, clock = 731), recentRowColumns(861, star = true, clock = 94))
        assertEquals(RowColumns(tile = 32, textExact = 157.5f, textRoom = 625.5f, star = 815, clock = 867), recentRowColumns(997, star = true, clock = 94))
        assertEquals(158, recentRowColumns(861, star = true, clock = 94).text)
        assertEquals(RowLines(147, 28, 78, exact = 147f, tileExact = 26.25f), recentRowLines(name = 48, meta = 41f, clock = 41))
        // a row that its card put on the pixel before the one it begins at (a sum that ends in .3): the tile is at 26.25 + .3, the lines at 27.69 and 78.31 + .3
        assertEquals(RowLines(147, 28, 79, exact = 147f, tileExact = 26.55f), recentRowLines(name = 48, meta = 41f, clock = 41, begins = .3f))
    }

    /** The narrowest screen (with its two gutters of 16 dp) on which a row keeps star and time beside its texts, in tenths of a dp. */
    private fun Density.narrowestBeside(): Float = (3200..6000).first { !recentRowIsCrowded(((it / 10f - 32) * density).roundToInt()) } / 10f

    /**
     * The rule of docs/large-text.md: with larger text, star and time go to a line of their own when the texts of a row WITH a star and
     * a time of three letters' sizes would have less than half of it: under 140 dp + twice the tile + six times the size of 13 sp.
     * The widths are the web engineers' (the web's `flex-basis` of `.rr`), for the sizes of Android 15 and of Android 7 to 13.
     */
    @SuppressLint("RestrictedApi")
    @Test fun `with larger text the rows of a card give star and time a line of their own at the screen widths of the web`() {
        // a density at which a tenth of a dp is many pixels, so that the rounding of the row's width does not blur the limit
        for ((scale, screen) in listOf(1.15f to 345.4f, 1.3f to 368.8f, 1.5f to 400f, 1.8f to 439.6f, 2f to 466f))
            assertEquals(screen, with(Density(40f, scale)) { narrowestBeside() }, .051f, "Android 15 at $scale")
        val tables = FontScaleConverterFactory.sLookupTables
        for ((scale, screen) in listOf(1.15f to 344.5f, 1.3f to 367f, 1.5f to 397f, 1.8f to 442f, 2f to 472f)) try {
            assertEquals(screen, with(phoneDensity(40f, scale, android = 33)) { narrowestBeside() }, .051f, "Android 13 at $scale")
        } finally { FontScaleConverterFactory.sLookupTables = tables }
        // at the normal size and below nothing moves, however narrow
        for (scale in listOf(.85f, 1f)) for (row in listOf(300, 500, 861)) assertFalse(with(Density(2.625f, scale)) { recentRowIsCrowded(row) }, "$row px at $scale")
        // the phones of the captures: 360 dp at 130 % and 200 % go under, 412 dp at 130 % does not
        assertTrue(with(Density(2.625f, 1.3f)) { recentRowIsCrowded(861) }); assertTrue(with(Density(2.625f, 2f)) { recentRowIsCrowded(861) })
        assertFalse(with(Density(2.625f, 1.3f)) { recentRowIsCrowded(997) })
        // exactly half is enough: 150 % on a 400 dp phone, at every density
        for (d in DENSITIES) assertFalse(with(Density(d, 1.5f)) { recentRowIsCrowded((368 * d).roundToInt()) }, "at $d")
    }

    /** Beside the texts, star and time take their real width: a row without a star has 14 + 6 dp more for its name than one with it. */
    @Test fun `beside the texts a row counts the star and the time it really has`() = with(Density(2.625f, 1.3f)) {
        val both = recentRowColumns(997, star = true, clock = 123).textRoom
        assertTrue(abs(both + (20 * density).roundToInt() - recentRowColumns(997, star = false, clock = 123).textRoom) <= 1)
        assertTrue(recentRowColumns(997, star = false, clock = null).textRoom > recentRowColumns(997, star = false, clock = 123).textRoom + 123)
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
        assertTrue(recentRowLines(62, 53f, 53).height > 147)
        assertTrue(recentRowLines(1, 1f, 1).height >= fileTileSize().toPx() + 52, "the tile keeps its padding")
    }

    /** The spec sheets of fav-cover (two lines) and fav-cover-missing in Karakalpak (one, and a warning of three), 86.29 dp wide. */
    @Test fun `the texts of a cover start where the browser has them`() = with(Density(2.625f)) {
        val page = 112.37f * 2.625f
        val name = coverLines(page, 39.375f, name = 78, warning = null, icon = 0)
        assertEquals(389 to 311, name.height to name.name); assertEquals(310.72f, name.nameExact, .01f)
        val gone = coverLines(page, 39.375f, name = 39, warning = 117, icon = 34)
        assertEquals(listOf(484, 311, 408, 366), listOf(gone.height, gone.name, gone.icon, gone.warning)); assertEquals(365.85f, gone.warningExact, .01f)
    }

    /** docs/large-text.md: 8 dp above and below a label with larger text, never under 52 dp; on Android 7 to 13 one line at 200 % is 54 dp. */
    @SuppressLint("RestrictedApi")
    @Test fun `the open button grows with its label, and keeps 52 dp`() {
        for (d in listOf(2.625f, 3f, 3.25f)) {
            with(Density(d)) { assertEquals((52 * d).roundToInt(), openFileHeight((19 * d).roundToInt()), "at $d"); assertEquals((60 * d).roundToInt(), openFileHeight((60 * d).roundToInt()), "a text that is itself higher") }
            // Android 15 at 200 %: letters of 28 dp, a line of about 1.2 of that
            with(Density(d, 2f)) {
                assertEquals((52 * d).roundToInt(), openFileHeight((33.6f * d).roundToInt()), "one line at $d")
                assertEquals(83.2f * d, openFileHeight((67.2f * d).roundToInt()).toFloat(), 1f, "two lines at $d")
            }
        }
        val tables = FontScaleConverterFactory.sLookupTables
        try { with(phoneDensity(3f, 2f, android = 33)) { assertEquals(32f, BitikType.fab.fontSize.toDp().value, .01f); assertEquals(54.4f * 3, openFileHeight((38.4f * 3).roundToInt()).toFloat(), 1f) } }
        finally { FontScaleConverterFactory.sLookupTables = tables }
    }

    /** `calc(96px - 52px + 16px + 2.5 * var(--sp16,16px))` of `.h-main` with larger text. */
    @Test fun `the end of the list leaves room for a main button of two lines`() {
        assertEquals(96f, with(Density(2.625f)) { homeListPaddingBottom() }.value)
        assertEquals(96f, with(Density(2.625f, .85f)) { homeListPaddingBottom() }.value)
        assertEquals(96 - 52 + 16 + 2.5f * 20.2f, with(Density(2.625f, 1.3f)) { homeListPaddingBottom() }.value, .01f)
        assertEquals(96 - 52 + 16 + 2.5f * 28f, with(Density(3.25f, 2f)) { homeListPaddingBottom() }.value, .01f)
    }

    /**
     * The spec sheets of fav-cover-hyphen at 360 dp, 100 % and 130 %, and of fav-cover at 200 %: the paper inside the border is
     * 222.51 × 290.97 px (256.48 × 335.2, 335.74 × 438.46), the tag "DOCX" begins at 38.87, 178.1 (39.21, 211.31), "PDF" at 78.31, 294.07.
     * The words are 102.76, 136.05 and 137.13 px wide with the space after the last letter, and their letters 41, 54 and 78 px high.
     */
    @Test fun `the type's tag on a cover and its letters stand where the browser has them`() {
        with(Density(2.625f)) { assertEquals(CoverTagPlaces(left = 39, top = 178, right = 184, bottom = 249, letters = 60, lettersTop = 192), coverTagPlaces(222.51f, 290.97f, word = 102.76f, letters = 41)) }
        with(Density(2.625f, 1.3f)) { assertEquals(CoverTagPlaces(left = 39, top = 211, right = 217, bottom = 293, letters = 60, lettersTop = 225), coverTagPlaces(256.48f, 335.2f, word = 136.05f, letters = 54)) }
        with(Density(2.625f, 2f)) { assertEquals(CoverTagPlaces(left = 78, top = 294, right = 257, bottom = 396, letters = 99, lettersTop = 305), coverTagPlaces(335.74f, 438.46f, word = 137.13f, letters = 78)) }
        // a short tag has 44 dp, in the middle
        with(Density(3f)) { assertEquals(CoverTagPlaces(left = 60, top = 255, right = 192, bottom = 336, letters = 110, lettersTop = 272), coverTagPlaces(252f, 384f, word = 31.56f, letters = 47)) }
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

    /** Only the beginning of a name without an end is laid out; whatever is left out, "…" says so. */
    @Test fun `a text that is not read to its end ends in dots`() {
        val asked = ArrayList<Int>()
        fun shown(text: String, wide: (String) -> Boolean) = shortened(text, 8, 32) { asked += it.length; wide(it) }
        assertEquals("a".repeat(8), shown("a".repeat(8)) { true })
        assertEquals(emptyList<Int>(), asked, "a text of a usual length is not measured")
        assertEquals("a".repeat(8) + "…", shown("a".repeat(10_000)) { true }); assertEquals(listOf(8), asked)
        // letters without a width: more of them, to the end if it is near
        asked.clear()
        assertEquals("a.pdf${"\u200B".repeat(15)}.apk", shown("a.pdf${"\u200B".repeat(15)}.apk") { false }); assertEquals(listOf(8, 16), asked)
        asked.clear()
        assertEquals("a.pdf${"\u200B".repeat(27)}…", shown("a.pdf${"\u200B".repeat(500)}.apk") { false }); assertEquals(listOf(8, 16), asked, "at the end nothing is asked any more")
    }

    /** What a reader has as one letter is left out as a whole, not in the middle. */
    @Test fun `a text is shortened between two letters`() {
        fun cut(text: String) = shortened(text, 8, 8) { true }
        assertEquals("1234567…", cut("1234567\uD83D\uDE00 emoji"))
        assertEquals("123456\uD83D\uDE00…", cut("123456\uD83D\uDE00 emoji"))
        assertEquals("1234567…", cut("1234567e\u0301\u0323 accents"))
        val family = "\uD83D\uDC69\u200D\uD83D\uDC67"
        assertEquals("12345…", cut("12345$family family"), "cut between the joiner and the second face")
        assertEquals("1234567…", cut("1234567$family family")); assertEquals("123456…", cut("123456$family family"))
        // an accent for ever is no reason to show nothing; half an emoji is never shown
        assertEquals("a" + "\u0301".repeat(7) + "…", cut("a" + "\u0301".repeat(500)))
        assertEquals("a" + "\uD83D\uDC69\u200D".repeat(2) + "…", cut("a" + "\uD83D\uDC69\u200D".repeat(500)))
    }
}
