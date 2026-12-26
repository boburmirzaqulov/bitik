package uz.bitik.data

import androidx.room.useWriterConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import uz.bitik.data.Pocket.Companion.fav
import uz.bitik.data.Pocket.Companion.list
import uz.bitik.data.Pocket.Companion.page
import uz.bitik.rules.NAME_MAX
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The store as the source of the user's lists: what must never happen is that a record disappears, whatever happens to the process, the disk or the files. */
class LibraryStoreTest {
    private val root: File = File.createTempFile("bitik", "store").also { it.delete(); it.mkdirs() }
    private var opened: BitikDatabase? = null
    private lateinit var p: Pocket
    private val all = arrayOf(WebKeys.RECENT to Samples.RECENT, WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.POSITIONS to Samples.POSITIONS,
        WebKeys.THUMBNAILS to Samples.THUMBNAILS, "bitik.lang" to "uz", "bitik.night" to "1")
    private val full: Map<String, String?> = WebKeys.ALL.associateWith { all.toMap()[it] }

    private fun pocket(name: String = "p") = Pocket(File(root, name).also { it.mkdirs() }, ::TestPlainFile) { file -> testDatabase(file).also { opened = it } }
    @Before fun start() { p = pocket().start() }
    @After fun clean() { p.kill(); root.deleteRecursively() }

    /** Moved, and everything on the disk. */
    private fun settled(vararg values: Pair<String, String> = all): Pocket { assertNotNull(p.store.move(page(*values))); p.run(60_000); return p }

    /** What 3.12.x leaves: its mirror wrote the same file. */
    private fun mirrored(at: Long, vararg values: Pair<String, String>, then: (MirrorStore) -> Unit = {}) {
        p.kill()
        val db = testDatabase(p.main)
        val mirror = MirrorStore({ db }, { at }) { place, e -> error("$place $e") }
        mirror.snapshot(values.joinToString(",", "{", "}") { JsonText.quote(it.first) + ":" + JsonText.quote(it.second) })
        then(mirror)
        db.close()
    }

    private fun uris(text: String?) = JsonText.readable(text.orEmpty(), '[').map { JsonText.string(JsonText.fields(it.raw)!!["uri"])!! }.toSet()
    private fun records(text: String?): Set<String> = (JsonText.readable(text.orEmpty(), '[') + JsonText.readable(text.orEmpty(), '{')).mapTo(HashSet()) { it.name + it.raw }

    // ---------------------------------------------------------------- the move

    @Test fun `the first page makes the store the source, and it stays so`() {
        assertFalse(p.moved(), "nothing is known yet, and that is not empty")
        assertNull(p.store.move(null)); assertFalse(p.moved(), "a page that could not read its storage has not spoken")
        settled()
        assertEquals(full, p.texts())
        for (lost in listOf<File?>(null, p.second, p.main)) {
            p.kill(); lost?.delete()
            p.start()
            assertTrue(p.moved()); assertEquals(full, p.texts(), "without ${lost?.name}")
            p.run(60_000)
            assertTrue(p.main.exists() && p.second.exists())
        }
        p.start()
        assertEquals(emptyList(), p.failed)
        assertTrue(p.store.mayPrune(), "everything was found as it should be")
        assertEquals(p.store.library.value.values, p.store.move(page("bitik.lang" to "ru")), "a page that knows of no revision only listens")
        val l = p.store.library.value
        assertEquals("uz", l.setting(WebSetting.LANGUAGE)); assertEquals(uris(Samples.FAVOURITES), l.favourites.map { it.uri }.toSet())
        assertTrue(l.recentFiles.isNotEmpty()); assertEquals(6, l.readingPositions["Hisobot 2026.PDF|123456"]?.page); assertEquals(2, l.thumbnails.size)
    }

    @Test fun `the copy of 3_12 and the page are merged, and its last good list and the page's damaged one lend what is missing`() {
        val f = List(6) { fav("$it", 100L + it) }
        mirrored(5, WebKeys.FAVOURITES to list(f[1], f[2], f[4]), "bitik.lang" to "ru") { it.set(WebKeys.FAVOURITES, list(f[1])); it.set(WebKeys.FAVOURITES, "[{"); it.set(WebKeys.FAVOURITES, list(f[0])) }
        p.start()
        assertFalse(p.moved()); assertEquals(list(f[0]), p.text(WebKeys.FAVOURITES))
        val answer = assertNotNull(p.store.move(page(WebKeys.FAVOURITES to list(f[2], f[0])), mapOf(WebKeys.FAVOURITES to "[" + f[5] + "," + f[3] + ",{\"uri\":\"content://6")))
        assertEquals(List(6) { "content://$it" }.toSet() - "content://4" - "content://2" + "content://2", uris(answer[WebKeys.FAVOURITES]!!.text) - "content://4")
        assertEquals("ru", answer["bitik.lang"]!!.text)
        assertFalse(p.store.mayPrune())
        p.start()
        assertTrue(p.moved()); assertEquals(answer, p.store.library.value.values)
        p.store.move(null)
        val db = testDatabase(p.main); assertNull(db.mirror().load(WebKeys.FAVOURITES + StoreFiles.BESIDE), "used up"); db.close()
    }

    @Test fun `what was done before the page spoke holds, also after a restart`() {
        val (a, b, c) = List(3) { fav("$it", 100L + it) }
        mirrored(5, WebKeys.FAVOURITES to list(c, b, a), WebKeys.RECENT to list(c, b, a))
        p.start()
        p.set(WebKeys.FAVOURITES, list(c, fav("1", 101, "Yangi nom"))); p.set(WebKeys.RECENT, list(b))
        assertFalse(p.store.removeCopy("content://9/x") { error("deleted") }, "nothing is deleted before the lists are certain")
        p.run(); p.start()
        assertFalse(p.moved()); assertEquals(list(b), p.text(WebKeys.RECENT))
        p.store.move(page(WebKeys.FAVOURITES to list(c, fav("1", 101, "Eski nom"), a), WebKeys.RECENT to list(c, b, a)))
        assertEquals(list(c, fav("1", 101, "Yangi nom")), p.text(WebKeys.FAVOURITES)); assertEquals(list(b), p.text(WebKeys.RECENT))
    }

