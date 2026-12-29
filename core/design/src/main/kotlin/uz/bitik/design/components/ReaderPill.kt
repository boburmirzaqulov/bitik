package uz.bitik.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikOpacity
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow
import uz.bitik.design.cssBorder

/**
 * The words of [ReaderPill], in the language of the interface: "Öqiş" and "Sahifa"; for a screen reader what the whole is, "Hujjat körinişi",
 * and the names of "Aa", "Matn ölçami", of "A−", "Kiçikroq matn", and of "A+", "Kattaroq matn".
 */
@Immutable
data class ReaderWords(val read: String, val page: String, val views: String, val size: String, val smaller: String, val larger: String)

/** The two ways to see a document: its text in one column as wide as the screen, or the pages as they are printed. */
enum class ReaderView { Read, Page }

/**
 * The buttons that float over a document (`.rdpill`): "Öqiş | Sahifa", and "Aa", which opens the size of the text in their place: "A−  115%  A+".
 *
 * It holds nothing of its own. The screen puts it in the middle, `BitikDimens.viewer.readerPillBottom` above the lower edge of the document (its height is
 * rounded for that place), and gives it the whole width of the screen to choose from: it keeps 8 dp free on each side. The screen also leaves it out in
 * full screen and while the find field has the focus, and closes the size at the first touch of the document ([onSizeOpen]).
 *
 * With larger text "Aa" goes to a line of its own where it has no room, and then the two views too. The end of the document needs
 * so much more room under it: [readerPillMore] of its height (`Modifier.onSizeChanged`).
 *
 * @param view the one that is seen; null: the document has only one, and there is "Aa" alone
 * @param percent the size of the text; while two fingers change it, the size they have reached
 * @param sizeOpen the size is shown. The size belongs to [ReaderView.Read]: who opens it over the pages goes there
 * @param onView is told every tap, also on the view that is seen
 * @param onStep -1 for "A−", 1 for "A+"
 * @param canShrink there is a smaller size; [canGrow]: a larger one
 * @param busy a long document is being laid out: a dot stands in place of the word of its view
 */
@Composable
fun ReaderPill(
    words: ReaderWords, view: ReaderView?, percent: Int, sizeOpen: Boolean,
    onView: (ReaderView) -> Unit, onStep: (Int) -> Unit, onSizeOpen: (Boolean) -> Unit,
    modifier: Modifier = Modifier, canShrink: Boolean = true, canGrow: Boolean = true, busy: Boolean = false,
) {
    val colors = BitikTheme.colors
    val larger = LocalDensity.current.isTextLarger
    val shape = if (larger) PillInLines else BitikTheme.shapes.round
    val line = BitikTheme.hairline
    val aa = remember { FocusRequester() }
    val places = remember { List(4) { ReaderPlace() } }
    val moved = remember { Moved() }
    val sides = with(LocalDensity.current) { if (larger) viewPadding() else BitikDimens.Viewer.readerButtonPaddingH.toPx() }
    val wide = ArrayList<Float>()

    @Composable fun letters(text: String, style: TextStyle, padding: Float, least: Dp) { 
        // Compose's word is by one to four 64ths of a pixel wider than the browser's, and "Öqiş" ends at half a pixel on a phone of 360 dp
        wide += max(with(LocalDensity.current) { least.toPx() }, tagWord(text, style) - 1 / 64f + 2 * padding)
    }
    val button = BitikDimens.Viewer.readerButton
    with(LocalDensity.current) {
        val sizeSide = BitikDimens.Viewer.readerSizePaddingH.toPx()
        if (sizeOpen) {
            letters(SMALLER, BitikType.readerSmaller, sizeSide, button)
            letters("$percent%", BitikType.readerPercent, 0f, BitikDimens.Viewer.readerPercentMinWidth)
            letters(LARGER, BitikType.readerLarger, sizeSide, button)
        } else if (view != null) {
            letters(words.read, BitikType.readerButton, sides, button)
            letters(words.page, BitikType.readerButton, sides, button)
        }
        letters(SIZE, BitikType.readerAa, BitikDimens.Viewer.readerAaPaddingH.toPx(), button)
    }
    val separated = view != null && !larger
    MovedLayout(moved, modifier) { Layout(
        {
            var n = 0
            if (sizeOpen) {
                Letters(SMALLER, BitikType.readerSmaller, places[n++], Modifier.semantics { contentDescription = words.smaller }, enabled = canShrink) { onStep(-1) }
                Percent(percent, places[n++])
                Letters(LARGER, BitikType.readerLarger, places[n++], Modifier.semantics { contentDescription = words.larger }, enabled = canGrow) { onStep(1) }
            } else if (view != null) for (it in ReaderView.entries) Letters(
                if (it == ReaderView.Read) words.read else words.page, BitikType.readerButton, places[n++], look = Look(it == view, colors.accent, colors.onAccent), dot = busy, chooses = true,
            ) { onView(it) }
            Letters(
                SIZE, BitikType.readerAa, places[n],
                Modifier.focusRequester(aa).semantics {
                    contentDescription = words.size
                    stateDescription = "$percent%"          // the `title` of the web's button
                    if (sizeOpen) collapse { onSizeOpen(false); true } else expand { onSizeOpen(true); true }
                },
                look = Look(sizeOpen, colors.accentSoft, colors.accent),
            ) { onSizeOpen(!sizeOpen) }
            if (separated) Spacer(Modifier.background(colors.line))
        },
        Modifier
            .bitikShadow(BitikTheme.shadows.readerPill, shape).backgroundInBorder(colors.chrome, line, shape).border(line, colors.line, shape)
            .pointerInput(Unit) { }          // a tap between the buttons does not go through to the document
            .onPreviewKeyEvent {
                if (!sizeOpen || it.key != Key.Escape) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyDown) { aa.requestFocus(); onSizeOpen(false) }
                true
            }
            .semantics { contentDescription = words.views }.then(if (!sizeOpen && view != null) Modifier.selectableGroup() else Modifier),
        remember(wide.toList(), sizeOpen, view != null, separated) { ReaderLayout(wide, sizeOpen, view != null, separated, places, moved) },
    ) }
}

