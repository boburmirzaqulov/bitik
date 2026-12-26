package uz.bitik.data

import org.junit.After
import org.junit.Before
import org.junit.Test
import uz.bitik.data.Pocket.Companion.fav
import uz.bitik.data.Pocket.Companion.list
import uz.bitik.data.Pocket.Companion.page
import uz.bitik.rules.Favourite
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** What a native screen does to the lists, over the real store: the texts are the page's, and what it does not know stays. */
class LibraryEditsTest {
    private val root: File = File.createTempFile("bitik", "edits").also { it.delete(); it.mkdirs() }
    private lateinit var p: Pocket
    private val edits get() = LibraryEdits(p.store)
    private val favourites get() = p.store.library.value.favourites
    private fun named(uri: String) = favourites.first { it.uri == "content://$uri" }

    @Before fun start() { p = Pocket(root, ::TestPlainFile) { testDatabase(it) }.start() }
    @After fun clean() { p.kill(); root.deleteRecursively() }

    private fun with(vararg values: Pair<String, String>) { assertNotNull(p.store.move(page(*values))) }

    @Test fun `a favourite is written as the page writes it, and comes first`() {
        with(WebKeys.FAVOURITES to list(fav("a", 1), fav("b", 2)))
        val f = Favourite("f9", "content://c", "content://c", "\"1\".pdf", "Şartnoma", "pdf", "application/pdf", 81, 1_766_500_000_000, false, "")
        assertTrue(edits.addFavourite(f))
        assertEquals(list("""{"id":"f9","uri":"content://c","src":"content://c","name":"\"1\".pdf","mime":"application/pdf","size":81,"t":1766500000000,"copied":false,"title":"Şartnoma"}""", fav("a", 1), fav("b", 2)), p.text(WebKeys.FAVOURITES))
        assertTrue(edits.addFavourite(f.copy(id = "f10", uri = "content://b", src = null, title = null, size = null, addedAt = 1_766_500_000_001)), "the same file again")
        assertEquals(listOf("f10", "f9", "fa"), favourites.map { it.id })
    }

    @Test fun `a name is given and taken, and what this version does not know in the record stays`() {
        with(WebKeys.FAVOURITES to list(fav("a", 1), """{"id":"fb","new":{"x":[1]},"uri":"content://b","name":"b.pdf","t":2}"""))
        assertTrue(edits.renameFavourite(named("b"), "A \"b\""))
        assertEquals("""{"id":"fb","new":{"x":[1]},"uri":"content://b","name":"b.pdf","t":2,"title":"A \"b\""}""", JsonText.items(p.text(WebKeys.FAVOURITES)!!)!![1])
        assertTrue(edits.renameFavourite(named("b"), null)); assertNull(named("b").title)
        val b = named("b"); assertNotNull(edits.removeFavourite(b))
        assertTrue(edits.renameFavourite(b, "x")); assertEquals(1, favourites.size, "a name brings nothing back")
    }

    @Test fun `taken off and put back it is the same record at the same place`() {
        val before = list(fav("a", 1), """{"id":"fb","uri":"content://b","name":"b.pdf","t":2,"later":true}""", fav("c", 3))
        with(WebKeys.FAVOURITES to before)
        val b = named("b"); val r = assertNotNull(edits.removeFavourite(b))
        assertEquals(listOf("content://a", "content://c"), favourites.map { it.uri })
        assertSame(LibraryEdits.NONE, edits.removeFavourite(b), "somebody was faster")
        assertTrue(edits.restoreFavourite(r)); assertEquals(before, p.text(WebKeys.FAVOURITES))
        assertTrue(edits.restoreFavourite(r)); assertEquals(3, favourites.size, "once is enough")
        // the last one of a list that has become shorter, and one that a page took off
        val c = assertNotNull(edits.removeFavourite(named("c"))); edits.removeFavourite(named("a"))
        assertTrue(edits.restoreFavourite(c)); assertEquals(listOf("fb", "fc"), favourites.map { it.id })
        assertTrue(edits.restoreFavourite(assertNotNull(edits.removedByPage(fav("a", 1), 0)))); assertEquals("fa", favourites[0].id)
        assertNull(edits.removedByPage("{\"id\":", 0))
    }

    @Test fun `what somebody else did meanwhile stays`() {
        with(WebKeys.RECENT to list(fav("a", 3), fav("b", 2), fav("c", 1)))
        assertTrue(edits.forgetRecent("content://b"))
        p.store.change(WebKeys.RECENT, list(fav("a", 3), fav("b", 2), fav("c", 1)), list(fav("d", 4), fav("a", 3), fav("b", 2), fav("c", 1)))
        assertEquals(listOf("content://d", "content://a", "content://c"), p.store.library.value.recentFiles.map { it.uri })
        assertTrue(edits.forgetRecent("content://nobody"))
    }

    @Test fun `what the store refuses is answered so, and the list stays as it is`() {
        val before = list(fav("a", 1), fav("b", 2))
        with(WebKeys.FAVOURITES to before)
        val huge = "x".repeat(LibraryStore.MAX_LENGTH)
        assertFalse(edits.addFavourite(Favourite("fc", "content://c", null, huge, null, "", "", 1, 3, false, "")))
        assertFalse(edits.renameFavourite(named("a"), huge))
        assertFalse(edits.restoreFavourite(assertNotNull(edits.removedByPage(fav("d", 1, huge), 0))))
        assertFalse(edits.set(WebSetting.THEME, huge + "x"))
        assertEquals(before, p.text(WebKeys.FAVOURITES))
    }

    @Test fun `settings, pictures and copies that wait to be deleted`() {
        val id = "0123456789abcdef01234567"
        with(WebKeys.THUMBNAILS to """{"a|1":{"id":"$id","t":1,"k":"c"},"b|1":{"id":"${id.reversed()}","t":2,"k":"p"}}""", "bitik.theme" to "dark")
        assertEquals("dark", p.store.library.value.setting(WebSetting.THEME))
        assertTrue(edits.set(WebSetting.THEME, "light") && edits.set(WebSetting.NIGHT_READING, "1"))
        assertEquals("light" to "1", p.store.library.value.run { setting(WebSetting.THEME) to setting(WebSetting.NIGHT_READING) })
        assertEquals(listOf(id), edits.dropPictures(listOf("a|1", "x|1"))); assertEquals(emptyList(), edits.dropPictures(listOf("a|1")))
        assertEquals(setOf("b|1"), p.store.library.value.thumbnails.keys)
        assertEquals(listOf(id.reversed()), edits.dropPictures(listOf("b|1"))); assertNull(p.text(WebKeys.THUMBNAILS))
        edits.setCopyGone("x1", true); edits.setCopyGone("x2", true); edits.setCopyGone("x1", true)
        assertEquals(listOf("x2", "x1"), edits.goneCopies.sortedDescending()); edits.setCopyGone("x1", false); assertEquals(listOf("x2"), edits.goneCopies)
        edits.setCopyGone("x2", false); assertNull(p.text(WebKeys.GONE))
        p.set(WebKeys.GONE, """["x3","../x","a/b",""]"""); assertEquals(listOf("x3"), edits.goneCopies)
    }

    @Test fun `nothing is known before the files are read`() {
        val s = LibraryStore(StoreFiles(File(root, "n.db"), File(root, "n.copy"), File(root, "n.aside"), { testDatabase(it) }, ::TestPlainFile), { _, _ -> }, { 1L }) { _, _ -> }
        assertFalse(s.library.value.read); s.load(); assertTrue(s.library.value.read); assertFalse(s.library.value.moved)
    }
}
