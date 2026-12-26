package uz.bitik.rules

import uz.bitik.i18n.Day
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

private val WEEKDAYS = listOf("Yakşanba", "Duşanba", "Seşanba", "Çorşanba", "Payşanba", "Juma", "Şanba")
private const val DAY_MS = 86_400_000.0
private const val LAST_TIME = 8_640_000_000_000_000          // JavaScript has no Date beyond it

/** A time a Date of the page can hold; anything else is as good as unknown. */
internal fun knownTime(ms: Long?): Long? = ms?.takeIf { it in -LAST_TIME..LAST_TIME }

/** Under which heading a recent file stands: dayLabel() of web/index.html. Equal headings are one group. */
sealed interface DayHeading {
    /** Also for a time ahead of the clock (it was set back since) and for a time that is not known. */
    data object Today : DayHeading
    data object Yesterday : DayHeading
    /** Within a week; 0 is Sunday. */
    data class Weekday(val index: Int) : DayHeading
    data class Date(val day: Day, val withYear: Boolean) : DayHeading

    fun text(lang: Lang): String = when (this) {
        Today -> Words.t("Bugun", lang)
        Yesterday -> Words.t("Keça", lang)
        is Weekday -> Words.t(WEEKDAYS[index], lang)
        is Date -> if (withYear) day.long(lang) else day.dayMonth(lang)
    }

    companion object {
        fun of(time: Long?, now: Long, zone: TimeZone): DayHeading {
            val t = knownTime(time) ?: return Today
            val day = Day.of(t, zone)
            // from midnight to midnight; a day on which the clocks change is an hour longer or shorter, hence the rounding
            val days = Math.round((midnight(now, zone) - midnight(t, zone)) / DAY_MS)
            return when {
                days <= 0 -> Today
                days == 1L -> Yesterday
                days < 7 -> Weekday(calendar(t, zone).get(Calendar.DAY_OF_WEEK) - 1)
                else -> Date(day, withYear = day.year != Day.of(now, zone).year)
            }
        }

        private fun midnight(t: Long, zone: TimeZone): Long = calendar(t, zone).run {
            val year = get(Calendar.YEAR); val era = get(Calendar.ERA); val month = get(Calendar.MONTH); val date = get(Calendar.DAY_OF_MONTH)
            clear(); set(Calendar.ERA, era); set(year, month, date)
            timeInMillis
        }
    }
}

/** "09:05"; "" for a time that is not known (the page writes NaN:NaN). */
fun clockTime(time: Long?, zone: TimeZone): String {
    val c = calendar(knownTime(time) ?: return "", zone)
    fun two(field: Int) = c.get(field).toString().padStart(2, '0')
    return two(Calendar.HOUR_OF_DAY) + ":" + two(Calendar.MINUTE)
}

/** Not Calendar.getInstance() (Buddhist years on a Thai phone), not java.time (missing on Android 7): see Day. */
private fun calendar(t: Long, zone: TimeZone) = GregorianCalendar(zone, Locale.ROOT).apply {
    gregorianChange = java.util.Date(Long.MIN_VALUE)
    timeInMillis = t
}
