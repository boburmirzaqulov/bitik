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

/**
 * The mirror over the phone's own SQLite, opened as the app opens it. The tests in src/test use another build of SQLite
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

    private companion object { const val FILE = "phone-test.db" }
}
