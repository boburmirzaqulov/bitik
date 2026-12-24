package uz.bitik.gallery.largetext

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.fontscaling.FontScaleConverterTable
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.gallery.parity.parityLang
import uz.bitik.i18n.Lang

/** The text sizes that are looked at. */
internal class TextSize(val percent: Int, val scale: Float = percent / 100f, val note: String = "")

/**
 * As Android 7 to 13 enlarge, everything by the same number (`phoneDensity`): titles become larger than on a newer phone. Those phones
 * end at 130 %, some makers go on to 200. In this one place the number is 1.99, or the pieces at 200 % would be enlarged in this way too.
 */
private val PLAIN_200 = TextSize(200, 1.99f, " (plain)")

private val SIZES = listOf(TextSize(85), TextSize(100), TextSize(130), TextSize(200), PLAIN_200)

/** What the rules of [LayoutCheck] find and what is meant to be so. */
private val ALLOWED = listOf(
    // an "…" is what the web has there at 100 % too
    Allowed("RecentCard", "…"), Allowed("ViewerTopBar", "…"), Allowed("NameField", "…"), Allowed("NameDialog", "…"), Allowed("OpenFileButton", "…"),
    Allowed("ActionSheetPanel", "…") { _, what -> LONG_NAME in what },          // the file's name, not the rows
    // the placeholder: the web's `text-overflow` of the field; it cannot wrap, or the field would jump at the first letter
    Allowed("SearchField", "…") { piece, _ -> piece.percent > 100 },
    // a cover's name ends in an "…" of its own (ClampedText)
    Allowed("FavouriteCover", "cut") { _, what -> what.endsWith("more lines than it may have") },
    Allowed("FavouriteCover with a picture", "over each other") { _, what -> "«XHTML»" in what },          // the chip lies on the picture
    Allowed("FavouriteCover", "sticks out") { piece, _ -> piece.percent <= 100 && ", ru," in piece.key },          // the Russian warning, as on the web
    // as on the web: a long word runs on under the flag (KDoc of SettingsRow)
    Allowed("SettingsCard", "over each other") { piece, what -> piece.percent == 100 && ", 320 dp" in piece.key && "a thing of 22×14 dp" in what },
    // the button's touch target reaches into the gutter by `margin:-4px -12px -4px 0`
    Allowed("ShelfCaption", "sticks out") { _, what -> what.startsWith("a box of 1 ") && most(what) < 12.4f },
    // five wide letters are half a dp wider than the tile, on the web too: no worse at any size, for tile and letters grow alike
    Allowed("FileTile", "sticks out") { piece, what -> "«XHTML»" in what && most(what) <= .8f * maxOf(1f, piece.percent / 100f) },
    Allowed("RecentCard", "sticks out") { piece, what -> "«XHTML»" in what && most(what) <= .8f * maxOf(1f, piece.percent / 100f) },
    // with larger text the button of the wide bar is the icon of the narrow one, 42 dp as on every narrower phone
    Allowed("ViewerTopBar", "touch") { piece, what -> ", 432 dp" in piece.key && what.startsWith("41×41") },
)

/** The largest of the lengths in a message. */
private fun most(what: String): Float = Regex("""([\d.]+) dp""").findAll(what).maxOf { it.groupValues[1].toFloat() }

// The check itself: every component, at every size, in every language it speaks, on three widths. The picture says nothing (a bar);
// a broken rule stops the drawing of the pictures, here and on CI, with the list of what is wrong. One language at a time: all of them
// do not go into the renderer's memory.
@Preview(name = "uz", device = CHECKED, locale = "uz", heightDp = 8) @Preview(name = "uzc", device = CHECKED, locale = "b+uz+Cyrl", heightDp = 8) @Preview(name = "kaa", device = CHECKED, locale = "kaa", heightDp = 8)
@Preview(name = "ru", device = CHECKED, locale = "ru", heightDp = 8) @Preview(name = "en", device = CHECKED, locale = "en", heightDp = 8)
private annotation class EveryLanguage

private const val CHECKED = "spec:width=360dp,height=800dp,dpi=420"

@PreviewTest @EveryLanguage @Composable fun Check() {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val lang = checkNotNull(Lang.ofCode(parityLang()))
    Unseen({
        val look = LayoutCheck(view, density, ALLOWED)
        check(look.pieces >= 300 && look.texts > 3 * look.pieces) { "only ${look.pieces} pieces with ${look.texts} lines of text were seen" }
        val wrong = look.problems()
        check(wrong.isEmpty()) { "${wrong.size} things are wrong with the layout:\n" + wrong.joinToString("\n") }
    }) {
        for (screen in listOf(320, 360, 432)) for (sample in SAMPLES) if ((sample.spoken || lang == Lang.UZ) && (screen < 420 || sample.wide)) for (size in SIZES) key(screen, sample.name, size) {
            Sized(size) { OnScreen(screen) {
                Box(PieceMark(Piece("${sample.name}, ${lang.code}, $screen dp", size.percent, size.note))) { sample.content(Say(lang)) }
            } }
        }
    }
}

