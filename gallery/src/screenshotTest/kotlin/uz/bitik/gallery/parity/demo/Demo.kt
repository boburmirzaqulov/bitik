package uz.bitik.gallery.parity.demo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.gallery.parity.Parity360
import uz.bitik.gallery.parity.Parity412
import uz.bitik.gallery.parity.ParityLanguages
import uz.bitik.gallery.parity.ParityStage
import uz.bitik.gallery.parity.parityLang

// The tool's own test pieces, NOT components: fourteen pieces of the web app copied by hand from their spec sheets, with
// literal values. Where a value looks odd (19.8, 1.1971): Compose rounds every padding and icon to whole pixels and every
// line height up, the browser adds first and rounds once, so a row of several
// drifts by a pixel or two unless one gives way. `node tests/parity/run.js --demo` compares them, which shows that
// the chain works and how far the two renderers differ when nothing is wrong: the limits in tests/parity/thresholds.js stand on
// these numbers. They need the app's fonts in :core:design (run.js says so when they are missing). Nothing outside the
// comparison may use them.

@Composable
private fun c(light: Long, dark: Long) = Color(if (isSystemInDarkTheme()) dark else light)

private object P {
    val desk @Composable get() = c(0xFFE4E8E6, 0xFF111816)
    val chrome @Composable get() = c(0xFFF8F9F8, 0xFF19211F)
    val line @Composable get() = c(0xFFD2D9D6, 0xFF2F3B38)
    val ink @Composable get() = c(0xFF1A2422, 0xFFE3EAE8)
    val muted @Composable get() = c(0xFF5C6966, 0xFF93A19D)
    val accent @Composable get() = c(0xFF0F6E7A, 0xFF52B5BE)
    val onAccent @Composable get() = c(0xFFFFFFFF, 0xFF0A1A1C)
}

/** By name, so that this file also compiles where the fonts have not arrived; run.js refuses to judge then. */
@Composable
private fun golos(weight: Int): FontFamily {
    val c = LocalContext.current
    val name = when (weight) { 400 -> "golos_text_regular"; 500 -> "golos_text_medium"; else -> "golos_text_semibold" }
    val id = c.resources.getIdentifier(name, "font", c.packageName)
    return if (id == 0) FontFamily.Default else FontFamily(Font(id, FontWeight(weight)))
}

@Composable
private fun T(text: String, size: Double, weight: Int, color: Color, modifier: Modifier = Modifier, line: Double = 1.2, spacing: TextUnit = 0.sp, tabular: Boolean = false) = BasicText(
    text, modifier, maxLines = if (line == 1.2 && !text.contains(' ')) 1 else 9, overflow = TextOverflow.Ellipsis,
    style = TextStyle(
        color = color, fontSize = size.sp, fontWeight = FontWeight(weight), fontFamily = golos(weight), lineHeight = line.em, letterSpacing = spacing, textMotion = TextMotion.Animated,
        fontFeatureSettings = if (tabular) "tnum" else null,
        lineHeightStyle = if (line == 1.0) LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight) else LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    ),
)

