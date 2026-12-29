package uz.bitik.viewer

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FindCount
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.Family
import uz.bitik.rules.viewer.Ask
import uz.bitik.rules.viewer.Command
import uz.bitik.rules.viewer.FindBar
import uz.bitik.rules.viewer.Found
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerRow
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.Window

/** What the state is turned into before it is drawn. That it is drawn so, and what a tap does, is for the gallery (`ViewerScreenBehaviour.kt`, tests/parity). */
class ViewerWordsTest {
    private val told = ArrayList<String>()
    private val viewer: Viewer<String> = Viewer(object : Viewer.Screen<String> {
        override fun show(state: ViewerState) {}
        override fun tell(d: Long, command: Command) { told += "$d ${command.what} ${command.value}" }
        override fun file(token: String) = token
        override fun share(file: String) { told += "share $file" }
        override fun openWith(file: String) { told += "with $file" }
        override fun play(file: String) { told += "play $file" }
        override fun landscape(on: Boolean) { told += "landscape $on" }
        override fun night(on: Boolean) { told += "night $on" }
        override fun back() {}
        override fun odd(what: uz.bitik.rules.viewer.Odd) {}
    })
    private fun facts(more: String = "", name: String = "a.pdf") = checkNotNull(ViewerFacts.read("""{"name":"$name","token":"t"$more}"""))
    private val everything = ""","edit":"open","pages":12,"rows":["find","rot","land","night","fav","name","save"]"""

