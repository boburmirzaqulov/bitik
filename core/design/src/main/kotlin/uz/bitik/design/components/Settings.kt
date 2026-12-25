package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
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
 * A row that opens something, `.s-row`: icon, [text], what is chosen now, and an arrow. [value] and the [flag] before it
 * are the language row's. The text wraps between words, the value stays in one line and keeps its width. As on the web, a word of the
 * text that is wider than what the value leaves is not broken: it runs on under the flag ("Qosımsha tili" on a 320 dp phone). With
 * larger text that would hide the word; there flag and value go under the text as soon as the text does not fit into one line beside
 * them ([ValueRow]), and the text has the whole line.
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
) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.settings
    val line = if (divider) BitikTheme.hairline else 0.dp
    val larger = LocalDensity.current.isTextLarger
    ValueRow(
        lead = {
            Box(Modifier.width(sizes.rowPaddingStart + BitikDimens.icon.settings + BitikSpace.gap12).padding(start = sizes.rowPaddingStart)) {
                BitikIcon(icon, tint = colors.accent, size = BitikDimens.icon.settings)
            }
        },
        words = { WrappingText(text, BitikTheme.type.body, if (larger) Modifier else Modifier.wholeWords()) },
        value = {
            if (value != null) {
                // in the row itself, not in a row of their own as on the web: each centring rounds, and two of them moved the flag by 2 px
                if (flag != null) Box(Modifier.width(BitikFlags.row.width + BitikSpace.gap8)) { BitikFlag(flag) }
                BitikText(value, BitikTheme.type.secondary, color = colors.muted, maxLines = if (larger) Int.MAX_VALUE else 1, softWrap = larger)
            }
        },
        trail = {
            Box(Modifier.width(BitikSpace.gap12 + BitikDimens.icon.chevron + sizes.rowPaddingEnd).padding(start = BitikSpace.gap12)) {
                BitikIcon(BitikIcons.SettingsChev, tint = colors.muted, size = BitikDimens.icon.chevron)
            }
        },
        gap = BitikSpace.gap12,
        end = sizes.rowPaddingEnd,
        modifier = modifier.fillMaxWidth().focusRing(RectangleShape, BitikDimens.focusRingOffsetRow).clickable(null, RowPress, role = Role.Button, onClick = onClick).lineBelow(line, colors.desk)
            .rowMinHeight(sizes.rowMinHeight).padding(top = sizes.rowPaddingV, bottom = sizes.rowPaddingV + line),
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
    Row(
        modifier.fillMaxWidth().then(if (stateText == null) Modifier else Modifier.semantics { stateDescription = stateText })
            .focusRing(RectangleShape, BitikDimens.focusRingOffsetRow).toggleable(checked, null, RowPress, role = Role.Switch, onValueChange = onCheckedChange).lineBelow(line, colors.desk)
            .rowMinHeight(sizes.switchRowMinHeight).padding(top = sizes.switchRowPaddingV, bottom = sizes.switchRowPaddingV + line),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = sizes.switchRowPaddingH, end = BitikSpace.gap12), SwitchTexts) {
            WrappingText(text, BitikTheme.type.body)
            if (hint != null) WrappingText(hint, BitikTheme.type.switchHint.wholePixelLines(), color = colors.muted)
        }
        SettingsSwitch(checked, Modifier.width(sizes.toggleWidth + sizes.switchRowPaddingH).padding(end = sizes.switchRowPaddingH))
    }
}

/** The switch itself, `.s-tog`: only a picture of [checked], silent and not clickable; the row around it is the control. */
@Composable
fun SettingsSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = BitikTheme.colors
    SwitchPicture(SwitchKind.Settings, checked, off = colors.toggleOff, on = colors.accent, thumb = colors.toggleThumb, modifier)
}

/** Never narrower than the longest word: what does not fit sticks out at the end and takes no room there. */
private fun Modifier.wholeWords() = layout { measurable, constraints ->
    val width = maxOf(constraints.maxWidth, measurable.minIntrinsicWidth(Constraints.Infinity))
    val text = measurable.measure(constraints.copy(minWidth = 0, maxWidth = width))
    layout(constraints.maxWidth, text.height) { text.place(0, 0) }
}
