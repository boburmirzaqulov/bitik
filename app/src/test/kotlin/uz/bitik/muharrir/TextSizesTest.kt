package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The part of [TextSizes] that needs no phone: what the page is answered, to the letter (web/textsize.js reads it), the
 * line in the log (the emulator tests read it), the font sizes at which the interface stops going along, and which
 * questions are refused. The sizes themselves are Android's own and are compared on the emulators (tests/device); here they
 * are taken from the table the browser tests use, tests/fixtures/font-scale.json.
 */
class TextSizesTest {
    private val json = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        .resolve("tests/fixtures/font-scale.json").readText()
    private fun numbers(list: String) = list.split(',').map { it.trim().toDouble() }
    private val sizes = numbers(Regex(""""sp": \[([^]]*)]""").find(json)!!.groupValues[1])

    /** The font sizes of one Android version: scale to the dp of every size in [sizes]. */
    private fun table(android: String): Map<String, List<Double>> {
        val body = Regex(""""$android": \{([^}]*)}""").findAll(json).last().groupValues[1]          // the first "14" is the version of the tool
        return Regex(""""([\d.]+)": \[([^]]*)]""").findAll(body).associate { it.groupValues[1] to numbers(it.groupValues[2]) }
    }

    /** The question as the page writes it: JSON.stringify([8, 8.5, ... 40]). */
    private val asked = sizes.joinToString(",", "[", "]") { if (it == Math.rint(it)) it.toLong().toString() else it.toString() }
    private fun px(reply: String) = numbers(Regex(""""px":\[([^]]*)]""").find(reply)!!.groupValues[1])

    @Test fun `the answer, to the letter`() {
        assertEquals("""{"scale":1.3,"phone":1.3,"px":[10.4,11.05,18.2]}""", TextSizes.reply(1.3f, "[8,8.5,14]") { it * 1.3f })
        assertEquals("""{"scale":1,"phone":1,"px":[8,15.5,40]}""", TextSizes.reply(1f, " [8, 15.5 ,40] ") { it })
        assertEquals("15 sp at 100 % is 15, not 15.000001", """{"scale":1,"phone":1,"px":[15]}""", TextSizes.reply(1f, "[15]") { 15.000001f })
        assertEquals("a small number is not written with an exponent", """{"scale":1,"phone":1,"px":[0.001]}""", TextSizes.reply(1f, "[8]") { .001f })
    }

    @Test fun `the page's own question gets one size for each of its sizes, in its order`() {
        assertEquals(65, TextSizes.sizes(asked).size)
        assertEquals(sizes, TextSizes.sizes(asked).map { it.toDouble() })
        // a phone that enlarges by a plain factor (Android 7-13): the numbers of the table, to the thousandth
        for ((scale, dp) in table("13")) assertEquals("at $scale", dp, px(TextSizes.reply(scale.toFloat(), asked) { it * scale.toFloat() }))
        // and whatever a newer Android makes of a size goes to the page as it is
        for (android in listOf("14", "15")) for ((scale, dp) in table(android))
            assertEquals("Android $android at $scale", dp, px(TextSizes.reply(scale.toFloat(), asked) { sp -> dp[sizes.indexOf(sp.toDouble())].toFloat() }))
    }

    @Test fun `beyond 80 and 200 percent the interface has the text of the nearest end, and says what the phone is set to`() {
        assertEquals(2f, TextSizes.used(2.5f)); assertEquals(.8f, TextSizes.used(.5f))
        for (v in listOf(.8f, .85f, 1f, 1.3f, 2f)) assertEquals(v, TextSizes.used(v))
        assertEquals("""{"scale":2,"phone":2.5,"px":[28]}""", TextSizes.reply(2.5f, "[14]") { it * TextSizes.used(2.5f) })
        assertEquals("""{"scale":0.8,"phone":0.5,"px":[11.2]}""", TextSizes.reply(.5f, "[14]") { it * TextSizes.used(.5f) })
    }

    @Test fun `the line in the log is what the emulator tests look for`() {
        assertEquals("text: phone 1.0, used 1.0, 14 sp = 14.0 dp", TextSizes.note(1f, 14f))
        assertEquals("text: phone 1.3, used 1.3, 14 sp = 18.8 dp", TextSizes.note(1.3f, 18.8f))
        assertEquals("text: phone 2.5, used 2.0, 14 sp = 26.0 dp", TextSizes.note(2.5f, 26f))
        assertEquals("text: phone 0.85, used 0.85, 14 sp = 11.9 dp", TextSizes.note(.85f, 14f * .85f))
    }

    @Test fun `a question that is not a list of sizes is refused`() {
        for (bad in listOf(null, "", "8", "[]", "[8,]", "[,8]", "[8 9]", "[-8]", "[0]", "[1e3]", "[NaN]", "[Infinity]", "[8f]", "[0x10]", "[\"8\"]", "[[8]]", "{\"a\":8}", "[8.1234]", "[10000]", "[1001]",
            List(201) { "8" }.joinToString(",", "[", "]")))
            assertThrows(bad, IllegalArgumentException::class.java) { TextSizes.sizes(bad) }
        assertEquals(200, TextSizes.sizes(List(200) { "8" }.joinToString(",", "[", "]")).size)
        assertEquals(listOf(1000f, .5f), TextSizes.sizes("[1000,0.5]"))
    }
}
