package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Private copies of favourites that the page no longer names: none is deleted at its word, and none stays for ever. */
class FavCopiesTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var root: File
    private lateinit var aside: File
    private val day = 24 * 3600 * 1000L
    private var now = 1_766_500_000_000L

    @Before fun open() { root = File(folder.root, "files/fav"); aside = File(folder.root, "no_backup/fav.old") }

    private fun copy(id: String, age: Long = 8 * day) = File(root, id).let { d -> d.mkdirs(); File(d, "Maxfiy.pdf").writeText("matn $id"); d.setLastModified(now - age) }
    private fun names(dir: File) = dir.list().orEmpty().sorted()
    private fun prune(vararg keep: String, known: String = "") = FavCopies.prune(root, aside, keep.toSet(), known, now)

    @Test fun `what is not named is set aside, and deleted a month later`() {
        for (id in listOf("a1", "b2", "c3")) copy(id)
        assertEquals(FavCopies.Pruned(aside = 2, back = 0, gone = 0), prune("a1"))
        assertEquals(listOf("a1"), names(root)); assertEquals(listOf("b2", "c3"), names(aside))
        now += 29 * day
        assertEquals(FavCopies.Pruned(0, 0, 0), prune("a1")); assertEquals("the month begins when it is set aside", listOf("b2", "c3"), names(aside))
        now += 2 * day
        assertEquals(FavCopies.Pruned(0, 0, 2), prune("a1")); assertEquals(emptyList<String>(), names(aside)); assertEquals(listOf("a1"), names(root))
    }

    @Test fun `a list that names it again brings it back`() {
        copy("a1"); copy("b2"); prune()
        assertEquals(FavCopies.Pruned(0, 1, 0), prune("a1"))
        assertEquals("matn a1", File(root, "a1/Maxfiy.pdf").readText()); assertEquals(listOf("b2"), names(aside))
        now += 40 * day; copy("b2")          // there again by itself: the one that is in use stays
        assertEquals(FavCopies.Pruned(0, 0, 1), prune("a1", "b2")); assertEquals(listOf("a1", "b2"), names(root)); assertEquals(emptyList<String>(), names(aside))
    }

    @Test fun `copies of the last good list stay where they are, however long`() {
        copy("a1"); copy("b2"); copy("c3"); prune("a1", "b2"); now += 60 * day
        val known = """[{"uri":"content://uz.bitik.muharrir.fav/b2/Maxfiy.pdf"},{"uri":"content://uz.bitik.muharrir.fav/c3/Maxfiy.pdf"}]"""
        assertEquals("c3 was set aside before", FavCopies.Pruned(0, 1, 0), prune("a1", known = known))
        assertEquals(listOf("a1", "b2", "c3"), names(root))
    }

    @Test fun `a copy that is being made is left alone`() {
        copy("a1", age = 60_000); copy("b2", age = -5 * day); copy("c3", age = 6 * day)          // the second: the clock was put back
        assertEquals(FavCopies.Pruned(0, 0, 0), prune()); assertEquals(listOf("a1", "b2", "c3"), names(root))
    }

    @Test fun `no folder, or one that cannot be moved, is no failure`() {
        assertEquals(FavCopies.Pruned(0, 0, 0), prune("a1"))
        copy("a1"); aside.parentFile!!.mkdirs(); aside.writeText("not a folder")
        assertEquals(FavCopies.Pruned(0, 0, 0), prune()); assertTrue(File(root, "a1/Maxfiy.pdf").isFile)
    }

    @Test fun `ids are read from whole addresses only`() {
        val own = "content://uz.bitik.muharrir.fav/"
        assertEquals(setOf("00ff", "a1"), FavCopies.ids(listOf(own + "00ff/Maxfiy%20nom.pdf", "content://docs/1", own + "a1/a.pdf")))
        for (bad in listOf(null, "", 5, own, own + "00ff", own + "/a.pdf", own + "a/b/c.pdf")) assertEquals("$bad", null, FavCopies.ids(listOf(own + "a1/a.pdf", bad)))
        assertEquals(emptySet<String>(), FavCopies.ids(emptyList<Any>()))
    }
}
