package uz.bitik.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme

// tests/design.test.js reads these lists from this file and lays the same lines out with the web app's own CSS rules
val WIDTH_STRINGS = listOf(
    "Sönggi öqilgan fayllar, yoruğ rejim",
    "Сўнгги ўқилган файллар, ёруғ режим",
    "Недавно открытые файлы, 1 248 КБ",
    "Jańa hújjet jazıw, Ózgertiw 2026",
)
val WIDTH_STYLES = listOf("body", "bodyStrong", "coverName", "homeTitle", "fineNumeric")

/** How wide Compose sets each line, as a black bar from the left edge: 8 dp high, one every 16 dp. */
@PreviewTest
@Preview(device = "spec:width=640dp,height=400dp,dpi=420", heightDp = 328)
@Composable
fun TextWidths() = BitikTheme(dark = false) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val styles = with(BitikTheme.type) { mapOf("body" to body, "bodyStrong" to bodyStrong, "coverName" to coverName, "homeTitle" to homeTitle, "fineNumeric" to fineNumeric) }
    Canvas(Modifier.fillMaxWidth().height(328.dp)) {
        drawRect(Color.White)
        var y = 4.dp.toPx()
        for (style in WIDTH_STYLES) for (s in WIDTH_STRINGS) {
            val line = measurer.measure(s, styles.getValue(style), softWrap = false, maxLines = 1)
            drawRect(Color.Black, Offset(0f, y), Size(line.getLineRight(0) - line.getLineLeft(0), 8.dp.toPx()))
            y += 16.dp.toPx()
        }
    }
}

val HEIGHT_STYLES = listOf("body", "dialogText", "coverTag", "coverName", "homeTitle", "firstRunHint")

/** How tall one line and three lines are in each style: the length of a bar, as in [TextWidths]. */
@PreviewTest
@Preview(device = "spec:width=640dp,height=400dp,dpi=420", heightDp = 200)
@Composable
fun TextHeights() = BitikTheme(dark = false) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val styles = with(BitikTheme.type) { mapOf("body" to body, "dialogText" to dialogText, "coverTag" to coverTag, "coverName" to coverName, "homeTitle" to homeTitle, "firstRunHint" to firstRunHint) }
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        drawRect(Color.White)
        var y = 4.dp.toPx()
        for (style in HEIGHT_STYLES) for (s in listOf("Ağ", "Ağ\nЎқ\nÓş")) {
            drawRect(Color.Black, Offset(0f, y), Size(measurer.measure(s, styles.getValue(style)).size.height.toFloat(), 8.dp.toPx()))
            y += 16.dp.toPx()
        }
    }
}
