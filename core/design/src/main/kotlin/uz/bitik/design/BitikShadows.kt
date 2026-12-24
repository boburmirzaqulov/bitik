package uz.bitik.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One CSS `box-shadow: x y blur color` (the CSS uses no x and no spread). Draw it with [bitikShadow]. */
@Immutable
data class BitikShadow(val y: Dp, val blur: Dp, val color: Color)

/** The shadows of the CSS, the same in both themes. They are not Android elevations: the phone's light would look different. */
@Immutable
object BitikShadows {
    /** `.h-tiles i` */
    val firstRunTile = BitikShadow(4.dp, 12.dp, Color(0x1A1A2422))
    /** `.fab-new` */
    val fabNew = BitikShadow(2.dp, 10.dp, Color(0x29000000))
    /** `.fab-open` */
    val fabOpen = BitikShadow(4.dp, 14.dp, Color(0x520F6E7A))
    /** `.s-seg button[aria-pressed="true"]` */
    val segment = BitikShadow(1.dp, 2.dp, Color(0x14000000))
    /** `.s-tog::after` */
    val toggleThumb = BitikShadow(1.dp, 2.dp, Color(0x40000000))
    /** `.vs-sw::after` */
    val menuSwitchThumb = BitikShadow(1.dp, 2.dp, Color(0x4D000000))
    /** `.dlg` */
    val dialog = BitikShadow(16.dp, 40.dp, Color(0x4D000000))
    /** `.vsheet`: upwards */
    val menuSheet = BitikShadow((-8).dp, 30.dp, Color(0x4D000000))
    /** `.toast` */
    val toast = BitikShadow(6.dp, 20.dp, Color(0x40000000))
    /** `.pgpill` */
    val pageCounter = BitikShadow(6.dp, 20.dp, Color(0x47000000))
    /** `.rdpill` */
    val readerPill = BitikShadow(6.dp, 22.dp, Color(0x2E000000))
    /** `.pdfpage` (not in night reading) */
    val pdfPage = BitikShadow(1.dp, 3.dp, Color(0x2E000000))
    /** `.bk-langmenu` */
    val languageMenu = BitikShadow(12.dp, 36.dp, Color(0x38000000))
}

/** Draws [shadow] behind the element as a browser does. Put it before `clip` and `background`. */
fun Modifier.bitikShadow(shadow: BitikShadow, shape: Shape): Modifier = dropShadow(shape) {
    // A CSS blur of B px is a Gaussian with sigma = B / 2. Android's blur takes a radius and makes sigma = 0.57735 r + 0.5.
    radius = ((shadow.blur.toPx() / 2 - .5f) / .57735f).coerceAtLeast(0f)
    offset = Offset(0f, shadow.y.toPx())
    color = shadow.color
}
