package uz.bitik.design.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.cssBorder
import uz.bitik.design.icons.BitikIcons

// The bar under an open document (`.vfoot`): what a text, a web page and a workbook have there. It hangs from the lower edge of the
// screen, so its places are counted from there. In full screen, and for a workbook with one sheet, the screen leaves it out.

/** The words of [TextFoot], in the language of the interface: "Çiroyli", "Asl", "Qatorni öraş", "Nusxa". */
@Immutable
data class TextFootWords(val pretty: String, val raw: String, val wrap: String, val copy: String)

/**
 * Under a text (`VIEW.text`): as it is meant to be read or as it is in the file, whether long lines wrap, and the button that copies it.
 *
 * With larger text what has no room goes on in a line below, the copy button always at the right end.
 *
 * @param pretty the text is shown arranged; null: there is nothing to choose, as for everything but JSON
 */
@Composable
fun TextFoot(
    words: TextFootWords, pretty: Boolean?, wrap: Boolean, onPretty: (Boolean) -> Unit, onWrap: (Boolean) -> Unit, onCopy: () -> Unit,
    modifier: Modifier = Modifier, insets: WindowInsets = safeArea(),
) = Foot(modifier, insets) {
    if (pretty != null) TwoWays(words.pretty, words.raw, pretty, onPretty)
    Segments(listOf(words.wrap), if (wrap) 0 else -1) { Modifier.toggleable(wrap, null, BitikPress.none, role = Role.Switch, onValueChange = onWrap) }
    SmallButton(words.copy, onCopy, icon = BitikIcons.Copy)
}

/** Under a web page (`VIEW.html`): the [page] itself or its [code]. */
@Composable
fun HtmlFoot(page: String, code: String, showsPage: Boolean, onPage: (Boolean) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = safeArea()) =
    Foot(modifier, insets) { TwoWays(page, code, showsPage, onPage) }

/**
 * Under a workbook (`.tabs`): the [names] of its sheets, of which [shown] is the one that is seen. They are as wide as their names and
 * scroll sideways. As on the web nothing scrolls by itself: a sheet that is shown again after a restart can have its tab beyond the edge.
 *
 * A workbook may have a thousand sheets, and as many tabs take most of a second to make on a phone. So of more than [FEW_TABS] there are only those in reach ([inReach]); the row is as long
 * as all of them, and a screen reader hears how many there are.
 *
 * @param scroll how far the row is drawn along. One that is remembered here stays for as long as this is in the same place of the screen, also when another
 *   workbook is opened there: its row would begin where the last one was left. So the caller puts this into a `key` of the document, or gives a state that belongs to it.
 */
@Composable
fun SheetTabs(names: List<String>, shown: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = safeArea(), scroll: ScrollState = rememberScrollState()) = Foot(modifier, insets) {
    val density = LocalDensity.current
    val line = BitikTheme.hairline
    val measurer = rememberTextMeasurer(cacheSize = 1)          // one for all names, other than exactWidth
    fun wide(name: String, on: Boolean) = measurer.measure(name, segmentStyle(on), density = density).getHorizontalPosition(name.length, true) + with(density) { (BitikDimens.Viewer.sheetTabPaddingH + line).toPx() * 2 }
    val plain = remember(names, measurer, density, line) { names.map { wide(it, false) } }
    val wide = remember(plain, shown) { plain.mapIndexed { i, it -> if (i == shown) wide(names[i], true) else it } }
    val letters = letterHeight(BitikType.small)
    val high = with(density) { footHigh(letters + (BitikDimens.Viewer.sheetTabPaddingV + line).toPx() * 2, TAB_LEAST) }
    val at = remember { SubPixel() }
    val places = remember(names.size) { List(names.size) { SubPixel() } }
    // the one that the keys are on stays, wherever the row is drawn: with it the focus would go
    var held by remember(names.size) { mutableIntStateOf(-1) }
    val reach = inReach(wide, scroll)
    val there = remember(names.size, reach, held) { names.indices.filter { it in reach || it == held } }
    Layout(
        {
            there.forEach { i ->
                key(i) {
                    val modifier = Modifier.onFocusChanged { if (it.isFocused) held = i else if (held == i) held = -1 }.semantics { collectionItemInfo = CollectionItemInfo(0, 1, i, 1) }
                    Tab(names[i], i == shown, segmentStyle(i == shown), places[i], modifier) { onChoose(i) }
                }
            }
        },
        Modifier.then(FootPart(Float.NaN, high, at)).clipToBounds().horizontalScroll(scroll).selectableGroup().semantics { collectionInfo = CollectionInfo(1, names.size) },
        remember(wide, high, letters, places, there) { TabsLayout(wide, there, high, letters, at, places) },
    )
}

