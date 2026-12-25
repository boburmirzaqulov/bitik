package uz.bitik.design.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.Css

class ComponentsTest {
    // ---------- toast ----------
    private fun toast(word: Int, natural: Int) = toastWidth(word, natural, screen = 945, paddings = 84f, inset = 84f)

    @Test fun `a short toast is as wide as its text`() = assertEquals(184f, toast(word = 60, natural = 100))
    @Test fun `a long one takes half of the screen, not rounded`() = assertEquals(472.5f, toast(word = 200, natural = 1500))
    @Test fun `but never less than its longest word`() = assertEquals(584f, toast(word = 500, natural = 1500))
    @Test fun `and never more than the screen without its margins`() = assertEquals(861f, toast(word = 2000, natural = 3000))

    @Test fun `a new toast takes the place of the last, and an action may show the next one`() {
        val state = ToastState()
        assertNull(state.shown)
        state.show("a")
        val first = assertNotNull(state.shown)
        assertEquals(3000, first.ms)
        state.show("a")
        assertTrue(state.shown !== first, "the same text again must start its time again")
        state.show("removed", action = "undo") { state.show("restored") }
        state.act(assertNotNull(state.shown))
        assertEquals("restored", state.shown?.text, "closed before the action, not after it")
        state.hide()
        assertNull(state.shown)
    }

    @Test fun `the host that came last shows the toast, and the one below takes over what is left`() {
        val state = ToastState()
        assertTrue(state.isOnTop("anybody"), "the first frame, before any host has come in")
        state.enter("screen"); state.enter("dialog")
        assertTrue(state.isOnTop("dialog")); assertTrue(!state.isOnTop("screen"))
        state.leave("dialog")
        assertTrue(state.isOnTop("screen"))
        state.show("a", ms = 60_000)
        Thread.sleep(20)
        assertTrue(assertNotNull(state.shown).left() in 1..59_985)
    }

    // ---------- the line under a toast's action ----------
    private fun line(vararg letters: Pair<Float, Float>, width: Float = 100f) =
        WebUnderline.lineAround(letters.map { WebUnderline.Piece(it.first, it.second) }, width, 4f).map { it.start to it.end }

    @Test fun `the line keeps its distance from the letters that reach into it`() {
        assertEquals(listOf(0f to 100f), line())
        assertEquals(listOf(0f to 16f, 34f to 100f), line(20f to 30f))
        assertEquals(listOf(0f to 16f, 54f to 100f), line(36f to 50f, 20f to 30f), "gaps that meet are one gap, in any order")
        assertEquals(listOf(0f to 16f, 54f to 100f), line(20f to 50f, 25f to 30f), "a small one inside a large one")
        assertEquals(listOf(9f to 91f), line(-1f to 5f, 95f to 101f), "at both ends")
        assertEquals(emptyList(), line(2f to 97f))
    }

    // ---------- switch, lines, dialog ----------
    @Test fun `the switch mixes its colours in sRGB and ends in the exact one`() {
        val off = Color(0xFF7F8B88); val on = Color(0xFF0F6E7A)
        assertEquals(off, mixCss(off, on, 0f))
        assertEquals(on, mixCss(off, on, 1f))
        assertEquals(Color(0xFF804000), mixCss(Color(0xFFFF0000), Color(0xFF008000), .5f))
    }

    @Test fun `a line height is the nearest whole pixel`() = with(Density(2.625f)) {
        assertEquals(44f, wholeLinePx(13 * 2.625f, 1.3f))          // 44.36
        assertEquals(49f, wholeLinePx(13 * 2.625f, 1.45f))          // 49.48
        assertEquals(17f, wholeLinePx(13f, 1.3f))          // 16.9
    }

    @Test fun `a low window has a tighter dialog`() {
        assertEquals(BitikDimens.dialog.lowScreenPadding, DialogRoom.of(430.dp).margin)          // max-height includes its limit
        assertEquals(BitikSpace.gap8, DialogRoom.of(300.dp).gap)
        assertEquals(BitikDimens.dialog.screenPadding, DialogRoom.of(431.dp).margin)
    }

