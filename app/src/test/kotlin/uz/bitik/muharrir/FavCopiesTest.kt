package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Private copies of favourites that no list names any longer: none is deleted for that alone, and none stays for ever. */
class FavCopiesTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var root: File
    private lateinit var aside: File
    private val day = 24 * 3600 * 1000L
    private var now = 1_766_500_000_000L

    @Before fun open() { root = File(folder.root, "files/fav"); aside = File(folder.root, "no_backup/fav.old") }

    private fun copy(id: String, age: Long = 8 * day) = File(root, id).let { d -> d.mkdirs(); File(d, "Maxfiy.pdf").writeText("matn $id"); d.setLastModified(now - age) }
    private fun names(dir: File) = dir.list().orEmpty().sorted()
    private fun prune(vararg keep: String) = FavCopies.prune(root, aside, keep.joinToString("") { "[content://uz.bitik.muharrir.fav/$it/Maxfiy.pdf]" }, now)

    @Test fun `what is not named is set aside, and deleted a month later`() {
        for (id in listOf("a1", "b2", "c3")) copy(id)
        assertEquals(FavCopies.Pruned(aside = 2, back = 0, gone = 0), prune("a1"))
        assertEquals(listOf("a1"), names(root)); assertEquals(listOf("b2", "c3"), names(aside))
        now += 29 * day
        assertEquals(FavCopies.Pruned(0, 0, 0), prune("a1")); assertEquals("the month begins when it is set aside", listOf("b2", "c3"), names(aside))
        now += 2 * day
        assertEquals(FavCopies.Pruned(0, 0, 2), prune("a1")); assertEquals(emptyList<String>(), names(aside)); assertEquals(listOf("a1"), names(root))
    }

    @Test fun `the folder that is deleted is the one the store was asked about`() {
        copy("a1"); File(root, "a1/ichki").mkdirs()
        assertEquals(File(root, "a1"), FavCopies.folder(root, listOf("a1", "Maxfiy.pdf")))
        for (parts in listOf(listOf("a1/ichki", "x"), listOf("../fav/a1", "x"), listOf("..", "x"), listOf(".", "x"), listOf("", "x"), listOf("a1"), listOf("a1", "b", "c"), emptyList()))
            assertEquals("$parts", null, FavCopies.folder(root, parts))
    }

    @Test fun `a list that names it again brings it back`() {
        copy("a1"); copy("b2"); prune()
        assertEquals(FavCopies.Pruned(0, 1, 0), prune("a1"))
        assertEquals("matn a1", File(root, "a1/Maxfiy.pdf").readText()); assertEquals(listOf("b2"), names(aside))
        now += 40 * day; copy("b2")          // there again by itself: the one that is in use stays
        assertEquals(FavCopies.Pruned(0, 0, 1), prune("a1", "b2")); assertEquals(listOf("a1", "b2"), names(root)); assertEquals(emptyList<String>(), names(aside))
    }

    @Test fun `a name is a whole name`() {
        for (id in listOf("a1", "a12", "1")) copy(id)
        assertEquals(FavCopies.Pruned(2, 0, 0), prune("a12")); assertEquals(listOf("a12"), names(root))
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
}
