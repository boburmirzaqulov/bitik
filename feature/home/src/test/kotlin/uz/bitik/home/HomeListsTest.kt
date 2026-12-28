package uz.bitik.home

import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.components.FileFamily
import uz.bitik.i18n.Lang
import uz.bitik.rules.Family
import uz.bitik.rules.Favourite
import uz.bitik.rules.ReadingPosition
import uz.bitik.rules.RecentFile
import uz.bitik.rules.fileKey

private val ZONE = TimeZone.getTimeZone("Asia/Tashkent")
/** 2026-07-15, 15:00 in Tashkent */
private const val NOW = 1_784_109_600_000L
private const val HOUR = 3_600_000L

private fun recent(uri: String, name: String, hoursAgo: Long = 1, size: Long? = 1000) =
    RecentFile(uri, name, name.substringAfterLast('.', ""), "", size, NOW - hoursAgo * HOUR, fileKey(name, size))
private fun favourite(uri: String, name: String, title: String? = null, id: String? = "f-$uri", src: String? = null) =
    Favourite(id, uri, src, name, title, name.substringAfterLast('.', ""), "", 1000, NOW, false, fileKey(name, 1000))
private fun lists(files: List<RecentFile> = emptyList(), favourites: List<Favourite> = emptyList(), query: String = "", missing: Set<String> = emptySet(), positions: Map<String, ReadingPosition> = emptyMap(), lang: Lang = Lang.UZ) =
    homeLists(files, favourites, positions, missing, query, NOW, ZONE, lang)

class HomeListsTest {
    @Test fun `a file has its words, its day and its time`() {
        val l = lists(listOf(recent("a", "Hisobot.xlsx"), recent("b", "Buyruq.pdf", 24)))
        assertEquals(listOf("Bugun", "Keça"), l.days.map { it.title })
        val file = l.days[0].files.single()
        assertEquals(listOf("Hisobot.xlsx", "XLSX", "14:00"), listOf(file.name, file.tag, file.time))
        assertTrue(file.meta.startsWith("Excel · "), file.meta)
        assertEquals(FileFamily.Sheet, file.family)
        assertFalse(file.shelf || file.starred || l.searching || l.firstRun)
        assertEquals("Сегодня", lists(listOf(recent("a", "Hisobot.xlsx")), lang = Lang.RU).days[0].title)
    }

    @Test fun `the welcome is for somebody who has no file at all, not for a search without an answer`() {
        assertTrue(lists().firstRun)
        assertTrue(lists(query = "x").firstRun)
        assertFalse(lists(listOf(recent("a", "a.pdf"))).firstRun)
        assertFalse(lists(favourites = listOf(favourite("a", "a.pdf"))).firstRun)
        val none = lists(listOf(recent("a", "a.pdf")), query = "zzz")
        assertTrue(none.searching && none.days.isEmpty() && !none.firstRun)
        assertFalse(lists(listOf(recent("a", "a.pdf")), query = "  ").searching, "spaces look for nothing")
    }

    @Test fun `a favourite has its owner's name on the shelf and in the list, where it has a star`() {
        val l = lists(listOf(recent("a", "2_5287.pdf"), recent("b", "Jadval.xlsx")), listOf(favourite("a", "2_5287.pdf", "Uy şartnomasi"), favourite("c", "Jadval 2.xlsx", "")))
        assertEquals(listOf("Uy şartnomasi", "Jadval 2"), l.favourites.map { it.label })
        assertEquals(listOf("Uy şartnomasi", "Jadval 2.xlsx"), l.favourites.map { it.name }, "an empty title is none")
        assertTrue(l.favourites.all { it.starred && it.shelf && it.time == null })
        assertEquals(listOf("Uy şartnomasi" to true, "Jadval.xlsx" to false), l.days.single().files.map { it.name to it.starred })
    }

    @Test fun `a program does not look like a PDF - the characters that turn the direction of writing are not shown`() {
        val name = "hisob\u202Efdp.exe"
        val l = lists(listOf(recent("a", name)), listOf(favourite("b", name), favourite("c", "c.pdf", "\u2067Uy\n1")))
        assertEquals("hisobfdp.exe" to "hisobfdp.exe", l.days.single().files.single().let { it.name to it.label })
        assertEquals(listOf("hisobfdp.exe" to "hisobfdp", "Uy 1" to "Uy 1"), l.favourites.map { it.name to it.label })
        assertEquals(1, lists(listOf(recent("a", name)), query = name).days.size, "it is still found by its own name")
    }

    @Test fun `a favourite that cannot be opened says so instead of its size`() {
        val l = lists(favourites = listOf(favourite("a", "a.pdf"), favourite("b", "b.pdf")), missing = setOf("a"))
        assertEquals(listOf(true, false), l.favourites.map { it.missing })
        assertEquals("PDF · Oçib bölmaydi", l.favourites[0].meta)
    }

    @Test fun `a PDF says its page, found by the file's key`() {
        val at = ReadingPosition(0.0, 4, 0.0, 12, NOW)
        val l = lists(listOf(recent("a", "a.pdf"), recent("b", "b.pdf")), positions = mapOf(fileKey("a.pdf", 1000) to at))
        val (a, b) = l.days.single().files
        assertTrue("5" in a.meta && "12" in a.meta && a.meta != b.meta, a.meta)
    }

    /** Two of one key end a lazy list with an exception: the app would close at every start. What was stored once may hold anything. */
    @Test fun `no two files of a page have the same key`() {
        val l = lists(
            listOf(recent("a", "a.pdf"), recent("a", "a.pdf"), recent("a", "a.pdf", 24)),
            listOf(favourite("a", "a.pdf"), favourite("a", "a.pdf"), favourite("a", "a.pdf", id = null), favourite("a", "a.pdf", id = null)),
        )
        for (searching in listOf(false, true)) for (open in listOf(false, true)) {
            val keys = homeEntries(l.favourites, l.days, searching, open, 3).map { it.key }
            assertEquals(keys.toSet().size, keys.size, "$keys")
        }
        assertEquals(l.favourites.size, l.favourites.map { it.key }.toSet().size)
    }

    @Test fun `every family of the rules has its colours`() {
        assertEquals(FileFamily.entries.toSet(), Family.entries.map { it.look }.toSet())
        for (it in Family.entries) assertEquals(it.name, it.look.name.uppercase())
    }

    @Test fun `closing a search empties it for the field too`() {
        val s = HomeState(Lang.UZ, query = "abc", searchRound = 4).searchClosed()
        assertEquals("" to 5, s.query to s.searchRound)
        assertNull(s.lists)
    }

    @Test fun `no two files have one key, whatever an address is called`() {
        val l = lists(listOf("x", "x #2", "x", "x").map { recent(it, "a.pdf") })
        assertEquals(4, l.days.flatMap { it.files }.map { it.key }.toSet().size)
    }

    @Test fun `the lists know what was looked for`() {
        assertEquals("Fa ", lists(listOf(recent("a", "a.pdf")), query = "Fa ").query)
    }

    @Test fun `a shelf that has become short is folded, and stays so when the file comes back`() {
        fun shelf(n: Int, query: String = "") = lists(favourites = (1..n).map { favourite("$it", "a$it.pdf") }, query = query)
        val open = HomeState(Lang.UZ, shelf(5), shelfOpen = true)
        assertTrue(open.with(shelf(6)).shelfOpen)
        assertFalse(open.with(shelf(4)).with(shelf(5)).shelfOpen)
        assertTrue(open.with(shelf(5, "a1")).with(shelf(5)).shelfOpen, "a search finds less, and is no reason")
    }
}
