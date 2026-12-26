package uz.bitik.design.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals

class ViewerFootTest {
    /** `:root[data-text="smaller"] .seg button{min-height:31px}`, `.tabs button{min-height:33px}`. */
    @Test fun `what is tapped is held high below 100 percent only`() {
        fun high(words: Float, scale: Float, least: Int) = with(Density(2f, scale)) { footHigh(words, least.dp) }
        assertEquals(62f, high(56f, .85f, 31)); assertEquals(66f, high(60f, .85f, 33))
        assertEquals(70f, high(70f, .85f, 31), "a high font is not cut down")
        // from 100 % on it is its words and paddings, whatever font draws them: 30.4 dp stay 30.4
        assertEquals(60.8f, high(60.8f, 1f, 31)); assertEquals(60.8f, high(60.8f, 1.3f, 31))
    }

    /** `.vfoot{flex-wrap:wrap}` with the flexible room as a thing of its own; widths in dp, as Chromium's at 130 and 200 % with 360 dp. */
    @Test fun `with larger text the flexible room takes a gap even where the button does not fit`() {
        val room = 328f
        // JSON: `.seg`, `.seg`, `.sp`, the button
        assertEquals(listOf(0..2, 3..3), wrapped(listOf(134f, 130f, 0f, 112f), 6f, room))
        assertEquals(listOf(0..0, 1..3), wrapped(listOf(163.5f, 173.8f, 0f, 135.7f), 6f, room))
        // it would fit beside the switch without the second gap, and does not with it
        assertEquals(listOf(0..1, 2..2), wrapped(listOf(190f, 0f, 128f), 6f, room)); assertEquals(listOf(0..2), wrapped(listOf(190f, 0f, 126f), 6f, room))
    }
}
