// Made from the web app's SVG (web/index.html, tests/parity/reference/index.html, web/i18n-core.js).
// Do not edit: IconDriftTest compares this file with them and says how to renew it. Names are in WebIconNames.kt of the tests.
package uz.bitik.design.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap.Companion.Round
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** Every icon of the interface. Draw one with [BitikIcon]; the comments say where the web shows it and how large. */
object BitikIcons {
    /** `IC.down`: save to the phone: button 22 dp; menu 21 dp, `accent`. */
    val Down = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(21f, 15f); lineTo(21f, 19f); arc(19f, 19f, 2f, 2f, 0f, 90f); lineTo(5f, 21f); arc(5f, 19f, 2f, 2f, 90f, 90f); lineTo(3f, 15f); moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f); moveTo(12f, 15f); lineTo(12f, 3f) },
    )

    /** `IC.folder`: a folder of an archive, 20 dp, `accent` on `accentSoft`. */
    val Folder = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(3f, 7f); arc(5f, 7f, 2f, 2f, 180f, 90f); lineTo(9f, 5f); lineTo(11f, 7f); lineTo(19f, 7f); arc(19f, 9f, 2f, 2f, -90f, 90f); lineTo(21f, 17f); arc(19f, 17f, 2f, 2f, 0f, 90f); lineTo(5f, 19f); arc(5f, 17f, 2f, 2f, 90f, 90f); close() },
    )

    /** `IC.chev`: the end of a folder's row in an archive, 22 dp, `muted`. */
    val Chev = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) },
    )

    /** `IC.share`: share, on the card of a file that cannot be shown: button 22 dp. The menu has [MenuShare]. */
    val Share = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(18f, 5f, 3f, 3f) },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(6f, 12f, 3f, 3f) },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(18f, 19f, 3f, 3f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(8.6f, 13.5f); lineTo(15.4f, 17.5f); moveTo(15.4f, 6.5f); lineTo(8.6f, 10.5f) },
    )

    /** `IC.ext`: open in another app, on the card of a file that cannot be shown: button 22 dp. The menu has [MenuExt]. */
    val Ext = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(14f, 3f); lineTo(21f, 3f); lineTo(21f, 10f); moveTo(21f, 3f); lineTo(12f, 12f); moveTo(19f, 14f); lineTo(19f, 19f); arc(17f, 19f, 2f, 2f, 0f, 90f); lineTo(5f, 21f); arc(5f, 19f, 2f, 2f, 90f, 90f); lineTo(3f, 7f); arc(5f, 7f, 2f, 2f, 180f, 90f); lineTo(10f, 5f) },
    )

    /** `IC.edit`: edit: menu 21 dp, `accent`. The viewer's bar has [BarEdit]. */
    val Edit = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 20f); lineTo(21f, 20f) },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(16.5f, 3.5f); arc(18f, 5f, 2.1213202f, 2.1213202f, -135f, 180f); lineTo(7f, 19f); lineTo(3f, 20f); lineTo(4f, 16f); close() },
    )

    /** `IC.x`: actions sheet, 22 dp; clears the name of a favourite, 18 dp, `muted`. */
    val X = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(18f, 6f); lineTo(6f, 18f); moveTo(6f, 6f); lineTo(18f, 18f) },
    )

    /** `IC.copy`: copy: small button 22 dp. */
    val Copy = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { box(9f, 9f, 12f, 12f, 2f, 2f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(5f, 15f); lineTo(4f, 15f); arc(4f, 13f, 2f, 2f, 90f, 90f); lineTo(2f, 4f); arc(4f, 4f, 2f, 2f, 180f, 90f); lineTo(13f, 2f); arc(13f, 4f, 2f, 2f, -90f, 90f); lineTo(15f, 5f) },
    )

    /** `IC.search`: find in the document: menu 21 dp, `accent`. The home page has [HomeSearch]. */
    val Search = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(11f, 11f, 7f, 7f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(20f, 20f); lineTo(16.5f, 16.5f) },
    )

    /** `IC.music`: a sound, 52 dp, `accent` on `accentSoft`. */
    val Music = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(9f, 18f); lineTo(9f, 5f); lineTo(21f, 3f); lineTo(21f, 16f) },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(6f, 18f, 3f, 3f) },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(18f, 16f, 3f, 3f) },
    )

    /** `MI.page`: go to a page: menu 21 dp, `accent`. */
    val Page = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 20f); lineTo(5f, 20f); close() },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(9f, 9f); lineTo(15f, 9f); moveTo(9f, 13f); lineTo(15f, 13f) },
    )

    /** `MI.rotl`: turn left: menu 21 dp, `accent`. */
    val Rotl = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(4f, 12f); arc(11.999873f, 12.0451f, 8f, 8f, -179.677f, -309.00403f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(4f, 4f); lineTo(4f, 9f); lineTo(9f, 9f) },
    )

    /** `MI.land`: turn the screen: menu 21 dp, `accent`. */
    val Land = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { box(2f, 7f, 14f, 10f, 2f, 2f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(18.5f, 3.5f); arc(15.000059f, 8.37344f, 6f, 6f, -54.315357f, 54.568993f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(21.2f, 5.2f); lineTo(20.9f, 8.6f); lineTo(17.7f, 7.6f) },
    )

    /** `MI.moon`: night reading: menu 21 dp, `accent`. */
    val Moon = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(20f, 14.5f); arc(16.856537f, 7.1434627f, 8f, 8f, 66.86289f, 136.27422f); arc(12.643462f, 11.356538f, 8f, 8f, -113.13711f, -223.72578f); close() },
    )

    /** `MI.star`, `STAR`: add to favourites: menu 21 dp, `accent`; actions sheet, 22 dp. */
    val Star = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(12f, 3.2f); lineTo(14.7f, 8.8f); lineTo(20.8f, 9.6f); lineTo(16.3f, 13.8f); lineTo(17.4f, 19.9f); lineTo(12f, 17f); lineTo(6.6f, 19.9f); lineTo(7.7f, 13.8f); lineTo(3.2f, 9.6f); lineTo(9.3f, 8.8f); close() },
    )

    /** `MI.star` with `.vs-row .vs-ic.fill svg path`, `STAR` with `.act-sheet .acts button[data-a="unfav"] svg path`: remove from favourites: menu 21 dp, `accent`; actions sheet, 22 dp. */
    val StarFilled = BitikSvg(
        24f, 24f,
        SvgShape(fill = Ink, stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(12f, 3.2f); lineTo(14.7f, 8.8f); lineTo(20.8f, 9.6f); lineTo(16.3f, 13.8f); lineTo(17.4f, 19.9f); lineTo(12f, 17f); lineTo(6.6f, 19.9f); lineTo(7.7f, 13.8f); lineTo(3.2f, 9.6f); lineTo(9.3f, 8.8f); close() },
    )

    /** `MI.share`: share: menu 21 dp, `accent`. */
    val MenuShare = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 15f); lineTo(12f, 4f); moveTo(8f, 8f); lineTo(12f, 4f); lineTo(16f, 8f); moveTo(5f, 13f); lineTo(5f, 18f); arc(7f, 18f, 2f, 2f, 180f, -90f); lineTo(17f, 20f); arc(17f, 18f, 2f, 2f, 90f, -90f); lineTo(19f, 13f) },
    )

    /** `MI.ext`: open in another app: menu 21 dp, `accent`. */
    val MenuExt = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); moveTo(20f, 4f); lineTo(11f, 13f); moveTo(18f, 14f); lineTo(18f, 18f); arc(16f, 18f, 2f, 2f, 0f, 90f); lineTo(6f, 20f); arc(6f, 18f, 2f, 2f, 90f, 90f); lineTo(4f, 8f); arc(6f, 8f, 2f, 2f, 180f, 90f); lineTo(10f, 6f) },
    )

    /** `MI.info`: about the file: menu 21 dp, `accent`. */
    val Info = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(12f, 12f, 9f, 9f) },
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 11f); lineTo(12f, 17f); moveTo(12f, 7.5f); lineTo(12f, 8f) },
    )

    /** `MI.tag`: rename a favourite: menu 21 dp, `accent`; actions sheet, 22 dp. */
    val Tag = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(3f, 11.5f); lineTo(3f, 4f); lineTo(10.5f, 4f); lineTo(21f, 14.5f); lineTo(13.5f, 22f); close() },
        SvgShape(stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { oval(7.6f, 8.6f, 1.3f, 1.3f) },
    )

    /** `STAR_S` with `.rr svg path`: marks a favourite in the list of recent files, 14 dp, `accent`. */
    val RowStar = BitikSvg(
        24f, 24f,
        SvgShape(fill = Ink) { moveTo(12f, 3f); lineTo(14.8f, 8.7f); lineTo(21f, 9.6f); lineTo(16.5f, 14f); lineTo(17.6f, 20.2f); lineTo(12f, 17.3f); lineTo(6.4f, 20.2f); lineTo(7.5f, 14f); lineTo(3f, 9.6f); lineTo(9.2f, 8.7f); close() },
    )

    /** `WARN`: a favourite that cannot be opened, 13 dp, `danger`. */
    val Warn = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2.2f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 9f); lineTo(12f, 13f); moveTo(12f, 17f); lineTo(12.01f, 17f); moveTo(10.3f, 3.9f); lineTo(1.8f, 18f); arc(3.5319037f, 19.000254f, 2f, 2f, -149.99158f, -119.0944f); lineTo(20.5f, 21f); arc(20.468096f, 19.000254f, 2f, 2f, 89.08598f, -119.0944f); lineTo(13.7f, 3.9f); arc(12f, 4.9535656f, 2f, 2f, -31.78833f, -116.42334f); close() },
    )

    /** `TRASH`: actions sheet, 22 dp, `danger`. */
    val Trash = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.9f, cap = Round, join = StrokeJoin.Round) { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(10f, 11f); lineTo(10f, 17f); moveTo(14f, 11f); lineTo(14f, 17f); moveTo(6f, 7f); lineTo(7f, 20f); arc(8f, 20f, 1f, 1f, 180f, -90f); lineTo(16f, 21f); arc(16f, 20f, 1f, 1f, 90f, -90f); lineTo(18f, 7f); moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f) },
    )

    /** `#playDisc`: play a sound, 52 dp, `accent` on `accentSoft`. */
    val Play = BitikSvg(
        24f, 24f,
        SvgShape(fill = Ink, stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { moveTo(8f, 5f); lineTo(8f, 19f); lineTo(19f, 12f); close() },
    )

    /** `.h-logo`: home page, 40 dp; its own colours, the tint changes nothing. */
    val Logo = BitikSvg(
        24f, 24f,
        SvgShape(fill = Color(0xFF12355B)) { box(0f, 0f, 24f, 24f, 5.5f, 5.5f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { box(6.31f, 3.6f, 2.39f, 14.36f, 0.7f, 0.7f) },
        SvgShape(stroke = Color(0xFFFFFFFF), width = 2.38f) { oval(12.6f, 13.19f, 3.9f, 3.9f) },
        SvgShape(fill = Color(0xFFE0B341)) { box(6.31f, 19.3f, 10.4f, 1.4f, 0.7f, 0.7f) },
    )

    /** `#setBtn`: home page: Settings, 22 dp. */
    val HomeSettings = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(4f, 7f); lineTo(14f, 7f); moveTo(18f, 7f); lineTo(20f, 7f); moveTo(4f, 17f); lineTo(6f, 17f); moveTo(10f, 17f); lineTo(20f, 17f) },
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { oval(16f, 7f, 2f, 2f) },
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { oval(8f, 17f, 2f, 2f) },
    )

    /** `.h-qi`: home page: the search field, 18 dp, `fieldInk`. */
    val HomeSearch = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { oval(11f, 11f, 7f, 7f) },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(20f, 20f); lineTo(16.5f, 16.5f) },
    )

    /** `#hqClear`: home page: clears the search field, 22 dp. */
    val HomeClear = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(18f, 6f); lineTo(6f, 18f); moveTo(6f, 6f); lineTo(18f, 18f) },
    )

    /** `#newBtn`: home page: a new document, 22 dp. */
    val HomeNew = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { moveTo(14f, 3f); lineTo(7f, 3f); arc(7f, 5f, 2f, 2f, -90f, -90f); lineTo(5f, 19f); arc(7f, 19f, 2f, 2f, 180f, -90f); lineTo(17f, 21f); arc(17f, 19f, 2f, 2f, 90f, -90f); lineTo(19f, 8f); close() },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(14f, 3f); lineTo(14f, 8f); lineTo(19f, 8f); moveTo(12f, 12f); lineTo(12f, 18f); moveTo(9f, 15f); lineTo(15f, 15f) },
    )

    /** `#openBtn`: home page: open a file, 20 dp, `onFabOpen`. */
    val HomeOpen = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { moveTo(3f, 7f); arc(5f, 7f, 2f, 2f, 180f, 90f); lineTo(9f, 5f); lineTo(11f, 7f); lineTo(19f, 7f); arc(19f, 9f, 2f, 2f, -90f, 90f); lineTo(21f, 17f); arc(19f, 17f, 2f, 2f, 0f, 90f); lineTo(5f, 19f); arc(5f, 17f, 2f, 2f, 90f, 90f); close() },
    )

    /** `#setBack`, `#backBtn`: back, 22 dp. */
    val Back = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2.2f, cap = Round, join = StrokeJoin.Round) { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) },
    )

    /** `#langRow`: Settings: language, 20 dp, `accent`. */
    val SettingsLanguage = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { oval(12f, 12f, 9f, 9f) },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(3f, 12f); lineTo(21f, 12f); moveTo(12f, 3f); cubicTo(15f, 6.5f, 15f, 17.5f, 12f, 21f); moveTo(12f, 3f); cubicTo(9f, 6.5f, 9f, 17.5f, 12f, 21f) },
    )

    /** `#privRow`: Settings: privacy policy, 20 dp, `accent`. */
    val SettingsPrivacy = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { oval(12f, 12f, 9f, 9f) },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 11f); lineTo(12f, 17f); moveTo(12f, 7.5f); lineTo(12f, 8f) },
    )

    /** `#licRow`: Settings: licences, 20 dp, `accent`. */
    val SettingsLicenses = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 20f); lineTo(5f, 20f); close() },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(9f, 9f); lineTo(15f, 9f); moveTo(9f, 13f); lineTo(15f, 13f) },
    )

    /** `#diagBtn`: Settings: diagnostics, 20 dp, `accent`. */
    val SettingsDiagnostics = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(3f, 12f); lineTo(7f, 12f); lineTo(10f, 4f); lineTo(14f, 20f); lineTo(17f, 12f); lineTo(21f, 12f) },
    )

    /** `#langVal`, `#privRow (2)`, `#licRow (2)`, `#diagBtn (2)`: the end of a row in Settings, 18 dp, `muted`. */
    val SettingsChev = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) },
    )

    /** `.ic-edit`: the viewer's bar: edit, 22 dp; 17 dp from 420 dp of width on. */
    val BarEdit = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(12f, 20f); lineTo(21f, 20f) },
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { moveTo(16.5f, 3.5f); arc(18f, 5f, 2.1213202f, 2.1213202f, -135f, 180f); lineTo(7f, 19f); lineTo(3f, 20f); lineTo(4f, 16f); close() },
    )

    /** `.ic-save`: the viewer's bar: save, 22 dp; 17 dp from 420 dp of width on. */
    val BarSave = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, join = StrokeJoin.Round) { moveTo(19f, 21f); lineTo(5f, 21f); arc(5f, 19f, 2f, 2f, 90f, 90f); lineTo(3f, 5f); arc(5f, 5f, 2f, 2f, 180f, 90f); lineTo(16f, 3f); lineTo(21f, 8f); lineTo(21f, 19f); arc(19f, 19f, 2f, 2f, 0f, 90f); close() },
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) { moveTo(17f, 21f); lineTo(17f, 13f); lineTo(7f, 13f); lineTo(7f, 21f); moveTo(7f, 3f); lineTo(7f, 8f); lineTo(15f, 8f) },
    )

    /** `#moreBtn`: the viewer's bar: the menu, 22 dp. */
    val BarMore = BitikSvg(
        24f, 24f,
        SvgShape(fill = Ink) { oval(12f, 5f, 1.8f, 1.8f) },
        SvgShape(fill = Ink) { oval(12f, 12f, 1.8f, 1.8f) },
        SvgShape(fill = Ink) { oval(12f, 19f, 1.8f, 1.8f) },
    )

    /** `#findPrev`: the find bar, 22 dp. */
    val FindPrev = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2.2f, cap = Round, join = StrokeJoin.Round) { moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f) },
    )

    /** `#findNext`: the find bar, 22 dp. */
    val FindNext = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2.2f, cap = Round, join = StrokeJoin.Round) { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) },
    )

    /** `#findClose`: the find bar, 22 dp. */
    val FindClose = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2.2f, cap = Round, join = StrokeJoin.Round) { moveTo(18f, 6f); lineTo(6f, 18f); moveTo(6f, 6f); lineTo(18f, 18f) },
    )
}

