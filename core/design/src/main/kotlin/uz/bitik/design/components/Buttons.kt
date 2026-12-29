package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.cssBorder
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A style and the same one centred. Made once: a copy in a composable would be a new style each time. */
private class ButtonText(val oneLine: TextStyle) { val centred = oneLine.copy(textAlign = TextAlign.Center) }

private val PrimaryText = ButtonText(BitikType.buttonPrimary)
private val SecondaryText = ButtonText(BitikType.button)
private val SmallText = ButtonText(BitikType.buttonSmall)
private val SmallPrimaryText = ButtonText(BitikType.buttonSmall.copy(fontWeight = BitikType.buttonPrimary.fontWeight))

/**
 * The text of a button, centred line by line when it needs several. One line is not centred, its box is as wide as itself:
 * Android centres in whole, even pixels, and would put it a pixel to the right. So there are two texts and one of them is
 * measured and drawn: which one is known only here, and a style changed after the measuring would come a frame late.
 *
 * The box of a line has the nearest whole width, as in a browser, not the next larger one, which made "Saqlaş" (143.01 px) a
 * pixel wider than the 88 dp a button has at least.
 */
@Composable
private fun Label(text: String, look: ButtonText, color: Color) {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val density = LocalDensity.current
    // the place after the last letter: every width that Compose tells is rounded up already
    val line = remember(text, look, density) { measurer.measure(text, look.oneLine, density = density).getHorizontalPosition(text.length, true).roundToInt() }
    Layout(
        { BitikText(text, look.oneLine, color = color); WrappingText(text, look.centred, color = color) },
        Modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        remember(line) { LabelLayout(line) },
    )
}

private class LabelLayout(private val line: Int) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val fits = line <= constraints.maxWidth
        // the letters may need the fraction that the rounding took: they get it, the button does not see it. In height too: a button
        // whose layout adds before it rounds (QuestionDialog) can be a pixel lower than its line and its paddings, each rounded by itself
        val room = if (fits) Constraints() else Constraints(maxWidth = constraints.maxWidth)
        val text = measurables[if (fits) 0 else 1].measure(room)
        return layout(constraints.constrainWidth(if (fits) line else text.width), constraints.constrainHeight(text.height)) { text.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = line
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = min(line, measurables[1].minIntrinsicWidth(height))
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = minIntrinsicHeight(measurables, width)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = if (line <= width) measurables[0].minIntrinsicHeight(Constraints.Infinity) else measurables[1].minIntrinsicHeight(width)
}

/**
 * The filled button, `.btn.primary`: the one thing a dialog or a card is there for ("Saqlaş", "Oçiş"). It is as wide as its
 * text; [modifier] makes it wider (`Modifier.fillMaxWidth()` for `width:100%`, [dialogButton] in a dialog).
 *
 * [icon] stands before the text (`svg.i`, silent). [enabled] false only takes the click away: the CSS has no
 * `.btn:disabled`, so on the web such a button looks the same.
 */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: BitikSvg? = null, enabled: Boolean = true) {
    val colors = BitikTheme.colors
    // its border has the colour of its background, so it is only room here
    val inside = BitikDimens.buttonPrimaryPadding + BitikTheme.hairline
    val above = with(LocalDensity.current) { keptHigh(BitikDimens.buttonPrimaryPadding, BitikType.buttonPrimary) } + BitikTheme.hairline
    Row(
        modifier.focusRing(BitikTheme.shapes.button).clickable(null, BitikPress.button, enabled, role = Role.Button, onClick = onClick)
            .background(colors.accent, BitikTheme.shapes.button).padding(inside, above),
        buttonContent(text, PrimaryText.oneLine, icon != null), Alignment.CenterVertically,
    ) {
        if (icon != null) BitikIcon(icon, tint = colors.onAccent)
        Label(text, PrimaryText, colors.onAccent)
    }
}

