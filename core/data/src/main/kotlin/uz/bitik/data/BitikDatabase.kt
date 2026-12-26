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
 * The app's native store, read and written by StoreFiles. Version 1 was made to follow the web app's localStorage (see Tables.kt).
 *
 * A new version: raise [VERSION], add its migration to [MIGRATIONS], build (Room writes schemas/<version>.json: commit
 * it) and extend MigrationTest. There is no destructive fallback on purpose: this is the user's data.
 */
@Database(
    entities = [RecentRow::class, FavouriteRow::class, PositionRow::class, ThumbnailRow::class, ValueRow::class, InfoRow::class],
    version = BitikDatabase.VERSION,
    exportSchema = true,
)
internal abstract class BitikDatabase : RoomDatabase() {
    abstract fun mirror(): MirrorDao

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
         * together with localStorage and the second file, and if they were saved at different moments, the revisions say which is newer.
         * In no_backup the user would lose the lists on a new phone.
         */
        const val FILE = "bitik.db"

        /**
         * The answer to a damaged database file is to delete it, in Android's default handler as in Room's
         * (SupportSQLiteOpenHelper.Callback.onCorruption). Here it stays, and LibraryStore sets it aside.
         */
        fun open(context: Context, file: String = FILE): BitikDatabase =
            Room.databaseBuilder(context, BitikDatabase::class.java, file).addMigrations(*MIGRATIONS)
                .openHelperFactory(::keepingHelper).build()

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