    @Test fun `an older version that wrote since is asked about first, not taken for damage`() {
        settled(WebKeys.FAVOURITES to list(fav("a", 1), fav("b", 2)), "bitik.lang" to "uz")
        val c = fav("c", 3)
        mirrored(77, WebKeys.FAVOURITES to list(c, fav("a", 1), fav("b", 2)), "bitik.lang" to "ru")
        p.start()
        assertFalse(p.moved()); assertEquals(setOf("content://a", "content://b", "content://c"), uris(p.text(WebKeys.FAVOURITES)))
        val was = p.store.library.value.values
        val answer = p.store.move(page(WebKeys.FAVOURITES to list(c, fav("a", 1), fav("b", 2)), "bitik.lang" to "ru"))!!
        assertEquals("ru", answer["bitik.lang"]!!.text); assertEquals(list(c, fav("a", 1), fav("b", 2)), answer[WebKeys.FAVOURITES]!!.text)
        assertTrue(answer.all { (key, v) -> v.revision > was[key]!!.revision })
        assertFalse(p.store.mayPrune())
        p.start(); assertTrue(p.moved()); assertEquals(answer, p.store.library.value.values)
    }

    @Test fun `what a page had and nobody can read is put away for a month, the rest of it is taken`() {
        val key = WebKeys.FAVOURITES; val text = "[" + fav("a", 1) + ",null,{\"nom\":1}]"; val day = 24 * 3600 * 1000L
        p.store.move(page(key to text, WebKeys.RECENT to Samples.RECENT), mapOf(WebKeys.RECENT to "[{\"uri\":", key to "[")); p.run(60_000)
        assertEquals(list(fav("a", 1)), p.text(key))
        fun away() = WebKeys.KEPT.mapNotNull { k -> opened!!.mirror().load(k + StoreFiles.UNREAD)?.let { k to it.original() } }.toMap()
        assertEquals(mapOf(key to text, WebKeys.RECENT to "[{\"uri\":"), away(), "of two the longer one; the places were whole")
        p.now += 29 * day; p.start(); p.set("bitik.night", "0"); p.run(); assertEquals(2, away().size, "no other writing takes it away")
        p.now += 2 * day; p.start().run(); assertEquals(emptyMap(), away()); assertEquals(emptyList(), p.failed)
        p.now += 90 * day; p.start().run(); assertTrue(p.moved()); assertEquals(list(fav("a", 1)), p.text(key))
    }

    @Test fun `which copies are still needed is told only when the lists are certain, and a record that is not shown counts`() {
        val nameless = """{"id":"n","uri":"content://uz.bitik.muharrir.fav/n1/x.pdf","t":5}"""
        p.store.move(page(WebKeys.FAVOURITES to list(nameless), WebKeys.GONE to """["g1"]"""))
        assertNull(p.store.namedCopies(), "not in the session of the move"); p.run(60_000); p.start()
        assertTrue(p.store.library.value.favourites.isEmpty())
        val named = assertNotNull(p.store.namedCopies()); assertTrue("/n1/" in named && "/g1/" in named)
        assertFalse(p.store.removeCopy("content://uz.bitik.muharrir.fav/n1/x") { error("deleted") }); var done = false
        assertTrue(p.store.removeCopy("content://uz.bitik.muharrir.fav/g1/x") { done = true }); assertTrue(done)
    }

    @Test fun `Diagnostika compares what is shown with both files`() {
        assertNull(p.store.check(), "nothing to compare yet")
        settled()
        fun check(differ: Int) = p.store.check()!!.also { assertEquals(differ, it.differ) }
        val counted = check(0).here; assertEquals(counted, check(0).copy); assertTrue(counted.favourites > 0 && counted.recent > 0 && counted.places > 0); assertEquals(3, counted.other, "two settings and the pictures"); assertEquals(0, check(0).failures)
        p.set("bitik.lang", "ru"); check(0)          // what waits is written first
        sql(p.main, "DELETE FROM web_value WHERE `key`='bitik.lang'"); check(1).also { assertEquals(it.here.other - 1, it.copy.other, "the file that lacks something is the one that is shown") }
        p.second.writeText(p.second.readText().lines().filterNot { it.startsWith(WebKeys.FAVOURITES) }.joinToString("\n")); check(2).also { assertEquals(0, it.copy.favourites); assertEquals(counted, it.here) }
        p.onStep = { if (it == "begin") throw IOException("full") }; p.set("bitik.night", "0"); assertTrue(check(2).failures > 0)
    }

    @Test fun `a move that cannot be written has not happened`() {
        mirrored(5, *all)
        for (stage in listOf("begin", "change", "commit")) {
            p.onStep = {}; p.start()
            p.onStep = { if (it == stage) throw IOException("Error code: 13, message: full") }
            assertNull(p.store.move(page("bitik.lang" to "ru"))); assertFalse(p.moved()); assertEquals("uz", p.text("bitik.lang"))
            p.start(); assertFalse(p.moved()); assertEquals(full, p.texts())
        }
        p.onStep = {}
        assertNotNull(p.store.move(page())); assertTrue(p.moved())
    }

    @Test fun `two pages at once, and what the page has that both files lost`() {
        val answers = java.util.Collections.synchronizedList(ArrayList<Map<String, Value>?>())
        List(2) { i -> thread { answers += p.store.move(page(WebKeys.FAVOURITES to list(fav("$i", 1L + i)))) } }.forEach { it.join() }
        assertEquals(answers[0], answers[1]); assertEquals(1, uris(p.text(WebKeys.FAVOURITES)).size, "the second one gets the store that is ready")
        val v = p.store.library.value.values
        val key = WebKeys.FAVOURITES
        assertEquals(v, p.store.move(mapOf(key to Value(v[key]!!.revision - 1, list(fav("eski", 9))))), "behind")
        assertTrue("content://yangi" in uris(p.store.move(mapOf(key to Value(v[key]!!.revision, list(fav("yangi", 9)))))!![key]!!.text), "as new, and different")
        val more = p.store.move(mapOf(key to Value(50, list(fav("keyingi", 10))), "bitik.lang" to Value(9, "kaa")))!!
        assertEquals(3, uris(more[key]!!.text).size); assertEquals(51, more[key]!!.revision); assertEquals("kaa", more["bitik.lang"]!!.text)
        p.run(); p.start(); assertEquals(more, p.store.library.value.values)
        val q = pocket("empty").start(); assertEquals(41, q.store.move(mapOf("bitik.lang" to Value(40, "uz")))!!["bitik.lang"]!!.revision, "above all that the page may still have on its disk"); q.kill()
    }

    // ---------------------------------------------------------------- what is taken