/** The button with a border, `.btn`: everything beside [PrimaryButton] ("Bekor qiliş", "Yopiş"). Parameters as there. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: BitikSvg? = null, enabled: Boolean = true) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.button
    val line = BitikTheme.hairline
    val above = with(LocalDensity.current) { keptHigh(BitikDimens.buttonPaddingV, BitikType.button) } + line
    Row(
        modifier.focusRing(BitikTheme.shapes.button).clickable(null, BitikPress.button, enabled, role = Role.Button, onClick = onClick)
            .background(colors.chrome, shape).border(line, colors.line, shape)
            .padding(BitikDimens.buttonPaddingH + line, above),
        buttonContent(text, SecondaryText.oneLine, icon != null), Alignment.CenterVertically,
    ) {
        if (icon != null) BitikIcon(icon)
        Label(text, SecondaryText, colors.ink)
    }
}

/** The low one, `.btn.small`, plain or [filled] (`.btn.small.primary`). Several of them stand in a [SmallButtons]. */
@Composable
fun SmallButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: BitikSvg? = null, filled: Boolean = false) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.buttonSmall
    val line = BitikTheme.hairline
    val ink = if (filled) colors.onAccent else colors.ink
    val look = if (filled) SmallPrimaryText else SmallText
    val letters = exactWidth(text, look.oneLine)
    val before = if (icon == null) 0f else with(LocalDensity.current) { (BitikDimens.icon.standard + BitikSpace.gap10).toPx() }
    val place = remember { SmallButtonPlace() }
    Layout(
        {
            if (icon != null) BitikIcon(icon, tint = ink)
            Label(text, look, ink)
        },
        modifier.then(SmallButtonWords(before + letters, place)).focusRing(shape).clickable(null, BitikPress.button, role = Role.Button, onClick = onClick)
            .background(if (filled) colors.accent else colors.chrome, shape).border(line, if (filled) colors.accent else colors.line, shape),
        remember(before, letters) { SmallButtonLayout(before, letters, place) },
    )
}

/** What a [SmallButton] tells its row: how wide its icon and its words in one line are before rounding, and where it wants to hear its [place]. */
internal data class SmallButtonWords(val px: Float, val place: SmallButtonPlace) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@SmallButtonWords
}

/** Where a [SmallButton] really stands and how wide it really is; its box is drawn from pixel to pixel. */
@Stable
internal class SmallButtonPlace {
    /** Null: it stands alone, on whole pixels. */
    var wide: Float? by mutableStateOf(null)
    var aside: Float by mutableFloatStateOf(0f)
}

/** Border and padding at a side of a [SmallButton]. */
internal fun Density.smallButtonSide(): Float = (BitikDimens.buttonSmallPaddingH + cssBorder(BitikDimens.hairline)).toPx()

/** Icon and words in the middle, their places counted from the button's real edge: rounded once, not with the button first and in it again. */
private class SmallButtonLayout(private val before: Float, private val letters: Float, private val place: SmallButtonPlace) : MeasurePolicy {
    private fun Density.high() = (keptHigh(BitikDimens.buttonSmallPaddingV, BitikType.buttonSmall) + cssBorder(BitikDimens.hairline)).roundToPx()
    /** The room for the words. In one line they have as much as they need: a pixel lost in rounding must not break them. */
    private fun Density.room(wide: Float): Int = (wide - 2 * smallButtonSide() - before).let { if (it >= letters - 1) ceil(letters).toInt() + 1 else it.toInt().coerceAtLeast(1) }

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val natural = before + letters + 2 * smallButtonSide()
        val wide = place.wide ?: min(natural, constraints.maxWidth.toFloat()).coerceAtLeast(constraints.minWidth.toFloat())
        val icon = if (measurables.size > 1) measurables[0].measure(Constraints()) else null
        val words = measurables.last().measure(Constraints(maxWidth = room(wide)))
        val width = constraints.constrainWidth(wide.roundToInt())
        val height = constraints.constrainHeight(max(icon?.height ?: 0, words.height) + 2 * high())
        val left = place.aside + (wide - before - min(letters, words.width.toFloat())) / 2
        return layout(width, height) {
            icon?.placeRelative(left.roundToInt(), ((height - icon.height) / 2f).roundToInt())
            words.placeRelative((left + before).roundToInt(), ((height - words.height) / 2f).roundToInt())
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ceil(before + 2 * smallButtonSide()).toInt() + measurables.last().minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ceil(before + letters + 2 * smallButtonSide()).toInt()
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        val words = measurables.last().minIntrinsicHeight(room(width.toFloat()))
        return 2 * high() + if (measurables.size > 1) max(BitikDimens.icon.standard.roundToPx(), words) else words
    }
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = minIntrinsicHeight(measurables, width)
}

/**
 * [SmallButton]s beside each other, 8 dp apart, that go on in the next line where one has no room (`.diag-acts`, `flex-wrap`). At the normal text
 * size those of a line fill it: each gets as much more than its words need as the others. With larger text each is as wide as its words, on
 * the right, like the buttons of every dialog. Those of one line are equally high.
 */
@Composable
fun SmallButtons(modifier: Modifier = Modifier, buttons: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    Layout(buttons, modifier.inPixelRows(told), remember(told) { SmallButtonsLayout(told) })
}

