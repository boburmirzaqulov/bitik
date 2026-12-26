package uz.bitik.data

import org.junit.After
import org.junit.Before
import org.junit.Test
import uz.bitik.data.Pocket.Companion.fav
import uz.bitik.data.Pocket.Companion.list
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What crosses the bridge, as texts, and how long a page may be kept waiting. */
class PageStoreTest {
    private val root: File = File.createTempFile("bitik", "pages").also { it.delete(); it.mkdirs() }
    private val line = Executors.newSingleThreadExecutor()
    private val other = Executors.newSingleThreadExecutor()
    private val p = Pocket(root, ::TestPlainFile, ::testDatabase)
    private var slow = false
    private val told = ArrayList<Map<String, Long>>()
    private lateinit var pages: PageStore
    @Before fun start() { p.start(); again() }
    @After fun clean() { line.shutdownNow(); other.shutdownNow(); p.kill(); root.deleteRecursively() }

    private fun again() { p.store.onChange = { synchronized(told) { told += it } }; pages = PageStore(p.store, line, other, { slow }, { slow = it }) }
    private fun said(vararg values: Pair<String, String>, revision: Long = 0, bad: String = "{}") =
        """{"lang":"ru-RU","values":${values.joinToString(",", "{", "}") { (k, v) -> JsonText.quote(k) + ":[$revision," + JsonText.quote(v) + "]" }},"bad":$bad}"""
    private fun text(opened: PageStore.Opened, key: String) = JsonText.items(JsonText.fields(opened.values!!)!![key]!!)!!.let { (r, t) -> r.toLong() to JsonText.string(t) }

    @Test fun `a page hands over what it has and gets back what holds`() {
        val lost = pages.open("""{"lang":"en-US","values":null}"""); assertNull(lost.values); assertNull(lost.language); assertEquals("en-US", lost.phone)
        for (nonsense in listOf("", "[]", "{", """{"values":5}""")) assertNull(pages.open(nonsense).values, nonsense)
        assertFalse(p.moved(), "none of them has said what it holds")
        val o = pages.open(said(WebKeys.FAVOURITES to list(fav("a", 1)), "bitik.lang" to "kaa", "boshqa" to "x", bad = """{"bitik.fav.v1":${JsonText.quote("[" + fav("b", 2) + ",{")}}"""))
        assertEquals("kaa", o.language); assertEquals("ru-RU", o.phone)
        assertEquals(WebKeys.ALL, JsonText.fields(o.values!!)!!.keys); assertEquals(1L to list(fav("b", 2), fav("a", 1)), text(o, WebKeys.FAVOURITES)); assertEquals(1L to null, text(o, "bitik.night"))
        assertEquals(o.values, pages.open(said()).values, "the next page")
        assertEquals(o.values, pages.open("""{"values":null}""").values, "also one that cannot read its storage")
    }

    @Test fun `a change is answered with its revision, and with the text only if it is another one`() {
        val (a, b, c) = List(3) { fav("$it", 100L + it) }
        assertEquals("", pages.set(WebKeys.FAVOURITES, "[]", list(a)), "taken, but this is not the source yet"); assertEquals("", pages.get(WebKeys.FAVOURITES))
        pages.open(said(WebKeys.FAVOURITES to list(a))); told.clear()
        assertEquals("[3]", pages.set(WebKeys.FAVOURITES, list(a), list(b, a))); assertEquals(listOf(mapOf(WebKeys.FAVOURITES to 3L)), told)
        // a page that has not heard of b adds c
        assertEquals("[4," + JsonText.quote(list(c, b, a)) + "]", pages.set(WebKeys.FAVOURITES, list(a), list(c, a))); assertEquals("[4," + JsonText.quote(list(c, b, a)) + "]", pages.get(WebKeys.FAVOURITES))
        assertEquals("[4]", pages.set(WebKeys.FAVOURITES, list(c, b, a), list(c, b, a))); assertEquals(2, told.size, "nothing changed, nobody is told")
        assertEquals(PageStore.REFUSED, pages.set(WebKeys.FAVOURITES, list(a), "[{")); assertEquals(PageStore.REFUSED, pages.set("bitik.doc.v1", "", "x"))
        assertEquals("[2]", pages.set("bitik.night", "", "1")); assertEquals("[3]", pages.set("bitik.night", "1", null)); assertEquals("[3,null]", pages.get("bitik.night"))
    }

