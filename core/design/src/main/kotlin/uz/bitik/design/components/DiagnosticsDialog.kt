package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDialog
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.cssBorder
import uz.bitik.design.icons.BitikIcons

/** The words of [DiagnosticsDialog], in the language of the interface. [empty]: "Hozirça heç qanday xato yozilmagan." [oldHome]: "Eski boş sahifa", for one version. */
@Immutable
data class DiagnosticsWords(val title: String, val note: String, val empty: String, val copy: String, val clear: String, val oldHome: String, val close: String)

/**
 * The Diagnostika sheet (`.dlg.diag`): what the app knows about itself and the phone, and the last errors, as [text] that the user can copy and
 * hand over. The text stands in a box of its own that scrolls; the buttons are always in reach. Only in a window too low for the texts, the least
 * box and the buttons does the whole dialog scroll.
 *
 * @param text in pieces, as if joined by line breaks: each is laid out by itself, for a journal can have a thousand lines
 * @param line what is said about the copy of the data; null: nothing yet
 * @param noErrors [DiagnosticsWords.empty] stands over the box
 * @param onOldHome null: there is no such button
 * @param onClose the button, Back and a tap beside the dialog
 */
@Composable
fun DiagnosticsDialog(words: DiagnosticsWords, text: List<String>, line: String?, noErrors: Boolean, onCopy: () -> Unit, onClear: () -> Unit, onOldHome: (() -> Unit)?, onClose: () -> Unit) = BitikDialog(onClose) {
    BoxWithConstraints {
        val screen = maxWidth
        DialogLayer(onClose, Alignment.Center, DialogRoom.Usual.margin) { DiagnosticsPanel(words, text, line, noErrors, onCopy, onClear, onOldHome, onClose, screen) }
    }
}

/** The dialog without its window. */
@Composable
private fun DiagnosticsPanel(words: DiagnosticsWords, text: List<String>, line: String?, noErrors: Boolean, onCopy: () -> Unit, onClear: () -> Unit, onOldHome: (() -> Unit)?, onClose: () -> Unit, screen: Dp) {
    val exact = remember { ExactRoom() }
    val panel = checkNotNull(LocalPanelHeight.current)
    val muted = BitikTheme.colors.muted
    Layout(
        {
            WrappingText(words.title, BitikTheme.type.dialogTitle, Modifier.semantics { heading() })
            BrowserText(words.note, BitikTheme.type.note, muted, exact)
            if (line != null) BrowserText(line, BitikTheme.type.note, muted, exact)
            if (noErrors) BrowserText(words.empty, BitikTheme.type.dialogText, BitikTheme.colors.ink, exact)
            CompositionLocalProvider(LocalExactWidth provides exact) { JournalBox(text) }
            SmallButtons {
                SmallButton(words.copy, onCopy, icon = BitikIcons.Copy, filled = true)
                SmallButton(words.clear, onClear)
                SmallButton(words.close, onClose)
                if (onOldHome != null) SmallButton(words.oldHome, onOldHome)          // last: the three that stay when it goes have their line to themselves
            }
        },
        Modifier.panel(words.title, BitikDimens.dialog.diagnosticsMaxWidth, screen, DialogRoom.Usual, exact),
        BitikTheme.type.diagnostics.let { remember(panel, it) { DiagnosticsLayout(panel, it) } },
    )
}

/** A paragraph of a dialog, its lines where a browser has them. */
@Composable
private fun BrowserText(text: String, style: TextStyle, color: Color, room: ExactRoom) =
    WrappingText(text, style.wholePixelLines(), Modifier.browserLines(style), color = color, room = room)

/**
 * `flex-direction:column` with one thing that gives way: the journal's box, the last but one, is as high as its text or as what the
 * others leave of the screen, and 96 dp at least. The others are as high as they are. All lengths are added before they are rounded.
 */
