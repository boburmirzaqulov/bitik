package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikFlag
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg

/**
 * A group of settings on one rounded surface, `.s-card`: [SettingsRow]s and [SwitchRow]s under each other. The rows draw the
 * hairline below themselves; the last one gets `divider = false` (`.s-card>:last-child`).
 */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, rows: @Composable () -> Unit) {
    val shape = BitikTheme.shapes.card
    // the clip is `overflow:hidden`: a pressed row must not stick out of the round corners
    val told = remember { ExactHeight() }
    PixelRows(modifier.inPixelRows(told).fillMaxWidth().background(BitikTheme.colors.chrome, shape).clip(shape), told = told, rows = rows)
}

// The browser adds up paddings, icons and gaps and rounds the place of each thing once; Compose rounds every one of them, and a
// row of six drifts by two pixels. So these rows are one layout each, which adds the exact lengths and rounds each place once
// (WholePixels.kt), and no modifier around them pads or spaces. The lengths are the CSS's.
private val RowPress = BitikPress.fill()

/** `.s-row`: `padding:6px 12px 6px 14px`, `gap:12px`, the flag 8 px before its word, `min-height:52px` */
private val SettingsRowSpace = with(BitikDimens.Settings) {
    RowSpace(start = rowPaddingStart, afterLead = BitikSpace.gap12, beforeValue = BitikSpace.gap12, inValue = BitikSpace.gap8, beforeTrail = BitikSpace.gap12, end = rowPaddingEnd, vertical = rowPaddingV, minHeight = rowMinHeight)
}

/**
 * A row that opens something, `.s-row`: icon, [text], what is chosen now, and an arrow. [value] and the [flag] before it
 * are the language row's. The text wraps between words, the value stays in one line and keeps its width. As on the web, a word of the
 * text that is wider than what the value leaves is not broken: it runs on under the flag ("Qosımsha tili" on a 320 dp phone). With
 * larger text that would hide the word; there flag and value go under the text as soon as the text does not fit into one line beside
 * them ([ValueRow]), and the text has the whole line.
 *
 * [anchor]: for a row that opens a menu, what the menu asks for its place ([LanguageMenu]).
 */
@Composable
fun SettingsRow(
    icon: BitikSvg,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    flag: BitikSvg? = null,
    divider: Boolean = true,
    anchor: MenuAnchor? = null,
) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    val line = if (divider) BitikTheme.hairline else 0.dp
    val larger = LocalDensity.current.isTextLarger
    val told = remember { ExactHeight() }
    ValueRow(
        lead = { BitikIcon(icon, Modifier.exactly(BitikDimens.icon.settings), colors.accent, BitikDimens.icon.settings) },
        words = { WrappingText(text, BitikTheme.type.body, if (larger) Modifier else Modifier.wholeWords()) },
        value = {
            if (value != null) {
                if (flag != null) BitikFlag(flag, Modifier.exactly(BitikFlags.row.width, BitikFlags.row.height))
                BitikText(value, BitikTheme.type.secondary, color = colors.muted, maxLines = if (larger) Int.MAX_VALUE else 1, softWrap = larger)
            }
        },
        trail = { BitikIcon(BitikIcons.SettingsChev, Modifier.exactly(BitikDimens.icon.chevron), colors.muted, BitikDimens.icon.chevron) },
        space = SettingsRowSpace,
        line = line,
        told = told,
        modifier = modifier.fillMaxWidth().focusRing(RectangleShape, BitikDimens.focusRingOffsetRow).clickable(null, RowPress, role = Role.Button, onClick = onClick).lineBelow(line, colors.desk)
            .then(if (anchor == null) Modifier else anchor.on(told)).rowMinHeight(sizes.rowMinHeight, told),
    )
}

/**
 * A setting that is on or off, `.s-sw`: [text], what it does ([hint]) and a [SettingsSwitch]. The whole row is the switch: a
 * tap anywhere calls [onCheckedChange], and a screen reader says both texts, "switch" and its state in one go. That state is spoken in the
 * phone's language; [stateText] replaces it with a word of the app's.
 */
@Composable
fun SwitchRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    divider: Boolean = true,
    stateText: String? = null,
) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    val line = if (divider) BitikTheme.hairline else 0.dp
    val told = remember { ExactHeight() }
    val at = remember { SubPixel() }
    val hintAt = remember { SubPixel() }
    val room = remember { ExactRoom() }
    Layout(
        content = {
            WrappingText(text, BitikTheme.type.body, room = room)
            if (hint != null) WrappingText(hint, BitikTheme.type.switchHint.wholePixelLines(), Modifier.summedLines(BitikTheme.type.switchHint) { hintAt.y }, color = colors.muted, room = room)
            SettingsSwitch(checked, origin = at)
        },
        modifier = modifier.fillMaxWidth().then(if (stateText == null) Modifier else Modifier.semantics { stateDescription = stateText })
            .focusRing(RectangleShape, BitikDimens.focusRingOffsetRow).toggleable(checked, null, RowPress, role = Role.Switch, onValueChange = onCheckedChange).lineBelow(line, colors.desk)
            .rowMinHeight(sizes.switchRowMinHeight, told),
        measurePolicy = remember(line, told, at, hintAt, room) { SwitchRowLayout(line, told, at, hintAt, room) },
    )
}

