package uz.bitik.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import kotlinx.coroutines.Dispatchers
import java.io.File

/**
 * The real database (the generated DAOs, the real SQL, a real SQLite) in a file on this machine. What differs from the phone is the
 * way to SQLite: Room's driver interface here, Android's own SQLite classes there. That part is tested on the emulator.
 */
internal fun testDatabase(file: File): BitikDatabase {
    val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File = File(name)
    }
    return Room.databaseBuilder(context, BitikDatabase::class.java, file.path)
        .addMigrations(*BitikDatabase.MIGRATIONS)
        .setDriver(BundledSQLiteDriver())
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)          // as Room chooses on a phone
        .setQueryCoroutineContext(Dispatchers.IO)
        .allowMainThreadQueries()          // there is no main thread here to compare with
        .build()
}

/** [PhonePlainFile] over the SQLite of this machine. */
internal class TestPlainFile(file: File) : PlainFile {
    private val db = BundledSQLiteDriver().open(file.path, SQLITE_OPEN_READWRITE)
    override fun rows(sql: String): List<List<String?>> = db.prepare(sql).use { s ->
        val out = ArrayList<List<String?>>()
        while (s.step()) out += List(s.getColumnCount()) { if (s.isNull(it)) null else s.getText(it) }
        out
    }
    override fun close() = db.close()
}
