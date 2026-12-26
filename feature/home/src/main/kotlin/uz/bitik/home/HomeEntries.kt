package uz.bitik.home

import uz.bitik.rules.SHELF_FOLD

/** One item of the page's list. */
internal sealed interface HomeEntry {
    val key: String

    data class ShelfTitle(val count: Int, val open: Boolean, val foldable: Boolean) : HomeEntry { override val key get() = "shelf" }
    data class Strip(val files: List<HomeFile>) : HomeEntry { override val key get() = "strip" }
    /** A row of "Hammasi". */
    data class Covers(val row: Int, val files: List<HomeFile>, val last: Boolean) : HomeEntry { override val key get() = "covers $row" }
    /** [index] of [count] in its card; [first]: the first favourite that a search found, which has 2 dp above it. [day]: of a recent file. */
    data class Row(val file: HomeFile, val index: Int, val count: Int, val day: String? = null) : HomeEntry { override val key get() = file.key }
    data class DayTitle(val title: String, override val key: String, val first: Boolean) : HomeEntry
    data object Nothing : HomeEntry { override val key get() = "nothing" }
}

/** The list in its order: the favourites, as a strip, in rows of [columns] covers or, found by a search, one under the other; then the recent files under their days. */
internal fun homeEntries(favourites: List<HomeFile>, days: List<HomeDay>, searching: Boolean, open: Boolean, columns: Int): List<HomeEntry> = buildList {
    if (favourites.isNotEmpty()) {
        val foldable = !searching && favourites.size > SHELF_FOLD
        add(HomeEntry.ShelfTitle(favourites.size, open && foldable, foldable))
        if (searching) favourites.forEachIndexed { i, it -> add(HomeEntry.Row(it, i, favourites.size)) }
        else if (open && foldable) favourites.chunked(columns).let { rows -> rows.forEachIndexed { i, it -> add(HomeEntry.Covers(i, it, i == rows.lastIndex)) } }
        else add(HomeEntry.Strip(favourites))
    }
    val titles = HashMap<String, Int>()
    for (day in days) {
        // a caption may come twice: the last file of a day that goes out stands between two others
        val n = titles.merge(day.title, 1, Int::plus)!!
        add(HomeEntry.DayTitle(day.title, "day ${day.title} $n", first = isEmpty()))
        day.files.forEachIndexed { i, it -> add(HomeEntry.Row(it, i, day.files.size, day.title)) }
    }
    if (searching && isEmpty()) add(HomeEntry.Nothing)
}