/** So many tabs are simply all there. */
private const val FEW_TABS = 40

/**
 * The tabs that can be seen and those that a finger or a key can bring in before the next frame: one width of the row before what is seen, and one behind it. It changes when the row was drawn
 * along by its width, not with every pixel.
 */
@Composable
private fun inReach(wide: List<Float>, scroll: ScrollState): IntRange {
    if (wide.size <= FEW_TABS) return wide.indices
    val gap = with(LocalDensity.current) { BitikSpace.gap4.toPx() }
    val window = LocalWindowInfo.current.containerSize.width          // the row does not know its own width before the first frame
    val reach by remember(wide, scroll, gap, window) {
        val ends = FloatArray(wide.size)
        wide.foldIndexed(0f) { i, x, it -> ends[i] = x + it; x + it + gap }
        derivedStateOf {
            val view = max(scroll.viewportSize, window).coerceAtLeast(1)
            val from = (scroll.value / view - 1) * view.toFloat()
            // none: the letters have become smaller, and with them the row, and how far it is drawn along is only put right when it is measured, which comes later
            val first = ends.indexOfFirst { it >= from }.let { if (it < 0) wide.lastIndex else it }
            var last = first
            while (last < wide.lastIndex && ends[last] + gap < from + 4 * view) last++
            first..last
        }
    }
    return reach
}

/** `.tabs button` */
@Composable
private fun Tab(name: String, shown: Boolean, style: TextStyle, at: SubPixel, modifier: Modifier, onClick: () -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.sheetTab
    val line = BitikTheme.hairline
    Words(
        name, style, if (shown) colors.accent else colors.ink, at,
        modifier.focusRing(shape).selectable(shown, null, BitikPress.none, role = Role.Tab, onClick = onClick)
            .backgroundInBorder(if (shown) colors.accentSoft else colors.chrome, line, shape).border(line, if (shown) colors.accent else colors.line, shape),
    )
}

/** @param there which of the tabs the things are that are laid out; [wide] has all of them */
private class TabsLayout(private val wide: List<Float>, private val there: List<Int>, private val high: Float, private val letters: Int, private val at: SubPixel, private val places: List<SubPixel>) : FillsWidth() {
    private fun Density.all() = wide.sum() + (wide.size - 1).coerceAtLeast(0) * BitikSpace.gap4.toPx()
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = all()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val side = (BitikDimens.Viewer.sheetTabPaddingH + cssBorder(BitikDimens.hairline)).toPx()
        val height = constraints.minHeight.takeIf { it > 0 } ?: high.roundToInt()
        var x = at.x
        val begins = FloatArray(wide.size) { i -> x.also { x += wide[i] + BitikSpace.gap4.toPx() } }
        val tabs = measurables.mapIndexed { k, it ->
            val i = there[k]
            val left = begins[i].roundToInt()
            places[i].set(begins[i] + side, left, at.y + (high - letters) / 2, 0)
            left to it.measure(Constraints.fixed((begins[i] + wide[i]).roundToInt() - left, height))
        }
        return layout(max(constraints.minWidth, all().roundToInt()), height) { tabs.forEach { (left, it) -> it.placeRelative(left, 0) } }
    }
}

// ---------- `.seg` ----------

/** Two things of which one is seen, [first] or [second]. */
@Composable
private fun TwoWays(first: String, second: String, isFirst: Boolean, onChoose: (Boolean) -> Unit) = Segments(listOf(first, second), if (isFirst) 0 else 1, Modifier.selectableGroup()) {
    Modifier.selectable(isFirst == (it == 0), null, BitikPress.none, role = Role.RadioButton) { onChoose(it == 0) }
}

/**
 * `.seg`: words beside each other in one frame, the one that is [on] filled. [press] makes each of them something to tap; nothing is seen of
 * the press, as on the web. The frame cuts off what reaches out of it, and so the ring of the focus too: of the web's ring there is only
 * its one side that lies on the neighbour, and none at all where there is no neighbour.
 */
