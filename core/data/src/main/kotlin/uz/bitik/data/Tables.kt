package uz.bitik.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * The schema, version 1. It has what the web app keeps in the WebView's localStorage, key by key:
 *
 *   bitik.recent.v1   [record, ...]            -> recent_file, one row per record
 *   bitik.fav.v1      [record, ...]            -> favourite, one row per record
 *   bitik.pos.v1      {"name|size": record}    -> reading_position, one row per record
 *   bitik.thumbs.v1   {"name|size": record}    -> thumbnail, one row per record
 *   the settings (WebSetting)                 -> web_value, the text itself
 *
 * and nothing else: WebKeys has the whole list. Two keys are left out on purpose. The editor's draft (bitik.doc.v1) is
 * the text of the user's document, up to megabytes of it, written again at every pause in typing; the error journal
 * (bitik.errlog.v1) belongs to the page. No native screen needs either.
 *
 * Every row keeps its record as the page wrote it (`json`). The other columns are what the native home screen will ask
 * for: they are derived from `json`, may be null (an old or damaged record), and can be derived again at any time.
 * web_value also has a row for each of the four typed keys, which says that the key exists; only if the rows could not
 * give its text back character for character is the text itself kept there too. So nothing the page stored is ever lost,
 * whatever it was.
 *
 * `ord` is the place in the stored list or object, 0 first; the lists are shown in that order (newest first).
 * `rowId` of the two lists is only there to have a key: a list is written whole, so every row gets a new one with every
 * change. Nothing may remember it or tell rows apart by it: that is what `favId` and `uri` are for.
 * `fileKey` is "name|size", by which the web app knows a file again: it links a file to its reading position and picture.
 */

/** A recently opened file: { uri, name, mime, size, t } (addRecent in web/index.html), at most 40. */
@Entity(tableName = "recent_file", indices = [Index("uri"), Index("fileKey")])
internal data class RecentRow(
    /** New with every change of the list: see above. [uri] is what stays. */
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val ord: Int,
    val uri: String?,
    val name: String?,
    /** [name] as foldForSearch() makes it, empty when there is no name. A search does not need it any more: Query (:core:rules) folds what it compares. */
    val nameFold: String,
    /** The extension in lower case without the dot, "" for none: with [mime] it gives the file's type. */
    val ext: String,
    val mime: String?,
    val size: Long?,
    /** When it was last opened (ms since 1970). */
    val openedAt: Long?,
    /** null when it cannot be told for certain: a wrong one would show another file's reading position. */
    val fileKey: String?,
    val json: String,
)

/** A favourite: { id, uri, src, name, mime, size, t, copied, title? } (addFav in web/index.html). */
@Entity(tableName = "favourite", indices = [Index("ord"), Index("favId"), Index("uri"), Index("src"), Index("fileKey")])
internal data class FavouriteRow(
    /** New with every change of the list: see above. [favId] and [uri] are what stays. */
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val ord: Int,
    val favId: String?,
    /** What is opened: the file itself, or the app's private copy of it (FavProvider). */
    val uri: String?,
    /** Where the file came from; a recent file with this address is the same file. */
    val src: String?,
    val name: String?,
    val nameFold: String,
    /** The name its owner gave it, null if none. */
    val title: String?,
    val titleFold: String,
    val ext: String,
    val mime: String?,
    val size: Long?,
    val addedAt: Long?,
    val copied: Boolean,
    val fileKey: String?,
    val json: String,
)

/** Where reading stopped: { t, y, x, z, p?, f?, n?, s?, r?, a? } (savePos in web/index.html), at most 150. `a` (the text at
 *  the top of a reflowing view) is only in [json]: nothing outside the viewer needs it. */
@Entity(tableName = "reading_position")
internal data class PositionRow(
    @PrimaryKey val fileKey: String,
    val ord: Int,
    val savedAt: Long?,
    /** How far down and across, 0..1 of what can be scrolled. */
    val y: Double?,
    val x: Double?,
    val zoom: Double?,
    /** PDF: the page at the top of the screen (0 is the first), how far into it (0..1), and how many pages there are. */
    val page: Int?,
    val pageOffset: Double?,
    val pageCount: Int?,
    val sheet: Int?,
    val rotation: Int?,
    val json: String,
)

/** A small picture kept by the Android side under [thumbId]: { id, t, k, w, h } (web/thumbs.js), at most 80. */
@Entity(tableName = "thumbnail")
internal data class ThumbnailRow(
    @PrimaryKey val fileKey: String,
    val ord: Int,
    /** 24 hex digits, the file name in getNoBackupFilesDir()/thumbs; null if the record has no valid one. */
    val thumbId: String?,
    /** "c": the cover of a favourite, "p": a photo. */
    val kind: String?,
    val madeAt: Long?,
    val width: Int?,
    val height: Int?,
    val json: String,
)

/** One localStorage key that exists. */
@Entity(tableName = "web_value")
internal data class ValueRow(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    /** The text; null when the rows of the key's own table give it back by themselves. */
    val text: String?,
    /** SQLite cannot hold this text as it is, so it is kept as a JSON string (see StoredText). */
    val quoted: Boolean,
)

/** Facts about the store itself, by name: see StoreFiles. (The table was called so when the database only followed the page.) */
@Entity(tableName = "mirror_info")
internal data class InfoRow(@PrimaryKey val name: String, val value: Long)
