package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShapes
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg

private val RowContent = Arrangement.spacedBy(BitikSpace.gap14)

/**
 * One action of [ActionSheet], `.act-sheet .acts button`: an icon and what it does. [danger] is for what takes something
 * away ("Röyxatdan öçiriş"): icon and text in red. A long text goes on in a second line, as on the web.
 *
 * The icon is silent for a screen reader. For "Tanlanganlardan olib taşlaş" it is `BitikIcons.StarFilled`: the CSS fills that star.
 */
@Composable
fun SheetRow(icon: BitikSvg, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val ink = if (danger) BitikTheme.colors.danger else BitikTheme.colors.ink
    Row(
        modifier.fillMaxWidth().clickable(null, SheetRowPress, role = Role.Button, onClick = onClick)
            .heightIn(min = BitikDimens.dialog.actionRowMinHeight).padding(horizontal = BitikDimens.dialog.actionRowPaddingH),
        RowContent, Alignment.CenterVertically,
    ) {
        BitikIcon(icon, tint = ink)
        BitikText(text, BitikTheme.type.large, color = ink)
    }
}

private val SheetRowPress = BitikPress.fill(BitikShapes.actionRow)

/**
 * What a long press on a file opens: its actions at the bottom of the screen, `.dlg-back.sheet-back`. [title] is the file's
 * name, [rows] are [SheetRow]s, the last one "Bekor qiliş". A tap beside it and Back call [onDismissRequest]; a row does
 * not close the sheet by itself.
 *
 * It appears and disappears at once and has no handle to drag: that is the viewer's menu (`.vsheet`), another sheet.
 */
@Composable
fun ActionSheet(title: String, onDismissRequest: () -> Unit, rows: @Composable ColumnScope.() -> Unit) =
    DialogStage(onDismissRequest, Alignment.BottomCenter, BitikDimens.dialog.actionSheetScreenPadding) { ActionSheetPanel(title, rows = rows) }

/** The panel of [ActionSheet] without the window and the dimmed screen: `.dlg.act-sheet`. */
@Composable
fun ActionSheetPanel(title: String, modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.actionSheet
    val sizes = BitikDimens.dialog
    Column(
        modifier.semantics { paneTitle = title }.widthIn(max = sizes.actionSheetMaxWidth).fillMaxWidth()
            .bitikShadow(BitikTheme.shadows.dialog, shape).background(colors.chrome, shape)
            // on the web the rows cannot scroll, and in a very low window the first ones cannot be reached
            .clip(shape).verticalScroll(rememberScrollState())
            .padding(sizes.actionSheetPadding, sizes.actionSheetPaddingTop, sizes.actionSheetPadding, sizes.actionSheetPadding),
    ) {
        BitikText(
            title, BitikTheme.type.actionTitle,
            // the margin under the title and the gap of the panel: `margin:0 12px 6px` and `gap:4px`
            Modifier.padding(horizontal = sizes.actionTitleMarginH).padding(bottom = sizes.actionTitleMarginBottom + BitikSpace.gap4).semantics { heading() },
            color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Column(verticalArrangement = SheetRows, content = rows)
    }
}

/** 8 dp, not the 2 of `.act-sheet .acts{gap:2px}`: the later rule `.dlg .acts{gap:8px}` wins, and the capture has 8. */
private val SheetRows = Arrangement.spacedBy(BitikSpace.gap8)
