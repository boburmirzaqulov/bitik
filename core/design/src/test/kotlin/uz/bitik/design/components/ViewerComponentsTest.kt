package uz.bitik.design.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import uz.bitik.design.BitikColors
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

    @Test fun `icon buttons take the web's colours`() {
        for (colors in listOf(BitikColors.Light, BitikColors.Dark)) for (kind in IconButtonKind.entries) {
            val tint = when (kind) { IconButtonKind.InField -> colors.muted; IconButtonKind.OnPhoto -> Color.White; else -> colors.ink }
            assertEquals(tint, kind.tint(colors), "$kind")
            assertEquals(if (kind == IconButtonKind.OnPhoto) Color(30, 30, 30, 184) else Color.Transparent, kind.fill(colors), "$kind")
        }
    }

    @Test fun `a pull of more than 60 dp closes the menu`() {
        assertFalse(closesMenu((-80).dp))
        assertFalse(closesMenu(60.dp))
        assertTrue(closesMenu(60.5.dp))
    }

    @Test fun `the sheet follows the hand down but not up`() {
        val pull = Pull().apply { sheet = 1000 }
        pull.start(); pull.by(-100f)
        assertEquals(0f, pull.shown)
        pull.by(150f)          // 50 px below where the hand went down, not 150
        assertEquals(.05f, pull.shown)
        pull.by(5000f)
        assertEquals(1f, pull.shown)
        pull.start()
        assertEquals(0f, pull.px)
    }

    @Test fun `a sheet that has no size yet stays where it is`() = assertEquals(0f, Pull().apply { by(40f) }.shown)

    /** `outline-offset` 2 px round a corner of 10 px, and -3 px inside a square row: the ring keeps the corners' centres. */
    @Test fun `the focus ring lies round the element or inside it`() {
        val button = RoundRect(0f, 0f, 42f, 42f, CornerRadius(10f))
        assertEquals(RoundRect(-3f, -3f, 45f, 45f, CornerRadius(13f)), button.grown(3f))
        assertEquals(RoundRect(2f, 2f, 358f, 50f, CornerRadius.Zero), RoundRect(0f, 0f, 360f, 52f, CornerRadius.Zero).grown(-2f))
        assertEquals(CornerRadius.Zero, button.grown(-12f).topLeftCornerRadius)          // never less than a square corner
    }

    /** Seven rows of 136.5 pixels are 955.5 of them, not 7 × 137 = 959: the web's menu is 1039 pixels high with its handle and padding. */
    @Test fun `rows of a menu do not add up their roundings`() {
        val sum = RowSum(start = -.25f, step = 136.5f)
        val heights = List(7) { sum.least.also(sum::add) }
        assertEquals(955, sum.top)
        assertEquals(955, heights.sum())
        assertEquals(setOf(136, 137), heights.toSet())
    }

    @Test fun `a higher row of a menu gets its height and the next one begins under it`() {
        val sum = RowSum(start = 0f, step = 136.5f)
        sum.add(sum.least)
        val top = sum.top
        sum.add(200)
        assertEquals(top + 200, sum.top)
    }
}
