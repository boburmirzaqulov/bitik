package uz.bitik.design

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/** The corner radii of the CSS by what they are used on. The CSS has no radius scale, so none is invented here. */
@Immutable
object BitikShapes {
    // ---------- controls ----------
    /** `.btn` */
    val button = RoundedCornerShape(12.dp)
    /** `.btn.small`, `.pill` */
    val buttonSmall = RoundedCornerShape(10.dp)
    /** `.icon-btn`, `.vd-clr` */
    val iconButton = RoundedCornerShape(10.dp)
    /** `.hbtn`, the buttons over a photo */
    val roundButton = RoundedCornerShape(22.dp)
    /** `#editBtn` on a narrow phone */
    val editIconButton = RoundedCornerShape(21.dp)
    /** `.sh-all` */
    val textButton = RoundedCornerShape(12.dp)
    /** `.crumbs button` */
    val crumb = RoundedCornerShape(7.dp)
    /** `.h-fab>button` */
    val fab = RoundedCornerShape(26.dp)
    /** `.h-field` and the clear button in it */
    val searchField = RoundedCornerShape(12.dp)
    /** `.findbar input`, `.vd-field input`, `.pw input` */
    val input = RoundedCornerShape(10.dp)
    /** `.cellbar input`, `.cellbar .ok` */
    val cellInput = RoundedCornerShape(8.dp)
    /** `.s-seg` */
    val segmentTrack = RoundedCornerShape(14.dp)
    /** `.s-seg button` */
    val segment = RoundedCornerShape(10.dp)
    /** `.seg`: the small segmented control of the viewer's footer */
    val segmented = RoundedCornerShape(9.dp)
    /** `.tabs button`: a sheet of a workbook */
    val sheetTab = RoundedCornerShape(8.dp)
    /** `.s-tog` */
    val toggle = RoundedCornerShape(16.dp)
    /** `.s-tog::after` */
    val toggleThumb = RoundedCornerShape(14.dp)
    /** `.vs-sw` */
    val menuSwitch = RoundedCornerShape(14.dp)
    /** `.vs-sw::after` */
    val menuSwitchThumb = RoundedCornerShape(12.dp)

    // ---------- files ----------
    /** `.tag` */
    val tag = RoundedCornerShape(7.dp)
    /** `.info-card .tag` */
    val tagLarge = RoundedCornerShape(10.dp)
    /** `.ft` */
    val fileTile = RoundedCornerShape(9.dp)
    /** `.cov`: the focus ring of a cover */
    val cover = RoundedCornerShape(8.dp)
    /** `.cov-pg` */
    val coverPage = RoundedCornerShape(6.dp)
    /** `.cov-gen b` */
    val coverTag = RoundedCornerShape(8.dp)
    /** `.cov-chip` */
    val coverChip = RoundedCornerShape(5.dp)
    /** `.h-tiles i` */
    val firstRunTile = RoundedCornerShape(12.dp)
    /** `.h-tiles b` */
    val firstRunTag = RoundedCornerShape(6.dp)

    // ---------- surfaces ----------
    /** `.rlist` */
    val list = RoundedCornerShape(14.dp)
    /** `.s-card`, `.audio-card`, `.info-card` */
    val card = RoundedCornerShape(16.dp)
    /** `.pw` */
    val passwordCard = RoundedCornerShape(14.dp)
    /** `.arc-list li` */
    val archiveRow = RoundedCornerShape(12.dp)
    /** `.dlg` */
    val dialog = RoundedCornerShape(16.dp)
    /** `.dlg.act-sheet` */
    val actionSheet = RoundedCornerShape(20.dp)
    /** `.act-sheet .acts button` */
    val actionRow = RoundedCornerShape(12.dp)
    /** `.vsheet` */
    val menuSheet = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
    /** `.vs-handle::before` */
    val menuHandle = RoundedCornerShape(2.dp)
    /** `.bk-langmenu` */
    val languageMenu = RoundedCornerShape(12.dp)
    /** `.bk-langmenu button` */
    val languageMenuRow = RoundedCornerShape(8.dp)
    /** `.bk-flag` */
    val flag = RoundedCornerShape(2.dp)
    /** `.note` */
    val note = RoundedCornerShape(10.dp)
    /** `.diag-text` */
    val diagnostics = RoundedCornerShape(10.dp)
    /** `.toast` */
    val toast = RoundedCornerShape(10.dp)
    /** `.pgpill` */
    val pageCounter = RoundedCornerShape(22.dp)
    /** `.zhud` */
    val zoomHud = RoundedCornerShape(12.dp)
    /** `.pdfhl i` */
    val pdfMatch = RoundedCornerShape(2.dp)
    /** `.rdpill` and its buttons (`999px`), `.spin`, `.audio-card .disc` (`50%`) */
    val round = CircleShape
}
