package uz.bitik.design.components

import androidx.compose.ui.unit.Density
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FindBarTest {
    /** `showFind()`, `runFind()`: what stands in `#findCnt`, `.findbar.none`, and `disabled` of the two buttons, which is `n < 2`. */
    @Test fun `the counter says what the web's says`() {
        assertEquals(FindCount("", nothing = false, steps = true), FindCount.Untouched)
        assertEquals(FindCount("", nothing = false, steps = false), FindCount.Empty)
        assertEquals(FindCount("…"), FindCount.busy())
        assertEquals(FindCount("… 0"), FindCount.busy(0))
        assertEquals(FindCount("… 1280"), FindCount.busy(1280))
        assertEquals(FindCount("1 / 1", steps = false), FindCount.found(1, 1))
        assertEquals(FindCount("3 / 17", steps = true), FindCount.found(3, 17))
        assertEquals(FindCount("1 / 100000+", steps = true), FindCount.found(1, 100_000, more = true))
        assertEquals(FindCount("0", nothing = true, steps = false), FindCount.found(0, 0))
        for (busy in listOf(FindCount.busy(), FindCount.busy(5), FindCount.Empty)) assertFalse(busy.nothing, "$busy: a search that has not ended has not found nothing")
    }

    /** `:root[data-text="larger"] .findbar{flex-flow:row-reverse wrap-reverse}`; widths in dp, the lines from the lowest. */
    @Test fun `with larger text the field and then the counter go up`() {
        fun lines(scale: Float, screen: Float, count: Float) = with(Density(2.625f, scale)) { findLines(count * density, (screen - 32) * density) }
        for (scale in listOf(.85f, 1f)) for (screen in listOf(320f, 360f, 800f)) assertEquals(listOf(0..4), lines(scale, screen, 110f), "$screen dp at $scale: one line, however little is left for the field")
        // 130 %: 15 sp are 19.5 dp, so the field asks for 5 × 19.5 + 26 = 123.5 dp; the buttons with their gaps are 138, the counter's least width 76.74
        assertEquals(listOf(0..3, 4..4), lines(1.3f, 360f, 76.74f))
        assertEquals(listOf(0..4), lines(1.3f, 32f + 138f + 76.8f + 4f + 123.6f, 76.74f)); assertEquals(listOf(0..3, 4..4), lines(1.3f, 32f + 138f + 76.8f + 4f + 123.2f, 76.74f))
        // 200 %, "99999 / 100000+": 206 dp have no room beside the buttons in 328
        assertEquals(listOf(0..2, 3..3, 4..4), lines(2f, 360f, 206f))
        // without the buttons' line there is room for the field beside the counter in a wide window
        assertEquals(listOf(0..4), lines(2f, 800f, 206f))
    }

    /** Read off Chromium's pictures of `::-webkit-search-cancel-button`: device pixels, 21 at most, by the size of the letters. */
    @Test fun `the cross that empties the field is as large as Chromium's`() {
        fun size(density: Float, scale: Float = 1f) = with(Density(density, scale)) { cancelSize() }
        assertEquals(10, size(1f)); assertEquals(9, size(1f, .85f)); assertEquals(19, size(1f, 2f).coerceAtMost(19))
        for (density in listOf(2.625f, 3f, 3.25f, 4f)) for (scale in listOf(.85f, 1f, 2f)) assertEquals(21, size(density, scale), "$density at $scale")
    }

    @Test fun `nobody can press what leads nowhere`() {
        assertTrue(FindCount.found(1, 2).steps)
        for (count in listOf(FindCount.Nothing, FindCount.found(1, 1), FindCount.busy(900))) assertFalse(count.steps, "$count")
    }
}