/**
 * By how much a pill [height] pixels high is higher than its one line of 56 dp: so much more room the end of the document needs, for its
 * last line to be read above the pill. Nothing at 100 % and below, where one line is all there is.
 */
fun Density.readerPillMore(height: Int): Dp = if (isTextLarger) (height.toDp() - ONE_LINE).coerceAtLeast(0.dp) else 0.dp

private val ONE_LINE = 56.dp
/** `:root[data-text="larger"] .rdpill{border-radius:28px}`: "as round as it can be" would be half the height of two lines or three. */
private val PillInLines = RoundedCornerShape(28.dp)
private const val SMALLER = "A−"
private const val LARGER = "A+"
private const val SIZE = "Aa"

/** `:root[data-text="larger"] .rdpill .rdseg button{padding:0 calc(24px - 8px * var(--x14-5))}`: by and by the words get half of it, and "Чтение | Страница" stays in one line. In pixels, cut down to a browser's 64ths. */
internal fun Density.viewPadding(): Float = floor((BitikDimens.Viewer.readerButtonPaddingH.toPx() * (1.5f - textGrowth(BitikType.readerButton) / 2)) * 64) / 64

/** What the layout tells a button: how [wide] it is, and by how much it lies beside its pixel. */
private class ReaderPlace { val at = SubPixel(); var wide by mutableFloatStateOf(0f) }

/** `[aria-pressed="true"]`, `[aria-expanded="true"]`: [on] it has another ground and other letters. */
private class Look(val on: Boolean, val ground: Color, val ink: Color)

/** `.rdpill button`. Ground and letters go to their new colours in .15 s, also when it is pressed; one that is [Look.on] shows nothing of a press. */
@Composable
private fun Letters(
    text: String, style: TextStyle, place: ReaderPlace, modifier: Modifier = Modifier, look: Look? = null, enabled: Boolean = true,
    dot: Boolean = false, chooses: Boolean = false, onClick: () -> Unit,
) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.round
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val isOn = look?.on == true
    val on = animateFloatAsState(if (isOn) 1f else 0f, PillMotion, label = "on")
    val press = animateFloatAsState(if (pressed && !isOn) 1f else 0f, PillMotion, label = "pressed")
    val away = animateFloatAsState(if (dot && isOn) 0f else 1f, PillMotion, label = "letters")
    val word = tagWord(text, style)
    Layout(
        {
            // `color:transparent`, and not a layer without alpha: what is in such a layer does not exist for a screen reader, and this word is the button's only name
            val ink = if (look == null) colors.ink else mixCss(colors.ink, look.ink, on.value)
            BitikText(text, tagStyle(style), color = if (away.value == 1f) ink else ink.copy(alpha = ink.alpha * away.value), maxLines = 1, softWrap = false)
        },
        modifier.then(if (enabled) Modifier else Modifier.alpha(BitikOpacity.disabled)).focusRing(shape)
            .then(if (chooses) Modifier.selectable(isOn, source, BitikPress.none, role = Role.RadioButton, onClick = onClick) else Modifier.clickable(source, BitikPress.none, enabled, role = Role.Button, onClick = onClick))
            .drawBehind {
                val round = CornerRadius(size.height / 2)
                if (press.value > 0) drawRoundRect(colors.chrome2.copy(alpha = press.value), cornerRadius = round)
                if (look != null && on.value > 0) drawRoundRect(look.ground.copy(alpha = on.value), cornerRadius = round)
            }
            .then(if (dot && isOn) Modifier.drawWithContent { drawContent(); dot(look.ink, place) } else Modifier),
    ) { (it), constraints ->
        val placed = it.measure(Constraints())
        layout(constraints.constrainWidth(placed.width), constraints.constrainHeight(placed.height)) {
            placed.place((place.at.x + (place.wide - word) / 2).roundToInt(), tagTop(BitikDimens.Viewer.readerButton.toPx(), exactLine(style), placed.height, place.at.y))
        }
    }
}

