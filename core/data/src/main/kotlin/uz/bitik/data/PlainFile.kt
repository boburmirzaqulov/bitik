package uz.bitik.data

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * A database file as SQLite alone sees it, without Room: Room refuses a file whose tables are not exactly its own, and the rows in it may
 * still be whole. Every value comes as text.
 */
internal interface PlainFile : AutoCloseable {
    fun rows(sql: String): List<List<String?>>
}

/** Never makes a file, and never deletes one: Android's own answer to a damaged file would be just that. The log is used as Room uses it. */
internal class PhonePlainFile(file: File) : PlainFile {
    private val db = SQLiteDatabase.openDatabase(
        file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
    ) { /* the exception alone tells of it */ }

    override fun rows(sql: String): List<List<String?>> = db.rawQuery(sql, null).use { c ->
        val out = ArrayList<List<String?>>()
        while (c.moveToNext()) out += List(c.columnCount) { c.getString(it) }
        out
    }
    override fun close() = db.close()
}
