package uz.bitik.i18n.generator

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The build must stop at anything in web/i18n-dict.js that the generator does not understand. */
class GeneratorTest {
    private fun file(rows: String, cyrillic: String = "") = """
        /* a comment */
        (function(){
        const R = [
        $rows
        ];
        const D = { en: {}, ru: {}, kaa: {} };
        for (const [uz, en, ru, kaa] of R) { D.en[uz] = en; D.ru[uz] = ru; D.kaa[uz] = kaa; }   // a comment
        D.uzc = {$cyrillic};
        window.BITIK_DICT = D;
        })();
    """.trimIndent()

    private val good = "['a', 'b', 'c', 'd']"

    private fun fails(source: String, message: String) {
        val e = assertFailsWith<DictionaryError>("accepted: $source") { parseDictionary(source) }
        assertContains(e.message!!, message)
    }

    @Test fun `rows, comments, both kinds of quotes and escapes`() {
        val d = parseDictionary(file("""/* x
            ['no', 'n', 'n', 'n'], */ ['a // b', "it's", 'it\'s \\ "', "\"\u02bc\n"],
            // ['no', 'n', 'n', 'n'],
            $good,""", """"a": 'ю'"""))
        assertEquals(listOf(Row("a // b", "it's", "it's \\ \"", "\"ʼ\n"), Row("a", "b", "c", "d")), d.rows)
        assertEquals(mapOf("a" to "ю"), d.cyrillic)
    }

    @Test fun `rows that are not four texts`() {
        fails(file("['a', 'b', 'c']"), "i18n-dict.js:4: a row has 3 texts instead of 4")
        fails(file("['a', 'b', 'c', 'd', 'e']"), "a row has 5 texts")
        fails(file("$good, []"), "a row has 0 texts")
        fails(file("['a', 'b', '', 'd']"), "an empty text")
        fails(file("['a', 'b', null, 'd']"), "expected a quoted text, found 'null'")
        fails(file("['a', , 'c', 'd']"), "expected a quoted text")
        fails(file(""), "no rows")
    }

    @Test fun `keys that are there twice`() {
        fails(file("$good,\n['a', 'x', 'y', 'z']"), "i18n-dict.js:5: the key 'a' is there twice")
        fails(file(good, "'a': 'x', 'a': 'y'"), "two Cyrillic overrides")
        fails(file(good, "'b': 'x'"), "not in the dictionary")
    }

    @Test fun `names that mean something to JavaScript itself`() {
        for (key in listOf("0", "1", "10", "4294967294")) fails(file("['$key', 'b', 'c', 'd']"), "i18n-dict.js:4: the key '$key' is a whole number")
        for (key in listOf("__proto__", "constructor", "toString")) fails(file("['$key', 'b', 'c', 'd']"), "the key '$key' is the name of something")
        for (name in listOf("constructor", "toString", "__proto__", "hasOwnProperty", "valueOf")) {
            fails(file("['a {$name}', 'b', 'c', 'd']"), "i18n-dict.js:4: the placeholder {$name}")
            fails(file("['a', 'b', 'c', 'd {$name}']"), "the placeholder {$name}")
            fails(file(good, "'a': 'x {$name}'"), "the placeholder {$name}")
        }
        val fine = listOf("01", "1.5", "-1", "1 ta", "4294967295", "constructor {n}", "{n_1} {nom}")
        assertEquals(fine, parseDictionary(file(fine.joinToString { "['$it', 'b', 'c', 'd']" })).rows.map { it.uz })
    }

    @Test fun `string forms it cannot read`() {
        fails(file("['a', `b`, 'c', 'd']"), "'`' is not something")
        fails(file("['a', 'b' + 'x', 'c', 'd']"), "'+' is not something")
        fails(file("""['a', 'b\x41', 'c', 'd']"""), "an escape this parser does not know")
        fails(file("""['a', 'b\u00g1', 'c', 'd']"""), "a broken escape")
        fails(file("['a', 'b\n', 'c', 'd']"), "without its closing")
        fails(file("/* $good"), "a comment without its end")
    }

    @Test fun `other code than today's`() {
        fails(file("$good $good"), "expected ',' or ']'")
        fails(file(good).replace("D.en[uz] = en", "D.en[uz] = ru"), "expected 'en', found 'ru'")
        fails(file(good).replace("window.BITIK_DICT", "D.en.a = 'x'; window.BITIK_DICT"), "expected 'window', found 'D'")
        fails(file(good) + "\nwindow.BITIK_DICT.en.a = 'x';", "after the end")
        fails(file(good).substringBefore("window"), "the end of the file")
    }

    @Test fun `texts become Kotlin literals that say the same`() {
        val source = kotlinSource(WebDictionary(listOf(Row("\$a {n}", "\"b\\", "c\nd\u200b", "ʼ é 😀")), emptyMap()))
        assertContains(source, """ "\${'$'}a {n}",""")
        assertContains(source, """ "\"b\\",""")
        assertContains(source, """ "c\u000ad\u200b",""")
        assertContains(source, """ "ʼ é \ud83d\ude00",""")
    }
}
