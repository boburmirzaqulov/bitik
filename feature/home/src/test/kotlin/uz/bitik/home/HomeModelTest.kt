package uz.bitik.home

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Test
import uz.bitik.data.WebSetting
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.home.settings.StoreCheck
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting
import uz.bitik.rules.Thumbnail

private const val GONE = "Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing."
private const val STARRED_GONE = "Fayl endi mavjud emas yoki unga ruxsat yöq. U tanlanganlarda qoladi — kerak bölmasa, uni bosib turib olib taşlang."
private const val NOT_SAVED = "Tanlanganlar röyxatini saqlab bölmadi."
private const val NOT_ADDED = "Tanlanganlarga qöşib bölmadi."
private const val REMOVED = "Tanlanganlardan olib taşlandi"

@OptIn(ExperimentalCoroutinesApi::class)
class HomeModelTest {
    private fun three() = Books(recent = listOf(recentFile("a"), recentFile("b", hoursAgo = 2), recentFile("c", hoursAgo = 30)))
    private fun shelf(copied: Boolean = false) = Books(recent = listOf(recentFile("a")), favourites = listOf(star("a"), star(if (copied) "${COPY}b1/x.pdf" else "b", copied = copied), star("c")))

    // ---------------------------------------------------------------- what is known

    @Test fun `before the store has been read there is nothing to say, and no welcome`() {
        val p = Pretended(Books(isRead = false, isSource = false))
        assertNull(p.home.lists); p.pass(60_000); assertNull(p.home.lists)
        val new = Pretended(Books(isRead = false, isSource = false), isNew = true) { phone.language = "ru-RU" }
        assertNull(new.home.lists); assertEquals(Lang.UZ, new.home.lang, "the last start's, until the user's own is known")
        p.store.library = Books(); p.run()
        assertTrue(p.home.lists!!.firstRun, "now it is certain")
    }

    @Test fun `the page is waited for ten seconds, once, and it may come later`() {
        val p = Pretended(three().copy(isSource = false))
        p.pass(9_999); assertNull(p.home.lists); assertEquals(0, p.phone.late)
        p.pass(1); assertEquals(listOf("a", "b", "c"), p.recent()); assertEquals(1, p.phone.late)
        p.store.library = shelf(); p.run(); assertEquals(listOf("a", "b", "c"), p.shelf())
        p.pass(60_000); assertEquals(1, p.phone.late)

        val quick = Pretended(three().copy(isSource = false))
        quick.pass(700); quick.store.library = three(); quick.run()
        assertNotNull(quick.home.lists); quick.pass(60_000); assertEquals(0, quick.phone.late)

        assertEquals(listOf("a", "b", "c"), Pretended(three().copy(isSource = false), pageWasLate = true).recent(), "a later start does not wait")
    }

    @Test fun `what was chosen before the update stays while only the page knows it, and then the store says`() {
        val p = Pretended(three().copy(isSource = false), lang = Lang.RU, theme = ThemeChoice.Dark)
        fun look() = Triple(p.home.lang, p.now.settings.lang, p.now.settings.theme)
        assertEquals(Triple(Lang.RU, Lang.RU, ThemeChoice.Dark), look())
        p.pass(20_000); assertEquals(Triple(Lang.RU, Lang.RU, ThemeChoice.Dark), look(), "also when the page never comes"); assertEquals("Сегодня", p.home.lists!!.days[0].title)
        p.on(HomeEvent.Settings); p.on(SettingsEvent.ThemePicked(ThemeChoice.Light)); assertEquals(ThemeChoice.Light, p.now.settings.theme, "a choice made here counts at once")
        p.store.library = three().copy(settings = HomeSettings(language = "en")); p.run(); assertEquals(Triple(Lang.EN, Lang.EN, ThemeChoice.System), look())
    }

    @Test fun `an empty store that is not the source is not 'no files', except where there has never been a page`() {
        val nothing = Books(isSource = false)
        val late = Pretended(nothing, pageWasLate = true); late.pass(20_000); assertNull(late.home.lists)
        val new = Pretended(nothing, isNew = true); assertTrue(new.home.lists!!.firstRun)
        // the last file that was known is taken off: nothing is known again
        val one = Pretended(Books(isSource = false, recent = listOf(recentFile("a"))), pageWasLate = true)
        one.act(one.file("a"), FileAction.Forget); assertNull(one.home.lists)
    }

