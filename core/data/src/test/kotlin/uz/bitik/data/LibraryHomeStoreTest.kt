package uz.bitik.data

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import java.util.TimeZone
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.After
import org.junit.Test
import uz.bitik.data.Pocket.Companion.fav
import uz.bitik.data.Pocket.Companion.list
import uz.bitik.data.Pocket.Companion.page
import uz.bitik.home.Choice
import uz.bitik.home.FileAction
import uz.bitik.home.FileFacts
import uz.bitik.home.HomeClock
import uz.bitik.home.HomeEvent
import uz.bitik.home.HomeHost
import uz.bitik.home.HomeModel
import uz.bitik.home.HomeStart
import uz.bitik.home.Kept
import uz.bitik.home.LibraryHomeStore
import uz.bitik.home.Opened
import uz.bitik.home.PictureFiles
import uz.bitik.home.TakenOff
import uz.bitik.home.ToastEvent
import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.StoreCheck
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.rules.Favourite
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting
import uz.bitik.rules.allowedPictures
import uz.bitik.rules.ownCopyFolder

/** The home page's model over the real store with a real database, and a page that changes the same lists meanwhile. It is here because the store can be made only here. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryHomeStoreTest {
    private val root: File = File.createTempFile("bitik", "home").also { it.delete(); it.mkdirs() }
    private var p: Pocket? = null
    @After fun clean() { p?.kill(); root.deleteRecursively() }
    private fun pocket(name: String = "one") = Pocket(File(root, name).also { it.mkdirs() }, ::TestPlainFile) { testDatabase(it) }.start().also { p?.kill(); p = it }

    @Test fun `the store as the home page sees it`() {
        val p = pocket(); val s = LibraryHomeStore(p.store)
        assertTrue(s.library.isRead); assertFalse(s.library.isSource); assertNull(s.library.settings.language); assertTrue(s.library.settings.filePictures)
        p.store.move(page(WebKeys.FAVOURITES to list(fav("a", 1), fav("b", 2)), WebKeys.RECENT to list(fav("a", 3)), "bitik.lang" to "ru"))
        assertTrue(s.library.isSource); assertEquals("ru", s.library.settings.language); assertEquals(1 to 2, s.library.recent.size to s.library.favourites.size)
        val a = s.library.favourites[0]; val off = assertNotNull(s.remove(a)); assertEquals("content://a", off.uri); assertSame(TakenOff.Already, s.remove(a))
        assertTrue(s.restore(off)); assertEquals(listOf("fa", "fb"), s.library.favourites.map { it.id })
        assertTrue(s.rename(a, "A")); assertEquals("A", s.library.favourites[0].title); assertTrue(s.forget("content://a")); assertEquals(0, s.library.recent.size)
        assertTrue(s.add(Favourite("fc", "content://c", null, "c.pdf", null, "pdf", "", 1, 5, false, ""))); assertEquals("fc", s.library.favourites[0].id)
        for (choice in listOf(Choice.Language("en"), Choice.Theme("dark"), Choice.NightReading(true), Choice.KeepAwake(true), Choice.FilePictures(false))) assertTrue(s.choose(choice))
        assertEquals(uz.bitik.home.HomeSettings("en", "dark", nightReading = true, keepAwake = true, filePictures = false), s.library.settings)
        assertNull(s.removedByPage("{", 0)); assertEquals("content://z", s.removedByPage(fav("z", 1), 0)?.uri)
        s.setCopyGone("k1", true); assertEquals(listOf("k1"), s.goneCopies)
        p.run(5_000); assertEquals(3, assertIs<StoreCheck.Counts>(s.check()).favourites.here)
    }

    /**
     * Taps, undos, a page that takes a favourite off in a document, and time that goes by, at random. What is shown is what is stored, nothing is there twice, every favourite has its
     * file, and in the end no copy and no picture is left that nobody names.
     */
    @Test fun `at random, what is shown is what is stored`() {
        for (seed in 0 until 40) { val run = Run(Random(seed), pocket("r$seed")); repeat(25) { run.step(it) }; run.end(); assertEquals(emptyList(), run.wrong.distinct(), "seed $seed") }
    }

    private class Run(val r: Random, val p: Pocket) {
        val wrong = ArrayList<String>()
        val time = TestCoroutineScheduler(); val began = p.now
        val copies = hashSetOf("c0", "c2", "c4"); var made = 0
        val files = (0 until 8).mapTo(HashSet(), ::id)
        val gone = HashSet<String>()
        /** What the page still has to do: its own five and a half seconds after a favourite was taken off in a document. */
        val timers = ArrayList<Pair<Long, () -> Unit>>()
        val s get() = model.state.value

        fun record(i: Int) = """{"id":"f$i","uri":"${if (i % 2 == 0) "${OWN}c$i/a.pdf" else "content://u$i"}","src":"content://s$i","name":"${name(i)}","size":$i,"t":${began - i * 1000},"copied":${i % 2 == 0}}"""
        init {
            p.store.move(page(
                WebKeys.FAVOURITES to list(*Array(6, ::record)), WebKeys.RECENT to list(*Array(8) { """{"uri":"content://s$it","name":"${name(it)}","size":$it,"t":${began - it * 1000}}""" }),
                WebKeys.THUMBNAILS to (0 until 8).joinToString(",", "{", "}") { """"${name(it)}|$it":{"id":"${id(it)}","t":1,"k":"c","w":2,"h":2}""" },
            ))
        }

        private val host = object : HomeHost {
            override fun pickFile() = true
            override fun newDocument() = true
            override suspend fun open(uri: String, favouriteId: String?) = if (uri in gone) Opened.Gone else Opened.Yes
            override fun openPrivacyPolicy() = true
            override fun openLicences() = true
            override suspend fun look(uri: String) = if (uri in gone) null else FileFacts("x.pdf", "application/pdf", 10)
            override suspend fun keep(uri: String): Kept { delay(300); val f = "k${made++}"; copies += f; return Kept.File("$OWN$f/a.pdf", FileFacts("$f.pdf", "application/pdf", 10), true) }
            override suspend fun available(uris: List<String>) = uris.map { it !in gone }
            override fun deleteCopy(uri: String) { p.store.removeCopy(uri) { copies -= uri.removePrefix(OWN).substringBefore('/') } }
            override suspend fun diagnostics(lang: Lang, theme: ThemeChoice): Diagnostics = error("nobody asks")
            override fun clearJournals() {}
            override fun copy(text: String) = true
            override fun hasOldHome() = true
            override fun chooseText(choice: TextChoice) {}
            override fun phoneLanguage() = "uz-UZ"
            override fun pageIsLate() {}
            override fun oldHome() = true
            override fun languageIsChosen() {}
            override fun failed(place: String, what: String) { wrong += "$place $what" }
        }
        private val pictures = object : PictureFiles {
            override fun read(id: String): ImageBitmap? { if (id !in files) wrong += "a picture that is gone is read"; return null }
            override fun drop(ids: List<String>) { files -= ids.toSet() }
            override fun clear() { files.clear() }
        }
        val model = HomeModel(
            LibraryHomeStore(p.store), host, pictures, HomeStart("1", Lang.UZ, ThemeChoice.System, isNew = false, asksLanguage = false, pageWasLate = false, TextSetting(1f)),
            CoroutineScope(StandardTestDispatcher(time) + Job()), StandardTestDispatcher(time), StandardTestDispatcher(time),
            object : HomeClock { override fun now() = began + time.currentTime; override fun elapsed() = time.currentTime; override fun zone(): TimeZone = TimeZone.getTimeZone("Asia/Tashkent") },
        )

        fun pass(ms: Long) {
            var left = ms
            do {
                val some = minOf(left, 100L); left -= some
                time.advanceTimeBy(some); time.runCurrent(); p.run(some); time.runCurrent()
                timers.filter { it.first <= p.now }.also { timers -= it.toSet() }.forEach { it.second() }; time.runCurrent()
                look()
            } while (left > 0)
        }

        private fun look() {
            val stored = JsonText.items(p.text(WebKeys.FAVOURITES) ?: "[]")!!.map { JsonText.string(JsonText.fields(it)!!["uri"])!! }
            for (uri in stored) if (ownCopyFolder(uri).let { it != null && it !in copies }) wrong += "a favourite without its file"
            if (stored.size != stored.toSet().size) wrong += "twice"
            val lists = s.home.lists ?: return
            if (!lists.searching && lists.favourites.map { it.uri } != stored) wrong += "shown is not stored"
        }

        fun step(n: Int) {
            val lists = s.home.lists
            val shelf = lists?.favourites.orEmpty(); val recent = lists?.days.orEmpty().flatMap { it.files }
            when (r.nextInt(13)) {
                0, 1, 2 -> shelf.randomOrNull(r)?.let { model.on(HomeEvent.Hold(it)); time.runCurrent(); model.on(HomeEvent.Action(it, FileAction.Unfavourite)) }
                3, 4 -> s.toast?.let { if (it.action != null) { model.on(ToastEvent.Action(it.id)); model.on(ToastEvent.Action(it.id)) } }
                5, 6 -> recent.randomOrNull(r)?.let { model.on(HomeEvent.Hold(it)); model.on(HomeEvent.Action(it, if (it.starred) FileAction.Rename else FileAction.Favourite)); time.runCurrent(); model.on(HomeEvent.Named("nom $n")); model.on(HomeEvent.Named("nom $n")) }
                7 -> recent.randomOrNull(r)?.let { model.on(HomeEvent.Hold(it)); model.on(HomeEvent.Action(it, FileAction.Forget)) }
                8 -> (shelf + recent).randomOrNull(r)?.let { if (r.nextBoolean() && ownCopyFolder(it.uri) == null) gone += it.uri; model.on(HomeEvent.Open(it)); time.runCurrent(); model.inFront() }
                9, 10 -> takenOffInDocument()
                11 -> { model.on(HomeEvent.Settings); time.runCurrent(); model.on(SettingsEvent.FilePictures(r.nextInt(4) != 0)); time.runCurrent(); model.on(SettingsEvent.Back) }
                else -> model.on(HomeEvent.SearchTyped(if (r.nextBoolean()) "" else "n1"))
            }
            pass(listOf(0L, 0L, 50L, 400L, 2000L, 5100L, 7000L).random(r))
        }

        /** removeFav() of the page, that comes back to the home page some time later and hands its undo over. The home page hides nothing: it is not seen meanwhile. */
        private fun takenOffInDocument() {
            val was = p.text(WebKeys.FAVOURITES) ?: return
            val items = JsonText.items(was)!!; if (items.isEmpty()) return
            val i = r.nextInt(items.size); val f = JsonText.fields(items[i])!!
            val folder = if (f["copied"] == "true") ownCopyFolder(JsonText.string(f["uri"])!!) else null
            fun waiting() = JsonText.items(p.text(WebKeys.GONE) ?: "[]")!!.mapNotNull(JsonText::string)
            fun wait(ids: List<String>) { p.store.change(WebKeys.GONE, p.text(WebKeys.GONE).orEmpty(), if (ids.isEmpty()) null else ids.joinToString(",", "[", "]", transform = JsonText::quote)) }
            p.store.change(WebKeys.FAVOURITES, was, (items - items[i]).joinToString(",", "[", "]"))
            if (folder != null) { wait(waiting() - folder + folder); timers += p.now + 5_500 to { if (folder in waiting()) { wait(waiting() - folder); host.deleteCopy("$OWN$folder/x") } } }
            val back = r.nextLong(100, 4_900); pass(back)
            model.removedInDocument(items[i], i, 5_000 - back)
        }

        fun end() {
            repeat(8) { pass(10_000) }
            val named = p.text(WebKeys.FAVOURITES).orEmpty()
            copies.filter { "/$it/" !in named }.let { if (it.isNotEmpty()) wrong += "copies that nobody names: $it" }
            val library = p.store.library.value; val allowed = allowedPictures(library.favourites, library.recentFiles)
            if (library.thumbnails.keys.any { it !in allowed }) wrong += "a picture that may not be"
            if (files != library.thumbnails.values.mapTo(HashSet()) { it.id }) wrong += "the pictures' files are not those of the index"
        }
    }

    private companion object {
        const val OWN = "content://uz.bitik.muharrir.fav/"
        fun id(i: Int) = "%024x".format(i)
        fun name(i: Int) = "n$i.${if (i % 3 == 0) "jpg" else "pdf"}"
    }
}