    @Test fun `every text that is asked for is in the dictionary`() {
        val sources = File(checkNotNull(System.getProperty("bitik.viewer.sources"))).walk().filter { it.extension == "kt" }.map { it.readText() }.toList()
        assertTrue(sources.size >= 5, "${sources.size} files")
        val asked = sources.sumOf { Regex("""lang\.say\(""").findAll(it).count() }
        val keys = sources.flatMap { Regex("""lang\.say\("([^"\\]*)"""").findAll(it).map { m -> m.groupValues[1] } }
        assertEquals(asked, keys.size, "a text is asked for by something else than its key, and nobody can look for that here")
        assertTrue(keys.size > 40, "only ${keys.size}")
        assertEquals(emptyList(), keys.filterNot(Words::has))
        assertEquals(1, sources.sumOf { Regex("""Words\.t\(""").findAll(it).count() }, "a text goes past say()")
    }

    @Test fun `the menu has every row in its order, and each one says what it is`() {
        viewer.facts(1, facts(everything)); viewer.page(1, 7, false)
        val rows = menuOf(viewer.state, Lang.EN, viewer::tap)
        assertEquals(ViewerRow.entries.map { it.id }, rows.map { it.id })
        assertEquals(rows.size, rows.map { it.text }.toSet().size); assertEquals(rows.size, rows.map { it.icon }.toSet().size)
        assertEquals(mapOf("page" to "7 / 12"), rows.filter { it.value != null }.associate { it.id to it.value })
        assertEquals(mapOf("land" to false, "night" to false), rows.filter { it.checked != null }.associate { it.id to it.checked })
        for (lang in Lang.entries) assertTrue(menuOf(viewer.state, lang, viewer::tap).none { it.text.isBlank() }, "$lang")
    }

    @Test fun `a row does its work and closes the menu, or leaves it open`() {
        for (row in ViewerRow.entries) {
            viewer.facts(1, facts(everything)); viewer.openMenu(); told.clear()
            val item = menuOf(viewer.state, Lang.UZ, viewer::tap).single { it.id == row.id }
            // MenuSheet closes the menu before it calls a row that does not stay, and the state then has no menu whose row could be tapped
            if (!item.stay) viewer.close(Window.Menu)
            item.onClick()
            assertTrue(told.isNotEmpty() || viewer.state.window.let { it != null && it != Window.Menu }, "nothing came of ${row.id}")
            assertEquals(row.stays, viewer.state.window == Window.Menu, row.id)
            viewer.closed(); viewer.started()
        }
    }

    @Test fun `a favourite can be taken off, a sheet is edited in its place`() {
        fun row(id: String, more: String): Pair<String, Any> { viewer.facts(1, facts(more)); return menuOf(viewer.state, Lang.UZ, viewer::tap).single { it.id == id }.run { text to icon } }
        assertEquals("Tanlanganlarga qöşiş" to BitikIcons.Star as Any, row("fav", ""","rows":["fav"]"""))
        assertEquals("Tanlanganlardan olib taşlaş" to BitikIcons.StarFilled as Any, row("fav", ""","rows":["fav"],"on":["fav"]"""))
        assertEquals("Bitik muharririda tahrirlaş", row("edit", ""","edit":"open"""").first)
        for (edit in listOf("cells", "save")) assertEquals("Jadvalni tahrirlaş", row("edit", ""","edit":"$edit"""").first)
    }

    @Test fun `the counter of the find bar`() {
        fun count(seq: Int, asked: String, found: Found? = null) = countOf(FindBar(seq, asked, found), first = 4)
        assertEquals(FindCount.Untouched, count(4, "")); assertEquals(FindCount.Empty, count(5, "")); assertEquals(FindCount.Empty, count(5, "  ", Found(Found.State.DONE, 0, 0)))
        assertEquals("…", count(4, "a").text)          // what was looked for in the document before is asked at once
        assertEquals("…", count(5, "a", Found(Found.State.BUSY, 0, 0)).text)          // what the page says as every search begins
        assertEquals("… 12", count(5, "a", Found(Found.State.BUSY, 0, 12)).text)
        assertEquals(FindCount.Nothing, count(5, "a", Found(Found.State.DONE, 0, 0)))
        assertEquals(FindCount("1 / 1", steps = false), count(5, "a", Found(Found.State.DONE, 1, 1)))
        assertEquals(FindCount("3 / 17", steps = true), count(5, "a", Found(Found.State.DONE, 3, 17)))
        assertEquals("3 / 100000+", count(5, "a", Found(Found.State.MORE, 3, 100_000)).text)
    }

    @Test fun `about the file, also from a page that does not answer`() {
        val file = facts(""","title":"Ijara","meta":["PDF","2,4 KB",["{n} sahifa",{"n":3}]]""")
        assertNull(aboutOf(Window.About(null), file, Lang.UZ))
        assertEquals(listOf(Fact("Nomi", "Ijara"), Fact("Turi", "PDF · 2,4 KB · 3 sahifa")), aboutOf(Window.About(null, isLate = true), file, Lang.UZ))
        assertEquals("a.pdf", aboutOf(Window.About(null, isLate = true), facts(), Lang.UZ)!![0].value)
        assertEquals(listOf(Fact("Hajmi", "2,4 KB")), aboutOf(Window.About(listOf("Hajmi" to "2,4 KB"), isLate = true), file, Lang.UZ))
        assertEquals("PDF · 2,4 KB · 3 pages", file.line(Lang.EN))
    }

    @Test fun `the first button of a question is an answer that it has, and only half a formula has no third`() {
        for (about in Ask.About.entries) {
            val (words, first) = questionOf(about, Lang.UZ)
            assertTrue(first in about.answers && first != Ask.Answer.DROP && Ask.Answer.DROP in about.answers, about.name)
            assertEquals(about != Ask.About.FORMULA, words.cancel != null, about.name)
        }
        assertEquals(3, Ask.About.entries.map { questionOf(it, Lang.UZ).first }.toSet().size)          // closing and opening another file ask the same
    }

    @Test fun `the card says why, and each of its buttons does what it says`() {
        fun card(is_: String, says: String, acts: String) = viewer.facts(1, facts(""","rows":["save"],"place":{"is":"$is_","says":$says,"size":"2,4 KB","acts":$acts}""")).let { viewer.state.card!! }
        val card = card("card", """[["Project rejasi",{}],["Bu turdagi faylni içida körsatib bölmaydi.",{}]]""", """["save","play","with","share"]""")
        assertEquals("Project rejasi. Bu turdagi faylni içida körsatib bölmaydi.\n2,4 KB", textOf(card, Lang.UZ))
        assertEquals("Bu turdagi faylni içida körsatib bölmaydi.", textOf(card.copy(says = card.says.drop(1), size = ""), Lang.UZ))          // no empty line under it
        val actions = actionsOf(card, Lang.UZ) { viewer.tap(card.d, it) }
        assertEquals(listOf("Qurilmaga saqlaş", "Telefon pleyerida oçiş", "Boşqa ilovada oçiş", "Ulaşiş"), actions.map { it.text })
        told.clear(); for (a in actions) a.onClick()
        assertEquals(listOf("1 row \"save\"", "play t", "with t", "share t"), told)
        for (lang in Lang.entries) assertEquals(4, actionsOf(card, lang) {}.map { it.text }.filter { it.isNotBlank() }.toSet().size, "$lang")
        assertEquals("2,4 KB · telefon pleyerida oçiladi", textOf(card("media", """[["telefon pleyerida oçiladi",{}]]""", """["play"]"""), Lang.UZ))
    }

    @Test fun `every kind of file has its colour`() = assertEquals(Family.entries.size, Family.entries.map { it.look }.toSet().size)

    @Test fun `the page hears how high the bars are, once for each height`() {
        val room = BarRoom(viewer)
        room.top = 57.14f; room.top = 57.14f; room.find = 54f
        assertEquals(listOf("""0 room {"top":57.14,"find":0,"foot":0,"read":0}""", """0 room {"top":57.14,"find":54,"foot":0,"read":0}"""), told); told.clear()
        room.foot = 0f; room.foot = 44.5f; room.read = 0f; room.read = 48f; room.read = 48f
        assertEquals(listOf("""0 room {"top":57.14,"find":54,"foot":44.5,"read":0}""", """0 room {"top":57.14,"find":54,"foot":44.5,"read":48}"""), told)
    }
}