    @Test fun `a text that cannot be read is refused and changes nothing`() {
        settled()
        for (key in WebKeys.KEPT + WebKeys.THUMBNAILS) for (bad in listOf("", "null", "[{", "5", if (key == WebKeys.RECENT || key == WebKeys.FAVOURITES) "{}" else "[]", if (key == WebKeys.RECENT || key == WebKeys.FAVOURITES) """[{"name":"a"}]""" else """{"a|1":5}"""))
            assertNull(p.store.change(key, null, bad), "$key $bad")
        assertNull(p.store.change("bitik.doc.v1", null, "x")); assertNull(p.store.change("bitik.lang", null, "x".repeat(LibraryStore.MAX_LENGTH + 1)))
        assertEquals(full, p.texts())
        assertEquals(1, uris(p.store.change(WebKeys.FAVOURITES, Samples.FAVOURITES.dropLast(1), list(fav("yangi", 5)))!!.text).count { it == "content://yangi" })
        assertTrue(uris(p.text(WebKeys.FAVOURITES)).containsAll(uris(Samples.FAVOURITES)), "what was read is not known, so nothing was removed")
    }

    @Test fun `names are cut, long lists are held, and what no row can hold is in the second file`() {
        val long = "x".repeat(2_000_000) + ".pdf"
        settled(WebKeys.RECENT to list(fav("a", 1, name = long)))
        p.set(WebKeys.FAVOURITES, list(*Array(4900) { fav("$it", it.toLong(), "Şartnoma ".repeat(60)) }))
        p.set(WebKeys.RECENT, list(fav("b", 2, name = long), fav("a", 1)))
        for (r in p.store.library.value.recentFiles) { assertTrue(r.name.length <= NAME_MAX); assertTrue(r.name.endsWith(".pdf")) }
        val huge = """{"a|1":{"t":1,"a":"${"ş".repeat(700_000)}"}}"""
        p.set(WebKeys.POSITIONS, huge)
        val was = p.store.library.value.values
        p.run(60_000); assertEquals(emptyList(), p.failed)
        p.start(); assertTrue(p.moved()); assertEquals(was, p.store.library.value.values)
        val db = testDatabase(p.main); assertNull(db.mirror().load(WebKeys.POSITIONS), "a phone could not read such a row, nor then anything else"); db.close()
        // a damaged database does not stay aside because the new one lacks this too
        p.kill(); p.main.writeBytes(ByteArray(4096) { 7 }); p.start(); p.run(60_000); assertFalse(p.aside.exists()); assertEquals(was, p.store.library.value.values)
        // once it is short again the database has it, and nothing of the old one comes back
        p.set(WebKeys.POSITIONS, """{"b|1":{"t":2}}"""); p.run(); p.start()
        assertEquals("""{"b|1":{"t":2}}""", p.text(WebKeys.POSITIONS))
    }

    @Test fun `the place and the picture of a file with a cut name are found again`() {
        val long = "x".repeat(3000) + ".pdf"; val cut = "x".repeat(NAME_MAX - 4) + ".pdf"; val arc = "y".repeat(1500) + ".tar"
        val inside = "papka " + "z".repeat(1200) + ".txt"
        p.store.move(page(WebKeys.RECENT to list(fav("a", 1, name = long)), WebKeys.POSITIONS to """{"$long|100":{"t":5},"$arc/$inside|7":{"t":6},"qisqa.pdf|1":{"t":7}}""", WebKeys.THUMBNAILS to """{"$long|100":{"id":"0a","t":5}}"""))
        val name = p.store.library.value.recentFiles.single().name; assertEquals(cut, name)
        assertEquals(listOf("$name|100", "y".repeat(NAME_MAX - 4) + ".tar/$inside|7", "qisqa.pdf|1"), JsonText.fields(p.text(WebKeys.POSITIONS)!!)!!.keys.toList())
        assertEquals(setOf("$name|100"), JsonText.fields(p.text(WebKeys.THUMBNAILS)!!)!!.keys)
        // a page that still has the long one changes it, and takes it away
        val was = """{"$long|100":{"t":5}}"""
        assertEquals("""{"t":9}""", JsonText.fields(p.store.change(WebKeys.POSITIONS, was, """{"$long|100":{"t":9}}""")!!.text!!)!!["$name|100"])
    }

    @Test fun `an address that is twice in a list is there once`() {
        val twice = list(fav("a", 5), fav("b", 4), fav("a", 3))
        assertEquals(list(fav("a", 5), fav("b", 4)), p.store.move(page(WebKeys.FAVOURITES to twice))!![WebKeys.FAVOURITES]!!.text)
        assertEquals(list(fav("c", 6), fav("a", 5), fav("b", 4)), p.store.change(WebKeys.FAVOURITES, list(fav("a", 5), fav("b", 4)), list(fav("c", 6), fav("a", 5), fav("b", 4), fav("a", 3)))!!.text)
    }

    @Test fun `a private copy is deleted only when no favourite refers to it`() {
        val own = "uz.bitik.muharrir.fav/0a/hisobot.pdf"
        settled(WebKeys.FAVOURITES to list(fav(own, 1)))
        p.start()
        assertTrue(p.store.mayPrune())
        assertFalse(p.store.removeCopy("content://$own") { error("deleted") })
        p.set(WebKeys.FAVOURITES, "[]")
        assertFalse(p.store.removeCopy("content://$own") { error("deleted") }, "killed now, the favourite would come back without its file")
        p.run()
        var deleted = 0
        assertTrue(p.store.removeCopy("content://$own") { deleted++ }); assertEquals(1, deleted)
        p.onStep = { throw IOException("x") }; p.set("bitik.lang", "ru"); p.run()
        assertFalse(p.store.mayPrune(), "something could not be written")
    }

    @Test fun `a doubtful copy lends records, never a setting or another version`() {
        val good = mapOf(WebKeys.FAVOURITES to list(fav("a", 1)), WebKeys.POSITIONS to """{"a|1":{"t":1}}""")
        val doubtful = mapOf(WebKeys.FAVOURITES to list(fav("b", 9), fav("a", 5, "x")), WebKeys.POSITIONS to """{"a|1":{"t":7},"b|1":{"t":0}}""", WebKeys.RECENT to "[]", "bitik.lang" to """{"ru":{}}""")
        assertEquals(mapOf(WebKeys.FAVOURITES to list(fav("b", 9), fav("a", 1)), WebKeys.POSITIONS to """{"b|1":{"t":0},"a|1":{"t":1}}"""), Records.withMissing(good, doubtful, p.now))
    }

    // ---------------------------------------------------------------- killed

