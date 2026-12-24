package uz.bitik.data

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class JsonTextTest {
    @Test fun `pieces are handed out as written`() {
        assertEquals(listOf("1.0", "\"a\\u00e7\"", "{\"x\" : [1, 2]}", "null", "-0"), JsonText.items(" [1.0 ,\"a\\u00e7\",{\"x\" : [1, 2]},\nnull,-0]\t"))
        assertEquals(listOf(JsonText.Member("a\"b", "1"), JsonText.Member("", "[]"), JsonText.Member("a\"b", "2e+5")), JsonText.members("""{"a\"b":1,"":[],"a\"b":2e+5}"""))
        assertEquals(emptyList(), JsonText.items("[]")); assertEquals(emptyList(), JsonText.members("{ }"))
    }

    @Test fun `what JSON parse refuses is refused`() {
        val bad = listOf("", "[", "]", "[1", "[1,", "[1,]", "[,1]", "[1 2]", "[1]]", "[01]", "[1.]", "[.5]", "[+1]", "[-]", "[1e]", "[tru]", "[nul]", "[NaN]", "['a']", "[\"a]", "[\"\\x\"]",
            "[\"\\u12g4\"]", "[\"\\u12\"]", "[\"\\u\u0661\u0661\u0661\u0661\"]", "[\"a\nb\"]", "[{]}", "[{a:1}]", "[{\"a\"}]", "[{\"a\":}]", "[{\"a\":1,}]", "\u00A0[]", "[/**/]", "1", "\"[]\"", "{}")
        for (s in bad) assertNull(JsonText.items(s), s)
        assertNull(JsonText.members("[]")); assertNull(JsonText.members("""{"a":1 "b":2}""")); assertNull(JsonText.members("{1:2}"))
        assertNull(JsonText.items("[".repeat(100_000)), "deep nesting must not overflow the stack")
        assertNotNull(JsonText.items("[".repeat(150) + "]".repeat(150)))
    }

    @Test fun `strings and numbers`() {
        assertEquals("a\"\\/\b\u000c\n\r\tçş😀", JsonText.string(""""a\"\\\/\b\f\n\r\tç\u015f\ud83d\uDE00""""))
        for (s in listOf(null, "", "\"", "1", "\"a", "\"a\"b\"", "null")) assertNull(JsonText.string(s), s)
        assertEquals(-12.5e3, JsonText.number("-12.5e3")); assertNull(JsonText.number("1e999")); assertNull(JsonText.number("\"1\"")); assertNull(JsonText.number("null"))
        assertEquals(1766500000000, JsonText.long("1766500000000")); assertNull(JsonText.long("12.9")); assertNull(JsonText.long("9007199254740993")); assertEquals(1000, JsonText.long("1e3")); assertNull(JsonText.long("1e30")); assertNull(JsonText.int("4294967296"))
        assertEquals(true, JsonText.boolean("true")); assertNull(JsonText.boolean("1"))
    }

    @Test fun `quote writes what JSON stringify writes, and string reads it back`() {
        assertEquals("\"\\\"\\\\/\\b\\f\\n\\r\\t\\u0000\\u001f\u007F\u2028ş😀\\ud83d\"", JsonText.quote("\"\\/\b\u000c\n\r\t\u0000\u001f\u007F\u2028ş😀\uD83D"))
        for (s in listOf("", "\uDE00\uD83D", "a\uD83D", "\uD83D\uDE00\uDE00")) assertEquals(s, JsonText.string(JsonText.quote(s)))
    }
}
