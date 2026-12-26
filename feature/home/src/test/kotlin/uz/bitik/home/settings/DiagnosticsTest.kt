package uz.bitik.home.settings

import java.io.File
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import org.junit.Test
import uz.bitik.i18n.Lang

/** The native sheet's text against tests/fixtures/diag.tsv: what the page's own functions write (tests/lib/diag-fixture.js). */
class DiagnosticsTest {
    private val records: Map<String, List<List<String?>>> =
        File(System.getProperty("bitik.diag.fixture") ?: error("run this with Gradle: it says where the fixture is")).readText().trimEnd('\n').split('\n')
            .map { line -> line.split('\t').map(::field) }.groupBy({ it[0]!! }, { it.drop(1) })
    private val journals = records.getValue("entry").groupBy({ it[0]!! }) { e ->
        fun s(i: Int) = e[i].orEmpty()
        JournalEntry(e[1]?.toLong(), e[2]?.toLong(), e[3]?.toInt() ?: 1, s(4), s(5), s(6), s(7), s(8), s(9), s(10), s(11))
    }

    private fun field(s: String): String? = if (s == "\\N") null else Regex("""\\(u[0-9a-f]{4}|.)""").replace(s) { m ->
        when (val c = m.groupValues[1]) { "t" -> "\t"; "n" -> "\n"; "r" -> "\r"; "\\" -> "\\"; else -> if (c.length == 5) c.drop(1).toInt(16).toChar().toString() else error("unknown escape $c in: $s") }
    }

    private fun same(what: Any?, page: String?, kotlin: String) {
        if (page != kotlin) fail("$what\n--- the page writes:\n$page\n--- Kotlin writes:\n$kotlin\nIf the page changed on purpose: node tests/lib/diag-fixture.js")
    }

    private fun read(r: List<String?>) = Diagnostics(
        Diagnostics.AppAndPhone(r[3]!!, r[4]?.toLong(), r[5]!!, r[6]!!.toInt(), r[7]!!, r[8]!!, r[9], r[10], r[11]!!),
        Diagnostics.Look(Lang.ofCode(r[0])!!, r[12]!!.toInt(), r[13]!!.toInt(), r[14]!!.toFloat(), r[15] == "1", ThemeChoice.entries.single { it.code == r[16] }, r[17]!!.toFloat(), r[18]!!.toFloat()),
        r[2]!!.toLong(), TimeZone.getTimeZone(r[1]!!), journals[r[19]].orEmpty(), journals[r[20]].orEmpty(),
    )

    @Test fun `the text is the page's`() {
        assertEquals(setOf("entry", "text", "copy"), records.keys)
        val texts = records.getValue("text")
        assertTrue(texts.size >= 35, "only ${texts.size} texts in the fixture")
        for (r in texts) same(r.dropLast(1), r.last(), read(r).text)
        assertEquals(Lang.entries.toSet(), texts.map { Lang.ofCode(it[0]) }.toSet())
    }

    @Test fun `the row about the copy of the data is the page's`() {
        val rows = records.getValue("copy")
        assertTrue(rows.size >= 25, "only ${rows.size} rows in the fixture")
        for (r in rows) {
            val n = r.subList(1, 11).map { it?.toInt() }
            fun count(i: Int) = StoreCheck.Count(n[i]!!, n[i + 1]!!)
            val check = if (n[0] == null) StoreCheck.Failed else StoreCheck.Counts(count(2), count(4), count(6), count(8), n[0]!!, n[1]!!)
            same(r.dropLast(1), r.last(), check.line(Lang.ofCode(r[0])!!))
        }
    }

    @Test fun `the start time is one line more, and a number only`() {
        val about = read(records.getValue("text")[1])
        val without = about.text.lines()
        val with = about.copy(startMs = 412).text.lines()
        assertEquals(listOf("Start 412 ms"), with - without.toSet())
        assertEquals(without, with - "Start 412 ms")
        assertTrue(with[with.indexOf("Start 412 ms") - 1].startsWith("Time "))
    }

    @Test fun `the font size in the phone's settings is one line more, when it is not the one that the phone tells the app`() {
        val about = read(records.getValue("text")[1])
        fun lines(told: Float, inSettings: Float?, used: Float = told) = about.copy(look = about.look.copy(lang = Lang.EN, textScale = used, phoneTextScale = told, settingsTextScale = inSettings)).text.lines()
        val with = lines(1.5f, 2f)
        assertEquals("Settings.System.FONT_SCALE: 200%", with[with.indexOf("Font size: 150%") + 1])
        assertEquals(lines(1.5f, null), with - "Settings.System.FONT_SCALE: 200%")
        // the same number, or one that differs by a float's noise, is no line
        for (same in listOf(1.5f, 1.5000001f, 1.501f)) assertEquals(lines(1.5f, null), lines(1.5f, same))
    }

    @Test fun `a size that was chosen in Bitik is called so, also when the phone has the same`() {
        val about = read(records.getValue("text")[1])
        fun lines(used: Float, inSettings: Float? = null) = about.copy(look = about.look.copy(lang = Lang.EN, textScale = used, phoneTextScale = 1.5f, textIsChosen = true, settingsTextScale = inSettings)).text.lines()
        for (n in listOf(100, 150, 175)) assertTrue("Font size: $n% (chosen in Bitik, the phone is set to 150%)" in lines(n / 100f), "$n")
        assertTrue("Settings.System.FONT_SCALE: 200%" in lines(1f, 2f), "the choice has nothing to do with the phone's own number")
        assertTrue("Settings.System.FONT_SCALE" !in lines(1f, 1.5f).joinToString())
    }

    @Test fun `every entry is a part by itself, and an app without errors says so`() {
        val none = read(records.getValue("text").first())
        assertTrue(none.noErrors)
        assertEquals(3, none.parts.size)
        val full = none.copy(page = journals.getValue("page"), android = journals.getValue("android"))
        assertTrue(!full.noErrors && !none.copy(android = journals.getValue("one")).noErrors && !none.copy(page = journals.getValue("one")).noErrors)
        assertEquals(3 + 6, full.parts.size)
        assertEquals(full.text, full.parts.joinToString("\n"))
    }

    @Test fun `what is copied is all that the sheet says`() {
        val about = read(records.getValue("text").first())
        assertEquals(about.text, SettingsWindow.Diagnosis(about).copied(Lang.RU), "the store has not answered yet")
        assertEquals(about.text + "\n\n" + StoreCheck.Failed.line(Lang.RU), SettingsWindow.Diagnosis(about, StoreCheck.Failed).copied(Lang.RU))
    }

    @Test fun `the themes are stored under the page's names`() = assertEquals(listOf("system", "light", "dark"), ThemeChoice.entries.map { it.code })
}