/** The check of the check: a piece with one flaw for every rule, and one without any. */
@PreviewTest @Preview(device = CHECKED, heightDp = 8) @Composable fun CheckSeesFlaws() {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val style = BitikType.body
    val flaws: List<Triple<String, String?, @Composable () -> Unit>> = listOf(
        Triple("sound", null) { Row { BitikText("Fayl", style, Modifier.weight(1f)); BitikText("oçiş", style) } },
        Triple("low", "cut") { Box(Modifier.height(22.dp)) { BitikText("Fayl", style) } },
        Triple("lines", "cut") { BitikText("Fayl oçiş", style, Modifier.width(70.dp), maxLines = 1) },
        Triple("narrow", "cut") { Box(Modifier.width(110.dp)) { BitikText("Tanlanganlar", style, softWrap = false, maxLines = 1) } },
        Triple("dots", "…") { BitikText("Tanlanganlar", style, Modifier.width(100.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        Triple("outside", "sticks out") { Box(Modifier.width(110.dp)) { BitikText("Tanlanganlar", style, Modifier.wrapContentWidth(unbounded = true)) } },
        Triple("over", "over each other") { Box { BitikText("Fayl", style); BitikText("oçiş", style, Modifier.padding(start = 35.dp)) } },
        // a line height that was given in sp for the pixels of 1.3 times the font
        Triple("loose", "loose lines") { BitikText("Fayl\noçiş", with(LocalDensity.current) { style.copy(lineHeight = (style.fontSize.toPx() * 1.3f).toSp()) }) },
        Triple("small", "touch") { Box(Modifier.size(if (LocalDensity.current.fontScale > 1f) 40.dp else 44.dp).clickable { }) },
        Triple("word", "broken word") { Row(Modifier.width(150.dp)) { BitikText("Tanlanganlar", style, Modifier.weight(1f)); BitikText("1 / 3", style) } },
    )
    Unseen({
        val found = LayoutCheck(view, density, emptyList()).problems()
        for ((name, rule) in flaws) {
            val rules = found.filter { it.startsWith("$name at 200 %") }.map { it.substringAfter(": ").substringBefore(": ") }.distinct()
            check(if (rule == null) rules.isEmpty() else rule in rules) { "the piece with the flaw \"$rule\" is said to have $rules" }
            check(found.none { it.startsWith("$name at 100 %") }) { "at 100 % there is nothing wrong: $found" }
        }
    }) {
        for ((name, _, piece) in flaws) for (size in listOf(TextSize(100), TextSize(200))) Sized(size) { OnScreen(320) { Box(PieceMark(Piece(name, size.percent))) { piece() } } }
    }
}

/** On a phone [width] dp wide, whatever the preview's is. */
@Composable
internal fun OnScreen(width: Int, content: @Composable () -> Unit) {
    val phone = LocalConfiguration.current
    val density = LocalDensity.current
    val window = LocalWindowInfo.current
    CompositionLocalProvider(
        LocalConfiguration provides remember(phone, width) { Configuration(phone).apply { screenWidthDp = width } },
        LocalWindowInfo provides remember(window, width, density) { object : WindowInfo by window { override val containerSize = IntSize(with(density) { width.dp.roundToPx() }, window.containerSize.height) } },
    ) { Box(Modifier.requiredWidth(width.dp)) { content() } }
}

@Composable
internal fun Sized(size: TextSize, content: @Composable () -> Unit) {
    if (size === PLAIN_200) remember { enlargePlainly(size.scale) }
    BitikTheme(dark = false, fontScale = size.scale, content = content)
}

/** What the design system does by itself on Android 7 to 13. */
@SuppressLint("RestrictedApi")
private fun enlargePlainly(scale: Float) {
    FontScaleConverterFactory.sLookupTables = FontScaleConverterFactory.sLookupTables.clone().apply { put((scale * 100).toInt(), FontScaleConverterTable(floatArrayOf(1f), floatArrayOf(scale))) }
}

/** Lays [pieces] out under each other, each as high as it likes, does not draw them, and calls [look]. */
@Composable
internal fun Unseen(look: () -> Unit, pieces: @Composable () -> Unit) {
    val width = LocalConfiguration.current.screenWidthDp.dp
    Layout(pieces, Modifier.drawWithContent { drawRect(Color(0xFF2E7D4F)); look() }) { measurables, constraints ->
        val placed = measurables.map { it.measure(Constraints(maxHeight = 1 shl 15)) }
        layout(width.roundToPx(), constraints.minHeight.coerceAtLeast(8.dp.roundToPx())) {
            var y = 0
            for (p in placed) { p.place(0, y); y += p.height }
        }
    }
}