    @Test fun `what is typed and what was found for it always come together`() {
        val p = Pretended(three())
        p.model.on(HomeEvent.SearchTyped("b")); p.model.on(HomeEvent.SearchTyped("b.")); p.model.on(HomeEvent.SearchTyped("c"))
        assertEquals("c" to "", p.home.query to p.home.lists!!.query, "the letters at once, the lists when they are there")
        p.run(); assertEquals("c", p.home.lists!!.query); assertEquals(listOf("c"), p.recent())
        assertEquals(0, p.home.searchRound, "the keyboard is not to be disturbed")
        p.on(HomeEvent.SearchClosed); assertEquals(Triple("", 1, 3), Triple(p.home.query, p.home.searchRound, p.recent()!!.size))
    }

    @Test fun `the days are counted anew when the page comes back`() {
        val p = Pretended(three()); assertEquals(listOf("Bugun", "Keça"), p.home.lists!!.days.map { it.title })
        p.day += 24 * 3_600_000L; p.inFront(); assertEquals("Keça", p.home.lists!!.days[0].title)
    }

    @Test fun `neither the lists nor the store nor a picture is asked for on the screen's thread`() {
        val p = Pretended(shelf(copied = true)) { store.gone += "old" }; val copy = p.cover("${COPY}b1/x.pdf")
        p.on(HomeEvent.SearchTyped("a")); p.on(HomeEvent.SearchClosed); p.on(HomeEvent.PictureInSight(copy.pictureKey))
        p.act(copy, FileAction.Unfavourite); p.tapToast(); p.act(p.cover("a"), FileAction.Rename); p.on(HomeEvent.Named("x")); p.act(p.cover("a"), FileAction.Unfavourite); p.act(p.file("a"), FileAction.Favourite); p.on(HomeEvent.Named(""))
        p.act(p.file("a"), FileAction.Forget); p.model.removedInDocument("d", 0, 5_000); p.pass(20_000)
        p.on(HomeEvent.Settings); p.on(SettingsEvent.Diagnosis); p.on(SettingsEvent.WindowClosed); p.on(SettingsEvent.FilePictures(false)); p.inFront()
        assertEquals(setOf("work", "reading"), p.threads); assertEquals(emptyList(), p.phone.failures)
    }

    // ---------------------------------------------------------------- away from the page

    @Test fun `of all taps that lead away only the first counts until the page is in front again`() {
        val p = Pretended(shelf())
        val away = listOf(HomeEvent.Open(p.file("a")), HomeEvent.PickFile, HomeEvent.NewDocument, HomeEvent.Open(p.cover("c")))
        for ((i, first) in away.withIndex()) {
            p.phone.went.clear()
            p.model.on(first); (away + HomeEvent.Settings + HomeEvent.Hold(p.file("a"))).forEach { p.model.on(it) }; p.run()
            away.forEach { p.on(it) }
            assertEquals(listOf(listOf("open a null", "pick", "new", "open c f-c")[i]), p.phone.went); assertFalse(p.now.inSettings); assertNull(p.home.window)
            p.inFront()
        }
        p.phone.comes = false; p.on(HomeEvent.PickFile); p.phone.comes = true; p.on(HomeEvent.NewDocument)
        assertEquals("new", p.phone.went.last(), "nothing had come in front")
    }

    @Test fun `coming back to the app while a document is still being opened does not let a second one in`() {
        val p = Pretended(three()); p.phone.wait = CompletableDeferred()
        p.on(HomeEvent.Open(p.file("a"))); p.inFront(); p.on(HomeEvent.Open(p.file("b")))
        p.phone.wait!!.complete(Unit); p.run(); p.on(HomeEvent.Open(p.file("b")))
        assertEquals(listOf("open a null"), p.phone.went)
        p.inFront(); p.on(HomeEvent.Open(p.file("b"))); assertEquals(2, p.phone.went.size)
    }

    @Test fun `a file that Back was quicker than leaves the page free at once, and there is nothing to say`() {
        val p = Pretended(three()); p.phone.wait = CompletableDeferred(); p.phone.left = true
        p.on(HomeEvent.Open(p.file("a"))); p.inFront(); p.phone.wait!!.complete(Unit); p.run()
        assertNull(p.toast); assertEquals(3, p.recent()!!.size); assertEquals(emptyList<String>(), p.phone.went)
        p.phone.left = false; p.on(HomeEvent.Open(p.file("b"))); assertEquals(listOf("open b null"), p.phone.went)
    }