/** The flags of the languages. Draw one with [BitikFlag]. */
object BitikFlags {
    /** In the language row of Settings. */
    val row = DpSize(22.dp, 15.dp)
    /** In the language menu. */
    val menu = DpSize(26.dp, 18.dp)

    /** `ru`: Russian. */
    val Ru = BitikSvg(
        30f, 20f,
        SvgShape(fill = Color(0xFFFFFFFF)) { box(0f, 0f, 30f, 20f, 0f, 0f) },
        SvgShape(fill = Color(0xFF0039A6)) { box(0f, 6.67f, 30f, 6.67f, 0f, 0f) },
        SvgShape(fill = Color(0xFFD52B1E)) { box(0f, 13.33f, 30f, 6.67f, 0f, 0f) },
    )

    /** `gb`: English. */
    val Gb = BitikSvg(
        60f, 30f,
        SvgShape(fill = Color(0xFF012169)) { box(0f, 0f, 60f, 30f, 0f, 0f) },
        SvgShape(stroke = Color(0xFFFFFFFF), width = 6f) { moveTo(0f, 0f); lineTo(60f, 30f); moveTo(60f, 0f); lineTo(0f, 30f) },
        SvgShape(stroke = Color(0xFFC8102E), width = 2.4f) { moveTo(0f, 0f); lineTo(60f, 30f); moveTo(60f, 0f); lineTo(0f, 30f) },
        SvgShape(stroke = Color(0xFFFFFFFF), width = 10f) { moveTo(30f, 0f); lineTo(30f, 30f); moveTo(0f, 15f); lineTo(60f, 15f) },
        SvgShape(stroke = Color(0xFFC8102E), width = 6f) { moveTo(30f, 0f); lineTo(30f, 30f); moveTo(0f, 15f); lineTo(60f, 15f) },
    )

