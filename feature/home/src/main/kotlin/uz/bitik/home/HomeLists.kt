package uz.bitik.home

import androidx.compose.runtime.Immutable
import java.util.TimeZone
import uz.bitik.design.components.FileFamily
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.Family
import uz.bitik.rules.Favourite
import uz.bitik.rules.FileType
import uz.bitik.rules.Query
import uz.bitik.rules.ReadingPosition
import uz.bitik.rules.RecentFile
import uz.bitik.rules.clockTime
import uz.bitik.rules.favouriteLabel
import uz.bitik.rules.findFavourites
import uz.bitik.rules.metaLine
import uz.bitik.rules.recentGroups
import uz.bitik.rules.shownName

/** The files of the home page as they are shown: in the user's language, and already less what a search did not find. */
@Immutable
data class HomeLists(
    /** What was looked for when these were made, as it was typed. Lists may come later than the letters: what is no longer among them was not found, not removed. */
    val query: String,
    val favourites: List<HomeFile>,
    val days: List<HomeDay>,
    /** Something is looked for: favourites stand as rows, not as covers. */
    val searching: Boolean,
    /** Nothing was ever opened, nothing is a favourite: the welcome instead of lists, and nothing to search. */
    val firstRun: Boolean,
)

@Immutable
data class HomeDay(val title: String, val files: List<HomeFile>)

/** A file on the shelf or among the recent ones, with all its words. */
@Immutable
data class HomeFile(
    val shelf: Boolean,
    val uri: String,
    /** The favourite's, on the shelf. */
    val id: String?,
    /** Unlike all others in its list, and the same as long as it is the same file. */
    val key: String,
    /** In a row and over its actions: the name its owner gave it, or the file's. */
    val name: String,
    /** Under its cover: without the extension. */
    val label: String,
    val meta: String,
    val tag: String,
    val family: FileFamily,
    /** "12:48"; null on the shelf. */
    val time: String? = null,
    /** It is a favourite; so is every file on the shelf. */
    val starred: Boolean = shelf,
    /** A favourite that could not be opened. */
    val missing: Boolean = false,
    /** `fileKey` of :core:rules. */
    val pictureKey: String,
)

/**
 * What the home page shows of the library, by the rules of :core:rules.
 *
 * @param missing the addresses of favourites that could not be opened
 * @param positions where reading stopped, by the file's key
 * @param query as it was typed
 */
fun homeLists(
    files: List<RecentFile>, favourites: List<Favourite>, positions: Map<String, ReadingPosition>, missing: Set<String>,
    query: String, now: Long, zone: TimeZone, lang: Lang,
): HomeLists {
    val asked = Query(query)
    val keys = HashSet<String>()
    // Two of one key end a lazy list with an exception, and a list that was stored once may hold anything: an address "x #2" beside two "x" too.
    fun unique(key: String): String = generateSequence(1) { it + 1 }.map { if (it == 1) key else "$key #$it" }.first(keys::add)
    val shelf = findFavourites(favourites, asked).map {
        val type = FileType.of(it.name, it.mime)
        val gone = it.uri in missing
        HomeFile(
            shelf = true, it.uri, it.id, unique("shelf " + (it.id ?: it.uri)),
            name = shownName(it.title?.ifEmpty { null } ?: it.name), label = shownName(favouriteLabel(it.name, it.title)),
            meta = if (gone) Words.t(type.family.label, lang) + " · " + Words.t("Oçib bölmaydi", lang) else metaLine(type, it.size, positions[it.fileKey], lang),
            type.tag, type.family.look, missing = gone, pictureKey = it.fileKey,
        )
    }
    val days = recentGroups(files, favourites, asked, now, zone).map { group ->
        HomeDay(group.heading.text(lang), group.entries.map { entry ->
            val file = entry.file
            val type = FileType.of(file.name, file.mime)
            HomeFile(
                shelf = false, file.uri, null, unique("recent " + file.uri),
                name = shownName(entry.label), label = shownName(entry.label), meta = metaLine(type, file.size, positions[file.fileKey], lang),
                type.tag, type.family.look, clockTime(file.openedAt, zone), starred = entry.favourite != null, pictureKey = file.fileKey,
            )
        })
    }
    return HomeLists(query, shelf, days, searching = !asked.isEmpty, firstRun = favourites.isEmpty() && (if (asked.isEmpty) days else recentGroups(files, favourites, Query(""), now, zone)).isEmpty())
}

internal val Family.look: FileFamily get() = when (this) {
    Family.ARCHIVE -> FileFamily.Archive
    Family.WORD -> FileFamily.Word
    Family.SHEET -> FileFamily.Sheet
    Family.SLIDE -> FileFamily.Slide
    Family.PDF -> FileFamily.Pdf
    Family.TEXT -> FileFamily.Text
    Family.IMAGE -> FileFamily.Image
    Family.VIDEO -> FileFamily.Video
    Family.AUDIO -> FileFamily.Audio
    Family.OTHER -> FileFamily.Other
}
