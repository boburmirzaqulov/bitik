package uz.bitik.design

import android.annotation.SuppressLint
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test

class HelpersTest {
    /** Whole device pixels as Chromium gives them for `border: 1px / 3px solid` at these scale factors. */
    /** `browserAscent`: at 15 sp and 200 % letters are 75 px on a screen of 3 px per dp, and their ascent is 73.5. */
    @Test fun `letters whose ascent ends in half a pixel are known, and the ascent is the font's`() {
        for ((px, ascent) in listOf(25f to 25, 75f to 74, 125f to 123)) {
            assertTrue(ascentIsHalf(px), "$px px")
            assertEquals(-ascent, Math.round(-ASCENT * (px * HAIR_LARGER)), "as Android rounds it, above the baseline")
        }
        for (px in listOf(24f, 26f, 47.25f, 74.9f, 75.1f, 50f, 100f)) assertFalse(ascentIsHalf(px), "$px px")
        val fonts = File("src/main/res/font").listFiles { f -> f.name.startsWith("golos_text") }!!
        assertEquals(3, fonts.size)
        for (f in fonts) RandomAccessFile(f, "r").use { r ->
            r.seek(4); val tables = r.readUnsignedShort(); r.seek(12)
            val at = List(tables) { val tag = ByteArray(4).also(r::readFully).decodeToString(); r.readInt(); tag to r.readInt().also { r.readInt() } }.toMap()
            r.seek(at.getValue("head") + 18L); val em = r.readUnsignedShort()
            r.seek(at.getValue("hhea") + 4L); assertEquals(ASCENT, r.readShort() / em.toFloat(), .0001f, f.name)
        }
    }

    /**
     * Every size of letters this app has, on every phone: enlarged by each of Android's three tables, at 200 to 660 dpi. The exact numbers say
     * where the ascent is a half; nothing just under one may be taken for it, that would make a line a pixel higher than the web's.
     */
    @Test fun `no size of letters that only comes close to half a pixel is taken for one, on any phone`() {
        val used = BitikType::class.java.methods.filter { it.returnType == TextStyle::class.java && it.parameterCount == 0 }.map { (it.invoke(BitikType) as TextStyle).fontSize.value.toBigDecimal().stripTrailingZeros() }.toSet()
        assertEquals(19, used.size, "$used")
        var halves = 0; var close = 0
        for (android in listOf("13", "14", "15")) for ((scale, dp) in FontScale.table(android)) for ((i, sp) in FontScale.sizes.withIndex()) if (sp.toBigDecimal().stripTrailingZeros() in used) for (dpi in 200..660) {
            val ascent = dp[i].toBigDecimal() * dpi.toBigDecimal() * "0.006125".toBigDecimal()          // .98 / 160, and nothing rounded
            val behind = ascent.remainder(1.toBigDecimal()).toDouble() - .5
            val found = ascentIsHalf(dp[i].toFloat() * (dpi / 160f))
            val where = "$sp sp at $scale on Android $android, $dpi dpi: $ascent px"
            if (behind == 0.0) { halves++; assertTrue(found, where) } else if (behind < 0) assertFalse(found, where)
            if (behind < 0 && behind > -.001) close++
        }
        assertTrue(halves > 50 && close > 50, "$halves halves, $close close to one")
    }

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

    /** A text asks like this: through a density that knows no more than its two numbers. */
    private fun dp(scale: Float, vararg sp: Float) = with(object : Density { override val density = 2.625f; override val fontScale = scale }) { sp.map { it.sp.toDp().value } }

    /**
     * Without an answer of the phone (a preview, or a phone that fails to give one) the version decides: a plain factor up to 13,
     * Compose's own table from 15 on. For 14 it is the rule of that version's first builds; what a later build of 14 really does is
     * taken from the phone itself: `FontScaleFixtureTest`.
     */
    @SuppressLint("RestrictedApi")
    @Test fun `without an answer of the phone the version of Android decides`() {
        val tables = FontScaleConverterFactory.sLookupTables
        for ((android, scale, want) in listOf(
            Triple(24, 1.3f, listOf(13f, 18.2f, 39f)), Triple(33, 2f, listOf(20f, 28f, 60f)), Triple(33, 1.1f, listOf(11f, 15.4f, 33f)),
            Triple(34, 1.1f, listOf(11f, 15.4f, 33f)), Triple(34, 1.15f, listOf(11.5f, 16.4f, 30f)), Triple(34, 1.3f, listOf(13f, 18.8f, 30f)), Triple(34, 2f, listOf(20f, 26f, 38f)),
            Triple(35, 1.1f, listOf(11f, 15.6f, 30f)), Triple(36, 1.3f, listOf(13f, 18.8f, 30f)), Triple(36, 2f, listOf(20f, 26f, 38f)),
            Triple(28, .85f, listOf(8.5f, 11.9f, 25.5f)), Triple(36, .85f, listOf(8.5f, 11.9f, 25.5f)), Triple(28, 1f, listOf(10f, 14f, 30f)), Triple(36, 1f, listOf(10f, 14f, 30f)),
        )) for (ask in listOf<((Float) -> FloatArray?)?>(null, { null }, { FloatArray(9) }, { floatArrayOf(1f) }, { s -> FloatArray(9) { 400f - it } })) try {          // no phone, no answer, and three that no phone gives
            phoneDensity(2.625f, scale, android, ask)
            dp(scale, 10f, 14f, 30f).zip(want).forEach { (is_, want) -> assertEquals(want, is_, .01f, "at $scale on $android") }
            with(object : Density { override val density = 2.625f; override val fontScale = scale }) { for (d in want) assertEquals(d, d.dp.toSp().toDp().value, .01f, "$d dp there and back at $scale on $android") }
        } finally { FontScaleConverterFactory.sLookupTables = tables }          // a phone has one version
    }

