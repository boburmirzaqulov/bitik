package uz.bitik.design.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.icons.BitikIcons

// Settings' own parts besides its cards (Settings.kt): the page, its header, the captions, the choice of a theme, the last line.

/**
 * The page of Settings (`#settings`): the header with [title] and the way [back][onBack] stays, the [rows] under it scroll. They are no wider
 * than 720 dp and stand in the middle of a wide screen (`@media (min-width:700px) .s-main>*`), with the gutter on both sides of that: on the home
 * page the gutter is a part of the 720.
 */
@Composable
fun SettingsPane(title: String, backLabel: String, onBack: () -> Unit, modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState(), rows: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    val sizes = BitikDimens.settings
    Layout(
        listOf(
            { SettingsHeader(title, backLabel, onBack) },
            { PixelRows(Modifier.verticalScroll(scroll).pageWidth(), top = sizes.listPaddingTop, bottom = sizes.listPaddingBottom, told = told, rows = rows) },
        ),
        modifier.semantics { paneTitle = title }.background(BitikTheme.colors.desk),
    ) { (header, page), constraints ->
        val width = constraints.maxWidth
        val head = header[0].measure(Constraints(maxWidth = width))
        val top = header[0].exact(head)
        told.putAt(top, top.roundToInt())
        val rest = page[0].measure(Constraints.fixed(width, (constraints.maxHeight - top.roundToInt()).coerceAtLeast(0)))
        layout(width, constraints.maxHeight) {
            head.place(0, 0)
            rest.place(0, top.roundToInt())
        }
    }
}

/** The place of the page's content from left to right, both edges rounded by themselves. */
private fun Modifier.pageWidth() = layout { content, constraints ->
    val gutter = BitikDimens.gutter.toPx()
    val wide = min(constraints.maxWidth - 2 * gutter, BitikDimens.contentMaxWidth.toPx())
    val left = (constraints.maxWidth - wide) / 2
    val x = left.roundToInt()
    val placed = content.measure(Constraints(maxHeight = constraints.maxHeight).let { it.copy(minWidth = max(0, (left + wide).roundToInt() - x), maxWidth = max(0, (left + wide).roundToInt() - x)) })
    layout(constraints.maxWidth, max(placed.height, constraints.minHeight)) { placed.place(x, 0) }          // on a high screen the rows stay at the top
}

/** `.s-top`: Back, 4 dp from the edge, and the title. */
@Composable
private fun SettingsHeader(title: String, backLabel: String, onBack: () -> Unit) {
    val told = remember { ExactHeight() }
    Layout(
        content = {
            IconButton(BitikIcons.Back, backLabel, onBack, kind = IconButtonKind.Round)
            WrappingText(title, BitikTheme.type.settingsTitle, Modifier.semantics { heading() })
        },
        modifier = Modifier.inPixelRows(told),
    ) { (back, words), constraints ->
        val sizes = BitikDimens.Settings
        val button = back.measure(Constraints())
        val left = (sizes.topPaddingStart + BitikDimens.roundButton + BitikSpace.gap4).toPx()
        val text = words.measure(Constraints(maxWidth = (constraints.maxWidth - left - BitikDimens.gutter.toPx()).toInt().coerceAtLeast(0)))
        val high = max(BitikDimens.roundButton.toPx(), text.height.toFloat())
        val top = sizes.topPaddingTop.toPx()
        val exact = top + high + sizes.topPaddingBottom.toPx()
        told.tell(exact, exact.roundToInt())
        layout(constraints.maxWidth, exact.roundToInt()) {
            button.place(sizes.topPaddingStart.toPx().roundToInt(), (top + (high - BitikDimens.roundButton.toPx()) / 2).roundToInt())
            text.place(left.roundToInt(), (top + (high - text.height) / 2).roundToInt())
        }
    }
}

/** The caption over a group of settings (`.s-cap`), a heading for a screen reader: on the text itself, or it would be a heading without words. */
@Composable
fun SettingsCaption(text: String, modifier: Modifier = Modifier) = with(BitikDimens.settings) {
    PaddedText(text, BitikTheme.type.settingsCaption, modifier, Modifier.semantics { heading() }, side = captionPaddingH, above = captionPaddingTop, below = captionPaddingBottom)
}

/** The last line of Settings (`.s-ver`): the app's version, and that it does not go online. */
@Composable
fun SettingsVersion(text: String, modifier: Modifier = Modifier) =
    PaddedText(text, BitikTheme.type.fine, modifier, side = BitikDimens.settings.versionPadding, above = BitikDimens.settings.versionPadding, centred = true)

/** A quiet text over the whole width with its paddings, which are added to its lines before anything is rounded. */
@Composable
private fun PaddedText(text: String, style: TextStyle, modifier: Modifier, ofText: Modifier = Modifier, side: Dp, above: Dp, below: Dp = 0.dp, centred: Boolean = false) {
    val told = remember { ExactHeight() }
    Layout({ WrappingText(text, style, ofText, color = BitikTheme.colors.muted, centred = centred) }, modifier.inPixelRows(told)) { (it), constraints ->
        val left = side.toPx().roundToInt()
        val placed = it.measure(Constraints.fixedWidth(((constraints.maxWidth - side.toPx()).roundToInt() - left).coerceAtLeast(0)))
        val exact = above.toPx() + placed.height + below.toPx()
        val height = (told.begins + exact).roundToInt()
        told.tell(exact, height)
        layout(constraints.maxWidth, height) { placed.place(left, (told.begins + above.toPx()).roundToInt()) }
    }
}

