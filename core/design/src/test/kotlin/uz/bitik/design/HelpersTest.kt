package uz.bitik.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.junit.Test

class HelpersTest {
    /** Whole device pixels as Chromium gives them for `border: 1px / 3px solid` at these scale factors. */
    @Test fun `a border is rounded down like in a browser`() {
        for ((density, one, three) in listOf(Triple(.75f, 1, 2), Triple(1f, 1, 3), Triple(1.5f, 1, 4), Triple(2f, 2, 6), Triple(2.625f, 2, 7), Triple(3f, 3, 9), Triple(3.5f, 3, 10)))
            with(Density(density)) {
                for ((dp, px) in listOf(1.dp to one, 3.dp to three)) {
                    val w = cssBorder(dp)
                    assertEquals(px, ceil(w.toPx()).toInt(), "$dp drawn by Modifier.border at $density")
                    assertEquals(px, w.roundToPx(), "$dp as a height at $density")
                }
            }
    }

    /** An equal modifier leaves the drawn shadow alone when the element is recomposed. */
    @Test fun `the shadow modifier is equal to itself`() {
        assertEquals(Modifier.bitikShadow(BitikShadows.dialog, BitikShapes.dialog), Modifier.bitikShadow(BitikShadows.dialog, RoundedCornerShape(16.dp)))
        assertNotEquals(Modifier.bitikShadow(BitikShadows.dialog, BitikShapes.dialog), Modifier.bitikShadow(BitikShadows.toast, BitikShapes.dialog))
    }

    @Test fun `night reading makes its matrices once`() {
        assert(BitikNightReading.page.values === BitikNightReading.page.values)
    }
}