    /** Tops and heights of rows that need [heights] pixels (0: no more than 52 dp), at density 2.625. */
    private fun rows(gap: Float, vararg heights: Int): Pair<List<Int>, Int> {
        val places = RowPlaces(gap)
        val tops = heights.map { places.edge.also { _ -> places.add(maxOf(it, places.least(136.5f)), 136.5f) } }
        return tops to places.end
    }

    @Test fun `rows are rounded where they stand, not each by itself`() {
        assertEquals(listOf(0, 137, 273) to 410, rows(0f, 0, 0, 0))          // 409.5
        assertEquals(listOf(0, 158, 315, 473) to 609, rows(21f, 0, 0, 0, 0))          // the action sheet
        assertEquals(listOf(0, 137, 337) to 474, rows(0f, 0, 200, 0), "a row that needs more")
        assertEquals(emptyList<Int>() to 0, rows(21f))
    }

    @Test fun `the content of a dialog begins where the browser rounds it to`() {
        assertEquals(48 to 898, contentEdges(1081.5f, 945f, 47.25f))          // 412 dp: 850 px, not 851
        assertEquals(47 to 814, contentEdges(945f, 861f, 47.25f))          // 360 dp
    }

    @Test fun `buttons that do not fit shrink by what they contain, down to a word or 88 dp`() {
        val inside = intArrayOf(88, 88)
        assertEquals(listOf(284, 416), shrunk(intArrayOf(388, 588), intArrayOf(100, 100), inside, 700).toList())          // 300 and 500 of content give up 276 as 3 to 5
        assertEquals(listOf(231, 469), shrunk(intArrayOf(231, 800), intArrayOf(231, 200), inside, 700).toList())
        assertEquals(listOf(400, 300), shrunk(intArrayOf(800, 310), intArrayOf(200, 300), inside, 700).toList())
    }

    // ---------- name field ----------
    /** What is in a field with room for [max] after [put] is typed or pasted at [at]. */
    private fun typed(before: String, at: Int, put: String, max: Int): String {
        val state = TextFieldState(before)
        state.edit { replace(at, at, put); with(CutToLength(max)) { transformInput() } }
        return state.text.toString()
    }

    @Test fun `too long a text loses the end of what was put in, nothing else`() {
        assertEquals("abXcd", typed("abcd", at = 2, put = "X", max = 5))
        assertEquals("abXYcd", typed("abcd", at = 2, put = "XYZW", max = 6))
        assertEquals("abcd", typed("abcd", at = 2, put = "XYZW", max = 4))
    }

    @Test fun `an emoji is taken whole or not at all`() {
        assertEquals(2, keptOf("a😀b".substring(1), 1))
        assertEquals(0, keptOf("😀", 1))
        assertEquals(1, keptOf("a😀", 1))
        assertEquals(0, keptOf("ab", 5))
    }

    /** [Placeholder] is the browser's own colour, right for as long as the CSS says nothing about this field's placeholder. */
    @Test fun `the CSS gives the name field's placeholder no colour`() {
        val html = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "web/index.html") }.first { it.isFile }.readText()
        val rules = Css.parse(html.substringAfter("<style>").substringBefore("</style>")).map { it.selector }.filter { "placeholder" in it }
        // the first two are the search field's; the second only ends a placeholder that does not fit in "…", with larger text, and so does the
        // third for the viewer's find field. None is the name field's
        assertEquals(listOf(".h-field input::placeholder", ":root[data-text=\"larger\"] .h-field input:placeholder-shown", ":root[data-text=\"larger\"] .findbar input:placeholder-shown"), rules)
    }

    @Test fun `a name is as long as on the web`() {
        val html = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "web/index.html") }.first { it.isFile }.readText()
        assertEquals(NAME_MAX, Regex("""TITLE_MAX = (\d+)""").find(html)!!.groupValues[1].toInt())
    }
}