/**
 * `.s-sw`: the two texts under each other, and the switch at the end in the middle of the row's height. Not a Row with a Column in it:
 * those round the paddings, the 2 dp between the texts and the lines of the hint one by one, and with larger text the switch stood a
 * pixel off and a card of three rows was three pixels lower than the web's. Every place here is one sum of exact lengths, rounded once.
 */
private class SwitchRowLayout(private val line: Dp, private val told: ExactHeight, private val at: SubPixel, private val hintAt: SubPixel, private val textRoom: ExactRoom) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        2 * BitikDimens.Settings.switchRowPaddingH.toPx() + things.dropLast(1).maxOf(each) + BitikSpace.gap12.toPx() + BitikDimens.Settings.toggleWidth.toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val g = switchRowPlaces(width)
        textRoom.px = g.textRoom
        val room = Constraints(maxWidth = g.textRoom.toInt())
        val label = measurables[0].measure(room)
        val hint = if (measurables.size == 3) measurables[1].measure(room) else null
        // the lines of a hint are whole pixels apart here, and 1.3 of the letters' size on the web: counted as the web has them
        val y = switchRowLines(label.height, hint?.let { exactLines(it.height, BitikType.switchHint) }, line.roundToPx(), constraints.minHeight, told.begins)
        told.tell(y.exact, y.height)
        at.set(g.toggleExact, g.toggle, y.toggleExact, y.toggle)
        hintAt.set(0f, 0, y.hintExact, y.hint)
        val toggle = measurables.last().measure(Constraints.fixed(g.toggleEnd - g.toggle, y.toggleEnd - y.toggle))
        return layout(width, y.height) {
            label.placeRelative(g.text, y.label)
            hint?.placeRelative(g.text, y.hint)
            toggle.placeRelative(g.toggle, y.toggle)
        }
    }
}

/** Where the things of a switch row stand from left to right, in pixels; [toggleExact] is the switch's left edge before rounding. */
internal data class SwitchRowPlaces(val text: Int, val textRoom: Float, val toggle: Int, val toggleEnd: Int, val toggleExact: Float)

internal fun Density.switchRowPlaces(width: Int): SwitchRowPlaces {
    val sizes = BitikDimens.Settings
    val side = sizes.switchRowPaddingH.toPx()
    val toggle = sizes.toggleWidth.toPx()
    return SwitchRowPlaces(
        text = side.roundToInt(), textRoom = (width - 2 * side - toggle - BitikSpace.gap12.toPx()).coerceAtLeast(0f),
        toggle = (width - side - toggle).roundToInt(), toggleEnd = (width - side).roundToInt(), toggleExact = width - side - toggle,
    )
}

/** The height of a switch row, [exact] before rounding, and the tops of its things; [hintExact] and [toggleExact] are the hint's and the switch's before rounding. */
internal data class SwitchRowLines(val height: Int, val exact: Float, val label: Int, val hintExact: Float, val toggle: Int, val toggleEnd: Int, val toggleExact: Float) {
    val hint: Int get() = hintExact.roundToInt()
}

/**
 * [label] and [hint] are the heights of the two texts, the hint's as a browser has it (with its fraction), null without one. The row
 * is 64 dp with its paddings and its [border], more when the texts need more; one that needs no more has the height it is [given]
 * ([PixelRows], or [rowMinHeight]). Everything stands in the middle of the row as it is before rounding, counted from where the row
 * really [begins]: [RowMiddle].
 */
internal fun Density.switchRowLines(label: Int, hint: Float?, border: Int, given: Int, begins: Float = 0f): SwitchRowLines {
    val sizes = BitikDimens.Settings
    val toggle = sizes.toggleHeight.toPx()
    val apart = BitikSpace.gap2.toPx()
    val texts = label + if (hint == null) 0f else apart + hint
    val row = RowMiddle(sizes.switchRowMinHeight.toPx(), sizes.switchRowPaddingV.toPx(), border, max(texts, toggle), given, begins)
    val textsTop = row.of(texts)
    val toggleTop = row.of(toggle)
    return SwitchRowLines(row.height, row.exact, textsTop.roundToInt(), textsTop + label + apart, toggleTop.roundToInt(), (toggleTop + toggle).roundToInt(), toggleTop)
}

/** The switch itself, `.s-tog`: only a picture of [checked], silent and not clickable; the row around it is the control. */
@Composable
fun SettingsSwitch(checked: Boolean, modifier: Modifier = Modifier) = SettingsSwitch(checked, modifier, null)

@Composable
private fun SettingsSwitch(checked: Boolean, modifier: Modifier = Modifier, origin: SubPixel?) {
    val colors = BitikTheme.colors
    SwitchPicture(SwitchKind.Settings, checked, off = colors.toggleOff, on = colors.accent, thumb = colors.toggleThumb, modifier, origin)
}

/** Never narrower than the longest word: what does not fit sticks out at the end and takes no room there. */
private fun Modifier.wholeWords() = layout { measurable, given ->
    val constraints = given.bounded { measurable.maxIntrinsicWidth(Constraints.Infinity).toFloat() }
    val width = maxOf(constraints.maxWidth, measurable.minIntrinsicWidth(Constraints.Infinity))
    val text = measurable.measure(constraints.copy(minWidth = 0, maxWidth = width))
    layout(constraints.maxWidth, text.height) { text.place(0, 0) }
}