    /** Files of a process that is killed before every single stage of writing: from its move on, through a damaged database, to the last file. */
    @Test fun `killed at any stage, nothing that was on the disk is lost`() {
        class Moment(val stage: String, val at: Pocket, val sure: Map<String, Value>, val last: Map<String, Value>, val hasMoved: Boolean, val inMove: Boolean)
        val moments = ArrayList<Moment>()
        val history = HashMap<Pair<String, Long>, String?>()          // every text a key ever had
        var sure: Map<String, Value> = emptyMap()
        var writing = ""
        var movedOnDisk = false
        fun remember() = p.store.library.value.values.forEach { (key, v) -> history[key to v.revision] = v.text }
        mirrored(5, *all)
        var whole: String? = null          // the second file as it was last finished
        val watch: (String) -> Unit = { stage ->
            if (stage == "renamed") whole = p.second.readText() else assertEquals(whole, if (p.second.exists()) p.second.readText() else null, "$stage: the file that counts is not written in place")
            if (stage == "committed" && writing != "move") sure = sure + (writing to p.store.library.value.values.getValue(writing))
            if (stage == "renamed") sure = p.store.library.value.values
            if (stage == "committed" && writing == "move") movedOnDisk = true
            if (stage != "open") moments += Moment("${moments.size} $stage", p.copy(File(root, "k${moments.size}")), sure, p.store.library.value.values.ifEmpty { sure }, movedOnDisk, writing == "move")
        }
        p.start(); p.onStep = watch
        writing = "move"
        assertNotNull(p.store.move(page(*all))); sure = p.store.library.value.values; remember()
        fun set(key: String, text: String?) { writing = key; p.set(key, text); remember(); p.run() }
        set("bitik.lang", "ru"); set(WebKeys.FAVOURITES, list(fav("a", 1), fav("b", 2))); p.run(2500)
        set("bitik.lang", null); set(WebKeys.POSITIONS, """{"x|1":{"t":5}}"""); set(WebKeys.FAVOURITES, list(fav("b", 2))); set(WebKeys.RECENT, null); p.run(2500)
        set("bitik.theme", "dark")          // only in the database, which breaks now
        p.kill(); p.main.writeBytes(ByteArray(8192) { 7 }); File(p.main.path + "-wal").delete()
        val last = p.store.library.value.values.toMutableMap().also { it["bitik.theme"] = Value(1, null) }
        sure = last
        p.start(); p.onStep = watch; assertEquals<Map<String, Value>>(last, p.store.library.value.values)
        p.run(60_000); assertFalse(p.aside.exists())
        assertTrue(moments.map { it.stage.substringAfter(' ') }.toSet().containsAll(listOf("begin", "change", "commit", "committed", "new", "line", "sync", "rename", "renamed", "aside-wal", "aside-shm", "aside")), "every stage was seen")
        for (m in moments) {
            m.at.start()
            assertEquals(m.hasMoved, m.at.moved(), m.stage)
            if (m.hasMoved && !m.inMove) for ((key, v) in m.at.store.library.value.values) {
                assertTrue(v.revision >= m.sure.getValue(key).revision, "${m.stage}: $key is older than what was on the disk")
                assertTrue(v.revision <= m.last.getValue(key).revision, m.stage); assertEquals(history[key to v.revision], v.text, "${m.stage} $key")
            } else assertEquals(full, m.at.texts(), m.stage)
            m.at.run(60_000); assertFalse(m.at.aside.exists(), m.stage)
            val then = m.at.store.library.value.values
            m.at.start(); assertEquals(then, m.at.store.library.value.values, m.stage); assertEquals(m.hasMoved, m.at.moved())
            m.at.kill()
        }
    }

    // ---------------------------------------------------------------- damaged

    private fun flip(file: File, random: Random) { val b = file.readBytes(); val i = random.nextInt(b.size); b[i] = (b[i].toInt() xor (1 shl random.nextInt(8))).toByte(); file.writeBytes(b) }

    @Test fun `a flipped bit in either file loses nothing, in both it is never silent`() {
        settled()
        p.set("bitik.theme", "dark"); p.set(WebKeys.FAVOURITES, Samples.FAVOURITES.dropLast(1) + "," + fav("oxirgi", 9) + "]"); p.run(); p.kill()
        val truth = p.texts()
        val seen = HashMap<String, Int>()
        repeat(500) { n ->
            val random = Random(n)
            val q = p.copy(File(root, "f"))
            // the last two changes are only in the database: a second file two seconds old
            val db = n % 3 != 1
            val both = n % 5 == 0
            if (n % 2 == 0) { q.start(); q.run(60_000); q.kill() }
            val fresh = n % 2 == 0
            if (db) flip(q.main, random)
            if (!db || both) repeat(if (both) 3 else 1) { flip(q.second, random) }
            q.start()
            val damagedDb = q.failed.any { it.startsWith("open") }
            assertEquals(damagedDb, q.aside.exists(), "seed $n ${q.failed}")
            seen.merge(if (damagedDb) "set aside" else if (q.store.mayPrune()) "harmless" else "healed", 1, Int::plus)
            for ((key, text) in truth) {
                val now = q.text(key)
                val newest = key == "bitik.theme" || key == WebKeys.FAVOURITES
                if (both && !q.moved()) { assertFalse(q.store.mayPrune()); continue }
                if (both || newest && !fresh && db) continue          // the newest is only in the damaged file: looked at below
                if (!db) assertEquals(text, now, "seed $n $key")
                else if (key in WebSetting.entries.map { it.key }) assertEquals(text, now, "seed $n $key")
                else assertTrue(records(now).containsAll(records(text)), "seed $n $key lost something")
            }
            if (!both) { assertTrue(q.moved(), "seed $n"); assertTrue(uris(q.text(WebKeys.FAVOURITES)).containsAll(uris(Samples.FAVOURITES)), "seed $n") }
            val then = q.store.library.value
            q.run(60_000); q.start()
            assertEquals(then.values, q.store.library.value.values, "seed $n: it stays healed"); assertEquals(then.moved, q.moved())
            q.kill()
        }
        println("flipped bits: $seen")
        assertTrue(seen.getValue("healed") > 50)
    }