    @Test fun `the page is never dead - a tap that comes later counts, whoever forgot to say that it is in front`() {
        val p = Pretended(three()); p.on(HomeEvent.Open(p.file("a"))); p.pass(1_900); p.on(HomeEvent.Open(p.file("b"))); assertEquals(1, p.phone.went.size)
        p.pass(200); p.on(HomeEvent.Open(p.file("b"))); assertEquals(2, p.phone.went.size); p.inFront()
        // a file in the cloud that never comes
        p.phone.wait = CompletableDeferred(); p.on(HomeEvent.Open(p.file("c"))); p.inFront(); p.pass(19_900); assertNull(p.toast)
        p.pass(200); assertEquals(GONE, p.toast); assertEquals(3, p.recent()!!.size, "it is not known to be gone"); p.on(HomeEvent.PickFile); assertEquals("pick", p.phone.went.last())
    }

    @Test fun `an error while a file is opened is said, and the file stays`() {
        val p = Pretended(three()); p.phone.wait = CompletableDeferred<Unit>().also { it.completeExceptionally(IllegalStateException("content://secret")) }
        p.on(HomeEvent.Open(p.file("a"))); assertEquals(GONE, p.toast); assertEquals(3, p.recent()!!.size); assertEquals(listOf("home.open"), p.phone.failures)
        assertTrue(Regex("java.lang.IllegalStateException at \\w+\\.kt:\\d+").matches(p.phone.said.single()), p.phone.said.single())
        p.phone.wait = null; p.on(HomeEvent.Open(p.file("b"))); assertEquals("open b null", p.phone.went.single())
    }

    @Test fun `the phone's side may give up something of its own, and nothing here ends with it`() {
        val p = Pretended(shelf()); p.phone.stops = CancellationException("content://secret")
        p.on(HomeEvent.Open(p.file("a"))); assertEquals(GONE, p.toast); assertEquals(1, p.recent()!!.size)
        p.phone.stops = null; p.on(HomeEvent.PickFile); assertEquals(listOf("pick"), p.phone.went); p.inFront()
        // a time limit of its own
        p.phone.wait = CompletableDeferred<Unit>().also { it.cancel() }; p.on(HomeEvent.Open(p.file("a"))); p.on(HomeEvent.NewDocument); assertEquals("new", p.phone.went.last()); p.inFront(); p.phone.wait = null
        val q = Pretended(three()); q.phone.stops = CancellationException(); q.act(q.file("a"), FileAction.Favourite); q.on(HomeEvent.Named("")); assertEquals(NOT_ADDED, q.toast)
        q.phone.stops = null; q.act(q.file("a"), FileAction.Favourite); q.on(HomeEvent.Named("")); assertEquals(listOf("a"), q.shelf(), "and it can be tried again")
        p.phone.stops = CancellationException(); p.inFront(); p.phone.stops = null; p.phone.gone += "c"; p.inFront(); assertTrue(p.cover("c").missing, "the favourites are still looked at")
        assertEquals(listOf("home.open", "home.open", "home.available"), p.phone.failures); assertEquals(listOf("home.keep"), q.phone.failures)
    }

    @Test fun `lists that newer ones overtake are no failure`() {
        val p = Pretended(); p.stuck = true
        p.store.library = three(); p.run(); p.store.library = shelf(); p.run(); p.stuck = false; p.run()
        assertEquals(listOf("a", "b", "c"), p.shelf()); assertEquals(emptyList(), p.phone.failures)
    }

    @Test fun `one thing that fails ends nothing else`() {
        val broken = object : AbstractList<uz.bitik.rules.RecentFile>() { override val size get() = 1; override fun get(index: Int) = error("content://secret") }
        val books = shelf().copy(pictures = mapOf("a.pdf|1000" to Thumbnail("a".repeat(24), false, 1, 1)))
        val p = Pretended(books, pageWasLate = true) { pictures.give = { error("content://secret") } }
        p.on(HomeEvent.PictureInSight(p.cover("a").pictureKey)); assertEquals(listOf("home.picture"), p.phone.failures)
        p.store.library = books.copy(isSource = false, recent = broken); p.run(); assertEquals(3, p.shelf()!!.size, "what was known stays")
        assertTrue("home.lists" in p.phone.failures && p.phone.said.none { "secret" in it }, "${p.phone.failures} ${p.phone.said}")
        p.store.library = books.copy(recent = listOf(recentFile("z"))); p.run(); assertEquals(listOf("z"), p.recent())
        p.act(p.cover("c"), FileAction.Unfavourite); assertEquals(REMOVED, p.toast)
    }

