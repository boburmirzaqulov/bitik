package uz.bitik.rules

/** How long the cover of a favourite that was just taken off the shelf stays, so that "Qaytariş" brings it back with it (ms). */
const val PICTURE_GRACE = 6000L

/**
 * The files that may have a small picture on the home screen, by file key: favourites, and photos of the recent list. No
 * others, ever: a document that was only opened leaves no picture behind. allowed() of web/thumbs.js. The page never gets a
 * messenger's passing file into the recent list; it is refused here once more.
 */
fun allowedPictures(favourites: List<Favourite>, recent: List<RecentFile>): Set<String> {
    val keys = HashSet<String>()
    for (f in favourites) if (f.name.isNotEmpty()) keys += f.fileKey
    for (r in recent) if (r.name.isNotEmpty() && !isTemporaryFile(r.uri) && FileType.of(r.name, r.mime).kind == Kind.IMAGE) keys += r.fileKey
    keys.remove("")          // a file whose key is unknown
    return keys
}

/**
 * Which pictures have to go. It remembers the favourites of the last call: one that left since then has [PICTURE_GRACE] to
 * come back. [now] must be a clock that is never set (SystemClock.elapsedRealtime), or a picture could stay for days.
 */
class PictureKeeper {
    private var starred: Set<String> = emptySet()
    private val until = HashMap<String, Long>()

    fun toDrop(kept: Collection<String>, favourites: List<Favourite>, recent: List<RecentFile>, now: Long): List<String> {
        val stars = favourites.mapTo(HashSet()) { it.fileKey }
        for (key in starred) if (key !in stars) until[key] = now + PICTURE_GRACE
        starred = stars
        until.values.removeAll { it <= now }
        val allowed = allowedPictures(favourites, recent)
        return kept.filter { it !in allowed && it !in until }
    }

    /** When to ask again because a grace ends; null if none is running. */
    fun nextCheck(): Long? = until.values.minOrNull()
}
