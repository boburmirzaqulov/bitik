package uz.bitik.i18n

import java.io.File
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** The Kotlin side against tests/fixtures/i18n.tsv: what web/i18n-core.js and web/i18n-dict.js answer. */
class FixtureTest {
    private val records: Map<String, List<List<String?>>> =
        File(System.getProperty("bitik.i18n.fixture") ?: error("run this with Gradle: it says where the fixture is")).readText().trimEnd('\n').split('\n')
            .map { line -> line.split('\t').map(::field) }
            .groupBy({ it[0]!! }, { it.drop(1) })

    private fun field(s: String): String? {
        if (s == "\\N") return null
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            out.append(if (c != '\\') c else when (val e = s[i++]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; '\\' -> '\\'; else -> error("unknown escape \\$e in: $s") })
        }
        return out.toString()
    }

    private fun of(kind: String, atLeast: Int) = records[kind].orEmpty().also { assertTrue(it.size >= atLeast, "only ${it.size} '$kind' records in the fixture") }

    private fun same(what: String, lang: Any, expected: String?, actual: String) {
        if (expected != actual) fail("$what\n  language:            $lang\n  expected (web side): $expected\n  actual (Kotlin):     $actual\nIf the web side changed on purpose: node tests/lib/i18n-fixture.js")
    }

    @Test fun `no kind of record is left unread`() =
        assertEquals(setOf<String?>("lang", "word", "fill", "letters", "cyrillic", "pick", "date", "millis"), records.keys)

    @Test fun languages() {
        val web = of("lang", 5)
        assertEquals(web.map { it[0] }, Lang.entries.map { it.code })
        for ((lang, r) in Lang.entries.zip(web)) assertEquals(r, listOf(lang.code, lang.label, lang.short, lang.tag))
    }

    @Test fun `every word in every language`() {
        val words = of("word", 300)
        assertEquals(words.map { it[0] }, Words.keys(), "the keys of the dictionary")
        for (r in words) for (lang in Lang.entries) same("key: ${r[0]}", lang, r[1 + lang.ordinal], Words.t(r[0]!!, lang))
    }

    @Test fun placeholders() {
        for (r in of("fill", 50)) {
            val vars = r.drop(6).chunked(3).associate { (name, type, value) ->
                name!! to when (type) {
                    "null" -> null
                    "string" -> value
                    "boolean" -> value.toBoolean()
                    // JavaScript has one kind of number: both Kotlin ones must come out like it
                    "number" -> value!!.toDouble()
                    else -> error("a value of type $type")
                }
            }
            val whole = vars.mapValues { (_, v) -> if (v is Double && v == v.toInt().toDouble()) v.toInt() else v }
            for (lang in Lang.entries) {
                same("key: ${r[0]}, values: $vars", lang, r[1 + lang.ordinal], Words.t(r[0]!!, lang, vars))
                same("key: ${r[0]}, values: $whole", lang, r[1 + lang.ordinal], Words.t(r[0]!!, lang, whole))
            }
        }
    }

    @Test fun `Latin to Cyrillic`() {
        for (r in of("cyrillic", 200)) same("text: ${r[0]}", Lang.UZC, r[1], UzbekCyrillic.of(r[0]!!))
    }

    @Test fun `only these letters change`() {
        val letters = of("letters", 1).single().single()!!
        assertTrue(letters.length > 50, "too few letters: $letters")
        for (c in '\u0000'..'\uffff') {
            assertEquals(c in letters, UzbekCyrillic.of("b$c") != "б$c", "does '$c' (${c.code.toString(16)}) change, as on the web side")
        }
    }

    @Test fun `choice of the language`() {
        for ((saved, locale, code) in of("pick", 30)) same("saved: $saved, system: $locale", "-", code, Lang.pick(saved, locale).code)
    }

    @Test fun dates() {
        for (r in of("date", 120)) {
            val day = Day(r[0]!!.toInt(), r[1]!!.toInt(), r[2]!!.toInt())
            val lang = Lang.ofCode(r[3])!!
            same("long, $day", lang, r[4], day.long(lang))
            same("dayMonth, $day", lang, r[5], day.dayMonth(lang))
            same("short, $day", lang, r[6], day.short(lang))
            same("short with the year, $day", lang, r[7], day.short(lang, withYear = true))
        }
    }

    @Test fun `days of points in time`() {
        for (r in of("millis", 20)) for (lang in Lang.entries) {
            same("${r[0]} ms in ${r[1]}", lang, r[2 + lang.ordinal], Day.of(r[0]!!.toLong(), TimeZone.getTimeZone(r[1])).long(lang))
        }
    }
}
