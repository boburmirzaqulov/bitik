package uz.bitik.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * Everything the mirror reads and writes, blocking: it is only called on the mirror's own thread. No decisions are made
 * here; what a record means is WebMapper's business, what changed is MirrorStore's.
 */
@Dao
internal abstract class MirrorDao {
    @Query("SELECT `key` FROM web_value ORDER BY `key`") abstract fun keys(): List<String>
    @Query("SELECT * FROM web_value WHERE `key` = :key") abstract fun value(key: String): ValueRow?
    @Query("SELECT text FROM web_part WHERE `key` = :key ORDER BY part") abstract fun parts(key: String): List<String>
    @Query("SELECT * FROM recent_file ORDER BY ord, rowId") abstract fun recent(): List<RecentRow>
    @Query("SELECT * FROM favourite ORDER BY ord, rowId") abstract fun favourites(): List<FavouriteRow>
    @Query("SELECT * FROM reading_position ORDER BY ord") abstract fun positions(): List<PositionRow>
    @Query("SELECT * FROM thumbnail ORDER BY ord") abstract fun thumbnails(): List<ThumbnailRow>
    @Query("SELECT value FROM mirror_info WHERE name = :name") abstract fun info(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract fun putValue(row: ValueRow)
    @Insert protected abstract fun putParts(rows: List<PartRow>)
    @Insert protected abstract fun addRecent(rows: List<RecentRow>)
    @Insert protected abstract fun addFavourites(rows: List<FavouriteRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract fun putPositions(rows: List<PositionRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract fun putThumbnails(rows: List<ThumbnailRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract fun putInfo(row: InfoRow)

    @Query("DELETE FROM web_value WHERE `key` = :key") protected abstract fun dropValue(key: String)
    @Query("DELETE FROM web_part WHERE `key` = :key") protected abstract fun dropParts(key: String)
    @Query("DELETE FROM recent_file") protected abstract fun dropRecent()
    @Query("DELETE FROM favourite") protected abstract fun dropFavourites()
    @Query("DELETE FROM reading_position WHERE fileKey = :fileKey") protected abstract fun dropPosition(fileKey: String)
    @Query("DELETE FROM thumbnail WHERE fileKey = :fileKey") protected abstract fun dropThumbnail(fileKey: String)

    /** One key's content as one consistent picture; null if the key does not exist. */
    @Transaction
    open fun load(key: String): WebContent? {
        val v = value(key) ?: return null
        val rows = when (key) {          // rowId says nothing about the content, so two contents can be compared
            WebKeys.RECENT -> Rows.Recent(recent().map { it.copy(rowId = 0) })
            WebKeys.FAVOURITES -> Rows.Favourites(favourites().map { it.copy(rowId = 0) })
            WebKeys.POSITIONS -> Rows.Positions(positions())
            WebKeys.THUMBNAILS -> Rows.Thumbnails(thumbnails())
            else -> null
        }
        val text = when (v.place) {
            ValueRow.IN_ROWS -> null
            ValueRow.INLINE -> StoredText(v.quoted, listOf(v.text.orEmpty()))
            else -> StoredText(v.quoted, parts(key))
        }
        return WebContent(key, rows, text)
    }

    /** All or nothing: a process killed half way leaves the key as it was. */
    @Transaction
    open fun write(change: ContentChange) {
        val key = change.key
        change.recent?.let { dropRecent(); addRecent(it) }
        change.favourites?.let { dropFavourites(); addFavourites(it) }
        change.dropPositions.forEach { dropPosition(it) }
        if (change.putPositions.isNotEmpty()) putPositions(change.putPositions)
        change.dropThumbnails.forEach { dropThumbnail(it) }
        if (change.putThumbnails.isNotEmpty()) putThumbnails(change.putThumbnails)
        dropParts(key)
        if (change.value == null) dropValue(key) else { putValue(change.value); if (change.parts.isNotEmpty()) putParts(change.parts) }
    }
}
