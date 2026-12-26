package uz.bitik.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType

// tests/web/design.test.js reads these lists from this file and lays the same lines out with the web app's own CSS rules
val WIDTH_STRINGS = listOf(
    "Sönggi öqilgan fayllar, yoruğ rejim",
    "Сўнгги ўқилган файллар, ёруғ режим",
    "Недавно открытые файлы, 1 248 КБ",
    "Jańa hújjet jazıw, Ózgertiw 2026",
)
val WIDTH_STYLES = listOf("body", "bodyStrong", "coverName", "homeTitle", "fineNumeric")

/** Every size of a style without a line height, and those with one: higher, as high and lower than the font. */
val HEIGHT_STYLES = listOf(
    "pdfPageNumber", "viewerMeta", "archiveMeta", "fine", "small", "secondary", "facts", "body", "viewerTitle", "large", "buttonPrimary",
    "dialogTitle", "field", "settingsTitle", "dialogText", "firstRunHint", "note", "coverName", "homeTitle", "coverTag",
)

/** How wide Compose sets each line, as a black bar from the left edge: 8 dp high, one every 16 dp. */
@PreviewTest
@Preview(device = "spec:width=640dp,height=400dp,dpi=420", heightDp = 328)
@Composable
fun TextWidths() = Bars(328) { measurer, styles ->
    WIDTH_STYLES.flatMap { style -> WIDTH_STRINGS.map { measurer.measure(it, styles.getValue(style), softWrap = false, maxLines = 1).run { getLineRight(0) - getLineLeft(0) } } }
}

/** How tall one line and three lines are in each style: the length of a bar, as in [TextWidths]. */
@PreviewTest
@Preview(device = "spec:width=640dp,height=400dp,dpi=420", heightDp = 648)
@Composable
fun TextHeights() = Bars(648) { measurer, styles ->
    HEIGHT_STYLES.flatMap { style -> listOf("Ağ", "Ağ\nЎқ\nÓş").map { measurer.measure(it, styles.getValue(style)).size.height.toFloat() } }
}

@Composable
private fun Bars(height: Int, lengths: (TextMeasurer, Map<String, TextStyle>) -> List<Float>) = BitikTheme(dark = false) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        drawRect(Color.White)
        lengths(measurer, tokensOf<TextStyle>(BitikType).toMap()).forEachIndexed { i, length ->
            drawRect(Color.Black, Offset(0f, (4 + 16 * i).dp.toPx()), Size(length, 8.dp.toPx()))
        }
    }
}
