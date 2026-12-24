package uz.bitik.i18n

import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

private val MONTHS = mapOf(
    Lang.UZ to listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr"),
    Lang.UZC to listOf("январ", "феврал", "март", "апрел", "май", "июн", "июл", "август", "сентябр", "октябр", "ноябр", "декабр"),
    Lang.KAA to listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentyabr", "oktyabr", "noyabr", "dekabr"),
    Lang.RU to listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"),
    Lang.EN to listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"),
)

/**
 * A calendar day and the ways the interface writes it ([month] is 1 to 12). Dates are counted as JavaScript counts
 * them: today's leap year rule for all of time, and the years 1, 0, -1 where history says 1 AD, 1 BC, 2 BC.
 * A day that does not exist is refused (JavaScript would turn 30 February into 2 March: here it can only be a mistake).
 * Not java.time.LocalDate: that class is missing on Android 7, which the app still supports.
 */
data class Day(val year: Int, val month: Int, val day: Int) {
    init {
        require(month in 1..12 && day in 1..daysIn(year, month)) { "not a day: $year-$month-$day" }
    }

    /** "2026-yil 12-dekabr", "December 12, 2026": older days in the recent list, the editor's "today's date". */
    fun long(lang: Lang): String {
        val m = monthName(lang)
        return when (lang) {
            Lang.UZ -> "$year-yil $day-$m"
            Lang.UZC -> "$year йил $day $m"
            Lang.KAA -> "$year-jıl $day-$m"
            Lang.RU -> "$day $m $year г."
            Lang.EN -> "$m $day, $year"
        }
    }

    /** "12-dekabr", "12 декабря", "December 12": day headings of this year in the recent list. */
    fun dayMonth(lang: Lang): String {
        val m = monthName(lang)
        return when (lang) {
            Lang.UZ, Lang.KAA -> "$day-$m"
            Lang.UZC, Lang.RU -> "$day $m"
            Lang.EN -> "$m $day"
        }
    }

    /** "12-dek", "12 дек", "Dec 12", with the year after it if asked: files inside an archive. */
    fun short(lang: Lang, withYear: Boolean = false): String {
        val m = monthName(lang).take(3)
        val s = when (lang) {
            Lang.UZ, Lang.UZC, Lang.KAA -> "$day-$m"
            Lang.RU -> "$day $m"
            Lang.EN -> "$m $day"
        }
        return if (withYear) "$s $year" else s
    }

    private fun monthName(lang: Lang) = MONTHS.getValue(lang)[month - 1]

    companion object {
        private fun daysIn(year: Int, month: Int) = when (month) {
            2 -> if (year % 4 == 0 && year % 100 != 0 || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        /** The day it was at [millis] (since 1970) in [zone]. */
        fun of(millis: Long, zone: TimeZone = TimeZone.getDefault()): Day {
            // Calendar.getInstance() would count years the Buddhist way on a phone set to Thai
            val c = GregorianCalendar(zone, Locale.ROOT).apply {
                gregorianChange = Date(Long.MIN_VALUE)          // or days before 15 October 1582 would be Julian ones
                timeInMillis = millis
            }
            val year = c.get(Calendar.YEAR).let { if (c.get(Calendar.ERA) == GregorianCalendar.BC) 1 - it else it }
            return Day(year, c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }
    }
}
