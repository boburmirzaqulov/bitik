package uz.bitik.design.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikType
import uz.bitik.design.Css

class ComponentsTest {
    // ---------- toast ----------
    private fun toast(word: Int, natural: Int, asItLikes: Boolean = false) = toastWidth(word, natural.toFloat(), screen = 945, paddings = 84f, inset = 84f, asItLikes)

    @Test fun `a short toast is as wide as its text`() = assertEquals(184f, toast(word = 60, natural = 100))
    @Test fun `a long one takes half of the screen, not rounded`() = assertEquals(472.5f, toast(word = 200, natural = 1500))
    @Test fun `but never less than its longest word`() = assertEquals(584f, toast(word = 500, natural = 1500))
    @Test fun `and never more than the screen without its margins`() = assertEquals(861f, toast(word = 2000, natural = 3000))

    /** docs/large-text.md: at 200 % half of the screen made a toast of two sentences eight lines high. */
    @Test fun `with larger text, or a wide one, a long toast takes the screen without its margins, and a short one is still as wide as its text`() {
        assertEquals(861f, toast(word = 200, natural = 1500, asItLikes = true))
        assertEquals(861f, toast(word = 2000, natural = 3000, asItLikes = true), "a word wider than that is broken, not written on")
        assertEquals(584f, toast(word = 60, natural = 500, asItLikes = true))
        assertEquals(184f, toast(word = 60, natural = 100, asItLikes = true))
    }

    @Test fun `a toast without any room has no width, not less than none`() {
        for (larger in listOf(false, true)) for (screen in listOf(0, 40, 84)) assertEquals(0f, toastWidth(200, 1500f, screen, 84f, 84f, larger), "$screen px")
    }

    /**
     * `.tact{display:inline-block;padding:4px 2px}` in the captures of toast-action: lines of 44 px with the baseline at 36 (100 %, 2.625), of 73
     * with 60 (130 %, 3.25), where the action has a line of its own. The toast is so high with its two paddings.
     */
    @Test fun `the action of a toast stands on the baseline of its line and makes the line higher`() {
        val beside = ActionLine(above = 44, lastUp = 36, lastDown = 8, letters = 44, baseline = 36, padding = 10.5f)
        assertEquals(161.5f, beside.height + 52.5f); assertEquals(listOf(54.5f, 44f, 65f), listOf(beside.lastTop, beside.boxTop, beside.boxHeight))
        val alone = ActionLine(above = 73, lastUp = 0, lastDown = 0, letters = 73, baseline = 60, padding = 13f)
        assertEquals(237f, alone.height + 65f); assertEquals(73f, alone.boxTop)
        // a text with letters of another font, higher than the action's: the line is as high as it, and the action stands lower
        val high = ActionLine(above = 0, lastUp = 60, lastDown = 20, letters = 44, baseline = 36, padding = 10.5f)
        assertEquals(80f, high.height); assertEquals(0f, high.lastTop); assertEquals(13.5f, high.boxTop)
    }

    /** 52.5 px above the bottom of the screen begin at 52 (2.625), 65 px at 65 (3.25): what hangs from a whole pixel loses the half. */
    @Test fun `a length counted back from a whole pixel loses its half`() {
        assertEquals(52, fromWholeEnd(52.5f)); assertEquals(65, fromWholeEnd(65f)); assertEquals(60, fromWholeEnd(60f))
        assertEquals(53, fromWholeEnd(52.51f)); assertEquals(52, fromWholeEnd(52.49f)); assertEquals(0, fromWholeEnd(0f))
    }

