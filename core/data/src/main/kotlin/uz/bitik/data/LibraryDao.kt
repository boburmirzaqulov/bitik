package uz.bitik.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** What the native home screen will read (phase 2). Only reading: while the page owns the data, the mirror alone writes. */
@Dao
internal interface LibraryDao {
    // A row without an address or a name (a damaged record) can be neither shown nor opened: the page would fail on it.
    @Query("SELECT * FROM recent_file WHERE uri IS NOT NULL AND name IS NOT NULL ORDER BY ord, rowId")
    fun recent(): Flow<List<RecentRow>>

    @Query("SELECT * FROM favourite WHERE uri IS NOT NULL AND name IS NOT NULL ORDER BY ord, rowId")
    fun favourites(): Flow<List<FavouriteRow>>

    @Query("SELECT * FROM reading_position")
    fun positions(): Flow<List<PositionRow>>

    @Query("SELECT * FROM thumbnail WHERE thumbId IS NOT NULL")
    fun thumbnails(): Flow<List<ThumbnailRow>>

    // instr, not LIKE: % and _ in what the user typed are plain characters
    @Query("""SELECT * FROM favourite WHERE uri IS NOT NULL AND name IS NOT NULL
        AND (instr(nameFold, :folded) > 0 OR instr(titleFold, :folded) > 0) ORDER BY ord, rowId""")
    suspend fun findFavourites(folded: String): List<FavouriteRow>

    // a recent file goes by the title of its favourite too: of the first one that is this file, as favOf() of web/index.html
    @Query("""SELECT * FROM recent_file AS r WHERE uri IS NOT NULL AND name IS NOT NULL
        AND (instr(nameFold, :folded) > 0
             OR instr((SELECT f.titleFold FROM favourite AS f WHERE f.uri = r.uri OR f.src = r.uri ORDER BY f.ord, f.rowId LIMIT 1), :folded) > 0)
        ORDER BY ord, rowId""")
    suspend fun findRecent(folded: String): List<RecentRow>

    @Query("SELECT text FROM web_value WHERE `key` = :key AND quoted = 0")
    fun setting(key: String): Flow<String?>
}
