package uz.bitik.rules

/** A file the user opened, newest first. [openedAt] in ms since 1970; it and [size] are null if unknown. */
data class RecentFile(val uri: String, val name: String, val ext: String, val mime: String, val size: Long?, val openedAt: Long?, val fileKey: String)

/** A favourite, in the order of the shelf. [title] is the name its owner gave it, if any; [copied]: the app keeps its own copy. */
data class Favourite(
    val id: String?, val uri: String, val src: String?, val name: String, val title: String?, val ext: String, val mime: String,
    val size: Long?, val addedAt: Long, val copied: Boolean, val fileKey: String,
)

/** Where reading stopped: a [page] (0 is the first) of [pageCount] in a PDF, otherwise [y], 0..1 of the whole height. */
data class ReadingPosition(val y: Double, val page: Int?, val pageOffset: Double, val pageCount: Int?, val savedAt: Long)

/** A small picture: the file [id] in getNoBackupFilesDir()/thumbs. */
data class Thumbnail(val id: String, val isPhoto: Boolean, val width: Int, val height: Int)

/**
 * "name|size", by which a file is known again (the same file sent twice by a messenger has another address): posKey() and
 * thumbKey() of web/index.html. [inArchive] is the path of the archive the file was opened from; a .tgz was opened as the
 * .tar in it up to 3.12.2, and the places in its files are kept under that name.
 */
fun fileKey(name: String, size: Long?, inArchive: String? = null): String {
    val folder = if (inArchive.isNullOrEmpty()) "" else (if (inArchive.endsWith(".tgz", ignoreCase = true)) inArchive.dropLast(4) + ".tar" else inArchive) + "/"
    return "$folder$name|${size ?: 0}"
}

/** TEMP_SOURCE of web/index.html: files the app loses access to (a messenger's temporary cache), and its own copies of favourites. */
private val TEMPORARY = Regex("^content://([^/]*(telegram|challegram|nekogram|nekox|plus\\.messenger)|uz\\.bitik\\.muharrir\\.fav)", RegexOption.IGNORE_CASE)

/** Such a file is shown but never enters the recent list. */
fun isTemporaryFile(uri: String): Boolean = TEMPORARY.containsMatchIn(uri)

/** The favourite that is this file: the first one with its address, or made from it. favOf() of web/index.html. */
fun favouriteOf(uri: String, favourites: List<Favourite>): Favourite? = favourites.firstOrNull { it.uri == uri || (uri.isNotEmpty() && it.src == uri) }

private const val OWN_COPIES = "content://uz.bitik.muharrir.fav/"
private val COPY_FOLDER = Regex("[A-Za-z0-9_-]{1,64}")          // not \w: on Android that is a letter of any script

/** The folder of the app's own copy of a favourite, from its address; null for any other address. folderOf() of web/index.html. */
fun ownCopyFolder(uri: String): String? = if (!uri.startsWith(OWN_COPIES)) null else uri.removePrefix(OWN_COPIES).split('/').let { p -> p[0].takeIf { p.size == 2 && COPY_FOLDER.matches(it) } }

/** An address in that folder, by which the copy can be deleted when its name is not known any more. */
fun ownCopyAddress(folder: String): String = "$OWN_COPIES$folder/x"
