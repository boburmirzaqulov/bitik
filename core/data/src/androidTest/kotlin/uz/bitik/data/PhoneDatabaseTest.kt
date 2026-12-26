package uz.bitik.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import uz.bitik.data.Pocket.Companion.fav
import uz.bitik.data.Pocket.Companion.list
import uz.bitik.data.Pocket.Companion.page
import java.io.File
import java.io.RandomAccessFile

/**
 * The database over the phone's own SQLite, opened as the app opens it: as 3.12 wrote it (MirrorStore), and as the store does (Pocket). The tests in src/test use another build of SQLite
 * and another way to it, and what differs is just what matters here: Android binds texts as UTF-16, reads them back
 * through a CursorWindow of 2 MB, and its SQLite is as old as the phone (3.9 on Android 7).
 *
 * No names with spaces here: the class files of Android 7 do not allow them.
 */
@RunWith(AndroidJUnit4::class)
class PhoneDatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: BitikDatabase
    private lateinit var store: MirrorStore
    private val failed = ArrayList<String>()

    @Before fun open() { context.deleteDatabase(FILE); start() }
    @After fun close() { db.close(); context.deleteDatabase(FILE) }

    private fun start() {
        db = BitikDatabase.open(context, FILE)
        store = MirrorStore({ db }, { 1000 }) { place, e -> failed += "$place $e" }
    }
    private fun restart() { db.close(); start() }

    /** Read back, and the fingerprint made of what was read back, as the page compares it. Texts are not printed: some are huge. */
    private fun check(what: String, key: String, text: String) {
        assertEquals(what, emptyList<String>(), failed)
        assertTrue("$what: $key came back changed", text == store.text(key))
        assertEquals("$what: $key", MirrorState.StoreState(WebMapper.map(key, text).count, digest(text)), store.state()!!.stores[key])
    }

    @Test fun everyOddTextComesBackExactly() {
        assertTrue(Samples.ODD.size > 20)
        for (key in listOf(WebKeys.RECENT, WebKeys.POSITIONS, "bitik.read")) Samples.ODD.forEachIndexed { i, text ->
            store.set(key, text)
            check("text $i", key, text)
        }
    }

    @Test fun theLongestTextFitsIntoARow() {
        val text = "中".repeat(WebKeys.MAX_TEXT)          // 3 bytes each in UTF-8: no text of this length needs more
        for (key in listOf(WebKeys.FAVOURITES, "bitik.lang")) { store.set(key, text); check("the longest", key, text) }
        val asRows = List(4000) { """{"id":"f$it","uri":"content://a/$it","name":"şartnoma $it.pdf","size":$it,"title":"Nom 😀 $it"}""" }.joinToString(",", "[", "]")
        store.set(WebKeys.FAVOURITES, asRows)          // more than one CursorWindow holds
        check("many rows", WebKeys.FAVOURITES, asRows)
        assertEquals(4000, db.mirror().favourites().size)
    }

    @Test fun aSnapshotIsThereAfterARestart() {
        val values = mapOf(WebKeys.RECENT to Samples.RECENT, WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.POSITIONS to Samples.POSITIONS,
            WebKeys.THUMBNAILS to Samples.THUMBNAILS, "bitik.lang" to "uz")
        val snapshot = values.entries.joinToString(",", "{", "}") { JsonText.quote(it.key) + ":" + JsonText.quote(it.value) }
        assertEquals(MirrorStore.Reconciled(5, 5), store.snapshot(snapshot))
        restart()
        assertEquals("all of it was on the disk", MirrorStore.Reconciled(5, 0), store.snapshot(snapshot))
        for ((key, text) in values) { check("after a restart", key, text); assertNull("$key is held by its rows", if (key == "bitik.lang") null else db.mirror().value(key)!!.text) }
        assertEquals(MirrorStore.Reconciled(1, 4), store.snapshot("""{"bitik.lang":"uz"}"""))
        assertEquals(setOf("bitik.lang"), store.state()!!.stores.keys)
    }

    // ---- LibraryStore: what this phone's SQLite says when its file is broken, the disk full or the file out of reach

    private var opened: BitikDatabase? = null
    private val all = arrayOf(WebKeys.RECENT to Samples.RECENT, WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.POSITIONS to Samples.POSITIONS,
        WebKeys.THUMBNAILS to Samples.THUMBNAILS, "bitik.lang" to "uz")
    private val full: Map<String, String?> = WebKeys.ALL.associateWith { all.toMap()[it] }

    private fun withPocket(test: (Pocket) -> Unit) {
        val dir = File(context.cacheDir, "store").also { it.deleteRecursively(); it.mkdirs() }
        val p = Pocket(dir, ::PhonePlainFile) { file -> BitikDatabase.open(context, file.path).also { opened = it } }
        try {
            p.start(); assertTrue(p.store.move(page(*all)) != null); p.run(60_000); p.start(); assertEquals(full, p.texts())
            test(p)
        } finally { p.kill(); dir.deleteRecursively() }
    }

    @Test fun aFileThatIsNoDatabaseGoesAsideAndIsNotDeleted() = withPocket { p ->
        p.kill()
        RandomAccessFile(p.main, "rw").use { it.write(ByteArray(4096) { 7 }) }
        p.onStep = { if (it == "begin") throw java.io.IOException("not now") }          // so that the old one is still there to be looked at
        p.start(); p.run()
        assertTrue(p.failed.toString(), p.failed.first().startsWith("open"))
        assertTrue(p.moved()); assertEquals(full, p.texts())
        assertEquals("the damaged file itself", 7, File(p.aside, p.main.name).readBytes()[0].toInt())
        p.onStep = {}; p.run(60_000); assertTrue(!p.aside.exists()); p.second.delete()
        p.start(); assertTrue(p.moved()); assertEquals(full, p.texts())
    }

    @Test fun aBrokenTableCostsNothingAndTheNewestRowComesOutOfTheLog() = withPocket { p ->
        val root = opened!!.openHelper.writableDatabase.query("SELECT rootpage FROM sqlite_master WHERE name='thumbnail'").use { it.moveToFirst(); it.getLong(0) }
        val size = opened!!.openHelper.writableDatabase.pageSize
        p.set(WebKeys.FAVOURITES, list(fav("oxirgi", 9))); p.run()
        val q = p.copy(File(context.cacheDir, "killed"))
        try {
            RandomAccessFile(q.main, "rw").use { it.seek((root - 1) * size); it.write(ByteArray(size.toInt()) { 0x55 }) }
            q.start()
            assertTrue(q.failed.toString(), q.failed.first().startsWith("open")); assertTrue(q.moved())
            assertTrue(q.store.library.value.favourites.any { it.uri == "content://oxirgi" }); assertEquals(Samples.THUMBNAILS, q.text(WebKeys.THUMBNAILS))
        } finally { q.kill(); q.dir.deleteRecursively() }
    }

    /** Room refuses such a file, and its rows are whole: they are read without Room. The newest favourite is nowhere else. */
    @Test fun tablesThatAreNotOursGoAsideAndLendEverything() {
        for ((what, damage) in listOf("a table" to "ALTER TABLE thumbnail RENAME TO thumbnails", "the mark" to "UPDATE room_master_table SET identity_hash='x'", "a newer version" to "PRAGMA user_version=3")) withPocket { p ->
            val newest = list(fav("oxirgi", 9)); p.set(WebKeys.FAVOURITES, newest); p.run(); p.kill()
            android.database.sqlite.SQLiteDatabase.openDatabase(p.main.path, null, 0).run { execSQL(damage); close() }
            p.start(); assertTrue("$what ${p.failed}", p.failed.first().startsWith("open"))
            assertTrue(what, p.moved()); assertEquals(what, full + (WebKeys.FAVOURITES to newest), p.texts())
            p.run(60_000); assertTrue(what, !p.aside.exists()); assertEquals(what, what == "a newer version", p.asideKept.exists()); p.second.delete()
            p.start(); assertEquals(what, emptyList<String>(), p.failed); assertTrue(what, p.moved()); assertEquals(what, full + (WebKeys.FAVOURITES to newest), p.texts())
        }
    }

    @Test fun aWholeFileThatRoomCannotUseNowStays() = withPocket { p ->
        p.set("bitik.night", "1"); p.run(); p.kill()
        p.onStep = { if (it == "open") throw IllegalStateException("Cannot access database on the main thread") }
        p.start(); assertTrue(!p.aside.exists()); assertEquals(full, p.texts())
        p.onStep = {}; p.run(60_000); assertEquals(full + ("bitik.night" to "1"), p.texts())
    }

    @Test fun aFullDiskIsNoDamageAndShortTextsStillPass() = withPocket { p ->
        val w = opened!!.openHelper.writableDatabase
        fun limit(more: Long) {          // in a transaction, for that is always on the connection that writes
            w.beginTransaction()
            try { w.query("PRAGMA max_page_count=" + (w.query("PRAGMA page_count").use { it.moveToFirst(); it.getLong(0) } + more)).use { it.moveToFirst() }; w.setTransactionSuccessful() } finally { w.endTransaction() }
        }
        limit(1)
        val long = list(*Array(400) { fav("$it", it.toLong(), "nom ".repeat(100)) })
        p.set(WebKeys.FAVOURITES, long); p.run(); p.set("bitik.lang", "ru"); p.run()
        assertTrue(p.failed.toString(), p.failed.isNotEmpty() && p.failed.all { it.startsWith("write") }); assertTrue(!p.aside.exists())
        assertEquals("ru", opened!!.mirror().load("bitik.lang")!!.original()); assertEquals(Samples.FAVOURITES, opened!!.mirror().load(WebKeys.FAVOURITES)!!.original())
        limit(100_000); p.run(60_000); p.second.delete()
        p.start(); assertTrue(p.moved()); assertEquals(full + ("bitik.lang" to "ru") + (WebKeys.FAVOURITES to long), p.texts())
    }

    @Test fun aRecordThatNoRowCanHoldKeepsNothingElseFromBeingRead() = withPocket { p ->
        val huge = """{"a|1":{"t":1,"a":"${"ş".repeat(1_500_000)}"}}"""
        p.set(WebKeys.POSITIONS, huge); p.run(60_000); p.start()
        assertEquals(emptyList<String>(), p.failed); assertTrue(p.moved())
        assertTrue(huge == p.text(WebKeys.POSITIONS)); assertEquals(Samples.FAVOURITES, p.text(WebKeys.FAVOURITES))
    }

    @Test fun aFileThatCannotBeOpenedIsLeftAloneAndUsedLater() = withPocket { p ->
        p.set("bitik.night", "1"); p.run(); p.kill()          // only the database has it
        val away = File(p.dir, "away"); assertTrue(p.main.renameTo(away)); assertTrue(p.main.mkdirs())
        p.start()
        assertTrue(p.failed.toString(), p.failed.first().startsWith("open")); assertTrue(!p.aside.exists())
        assertTrue(p.moved()); assertEquals(full, p.texts())
        p.set("bitik.lang", "ru"); p.run()
        p.main.deleteRecursively(); assertTrue(away.renameTo(p.main)); p.run(60_000)
        p.start(); assertEquals(full + ("bitik.lang" to "ru") + ("bitik.night" to "1"), p.texts())
    }

    private companion object { const val FILE = "phone-test.db" }
}