/** `radial-gradient(circle,var(--on-accent) 0 3px,transparent 3.5px) center/12px 12px no-repeat`: one dot, whose edge is half a dp soft, in a tile that a browser puts on a whole pixel. */
private fun ContentDrawScope.dot(color: Color, place: ReaderPlace) {
    val solid = BitikDimens.Viewer.readerBusyDot.toPx()
    val end = solid + .5f * density
    val tile = BitikDimens.Viewer.readerBusyStep.toPx()
    fun middle(begins: Float, of: Float) = (begins + (of - tile) / 2).roundToInt() + tile / 2
    val middle = Offset(middle(place.at.x, place.wide), middle(place.at.y, BitikDimens.Viewer.readerButton.toPx()))
    drawCircle(Brush.radialGradient(0f to color, solid / end to color, 1f to color.copy(alpha = 0f), center = middle, radius = end), end, middle)
}

/** `.rdval`, which a screen reader reads out when it changes. */
@Composable
private fun Percent(percent: Int, place: ReaderPlace) {
    val word = exactWidth("$percent%", BitikType.readerPercent)
    Layout({ BitikText("$percent%", BitikType.readerPercent, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 1, softWrap = false) }) { (it), constraints ->
        val placed = it.measure(Constraints())
        layout(constraints.constrainWidth(placed.width), constraints.constrainHeight(placed.height)) {
            placed.place((place.at.x + (place.wide - word) / 2).roundToInt(), (place.at.y + (BitikDimens.Viewer.readerButton.toPx() - placed.height) / 2).roundToInt())
        }
    }
}

/**
 * How a pill that is moved by half of its width lies on the pixels. At 100 % and below the web places it with a `transform`: that does not
 * round, so a pill of 548.69 px is drawn a third of a pixel beside the pixels, and all of its upright edges are a little soft. With
 * larger text the web places it from both sides, and it is sharp.
 */
@Stable
private class Moved {
    var width by mutableIntStateOf(0)
        private set
    var by by mutableFloatStateOf(0f)
        private set

    /** The pill begins at [begins] and is [across] wide; from the pixel nearest to that it is drawn [by] further on. */
    fun tell(begins: Float, across: Float, by: Float) { width = (begins + across).roundToInt() - begins.roundToInt(); this.by = by }
}

/** As wide as the pill really is, and the [pill] in it, a part of a pixel beside. */
@Composable
private fun MovedLayout(moved: Moved, modifier: Modifier, pill: @Composable () -> Unit) = Layout(pill, modifier, remember(moved) { MovedPolicy(moved) })

/** Who asks for its size is answered by the pill: [Moved] is written only when that is measured, and an answer from it was "no width at all". */
private class MovedPolicy(private val moved: Moved) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placed = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        return layout(constraints.constrainWidth(moved.width), constraints.constrainHeight(placed.height)) { if (moved.by == 0f) placed.place(0, 0) else placed.placeWithLayer(0, 0) { translationX = moved.by } }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = measurables.single().minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = measurables.single().maxIntrinsicWidth(height)
}

private val PillMotion = tween<Float>(BitikMotion.toggleMs, easing = BitikMotion.ease)

/** The pill before rounding, from the corner inside its border and padding: how large its content is, and each thing's left, top and width. */
internal class ReaderPlaces(val wide: Float, val high: Float, val left: List<Float>, val top: List<Float>, val width: List<Float>)

/**
 * Where the buttons [wide] pixels wide stand in at most [room]; the last one is "Aa", those before it the group. In one line, 2 dp apart and
 * before "Aa" [beforeAa]. With larger text what has no room goes on below (`flex-wrap`): "Aa" as wide as the whole line, and the views
 * ([wraps]) each in its own, as wide as that too.
 */
