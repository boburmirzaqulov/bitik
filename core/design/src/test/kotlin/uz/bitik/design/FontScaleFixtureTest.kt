package uz.bitik.design

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * tests/fixtures/font-scale.json is Android's own answer to "how large are N sp" (made by its FontScaleConverterFactory,
 * see tests/lib/font-scale-fixture.js), and the browser tests give it to the web pages. Here the same numbers are held
 * against Compose, which has a copy of that table: while both agree, a web screen and the Compose piece that replaces it have
 * the same text sizes, and an update of Compose that brings another table does not pass unnoticed.
 */
class FontScaleFixtureTest {
    private val json = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        .resolve("tests/fixtures/font-scale.json").readText()
    private fun numbers(list: String) = list.split(',').map { it.trim().toDouble() }
    private val sizes = numbers(Regex(""""sp": \[([^]]*)]""").find(json)!!.groupValues[1])

    /** The font sizes of one Android version: scale to the dp of every size in [sizes]. */
    private fun table(android: String): Map<Double, List<Double>> {
        val body = Regex(""""$android": \{([^}]*)}""").findAll(json).last().groupValues[1]          // the first "14" is the version of the tool
        return Regex(""""([\d.]+)": \[([^]]*)]""").findAll(body).associate { it.groupValues[1].toDouble() to numbers(it.groupValues[2]) }
    }

    private fun compose(scale: Double, sp: Double) = with(Density(1f, scale.toFloat())) { sp.sp.toPx().toDouble() }
    private fun furthest(scale: Double, dp: List<Double>) = sizes.indices.maxOf { abs(compose(scale, sizes[it]) - dp[it]) }

    @Test fun `the fixture is whole`() {
        assertEquals(65, sizes.size)
        for (v in listOf("13", "14", "15")) {
            val t = table(v)
            assertTrue(t.keys.containsAll(listOf(.8, .85, 1.0, 1.1, 1.15, 1.3, 1.5, 1.8, 2.0)), "Android $v: ${t.keys}")
            assertTrue(t.values.all { it.size == sizes.size }, "Android $v")
            assertEquals(sizes, t[1.0], "at 100 % a text of N sp is N dp")
        }
    }

    @Test fun `Compose has the sizes of Android 15 and 16`() {
        for ((scale, dp) in table("15")) {
            // at 1.1 Android has a row of its own, Compose works it out from its neighbours: 15 sp are 16.5 there and 16.57 here
            val allowed = if (scale == 1.1) .08 else .002
            assertTrue(furthest(scale, dp) <= allowed, "at $scale Compose is ${furthest(scale, dp)} dp away")
        }
    }

    @Test fun `up to Android 13 it is the plain factor, on 14 below 115 percent`() {
        for ((scale, dp) in table("13")) sizes.forEachIndexed { i, sp -> assertEquals(sp * scale, dp[i], .0011, "$sp sp at $scale") }
        for ((scale, dp) in table("14")) assertEquals(table(if (scale < 1.15) "13" else "15")[scale], dp, "at $scale")
    }
}
