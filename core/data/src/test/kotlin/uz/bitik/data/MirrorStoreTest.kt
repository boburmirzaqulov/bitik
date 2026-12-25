package uz.bitik.data

import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The mirror over the real database: what the page says arrives, stays, and comes back character for character. */
class MirrorStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var file: File
    private lateinit var db: BitikDatabase
    private lateinit var store: MirrorStore
    private val failed = ArrayList<String>()
    private var now = 1000L

    @Before fun open() { file = File(folder.root, "test.db"); start() }
    @After fun close() { db.close() }

    private fun start() { db = testDatabase(file); store = MirrorStore({ db }, { now }) { place, e -> failed += place + " " + e.javaClass.name } }
    private fun restart() { db.close(); start() }

    private fun snapshot(vararg values: Pair<String, String>) =
        store.snapshot(values.joinToString(",", "{", "}") { (k, v) -> JsonText.quote(k) + ":" + JsonText.quote(v) })

    private fun check(vararg values: Pair<String, String>) {
        assertEquals(emptyList(), failed)
        val state = assertNotNull(store.state())
        assertEquals(values.map { it.first }.toSet(), state.stores.keys)
        for ((k, v) in values) {
            assertEquals(v, store.text(k), k)
            assertEquals(MirrorState.StoreState(WebMapper.map(k, v).count, digest(v)), state.stores[k], k)
        }
    }

    private val everything = arrayOf(
        WebKeys.RECENT to Samples.RECENT, WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.POSITIONS to Samples.POSITIONS,
        WebKeys.THUMBNAILS to Samples.THUMBNAILS, "bitik.lang" to "uz", "bitik.night" to "1", "bitik.fullHint" to "1",
    )

    @Test fun `an empty database knows nothing and says so`() {
        assertEquals(MirrorState(emptyMap(), 0, 0), store.state())
        assertNull(store.text("bitik.lang"))
    }

    @Test fun `the first snapshot takes over everything, and a restart finds it`() {
        assertEquals(MirrorStore.Reconciled(7, 7), snapshot(*everything))
        check(*everything)
        assertEquals(1000, store.state()!!.lastSnapshot)
        restart()
        check(*everything)
        assertEquals(1000, store.state()!!.lastSnapshot)
        assertEquals(2, db.mirror().recent().size)
        assertEquals("Ijara şartnomasi", db.mirror().favourites().first().title)
    }

    @Test fun `a snapshot removes what the page no longer has and mends what was missed`() {
        snapshot(*everything)
        now = 2000
        snapshot(WebKeys.FAVOURITES to "[]", "bitik.lang" to "ru")
        check(WebKeys.FAVOURITES to "[]", "bitik.lang" to "ru")
        assertEquals(0, db.mirror().recent().size); assertEquals(0, db.mirror().positions().size); assertEquals(0, db.mirror().thumbnails().size)
        assertEquals(2000, store.state()!!.lastSnapshot)
        snapshot()
        check()
    }

    @Test fun `a snapshot also mends rows that no longer say what their record says`() {
        snapshot(*everything)
        val dao = db.mirror()
        val row = dao.recent().first()
        dao.write(ContentChange(WebKeys.RECENT, ValueRow(WebKeys.RECENT, null, false), recent = listOf(row.copy(rowId = 0, name = "boşqa", nameFold = ""))))
        assertEquals("boşqa", dao.recent().single().name)
        snapshot(*everything)
        check(*everything)
        assertEquals(row.name, dao.recent().first().name)
    }

    @Test fun `a snapshot says how many keys it had to write`() {
        snapshot(*everything)
        restart()
        assertEquals(MirrorStore.Reconciled(7, 0), snapshot(*everything), "all of it was on the disk")
        store.set("bitik.night", "0")
        assertEquals(MirrorStore.Reconciled(6, 2), snapshot(*everything.filter { it.first != "bitik.fullHint" }.toTypedArray()), "one mended, one removed")
    }

    @Test fun `set and remove, key by key`() {
        store.set("bitik.theme", "dark"); store.set("bitik.theme", "light"); store.set(WebKeys.RECENT, Samples.RECENT)
        check("bitik.theme" to "light", WebKeys.RECENT to Samples.RECENT)
        store.remove("bitik.theme"); store.remove("bitik.theme"); store.remove(WebKeys.RECENT)
        check()
        assertEquals(0, db.mirror().recent().size)
    }

    @Test fun `positions, only what changed is written`() {
        store.set(WebKeys.POSITIONS, """{"a|1":{"t":1,"y":0.1},"b|2":{"t":2,"y":0.2},"c|3":{"t":3,"y":0.3}}""")
        val next = """{"a|1":{"t":1,"y":0.1},"b|2":{"t":9,"y":0.9},"c|3":{"t":3,"y":0.3},"d|4":{"t":4,"y":0.4}}"""
        val change = assertNotNull(ContentChange.between(WebKeys.POSITIONS, db.mirror().load(WebKeys.POSITIONS), WebMapper.map(WebKeys.POSITIONS, next)))
        assertEquals(listOf("b|2", "d|4"), change.putPositions.map { it.fileKey }); assertEquals(emptyList(), change.dropPositions)
        store.set(WebKeys.POSITIONS, next)
        check(WebKeys.POSITIONS to next)
        val fewer = """{"d|4":{"t":4,"y":0.4},"b|2":{"t":9,"y":0.9}}"""
        store.set(WebKeys.POSITIONS, fewer)
        check(WebKeys.POSITIONS to fewer)
        assertNull(ContentChange.between(WebKeys.POSITIONS, db.mirror().load(WebKeys.POSITIONS), WebMapper.map(WebKeys.POSITIONS, fewer)))
    }

    @Test fun `every odd text comes back exactly, in every key, also after a restart`() {
        assertTrue(Samples.ODD.size > 20)
        for (key in listOf(WebKeys.RECENT, WebKeys.FAVOURITES, WebKeys.POSITIONS, WebKeys.THUMBNAILS, "bitik.read")) for (text in Samples.ODD) {
            store.set(key, text)
            check(key to text)
            store.remove(key)
        }
        store.set(WebKeys.FAVOURITES, "{broken"); store.set("bitik.lang", "yarim \uD83D belgi")
        restart()
        check(WebKeys.FAVOURITES to "{broken", "bitik.lang" to "yarim \uD83D belgi")
    }

    @Test fun `what is too long is not kept, nor is what was there before, and it counts as a failure`() {
        val longest = "[\"" + "ş".repeat(WebKeys.MAX_TEXT - 4) + "\"]"
        store.set(WebKeys.FAVOURITES, longest)
        check(WebKeys.FAVOURITES to longest)
        store.set(WebKeys.FAVOURITES, "$longest ")
        assertNull(store.text(WebKeys.FAVOURITES)); assertEquals(0, db.mirror().favourites().size)
        store.set("bitik.lang", "\u0000".repeat(100_000))          // short enough, but not in the form in which it would be stored
        assertNull(store.text("bitik.lang"))
        assertEquals(List(2) { "set java.lang.IllegalArgumentException" }, failed); assertEquals(2, store.state()!!.failures)
    }

    @Test fun `the last good text of a list survives its damage and its loss, beside what the page has now`() {
        val good = mapOf(WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.RECENT to Samples.RECENT, WebKeys.POSITIONS to Samples.POSITIONS)
        val damage = listOf<(String) -> String?>({ null }, { "" }, { "null" }, { it.dropLast(20) }, { if (it[0] == '[') "{}" else "[]" }, { if (it[0] == '[') """[{"name":"a.pdf"}]""" else """{"a.pdf|1":5}""" })
        for ((key, text) in good) for (harm in damage) for (whole in listOf(false, true)) {
            val bad = harm(text)
            store.set(key, text)
            assertEquals("", store.kept(key), "nothing happened yet")
            if (whole) snapshot(*listOfNotNull(bad?.let { key to it }).toTypedArray()) else if (bad == null) store.remove(key) else store.set(key, bad)
            assertEquals(text, store.kept(key), "$key ${bad?.length}")
            check(*listOfNotNull(bad?.let { key to it }).toTypedArray())          // the copy itself is what the page has, and says nothing of the other
            // a list begun anew does not replace it, not even when it is lost too
            val small = if (text[0] == '[') """[{"uri":"content://d/1"}]""" else """{"a|1":{}}"""
            store.set(key, small); store.remove(key)
            snapshot("bitik.lang" to "uz"); restart()
            assertEquals(text, store.kept(key))
            db.close(); file.delete(); start()
        }
    }

    @Test fun `a healthy change keeps nothing, nor does a key that is no list`() {
        store.set(WebKeys.FAVOURITES, Samples.FAVOURITES); store.set(WebKeys.FAVOURITES, "[]"); store.set(WebKeys.FAVOURITES, "[")
        store.set(WebKeys.THUMBNAILS, Samples.THUMBNAILS); store.remove(WebKeys.THUMBNAILS); store.set("bitik.lang", "uz"); store.remove("bitik.lang")
        for (key in WebKeys.ALL) assertEquals("", store.kept(key), key)
        assertEquals(emptyList(), failed)
        db.close(); assertNull(store.kept(WebKeys.FAVOURITES), "unknown is not none"); start()
    }

    @Test fun `only the keys of the list are taken`() {
        val others = listOf("bitik.doc.v1", "bitik.errlog.v1", "bitik.yangi", "boshqa", "")
        for (key in others) store.set(key, "x")
        assertEquals(others.size, failed.size)
        failed.clear()
        assertEquals(MirrorStore.Reconciled(1, 1), snapshot("bitik.doc.v1" to "x", "bitik.lang" to "uz"))
        assertEquals(listOf("snapshot.key java.lang.IllegalArgumentException"), failed)
        assertEquals(setOf("bitik.lang"), store.state()!!.stores.keys)
        // left by a version that had another list
        db.mirror().write(ContentChange("bitik.eski", ValueRow("bitik.eski", "x", false)))
        assertEquals(MirrorStore.Reconciled(1, 1), snapshot("bitik.lang" to "uz"))
    }

    @Test fun `a failure is counted and reported by place, and the next call works`() {
        store.set("bitik.lang", "uz")
        assertNull(store.snapshot("{broken")); assertNull(store.snapshot("[]"))
        assertEquals(listOf("snapshot java.lang.IllegalArgumentException", "snapshot java.lang.IllegalArgumentException"), failed)
        assertEquals("uz", store.text("bitik.lang"), "a broken snapshot must delete nothing")
        // one value of the wrong type does not keep the others from being taken over
        store.snapshot("""{"bitik.night":5,"bitik.lang":"ru"}""")
        assertEquals("snapshot.key java.lang.IllegalArgumentException", failed.last())
        assertEquals("ru", store.text("bitik.lang"))
        assertEquals(3, store.state()!!.failures)
    }

    @Test fun `a database that cannot be opened never throws, and works once it can`() {
        var broken = true
        val s = MirrorStore({ if (broken) throw NoClassDefFoundError("x") else db }, { now }) { place, _ -> failed += place; error("the report fails too") }
        s.snapshot("{}"); s.set("bitik.lang", "uz"); s.remove("bitik.lang")
        assertNull(s.state())
        assertEquals(listOf("snapshot", "set", "remove", "state"), failed)
        broken = false
        s.set("bitik.lang", "uz")
        assertEquals("uz", s.text("bitik.lang"))
        assertEquals(4, s.state()!!.failures)
    }
}