    /** The same cut as in tests/web/store.test.js, whose stand-in for this store must answer like it. */
    @Test fun `of a list cut inside its third record the page gets two`() {
        val cut = list(fav("1", 3, "Bir"), fav("2", 2, "Ikki"), fav("3", 1, "Uç")).dropLast(20); val two = list(fav("1", 3, "Bir"), fav("2", 2, "Ikki"))
        for (page in listOf(said(WebKeys.FAVOURITES to cut), said(WebKeys.FAVOURITES to "[]", bad = "{\"bitik.fav.v1\":${JsonText.quote(cut)}}"))) {
            p.kill(); p.dir.listFiles()!!.forEach { it.deleteRecursively() }; p.start(); again()
            assertEquals(1L to two, text(pages.open(page), WebKeys.FAVOURITES))
        }
    }

    @Test fun `what is too long to be a change is not taken at the start of a page either, which then goes on with its own`() {
        val much = list(fav("a", 1, name = "x".repeat(LibraryStore.MAX_LENGTH))); val word = "x".repeat(WebKeys.MAX_SETTING + 1)
        for (page in listOf(said(WebKeys.FAVOURITES to much), said("bitik.theme" to word), said(bad = "{\"bitik.fav.v1\":${JsonText.quote(much)}}"))) assertNull(pages.open(page).values)
        assertFalse(p.moved()); assertFalse(slow, "that is no slow disk")
        assertEquals(PageStore.REFUSED, pages.set("bitik.theme", "", word)); assertEquals("", pages.set("bitik.theme", "", word.drop(1)))
        val o = pages.open(said(WebKeys.FAVOURITES to list(fav("b", 2)))); assertEquals(list(fav("b", 2)), text(o, WebKeys.FAVOURITES).second)
        assertEquals(o.values, pages.open(said(WebKeys.FAVOURITES to much, revision = 9)).values, "nor later")
    }

    @Test fun `ids of copies about to be deleted are a set, whoever writes them`() {
        val gone = WebKeys.GONE
        pages.open(said(gone to """["a"]"""))
        assertEquals("""[2]""", pages.set(gone, """["a"]""", """["a","b"]"""))
        assertEquals("[3," + JsonText.quote("""["a","b","c"]""") + "]", pages.set(gone, """["a"]""", """["a","c"]"""))
        assertEquals("[4," + JsonText.quote("""["b","c"]""") + "]", pages.set(gone, """["a"]""", null))
        assertEquals("[5]", pages.set(gone, """["b","c"]""", null))
        assertEquals(PageStore.REFUSED, pages.set(gone, "", "[1]"))
    }

    @Test fun `a store that does not answer keeps a page waiting once, and tells it later`() {
        p.kill(); val hold = CountDownLatch(1)
        val files = StoreFiles(p.main, p.second, p.aside, { hold.await(); testDatabase(it) }, ::TestPlainFile)
        val store = LibraryStore(files, { _, _ -> }, { p.now }) { place, e -> error("$place $e") }
        val heard = CountDownLatch(1); store.onChange = { heard.countDown() }
        val pages = PageStore(store, line, other, { slow }, { slow = it })
        fun <T> took(from: Long, to: Long, work: () -> T): T { val t = System.nanoTime(); return work().also { val ms = (System.nanoTime() - t) / 1_000_000; assertTrue(ms in from..to, "$ms ms") } }
        val o = took(PageStore.FIRST - 5, PageStore.FIRST + 3000) { pages.open(said("bitik.lang" to "ru")) }
        assertNull(o.values); assertEquals("ru", o.language, "its own words count until then"); assertTrue(slow)
        took(0, 900) { assertEquals("", pages.set("bitik.lang", "ru", "en")); assertNull(pages.open(said("bitik.lang" to "en")).values) }          // nobody waits behind one who waits: one change alone would be 1000 ms
        assertEquals(1, heard.count)
        hold.countDown(); assertTrue(heard.await(5, java.util.concurrent.TimeUnit.SECONDS))
        line.submit {}.get()
        val now = pages.open(said("bitik.lang" to "en")); assertEquals("en", text(now, "bitik.lang").second, "what was asked for meanwhile was done, in its order"); assertFalse(slow)
        assertNotNull(now.values); files.close()
    }