    /** `kk`: Karakalpak. */
    val Kk = BitikSvg(
        30f, 20f,
        SvgShape(fill = Color(0xFF0099B5)) { box(0f, 0f, 30f, 20f, 0f, 0f) },
        SvgShape(fill = Color(0xFFCE1126)) { box(0f, 6.4f, 30f, 7.2f, 0f, 0f) },
        SvgShape(fill = Color(0xFFFCD116)) { box(0f, 6.8f, 30f, 6.4f, 0f, 0f) },
        SvgShape(fill = Color(0xFF1EB53A)) { box(0f, 13.6f, 30f, 6.4f, 0f, 0f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(4.6f, 3.3f, 2.3f, 2.3f) },
        SvgShape(fill = Color(0xFF0099B5)) { oval(5.5f, 3.3f, 2f, 2f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(9f, 3.3f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(10.9f, 3.3f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(12.8f, 3.3f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(14.7f, 3.3f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(16.6f, 3.3f, 0.55f, 0.55f) },
    )

    /** `else`: Uzbek, Latin and Cyrillic. */
    val Uz = BitikSvg(
        30f, 20f,
        SvgShape(fill = Color(0xFF0099B5)) { box(0f, 0f, 30f, 20f, 0f, 0f) },
        SvgShape(fill = Color(0xFFCE1126)) { box(0f, 6.4f, 30f, 7.2f, 0f, 0f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { box(0f, 6.8f, 30f, 6.4f, 0f, 0f) },
        SvgShape(fill = Color(0xFF1EB53A)) { box(0f, 13.6f, 30f, 6.4f, 0f, 0f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(4.6f, 3.3f, 2.3f, 2.3f) },
        SvgShape(fill = Color(0xFF0099B5)) { oval(5.5f, 3.3f, 2f, 2f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(9.6f, 1.5f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(11.2f, 1.5f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(12.8f, 1.5f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(8f, 3.1f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(9.6f, 3.1f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(11.2f, 3.1f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(12.8f, 3.1f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(8f, 4.7f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(9.6f, 4.7f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(11.2f, 4.7f, 0.55f, 0.55f) },
        SvgShape(fill = Color(0xFFFFFFFF)) { oval(12.8f, 4.7f, 0.55f, 0.55f) },
    )
}
