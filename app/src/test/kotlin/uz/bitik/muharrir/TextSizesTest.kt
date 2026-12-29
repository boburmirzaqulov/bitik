package uz.bitik.muharrir

import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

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
        assertEquals("""{"scale":1.3,"phone":1.3,"px":[10.4,11.05,18.2]}""", TextSizes.reply(TextSetting(1.3f), "[8,8.5,14]") { it * 1.3f })
        assertEquals("""{"scale":1,"phone":1,"px":[8,15.5,40]}""", TextSizes.reply(TextSetting(1f), " [8, 15.5 ,40] ") { it })
        assertEquals("15 sp at 100 % is 15, not 15.000001", """{"scale":1,"phone":1,"px":[15]}""", TextSizes.reply(TextSetting(1f), "[15]") { 15.000001f })
        assertEquals("a small number is not written with an exponent", """{"scale":1,"phone":1,"px":[0.001]}""", TextSizes.reply(TextSetting(1f), "[8]") { .001f })
    }

    @Test fun `the page's own question gets one size for each of its sizes, in its order`() {
        assertEquals(65, TextSizes.sizes(asked).size)
        assertEquals(sizes, TextSizes.sizes(asked).map { it.toDouble() })
        // a phone that enlarges by a plain factor (Android 7-13): the numbers of the table, to the thousandth
        for ((scale, dp) in table("13")) assertEquals("at $scale", dp, px(TextSizes.reply(TextSetting(scale.toFloat()), asked) { it * scale.toFloat() }))
        // and whatever a newer Android makes of a size goes to the page as it is
        for (android in listOf("14", "15")) for ((scale, dp) in table(android))
            assertEquals("Android $android at $scale", dp, px(TextSizes.reply(TextSetting(scale.toFloat()), asked) { sp -> dp[sizes.indexOf(sp.toDouble())].toFloat() }))
    }

    @Test fun `beyond 80 and 200 percent the interface has the text of the nearest end, and says what the phone is set to`() {
        assertEquals("""{"scale":2,"phone":2.5,"px":[28]}""", TextSizes.reply(TextSetting(2.5f), "[14]") { it * TextSetting(2.5f).used })
        assertEquals("""{"scale":0.8,"phone":0.5,"px":[11.2]}""", TextSizes.reply(TextSetting(.5f), "[14]") { it * TextSetting(.5f).used })
    }

    @Test fun `the line in the log is what the emulator tests look for`() {
        assertEquals("text: phone 1.0, used 1.0, 14 sp = 14.0 dp", TextSizes.note(TextSetting(1f), 14f))
        assertEquals("text: phone 1.3, used 1.3, 14 sp = 18.8 dp", TextSizes.note(TextSetting(1.3f), 18.8f))
        assertEquals("text: phone 2.5, used 2.0, 14 sp = 26.0 dp", TextSizes.note(TextSetting(2.5f), 26f))
        assertEquals("text: phone 0.85, used 0.85, 14 sp = 11.9 dp", TextSizes.note(TextSetting(.85f), 14f * .85f))
    }

    @Test fun `with a chosen size the page is answered that one, and still what the phone is set to`() {
        val chosen = TextSetting(1f, TextChoice.P150)
        assertEquals("""{"scale":1.5,"phone":1,"px":[21]}""", TextSizes.reply(chosen, "[14]") { it * chosen.used })
        assertEquals("""{"scale":1,"phone":2.5,"px":[14]}""", TextSizes.reply(TextSetting(2.5f, TextChoice.P100), "[14]") { it })
        assertEquals("text: phone 1.0, used 1.75, 14 sp = 24.0 dp", TextSizes.note(TextSetting(1f, TextChoice.P175), 24f))
    }

    @Test fun `a text is measured at the size that counts, not at the phone's`() {
        fun by(setting: TextSetting) = TextSizes.measuredBy(setting, "the screen") { "$it" }
        assertEquals(listOf("the screen", "2.0", "0.8"), listOf(1.3f, 2.5f, .5f).map { by(TextSetting(it)) })
        assertEquals(listOf("1.5", "1.0", "the screen"), listOf(TextSetting(1f, TextChoice.P150), TextSetting(2.5f, TextChoice.P100), TextSetting(1.3f, TextChoice.P130)).map(::by))
    }

    /** What the small settings file holds; as Android's, it throws when something is asked for as another type than it was written. */
    private val kept = HashMap<String, Any>()
    private fun <T> stand(of: Class<T>, answer: (String, List<Any?>, T) -> Any?): T { var me: T? = null; me = of.cast(Proxy.newProxyInstance(of.classLoader, arrayOf(of)) { _, m, a -> answer(m.name, a.orEmpty().toList(), me!!) }); return me!! }
    private val prefs = stand(SharedPreferences::class.java) { name, a, _ -> when (name) {
        "contains" -> a[0] in kept
        "getInt" -> (kept[a[0]] ?: a[1]).also { if (it !is Int) throw ClassCastException() }
        "edit" -> { val new = HashMap<String, Any?>(); stand(SharedPreferences.Editor::class.java) { what, b, me -> when (what) { "putInt" -> { new[b[0] as String] = b[1]; me }; "remove" -> { new[b[0] as String] = null; me }; "apply" -> { for ((k, v) in new) if (v == null) kept -= k else kept[k] = v; null }; else -> error(what) } } }
        else -> error(name)
    } }

    @Test fun `the choice is kept as its per cent, and as on the phone is nothing at all, as before there was a choice`() {
        kept["lang"] = "uz"; assertEquals(TextChoice.Phone, TextSizes.chosen(prefs))
        for (c in TextChoice.entries) { TextSizes.choose(prefs, c); assertEquals(c, TextSizes.chosen(prefs)); assertEquals(c.percent, kept["text"]) }
        TextSizes.choose(prefs, TextChoice.Phone); assertEquals(mapOf("lang" to "uz"), kept)
    }

    @Test fun `what cannot be a choice is none`() {
        for (broken in listOf(0, -130, 137, 100_000, "130", "", 1.3f, 130L, true, setOf("130"))) { kept["text"] = broken; assertEquals("$broken", TextChoice.Phone, TextSizes.chosen(prefs)) }
    }

    /** One place decides. Whoever reads the phone's font size for itself passes the choice by, and nobody sees it who has made none. */
    @Test fun `nobody else asks the phone for its font size`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val asks = listOf("app/src/main/kotlin", "feature/home/src/main/kotlin", "feature/viewer/src/main/kotlin").flatMap { File(root, it).walk().filter(File::isFile) }
            .associate { it.name to Regex("""\bfontScale\b|\bscaledDensity\b|\bFONT_SCALE\b""").findAll(it.readText().replace("Settings.System.FONT_SCALE: $", "")).count() }.filterValues { it > 0 }.keys
        // MainActivity: what a callback was told, for the log. HomeView, ViewerPanels: where the setting is not known
        assertEquals(setOf("TextSizes.kt", "MainActivity.java", "HomeView.kt", "ViewerPanels.kt"), asks)
    }

    @Test fun `a question that is not a list of sizes is refused`() {
        for (bad in listOf(null, "", "8", "[]", "[8,]", "[,8]", "[8 9]", "[-8]", "[0]", "[1e3]", "[NaN]", "[Infinity]", "[8f]", "[0x10]", "[\"8\"]", "[[8]]", "{\"a\":8}", "[8.1234]", "[10000]", "[1001]",
            List(201) { "8" }.joinToString(",", "[", "]")))
            assertThrows(bad, IllegalArgumentException::class.java) { TextSizes.sizes(bad) }
        assertEquals(200, TextSizes.sizes(List(200) { "8" }.joinToString(",", "[", "]")).size)
        assertEquals(listOf(1000f, .5f), TextSizes.sizes("[1000,0.5]"))
    }
}
