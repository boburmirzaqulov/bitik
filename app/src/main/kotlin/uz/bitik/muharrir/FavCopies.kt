package uz.bitik.muharrir

import java.io.File

/**
 * The private copies of favourites (FavProvider: files/fav/<id>/<name>) that the page's list no longer names. Such a copy is
 * what an undo window that was cut short leaves behind, or a copy whose making was; but it may as well be the only copy
 * of a document whose list was lost. The page cannot always tell, so its word deletes nothing: a copy older than a week is
 * set aside for a month, comes back when a list names it again, and is not touched while the last good list names it (MirrorStore.kept).
 */
internal object FavCopies {
    private const val DAY = 24 * 3600 * 1000L
    private const val WEEK = 7 * DAY
    private const val MONTH = 30 * DAY
    private const val OWN = "content://" + FavProvider.AUTH + "/"

    /** How many copies were set aside, brought back and deleted: numbers for the journal. */
    data class Pruned(val aside: Int, val back: Int, val gone: Int)

    /** The folders that a list of addresses names; null if any of them is no whole address: such a list may prune nothing. */
    fun ids(uris: List<Any?>): Set<String>? {
        val out = HashSet<String>()
        for (uri in uris) {
            if (uri !is String || uri.isEmpty()) return null
            if (!uri.startsWith(OWN)) continue          // a reference to a file elsewhere
            val parts = uri.removePrefix(OWN).split('/')
            if (parts.size != 2 || parts.any { it.isEmpty() }) return null
            out += parts[0]
        }
        return out
    }

    /** [keep]: the folders the page's list names; [known]: the text of the last good list, "" if the present one is good. */
    fun prune(root: File, aside: File, keep: Set<String>, known: String, now: Long): Pruned {
        var set = 0
        var back = 0
        var gone = 0
        fun named(id: String) = id in keep || known.contains("/$id/")
        for (d in aside.listFiles().orEmpty()) {
            val home = File(root, d.name)
            if (named(d.name) && !home.exists()) { root.mkdirs(); if (d.renameTo(home)) back++ }
            else if (d.lastModified() in 1 until now - MONTH && d.deleteRecursively()) gone++
        }
        for (d in root.listFiles().orEmpty()) {
            if (named(d.name) || d.lastModified() > now - WEEK) continue          // a new one: its favourite may just be being saved, by this screen or another
            aside.mkdirs()
            // the month begins now; without that date it would be over at once
            if (aside.isDirectory && d.setLastModified(now) && d.renameTo(File(aside, d.name))) set++
        }
        return Pruned(set, back, gone)
    }
}
