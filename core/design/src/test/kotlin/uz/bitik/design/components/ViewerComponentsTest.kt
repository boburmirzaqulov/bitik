package uz.bitik.design.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewerComponentsTest {
    /** `#editBtn svg`: 22 px up to `@media (max-width:419.98px)`, 17 px from 420 on. The words come with the smaller icon. */
    @Test fun `the edit button changes at 420 dp`() {
        for (width in listOf(280.dp, 360.dp, 412.dp, 419.dp, 419.9.dp)) {
            assertEquals(22.dp, ViewerBarFit.of(width).editIcon, "$width")
            assertFalse(ViewerBarFit.of(width).editWords, "$width")
        }
        for (width in listOf(420.dp, 432.dp, 800.dp)) {
            assertEquals(17.dp, ViewerBarFit.of(width).editIcon, "$width")
            assertTrue(ViewerBarFit.of(width).editWords, "$width")
        }
    }

    @Test fun `with larger text it keeps its words only in a window as much wider`() {
        assertEquals(ViewerBarFit.Narrow, ViewerBarFit.of(599.dp, growth = 26f / 14))
        assertEquals(ViewerBarFit.Wide, ViewerBarFit.of(800.dp, growth = 26f / 14))
        assertEquals(ViewerBarFit.Narrow, ViewerBarFit.of(419.dp, growth = .85f), "smaller text does not bring the wide bar to a narrow phone")
        assertEquals(ViewerBarFit.Wide, ViewerBarFit.of(420.dp, growth = .85f))
    }

    /** The bar's width comes in whole pixels: a phone of exactly 420 dp must not fall to the narrow side by a rounding. */
    @Test fun `420 dp in pixels are still 420 dp`() {
        for ((px, density) in listOf(420 to 1f, 840 to 2f, 1155 to 2.75f, 1260 to 3f, 1470 to 3.5f, 1680 to 4f))
            with(Density(density)) {
                assertEquals(ViewerBarFit.Wide, ViewerBarFit.of(px.toDp()), "$px px at $density")
                assertEquals(ViewerBarFit.Narrow, ViewerBarFit.of((px - 1).toDp()), "${px - 1} px at $density")
            }
    }

    /**
     * The web's `fitBar`: above 100 % only, and by eight letters of the name's own size (15.5 sp). [titleBox] is the name's box with its
     * paddings while the tag is there: 4 + 4 + 4 dp in the narrow bar, 6 + 6 in the wide one.
     */
    @Test fun `with larger text the type makes room for a name that has room for fewer than eight letters`() {
        fun gone(scale: Float, titleDp: Float, fit: ViewerBarFit = ViewerBarFit.Narrow) = with(Density(2.625f, scale)) { viewerTagGone((titleDp * density).toInt(), fit) }
        for (dp in listOf(0f, 20f, 100f, 300f)) for (scale in listOf(.85f, 1f)) assertFalse(gone(scale, dp), "$dp dp at $scale: at the normal size and below nothing moves")
        // 15.5 sp are 27.5 dp at 200 % on Android 15 (tests/fixtures/font-scale.json): 8 letters are 220 dp, and 12 dp of the box are paddings
        assertTrue(gone(2f, 231.5f)); assertFalse(gone(2f, 232.5f))
        // at 130 % 19.85 dp: 158.8 dp
        assertTrue(gone(1.3f, 170f)); assertFalse(gone(1.3f, 171.5f))
        // 320 dp at 200 % with a tag of five letters: nothing like 232 dp is left beside Back, the tag and ⋮
        assertTrue(gone(2f, 320f - 16f - 42f - 60f - 42f))
        // the wide bar has 6 + 6 dp of paddings, the same sum
        assertTrue(gone(2f, 231.5f, ViewerBarFit.Wide)); assertFalse(gone(2f, 232.5f, ViewerBarFit.Wide))
    }

    @Test fun `the narrow bar is packed tighter`() {
        val narrow = ViewerBarFit.Narrow
        val wide = ViewerBarFit.Wide
        assertEquals(listOf(4.dp, 4.dp, 36.dp, 30.dp, 4.dp), listOf(narrow.gap, narrow.titlePaddingStart, narrow.tagMinWidth, narrow.tagHeight, narrow.tagPaddingH))
        assertEquals(listOf(6.dp, 0.dp, 44.dp, 28.dp, 6.dp), listOf(wide.gap, wide.titlePaddingStart, wide.tagMinWidth, wide.tagHeight, wide.tagPaddingH))
    }

    @Test fun `every kind of icon button has the web's sizes`() {
        val expected = mapOf(
            IconButtonKind.Plain to (42.dp to 22.dp),          // .icon-btn
            IconButtonKind.Round to (44.dp to 22.dp),          // .hbtn
            IconButtonKind.InSearch to (44.dp to 22.dp),       // .h-field .icon-btn
            IconButtonKind.InField to (44.dp to 18.dp),        // .vd-clr
            IconButtonKind.BarEdit to (42.dp to 22.dp),        // #editBtn
            IconButtonKind.OnPhoto to (44.dp to 22.dp),        // #viewer.photo #backBtn
        )
        assertEquals(expected, IconButtonKind.entries.associateWith { it.size to it.iconSize })
    }

    /** Width and offsets of `outline:2px` in pixels, read off Chromium's pictures at `--force-device-scale-factor`. */
    @Test fun `the focus ring is on whole pixels like Chromium's`() {
        for ((density, px) in mapOf(
            1f to listOf(2, 2, -2, -3), 1.5f to listOf(3, 3, -3, -4), 2f to listOf(4, 4, -4, -6), 2.625f to listOf(5, 5, -5, -7),
            2.75f to listOf(5, 5, -5, -8), 3f to listOf(6, 6, -6, -9), 3.5f to listOf(7, 7, -7, -10),
        )) with(Density(density)) {
            assertEquals(px.map { it.toFloat() }, listOf(outlineWidth(), outlineOffset(2.dp), outlineOffset((-2).dp), outlineOffset((-3).dp)), "at $density")
        }
    }

    @Test fun `the ring begins at its offset`() {
        for (offset in listOf(5f, -5f, -7f)) {
            val middle = RoundRect(0f, 0f, 200f, 100f, CornerRadius(30f)).ringed(offset, 5f)
            assertEquals(listOf(-offset, -offset, 200 + offset, 100 + offset), listOf(middle.left + 2.5f, middle.top + 2.5f, middle.right - 2.5f, middle.bottom - 2.5f), "$offset: its inner side")
            assertEquals(30f + offset + 2.5f, middle.topLeftCornerRadius.x, "$offset: the corner keeps its centre")
        }
    }

    @Test fun `the ring of a square row is square`() =
        assertEquals(CornerRadius.Zero, RoundRect(0f, 0f, 360f, 52f, CornerRadius.Zero).ringed(-3f, 2f).topLeftCornerRadius)

    /** The upper edges of the rows in the web's capture `.vsheet` at density 2.625, from its bottom: 982, 845, 709, 572 ... */
    @Test fun `rows of a menu are rounded where the web rounds them`() {
        val sum = RowPlaces(gap = 0f, start = 26.25f, upwards = true)
        val edges = List(8) { -sum.edge.also { _ -> sum.add(sum.least(136.5f), 136.5f) } }
        assertEquals(listOf(26, 163, 299, 436, 572, 709, 845, 982), edges)
    }

    @Test fun `a higher row of a menu gets its height and the next one begins over it`() {
        val sum = RowPlaces(gap = 0f, upwards = true)
        sum.add(sum.least(136.5f), 136.5f)
        val edge = sum.edge
        sum.add(200, 136.5f)
        assertEquals(edge - 200, sum.edge)
    }

    /** The web's sheet of seven rows is 1039 pixels high (396 dp), that of eight 1176 (448 dp). */
    @Test fun `the handle takes the pixel that is left`() = with(Density(2.625f)) {
        assertEquals(1039, 982 + handleHeight(7 * 136.5f))
        assertEquals(1176, 1118 + handleHeight(8 * 136.5f))
        // with larger text one of seven rows is higher, 200 px: the rows end at 1045.25 above the bottom, and the strip takes them to 1103
        assertEquals(1103 - 1045, handleHeight(6 * 136.5f + 200)); assertEquals(57, handleHeight(7 * 136.5f))
    }
}