    @Test fun `a damaged database goes aside with its log, and the newest rows come from there`() {
        settled(); p.start()          // closed once: all of it is in the file itself, and the log is empty
        val second = p.second.readBytes()
        p.set(WebKeys.FAVOURITES, list(fav("oxirgi", 9), fav("a", 1))); p.run()
        val q = p.copy(File(root, "q"))          // killed: the last change is in the log
        assertTrue(File(q.main.path + "-wal").length() > 0); assertEquals(second.toList(), q.second.readBytes().toList())
        // the table of the pictures is broken: what is asked of it fails, the rest can be read
        breakPictures(q, pageOf("thumbnail", p.main))
        val kept = q.copy(File(root, "kept"))
        val killed = ArrayList<Pocket>()
        q.onStep = { if (it.startsWith("aside")) killed += q.copy(File(root, "while${killed.size}")) }
        q.start()
        q.onStep = {}
        assertEquals(4, killed.size)
        for (k in killed) { k.start(); assertTrue(k.moved()); assertTrue("content://oxirgi" in uris(k.text(WebKeys.FAVOURITES)), "killed while it was set aside"); k.kill() }
        assertTrue(q.failed.first().startsWith("open"), q.failed.toString())
        assertTrue(q.moved()); assertTrue(q.aside.list()!!.contains("bitik.db"))
        assertEquals(list(fav("oxirgi", 9), fav("a", 1)), q.text(WebKeys.FAVOURITES), "with its digest, so what was removed stays removed"); assertEquals(Samples.THUMBNAILS, q.text(WebKeys.THUMBNAILS))
        // the new one cannot be written for now: the old one stays a source
        q.onStep = { if (it == "begin") throw IOException("Error code: 13") }
        q.run(1000); q.start(); assertTrue("content://oxirgi" in uris(q.text(WebKeys.FAVOURITES))); assertTrue(q.aside.exists())
        q.kill(); q.main.writeBytes(ByteArray(4096) { 7 }); q.start(); assertTrue("content://oxirgi" in uris(q.text(WebKeys.FAVOURITES)), "the new one broke as well")
        q.onStep = {}; q.run(60_000); assertFalse(q.aside.exists()); q.start(); assertEquals(emptyList(), q.failed); assertTrue("content://oxirgi" in uris(q.text(WebKeys.FAVOURITES)))
        q.kill()
        // no second file and a broken table: what can be read is shown, but it is not certain and a page has to speak
        kept.second.delete(); kept.start()
        assertFalse(kept.moved()); assertTrue("content://oxirgi" in uris(kept.text(WebKeys.FAVOURITES)))
        kept.run(60_000); assertTrue(kept.aside.exists(), "there is no second file before the page has spoken"); kept.start(); assertFalse(kept.moved(), "still not"); assertTrue("content://oxirgi" in uris(kept.text(WebKeys.FAVOURITES)))
        kept.set(WebKeys.FAVOURITES, list(fav("a", 1))); kept.run(60_000); kept.start(); assertEquals(list(fav("a", 1)), kept.text(WebKeys.FAVOURITES), "removed, and no old file brings it back")
        val r = kept.copy(File(root, "fuller")); kept.kill(); sql(r.main, "DELETE FROM web_value WHERE `key`='bitik.lang'", "UPDATE room_master_table SET identity_hash='x'")
        r.start(); assertTrue(r.failed.first().startsWith("open")); assertEquals(list(fav("a", 1)), r.text(WebKeys.FAVOURITES), "the file set aside earlier is the fuller one and stays, this list is newer than its own"); assertEquals("uz", r.text("bitik.lang")); r.kill()
        kept.start()
        assertEquals(Samples.THUMBNAILS, kept.store.move(page(*all))!![WebKeys.THUMBNAILS]!!.text)
        kept.run(60_000); assertFalse(kept.aside.exists()); assertTrue(File(kept.asideKept, "bitik.db").exists(), "the pictures in it could not be read, and nobody had them")
        val day = 24 * 3600 * 1000L
        kept.now += 29 * day; kept.start().run(); assertTrue(File(kept.asideKept, "bitik.db").exists(), "a month in which somebody may look at it")
        kept.now += 2 * day; kept.start(); assertTrue(kept.asideKept.exists(), "not while the page waits for the lists"); kept.run(); assertFalse(kept.asideKept.exists(), "it holds file names"); assertTrue(kept.moved()); kept.kill()
        assertFalse(q.asideKept.exists(), "here the second file had them")
    }

    private fun sql(file: File, vararg statements: String): Long? {
        val db = testDatabase(file)
        try { return runBlocking { db.useWriterConnection { c -> statements.map { x -> c.usePrepared(x) { if (it.step()) it.getLong(0) else null } }.last() } } } finally { db.close() }
    }
    private fun pageOf(table: String, file: File) = sql(file, "SELECT rootpage FROM sqlite_master WHERE name='$table'")!!
    private fun breakPictures(q: Pocket, page: Long) = q.main.writeBytes(q.main.readBytes().also { b -> for (i in 0 until 4096) b[((page - 1) * 4096).toInt() + i] = 0x55 })

    @Test fun `what is whole in the file set aside counts in full, and the file stays until both others have everything`() {
        val (a, b, c) = List(3) { fav("$it", 100L + it) }
        settled(WebKeys.FAVOURITES to list(c, b, a), WebKeys.POSITIONS to """{"a|1":{"t":1,"y":0.1}}""", WebKeys.THUMBNAILS to Samples.THUMBNAILS)
        p.onStep = { if (it == "new") throw IOException("full") }          // the second file cannot be written for days
        val now = mapOf(WebKeys.FAVOURITES to list(c, fav("1", 101, "Yangi nom")), WebKeys.POSITIONS to """{"a|1":{"t":9,"y":0.9}}""")
        for ((key, text) in now) p.set(key, text)
        p.run(600_000); p.kill(); breakPictures(p, pageOf("thumbnail", p.main))
        fun check() { assertTrue(p.moved()); for ((key, text) in now) assertEquals(text, p.text(key)); assertEquals(Samples.THUMBNAILS, p.text(WebKeys.THUMBNAILS)) }
        p.start(); assertTrue(p.failed.first().startsWith("open"), p.failed.toString()); check()
        p.run(600_000); assertTrue(p.aside.exists(), "only the new database has it, and that perhaps not yet on the disk")
        p.start(); check(); p.onStep = {}
        p.run(1000); assertTrue(p.aside.exists()); p.run(60_000); assertFalse(p.aside.exists())
        for (lost in listOf(p.main, p.second)) { p.kill(); lost.delete(); p.start(); check(); p.run(60_000) }
    }

    @Test fun `a file whose tables are not ours goes aside, lends all it has, and a newer app's file is kept`() {
        val newest = list(fav("oxirgi", 9), fav("a", 1))
        fun renamed(from: String, to: String) = arrayOf("PRAGMA writable_schema=1", "UPDATE sqlite_master SET sql=replace(sql,'`$from`','`$to`') WHERE name='favourite'")
        for ((what, damage) in listOf("a column" to renamed("titleFold", "titleFnld"), "a table" to arrayOf("ALTER TABLE thumbnail RENAME TO thumbnails"), "the mark" to arrayOf("UPDATE room_master_table SET identity_hash='x'"),
            "no mark" to arrayOf("DELETE FROM room_master_table"), "the mark's table" to arrayOf("ALTER TABLE room_master_table RENAME COLUMN identity_hash TO x"), "version 3" to arrayOf("PRAGMA user_version=3"), "version -5" to arrayOf("PRAGMA user_version=-5"))) {
            val q = pocket("foreign $what").start(); q.store.move(page(*all)); q.run(60_000)
            q.set(WebKeys.FAVOURITES, newest); q.run(); q.kill()          // nowhere else
            sql(q.main, *damage)
            q.start(); assertTrue(q.failed.first().startsWith("open"), "$what ${q.failed}")
            val pictures = if (what == "a table") Samples.THUMBNAILS else full[WebKeys.THUMBNAILS]
            fun check() { assertTrue(q.moved(), what); assertEquals(full + (WebKeys.FAVOURITES to newest) + (WebKeys.THUMBNAILS to pictures), q.texts(), what) }
            check(); q.run(60_000); assertFalse(q.aside.exists(), what)
            assertEquals(what == "version 3", q.asideKept.exists(), what)
            for (lost in listOf(q.second, q.main)) { q.kill(); lost.delete(); q.start(); check(); assertEquals(emptyList(), q.failed, what); q.run(60_000) }
            if (what == "version 3") assertEquals(listOf(listOf<String?>("3")), TestPlainFile(File(q.asideKept, "bitik.db")).use { it.rows("PRAGMA user_version") })
            q.kill()
        }
    }

