package uz.bitik.muharrir

import java.io.File

/**
 * The private copies of favourites (FavProvider: files/fav/<id>/<name>) that no list names any more. Such a copy is
 * what an undo window that was cut short leaves behind, or a copy whose making was; but it may as well be the only copy
 * of a document whose list was lost. That cannot always be told, so nothing is deleted here at once: a copy older than a week is
 * set aside for a month, and comes back when a list names it again.
 */
internal object FavCopies {
    private const val DAY = 24 * 3600 * 1000L
    private const val WEEK = 7 * DAY
    private const val MONTH = 30 * DAY

    /** How many copies were set aside, brought back and deleted: numbers for the journal. */
    data class Pruned(val aside: Int, val back: Int, val gone: Int)

    /** The folder of a private copy whose address has these parts; null if that is no such address. The id is one name: the store is asked about exactly the folder that would be deleted. */
    fun folder(root: File, parts: List<String>): File? {
        if (parts.size != 2 || parts[0].any { it == '/' || it == File.separatorChar } || parts[0] in setOf("", ".", "..")) return null
        return File(root, parts[0]).takeIf { it.canonicalFile == File(root.canonicalFile, parts[0]) }
    }

    /** [named]: a text in which every folder that is still needed stands as /folder/ (LibraryStore.namedCopies). */
    fun prune(root: File, aside: File, named: String, now: Long): Pruned {
        var set = 0
        var back = 0
        var gone = 0
        fun isNamed(id: String) = named.contains("/$id/")
        for (d in aside.listFiles().orEmpty()) {
            val home = File(root, d.name)
            if (isNamed(d.name) && !home.exists()) { root.mkdirs(); if (d.renameTo(home)) back++ }
            else if (d.lastModified() in 1 until now - MONTH && d.deleteRecursively()) gone++
        }
        for (d in root.listFiles().orEmpty()) {
            if (isNamed(d.name) || d.lastModified() > now - WEEK) continue          // a new one: its favourite may just be being saved, by this screen or another
            aside.mkdirs()
            // the month begins now; without that date it would be over at once
            if (aside.isDirectory && d.setLastModified(now) && d.renameTo(File(aside, d.name))) set++
        }
        return Pruned(set, back, gone)
    }
}
