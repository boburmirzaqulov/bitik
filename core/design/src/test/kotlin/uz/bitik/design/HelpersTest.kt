package uz.bitik.design

import android.annotation.SuppressLint
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.sp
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

    /**
     * What `TypedValue.applyDimension` gives in dp: read off `FontScaleConverterFactory` of Android 14 and 15, and the plain factor
     * before. Asked the way a text asks: through a density that knows no more than the two numbers.
     */
    @SuppressLint("RestrictedApi")
    @Test fun `an sp is as large as this version of Android makes it`() {
        val tables = FontScaleConverterFactory.sLookupTables
        for ((android, scale, dp) in listOf(
            Triple(24, 1.3f, listOf(13f, 18.2f, 39f)), Triple(33, 2f, listOf(20f, 28f, 60f)), Triple(33, 1.1f, listOf(11f, 15.4f, 33f)),
            Triple(34, 1.1f, listOf(11f, 15.4f, 33f)), Triple(34, 1.15f, listOf(11.5f, 16.4f, 30f)), Triple(34, 1.3f, listOf(13f, 18.8f, 30f)), Triple(34, 2f, listOf(20f, 26f, 38f)),
            Triple(35, 1.1f, listOf(11f, 15.6f, 30f)), Triple(36, 1.3f, listOf(13f, 18.8f, 30f)), Triple(36, 2f, listOf(20f, 26f, 38f)),
            Triple(28, .85f, listOf(8.5f, 11.9f, 25.5f)), Triple(36, .85f, listOf(8.5f, 11.9f, 25.5f)), Triple(28, 1f, listOf(10f, 14f, 30f)), Triple(36, 1f, listOf(10f, 14f, 30f)),
        )) try {
            phoneDensity(2.625f, scale, android)
            with(object : Density { override val density = 2.625f; override val fontScale = scale }) {
                listOf(10.sp, 14.sp, 30.sp).zip(dp).forEach { (sp, want) ->
                    assertEquals(want, sp.toDp().value, .01f, "$sp at $scale on $android")
                    assertEquals(sp.value, want.dp.toSp().value, .01f, "$want dp back at $scale on $android")
                }
            }
        } finally { FontScaleConverterFactory.sLookupTables = tables }          // a phone has one version
    }

    @Test fun `the interface goes along with the phone from 80 to 200 percent`() {
        for ((phone, used) in listOf(.5f to .8f, .8f to .8f, 1f to 1f, 1.99f to 1.99f, 2f to 2f, 3.2f to 2f))
            assertEquals(used, phoneDensity(2.625f, phone, android = 36).fontScale, "$phone")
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