    @Test fun `it can begin at once, on the thread of whoever makes it`() {
        val key = "b.pdf|1000"; val books = shelf().copy(pictures = mapOf(key to Thumbnail("a".repeat(24), false, 1, 1)))
        val p = Pretended(books, atOnce = true); assertEquals(emptyList(), p.phone.said)
        p.act(p.cover("b"), FileAction.Unfavourite); p.pass(1_000); p.tapToast()
        assertEquals(emptyList(), p.pictures.dropped); assertEquals(setOf(key), p.store.library.pictures.keys, "it comes back with its cover")
    }

    @Test fun `a recent file that is gone leaves the list, a favourite stays and is marked`() {
        val p = Pretended(three().copy(favourites = listOf(star("s")))); p.phone.gone += setOf("b", "s")
        p.on(HomeEvent.Open(p.file("b"))); assertEquals(GONE, p.toast); assertEquals(listOf("a", "c"), p.recent())
        p.on(HomeEvent.Open(p.cover("s"))); assertEquals(STARRED_GONE to 5000L, p.toast to p.now.toast!!.ms); assertTrue(p.cover("s").missing)
        p.phone.gone.clear(); p.on(HomeEvent.Open(p.cover("s"))); assertFalse(p.cover("s").missing); assertEquals(listOf("open s f-s"), p.phone.went)
    }

    @Test fun `favourites are looked at at the start, when there are others and when the page comes back`() {
        val p = Pretended(shelf()) { phone.gone += "c" }
        assertTrue(p.cover("c").missing); assertEquals(1, p.phone.asked)
        p.on(HomeEvent.SearchTyped("a")); p.store.library = p.store.library.copy(settings = HomeSettings(theme = "dark")); p.run(); assertEquals(1, p.phone.asked)
        p.on(HomeEvent.SearchClosed); p.phone.gone.clear(); p.inFront(); assertFalse(p.cover("c").missing)
    }

    @Test fun `what the phone cannot do is no crash, and the journal gets a word of our own`() {
        val p = Pretended(three()); p.phone.kept = { error("content://secret") }
        p.act(p.file("a"), FileAction.Favourite); p.on(HomeEvent.Named(""))
        assertEquals(listOf("home.keep"), p.phone.failures); assertEquals(NOT_ADDED, p.toast)
    }

    // ---------------------------------------------------------------- favourites

    @Test fun `a star asks for a name, saves the file and comes first`() {
        val p = Pretended(three().copy(favourites = listOf(star("z"))))
        p.act(p.file("a"), FileAction.Favourite)
        assertEquals(HomeWindow.Naming("a.pdf", adding = true), p.home.window); assertEquals(listOf("z"), p.shelf())
        p.phone.wait = CompletableDeferred(); p.on(HomeEvent.Named("  Uy   şartnomasi ")); assertNull(p.home.window)
        assertEquals("Saqlanmoqda…" to 60_000L, p.toast to p.now.toast!!.ms)
        p.act(p.file("b"), FileAction.Favourite); assertNull(p.home.window, "one after the other")
        p.phone.wait!!.complete(Unit); p.run()
        assertEquals("Tanlanganlarga qöşildi", p.toast); assertEquals(listOf("a", "z"), p.shelf()); assertTrue(p.file("a").starred)
        val f = p.store.library.favourites[0]
        assertEquals(listOf("a", "a.pdf", "Uy şartnomasi", "application/pdf", 1000L), listOf(f.src, f.name, f.title, f.mime, f.size)); assertTrue(Regex("f[0-9a-z]{12}").matches(f.id!!), f.id)
    }

    @Test fun `a file that is copied says so, and the copy does not stay when the store refuses`() {
        val copy = "${COPY}k1/a.pdf"
        fun starred(refuses: Boolean) = Pretended(three()).also { p ->
            p.phone.kept = { Kept.File(copy, FileFacts("a.pdf", "", null), true) }
            p.act(p.file("a"), FileAction.Favourite); p.store.refuses = refuses; p.on(HomeEvent.Named("a"))
        }
        val yes = starred(false); assertEquals("Tanlanganlarga qöşildi — nusxasi ilova içida saqlandi", yes.toast); assertEquals(emptyList(), yes.phone.deleted)
        yes.store.library.favourites.single().let { assertEquals(listOf(null, "application/pdf", 1000L, "a"), listOf(it.title, it.mime, it.size, it.src)) }
        val no = starred(true); assertEquals(NOT_ADDED, no.toast); assertEquals(listOf(copy), no.phone.deleted); assertEquals(emptyList(), no.shelf())
    }

