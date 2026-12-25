package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg
import kotlin.math.min
import kotlin.math.roundToInt

/** A style and the same one centred. Made once: a copy in a composable would be a new style each time. */
private class ButtonText(val oneLine: TextStyle) { val centred = oneLine.copy(textAlign = TextAlign.Center) }

private val PrimaryText = ButtonText(BitikType.buttonPrimary)
private val SecondaryText = ButtonText(BitikType.button)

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
        { BasicText(text, style = look.oneLine, color = { color }); WrappingText(text, look.centred, color = color) },
        Modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        remember(line) { LabelLayout(line) },
    )
}

private class LabelLayout(private val line: Int) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val fits = line <= constraints.maxWidth
        // the letters may need the fraction that the rounding took: they get it, the button does not see it
        val room = if (fits) Constraints(maxHeight = constraints.maxHeight) else constraints.copy(minWidth = 0, minHeight = 0)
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
    Row(
        modifier.focusRing(BitikTheme.shapes.button).clickable(null, BitikPress.button, enabled, role = Role.Button, onClick = onClick)
            .background(colors.accent, BitikTheme.shapes.button).padding(inside),
        ButtonContent, Alignment.CenterVertically,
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
    Row(
        modifier.focusRing(BitikTheme.shapes.button).clickable(null, BitikPress.button, enabled, role = Role.Button, onClick = onClick)
            .background(colors.chrome, shape).border(line, colors.line, shape)
            .padding(BitikDimens.buttonPaddingH + line, BitikDimens.buttonPaddingV + line),
        ButtonContent, Alignment.CenterVertically,
    ) {
        if (icon != null) BitikIcon(icon)
        Label(text, SecondaryText, colors.ink)
    }
}

/** `.btn{gap:10px;justify-content:center}` */
private val ButtonContent = Arrangement.spacedBy(BitikSpace.gap10, Alignment.CenterHorizontally)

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

private fun Density.dialogButtonMinWidth(): Int = BitikDimens.dialog.buttonMinWidth.roundToPx()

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