    @Test fun `a new toast takes the place of the last, and an action may show the next one`() {
        val state = ToastState()
        assertNull(state.shown)
        state.show("a")
        val first = assertNotNull(state.shown)
        assertEquals(3000, first.ms)
        assertTrue(!first.wide)
        state.show("a")
        assertTrue(state.shown !== first, "the same text again must start its time again")
        state.show("removed", action = "undo") { state.show("restored") }
        state.act(assertNotNull(state.shown))
        assertEquals("restored", state.shown?.text, "closed before the action, not after it")
        state.show("long", ms = 6000, wide = true)
        assertTrue(assertNotNull(state.shown).wide)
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

    // ---------- a room without an edge ----------
    @Test fun `a room without an edge gets the width of its things, as far as constraints can hold it`() {
        assertEquals(Constraints(maxWidth = 300), Constraints(maxWidth = 300).bounded { error("it has an edge") })
        assertEquals(Constraints(maxWidth = 413, maxHeight = 900), Constraints(maxHeight = 900).bounded { 412.2f })
        assertEquals(500, Constraints(minWidth = 500).bounded { 412f }.maxWidth)
        for (high in listOf(900, Constraints.Infinity)) for (wide in listOf(262_143f, 300_000f, 1e12f)) {          // a name of 10,000 letters
            val room = Constraints(maxHeight = high).bounded { wide }
            assertTrue(room.hasBoundedWidth && room.maxWidth in 262_000..262_142, "$wide px: $room")
        }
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

    /** toast-action at 130 %, 3 px per dp: "Qaytariş" from 144 to 376 (231.7 px), its gaps from 220 to 243 and from 350 to 372. */
    @Test fun `the gaps of the line are cut at whole pixels and its ends stay where the word's are`() {
        val line = WebUnderline(top = 3f, height = 5f, width = 231.7f, listOf(WebUnderline.Piece(0f, 75.8f), WebUnderline.Piece(98.7f, 205.9f), WebUnderline.Piece(228.4f, 231.7f)))
        assertEquals(listOf(0f to 76f, 99f to 206f, 228f to 231.7f), List(3) { line.edges(it, 0f) })
        // a word that begins at a part of a pixel: 75.8 + .4 is still 76, 228.4 + .4 is 229
        assertEquals(listOf(.4f to 76f, 99f to 206f, 229f to 232.1f), List(3) { line.edges(it, .4f) }.map { (a, b) -> a to (b * 10).roundToInt() / 10f })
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
        assertEquals(listOf(0, 137, 337) to 473, rows(0f, 0, 200, 0), "a row that needs more counts from where the sum is (136.5), not from the pixel it was put on")
        assertEquals(emptyList<Int>() to 0, rows(21f))
    }

    /** The web's recent files at 200 % (the capture of recent-card): rows of 298.75 px, the later ones under a line of 2 px. Their hairlines are at 299, 599 or 600, and 900; the card ends at 1201. */
    @Test fun `rows that say how high they are before rounding are added with their fractions`() {
        val places = RowPlaces(gap = 0f)
        val tops = listOf(299 to 298.75f, 301 to 300.75f, 301 to 300.75f, 301 to 300.75f).map { (measured, exact) -> places.edge.also { _ -> places.add(measured, 0f, exact) } }
        assertEquals(listOf(0, 299, 600, 900) to 1201, tops to places.end)
        // rounded one by one they ended at 1202, the last line a pixel low
        val whole = RowPlaces(gap = 0f)
        for (h in listOf(299, 301, 301, 301)) whole.add(h, 0f)
        assertEquals(1202, whole.end)
    }

    /** The action sheet at 3.25 px per dp: 14 dp above the name (45.5 px), 10 dp under it (32.5), four rows of 169 px 26 apart, 8 dp below: 913 px, the rows from 133. */
    @Test fun `paddings and the room after a row are added before anything is rounded`() {
        val places = RowPlaces(gap = 0f, start = 45.5f)
        assertEquals(46, places.edge)
        places.add(55, 0f, after = 32.5f)
        assertEquals(133, places.edge)
        places.add(754, 0f)
        assertEquals(913, (places.exactEnd + 26f).roundToInt())
        // as paddings of their own: 46 + 55 + 33 = 134, and 914 in all
    }

    /**
     * A row is as high as it is given when it needs no more than its least height, and its things stand where a browser paints them
     * from where the row really begins: the switch of a menu row (28 dp in a row of 52 with 4 dp above and below and a line of 2 px,
     * at 2.625) begins 30.5 px under the row's top, which is painted 31 px under a row that begins on its pixel and is 137 px high,
     * and 30 px under the next one, which begins half a pixel before its pixel and is 136 px high (the web's menu has both in turn).
     */
    @Test fun `the middle of a row is that of the row before rounding, from where the row begins`() {
        fun row(given: Int, begins: Float) = RowMiddle(least = 136.5f, padding = 10.5f, border = 2, content = 73.5f, given = given, begins = begins)
        assertEquals(137 to 31, row(137, 0f).let { it.height to it.of(73.5f).roundToInt() })
        assertEquals(136 to 30, row(136, -.5f).let { it.height to it.of(73.5f).roundToInt() })
        assertEquals(136.5f, row(136, -.5f).exact)
        // a row that text made higher has its own height
        val grown = RowMiddle(least = 168f, padding = 21f, border = 2, content = 124.945f, given = 168)
        assertEquals(169, grown.height); assertEquals(168.945f, grown.exact, .001f); assertEquals(41, grown.of(84f).roundToInt(), "41.47: the switch at 130 %")
        // its caller made it higher than it is (`heightIn`): that is its height before rounding too, or the next row begins inside it
        fun higher(content: Float, given: Int) = RowMiddle(least = 136.5f, padding = 10.5f, border = 2, content = content, given = given).let { Triple(it.exact, it.height, it.of(73.5f)) }
        assertEquals(Triple(315f, 315, 119.75f), higher(73.5f, 315)); assertEquals(Triple(315f, 315, 119.75f), higher(150f, 315))
        assertEquals(173f to 173, higher(150f, 137).let { it.first to it.second }, "but not when the texts need more")
        // nobody gave it a height: its own, on a whole pixel
        assertEquals(137, RowMiddle(136.5f, 10.5f, 2, 20f, given = 0).height)
    }

    /** `PixelRows` tells each row where it begins: the rows of a menu from the bottom of the screen, a card's from its top. */
    @Test fun `rows are told the part of a pixel they begin at`() {
        val told = ExactHeight()
        told.putAt(599.5f, 600); assertEquals(-.5f, told.begins)
        told.putAt(300.75f, 301); assertEquals(-.25f, told.begins, .001f)
        told.putAt(136f, 136); assertEquals(0f, told.begins)
        told.tell(298.75f, 299); assertEquals(-.25f, told.spare)
        told.tell(262.59375f, 264); assertEquals(-1.40625f, told.spare, "three lines of 87.53 px, each measured with 88: the hint of a dialog at 180 %")
        // the third row of the recent files at 200 %: its tile begins 54.875 px under the button, which begins at 601.5
        with(Density(2.625f, 2f)) { assertEquals(54, recentRowLines(85, 158.625f, 0, begins = -.5f).tile); assertEquals(55, recentRowLines(85, 158.625f, 0).tile); assertEquals(298.75f, recentRowLines(85, 158.625f, 0).exact, .01f) }
    }

    /**
     * The captures of pieces that begin on a whole pixel: the viewer's bar at 130 % (31.5 + 62 + 49 + 2 = 144.5) is painted 145 px high, a
     * caption at 200 % and 3 px per dp (157.5) 158. A half goes up whatever the sum is made of.
     */
    @Test fun `a height with text in it is rounded like every other`() {
        assertEquals(145, RowMiddle(least = 115.5f, padding = 15.75f, border = 2, content = 111f, given = 0).height)
        assertEquals(144, RowMiddle(least = 115.5f, padding = 15.75f, border = 2, content = 110.9f, given = 0).height)
    }

    // ---------- the switch row (the captures of switch-row-off: 360 dp at 2.625 at 100, 130 and 200 %; 394 dp at 3.25) ----------
    @Test fun `a switch row puts its texts and its switch where the browser does`() {
        with(Density(2.625f)) {
            assertEquals(SwitchRowPlaces(text = 37, textRoom = 619.5f, toggle = 688, toggleEnd = 824, toggleExact = 687.75f), switchRowPlaces(861))
            // 100 %: the label 48 px, a hint of one line 44.36; 168 px with the line of 2: texts from 34.18, the switch from 41
            val y = switchRowLines(48, 44.36f, border = 2, given = 168)
            assertEquals(listOf(168, 34, 87, 41, 125), listOf(y.height, y.label, y.hint, y.toggle, y.toggleEnd))
        }
        with(Density(2.625f, 1.3f)) {
            // 130 %: 61 and 58.7 px: 168.95 px, the switch from 41.48 (it stood at 42 when paddings and gap were rounded one by one)
            val y = switchRowLines(61, 58.7f, border = 2, given = 168)
            assertEquals(listOf(169, 21, 87, 41, 125), listOf(y.height, y.label, y.hint, y.toggle, y.toggleEnd)); assertEquals(168.95f, y.exact, .01f)
        }
        with(Density(2.625f, 2f)) {
            // 200 %: 85 px and two lines of 85.31: 304.87 px, the switch from 109.44
            val y = switchRowLines(85, 170.62f, border = 2, given = 168)
            assertEquals(listOf(305, 21, 111, 109, 193), listOf(y.height, y.label, y.hint, y.toggle, y.toggleEnd)); assertEquals(304.87f, y.exact, .01f)
        }
        with(Density(3.25f)) {
            // the owner's phone: 208 px with a line of 3; the switch from 50.5 to 154.5, painted 51 to 155, and 169 px wide from 962.5
            val x = switchRowPlaces(1177)
            assertEquals(listOf(46, 963, 1132), listOf(x.text, x.toggle, x.toggleEnd)); assertEquals(962.5f, x.toggleExact)
            val y = switchRowLines(59, 54.925f, border = 3, given = 208)
            assertEquals(listOf(208, 42, 108, 51, 155), listOf(y.height, y.label, y.hint, y.toggle, y.toggleEnd)); assertEquals(50.5f, y.toggleExact)
            // a screen of 1280 px, not 1281: the switch hangs 214.5 px from the end of its row there too, from 961.5, painted 962 to 1131
            assertEquals(listOf(962, 1131), with(switchRowPlaces(1176)) { listOf(toggle, toggleEnd) })
        }
        with(Density(3f)) {
            val x = switchRowPlaces(984)
            assertEquals(listOf(42, 786, 942), listOf(x.text, x.toggle, x.toggleEnd))
            val y = switchRowLines(54, 50.7f, border = 3, given = 192)
            assertEquals(listOf(192, 47, 143), listOf(y.height, y.toggle, y.toggleEnd))          // from 46.5: every whole dp is whole pixels here, the line of 3 px is not two halves
        }
    }

    /** `.s-tog::after{left:2px;top:2px}`: every edge rounded from its exact place, as a browser does. On the owner's phone the switch begins at 50.5 px and is painted from 51: its knob (57 to 148) lies 6 px under its upper edge, not 7. */
    @Test fun `the knob of a switch is rounded from where the switch really begins`() {
        with(Density(3.25f)) {
            assertEquals(IntRect(7, 6, 98, 97), switchThumb(SwitchKind.Settings, x = .5f, y = -.5f))
            assertEquals(IntRect(7, 7, 98, 98), switchThumb(SwitchKind.Settings, 0f, 0f), "6.5 px from a whole pixel")
        }
        with(Density(2.625f)) { assertEquals(IntRect(5, 5, 79, 79), switchThumb(SwitchKind.Settings, -.25f, 0f)); assertEquals(IntRect(5, 6, 79, 79), switchThumb(SwitchKind.Settings, 0f, .48f)) }
        with(Density(3f)) { assertEquals(IntRect(6, 6, 90, 90), switchThumb(SwitchKind.Settings, 0f, 0f)) }
    }

    // ---------- lines of a hint ----------
    /** A hint of 13 sp with `line-height:1.3` at 200 % (25 dp): 85.31 px a line on the web, 85 here. */
    @Test fun `lines of whole pixels are counted and drawn as the browser's`() = with(Density(2.625f, 2f)) {
        val style = BitikType.switchHint
        assertEquals(85.3125f, exactLine(style), .001f); assertEquals(49.46875f, with(Density(2.625f)) { exactLine(BitikType.fieldHint.copy(lineHeight = 1.45.em)) }, "cut down to 64ths, as the spec sheets have it")
        assertEquals(341.25f, exactLines(340, style), .001f); assertEquals(85.3125f, exactLines(85, style), .001f)
        // line n stands at n times 85.31, rounded: the third and the fourth a pixel further down than three and four times 85
        assertEquals(listOf(0f, 0f, 1f, 1f, 1f, 2f), (0..5).map { lineShift(it, 85.3125f, 85f, 78) })
        assertEquals(listOf(0f, 0f, -1f, -1f), (0..3).map { lineShift(it, 58.7f, 59f, 54) }, "and the other way where the whole pixels are more: a hint at 130 %")
        // where the text begins in its pixel counts for every line: the second of a hint that begins at .3 is 49.47 + .3 further down
        assertEquals(listOf(0f, 1f), (0..1).map { lineShift(it, 49.47f, 49f, 41, begins = .3f) }); assertEquals(listOf(0f, 0f), (0..1).map { lineShift(it, 49.47f, 49f, 41) })
        // at 3 px per dp a line of 50.7 px has 1 px above its letters of 47, and 2 when it is made 51; a cover's name at 3.25 in the same way
        assertEquals(listOf(-1f, -1f, 0f), (0..2).map { lineShift(it, 47.25f, 47f, 48) }, "lines lower than their letters: Compose does not draw the first one above the text")
        assertEquals(listOf(-1f, -1f, -2f), (0..2).map { lineShift(it, 50.7f, 51f, 47) }); assertEquals(-1f, lineShift(0, 48.75f, 49f, 47))
    }

    // ---------- the buttons of a dialog ----------
    /** `.vd-acts .btn{min-height:44px}`; with larger text `calc(34px + var(--sp16-5,16.5px) * 1.26)`: 59.89 dp at 130 % (16.5 sp are 20.55 dp), 69.91 dp at 200 % (28.5 dp). */
    @Test fun `with larger text a button of a dialog is as high as the filled one at least`() {
        for (d in listOf(2.625f, 3f, 3.25f)) {
            assertEquals(44 * d, with(Density(d)) { dialogButtonLeast() }, .001f)
            assertEquals(44 * d, with(Density(d, .85f)) { dialogButtonLeast() }, .001f)
            assertEquals(59.893f * d, with(Density(d, 1.3f)) { dialogButtonLeast() }, .01f)
            assertEquals(69.91f * d, with(Density(d, 2f)) { dialogButtonLeast() }, .01f)
        }
        assertEquals(157, with(Density(2.625f, 1.3f)) { dialogButtonMinHeight() }); assertEquals(116, with(Density(2.625f)) { dialogButtonMinHeight() })
    }

    @Test fun `the content of a dialog begins where the browser rounds it to`() {
        assertEquals(48 to 898, contentEdges(1081.5f, 945f, 47.25f))          // 412 dp: 850 px, not 851
        assertEquals(47 to 814, contentEdges(945f, 861f, 47.25f))          // 360 dp
        assertEquals(58 to 1111, contentEdges(1281f, 1170f, 58.5f))          // the owner's phone: the panel from 55.5 px, painted from 56, its content from 114 to 1167
        assertEquals(59 to 1112, contentEdges(1280f, 1170f, 58.5f))          // and on a screen of 1280 px: the panel from 55, its content from 113.5 to 1166.5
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

    /** `flex-wrap` of the small buttons: by their widths before rounding, and one too wide for a line has a line of its own. */
    @Test fun `things go on in the next line where one has no room`() {
        assertEquals(listOf(0..1, 2..2), wrapped(listOf(100f, 92f, 10f), 8f, 200f))
        assertEquals(listOf(0..0, 1..2), wrapped(listOf(100f, 92.1f, 10f), 8f, 200f))
        assertEquals(listOf(0..0, 1..1, 2..2), wrapped(listOf(10f, 300f, 10f), 8f, 200f))
        assertEquals(emptyList(), wrapped(emptyList(), 8f, 200f))
    }
}