    @Test fun `a file that cannot be a favourite`() {
        val p = Pretended(three()); p.phone.gone += "b"
        p.act(p.file("b"), FileAction.Favourite); assertEquals(GONE, p.toast); assertNull(p.home.window); assertEquals(3, p.recent()!!.size)
        p.phone.kept = { Kept.TooBig }; p.act(p.file("a"), FileAction.Favourite); p.on(HomeEvent.Named(""))
        assertEquals("Fayl juda katta: uni tanlanganlarga saqlab bölmaydi.", p.toast)
        p.phone.kept = { Kept.Failed }; p.act(p.file("a"), FileAction.Favourite); p.on(HomeEvent.Named("")); assertEquals(NOT_ADDED, p.toast)
        p.act(p.file("a"), FileAction.Favourite); p.on(HomeEvent.WindowClosed); p.on(HomeEvent.Named("x")); assertEquals(emptyList(), p.shelf(), "the window was closed")
    }

    @Test fun `a file is saved once, also when its window was opened while that went on`() {
        val p = Pretended(three()); var copies = 0; p.phone.kept = { Kept.File("${COPY}k${++copies}/a.pdf", FileFacts("a.pdf", "", null), true) }
        p.act(p.file("a"), FileAction.Favourite); p.phone.wait = CompletableDeferred(); p.on(HomeEvent.Named(""))
        val was = p.file("a"); p.act(was, FileAction.Favourite); assertEquals("Saqlanmoqda…", p.toast); assertNull(p.home.window)
        p.on(HomeEvent.Hold(was)); p.phone.wait!!.complete(Unit); p.phone.wait = null; p.run(); p.on(HomeEvent.Action(was, FileAction.Favourite))
        assertNull(p.home.window, "it is one already"); assertEquals(1 to 1, copies to p.shelf()!!.size)
    }

    @Test fun `a name is given, taken away and refused`() {
        val p = Pretended(shelf())
        p.act(p.cover("b"), FileAction.Rename); assertEquals(HomeWindow.Naming("b.pdf", null, adding = false), p.home.window)
        p.on(HomeEvent.Named("Buyruq")); assertEquals("Buyruq", p.cover("b").label); assertNull(p.toast)
        p.act(p.cover("b"), FileAction.Rename); assertEquals("Buyruq", assertIs<HomeWindow.Naming>(p.home.window).title)
        p.on(HomeEvent.Named("b")); assertNull(p.store.library.favourites[1].title)
        p.act(p.file("a"), FileAction.Rename); p.store.refuses = true; p.on(HomeEvent.Named("X")); assertEquals(NOT_SAVED, p.toast); assertEquals("a", p.cover("a").label)
    }

    @Test fun `a star that is taken off comes back to its place`() {
        val p = Pretended(shelf())
        p.act(p.cover("b"), FileAction.Unfavourite); assertEquals(listOf("a", "c"), p.shelf())
        assertEquals(AppToast(1, REMOVED, "Qaytariş", 5000), p.now.toast)
        p.tapToast(); assertEquals(listOf("a", "b", "c"), p.shelf()); assertNull(p.now.toast)
        p.act(p.file("a"), FileAction.Unfavourite); assertEquals(listOf("b", "c"), p.shelf(), "from the list of files too"); assertFalse(p.file("a").starred)
        p.store.refuses = true; p.tapToast(); assertEquals(NOT_SAVED, p.toast)
        p.act(p.cover("b"), FileAction.Unfavourite); assertEquals(NOT_SAVED, p.toast); assertNull(p.now.toast!!.action); assertEquals(listOf("b", "c"), p.shelf())
    }

    @Test fun `the app's copy goes when it cannot be undone any more`() {
        val uri = "${COPY}b1/x.pdf"
        val p = Pretended(shelf(copied = true)); p.pass(10_000)
        p.act(p.cover(uri), FileAction.Unfavourite); assertEquals(listOf("b1"), p.store.gone)
        p.pass(5_400); assertEquals(emptyList(), p.phone.deleted)
        p.pass(200); assertEquals(listOf("${COPY}b1/x"), p.phone.deleted); assertEquals(emptyList(), p.store.gone); assertNull(p.now.toast, "an undo that is not one is not offered")

        val back = Pretended(shelf(copied = true)); back.pass(10_000)
        back.act(back.cover(uri), FileAction.Unfavourite); back.pass(2_000); back.tapToast(); assertEquals(emptyList(), back.store.gone)
        // off again, and another one meanwhile: the first removal's time must not end the second's
        back.act(back.cover(uri), FileAction.Unfavourite); back.pass(1_000); back.tapToast(); back.act(back.cover(uri), FileAction.Unfavourite)
        back.pass(3_000); assertEquals(emptyList(), back.phone.deleted); back.tapToast(); back.pass(20_000)
        assertEquals(emptyList(), back.phone.deleted); assertEquals(listOf("a", uri, "c"), back.shelf())
    }