    @Test fun `a whole file that Room cannot use now is left alone, whatever the exception`() {
        settled(); p.set("bitik.night", "0"); p.run(); p.kill()
        p.onStep = { if (it == "open") throw IllegalStateException("Cannot access database on the main thread since it may potentially lock the UI for a long period of time.") }
        p.start(); p.run(60_000); assertTrue(p.moved()); assertFalse(p.aside.exists()); assertEquals(full, p.texts())
        p.onStep = {}; p.run(60_000); assertEquals(full + ("bitik.night" to "0"), p.texts())
        // not foreign either: one that is only being made, and one that Room finishes by itself
        fun foreign(name: String, vararg damage: String): Boolean { val f = File(root, name); if (damage.isNotEmpty()) { p.main.copyTo(f); sql(f, *damage) } else empty(f); return StoreFiles(f, File(root, "-"), File(root, "--"), ::testDatabase, ::TestPlainFile).isForeign() }
        p.start(); p.kill()
        assertFalse(foreign("empty")); assertFalse(foreign("version 0", "PRAGMA user_version=0")); assertFalse(foreign("no table of Room's", "DROP TABLE room_master_table"))
        assertTrue(foreign("version 0, a table missing", "DROP TABLE thumbnail", "PRAGMA user_version=0"))
        assertFalse(StoreFiles(File(root, "none"), File(root, "-"), File(root, "--"), ::testDatabase, ::TestPlainFile).isForeign())
    }
    private fun empty(f: File) = f.writeBytes(ByteArray(0))

    @Test fun `the file set aside is read without Room to the letter, and what cannot be read is said to be so`() {
        val db = testDatabase(p.main)
        val mirror = MirrorStore({ db }, { 1 }) { place, e -> error("$place $e") }
        val f = StoreFiles(p.main, p.second, p.aside, ::testDatabase, ::TestPlainFile)
        val positions = """{"a'|1":{"t":3},"b|1":{"t":2}}"""          // the first one written last
        mirror.set(WebKeys.POSITIONS, """{"a'|1":{"t":1},"b|1":{"t":2}}"""); mirror.set(WebKeys.POSITIONS, positions)
        db.close(); p.kill()
        for (text in Samples.ODD + Samples.RECENT) {
            val d = testDatabase(p.main); MirrorStore({ d }, { 1 }) { place, e -> error("$place $e") }.let { it.set(WebKeys.RECENT, text); it.set("bitik.read", text) }; d.close()
            f.setAside(); val read = f.readAside()!!.keys
            assertEquals(text, read[WebKeys.RECENT]!!.text); assertEquals(text, read["bitik.read"]!!.text); assertEquals(positions, read[WebKeys.POSITIONS]!!.text)
            assertTrue(read.values.all { it.isRead }); assertNull(read[WebKeys.FAVOURITES]!!.text)
            File(p.aside, p.main.name).renameTo(p.main); p.aside.deleteRecursively()
        }
        sql(p.main, "ALTER TABLE recent_file RENAME TO x"); f.setAside()
        assertEquals(setOf(WebKeys.RECENT), f.readAside()!!.keys.filter { !it.value.isRead }.keys)
    }

    @Test fun `when the new database breaks too, the fuller of the two files set aside stays`() {
        settled(); p.start(); p.onStep = { if (it == "new") throw IOException("full") }
        p.set("bitik.night", "0"); p.run(); p.kill(); breakPictures(p, pageOf("thumbnail", p.main))
        p.start(); p.run(); assertTrue(p.aside.exists())
        p.set("bitik.lang", "ru"); p.set(WebKeys.FAVOURITES, list(fav("oxirgi", 9))); p.run(); p.kill()          // only in the new one
        breakPictures(p, pageOf("thumbnail", p.main))
        p.start(); assertTrue(p.moved())
        assertEquals(full + ("bitik.night" to "0") + ("bitik.lang" to "ru") + (WebKeys.FAVOURITES to list(fav("oxirgi", 9))), p.texts())
        p.onStep = {}; p.run(60_000); assertFalse(p.aside.exists()); p.second.delete(); p.start(); assertEquals("ru", p.text("bitik.lang"))
    }

    @Test fun `a key that a later version adds is empty, not lost, but only in a file that once had every key`() {
        settled(WebKeys.FAVOURITES to list(fav("a", 1)), "bitik.lang" to "uz"); p.start()
        fun forget(key: String) { sql(p.main, "DELETE FROM mirror_info WHERE name IN ('rev:$key','sum:$key')", "DELETE FROM web_value WHERE key='$key'"); p.second.writeText(p.second.readLines().filterNot { it.startsWith(key) }.joinToString("\n") + "\n") }
        p.kill(); forget("bitik.fullHint"); p.start()
        assertTrue(p.moved()); assertTrue(p.store.mayPrune()); assertNull(p.text("bitik.fullHint")); assertEquals("uz", p.text("bitik.lang"))
        p.set("bitik.fullHint", "1"); p.run(60_000); p.start(); assertEquals("1", p.text("bitik.fullHint"))
        // a database that was only being filled when the process died: what it lacks is lost, and the page is asked
        p.kill(); p.main.delete(); var written = 0
        p.onStep = { if (it == "begin" && written++ > 0) throw IOException("full") }
        p.start(); p.run(); p.kill(); p.onStep = {}
        val lacks = WebKeys.ALL.first { sql(p.main, "SELECT value FROM mirror_info WHERE name='rev:$it'") == null }
        assertEquals(1, sql(p.main, "SELECT count(*) FROM mirror_info WHERE name LIKE 'rev:%'"))
        p.second.writeText(p.second.readLines().filterNot { it.startsWith(lacks) }.joinToString("\n") + "\n")
        p.start(); assertFalse(p.moved())
    }

