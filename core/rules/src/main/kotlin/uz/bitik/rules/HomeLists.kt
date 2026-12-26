package uz.bitik.rules

import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TimeZone

/** More favourites than this: the shelf is folded, "Hammasi · N" opens all of them. FAV_FOLD in web/index.html. */
const val SHELF_FOLD = 4

/** A recent file as the list shows it: [favourite] gives it its star and, if it has one, its name. */
data class RecentEntry(val file: RecentFile, val favourite: Favourite?) {
    val label: String get() = favourite?.title?.ifEmpty { null } ?: file.name
}

data class RecentGroup(val heading: DayHeading, val entries: List<RecentEntry>)

/**
 * The recent files under their days: renderRecent() of web/index.html. The stored order is kept, inside a day and between
 * days: a heading stands where its first file stands. A file opened before the clock was set back is "today" with the
 * others, wherever in the list it is.
 */
fun recentGroups(files: List<RecentFile>, favourites: List<Favourite>, query: Query, now: Long, zone: TimeZone): List<RecentGroup> =
    findRecentFiles(files.filterNot { isTemporaryFile(it.uri) }, favourites, query)
        .groupBy { DayHeading.of(it.openedAt, now, zone) }
        .map { (heading, group) -> RecentGroup(heading, group.map { RecentEntry(it, favouriteOf(it.uri, favourites)) }) }

/** The line under a file's name: what it is, and where reading stopped or else how big it is. recentMeta() of web/index.html. */
fun metaLine(type: FileType, size: Long?, position: ReadingPosition?, lang: Lang): String =
    listOf(Words.t(type.family.label, lang), position?.let { stoppedAt(type.family, it, lang) } ?: sizeText(size)).filter { it.isNotEmpty() }.joinToString(" · ")

private fun stoppedAt(family: Family, at: ReadingPosition, lang: Lang): String? {
    val page = at.page
    return when {
        page != null && (page > 0 || at.pageOffset > 0.02) -> (page + 1L).let { p ->
            if ((at.pageCount ?: 0) > 1) Words.t("{p} / {n}-betda qolgansiz", lang, mapOf("p" to p, "n" to at.pageCount))
            else Words.t("{n}-betda qolgansiz", lang, mapOf("n" to p))
        }
        (family == Family.WORD || family == Family.TEXT || family == Family.SLIDE) && at.y >= 0.02 ->
            Words.t("{n}% öqilgan", lang, mapOf("n" to Math.round(at.y * 100).coerceIn(1, 99)))
        else -> null
    }
}

private val UNITS = listOf("B", "KB", "MB", "GB")

/** "81 KB", "2,4 MB"; "" when it is not known. fmtSize() of web/index.html. */
fun sizeText(size: Long?): String {
    if (size == null || size < 0) return ""
    var n = size.toDouble()
    var unit = 0
    while (n >= 1024 && unit < UNITS.lastIndex) { n /= 1024; unit++ }
    // toFixed() of JavaScript rounds the exact value of the number, half up
    val text = if (unit == 0) size.toString() else BigDecimal(n).setScale(if (n < 10) 1 else 0, RoundingMode.HALF_UP).toPlainString()
    return text.replace('.', ',') + " " + UNITS[unit]
}
