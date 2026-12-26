package uz.bitik.home

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.home.language.LanguageEvent
import uz.bitik.home.language.LanguageState
import uz.bitik.i18n.Lang

/** The window in which a new user chooses a language: once, and nobody else ever sees it. */
class FirstLanguageTest {
    private val nothing = Books(isSource = false)
    private fun new(books: Books = nothing, prepare: Pretended.() -> Unit = {}) = Pretended(books, isNew = true, asksLanguage = true, prepare = prepare)

    @Test fun `the phone's language is chosen already, another one changes the window's words, and the button stores it`() {
        val p = new { phone.language = "uz-Cyrl-UZ" }
        assertEquals(LanguageState(Lang.UZC), p.now.language)
        p.on(LanguageEvent.Picked(Lang.RU)); assertEquals(LanguageState(Lang.RU), p.now.language); assertNull(p.store.library.settings.language, "not before the button")
        p.on(LanguageEvent.Picked(Lang.KAA)); p.on(LanguageEvent.Continue)
        assertNull(p.now.language); assertEquals("kaa", p.store.library.settings.language); assertEquals(1, p.phone.chosen)
        assertEquals(Lang.KAA to true, p.home.lang to p.home.lists!!.firstRun, "the welcome follows"); assertEquals(Lang.KAA, p.now.settings.lang)
        assertEquals(LanguageState(Lang.UZ), new { phone.language = "de-DE" }.now.language)
    }

    @Test fun `the button alone chooses what was chosen already, once`() {
        val p = new { phone.language = "ru-RU" }
        p.model.on(LanguageEvent.Continue); p.model.on(LanguageEvent.Continue); p.model.on(LanguageEvent.Picked(Lang.EN)); p.run()
        assertEquals("ru", p.store.library.settings.language); assertNull(p.now.language); assertEquals(Lang.RU, p.home.lang); assertEquals(1, p.store.choices)
        p.phone.language = "en-US"; p.model.phoneChanged(); p.run(); assertEquals(Lang.RU, p.home.lang, "it was a choice")
    }

    @Test fun `Back chooses nothing, and the page under it hears nothing`() {
        val p = new(nothing.copy(recent = listOf(recentFile("a")))); val file = p.file("a")
        p.on(LanguageEvent.Picked(Lang.EN)); assertFalse(p.back()); assertNotNull(p.now.language); assertNull(p.store.library.settings.language); assertEquals(0, p.phone.chosen)
        for (e in listOf(HomeEvent.Open(file), HomeEvent.PickFile, HomeEvent.Settings, HomeEvent.Hold(file))) p.on(e)
        assertEquals(emptyList(), p.phone.went); assertFalse(p.now.inSettings); assertNull(p.home.window)
        p.inFront(); assertEquals(Lang.EN, p.now.language!!.lang, "back in the same process it is as it was left")
    }

    @Test fun `the phone's language changes under it`() {
        val p = new(); p.phone.language = "ru-RU"; p.model.phoneChanged(); p.run(); assertEquals(Lang.RU, p.now.language!!.lang)
        p.on(LanguageEvent.Picked(Lang.EN)); p.phone.language = "uz-UZ"; p.model.phoneChanged(); p.run(); assertEquals(Lang.EN, p.now.language!!.lang)
    }

    @Test fun `who has chosen elsewhere is not asked, and nobody else ever is`() {
        val p = new(Books(settings = HomeSettings(language = "ru"))); assertNull(p.now.language); assertEquals(1, p.phone.chosen)
        val meanwhile = new(); meanwhile.store.library = Books(settings = HomeSettings(language = "en")); meanwhile.run(); assertNull(meanwhile.now.language); assertEquals(Lang.EN, meanwhile.home.lang)
        for (books in listOf(Books(), nothing, Books(isRead = false, isWhole = false, isSource = false))) { val q = Pretended(books); assertNull(q.now.language); q.pass(20_000); assertNull(q.now.language); assertEquals(0, q.phone.chosen) }
        // chosen, and then the choice is gone from the store: not a second time
        val again = new(); again.on(LanguageEvent.Continue); again.store.library = nothing; again.run(); assertNull(again.now.language)
    }

    @Test fun `nothing is shown before it is known, and a store that cannot be read asks nothing`() {
        val p = new(Books(isRead = false, isWhole = false, isSource = false)); assertEquals(false, p.now.language?.ready)
        p.on(LanguageEvent.Continue); assertNull(p.store.library.settings.language)
        p.store.library = nothing.copy(isWhole = false); p.run(); assertEquals(false, p.now.language?.ready, "the second file alone does not know")
        p.store.library = nothing; p.run(); assertEquals(true, p.now.language?.ready)

        val ill = new(nothing.copy(isWhole = false)); ill.pass(HomeModel.STORE_COMES_MS - 1); assertNotNull(ill.now.language); ill.pass(1); assertNull(ill.now.language)
        ill.store.library = nothing; ill.run(); assertNull(ill.now.language, "it does not come over a page that is in use"); assertEquals(0, ill.phone.chosen, "but the next start asks")
    }

    @Test fun `a store that refuses the answer locks nobody out`() {
        val p = new(); p.store.refuses = true; p.on(LanguageEvent.Picked(Lang.EN)); p.on(LanguageEvent.Continue)
        assertNull(p.now.language); assertEquals(Lang.UZ, p.home.lang, "what is stored"); assertEquals(0, p.phone.chosen)
        p.on(HomeEvent.PickFile); assertEquals(listOf("pick"), p.phone.went)
    }

    @Test fun `lists that cannot be made do not hold the window`() {
        val broken = object : AbstractList<uz.bitik.rules.RecentFile>() { override val size get() = 1; override fun get(index: Int) = error("no") }
        val p = new(nothing.copy(recent = broken)); assertTrue(p.now.language!!.ready)
        p.on(LanguageEvent.Picked(Lang.EN)); p.on(LanguageEvent.Continue); assertNull(p.now.language); assertEquals(Lang.EN to Lang.EN, p.home.lang to p.now.settings.lang); assertEquals(1, p.phone.chosen)
        // nor lists that take long, and the page under it does not speak the old language meanwhile
        val slow = new(nothing.copy(recent = listOf(recentFile("a")))); slow.on(LanguageEvent.Picked(Lang.RU)); slow.stuck = true; slow.on(LanguageEvent.Continue)
        assertNull(slow.now.language); assertEquals(Lang.RU to null, slow.home.lang to slow.home.lists); slow.stuck = false; slow.run(); assertEquals(listOf("a"), slow.recent())
    }

    @Test fun `the question is answered only when the language is on the disk`() {
        val p = new(); p.store.isKept = false; p.on(LanguageEvent.Continue); assertNull(p.now.language); assertEquals(0, p.phone.chosen, "the next start asks, or finds it")
        val next = new(p.store.library); assertNull(next.now.language); assertEquals(1, next.phone.chosen)
    }

    @Test fun `on a scope that begins at once everything is there already`() {
        val p = Pretended(Books(recent = listOf(recentFile("a")), favourites = listOf(star("s"))), asksLanguage = true, atOnce = true) { store.gone += "old" }
        assertTrue(p.now.language!!.ready); p.on(LanguageEvent.Continue); assertEquals(listOf("a") to listOf("s"), p.recent() to p.shelf()); p.pass(10_000); assertEquals(emptyList(), p.phone.failures); assertEquals(1, p.phone.deleted.size)
    }
}