    @Test fun `an undo in the last moment holds, whatever else waits for the thread`() {
        val p = Pretended(shelf(copied = true)); p.pass(10_000)
        p.act(p.cover("${COPY}b1/x.pdf"), FileAction.Unfavourite)
        p.time.advanceTimeBy(5_500)          // the timer is due and has not run
        p.model.on(ToastEvent.Action(p.now.toast!!.id)); p.pass(1_000)
        assertEquals(emptyList(), p.phone.deleted); assertEquals(3, p.shelf()!!.size)
    }

    @Test fun `copies that the last run left are deleted, but not at once and not before the lists are certain`() {
        val p = Pretended(shelf()) { store.gone += "old" }
        p.pass(5_900); assertEquals(emptyList(), p.phone.deleted); p.pass(200); assertEquals(listOf("${COPY}old/x"), p.phone.deleted)
        val unsure = Pretended(shelf().copy(isSource = false)) { store.gone += "old" }
        unsure.pass(60_000); assertEquals(emptyList(), unsure.phone.deleted); assertEquals(listOf("old"), unsure.store.gone)
        val soon = Pretended(shelf(copied = true).copy(isSource = false), pageWasLate = true)
        soon.act(soon.cover("${COPY}b1/x.pdf"), FileAction.Unfavourite); soon.pass(60_000); assertEquals(emptyList(), soon.phone.deleted)
        soon.store.library = soon.store.library.copy(isSource = true); soon.pass(6_100); assertEquals(1, soon.phone.deleted.size)
        // the undo of this run stands above what the last run left
        val again = Pretended(shelf(copied = true)) { store.gone += "b1" }
        again.pass(5_000); again.act(again.cover("${COPY}b1/x.pdf"), FileAction.Unfavourite); again.pass(2_000); assertEquals(emptyList(), again.phone.deleted)
        again.pass(4_000); assertEquals(1, again.phone.deleted.size)
    }

    @Test fun `what was taken off in a document can still be undone here, for the time that is left`() {
        val p = Pretended(shelf())
        p.model.removedInDocument("d", 1, 0); p.run(); assertNull(p.now.toast)
        p.model.removedInDocument("d", 1, 1_800); p.run(); assertEquals(AppToast(1, REMOVED, "Qaytariş", 1_800), p.now.toast)
        p.tapToast(); assertEquals(listOf("a", "d", "b", "c"), p.shelf())
        // nobody says that the toast is gone: no screen drew it
        p.model.removedInDocument("e", 1, 1_800); p.pass(1_700); assertNotNull(p.now.toast); p.pass(200); assertNull(p.now.toast, "the page has deleted the copy by now")
    }

    @Test fun `forgotten is forgotten, and when the store refuses it stays to be seen`() {
        val p = Pretended(three()); p.act(p.file("b"), FileAction.Forget); assertEquals(listOf("a", "c"), p.recent()); assertNull(p.now.toast)
        p.store.refuses = true; p.act(p.file("a"), FileAction.Forget); assertEquals(listOf("a", "c"), p.recent())
    }

    // ---------------------------------------------------------------- windows, Back, Settings

    @Test fun `Back closes one thing after another`() {
        val p = Pretended(shelf())
        p.on(HomeEvent.Searching(true)); p.on(HomeEvent.SearchTyped("a")); p.on(HomeEvent.Hold(p.file("a")))
        assertTrue(p.back()); assertNull(p.home.window); assertEquals("a", p.home.query)
        assertTrue(p.back()); assertEquals("", p.home.query); assertFalse(p.back())
        p.on(HomeEvent.Searching(true)); assertTrue(p.back(), "the field alone"); assertFalse(p.back())
        p.on(HomeEvent.SearchTyped("a")); p.on(HomeEvent.Settings); assertEquals("" to true, p.home.query to p.now.inSettings)
        p.on(SettingsEvent.Languages); assertTrue(p.back()); assertNull(p.now.settings.window); assertTrue(p.now.inSettings)
        assertTrue(p.back()); assertFalse(p.now.inSettings); assertFalse(p.back())
    }

