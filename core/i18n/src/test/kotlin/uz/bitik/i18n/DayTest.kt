package uz.bitik.i18n

import java.util.Locale
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DayTest {
    private val newYear = 1767207600000L          // 2025-12-31T19:00Z, midnight in Tashkent

    @Test fun `the day depends on the time zone`() {
        assertEquals(Day(2026, 1, 1), Day.of(newYear, TimeZone.getTimeZone("Asia/Tashkent")))
        assertEquals(Day(2025, 12, 31), Day.of(newYear - 1, TimeZone.getTimeZone("Asia/Tashkent")))
        assertEquals(Day(2025, 12, 31), Day.of(newYear, TimeZone.getTimeZone("UTC")))
    }

    @Test fun `a phone set to Thai still counts years like the web side`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("th-TH"))
            assertEquals(Day(2026, 1, 1), Day.of(newYear, TimeZone.getTimeZone("Asia/Tashkent")))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun `a month counted from 0 is noticed`() {
        assertFailsWith<IllegalArgumentException> { Day(2026, 0, 1) }
    }
}
