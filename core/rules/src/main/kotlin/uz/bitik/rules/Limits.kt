package uz.bitik.rules

/** How much is kept: the recent list, POS_MAX in web/index.html, MAX_N in web/thumbs.js. Favourites have no limit. */
const val RECENT_MAX = 40
const val POSITIONS_MAX = 150
const val PICTURES_MAX = 80

/** The recent list after [opened] was opened: it comes first and is there once. addRecent() of web/index.html. */
fun <T> openedFirst(list: List<T>, opened: T, uriOf: (T) -> String?): List<T> {
    val uri = uriOf(opened)
    if (uri.isNullOrEmpty() || isTemporaryFile(uri)) return list
    return (listOf(opened) + list.filter { uriOf(it) != uri }).take(RECENT_MAX)
}

/** The keys that have to go so that [max] are left: those saved longest ago; of the same age the first in the map. */
fun <V> oldestBeyond(max: Int, records: Map<String, V>, savedAt: (V) -> Long?): List<String> =
    if (records.size <= max) emptyList()
    else records.entries.sortedBy { savedAt(it.value) ?: Long.MIN_VALUE }.take(records.size - max).map { it.key }