    @Test fun `the page behind Settings hears nothing but which pictures are in sight`() {
        val p = Pretended(shelf()); val file = p.file("a")
        p.on(HomeEvent.Settings); p.on(HomeEvent.Open(file)); p.on(HomeEvent.Hold(file)); assertEquals(emptyList(), p.phone.went); assertNull(p.home.window)
        p.on(SettingsEvent.Back); p.on(SettingsEvent.NightReading(true)); assertFalse(p.now.settings.nightReading)
    }

    @Test fun `a setting is what is stored`() {
        val p = Pretended(); p.on(HomeEvent.Settings)
        p.on(SettingsEvent.ThemePicked(ThemeChoice.Dark)); p.on(SettingsEvent.NightReading(true)); p.on(SettingsEvent.KeepAwake(true)); p.on(SettingsEvent.FilePictures(false))
        assertEquals(HomeSettings(null, "dark", true, true, false), p.store.library.settings)
        assertEquals(SettingsState(Lang.UZ, ThemeChoice.Dark, TextSetting(1f), true, true, false, "3.13.0"), p.now.settings)
        p.store.refuses = true; p.on(SettingsEvent.ThemePicked(ThemeChoice.Light)); p.on(SettingsEvent.KeepAwake(false))
        assertEquals(ThemeChoice.Dark to true, p.now.settings.theme to p.now.settings.keepAwake)
        // and the page's words for them
        val words = listOf(Choice.Language("kaa"), Choice.Theme("light"), Choice.NightReading(true), Choice.KeepAwake(false), Choice.FilePictures(false)).associate { it.stored() }
        assertEquals(listOf("kaa", "light", "1", "0", "0"), listOf(WebSetting.LANGUAGE, WebSetting.THEME, WebSetting.NIGHT_READING, WebSetting.KEEP_AWAKE, WebSetting.FILE_PICTURES).map { words[it] })
        assertEquals(HomeSettings("kaa", "light", nightReading = true, keepAwake = false, filePictures = false), settingsFrom { words[it] }); assertEquals(HomeSettings(), settingsFrom { null })
    }

    @Test fun `a language changes every word at once, and without one it is the phone's`() {
        val p = Pretended(three()) { phone.language = "ru-RU" }; assertEquals(Lang.RU to "Сегодня", p.home.lang to p.home.lists!!.days[0].title)
        p.on(HomeEvent.Settings); p.on(SettingsEvent.Languages); p.on(SettingsEvent.LanguagePicked(Lang.EN))
        assertNull(p.now.settings.window); assertEquals(listOf(Lang.EN, Lang.EN), listOf(p.home.lang, p.now.settings.lang)); assertEquals("Today", p.home.lists!!.days[0].title)
        val q = Pretended(three()); q.phone.language = "en-US"; q.model.phoneChanged(); q.run(); assertEquals(Lang.EN, q.home.lang)
    }

    @Test fun `a size of the text shows at once and the menu stays for the next one, until it is closed`() {
        val p = Pretended(three()); p.on(HomeEvent.Settings); p.on(SettingsEvent.TextSizes); assertEquals(SettingsWindow.TextSizes, p.now.settings.window)
        for ((choice, used) in listOf(TextChoice.P200 to 2f, TextChoice.P115 to 1.15f, TextChoice.Phone to 1f, TextChoice.P150 to 1.5f)) {
            p.on(SettingsEvent.TextSizePicked(choice))
            assertEquals(Triple(choice, used, SettingsWindow.TextSizes), p.now.settings.run { Triple(text!!.choice, text!!.used, window) }); assertTrue(p.now.inSettings)
        }
        p.on(SettingsEvent.Languages); assertEquals(SettingsWindow.TextSizes, p.now.settings.window, "one at a time")
        assertTrue(p.back()); assertNull(p.now.settings.window); assertTrue(p.now.inSettings); assertEquals(TextChoice.P150, p.now.settings.text!!.choice)
        p.on(SettingsEvent.TextSizes); p.on(SettingsEvent.WindowClosed); assertNull(p.now.settings.window)
    }

    @Test fun `the size of the text is there before the store has said anything`() {
        assertEquals(TextSetting(1f, TextChoice.P175), Pretended(three(), text = TextSetting(1f, TextChoice.P175)) { stuck = true }.now.settings.text)
    }

