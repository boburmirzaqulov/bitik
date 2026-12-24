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

    private fun snapshot(vararg values: Pair<String, String>, later: List<String> = emptyList()) = store.snapshot(
        values.joinToString(",", "{", "}") { (k, v) -> JsonText.quote(k) + ":" + JsonText.quote(v) }, later.joinToString(",", "[", "]") { JsonText.quote(it) })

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
        WebKeys.THUMBNAILS to Samples.THUMBNAILS, "bitik.lang" to "uz", "bitik.night" to "1", "bitik.errlog.v1" to "[]",
        "bitik.doc.v1" to """{"html":"<p>Salom</p>","S":{"title":"Xat"}}""",
    )

    @Test fun `an empty database knows nothing and says so`() {
        assertEquals(MirrorState(emptyMap(), 0, 0), store.state())
        assertNull(store.text("bitik.lang"))
    }

    @Test fun `the first snapshot takes over everything, and a restart finds it`() {
        snapshot(*everything)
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
        dao.write(ContentChange(WebKeys.RECENT, ValueRow(WebKeys.RECENT, ValueRow.IN_ROWS, null, false), recent = listOf(row.copy(rowId = 0, name = "boşqa", nameFold = ""))))
        assertEquals("boşqa", dao.recent().single().name)
        snapshot(*everything)
        check(*everything)
        assertEquals(row.name, dao.recent().first().name)
    }

    @Test fun `long values that are announced are kept until they arrive`() {
        snapshot(*everything)
        val rest = everything.filter { it.first != "bitik.doc.v1" }.toTypedArray()
        snapshot(*rest, later = listOf("bitik.doc.v1"))
        check(*everything)
        store.set("bitik.doc.v1", "yangi")
        check(*rest, "bitik.doc.v1" to "yangi")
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
        for (key in listOf(WebKeys.RECENT, WebKeys.FAVOURITES, WebKeys.POSITIONS, WebKeys.THUMBNAILS, "bitik.other")) for (text in Samples.ODD) {
            store.set(key, text)
            check(key to text)
            store.remove(key)
        }
        store.set(WebKeys.FAVOURITES, "{broken"); store.set("bitik.x", "yarim \uD83D belgi")
        restart()
        check(WebKeys.FAVOURITES to "{broken", "bitik.x" to "yarim \uD83D belgi")
    }

    @Test fun `a draft of several megabytes, then a short one`() {
        val long = "{\"html\":\"" + "ş😀a".repeat(900_000) + "\"}"
        store.set("bitik.doc.v1", long)
        check("bitik.doc.v1" to long)
        store.set("bitik.doc.v1", "qisqa")
        check("bitik.doc.v1" to "qisqa")
        assertEquals(emptyList(), db.mirror().parts("bitik.doc.v1"))
    }

    @Test fun `keys that are not the app's are not kept`() {
        store.set("boshqa", "x"); store.set("bitik.", "x"); store.set("bitik.a b", "x"); store.set("bitik." + "a".repeat(61), "x")
        snapshot("boshqa" to "x", "bitik.lang" to "uz")
        check("bitik.lang" to "uz")
    }

    @Test fun `a failure is counted and reported by place, and the next call works`() {
        store.set("bitik.lang", "uz")
        store.snapshot("{broken", "[]"); store.snapshot("{}", "nothing")
        assertEquals(listOf("snapshot java.lang.IllegalArgumentException", "snapshot java.lang.IllegalArgumentException"), failed)
        assertEquals("uz", store.text("bitik.lang"), "a broken snapshot must delete nothing")
        // one value of the wrong type does not keep the others from being taken over
        store.snapshot("""{"bitik.night":5,"bitik.lang":"ru"}""", "[]")
        assertEquals("snapshot.key java.lang.IllegalArgumentException", failed.last())
        assertEquals("ru", store.text("bitik.lang"))
        assertEquals(3, store.state()!!.failures)
    }

    @Test fun `a database that cannot be opened never throws, and works once it can`() {
        var broken = true
        val s = MirrorStore({ if (broken) throw NoClassDefFoundError("x") else db }, { now }) { place, _ -> failed += place; error("the report fails too") }
        s.snapshot("{}", "[]"); s.set("bitik.lang", "uz"); s.remove("bitik.lang")
        assertNull(s.state())
        assertEquals(listOf("snapshot", "set", "remove", "state"), failed)
        broken = false
        s.set("bitik.lang", "uz")
        assertEquals("uz", s.text("bitik.lang"))
        assertEquals(4, s.state()!!.failures)
    }
}
