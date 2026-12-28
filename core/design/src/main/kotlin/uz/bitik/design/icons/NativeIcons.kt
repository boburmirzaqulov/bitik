package uz.bitik.design.icons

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
}
