package uz.bitik.design.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikType
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HomeComponentsTest {
    @Test fun `a tag is the extension in capitals, five letters at most`() {
        for ((name, tag) in listOf(
            "Hisobot.xlsx" to "XLSX", "a.b.PdF" to "PDF", "data.geojson" to "GEOJS", ".env" to "ENV",
            "Makefile" to "FAYL", "nuqta." to "FAYL", "" to "FAYL", "Hisobot.yakuniy nusxa" to "FAYL", "Шартнома.док" to "FAYL",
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
            assertEquals(width, shelfCoverWidth(screen.dp).value, .01f, "$screen dp")
    }

    /** The first two as Chromium placed them, from the edge of the tile and of the tag's padding: 11.4 and 0.6 px. */
    @Test fun `the letters of a tag stand in the middle, or start at the edge when they are too wide`() {
        assertEquals(11, tagStart(72, 95, .79f))
        assertEquals(1, tagStart(71, 74, 1.37f))
        assertEquals(0, tagStart(95, 95, .79f))
        assertEquals(0, tagStart(99, 95, .79f))
    }

    /** What Compose makes of the style: every line up to whole pixels. It must come out at the nearest one instead. */
    @Test fun `a line is as high as the nearest whole number of pixels`() {
        for (d in listOf(1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f)) for (scale in listOf(1f, 1.3f)) for (style in listOf(BitikType.coverName, BitikType.caption, BitikType.coverTag)) with(Density(d, scale)) {
            // through toPx: above 1.03 Android enlarges small text more than large
            val font = style.fontSize.toPx()
            val drawn = ceil(style.withNearestLine(this).lineHeight.value * font)
            val web = style.lineHeight.value * font
            assertTrue(abs(drawn - web) <= .5001f, "${style.fontSize} at $d, text $scale: $drawn px for $web")
        }
    }

    @Test fun `three dots follow the last word, or take the place of its end`() {
        val ends = listOf(10f, 20f, 30f)
        assertEquals(30f, clampedEnd(ends, ellipsis = 12f, width = 42f))
        assertEquals(20f, clampedEnd(ends, ellipsis = 12f, width = 41f))
        assertEquals(0f, clampedEnd(ends, ellipsis = 12f, width = 15f))
        assertEquals(0f, clampedEnd(emptyList(), ellipsis = 12f, width = 41f))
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
}