    @Test fun `a page that went on without a store of long ago hears of it when it has been read`() {
        pages.open(said("bitik.lang" to "ru")); pages.set("bitik.night", "", "1"); p.run(); p.kill()
        slow = true; val hold = CountDownLatch(1); val heard = CountDownLatch(1)
        val files = StoreFiles(p.main, p.second, p.aside, { hold.await(); testDatabase(it) }, ::TestPlainFile)
        val store = LibraryStore(files, { _, _ -> }, { p.now }) { place, e -> error("$place $e") }; store.onChange = { if (it.keys == WebKeys.ALL) heard.countDown() }
        val pages = PageStore(store, line, other, { slow }, { slow = it }); assertNull(pages.open(said()).values)
        assertEquals(1, heard.count); hold.countDown(); assertTrue(heard.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("[2," + JsonText.quote("1") + "]", pages.get("bitik.night")); files.close()
    }

    @Test fun `a page that asks again at once, before the late work is done, is told once more`() {
        for (changed in listOf(false, true)) {
            p.start(); p.kill(); for (f in listOf(p.main, p.second)) f.delete()
            val hold = CountDownLatch(1); val page = Executors.newSingleThreadExecutor(); var brief = true
            val files = StoreFiles(p.main, p.second, p.aside, { hold.await(); testDatabase(it) }, ::TestPlainFile)
            val store = LibraryStore(files, { _, _ -> }, { p.now }) { place, e -> error("$place $e") }
            val pages = PageStore(store, line, other, { brief }, {}); val answers = java.util.concurrent.LinkedBlockingQueue<Boolean>(); var messages = 0
            // the page is as fast as can be: it asks while the work that it hears of (the move, the change) is still being done
            store.onChange = { news ->
                val asked = page.submit { answers += pages.open(said("bitik.lang" to "ru")).values != null }
                if (messages++ == 0 || news.size == 1) try { asked.get(200, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: java.util.concurrent.TimeoutException) { /* it waits behind this */ }
            }
            assertNull(pages.open(said("bitik.lang" to "uz")).values); if (changed) pages.set("bitik.lang", "uz", "ru")
            brief = false; hold.countDown()
            assertEquals(false, answers.poll(5, java.util.concurrent.TimeUnit.SECONDS), "it was not too early: this test would prove nothing")
            assertTrue(generateSequence { answers.poll(1, java.util.concurrent.TimeUnit.SECONDS) }.any { it }, "the page was left with its own storage, a change waiting: $changed")
            // an answer that is late from now on is no reason to be told, or a page would ask for ever
            line.submit {}.get(); page.submit {}.get(); answers.clear(); val busy = CountDownLatch(1); line.execute { busy.await() }
            brief = true; assertNull(pages.open(said("bitik.lang" to "ru")).values); busy.countDown(); line.submit {}.get(); page.submit {}.get(); assertTrue(answers.isEmpty(), "asked without end")
            page.shutdown(); files.close()
        }
    }

    @Test fun `the next start of an ill disk waits less`() {
        p.kill(); slow = true; val hold = CountDownLatch(1)
        val files = StoreFiles(p.main, p.second, p.aside, { hold.await(); testDatabase(it) }, ::TestPlainFile)
        val pages = PageStore(LibraryStore(files, { _, _ -> }, { p.now }) { _, _ -> }, line, other, { slow }, { slow = it })
        val t = System.nanoTime(); assertNull(pages.open(said()).values); assertTrue((System.nanoTime() - t) / 1_000_000 < PageStore.FIRST / 2); assertTrue(slow)
        hold.countDown(); line.submit {}.get(); files.close()
    }

    @Test fun `long work on the files keeps no page waiting, and a value is told even while a change is late`() {
        pages.open(said("bitik.lang" to "ru")); val hold = CountDownLatch(1); val done = CountDownLatch(1)
        pages.later { hold.await(); done.countDown() }; line.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS)
        fun <T> soon(work: () -> T): T { val t = System.nanoTime(); return work().also { val ms = (System.nanoTime() - t) / 1_000_000; assertTrue(ms < 500, "$ms ms") } }
        assertEquals("ru", text(soon { pages.open(said()) }, "bitik.lang").second); assertEquals("[2]", soon { pages.set("bitik.lang", "ru", "en") }); assertFalse(slow)
        val busy = CountDownLatch(1); line.execute { busy.await() }
        assertEquals("[2," + JsonText.quote("en") + "]", soon { pages.get("bitik.lang") })
        // it still comes after what was asked for before
        var seen = ""; line.execute { p.store.change("bitik.lang", "en", "kaa") }; pages.later { seen = it.library.value.values.getValue("bitik.lang").text!! }; assertEquals(1, done.count, "it was not long: this test would prove nothing")
        busy.countDown(); hold.countDown(); line.submit {}.get(); other.submit {}.get(); assertEquals("kaa", seen)
    }
}