@Composable
private fun Segments(texts: List<String>, on: Int, modifier: Modifier = Modifier, press: (Int) -> Modifier) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.segmented
    val line = BitikTheme.hairline
    val density = LocalDensity.current
    val styles = texts.indices.map { segmentStyle(it == on) }
    val wide = texts.mapIndexed { i, it -> exactWidth(it, styles[i]) + with(density) { BitikDimens.Viewer.segmentedPaddingH.toPx() * 2 } }
    val letters = letterHeight(BitikType.small)
    val high = with(density) { footHigh(letters + BitikDimens.Viewer.segmentedPaddingV.toPx() * 2, SEGMENT_LEAST) }
    val frame = with(density) { line.toPx() }
    val at = remember { SubPixel() }
    val places = remember(texts.size) { List(texts.size) { SubPixel() } }
    Layout(
        {
            texts.forEachIndexed { i, it ->
                Words(it, styles[i], if (i == on) colors.accent else colors.ink, places[i], Modifier.focusRing(RectangleShape).then(press(i)).then(if (i == on) Modifier.background(colors.accentSoft) else Modifier))
            }
        },
        modifier.then(FootPart(wide.sum() + 2 * frame, high + 2 * frame, at)).border(line, colors.line, shape).drawWithCache {
            // `overflow:hidden`: along the inner side of the border
            val radius = CornerRadius(shape.topStart.toPx(size, this) - frame)
            val inside = Path().apply { addRoundRect(RoundRect(frame, frame, size.width - frame, size.height - frame, radius)) }
            onDrawWithContent { clipPath(inside) { this@onDrawWithContent.drawContent() } }
        },
        remember(wide, high, letters, places) { SegmentedLayout(wide, high, letters, at, places) },
    )
}

private class SegmentedLayout(private val wide: List<Float>, private val high: Float, private val letters: Int, private val at: SubPixel, private val places: List<SubPixel>) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = wide.sum() + 2 * cssBorder(BitikDimens.hairline).toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val line = cssBorder(BitikDimens.hairline).toPx()
        val top = line.roundToInt()
        val inner = (at.y + line + high).roundToInt() - top
        var x = at.x + line
        val lefts = IntArray(wide.size)
        val segments = measurables.mapIndexed { i, it ->
            lefts[i] = x.roundToInt()
            places[i].set(x + BitikDimens.Viewer.segmentedPaddingH.toPx(), lefts[i], at.y + line + (high - letters) / 2, top)
            x += wide[i]
            it.measure(Constraints.fixed(x.roundToInt() - lefts[i], inner))
        }
        return layout(constraints.maxWidth, max(constraints.minHeight, inner + 2 * top)) { segments.forEachIndexed { i, it -> it.placeRelative(lefts[i], top) } }
    }
}

private fun segmentStyle(on: Boolean): TextStyle = if (on) BitikType.smallStrong else BitikType.small

/** One line of [text] in something to tap, whose layout has said where the letters begin ([at]: from the upper left corner of this, before rounding). */
@Composable
private fun Words(text: String, style: TextStyle, color: Color, at: SubPixel, modifier: Modifier) =
    Layout({ BitikText(text, style, color = color, maxLines = 1, softWrap = false) }, modifier) { (words), constraints ->
        val placed = words.measure(Constraints())
        layout(constraints.constrainWidth(placed.width), constraints.constrainHeight(placed.height)) { placed.placeRelative(at.x.roundToInt(), at.y.roundToInt()) }
    }

// ---------- the bar ----------

/** `:root[data-text="smaller"] .seg button{min-height:31px}`, and 33 px for `.tabs button`: below 100 % only, so that what is tapped does not get lower than it is there. */
private val SEGMENT_LEAST = 31.dp
private val TAB_LEAST = 33.dp

/** The height of something to tap that is as high as its [words] and paddings, and with smaller text at least [least]. */
internal fun Density.footHigh(words: Float, least: Dp): Float = if (fontScale < 1f) max(words, least.toPx()) else words

/** What a part of the bar tells it: how large it is before rounding ([wide] NaN: all that is left), and where it wants to hear by how much it lies beside its pixel. */
private data class FootPart(val wide: Float, val high: Float, val at: SubPixel) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@FootPart
}

