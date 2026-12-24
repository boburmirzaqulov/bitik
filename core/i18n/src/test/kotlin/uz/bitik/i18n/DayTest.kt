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

    @Test fun `a day that does not exist is refused`() {
        for ((y, m, d) in listOf(Triple(2026, 0, 1), Triple(2026, 13, 1), Triple(2026, 1, 0), Triple(2026, 1, 32), Triple(2026, 4, 31),
            Triple(2026, 2, 29), Triple(1900, 2, 29), Triple(2024, 2, 30))) {
            assertFailsWith<IllegalArgumentException>("$y-$m-$d") { Day(y, m, d) }
        }
        for ((y, m, d) in listOf(Triple(2024, 2, 29), Triple(2000, 2, 29), Triple(0, 2, 29), Triple(-4, 2, 29), Triple(2026, 12, 31))) Day(y, m, d)
    }

    @Test fun `every day from before the year 0 to 2100 is one the constructor takes`() {
        var before: Day? = null
        for (t in -62325000000000L..4102444800000L step 86400000L) {
            val day = Day.of(t, TimeZone.getTimeZone("UTC"))
            if (before != null) assertEquals(true, day.day == before.day + 1 || day.day == 1, "$before is followed by $day")
            before = day
        }
    }
}