/**
 * One of a few words beside each other (`.s-seg`): how the app looks, "Tizimga mos", "Yoruğ", "Tungi". [label] is what is chosen, for a screen
 * reader. There are 10 dp before the next card.
 *
 * All are equally wide. With larger text they stand beside each other only while each has room for a word of [longestWord] times the size of
 * its letters, the longest there is in this language (chosen and bold); else each has a line of its own, and no word is broken. The
 * web counts with 4.2, and with 5.2 in Karakalpak: one number for all would put them under each other in every language for the sake of one.
 */
@Composable
fun SettingsChoice(label: String, options: List<String>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier, longestWord: Float = 4.2f) {
    val told = remember { ExactHeight() }
    Layout(
        content = { options.forEachIndexed { i, it -> Segment(it, i == chosen) { onChoose(i) } } },
        modifier = modifier.inPixelRows(told, below = BitikDimens.settings.segmentsMarginBottom).selectableGroup().semantics { contentDescription = label }
            .background(BitikTheme.colors.line, BitikTheme.shapes.segmentTrack),
        measurePolicy = remember(told, longestWord) { SegmentsLayout(told, longestWord) },
    )
}

/** `.s-seg button`: at least 44 dp high, the words in the middle. Nothing is seen of a press, as on the web. */
@Composable
private fun Segment(text: String, chosen: Boolean, onClick: () -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.segment
    val style = if (chosen) BitikTheme.type.segmentSelected else BitikTheme.type.segment
    val told = remember { ExactHeight() }
    val at = remember { SubPixel() }
    Layout(
        { WrappingText(text, style.wholePixelLines(), Modifier.summedLines(style) { at.y }, color = if (chosen) colors.ink else colors.segmentInk, centred = true) },
        Modifier.inPixelRows(told).focusRing(shape).selectable(chosen, null, BitikPress.none, role = Role.RadioButton, onClick = onClick)
            .then(if (chosen) Modifier.bitikShadow(BitikTheme.shadows.segment, shape).background(colors.chrome, shape) else Modifier),
    ) { (words), constraints ->
        val sizes = BitikDimens.Settings
        val side = sizes.segmentPaddingH.toPx()
        val left = side.roundToInt()
        val placed = words.measure(Constraints.fixedWidth(((constraints.maxWidth - side).roundToInt() - left).coerceAtLeast(0)))
        val lines = exactLines(placed.height, style)
        // It is made as high as SegmentsLayout says, which has first asked how high it would be by itself.
        val height = max(segmentHeight(lines).roundToInt(), constraints.minHeight)
        val top = told.begins + (height + told.spare - lines) / 2
        at.set(0f, 0, top, top.roundToInt())
        layout(constraints.maxWidth, height) { placed.place(left, top.roundToInt()) }
    }
}

/** With words [lines] pixels high. */
private fun Density.segmentHeight(lines: Float): Float = max(BitikDimens.Settings.segmentMinHeight.toPx(), lines + 2 * BitikDimens.Settings.segmentPaddingV.toPx())

private class SegmentsLayout(private val told: ExactHeight, private val longestWord: Float) : FillsWidth() {
    private fun Density.padding() = BitikDimens.Settings.segmentsPadding.toPx()

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        2 * padding() + things.size * (things.maxOf(each) + 2 * BitikDimens.Settings.segmentPaddingH.toPx()) + (things.size - 1) * BitikSpace.gap4.toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val gap = BitikSpace.gap4.toPx()
        val n = measurables.size
        val room = constraints.maxWidth - 2 * padding()
        val beside = !isTextLarger || room >= segmentsLeast(n)
        val wide = if (beside) (room - (n - 1) * gap) / n else room
        fun left(i: Int) = padding() + if (beside) i * (wide + gap) else 0f
        fun width(i: Int) = ((left(i) + wide).roundToInt() - left(i).roundToInt()).coerceAtLeast(0)
        // beside each other all are as high as the highest: asked before any is measured
        val heights = List(n) { i -> segmentHeight(exactLines((measurables[i].minIntrinsicHeight(width(i)) - 2 * BitikDimens.Settings.segmentPaddingV.toPx()).roundToInt(), BitikTheme.type.segment)) }
        val line = heights.max()
        val tops = FloatArray(n)
        var y = told.begins + padding()
        for (i in 0 until n) { tops[i] = y; if (!beside) y += heights[i] + if (i < n - 1) gap else 0f }
        val end = if (beside) y + line else y
        val exact = end + padding() - told.begins
        val height = (told.begins + exact).roundToInt()
        told.tell(exact, height)
        val placed = List(n) { i ->
            val top = tops[i]
            val high = if (beside) line else heights[i]
            val pixels = (top + high).roundToInt() - top.roundToInt()
            measurables[i].told?.apply { putAt(top, top.roundToInt()); tell(high, pixels) }
            measurables[i].measure(Constraints.fixed(width(i), pixels))
        }
        return layout(constraints.maxWidth, height) { placed.forEachIndexed { i, it -> it.placeRelative(left(i).roundToInt(), tops[i].roundToInt()) } }
    }

    /** `(12.6em + 44px - 100%) * 999` as a `flex-basis`: three words with their paddings and gaps, or a whole line. */
    private fun Density.segmentsLeast(n: Int): Float =
        n * longestWord * BitikTheme.type.segment.fontSize.toPx() + (2 * n * BitikDimens.Settings.segmentPaddingH.toPx() + (n - 1) * BitikSpace.gap4.toPx())
}