private class SmallButtonsLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.sumOf(each) + (things.size - 1) * BitikSpace.gap8.toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val gap = BitikSpace.gap8.toPx()
        val room = constraints.maxWidth.toFloat()
        val words = measurables.map { it.parentData as SmallButtonWords }
        val natural = words.map { min(it.px + 2 * smallButtonSide(), room) }
        val lines = wrapped(natural, gap, room)
        val x = FloatArray(measurables.size)
        val y = FloatArray(lines.size)
        val wide = FloatArray(measurables.size)
        val high = FloatArray(lines.size)
        var top = 0f
        lines.forEachIndexed { n, line ->
            val spare = room - line.sumOf { natural[it].toDouble() }.toFloat() - (line.count() - 1) * gap
            var left = if (isTextLarger) spare else 0f
            for (i in line) {
                x[i] = left
                wide[i] = natural[i] + if (isTextLarger) 0f else spare / line.count()
                words[i].place.wide = wide[i]
                words[i].place.aside = left - left.roundToInt()
                left += wide[i] + gap
                high[n] = max(high[n], smallButtonHeight(measurables[i], wide[i].roundToInt()))
            }
            if (n > 0) top += gap
            y[n] = top
            top += high[n]
        }
        told.tell(top, top.roundToInt())
        // where it really begins is known when it is placed, and decides only on which pixel each line stands
        val placed = lines.flatMapIndexed { n, line -> line.map { i -> n to measurables[i].measure(Constraints.fixed((x[i] + wide[i]).roundToInt() - x[i].roundToInt(), (y[n] + high[n]).roundToInt() - y[n].roundToInt())) } }
        return layout(constraints.maxWidth, top.roundToInt()) { placed.forEachIndexed { i, (n, it) -> it.placeRelative(x[i].roundToInt(), (told.begins + y[n]).roundToInt()) } }
    }
}

/** How high a [SmallButton] is before rounding, [width] pixels wide: its paddings and borders, and the icon of 22 dp or the lines of its words, which are whole pixels. */
internal fun Density.smallButtonHeight(button: IntrinsicMeasurable, width: Int): Float {
    val side = keptHigh(BitikDimens.buttonSmallPaddingV, BitikType.buttonSmall) + cssBorder(BitikDimens.hairline)
    val asked = button.minIntrinsicHeight(width) - 2 * side.roundToPx()
    val icon = BitikDimens.icon.standard
    return 2 * side.toPx() + if (asked == icon.roundToPx()) icon.toPx() else asked.toFloat()
}

/**
 * Buttons under each other, 8 dp apart, all as wide as the place (`.dlg .acts`, `.info-card .acts`): the first a [PrimaryButton], the others [SecondaryButton]s, their
 * heights added before they are rounded. [middle]: see [LocalButtonMiddle].
 */
@Composable
internal fun WideButtons(modifier: Modifier = Modifier, middle: SubPixel? = null, buttons: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    Layout({ if (middle == null) buttons() else CompositionLocalProvider(LocalButtonMiddle provides middle, content = buttons) }, modifier.inPixelRows(told), remember(told) { WideButtonsLayout(told) })
}

private class WideButtonsLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.maxOf(each).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val tops = IntArray(measurables.size)
        val icon = BitikDimens.icon.standard
        var y = told.begins
        val placed = measurables.mapIndexed { i, it ->
            val padding = if (i == 0) keptHigh(BitikDimens.buttonPrimaryPadding, BitikType.buttonPrimary) else keptHigh(BitikDimens.buttonPaddingV, BitikType.button)
            val inside = padding + cssBorder(BitikDimens.hairline)
            val asked = it.minIntrinsicHeight(width) - 2 * inside.roundToPx()
            // an icon that is higher than the words has a fraction, lines of words have none
            val high = 2 * inside.toPx() + if (asked == icon.roundToPx()) icon.toPx() else asked.toFloat()
            tops[i] = y.roundToInt()
            val bottom = (y + high).roundToInt()
            y += high + BitikSpace.gap8.toPx()
            it.measure(Constraints.fixed(width, bottom - tops[i]))
        }
        val exact = y - BitikSpace.gap8.toPx() - told.begins
        val height = exact.roundToInt()
        told.tell(exact, height)
        return layout(width, height) { placed.forEachIndexed { i, it -> it.placeRelative(0, tops[i]) } }
    }
}

/** Which of the things so [wide] stand in which line of [room], [gap] apart: as many as go into it, one at least. */
internal fun wrapped(wide: List<Float>, gap: Float, room: Float): List<IntRange> {
    val lines = ArrayList<IntRange>()
    var from = 0
    var used = 0f
    for (i in wide.indices) {
        val more = if (i == from) wide[i] else used + gap + wide[i]
        if (i > from && more > room + 1f / 64) { lines += from until i; from = i; used = wide[i] } else used = more
    }
    if (wide.isNotEmpty()) lines += from..wide.lastIndex
    return lines
}

