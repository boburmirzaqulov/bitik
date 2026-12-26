package uz.bitik.home

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.components.FileFamily
import uz.bitik.rules.SHELF_FOLD

internal fun file(key: String, shelf: Boolean = false) = HomeFile(shelf, key, null, key, key, key, "", "PDF", FileFamily.Pdf, pictureKey = key)
private fun files(n: Int) = List(n) { file("f$it", shelf = true) }

class HomeEntriesTest {
    private val days = listOf(HomeDay("Bugun", listOf(file("a"), file("b"))), HomeDay("Keça", listOf(file("c"))))

    @Test fun `the shelf, then every day with its files`() {
        val e = homeEntries(files(3), days, searching = false, open = false, columns = 3)
        assertEquals(listOf("shelf", "strip", "day Bugun 1", "a", "b", "day Keça 1", "c"), e.map { it.key })
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 1), e.filterIsInstance<HomeEntry.Row>().map { it.index to it.count })
        assertTrue(e.filterIsInstance<HomeEntry.DayTitle>().none { it.first })
        assertTrue((homeEntries(emptyList(), days, false, false, 3)[0] as HomeEntry.DayTitle).first)
    }

    @Test fun `only more favourites than fit a glance fold, and only these unfold into rows`() {
        fun shelf(n: Int, open: Boolean, searching: Boolean = false) = homeEntries(files(n), emptyList(), searching, open, 3)
        assertEquals(HomeEntry.ShelfTitle(SHELF_FOLD, open = false, foldable = false), shelf(SHELF_FOLD, open = true)[0])
        assertTrue(shelf(SHELF_FOLD, open = true)[1] is HomeEntry.Strip)
        val n = SHELF_FOLD + 1
        assertEquals(HomeEntry.ShelfTitle(n, open = false, foldable = true), shelf(n, open = false)[0])
        val rows = shelf(n, open = true).filterIsInstance<HomeEntry.Covers>()
        assertEquals(n, rows.sumOf { it.files.size })
        assertEquals((n + 2) / 3, rows.size)
        assertEquals(listOf(rows.last()), rows.filter { it.last })
        // found ones are a card of rows, folded or not
        assertEquals(List(n) { it to n }, shelf(n, open = true, searching = true).filterIsInstance<HomeEntry.Row>().map { it.index to it.count })
    }

    @Test fun `only a search says that there is nothing`() {
        assertEquals(listOf<HomeEntry>(HomeEntry.Nothing), homeEntries(emptyList(), emptyList(), searching = true, open = false, columns = 3))
        assertEquals(emptyList(), homeEntries(emptyList(), emptyList(), searching = false, open = false, columns = 3))
    }
}

class LeavingTest {
    private fun of(vararg s: String) = s.toList()
    private val l = Leaving<String> { it }

    @Test fun `a file that goes stays at its place until it is gone`() {
        assertEquals(of("a", "b", "c"), l.of(of("a", "b", "c"), "", 1))
        assertEquals(of("a", "b", "c"), l.of(of("a", "c"), "", 1))
        // and the next one before that is over, its neighbour
        assertEquals(of("a", "b", "c"), l.of(of("a"), "", 1))
        l.done("b"); l.done("c")
        assertEquals(of("a"), l.of(of("a"), "", 1))
    }

    @Test fun `the first of two that go is gone before the second`() {
        l.of(of("a", "b", "c", "d"), "", 1)
        l.of(of("a", "c", "d"), "", 1)
        assertEquals(of("a", "b", "c", "d"), l.of(of("a", "d"), "", 1))
        l.done("b")
        assertEquals(of("a", "c", "d"), l.of(of("a", "d"), "", 1), "the second has not finished")
        l.done("a")          // nothing of the kind is going
        l.done("c")
        assertEquals(of("a", "d"), l.of(of("a", "d"), "", 1))
    }

    @Test fun `the first and the last go like the others`() {
        l.of(of("a", "b", "c"), "", 1)
        assertEquals(of("a", "b", "c"), l.of(of("b", "c"), "", 1))
        l.done("a")
        assertEquals(of("b", "c"), l.of(of("b"), "", 1))
    }

    @Test fun `what comes back while it goes is there once`() {
        l.of(of("a", "b", "c"), "", 1)
        l.of(of("a", "c"), "", 1)
        assertEquals(of("a", "b", "c"), l.of(of("a", "b", "c"), "", 1))
        assertEquals(null, l["b"])
    }

    @Test fun `another search, several files, a new file - all these are another list`() {
        l.of(of("a", "b", "c"), "", 1)
        assertEquals(of("a", "c"), l.of(of("a", "c"), "x", 1), "the search")
        assertEquals(of("a", "b", "c", "d"), l.of(of("a", "b", "c", "d"), "x", 1))
        assertEquals(of("a", "d"), l.of(of("a", "d"), "x", 1), "two at once")
        assertEquals(of("e", "a"), l.of(of("e", "a"), "x", 1), "one for another")
    }

    @Test fun `the first list there is has nothing that goes`() {
        assertEquals(of("a"), l.of(of("a"), "", 1))
        assertTrue(l.all.isEmpty())
    }
}
