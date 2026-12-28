package uz.bitik.design

import android.annotation.SuppressLint
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/** tests/fixtures/font-scale.json, read. */
internal object FontScale {
    private val json = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        .resolve("tests/fixtures/font-scale.json").readText()
    private fun numbers(list: String) = list.split(',').map { it.trim().toDouble() }
    val sizes = numbers(Regex(""""sp": \[([^]]*)]""").find(json)!!.groupValues[1])

    /** The font sizes of one Android version: scale to the dp of every size in [sizes]. */
    fun table(android: String): Map<Double, List<Double>> {
        val body = Regex(""""$android": \{([^}]*)}""").findAll(json).last().groupValues[1]          // the first "14" is the version of the tool
        return Regex(""""([\d.]+)": \[([^]]*)]""").findAll(body).associate { it.groupValues[1].toDouble() to numbers(it.groupValues[2]) }
    }
}

/**
 * tests/fixtures/font-scale.json is Android's own answer to "how large are N sp" (made by its FontScaleConverterFactory,
 * see tests/lib/font-scale-fixture.js), and the browser tests give it to the web pages. Here the same numbers are held
 * against Compose, which has a copy of that table: while both agree, a web screen and the Compose piece that replaces it have
 * the same text sizes, and an update of Compose that brings another table does not pass unnoticed.
 */
class FontScaleFixtureTest {
    private val sizes = FontScale.sizes
    private fun table(android: String) = FontScale.table(android)

    private fun compose(scale: Double, sp: Double) = with(Density(1f, scale.toFloat())) { sp.sp.toPx().toDouble() }
    private fun furthest(scale: Double, dp: List<Double>) = sizes.indices.maxOf { abs(compose(scale, sizes[it]) - dp[it]) }

    @Test fun `the fixture is whole`() {
        assertEquals(65, sizes.size)
        for (v in listOf("13", "14", "15")) {
            val t = table(v)
            assertTrue(t.keys.containsAll(listOf(.8, .85, 1.0, 1.1, 1.15, 1.3, 1.5, 1.75, 1.8, 2.0)), "Android $v: ${t.keys}")
            assertTrue(t.values.all { it.size == sizes.size }, "Android $v")
            assertEquals(sizes, t[1.0], "at 100 % a text of N sp is N dp")
        }
    }

    @Test fun `Compose has the sizes of Android 15 and 16`() {
        for ((scale, dp) in table("15")) assertTrue(furthest(scale, dp) <= .002, "at $scale Compose is ${furthest(scale, dp)} dp away")
    }

    @Test fun `up to Android 13 it is the plain factor, on 14 below 115 percent`() {
        for ((scale, dp) in table("13")) sizes.forEachIndexed { i, sp -> assertEquals(sp * scale, dp[i], .0011, "$sp sp at $scale") }
        for ((scale, dp) in table("14")) assertEquals(table(if (scale < 1.15) "13" else "15")[scale], dp, "at $scale")
    }

    /**
     * What the theme does on a phone: it asks for [TABLE_SIZES] ([phoneSizes]) and makes Compose convert like that. Here the phone is
     * the fixture, for each of the three behaviours, whatever version it calls itself; a text must then come out as the phone makes
     * it at EVERY size the web side asks for, half sizes included, although only nine were asked. One of the phones is a late build
     * of Android 14, which has the numbers of 15 under the version 34: by its version alone, 14 sp at 110 % came out as 15.4 dp
     * where the phone, and so the web side, has 15.6.
     */
    @SuppressLint("RestrictedApi")
    @Test fun `asked at nine sizes, a text has the phone's size at every size`() {
        val compose = FontScaleConverterFactory.sLookupTables
        for ((behaviour, versions) in listOf("13" to listOf(24, 33), "14" to listOf(34), "15" to listOf(34, 35, 36))) for (android in versions) for ((scale, dp) in table(behaviour)) try {
            val plain = dp == table("13")[scale]
            // 100 sp is not among the fixture's sizes: so many times larger on a phone that enlarges plainly, and 100 dp in every table of Android
            val phone = { s: Float -> assertEquals(scale.toFloat().coerceIn(SMALLEST, LARGEST), s); FloatArray(TABLE_SIZES.size) { i -> if (TABLE_SIZES[i] == 100f) (if (plain) 100f * s else 100f) else dp[sizes.indexOf(TABLE_SIZES[i].toDouble())].toFloat() } }
            phoneDensity(2.625f, scale.toFloat(), android, phone)
            with(object : Density { override val density = 2.625f; override val fontScale = scale.toFloat() }) {
                sizes.forEachIndexed { i, sp -> assertEquals(dp[i], sp.sp.toDp().value.toDouble(), .002, "$sp sp at $scale on a phone like Android $behaviour that calls itself $android") }
            }
        } finally { FontScaleConverterFactory.sLookupTables = compose }
        // the case of the review, by its numbers
        try {
            val late14 = table("15").getValue(1.1)
            phoneDensity(2.625f, 1.1f, 34) { FloatArray(TABLE_SIZES.size) { i -> if (TABLE_SIZES[i] == 100f) 100f else late14[sizes.indexOf(TABLE_SIZES[i].toDouble())].toFloat() } }
            with(object : Density { override val density = 2.625f; override val fontScale = 1.1f }) { assertEquals(listOf(15.6f, 19.2f, 30f), listOf(14.sp, 18.sp, 30.sp).map { it.toDp().value }) }
        } finally { FontScaleConverterFactory.sLookupTables = compose }
    }
}