/**
 * The padding above and below the words of a button, [padding] at the normal text size. Below that it grows by two thirds of what the letters
 * have lost, so that the button does not get lower with them (`:root[data-text="smaller"] .btn{padding-top:calc(…)}`).
 */
internal fun Density.keptHigh(padding: Dp, style: TextStyle): Dp = if (fontScale < 1f) padding + ((style.fontSize.value - style.fontSize.toDp().value) * .67f).dp else padding

/** `.btn{gap:10px;justify-content:center}` */
private val ButtonContent = Arrangement.spacedBy(BitikSpace.gap10, Alignment.CenterHorizontally)

/** How far the middle of the buttons in here really lies from the middle of the pixels they are drawn on: [SubPixel.x]. Null: they begin and end on whole pixels. */
private val LocalButtonMiddle = staticCompositionLocalOf<SubPixel?> { null }

@Composable
private fun buttonContent(text: String, style: TextStyle, hasIcon: Boolean): Arrangement.Horizontal {
    val middle = LocalButtonMiddle.current ?: return ButtonContent
    val letters = exactWidth(text, style)
    return remember(middle, letters, hasIcon) { ExactMiddle(middle, letters, if (hasIcon) BitikDimens.icon.standard + BitikSpace.gap10 else 0.dp) }
}

/** The same with every place counted from the button's real edges and rounded once: [before] the words, icon and gap as they are and not as they were measured, and the [letters] of one line. */
private class ExactMiddle(private val middle: SubPixel, private val letters: Float, private val before: Dp) : Arrangement.Horizontal {
    override val spacing = BitikSpace.gap10
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) {
        val room = sizes.last().toFloat()
        val left = middle.x + (totalSize - before.toPx() - min(letters, room)) / 2
        val words = left + before.toPx()
        outPositions[0] = left.roundToInt()
        // Lines under each other are centred by Android, which cuts the width of each to an even number: they stand up to a pixel further to the right already
        outPositions[outPositions.lastIndex] = if (letters.roundToInt() > room) floor(words).toInt() else words.roundToInt()
    }
}

/**
 * `.vd-acts .btn`: how small a button in a dialog of the viewer may get, 88 by 44 dp. With larger text the two buttons of a dialog may
 * stand one under the other ([DialogButtons]), and a line of a wrapping row cannot make them equally high: so both are as high as the
 * filled one is at least ([dialogButtonLeast]). Like `defaultMinSize`, it gives way to a size that the parent asks for.
 */
fun Modifier.dialogButton(): Modifier = this then DialogButtonSize

private data object DialogButtonSize : ModifierNodeElement<DialogButtonSizeNode>() {
    override fun create() = DialogButtonSizeNode()
    override fun update(node: DialogButtonSizeNode) {}
}

private class DialogButtonSizeNode : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val wide = if (constraints.minWidth == 0) dialogButtonMinWidth().coerceAtMost(constraints.maxWidth) else constraints.minWidth
        val high = if (constraints.minHeight == 0) dialogButtonMinHeight().coerceAtMost(constraints.maxHeight) else constraints.minHeight
        val placed = measurable.measure(Constraints(wide, constraints.maxWidth, high, constraints.maxHeight))
        return layout(placed.width, placed.height) { placed.placeRelative(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.minIntrinsicWidth(height).coerceAtLeast(dialogButtonMinWidth())
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(height).coerceAtLeast(dialogButtonMinWidth())
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.minIntrinsicHeight(width).coerceAtLeast(dialogButtonMinHeight())
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.maxIntrinsicHeight(width).coerceAtLeast(dialogButtonMinHeight())
}

internal fun Density.dialogButtonMinWidth(): Int = BitikDimens.dialog.buttonMinWidth.roundToPx()

/** A line of the filled button's letters in their own size, as the web's rule for larger text counts it: a browser makes it 1.18 to 1.25. */
private const val PRIMARY_LINE = 1.26f

/**
 * 44 dp. With larger text: what the filled button has around its words, twice its padding and its border (34 dp), and a line of its
 * 16.5 sp: `:root[data-text="larger"] .vd-acts:has(.primary) .btn{min-height:calc(34px + var(--sp16-5,16.5px) * 1.26)}`.
 */
internal fun Density.dialogButtonLeast(): Float =
    if (isTextLarger) ((BitikDimens.buttonPrimaryPadding + BitikDimens.hairline) * 2).toPx() + PRIMARY_LINE * BitikType.buttonPrimary.fontSize.toPx() else BitikDimens.dialog.buttonMinHeight.toPx()

/** [dialogButtonLeast] in whole pixels, for a button that is measured by itself. */
internal fun Density.dialogButtonMinHeight(): Int = dialogButtonLeast().roundToInt()
