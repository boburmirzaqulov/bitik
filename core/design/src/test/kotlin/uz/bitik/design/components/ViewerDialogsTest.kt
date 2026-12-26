package uz.bitik.design.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Test
import uz.bitik.design.BitikType
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerDialogsTest {
    /** The page's `/^\d{1,6}$/` after `trim()`, and `1 <= v <= n`. */
    @Test fun `a page is a number from one to the last`() {
        for ((text, page) in listOf("1" to 1, "17" to 17, " 5 " to 5, "000007" to 7)) assertEquals(page, pageOf(text, 17), "«$text»")
        // of six digits at most, and only the digits that `\d` means: the keyboard of a phone in Arabic writes others
        for (text in listOf("", " ", "0", "18", "-1", "+3", "1.5", "1,5", "1 2", "2a", "0000007", "٣", "99999999999999999999")) assertNull(pageOf(text, 17), "«$text»")
        assertNull(pageOf("1", 0), "a document without pages")
    }

    /** `@container (max-width:16.99em)`, em being the 14.5 sp of the facts: 19.15 dp at 130 % and 27 dp at 200 % on Android 15. */
    @Test fun `with larger text a value stands under its name in a narrow dialog`() {
        fun under(scale: Float, room: Float) = with(Density(2.625f, scale)) { factsUnder(room * density) }
        for (scale in listOf(.85f, 1f)) assertFalse(under(scale, 100f), "at $scale never")
        assertTrue(under(1.3f, 325f)); assertFalse(under(1.3f, 325.6f))
        assertTrue(under(2f, 324f), "a dialog is 324 dp wide inside at most: at 200 % always")
    }

    /** `calc(12px + 15px * .67 - var(--sp15) * .67)`: at 85 % 15 sp are 12.75 dp. */
    @Test fun `a button does not get lower with smaller letters`() {
        fun padding(scale: Float) = with(Density(2.625f, scale)) { keptHigh(12.dp, BitikType.button).value }
        assertEquals(12f, padding(1f)); assertEquals(12f, padding(1.3f)); assertEquals(12f, padding(2f), "larger letters make the button higher by themselves")
        assertEquals(12f + 2.25f * .67f, padding(.85f), .001f)
    }
}