    @Test fun `a page that starts later does not wait for the disk`() {
        settled()
        val busy = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1)
        p.onStep = { if (it == "begin") { busy.countDown(); go.await(20, TimeUnit.SECONDS) } }
        p.set("bitik.lang", "ru")
        val writer = thread { p.run() }; busy.await()
        val page = Executors.newSingleThreadExecutor()
        try { assertEquals("ru", page.submit<String?> { p.store.move(page("bitik.lang" to "kaa"))!!["bitik.lang"]!!.text }.get(5, TimeUnit.SECONDS)) }
        finally { go.countDown(); writer.join(); page.shutdown() }
    }

    @Test fun `a damaged copy of what the second file has lends nothing, a damaged revision takes nothing`() {
        val (a, b, c) = List(3) { fav("$it", 100L + it) }
        settled(WebKeys.FAVOURITES to list(b, a)); p.start()
        val key = WebKeys.FAVOURITES
        val q = p.copy(File(root, "q")); sql(q.main, "UPDATE favourite SET json=replace(json,'content://1','content://q') WHERE ord=0")
        q.start(); assertTrue(q.moved()); assertEquals(list(b, a), q.text(key), "a file that never existed is not in the list"); assertFalse(q.store.mayPrune()); q.kill()
        p.set(key, list(c, b, a)); p.run(); p.kill()          // not in the second file
        sql(p.main, "UPDATE mirror_info SET value=1 WHERE name='rev:$key'")
        p.start(); assertEquals(setOf("content://0", "content://1", "content://2"), uris(p.text(key)))
    }

    @Test fun `a database that breaks while it is in use is written anew from the memory`() {
        settled()
        var broken = 1
        var lying = true
        p.onStep = {
            if (it == "commit" && broken-- > 0) throw IllegalStateException("Error code: 11, message: malformed")
            if (it == "committed" && lying) opened!!.mirror().putInfo(InfoRow("sum:bitik.lang", 1))
        }
        p.set("bitik.lang", "ru"); p.run()
        assertTrue(p.aside.exists(), "what was written is not what is read back")
        lying = false; p.set("bitik.lang", "kaa"); p.set("bitik.lang", "ru"); p.run(5000)
        assertFalse(p.aside.exists(), "written, read back, gone"); p.second.delete()
        p.start(); assertTrue(p.moved()); assertEquals(full + ("bitik.lang" to "ru"), p.texts())
    }

    @Test fun `only what SQLite calls damage is damage`() {
        fun e(m: String) = RuntimeException("x", IllegalStateException(m))
        for (m in listOf("Error code: 11, message: x", "file is not a database (code 26 SQLITE_NOTADB)", "malformed (code 11)", "Error code: 779, message: x")) assertTrue(isDamage(e(m)), m)
        for (m in listOf("Error code: 13, message: full", "disk I/O error (code 10)", "Error code: 14", "Error code: 5", "(code 3850)", "code 1", "")) assertFalse(isDamage(e(m)), m)
    }

    @Test fun `the callback that keeps a damaged file passes everything else on`() {
        val heard = ArrayList<String>()
        val room = object : SupportSQLiteOpenHelper.Callback(7) {
            override fun onConfigure(db: SupportSQLiteDatabase) { heard += "configure" }
            override fun onCreate(db: SupportSQLiteDatabase) { heard += "create" }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) { heard += "up $oldVersion $newVersion" }
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) { heard += "down $oldVersion $newVersion" }
            override fun onOpen(db: SupportSQLiteDatabase) { heard += "open" }
            override fun onCorruption(db: SupportSQLiteDatabase) { heard += "deleted" }
        }
        val db = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, _, _ -> null } as SupportSQLiteDatabase
        KeepingCallback(room).run { assertEquals(7, version); onConfigure(db); onCreate(db); onUpgrade(db, 1, 2); onDowngrade(db, 2, 1); onOpen(db); onCorruption(db) }
        assertEquals(listOf("configure", "create", "up 1 2", "down 2 1", "open"), heard)
    }

    // ---------------------------------------------------------------- the disk is full, or the database cannot be opened for a while

    private fun BitikDatabase.pages(max: Long?) = runBlocking { useWriterConnection { c ->
        val n = c.usePrepared("PRAGMA page_count") { it.step(); it.getLong(0) }
        c.usePrepared("PRAGMA max_page_count=${max ?: (n + 1)}") { it.step() }
    } }

    @Test fun `on a full disk the long list fails and the short one passes, and both are there later`() {
        settled(); p.start()
        val db = opened!!
        db.pages(null)
        val long = list(*Array(400) { fav("$it", it.toLong(), "nom ".repeat(100)) })
        p.set(WebKeys.FAVOURITES, long); p.run(); p.set("bitik.lang", "ru"); p.run()
        assertTrue(p.failed.any { it.startsWith("write") && "13" in it }, p.failed.toString()); assertFalse(p.store.mayPrune()); assertFalse(p.aside.exists(), "a full disk is no damage")
        val early = p.copy(File(root, "early")).start()          // the second file could not follow either
        assertTrue(early.moved()); assertEquals(full + ("bitik.lang" to "ru"), early.texts(), "the old list, whole, and the new setting"); early.kill()
        p.run(2500)
        val later = p.copy(File(root, "later")).start(); assertEquals(full + ("bitik.lang" to "ru") + (WebKeys.FAVOURITES to long), later.texts()); later.kill()
        db.pages(1_000_000); p.run(60_000); p.second.delete(); p.start()
        assertEquals(long, p.text(WebKeys.FAVOURITES))
    }

    @Test fun `a database that cannot be opened for a while is not touched, and nothing of either side is lost`() {
        val (a, b, c, d) = List(4) { fav("$it", 100L + it) }
        settled(WebKeys.FAVOURITES to list(c, b, a), "bitik.night" to "1")
        p.set(WebKeys.FAVOURITES, list(d, c, b, a)); p.set("bitik.night", "0"); p.run(); p.kill()          // not in the second file
        val before = p.copy(File(root, "again"))
        p.onStep = { if (it == "open") throw IOException("Error code: 14, message: unable to open") }
        p.start()
        assertTrue(p.moved()); assertEquals(list(c, b, a), p.text(WebKeys.FAVOURITES)); assertFalse(p.store.mayPrune())
        assertFalse(p.store.removeCopy("content://9/x") { error("deleted") }, "the database may know of a favourite with this copy")
        p.set(WebKeys.FAVOURITES, list(c, b, fav("0", 100, "nom"))); p.set(WebKeys.FAVOURITES, list(c, b)); p.set("bitik.lang", "ru"); p.run(5000)
        val killed = p.copy(File(root, "killed"))          // the second file is ahead of the database, and has not seen its last change
        p.onStep = {}; p.run(60_000)
        assertEquals(list(d, c, b), p.text(WebKeys.FAVOURITES), "a went here, d came there"); assertEquals("0", p.text("bitik.night")); assertEquals("ru", p.text("bitik.lang"))
        val was = p.store.library.value.values
        p.start(); assertEquals(was, p.store.library.value.values); assertEquals(emptyList(), p.failed)
        killed.start(); assertTrue(uris(killed.text(WebKeys.FAVOURITES)).containsAll(uris(list(b, c, d))), "the higher revision has not seen all"); assertEquals("ru", killed.text("bitik.lang")); killed.kill()
        // no second file either: nothing is known, and a page cannot move into nothing, not even if the file opens again right after it was asked for
        before.second.delete(); var times = 0
        before.onStep = { if (it == "open" && times++ < 2) throw IOException("Error code: 14") }
        before.start(); assertNull(before.store.move(page("bitik.lang" to "ru"))); before.kill()
        before.onStep = { if (it == "open") throw IOException("Error code: 14") }
        before.start(); assertFalse(before.moved()); assertNull(before.store.move(page("bitik.lang" to "ru")))
        before.set(WebKeys.FAVOURITES, list(fav("n", 200))); before.run(5000); assertFalse(before.second.exists())
        before.onStep = {}; before.run(60_000); assertTrue(before.moved()); assertEquals(list(fav("n", 200), d, c, b, a), before.text(WebKeys.FAVOURITES)); before.kill()
    }

    // ---------------------------------------------------------------- against a model

    /** Two pages with their own, often old, idea of the list and the native screen, killed now and then. The model is one map. */
    @Test fun `random work of two pages and the native screen equals a simple model`() {
        repeat(60) { seed ->
            val random = Random(seed)
            val q = pocket("m$seed").start()
            q.store.move(page())
            class Star(val t: Long, val title: String?)
            val model = LinkedHashMap<String, Star>()
            var lang: String? = null
            val views = MutableList<String?>(3) { null }
            fun view(i: Int) = LinkedHashMap<String, Star>().apply { JsonText.readable(views[i].orEmpty(), '[').forEach { val f = JsonText.fields(it.raw)!!; put(JsonText.string(f["uri"])!!.removePrefix("content://"), Star(JsonText.long(f["t"])!!, JsonText.string(f["title"]))) } }
            repeat(60) { step ->
                q.now += random.nextLong(1, 5000)
                val i = random.nextInt(3)
                if (i == 2 || random.nextInt(4) == 0) views[i] = q.text(WebKeys.FAVOURITES)          // the native screen always sees the state
                val mine = view(i)
                val uri = "u" + random.nextInt(12)
                when (random.nextInt(4)) {
                    0, 1 -> { val s = Star(q.now, null); val rest = LinkedHashMap(mine); mine.clear(); mine[uri] = s; rest.remove(uri); mine.putAll(rest); model[uri] = s }
                    2 -> { val s = mine.remove(uri); if (s != null && model[uri]?.t == s.t) model.remove(uri) }
                    else -> mine[uri]?.let { s -> val n = Star(s.t, "nom $step"); mine[uri] = n; if (model[uri]?.t == s.t) model[uri] = n }
                }
                val text = list(*mine.map { fav(it.key, it.value.t, it.value.title) }.toTypedArray())
                assertNotNull(q.store.change(WebKeys.FAVOURITES, views[i].orEmpty(), text)); views[i] = text
                if (random.nextInt(5) == 0) { lang = listOf("uz", "ru", null).random(random); q.store.change("bitik.lang", null, lang) }
                q.run(random.nextLong(0, 3000))
                if (random.nextInt(8) == 0) q.start()
                if (random.nextInt(20) == 0) { val lost = if (random.nextBoolean()) q.main.also { q.run(60_000) } else q.second; q.kill(); lost.delete(); q.start() }
                assertEquals(model.map { fav(it.key, it.value.t, it.value.title) }.toSet(), JsonText.readable(q.text(WebKeys.FAVOURITES).orEmpty(), '[').map { it.raw }.toSet(), "seed $seed step $step")
                assertEquals(lang, q.text("bitik.lang"))
            }
            q.kill()
        }
    }

    @Test fun `with a clock that jumps by years one page still gets exactly what it wrote`() {
        repeat(40) { seed ->
            val random = Random(seed)
            val q = pocket("c$seed").start()
            q.store.move(page())
            var mine = ""
            var stars = emptyList<Pair<String, Long>>()
            repeat(40) { step ->
                q.now = random.nextLong(0, 4_000_000_000_000)
                val uri = "u" + random.nextInt(10)
                stars = if (random.nextInt(3) == 0) stars.filter { it.first != uri } else listOf(uri to q.now) + stars.filter { it.first != uri }
                val text = list(*stars.map { fav(it.first, it.second) }.toTypedArray())
                assertEquals(text, q.store.change(WebKeys.FAVOURITES, mine, text)!!.text, "seed $seed step $step"); mine = text
                q.run(); if (random.nextInt(6) == 0) { q.start(); assertEquals(text, q.text(WebKeys.FAVOURITES)) }
            }
            q.kill()
        }
    }

    @Test fun `many threads, one real worker`() {
        val worker = Executors.newSingleThreadScheduledExecutor()
        val files = StoreFiles(File(root, "t.db"), File(root, "t.copy"), File(root, "t.aside"), ::testDatabase, ::TestPlainFile)
        val failed = java.util.Collections.synchronizedList(ArrayList<String>())
        val store = LibraryStore(files, { ms, work -> worker.schedule(work, ms / 100, TimeUnit.MILLISECONDS) }, { 1000 }) { place, e -> failed += "$place $e" }
        List(4) { i -> thread { store.move(page()); repeat(50) { n ->
            store.change(WebKeys.FAVOURITES, "", list(fav("$i-$n", 1000L + n))); store.change(WebKeys.POSITIONS, "", """{"$i|$n":{"t":$n}}""")
        } } }.forEach { it.join() }
        store.flush(); worker.shutdown(); assertTrue(worker.awaitTermination(60, TimeUnit.SECONDS))
        worker.shutdownNow(); files.close(); assertEquals(emptyList(), failed)
        val was = store.library.value.values
        assertEquals(200, uris(was[WebKeys.FAVOURITES]!!.text).size)
        val again = LibraryStore(StoreFiles(File(root, "t.db"), File(root, "none"), File(root, "t.aside"), ::testDatabase, ::TestPlainFile), { _, _ -> }, { 1000 }) { _, e -> throw e }
        again.load(); assertEquals(was, again.library.value.values)
    }
}
