package uz.bitik.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** A file the user opened, newest first. [openedAt] in ms since 1970, 0 if unknown; [size] null if unknown. */
data class RecentFile(val uri: String, val name: String, val ext: String, val mime: String, val size: Long?, val openedAt: Long, val fileKey: String)

/** A favourite, in the order of the shelf. [title] is the name its owner gave it, if any; [copied]: the app keeps its own copy. */
data class Favourite(
    val id: String?, val uri: String, val src: String?, val name: String, val title: String?, val ext: String, val mime: String,
    val size: Long?, val addedAt: Long, val copied: Boolean, val fileKey: String,
)

/** Where reading stopped: a [page] (0 is the first) of [pageCount] in a PDF, otherwise [y], 0..1 of the whole height. */
data class ReadingPosition(val y: Double, val page: Int?, val pageOffset: Double, val pageCount: Int?, val savedAt: Long)

/** A small picture: the file [id] in getNoBackupFilesDir()/thumbs. */
data class Thumbnail(val id: String, val isPhoto: Boolean, val width: Int, val height: Int)

/** A setting that only the page interprets so far; null when the user never touched it. */
enum class WebSetting(val key: String) {
    LANGUAGE("bitik.lang"),               // uz | uzc | kaa | ru | en; none: the phone's language
    THEME("bitik.theme"),                 // system | light | dark; none: system
    NIGHT_READING("bitik.night"),         // "1" | "0"; none: off
    KEEP_AWAKE("bitik.awake"),            // "1" | "0"; none: off
    FILE_PICTURES("bitik.thumbs"),        // "0": off; none: on
    WORD_VIEW("bitik.read"),              // read | page; none: by the width of the screen
    READING_TEXT_SIZE("bitik.readsize"),  // 85 | 100 | 115 | 130 | 150 (%); none: 100
    FULL_SCREEN_HINT_SHOWN("bitik.fullHint"),   // "1"
}

/**
 * The user's files as the native home screen will ask for them (phase 2). Read-only for now: the page owns the data, and
 * what it writes arrives here through WebMirror a moment later. A flow emits again only when its own answer has changed.
 */
class LibraryRepository internal constructor(private val database: () -> BitikDatabase) {
    private val dao by lazy { database().library() }

    fun recentFiles(): Flow<List<RecentFile>> = dao.recent().map(::shown).distinctUntilChanged()

    fun favourites(): Flow<List<Favourite>> = dao.favourites().map { rows -> rows.mapNotNull { it.toModel() } }.distinctUntilChanged()

    /** By [RecentFile.fileKey] / [Favourite.fileKey]. */
    fun readingPositions(): Flow<Map<String, ReadingPosition>> =
        dao.positions().map { rows -> rows.associate { it.fileKey to it.toModel() } }.distinctUntilChanged()

    /** By file key. Whether the picture's file is still there is for the caller to see. */
    fun thumbnails(): Flow<Map<String, Thumbnail>> =
        dao.thumbnails().map { rows -> rows.mapNotNull { r -> r.toModel()?.let { r.fileKey to it } }.toMap() }.distinctUntilChanged()

    /** Files whose name, or whose favourite's title, contains `query`, as the web home screen finds them; all for a blank one. */
    suspend fun findRecentFiles(query: String): List<RecentFile> = shown(dao.findRecent(foldQuery(query)))

    /** The page drops files from a messenger's cache every time it reads the list, not only when it writes it: so does this. */
    private fun shown(rows: List<RecentRow>) = rows.mapNotNull { it.toModel() }.filterNot { isTemporaryFile(it.uri) }

    suspend fun findFavourites(query: String): List<Favourite> = dao.findFavourites(foldQuery(query)).mapNotNull { it.toModel() }

    fun setting(setting: WebSetting): Flow<String?> = dao.setting(setting.key).distinctUntilChanged()

    companion object {
        fun get(context: Context): LibraryRepository { val app = context.applicationContext; return LibraryRepository { Databases.get(app) } }
    }
}

internal fun RecentRow.toModel(): RecentFile? =
    if (uri == null || name == null) null
    else RecentFile(uri, name, ext, mime.orEmpty(), size?.takeIf { it >= 0 }, openedAt ?: 0, fileKey.orEmpty())

internal fun FavouriteRow.toModel(): Favourite? =
    if (uri == null || name == null) null
    else Favourite(favId, uri, src, name, title, ext, mime.orEmpty(), size?.takeIf { it >= 0 }, addedAt ?: 0, copied, fileKey.orEmpty())

internal fun PositionRow.toModel() = ReadingPosition(y ?: 0.0, page, pageOffset ?: 0.0, pageCount, savedAt ?: 0)

internal fun ThumbnailRow.toModel(): Thumbnail? = thumbId?.let { Thumbnail(it, kind == "p", width ?: 0, height ?: 0) }

/** TEMP_SOURCE of web/index.html: files the app loses access to (a messenger's temporary cache), and its own copies of favourites. */
private val TEMPORARY = Regex("^content://([^/]*(telegram|challegram|nekogram|nekox|plus\\.messenger)|uz\\.bitik\\.muharrir\\.fav)", RegexOption.IGNORE_CASE)

internal fun isTemporaryFile(uri: String) = TEMPORARY.containsMatchIn(uri)
