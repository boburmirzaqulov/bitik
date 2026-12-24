package uz.bitik.design

import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.abs
import org.junit.Test
import kotlin.test.assertTrue

/** The night-reading filter against the numbers that Chromium paints for the same CSS (measured, see the table below). */
class NightReadingTest {
    private fun ColorMatrix.apply(rgb: Int): List<Int> {
        val c = listOf(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255)
        return (0..2).map { r -> Math.round((0..2).sumOf { (this[r, it] * c[it]).toDouble() } + this[r, 4]).toInt().coerceIn(0, 255) }
    }

    private fun check(name: String, m: ColorMatrix, table: Map<Int, Int>) {
        for ((from, to) in table) {
            val have = m.apply(from)
            val want = listOf(to shr 16 and 255, to shr 8 and 255, to and 255)
            assertTrue(have.zip(want).all { (a, b) -> abs(a - b) <= 1 }, "$name: #%06X became $have, Chromium gives $want".format(from))
        }
    }

    @Test fun `a page`() = check("page", BitikNightReading.page, PAGE)
    @Test fun `a picture`() = check("picture", BitikNightReading.picture, PICTURE)
}

/** `invert(.86) hue-rotate(180deg)`: painted by Chromium and read back from a screenshot. */
private val PAGE = mapOf(
    0xFFFFFF to 0x242424, 0x000000 to 0xDBDBDB, 0x808080 to 0x7F7F7F, 0x0F6E7A to 0x64A8B1, 0xB3261E to 0xFB9690,
    0x2F5DA8 to 0x7E9FD5, 0xFFD400 to 0x6A4B00,
)

/** `invert(1) hue-rotate(180deg)`, the same way. */
private val PICTURE = mapOf(
    0xFFFFFF to 0x000000, 0x000000 to 0xFFFFFF, 0x808080 to 0x7F7F7F, 0x0F6E7A to 0x59B8C4, 0xB3261E to 0xFF9E96,
    0x2F5DA8 to 0x7DABF6, 0xFFD400 to 0x623700,
)
