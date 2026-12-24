package uz.bitik.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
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
    PixelRows(modifier.fillMaxWidth().background(BitikTheme.colors.chrome, shape).clip(shape), rows = rows)
}

// The browser adds up paddings, icons and gaps and rounds the place of each thing once; Compose rounds every one of them, and a
// row of six drifts by two pixels. So in these rows an icon and the empty space beside it are one box, rounded once, and
// nothing uses `spacedBy`. The lengths are the CSS's.
private val SwitchTexts = Arrangement.spacedBy(BitikSpace.gap2)
private val RowPress = BitikPress.fill()

/**
 * A row that opens something, `.s-row`: icon, [label], what is chosen now, and an arrow. [value] and the [flag] before it
 * are the language row's. The label wraps between words, the value stays in one line and keeps its width. As on the web, a word of the
 * label that is wider than what the value leaves is not broken: it runs on under the flag ("Qosımsha tili" on a 320 dp phone).
 */
@Composable
fun SettingsRow(
    icon: BitikSvg,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    flag: BitikSvg? = null,
    divider: Boolean = true,
) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    val line = if (divider) BitikTheme.hairline else 0.dp
    Row(
        modifier.fillMaxWidth().webFocusRing(RectangleShape, BitikDimens.focusRingOffsetRow).clickable(null, RowPress, role = Role.Button, onClick = onClick).lineBelow(line, colors.desk)
            .rowMinHeight(sizes.rowMinHeight).padding(top = sizes.rowPaddingV, bottom = sizes.rowPaddingV + line),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(sizes.rowPaddingStart + BitikDimens.icon.settings + BitikSpace.gap12).padding(start = sizes.rowPaddingStart)) {
            BitikIcon(icon, tint = colors.accent, size = BitikDimens.icon.settings)
        }
        BitikText(label, BitikTheme.type.body, Modifier.weight(1f).wholeWords())
        if (value != null) {
            Spacer(Modifier.width(BitikSpace.gap12))
            // in the row itself, not in a row of their own as on the web: each centring rounds, and two of them moved the flag by 2 px
            if (flag != null) Box(Modifier.width(BitikFlags.row.width + BitikSpace.gap8)) { BitikFlag(flag) }
            BitikText(value, BitikTheme.type.secondary, color = colors.muted, maxLines = 1, softWrap = false)
        }
        Box(Modifier.width(BitikSpace.gap12 + BitikDimens.icon.chevron + sizes.rowPaddingEnd).padding(start = BitikSpace.gap12)) {
            BitikIcon(BitikIcons.SettingsChev, tint = colors.muted, size = BitikDimens.icon.chevron)
        }
    }
}

/**
 * A setting that is on or off, `.s-sw`: [label], what it does ([hint]) and a [SettingsSwitch]. The whole row is the switch: a
 * tap anywhere calls [onChange], and a screen reader says both texts, "switch" and its state in one go. That state is spoken in the
 * phone's language; [stateText] replaces it with a word of the app's.
 */
@Composable
fun SwitchRow(
    label: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    divider: Boolean = true,
    stateText: String? = null,
) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    val line = if (divider) BitikTheme.hairline else 0.dp
    Row(
        modifier.fillMaxWidth().then(if (stateText == null) Modifier else Modifier.semantics { stateDescription = stateText })
            .webFocusRing(RectangleShape, BitikDimens.focusRingOffsetRow).toggleable(on, null, RowPress, role = Role.Switch, onValueChange = onChange).lineBelow(line, colors.desk)
            .rowMinHeight(sizes.switchRowMinHeight).padding(top = sizes.switchRowPaddingV, bottom = sizes.switchRowPaddingV + line),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = sizes.switchRowPaddingH, end = BitikSpace.gap12), SwitchTexts) {
            BitikText(label, BitikTheme.type.body)
            if (hint != null) BitikText(hint, BitikTheme.type.switchHint.wholePixelLines(), color = colors.muted)
        }
        SettingsSwitch(on, Modifier.width(sizes.toggleWidth + sizes.switchRowPaddingH).padding(end = sizes.switchRowPaddingH))
    }
}

/**
 * The switch itself, `.s-tog`: only a picture of [on], silent and not clickable; the row around it is the control. A change
 * takes [BitikMotion.toggleMs] with [BitikMotion.ease], colour and knob together (the CSS's `transition:… .15s`), and none
 * at all with "remove animations".
 */
@Composable
fun SettingsSwitch(on: Boolean, modifier: Modifier = Modifier) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    // 0 is off, 1 is on; read only while drawing, so an animation composes nothing
    val place = animateFloatAsState(if (on) 1f else 0f, SwitchMotion, label = "switch")
    Box(
        modifier.size(sizes.toggleWidth, sizes.toggleHeight).drawBehind {
            drawRoundRect(mixCss(colors.toggleOff, colors.accent, place.value), cornerRadius = CornerRadius(size.height / 2))
        },
    ) {
        Box(
            Modifier.padding(start = sizes.toggleInset, top = sizes.toggleInset)
                .graphicsLayer { translationX = sizes.toggleTravel.toPx() * place.value }          // a CSS transform: not rounded to whole pixels
                .size(sizes.toggleThumb).bitikShadow(BitikTheme.shadows.toggleThumb, BitikTheme.shapes.toggleThumb)
                .background(colors.toggleThumb, BitikTheme.shapes.toggleThumb),
        )
    }
}

private val SwitchMotion = tween<Float>(BitikMotion.toggleMs, easing = BitikMotion.ease)

/** Between two opaque colours, as a CSS transition goes: in sRGB. Compose's `lerp` goes through Oklab, another colour half way. */
internal fun mixCss(from: Color, to: Color, part: Float): Color = when (part) {
    0f -> from
    1f -> to          // the colour itself, not one a rounding step beside it
    else -> Color(from.red + (to.red - from.red) * part, from.green + (to.green - from.green) * part, from.blue + (to.blue - from.blue) * part)
}

/** Never narrower than the longest word: what does not fit sticks out at the end and takes no room there. */
private fun Modifier.wholeWords() = layout { measurable, constraints ->
    val width = maxOf(constraints.maxWidth, measurable.minIntrinsicWidth(Constraints.Infinity))
    val text = measurable.measure(constraints.copy(minWidth = 0, maxWidth = width))
    layout(constraints.maxWidth, text.height) { text.place(0, 0) }
}

/** `border-bottom`: inside the row, over its pressed background. */
private fun Modifier.lineBelow(width: Dp, color: Color): Modifier = if (width == 0.dp) this else drawBehind {
    val h = width.roundToPx().toFloat()
    drawRect(color, Offset(0f, size.height - h), Size(size.width, h))
}