    @Test fun `the phone's font size counts until one is chosen, and again when that is taken back`() {
        val p = Pretended(three()); fun used() = p.now.settings.text!!.used
        p.model.textSize(TextSetting(1.3f)); assertEquals(1.3f, used()); assertEquals("a", p.recent()!!.first(), "nothing else changes")
        p.on(HomeEvent.Settings); p.on(SettingsEvent.TextSizePicked(TextChoice.P100)); assertEquals(1f, used())
        p.model.textSize(TextSetting(1.5f, TextChoice.P100)); assertEquals(1f, used())
        p.on(SettingsEvent.ThemePicked(ThemeChoice.Dark)); assertEquals(1f, used(), "what the store says of the other settings has nothing to do with it")
        p.on(SettingsEvent.TextSizePicked(TextChoice.Phone)); assertEquals(1.5f, used())
        p.phone.stops = IllegalStateException(); p.on(SettingsEvent.TextSizePicked(TextChoice.P200)); assertEquals(1.5f, used()); assertEquals(listOf("home.text"), p.phone.failures)
    }

    @Test fun `links lead away once, like files`() {
        val p = Pretended(); p.on(HomeEvent.Settings)
        p.on(SettingsEvent.PrivacyPolicy); p.on(SettingsEvent.PrivacyPolicy); p.on(SettingsEvent.Licences); p.on(SettingsEvent.Back); p.on(SettingsEvent.Languages)
        assertEquals(listOf("privacy"), p.phone.went); assertTrue(p.now.inSettings); assertNull(p.now.settings.window)
        p.inFront(); p.on(SettingsEvent.Licences); assertEquals(listOf("privacy", "licences"), p.phone.went)
    }

    @Test fun `back to the old home page, once, and the sheet goes`() {
        val p = Pretended(); p.on(HomeEvent.Settings); p.on(SettingsEvent.Diagnosis); p.on(SettingsEvent.OldHome); p.on(SettingsEvent.OldHome)
        assertEquals(listOf("old"), p.phone.went); assertNull(p.now.settings.window)
        p.inFront(); p.on(SettingsEvent.Diagnosis); assertTrue(assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).oldHome); p.on(SettingsEvent.WindowClosed)
        p.phone.old = false; p.on(SettingsEvent.Diagnosis); assertFalse(assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).oldHome, "where it cannot be had it is not offered")
    }
    @Test fun `Diagnostika shows the phone at once and the copy when it answers, eight seconds at the most`() {
        val counts = StoreCheck.Counts(StoreCheck.Count(1, 1), StoreCheck.Count(1, 1), StoreCheck.Count(0, 0), StoreCheck.Count(0, 0), 0, 0)
        val p = Pretended(); p.store.answer = { counts }; p.on(HomeEvent.Settings); p.on(SettingsEvent.Diagnosis)
        val sheet = assertIs<SettingsWindow.Diagnosis>(p.now.settings.window); assertEquals(1 to counts, sheet.about.page.size to sheet.store)
        p.on(SettingsEvent.CopyDiagnosis("text")); assertEquals("Nusxa olindi", p.toast); assertEquals(listOf("text"), p.phone.copied)
        p.phone.clipboard = false; p.on(SettingsEvent.CopyDiagnosis("text")); assertEquals("Nusxa olib bölmadi", p.toast)
        p.on(SettingsEvent.ClearJournals); assertEquals("Jurnal tozalandi", p.toast)
        assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).let { assertTrue(it.about.noErrors); assertEquals(counts, it.store) }
        p.on(SettingsEvent.WindowClosed); assertNull(p.now.settings.window)
        p.stuck = true; p.on(SettingsEvent.Diagnosis); p.pass(7_900); assertNull(assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).store)
        p.pass(200); assertEquals(StoreCheck.Failed, assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).store)
        p.stuck = false; p.run(); p.on(SettingsEvent.WindowClosed)
        p.store.answer = { error("no") }; p.on(SettingsEvent.Diagnosis); assertEquals(StoreCheck.Failed, assertIs<SettingsWindow.Diagnosis>(p.now.settings.window).store)
    }

    @Test fun `the undo and the messages end when the screen says so, each only its own`() {
        val p = Pretended(shelf()); p.act(p.cover("b"), FileAction.Unfavourite); val first = p.now.toast!!.id
        p.act(p.cover("c"), FileAction.Unfavourite); p.model.on(ToastEvent.Gone(first)); assertNotNull(p.now.toast); p.model.on(ToastEvent.Action(first)); p.run(); assertEquals(listOf("a"), p.shelf())
        p.model.on(ToastEvent.Gone(p.now.toast!!.id)); assertNull(p.now.toast)
    }
}