internal fun Density.readerPlaces(wide: List<Float>, room: Float, beforeAa: Float, wraps: Boolean): ReaderPlaces {
    val gap = BitikSpace.gap2.toPx()
    val button = BitikDimens.Viewer.readerButton.toPx()
    val aa = wide.last()
    val group = wide.dropLast(1)
    val together = group.sum() + (group.size - 1).coerceAtLeast(0) * gap
    val whole = if (group.isEmpty()) aa else together + beforeAa + aa
    val oneLine = !isTextLarger || whole <= room || group.isEmpty()
    val across = if (oneLine) whole else room
    val lines = if (group.isEmpty()) emptyList() else if (!oneLine && wraps) wrapped(group, gap, room) else listOf(group.indices)
    val left = ArrayList<Float>(); val top = ArrayList<Float>(); val width = ArrayList<Float>()
    var y = 0f
    for (line in lines) {
        val used = line.sumOf { group[it].toDouble() }.toFloat() + (line.count() - 1) * gap
        // a group that has a line for itself stands in its middle; one that needs several is as wide as the line, and its buttons share that
        val more = if (lines.size > 1) (room - used) / line.count() else 0f
        var x = if (oneLine || lines.size > 1) 0f else (room - used) / 2
        for (i in line) { left += x; top += y; width += group[i] + more; x += group[i] + more + gap }
        y += button + gap
    }
    if (oneLine) { left += whole - aa; top += 0f; width += aa } else { left += 0f; top += y; width += room }
    return ReaderPlaces(across, top.last() + button, left, top, width)
}

private class ReaderLayout(private val wide: List<Float>, private val sizeOpen: Boolean, private val hasViews: Boolean, private val separated: Boolean, private val places: List<ReaderPlace>, private val moved: Moved) : MeasurePolicy {
    /** `.rdsep` with its margins and the two gaps beside it: 11 dp, which with larger text is the gap itself. Without the views there is only the gap. */
    private fun Density.beforeAa() = if (hasViews || isTextLarger) (BitikSpace.gap2 * 2 + BitikDimens.Viewer.readerSeparatorMarginH * 2 + 1.dp).toPx() else BitikSpace.gap2.toPx()
    /** The border is whole pixels: said in dp they come back as a hair less, and what begins 12.5 px behind a whole pixel is painted at 12, not at 13. */
    private fun Density.frame() = BitikDimens.Viewer.readerPillPadding.toPx() + cssBorder(BitikDimens.hairline).roundToPx()

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val frame = frame()
        // a window can be narrower than what is kept free beside the pill (split screen): less than no room is an exception, and the app closes
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - BitikDimens.Viewer.readerPillWidthInset.toPx() - 2 * frame).coerceAtLeast(0f) else Float.MAX_VALUE
        val put = readerPlaces(wide, room, beforeAa(), wraps = !sizeOpen)
        val across = put.wide + 2 * frame
        val high = put.high + 2 * frame
        // where it will stand: in the middle of the width, and readerPillBottom above the last pixel of the screen, which is a whole one
        val begins = if (constraints.hasBoundedWidth) (constraints.maxWidth - across) / 2 else 0f
        // `left:50%;transform:translateX(-50%)`: everything is put on whole pixels from the middle on, and then moved as it is
        val x = if (constraints.hasBoundedWidth && !isTextLarger) constraints.maxWidth / 2f else begins
        moved.tell(begins, across, if (x == begins) 0f else x.roundToInt() - across / 2 - begins.roundToInt())
        val y = -BitikDimens.Viewer.readerPillBottom.toPx() - high
        val leftEdge = x.roundToInt()
        val topEdge = y.roundToInt()
        fun box(l: Float, t: Float, w: Float, h: Float) = IntRect((x + l).roundToInt() - leftEdge, (y + t).roundToInt() - topEdge, (x + l + w).roundToInt() - leftEdge, (y + t + h).roundToInt() - topEdge)
        val button = BitikDimens.Viewer.readerButton.toPx()
        val boxes = put.left.indices.mapTo(ArrayList()) { i ->
            box(frame + put.left[i], frame + put.top[i], put.width[i], button).also {
                places[i].at.set(x + frame + put.left[i], leftEdge + it.left, y + frame + put.top[i], topEdge + it.top)
                places[i].wide = put.width[i]
            }
        }
        if (separated) {
            val tall = BitikDimens.Viewer.readerSeparatorHeight.toPx()
            boxes += box(frame + put.left.last() - (BitikSpace.gap2 + BitikDimens.Viewer.readerSeparatorMarginH + 1.dp).toPx(), frame + (button - tall) / 2, 1.dp.toPx(), tall)
        }
        val placed = measurables.mapIndexed { i, it -> it.measure(Constraints.fixed(boxes[i].width, boxes[i].height)) }
        return layout(constraints.constrainWidth((x + across).roundToInt() - leftEdge), constraints.constrainHeight((y + high).roundToInt() - topEdge)) {
            placed.forEachIndexed { i, it -> it.place(boxes[i].left, boxes[i].top) }
        }
    }

    private fun Density.atMost() = ceil(wide.sum() + (wide.size - 2).coerceAtLeast(0) * BitikSpace.gap2.toPx() + (if (wide.size > 1) beforeAa() else 0f) + 2 * frame()).toInt()
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = atMost()
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = if (isTextLarger) ceil(wide.max() + 2 * frame()).toInt() else atMost()
}
