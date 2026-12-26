package uz.bitik.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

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

        /** What Room writes into a file of this version, and the columns it needs there: so that a file whose tables are damaged can be told
         *  from one that only cannot be opened now (StoreFiles.isForeign). MigrationTest compares both with the schema file. */
        const val IDENTITY = "817e947d9afa2ef639cff1b41ad1c332"
        val TABLES: Map<String, Set<String>> = mapOf(
            "recent_file" to "rowId ord uri name nameFold ext mime size openedAt fileKey json",
            "favourite" to "rowId ord favId uri src name nameFold title titleFold ext mime size addedAt copied fileKey json",
            "reading_position" to "fileKey ord savedAt y x zoom page pageOffset pageCount sheet rotation json",
            "thumbnail" to "fileKey ord thumbId kind madeAt width height json",
            "web_value" to "key text quoted",
            "mirror_info" to "name value",
        ).mapValues { it.value.split(' ').toSet() }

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
        const val FILE = "bitik.db"

        /**
         * The answer to a damaged database file is to delete it, in Android's default handler as in Room's
         * (SupportSQLiteOpenHelper.Callback.onCorruption): the next open finds an empty one. While this is a shadow that is harmless, the next page start fills it again.
         * [keepDamaged]: it stays, and LibraryStore sets it aside: there it is the source.
         */
        fun open(context: Context, file: String = FILE, keepDamaged: Boolean = false): BitikDatabase =
            Room.databaseBuilder(context, BitikDatabase::class.java, file).addMigrations(*MIGRATIONS)
                .apply { if (keepDamaged) openHelperFactory(::keepingHelper) }.build()

        private fun keepingHelper(c: SupportSQLiteOpenHelper.Configuration) = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(c.context).name(c.name).callback(KeepingCallback(c.callback)).build(),
        )
    }
}

/** Room's own callback, except that a damaged file is not deleted: the exception alone tells of it. */
internal class KeepingCallback(private val room: SupportSQLiteOpenHelper.Callback) : SupportSQLiteOpenHelper.Callback(room.version) {
    override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
    override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
    override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
    override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
    override fun onCorruption(db: SupportSQLiteDatabase) { /* see LibraryStore */ }
}