@Composable
private fun Icon(path: String, size: Dp, color: Color, modifier: Modifier = Modifier, stroke: Float = 2f) {
    val nodes = PathParser().parsePathString(path).toNodes()
    val v = ImageVector.Builder("i", size, size, 24f, 24f).apply {
        if (stroke == 0f) addPath(nodes, fill = SolidColor(color)) else addPath(nodes, stroke = SolidColor(color), strokeLineWidth = stroke, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
    Image(v, null, modifier.size(size))
}
/** An SVG circle as a path. */
private fun circle(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** A CSS box-shadow: sigma = blur / 2, while Android makes sigma = 0.57735 radius + 0.5. */
private fun Modifier.shadow(shape: RoundedCornerShape, y: Dp, blur: Dp, color: Color) = dropShadow(shape) {
    radius = (blur.toPx() / 2 - .5f) / .57735f; offset = Offset(0f, y.toPx()); this.color = color
}
/** A CSS "1px" line: whole pixels, rounded down. */
private fun Modifier.hairline(color: Color, top: Boolean) = drawWithContent {
    drawContent()
    val h = kotlin.math.floor(1.dp.toPx())
    drawRect(color, Offset(0f, if (top) 0f else size.height - h), Size(size.width, h))
}
private val PX2 = (2 / 2.625f).dp          // the used width of that line, for borders and for the room it takes

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun BtnPrimary() = ParityStage(P.chrome) {
    Box(Modifier.background(P.accent, RoundedCornerShape(12.dp)).defaultMinSize(88.dp, 44.dp).padding(16.76.dp), Alignment.Center) {
        T(mapOf("uz" to "Saqlaş", "uzc" to "Сақлаш", "kaa" to "Saqlaw", "ru" to "Сохранить", "en" to "Save").getValue(parityLang()), 16.5, 600, P.onAccent)
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun BtnSecondary() = ParityStage(P.chrome) {
    // the row of a flex dialog makes both buttons as tall as the taller one
    Box(Modifier.height(53.33.dp).background(P.chrome, RoundedCornerShape(12.dp)).border(PX2, P.line, RoundedCornerShape(12.dp)).padding(horizontal = 16.76.dp), Alignment.Center) { T("Bekor qiliş", 15.0, 500, P.ink) }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SectionTitle() = ParityStage(P.desk, gutter = 16.dp) { T("Bugun", 13.0, 600, P.muted, Modifier.fillMaxWidth().padding(4.dp, 14.dp, 4.dp, 6.dp), line = 1.3) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun NameHint() = ParityStage(P.chrome, gutter = 34.dp) {
    T(
        mapOf(
            "uz" to "Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.", "uzc" to "Бу ном фақат Битикда кўринади, файлнинг ўзи ўзгармайди.", "kaa" to "Bul at tek Bitikte kórinedi, fayldıń ózi ózgermeydi.", "ru" to "Это имя видно только в Bitik. Сам файл не переименовывается.",
            "en" to "This name is shown only in Bitik. The file itself is not renamed.",
        ).getValue(parityLang()), 13.0, 400, P.muted, Modifier.widthIn(max = if (LocalConfiguration.current.screenWidthDp > 400) 324.dp else 292.dp).fillMaxWidth(), line = 1.45,
    )
}

@PreviewTest @Parity360 @Parity412
@Composable
fun RecentRow() = ParityStage(P.chrome, gutter = 16.dp) {
    Row(Modifier.fillMaxWidth().hairline(P.desk, top = true).padding(top = PX2).heightIn(min = 56.dp).padding(12.dp, 10.dp, 13.7.dp, 10.dp), Arrangement.spacedBy(11.4.dp), Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(c(0xFFDFE7F5, 0xFF22314A), RoundedCornerShape(9.dp)), Alignment.Center) { T("DOCX", 10.0, 600, c(0xFF2F5DA8, 0xFF9DBBF0), line = 1.0, spacing = .03.em) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) { T("Shartnoma.docx", 15.0, 600, P.ink); T("Word · 81 KB", 13.0, 400, P.muted, tabular = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon("M12 3l2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.3 6.4 20.2l1.1-6.2L3 9.6l6.2-.9z", 14.dp, P.accent, stroke = 0f)
            T("12:48", 13.0, 400, P.muted, tabular = true)
        }
    }
}

@Composable
private fun SwitchRow(on: Boolean) = ParityStage(P.chrome, gutter = 16.dp) {
    Row(Modifier.fillMaxWidth().height(64.dp).hairline(P.desk, top = false).padding(14.dp, 8.dp, 14.dp, 8.76.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { T("Ekran öçmasin", 15.0, 400, P.ink); T("Hujjat oçiq turganda", 13.0, 400, P.muted, line = 1.3) }
        Box(Modifier.size(52.dp, 32.dp).background(if (on) P.accent else c(0xFF7F8B88, 0xFF75827F), RoundedCornerShape(16.dp))) {
            Box(Modifier.offset(if (on) 22.dp else 2.dp, 2.dp).size(28.dp).shadow(RoundedCornerShape(14.dp), 1.dp, 2.dp, Color(0x40000000)).background(Color.White, RoundedCornerShape(14.dp)))
        }
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SwitchRowOff() = SwitchRow(false)

@PreviewTest @Parity360 @Parity412
@Composable
fun SwitchRowOn() = SwitchRow(true)

@PreviewTest @Parity360 @Parity412
@Composable
fun Toast() = ParityStage(P.desk, room = PaddingValues(30.1.dp, 24.dp, 30.1.dp, 36.19.dp)) {
    Box(Modifier.widthIn(max = if (LocalConfiguration.current.screenWidthDp > 400) 206.dp else 180.dp).fillMaxWidth().shadow(RoundedCornerShape(10.dp), 6.dp, 20.dp, Color(0x40000000)).background(P.ink, RoundedCornerShape(10.dp)).padding(16.dp, 10.dp)) {
        T("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.", 14.0, 400, P.chrome, line = 1.1971)
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun FabOpen() = ParityStage(P.desk, room = PaddingValues(20.95.dp, 17.14.dp, 20.95.dp, 25.14.dp)) {
    Row(
        Modifier.height(52.dp).shadow(RoundedCornerShape(26.dp), 4.dp, 14.dp, Color(0x520F6E7A)).background(c(0xFF0F6E7A, 0xFF17808C), RoundedCornerShape(26.dp)).padding(19.8.dp, 0.dp, 21.8.dp, 0.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) { Icon("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", 20.dp, Color.White); T("Fayl oçiş", 16.0, 600, Color.White) }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun FabNew() = ParityStage(P.desk, room = PaddingValues(14.86.dp, 12.95.dp, 14.86.dp, 17.14.dp)) {
    Box(Modifier.size(52.dp).shadow(RoundedCornerShape(26.dp), 2.dp, 10.dp, Color(0x29000000)).background(P.chrome, RoundedCornerShape(26.dp)).border(PX2, P.line, RoundedCornerShape(26.dp)), Alignment.Center) {
        Icon("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5M12 12v6M9 15h6", 22.dp, P.ink)
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun IconBtn() = ParityStage(P.desk) {
    Box(Modifier.size(44.dp), Alignment.Center) { Icon("M4 7h10M18 7h2M4 17h2M10 17h10" + circle(16.0, 7.0, 2.0) + circle(8.0, 17.0, 2.0), 22.dp, P.ink) }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SearchField() = ParityStage(P.desk, gutter = 16.dp) {
    val ink = c(0xFF52605C, 0xFF93A19D)
    Row(Modifier.fillMaxWidth().height(44.dp).background(c(0xFFD9DFDC, 0xFF232D2A), RoundedCornerShape(12.dp)).padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(circle(11.0, 11.0, 7.0) + "M20 20l-3.5-3.5", 18.dp, ink); T("Fayl nomi böyiça qidiriş", 16.0, 400, ink)
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun PagePill() = ParityStage(P.desk) {
    // the room is inside the transparent layer: a layer is as large as its element and would cut the shadow off
    Box(Modifier.alpha(.94f).padding(30.1.dp, 24.dp, 30.1.dp, 36.19.dp).height(44.dp).shadow(RoundedCornerShape(22.dp), 6.dp, 20.dp, Color(0x47000000)).background(P.ink, RoundedCornerShape(22.dp)).widthIn(min = 72.dp).padding(horizontal = 19.8.dp), Alignment.Center) { T("1 / 3", 15.0, 600, P.chrome, tabular = true) }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SheetRow() = ParityStage(P.chrome, gutter = 16.dp) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon("M3 11.5V4h7.5L21 14.5 13.5 22z" + circle(7.6, 8.6, 1.3), 22.dp, P.ink, stroke = 1.9f); T("Nomini özgartiriş", 16.0, 400, P.ink)
    }
}