    /** The answer counts, whatever the version: "Android 14" is three different phones, and makers change such things. */
    @SuppressLint("RestrictedApi")
    @Test fun `what the phone says goes before its version`() {
        val tables = FontScaleConverterFactory.sLookupTables
        val plain = { s: Float -> FloatArray(TABLE_SIZES.size) { TABLE_SIZES[it] * s } }
        try {
            // a phone that calls itself 36 and enlarges plainly, at a size for which Compose has a table of its own and at one for which it has none
            for (scale in listOf(1.3f, 1.37f, 2f)) {
                phoneDensity(2.625f, scale, 36, plain)
                // also between two of the nine sizes, below the first and above the last
                for (sp in listOf(8f, 15.5f, 30f, 4f, 200f)) assertEquals(sp * scale, dp(scale, sp).single(), .001f, "$sp sp, plain at $scale")
            }
        } finally { FontScaleConverterFactory.sLookupTables = tables }
        // and one that says exactly what Compose says: nothing of ours is put into Compose's list
        try {
            val compose = FontScaleConverterFactory.forScale(1.3f)!!
            val before = FontScaleConverterFactory.sLookupTables
            phoneDensity(2.625f, 1.3f, 24) { FloatArray(TABLE_SIZES.size) { compose.convertSpToDp(TABLE_SIZES[it]) } }
            assertSame(before, FontScaleConverterFactory.sLookupTables, "the list was written although the phone agrees with Compose")
            assertEquals(listOf(13f, 18.8f, 30f), dp(1.3f, 10f, 14f, 30f))
        } finally { FontScaleConverterFactory.sLookupTables = tables }
    }

    /**
     * Compose writes its list too, under a lock nobody else has: a write of ours can be lost to one of Compose's at the same moment.
     * [PhoneText.hold] is called at every composition of the theme and puts the table back.
     */
    @SuppressLint("RestrictedApi")
    @Test fun `a table that was lost is put back`() {
        val tables = FontScaleConverterFactory.sLookupTables
        try {
            val text = PhoneText(2.625f, 1.3f, android = 33)
            text.hold()
            assertEquals(18.2f, dp(1.3f, 14f).single(), .001f)
            FontScaleConverterFactory.sLookupTables = tables          // Compose's write, made from the list as it was before ours
            assertEquals(18.8f, dp(1.3f, 14f).single(), .001f)
            text.hold()
            assertEquals(18.2f, dp(1.3f, 14f).single(), .001f)
            val held = FontScaleConverterFactory.sLookupTables
            text.hold()
            assertSame(held, FontScaleConverterFactory.sLookupTables, "a table that is there is not written again")
        } finally { FontScaleConverterFactory.sLookupTables = tables }
    }

    @Test fun `the interface goes along with the phone from 80 to 200 percent`() {
        for ((phone, used) in listOf(.5f to .8f, .8f to .8f, 1f to 1f, 1.99f to 1.99f, 2f to 2f, 3.2f to 2f))
            assertEquals(used, phoneDensity(2.625f, phone, android = 36).fontScale, "$phone")
        // and the phone is asked for the size in use, not for the one it is set to
        val asked = ArrayList<Float>()
        for (phone in listOf(.5f, 1f, 1.3f, 3.2f)) phoneDensity(2.625f, phone, android = 36) { asked += it; null }
        assertEquals(listOf(1.3f, 2f), asked, "below 1.03 there is nothing to ask: no table is used there")
    }

    /** `.pdfpage .pn{font:500 10px}`: a plain px on the web, at every font size of the phone, on an old Android and a new one. */
    @SuppressLint("RestrictedApi")
    @Test fun `what is drawn on a document's page does not follow the font size`() {
        val tables = FontScaleConverterFactory.sLookupTables
        for (android in listOf(33, 36)) for (scale in listOf(.8f, .85f, 1f, 1.15f, 1.3f, 2f)) try {
            with(phoneDensity(2.625f, scale, android)) {
                assertEquals(26.25f, atNormalSize(BitikType.pdfPageNumber).fontSize.toPx(), .01f, "at $scale on $android")
                assertEquals(15.5f * 2.625f, atNormalSize(BitikType.viewerTitle).fontSize.toPx(), .01f, "a size between two of the table, at $scale on $android")
                if (scale != 1f) assertNotEquals(26.25f, BitikType.pdfPageNumber.fontSize.toPx(), "the style as it is does follow, at $scale")
                else assertSame(BitikType.pdfPageNumber, atNormalSize(BitikType.pdfPageNumber), "at the normal size it is the style itself")
            }
        } finally { FontScaleConverterFactory.sLookupTables = tables }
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