private class DiagnosticsLayout(private val panel: ExactHeight, private val journal: TextStyle) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.maxOf(each).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val sizes = BitikDimens.Dialog
        val gap = BitikSpace.gap12.toPx()
        val box = measurables.lastIndex - 1
        val room = Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth)
        val placed = arrayOfNulls<Placeable>(measurables.size)
        val high = FloatArray(measurables.size)
        for (i in measurables.indices) if (i != box) placed[i] = measurables[i].measure(room).also { high[i] = measurables[i].exact(it) }
        val others = high.sum() + (measurables.size - 1) * gap + 2 * sizes.padding.toPx()
        val most = max(sizes.diagnosticsMinHeight.toPx(), (panel.room ?: Constraints.Infinity) - others)
        high[box] = min(most, journalHeight(measurables[box], constraints.maxWidth, journal))
        val all = others + high[box]
        // in the middle of the screen the panel itself may begin on a part of a pixel, and what is in it is counted from there
        val begins = panel.room?.let { val top = max(0f, (it - all) / 2); top - top.roundToInt() } ?: 0f
        val tops = IntArray(measurables.size)
        var y = begins + sizes.padding.toPx()
        for (i in measurables.indices) {
            tops[i] = y.roundToInt()
            measurables[i].told?.putAt(y, tops[i])
            // the box after it is told where it begins: its lines are counted from there, and so is the lower edge, where it is cut
            if (i == box) placed[i] = measurables[i].measure(room.copy(maxHeight = (y + high[i]).roundToInt() - tops[i]))
            y += high[i] + gap
        }
        val height = panel.painted(all)
        panel.tell(all, height)
        return layout(constraints.maxWidth, height) { placed.forEachIndexed { i, it -> it!!.place(0, tops[i]) } }
    }
}

/** How high the journal's box would like to be, before rounding: its lines, paddings and borders. */
private fun Density.journalHeight(box: Measurable, width: Int, style: TextStyle): Float {
    val around = 2 * (BitikDimens.Dialog.diagnosticsPaddingV.toPx() + cssBorder(BitikDimens.hairline).roundToPx())
    return around + exactLines((box.maxIntrinsicHeight(width) - around).roundToInt(), style)
}

/** `.diag-text`: the text on a ground of its own, with a border round it, inside of which it scrolls. It can be selected, a part of it too. */
@Composable
private fun JournalBox(text: List<String>) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.diagnostics
    val line = BitikTheme.hairline
    val told = remember { ExactHeight() }
    val style = BitikTheme.type.diagnostics
    val whole = with(LocalDensity.current) { wholeLinePx(style.fontSize.toPx(), style.lineHeight.value) }
    val letter = exactWidth("0", style)
    val padding = BitikDimens.dialog.diagnosticsPaddingV
    // The box scrolls round what can be selected, which has the focus: so the keys that turn a page scroll it.
    Box(Modifier.inPixelRows(told).fillMaxWidth().focusRing(shape).background(colors.codeBackground, shape).border(line, colors.line, shape).inBorder().clip(shape).verticalScroll(rememberScrollState())) {
        SelectionContainer {
            PixelRows(Modifier.journalWidth(LocalExactWidth.current, letter), top = padding, bottom = padding, told = told) {
                text.forEachIndexed { i, part ->
                    // Each but the last keeps its line break, or what is selected across two of them would be copied as one line.
                    val last = i == text.lastIndex
                    BitikText(if (last) part else part + "\n", style.wholePixelLines(), Modifier.browserLines(style).then(if (last) Modifier else Modifier.withoutLastLine(whole)))
                }
            }
        }
    }
}

/** The empty line after a line break at a text's end takes no room. */
private fun Modifier.withoutLastLine(line: Float) = layout { text, constraints ->
    val placed = text.measure(constraints)
    layout(placed.width, (placed.height - line).roundToInt().coerceAtLeast(0)) { placed.place(0, 0) }
}

/** Room for the border, which is whole pixels on each side and is a part of the height that is told. */
private fun Modifier.inBorder() = layout { content, constraints ->
    val line = cssBorder(BitikDimens.hairline).roundToPx()
    val placed = content.measure(Constraints(maxWidth = (constraints.maxWidth - 2 * line).coerceAtLeast(0), maxHeight = if (constraints.hasBoundedHeight) (constraints.maxHeight - 2 * line).coerceAtLeast(0) else Constraints.Infinity))
    layout(constraints.maxWidth, placed.height + 2 * line) { placed.place(line, line) }
}

/**
 * The text's horizontal paddings. As many letters go into a line as in a browser, which counts with parts of a pixel (37 letters of 18.9 px
 * into 699.5): all are equally wide, a [letter], so the text is made just as wide as the whole ones that have room.
 */
private fun Modifier.journalWidth(exact: ExactRoom?, letter: Float) = layout { text, constraints ->
    val padding = BitikDimens.Dialog.diagnosticsPaddingH.toPx()
    val borders = 2 * cssBorder(BitikDimens.hairline).roundToPx()
    val room = exact.or(constraints.maxWidth + borders) - borders - 2 * padding
    val wide = ceil(max(1f, floor(room / letter + 1f / 64)) * letter).toInt()
    val placed = text.measure(Constraints(minWidth = wide, maxWidth = wide, maxHeight = constraints.maxHeight))
    layout(constraints.maxWidth, placed.height) { placed.place(padding.roundToInt(), 0) }
}
