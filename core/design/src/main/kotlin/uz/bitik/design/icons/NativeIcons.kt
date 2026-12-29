package uz.bitik.design.icons

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap.Companion.Round
import androidx.compose.ui.graphics.StrokeJoin

/** Icons that no web page has, drawn like the ones of [BitikIcons], which is written from the web's and holds nothing else. */
object NativeIcons {
    /** "Yozuv kattaligi" in Settings: a large A and a small one, on one line. */
    val SettingsTextSize = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 2f, cap = Round, join = StrokeJoin.Round) {
            moveTo(2f, 19f); lineTo(7.5f, 5f); lineTo(13f, 19f); moveTo(4f, 14f); lineTo(11f, 14f)
            moveTo(15.5f, 19f); lineTo(19f, 10f); lineTo(22.5f, 19f); moveTo(16.7f, 16f); lineTo(21.3f, 16f)
        },
    )

    /** The player: goes on when it is tapped again; beside `BitikIcons.Play`, as large and as heavy as that. */
    val Pause = BitikSvg(
        24f, 24f,
        SvgShape(fill = Ink, stroke = Ink, width = 1.9f, join = StrokeJoin.Round) { box(6.5f, 5f, 3.2f, 14f, .4f, .4f); box(14.3f, 5f, 3.2f, 14f, .4f, .4f) },
    )

    /** The player: ten seconds back, an arrow that turns to the left around the number. */
    val TenBack = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.8f, cap = Round, join = StrokeJoin.Round) { moveTo(11.5f, 4f); arc(12f, 13f, 9f, 9f, -90f, 300f); moveTo(14.2f, 1.2f); lineTo(11.4f, 4f); lineTo(14.2f, 6.8f) },
        SvgShape(stroke = Ink, width = 1.6f, cap = Round, join = StrokeJoin.Round) { ten() },
    )

    /** The player: ten seconds on. */
    val TenAhead = BitikSvg(
        24f, 24f,
        SvgShape(stroke = Ink, width = 1.8f, cap = Round, join = StrokeJoin.Round) { moveTo(12.5f, 4f); arc(12f, 13f, 9f, 9f, -90f, -300f); moveTo(9.8f, 1.2f); lineTo(12.6f, 4f); lineTo(9.8f, 6.8f) },
        SvgShape(stroke = Ink, width = 1.6f, cap = Round, join = StrokeJoin.Round) { ten() },
    )

    /** Drawn, not written: a letter would grow with the text, and an icon does not. */
    private fun Path.ten() { moveTo(8.2f, 11.2f); lineTo(9.8f, 10f); lineTo(9.8f, 16.4f); oval(14.4f, 13.2f, 1.9f, 3.2f) }
}
