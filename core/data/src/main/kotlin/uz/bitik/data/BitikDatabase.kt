package uz.bitik.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * The app's native store. Version 1 shadows the web app's localStorage (see Tables.kt and MirrorStore).
 *
 * A new version: raise [VERSION], add its migration to [MIGRATIONS], build (Room writes schemas/<version>.json: commit
 * it) and extend MigrationTest. There is no destructive fallback on purpose, although the mirror could be filled again:
 * from step two on this is the only copy of the user's data, and a fallback left behind would delete it silently.
 */
@Database(
    entities = [RecentRow::class, FavouriteRow::class, PositionRow::class, ThumbnailRow::class, ValueRow::class, InfoRow::class],
    version = BitikDatabase.VERSION,
    exportSchema = true,
)
internal abstract class BitikDatabase : RoomDatabase() {
    abstract fun mirror(): MirrorDao
    abstract fun library(): LibraryDao

    companion object {
        const val VERSION = 1

        /** Every step from one version to the next, in order. */
        val MIGRATIONS: Array<Migration> = arrayOf()

        /**
         * databases/bitik.db, that is, inside Android's backup, on purpose. The manifest says allowBackup="true" and
         * gives no rules, and then everything the app stores is backed up (and moved to a new phone) except the cache
         * folders and getNoBackupFilesDir(). The WebView's storage is app_webview in the same data folder, so
         * localStorage is included today. The database holds the same facts and is treated the same: it is restored
         * together with localStorage, and if the two were saved at different moments, the snapshot at the first page
         * start puts that right. In no_backup the user would lose the lists on a new phone once step two makes this
         * the only copy.
         */
        private const val FILE = "bitik.db"

        /**
         * The answer to a damaged database file is to delete it, in Android's default handler as in Room's
         * (SupportSQLiteOpenHelper.Callback.onCorruption): the next open finds an empty one. While this is a shadow that is harmless, the next page start fills it again.
         * TO BE REPLACED before this becomes the only copy (step two): the file must then be set aside and rescued.
         */
        fun open(context: Context, file: String = FILE): BitikDatabase =
            Room.databaseBuilder(context, BitikDatabase::class.java, file).addMigrations(*MIGRATIONS).build()
    }
}