@Composable
private fun Foot(modifier: Modifier, insets: WindowInsets, content: @Composable () -> Unit) {
    val colors = BitikTheme.colors
    val (left, right) = gutters(insets)
    val hairline = BitikTheme.hairline
    // a finger beside the buttons does not go through to the document
    Layout(content, modifier.fillMaxWidth().pointerInput(Unit) { }.background(colors.chrome).lineAbove(hairline, colors.line), remember(left, right, hairline) { FootLayout(left, right, hairline) })
}

/**
 * The parts of the bar from the left, 6 dp apart, each in the middle of its line; a [SmallButton] at the right end. There is a flexible
 * room before it (`.sp`), which has a gap of its own on each side. In one line, whatever the width: the button gets narrower where there is
 * no room, down to its longest word, and then runs out of the bar, as on the web. With larger text there are as many lines as it needs.
 */
private class FootLayout(private val left: Dp, private val right: Dp, private val line: Dp) : FillsWidth() {
    private fun Density.natural(part: IntrinsicMeasurable, room: Float): Float = when (val says = part.parentData) {
        is SmallButtonWords -> says.px + 2 * smallButtonSide()
        is FootPart -> if (says.wide.isNaN()) room else says.wide
        else -> error("not a part of the bar")
    }

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        (left + right).toPx() + things.sumOf { natural(it, each(it).toFloat()).toDouble() }.toFloat() + things.size * BitikSpace.gap6.toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val gap = BitikSpace.gap6.toPx()
        val room = (constraints.maxWidth - left.toPx() - right.toPx()).coerceAtLeast(0f)
        val button = measurables.indexOfLast { it.parentData is SmallButtonWords }
        val wide = FloatArray(measurables.size) { natural(measurables[it], room) }
        // the flexible room is a thing of its own in the line, with no width until all have one
        val things = measurables.indices.flatMap { if (it == button) listOf(-1, it) else listOf(it) }
        val lines = if (isTextLarger) wrapped(things.map { if (it < 0) 0f else wide[it] }, gap, room) else listOf(things.indices)
        val x = FloatArray(measurables.size)
        val middle = FloatArray(measurables.size)
        val high = FloatArray(measurables.size)
        var top = line.toPx() + BitikDimens.Viewer.barPaddingV.toPx()
        for (l in lines) {
            var spare = room - (l.count() - 1) * gap - l.sumOf { if (things[it] < 0) 0.0 else wide[things[it]].toDouble() }.toFloat()
            if (spare < 0 && button >= 0 && l.any { things[it] == button }) {
                val narrow = max(measurables[button].minIntrinsicWidth(Constraints.Infinity).toFloat(), wide[button] + spare)
                spare += wide[button] - narrow
                wide[button] = narrow
            }
            var from = left.toPx()
            for (n in l) {
                val i = things[n]
                // `margin-left:auto`, when the flexible room is at the end of the line before
                if (i == button && n == l.first) from += max(0f, spare)
                if (i < 0) { from += max(0f, spare) + gap; continue }
                x[i] = from
                high[i] = (measurables[i].parentData as? FootPart)?.high ?: smallButtonHeight(measurables[i], wide[i].roundToInt())
                from += wide[i] + gap
            }
            val tall = l.maxOf { if (things[it] < 0) 0f else high[things[it]] }
            for (n in l) if (things[n] >= 0) middle[things[n]] = top + tall / 2
            top += tall + gap
        }
        val exact = top - gap + BitikDimens.Viewer.barPaddingV.toPx()
        // it hangs from the last pixel of the screen: what a browser rounds is the distance from there
        val height = fromWholeEnd(exact)
        val placed = measurables.mapIndexed { i, it ->
            val upper = height - exact + middle[i] - high[i] / 2
            val part = it.parentData
            if (part is FootPart) part.at.set(x[i], x[i].roundToInt(), upper, upper.roundToInt())
            if (part is SmallButtonWords) { part.place.wide = wide[i]; part.place.aside = x[i] - x[i].roundToInt() }
            Triple(x[i].roundToInt(), upper.roundToInt(), it.measure(Constraints.fixed((x[i] + wide[i]).roundToInt() - x[i].roundToInt(), (upper + high[i]).roundToInt() - upper.roundToInt())))
        }
        return layout(constraints.maxWidth, constraints.constrainHeight(height)) { for ((left, upper, it) in placed) it.placeRelative(left, upper) }
    }
}
