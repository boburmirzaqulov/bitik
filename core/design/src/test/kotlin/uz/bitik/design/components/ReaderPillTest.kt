package uz.bitik.design.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReaderPillTest {
    /** Widths and places in dp, at 1 px per dp. */
    private fun places(scale: Float, room: Float, vararg wide: Float, wraps: Boolean = true) = with(Density(1f, scale)) { readerPlaces(wide.toList(), room, 11f, wraps) }

    @Test fun `one line, whatever the room, up to 100 percent`() {
        for (scale in listOf(.85f, 1f)) for (room in listOf(100f, 334f)) places(scale, room, 64f, 76f, 47f).run {
            assertEquals(listOf(0f, 66f, 153f), left); assertEquals(listOf(0f, 0f, 0f), top); assertEquals(200f, wide); assertEquals(46f, high)
        }
        places(1f, 334f, 47f).run { assertEquals(47f, wide); assertEquals(listOf(0f), left) }
    }

    /** `:root[data-text="larger"] .rdpill{flex-wrap:wrap;justify-content:center}`, `.rdseg button,.rdaa{flex:1 0 auto}` */
    @Test fun `with larger text what has no room goes on below`() {
        places(2f, 200f, 64f, 76f, 47f).run { assertEquals(200f, wide, "it just fits"); assertEquals(46f, high) }
        // Aa under the views, as wide as the line; the views in the middle of theirs
        places(2f, 199f, 64f, 76f, 47f).run {
            assertEquals(listOf(28.5f, 94.5f, 0f), left); assertEquals(listOf(0f, 0f, 48f), top); assertEquals(listOf(64f, 76f, 199f), width)
            assertEquals(199f, wide); assertEquals(94f, high)
        }
        // each view in a line of its own, as wide as that
        places(2f, 141f, 64f, 76f, 47f).run { assertEquals(listOf(0f, 0f, 0f), left); assertEquals(listOf(0f, 48f, 96f), top); assertEquals(listOf(141f, 141f, 141f), width); assertEquals(142f, high) }
        // "A− 100% A+" stays together
        places(2f, 141f, 46f, 50f, 50f, 47f, wraps = false).run { assertEquals(listOf(0f, 0f, 0f, 48f), top) }
    }

    @Test fun `the end of the document is told how much higher the pill is`() {
        with(Density(2.625f, 2f)) {
            assertEquals(0.dp, readerPillMore(145), "one line"); assertEquals(0.dp, readerPillMore(0), "not shown")
            assertTrue(readerPillMore(271).value in 47f..48f)
        }
        with(Density(2.625f, 1f)) { assertEquals(0.dp, readerPillMore(271)) }
    }

    /** `calc(24px - 8px * var(--x14-5))`: 16 dp for letters as large as at 100 %, 13.43 for those of 19.15 px. */
    @Test fun `the views give some of their paddings to their words`() {
        assertEquals(16f, with(Density(1f, 1f)) { viewPadding() })
        with(Density(3f, 2f)) { assertTrue(viewPadding() / 3 in 7.9f..12f); assertEquals(0f, viewPadding() * 64 % 1) }
    }
}
