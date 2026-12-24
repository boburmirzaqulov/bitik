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

    /** The bar's width comes in whole pixels: a phone of exactly 420 dp must not fall to the narrow side by a rounding. */
    @Test fun `420 dp in pixels are still 420 dp`() {
        for ((px, density) in listOf(420 to 1f, 840 to 2f, 1155 to 2.75f, 1260 to 3f, 1470 to 3.5f, 1680 to 4f))
            with(Density(density)) {
                assertEquals(ViewerBarFit.Wide, ViewerBarFit.of(px.toDp()), "$px px at $density")
                assertEquals(ViewerBarFit.Narrow, ViewerBarFit.of((px - 1).toDp()), "${px - 1} px at $density")
            }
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

    /** `outline:2px` is 5 pixels wide at density 2.625, and `outline-offset` is where it starts: outside, just inside, further inside. */
    @Test fun `the focus ring begins at its offset`() = with(Density(2.625f)) {
        val width = outlineWidth()
        assertEquals(5f, width, .05f)
        for (offset in listOf(2.dp, (-2).dp, (-3).dp)) {
            val middle = RoundRect(0f, 0f, 200f, 100f, CornerRadius(30f)).ringed(offset.toPx(), width)
            val inner = -(middle.left + width / 2)          // how far outside the box, on every side
            assertEquals(offset.toPx(), inner, .001f, "$offset left")
            assertEquals(offset.toPx(), middle.right - width / 2 - 200f, .001f, "$offset right")
            assertEquals(offset.toPx(), -(middle.top + width / 2), .001f, "$offset top")
            assertEquals(offset.toPx(), middle.bottom - width / 2 - 100f, .001f, "$offset bottom")
            assertEquals(30f + offset.toPx() + width / 2, middle.topLeftCornerRadius.x, .001f, "$offset: the corner keeps its centre")
        }
    }

    @Test fun `the ring of a square row is square`() =
        assertEquals(CornerRadius.Zero, RoundRect(0f, 0f, 360f, 52f, CornerRadius.Zero).ringed(-3f, 2f).topLeftCornerRadius)

    /** The upper edges of the rows in the web's capture `.vsheet` at density 2.625, from its bottom: 982, 845, 709, 572 ... */
    @Test fun `rows of a menu are rounded where the web rounds them`() {
        val sum = RowSum(start = 26.25f, step = 136.5f)
        val edges = List(8) { sum.edge.also { sum.add(sum.least) } }
        assertEquals(listOf(26, 163, 299, 436, 572, 709, 845, 982), edges)
    }

    @Test fun `a higher row of a menu gets its height and the next one begins over it`() {
        val sum = RowSum(start = 0f, step = 136.5f)
        sum.add(sum.least)
        val edge = sum.edge
        sum.add(200)
        assertEquals(edge + 200, sum.edge)
    }

    /** The web's sheet of seven rows is 1039 pixels high (396 dp), that of eight 1176 (448 dp). */
    @Test fun `the handle takes the pixel that is left`() = with(Density(2.625f)) {
        assertEquals(1039, 982 + handleHeight(7))
        assertEquals(1176, 1118 + handleHeight(8))
    }
}
