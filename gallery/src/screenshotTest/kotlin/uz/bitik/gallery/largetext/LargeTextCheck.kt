package uz.bitik.gallery.largetext

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.fontscaling.FontScaleConverterTable
import com.android.tools.screenshot.PreviewTest
import kotlin.math.min
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.components.ActionSheetPanel
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.PrimaryButton
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SheetRow
import uz.bitik.design.components.SwitchRow
import uz.bitik.design.icons.BitikIcons
import uz.bitik.gallery.parity.parityLang
import uz.bitik.i18n.Lang
import kotlin.math.abs

/** The text sizes that are looked at. [factor]: every sp is so many dp, whatever its size; null: as the newest Android enlarges, by its table. */
internal class TextSize(val percent: Int, val scale: Float = percent / 100f, val factor: Float? = null) {
    val note: String get() = if (factor != null) " (plain)" else ""
}

/**
 * As Android 7 to 13 enlarge, everything by the same number: titles become larger than on a newer phone (on a phone the theme does
 * this by itself, from what the phone answers: `phoneSizes`; the renderer of the previews is not asked). At 130 %, where most of
 * those phones end and most of their owners are, and at 200 %, to which some makers go on. The font sizes are 1.29 and 1.99, or the
 * pieces at 130 and 200 % would be enlarged in this way too: Compose keeps one table for each hundredth.
 */
private val PLAIN = listOf(TextSize(130, 1.29f, factor = 1.29f), TextSize(200, 1.99f, factor = 1.99f))

private val SIZES = listOf(TextSize(85), TextSize(100), TextSize(130), TextSize(200)) + PLAIN

/** What the parity pictures have too. For the denser screens: the renderer's memory does not hold everything at every size. */
private val FEW = listOf(TextSize(100), TextSize(130), TextSize(200))

/** The fewest letters that a text cut with "…" may show where such a cut is allowed at all: "Taq…" names no file. */
private const val LETTERS_LEAST = 6

/** What the rules of [LayoutCheck] find and what is meant to be so. */
private val ALLOWED = listOf(
    // an "…" is what the web has there at 100 % too. But never down to a few letters: [LETTERS_LEAST]
    // (not the main floating button: with larger text its label takes a second line, and none of the app's words is wider than the button)
    Allowed("RecentCard", "…", ::enough), Allowed("ViewerTopBar", "…", ::enough), Allowed("NameField", "…", ::enough), Allowed("NameDialog", "…", ::enough),
    Allowed("ActionSheetPanel", "…") { piece, what -> LONG_NAME in what && enough(piece, what) },          // the file's name, not the rows
    // the placeholder: the web's `text-overflow` of the field; it cannot wrap, or the field would jump at the first letter
    Allowed("SearchField", "…") { piece, what -> piece.percent > 100 && enough(piece, what) },
    // a cover's name ends in an "…" of its own (ClampedText)
    Allowed("FavouriteCover", "cut") { _, what -> what.endsWith("more lines than it may have") },
    Allowed("FavouriteCover with a picture", "over each other") { _, what -> "«XHTML»" in what },          // the chip lies on the picture
    // the letters of the type on a drawn page lie on their own tag, a box of its own (CoverTagLayout)
    Allowed("FavouriteCover", "over each other") { _, what -> what.startsWith("a thing of ") && ("«XHTML»" in what || "«XLSX»" in what) },
    Allowed("FavouriteCover", "sticks out") { piece, _ -> piece.percent <= 100 && ", ru," in piece.key },          // the Russian warning, as on the web
    // the lines of the warning are measured in whole pixels and drawn where the web has them (summedLines): up to half a pixel a line,
    // of four lines, by which their box is higher than they are
    Allowed("FavouriteCover", "sticks out") { piece, what -> piece.percent > 100 && ", ru," in piece.key && what.endsWith(" dp on the bottom") && most(what) <= .7f },
    // as on the web: a long word runs on under the flag (KDoc of SettingsRow)
    Allowed("SettingsCard", "over each other") { piece, what -> piece.percent == 100 && ", 320 dp" in piece.key && Regex("a thing of 22×1[45] dp") in what },
    // the button's touch target reaches into the gutter by `margin:-4px -12px -4px 0`
    Allowed("ShelfCaption", "sticks out") { _, what -> what.startsWith("a box of 1 ") && most(what) < 12.4f },
    // five wide letters are half a dp wider than the tile, on the web too: no worse at any size, for tile and letters grow alike
    Allowed("FileTile", "sticks out") { piece, what -> "«XHTML»" in what && most(what) <= .8f * maxOf(1f, piece.percent / 100f) },
    // and half a pixel more in a row, where the tile of 94.5 px begins at 31.5 and is painted 94 wide, as on the web
    Allowed("RecentCard", "sticks out") { piece, what -> "«XHTML»" in what && most(what) <= .8f * maxOf(1f, piece.percent / 100f) + .2f },
    // the web cuts this placeholder off at 100 % and below, and has an "…" of its own above; at 320 dp there is no room for the word
    Allowed("FindBar", "cut") { piece, what -> piece.percent <= 100 && ", 320 dp" in piece.key && what.endsWith("more lines than it may have") },
    // a wider counter leaves less of the line for the field, never less than five letters (findLines); its height stays
    Allowed("FindBar", "touch") { piece, what -> piece.percent > 100 && Regex("1\\d\\d×40 dp, \\d+×40 dp at 100 %").matches(what) },
    // as on the web: the bar has one line up to 100 %, and the copy button of JSON runs out of the screen where the words are long
    Allowed("TextFoot of JSON", "sticks out") { piece, what -> piece.percent <= 100 && what.startsWith("a box of 2 ") && what.endsWith(" dp on the right") },
    // with larger text the button of the wide bar is the icon of the narrow one, 42 dp as on every narrower phone
    Allowed("ViewerTopBar", "touch") { piece, what -> ", 432 dp" in piece.key && what.startsWith("41×41") },
)

/** The same for the home page as a whole ([HOME_SAMPLES]), where the parts of [ALLOWED] stand together. */
private val ALLOWED_AT_HOME = listOf(
    Allowed("HomeScreen", "…", ::enough), Allowed("HomeScreen", "cut") { _, what -> what.endsWith("more lines than it may have") },
    // the letters of a type on their own tag, and all of a row on its part of the card, which lies behind it as a box of its own (HomeRow)
    Allowed("HomeScreen", "over each other") { _, what -> what.startsWith("a thing of ") && Regex("and «(DOCX|PDF|XLSX|PNG)»").containsMatchIn(what) || Regex("a thing of (2[89]|3[0-9])\\d×").containsMatchIn(what) },
    Allowed("HomeScreen, first run", "over each other") { _, what -> Regex("«(DOCX|PDF|XLSX)»").containsMatchIn(what) },
    // the button of the shelf's title, and the letters of a wide type: as above
    Allowed("HomeScreen", "sticks out") { _, what -> what.startsWith("a box of 1 ") && most(what) < 12.4f },
    Allowed("HomeScreen", "sticks out") { piece, what -> "«XHTML»" in what && most(what) <= .8f * maxOf(1f, piece.percent / 100f) + .2f },
    // the strip of covers goes on beyond the edge of the screen, and shows fewer of them when they are wider
    Allowed("HomeScreen", "sticks out") { _, what -> Regex("a box of 1 [\\d.]+ dp on the right").matches(what) },
    Allowed("HomeScreen, all favourites", "sticks out") { piece, _ -> piece.percent <= 100 && ", ru," in piece.key },          // the Russian warning, as on the web
    Allowed("HomeScreen with a toast", "over each other") { _, _ -> true },          // it lies over the floating buttons for its three seconds, on the web too
    Allowed("HomeScreen", "touch") { _, what -> "things to tap" in what },
)

/** And for Settings ([SETTINGS_SAMPLES]). */
private val ALLOWED_IN_SETTINGS = listOf(
    // the scrim, or what takes the taps beside the menu: as large as the screen
    Allowed("DiagnosticsDialog", "over each other") { _, what -> Regex("a thing of 3[26]0×").containsMatchIn(what) }, Allowed("LanguageMenu", "over each other") { _, what -> Regex("a thing of 3[26]0×").containsMatchIn(what) },
    // the journal goes on under the lower edge of its box, where it scrolls and is not drawn
    Allowed("DiagnosticsDialog on a low screen", "over each other") { _, _ -> true },
    // the parts of the journal are measured in whole pixels a line and drawn where a browser has their lines (summedLines), which are up to half a pixel lower
    Allowed("DiagnosticsDialog", "over each other") { piece, what -> piece.percent == 200 && Regex(", \\d+×[123] dp$").containsMatchIn(what) },
    // as on the web, in Karakalpak at 320 dp: a long word runs on under the flag (KDoc of SettingsRow)
    Allowed("SettingsScreen", "over each other") { piece, what -> piece.percent == 100 && "kaa, 320 dp" in piece.key && Regex("a thing of 22×1[45] dp").containsMatchIn(what) },
    // the web's `.btn.small`: higher with larger text, but no longer as wide as the line
    Allowed("DiagnosticsDialog", "touch") { _, what -> what.endsWith("×34 dp at 100 %") || what.endsWith("×39 dp at 100 %") },
)

/** And for the player ([PLAYER_SAMPLES]). */
private val ALLOWED_IN_THE_PLAYER = listOf(
    // the bar over a picture has one line for the name, as the bar over a document has; the card of a sound and of an error shows all of it
    Allowed("Player", "…", ::enough),
    // as low and as narrow as this is only a floating window, with five buttons beside the name
    Allowed("Player in half of a low window", "…") { piece, _ -> "432 dp" !in piece.key },
    // what takes the taps beside the buttons: as large as the window
    Allowed("Player", "over each other") { _, what -> Regex("a thing of (320|3[56]\\d|43\\d)×\\d{3} dp").containsMatchIn(what) },
)

/** How many letters a cut text still shows, from "«name» shows 7 letters". */
private fun shown(what: String): Int = Regex("""shows (\d+) letters$""").find(what)!!.groupValues[1].toInt()

@Suppress("UNUSED_PARAMETER")
private fun enough(piece: Piece, what: String): Boolean = shown(what) >= LETTERS_LEAST

/** The largest of the lengths in a message. */
private fun most(what: String): Float = Regex("""([\d.]+) dp""").findAll(what).maxOf { it.groupValues[1].toFloat() }

// The check itself: every component, at every size, in every language it speaks, on three widths. The picture says nothing (a bar);
// a broken rule stops the drawing of the pictures, here and on CI, with the list of what is wrong. One language at a time: all of them
// do not go into the renderer's memory.
@Preview(name = "uz", device = CHECKED, locale = "uz", heightDp = 8) @Preview(name = "uzc", device = CHECKED, locale = "b+uz+Cyrl", heightDp = 8) @Preview(name = "kaa", device = CHECKED, locale = "kaa", heightDp = 8)
@Preview(name = "ru", device = CHECKED, locale = "ru", heightDp = 8) @Preview(name = "en", device = CHECKED, locale = "en", heightDp = 8)
private annotation class EveryLanguage

private const val CHECKED = "spec:width=360dp,height=800dp,dpi=420"

@PreviewTest @EveryLanguage @Composable fun Check() = CheckAll(listOf(Screen(320), Screen(360), Screen(432)), SIZES)

/**
 * The same on denser screens, where other lengths come to halves of a pixel and other words to the edge of their line: 3 px per dp (most
 * phones) and 3.25 (the owner's phone, as in tests/parity). A screen of 1280 px at 3.25 calls itself 394 dp as well and is half a pixel
 * narrower than that, where the capture's browser has 1281: both are looked at. Two languages: Uzbek, which has every sample, and
 * Russian, which has the longest words.
 */
@PreviewTest @Preview(name = "uz", device = DENSE, locale = "uz", heightDp = 8) @Preview(name = "ru", device = DENSE, locale = "ru", heightDp = 8)
@Composable fun CheckDense() = CheckAll(listOf(Screen(320), Screen(360)), FEW)

@PreviewTest @Preview(name = "uz", device = DENSER, locale = "uz", heightDp = 8) @Preview(name = "ru", device = DENSER, locale = "ru", heightDp = 8)
@Composable fun CheckOwnersPhone() {
    val fontScale = LocalDensity.current.fontScale
    // the renderer has no 520 dpi: see OnThePhone in Parity.kt
    CompositionLocalProvider(LocalDensity provides remember(fontScale) { Density(3.25f, fontScale) }) { CheckAll(listOf(Screen(394, pixels = 1281), Screen(394, pixels = 1280)), FEW) }
}

private const val DENSE = "spec:width=360dp,height=800dp,dpi=480"
private const val DENSER = "spec:width=394dp,height=790dp,dpi=560"

/** A phone [width] dp wide, which has so many [pixels] or, unsaid, as many as that makes. */
private class Screen(val width: Int, val pixels: Int? = null) {
    override fun toString() = "$width dp" + if (pixels == null) "" else " of $pixels px"
}

/** The parts of the home page together: nothing of one over another, at the narrowest phone too. Fewer sizes and languages, for the parts are checked above. */
@PreviewTest @Preview(name = "uz", device = CHECKED, locale = "uz", heightDp = 8) @Preview(name = "ru", device = CHECKED, locale = "ru", heightDp = 8)
@Composable fun CheckHome() = CheckAll(listOf(Screen(320), Screen(360)), FEW, HOME_SAMPLES, ALLOWED_AT_HOME)

/** Settings, the language menu and Diagnostika; in Karakalpak too, whose words for the three themes are the longest. */
@PreviewTest @Preview(name = "uz", device = CHECKED, locale = "uz", heightDp = 8) @Preview(name = "kaa", device = CHECKED, locale = "kaa", heightDp = 8) @Preview(name = "ru", device = CHECKED, locale = "ru", heightDp = 8)
@Composable fun CheckSettings() = CheckAll(listOf(Screen(320), Screen(360)), FEW, SETTINGS_SAMPLES, ALLOWED_IN_SETTINGS)

/** The player: no time over another, no word of an error cut, no button smaller, at every size and in every language. */
@PreviewTest @EveryLanguage @Composable fun CheckPlayer() = CheckAll(listOf(Screen(320), Screen(360), Screen(432)), SIZES, PLAYER_SAMPLES, ALLOWED_IN_THE_PLAYER, texts = 2)          // a name and two times, or a name, an error and a button

/** [texts]: a piece has more than so many of them on average, or the check has not seen them all. */
@Composable
private fun CheckAll(screens: List<Screen>, sizes: List<TextSize>, samples: List<Sample> = SAMPLES, allowed: List<Allowed> = ALLOWED, texts: Int = 3) {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val lang = checkNotNull(Lang.ofCode(parityLang()))
    Unseen({
        val look = LayoutCheck(view, density, allowed)
        // the render task shows only the name of the exception; without this line the reason would be in gallery/build/reports alone
        fun stop(why: String): Nothing { System.err.println("LargeTextCheck, ${lang.code} at $density px per dp: $why"); error(why) }
        if (look.pieces < min(16, samples.size) * screens.size * sizes.size || look.texts <= texts * look.pieces) stop("only ${look.pieces} pieces with ${look.texts} lines of text were seen")
        // Uzbek has every sample, and among them one of each kind: a kind that is never met has been renamed, and the check is blind to it
        val unmet = LayoutCheck.KINDS - look.kinds
        if (samples === SAMPLES && lang == Lang.UZ && unmet.isNotEmpty()) stop("no node called $unmet was met in any component: LayoutCheck.kt knows these by their class name, which must have changed")
        val wrong = look.problems()
        if (wrong.isNotEmpty()) stop("${wrong.size} things are wrong with the layout:\n" + wrong.joinToString("\n"))
    }) {
        for (screen in screens) for (sample in samples) if ((sample.spoken || lang == Lang.UZ) && (screen.width < 420 || sample.wide)) for (size in sizes) key(screen, sample.name, size) {
            Sized(size) { OnScreen(screen.width, screen.pixels) {
                Box(PieceMark(Piece("${sample.name}, ${lang.code}, $screen", size.percent, size.note))) { sample.content(Say(lang)) }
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
        // the design system's own "…", which it draws by itself (CutText): the name over a sheet of actions
        Triple("own dots", "…") { ActionSheetPanel("Tanlangan hujjatlar.pdf", Modifier.width(240.dp)) { SheetRow(BitikIcons.X, "Yopiş", {}) } },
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
            check(if (rule == null) rules.isEmpty() else rule in rules) { "the piece with the flaw \"$rule\" is said to have $rules".also { System.err.println("CheckSeesFlaws: $it") } }
            check(found.none { it.startsWith("$name at 100 %") }) { "at 100 % there is nothing wrong: $found".also { System.err.println("CheckSeesFlaws: $it") } }
        }
    }) {
        for ((name, _, piece) in flaws) for (size in listOf(TextSize(100), TextSize(200))) Sized(size) { OnScreen(320) { Box(PieceMark(Piece(name, size.percent))) { piece() } } }
    }
}

/** A font size that no phone has, at which every sp is three dp: so much that nothing else can be taken for it. */
private val ABSURD = TextSize(137, 1.37f, factor = 3f)

/**
 * The link that no unit test sees. The theme makes text as large as the phone says by putting a table into Compose's list of tables
 * (`PhoneText` in `:core:design`; the list is no public API). That works for as long as a text that is DRAWN asks this list for its
 * size. Should a new Compose give its paragraphs a converter of the density's own instead, every unit test of `:core:design` would
 * go on passing, and text on Android 7 to 14 would silently have Compose's sizes, not the phone's and not the web's. So here a table
 * is planted that cannot be mistaken, and the lines of texts that were really laid out are measured: plain text, a text that breaks
 * like a browser (`WrappingText`, measured by a `TextMeasurer`), a cut one (`ClampedText`), letters of a tag, a button.
 * Text inside a field is not among them (LayoutCheck does not see it).
 */
@PreviewTest @Preview(device = CHECKED, heightDp = 8) @Composable fun TextFollowsTheTable() {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val say = Say(Lang.UZ)
    Unseen({
        val look = LayoutCheck(view, density, emptyList())
        val normal = look.firstLines(Piece("probe", 100))
        val planted = look.firstLines(Piece("probe", ABSURD.percent))
        val said = "normal: $normal\nplanted: $planted"
        fun fail(what: String): Nothing { System.err.println("TextFollowsTheTable: $what\n$said"); error("$what\n$said") }
        // a text that breaks like a browser is laid out with its line breaks in it: the same words, other breaks
        fun words(l: List<Pair<String, Float>>) = l.map { it.first.filterNot(Char::isWhitespace) }
        if (normal.size < 8 || words(normal) != words(planted)) fail("the same texts were expected at both sizes, 8 or more")
        if ("WebLinesNode" !in look.kinds) fail("no text of the kind that breaks like a browser was among them")
        for ((a, b) in normal.zip(planted)) if (b.second / a.second !in 2.8f..3.2f)
            fail("«${a.first}» is ${"%.2f".format(b.second / a.second)} times as high at the planted table, not 3 times: text does not ask Compose's list of tables any more. BitikFontScale.kt has to learn the new Compose")
    }) {
        for (size in listOf(TextSize(100), ABSURD)) Sized(size) {
            OnScreen(360) {
                Box(PieceMark(Piece("probe", size.percent))) {
                    Column {
                        BitikText("Fayl oçiş", BitikType.body)
                        BitikText("12:48", BitikType.fineNumeric)
                        BitikToast(HYPHEN_TEXT)
                        Cover(say, "Bayonnoma-yanvar oyi", "DOCX", FileFamily.Word, missing = true, width = 300.dp)
                        PrimaryButton("Saqlaş", {})
                        SettingsCard { SwitchRow("Ekran öçmasin", true, {}, hint = "Hujjat oçiq turganda", divider = false) }
                    }
                }
            }
        }
    }
}

/** What Android 15 and 16 make of some sizes at 130 % and at 200 %, sp to dp: tests/fixtures/font-scale.json, "15". */
private val NEWEST = mapOf(
    1.3f to mapOf(10f to 13f, 12f to 15.6f, 13f to 17.2f, 14f to 18.8f, 15f to 19.5f, 15.5f to 19.85f, 16f to 20.2f, 18f to 21.6f, 22f to 25f, 30f to 30f),
    2f to mapOf(10f to 20f, 12f to 24f, 13f to 25f, 14f to 26f, 15f to 27f, 15.5f to 27.5f, 16f to 28f, 18f to 30f, 22f to 35f, 30f to 38f),
)

/**
 * Which Android the pictures with larger text stand for: 15 and later. tests/parity gives the web side that table, and a pair is
 * only worth something while the previews have the same one. They have Compose's own, because the theme asks no phone in a preview;
 * should it ever take the renderer's answer (which calls itself Android 13), or Compose bring another table, this stops the
 * rendering. Both ways a preview comes to its size: from its own `fontScale` (the parity previews), and pinned in the theme.
 */
@PreviewTest @Preview(name = "t130", device = CHECKED, heightDp = 8, fontScale = 1.3f) @Preview(name = "t200", device = CHECKED, heightDp = 8, fontScale = 2f)
@Composable fun PreviewsHaveTheNewestSizes() {
    val preview = LocalDensity.current.fontScale
    BitikTheme(dark = false) { Newest(preview, "of a preview with this fontScale") }
    for (pinned in NEWEST.keys) BitikTheme(dark = false, fontScale = pinned) { Newest(pinned, "pinned in the theme") }
    Unseen({}) {}
}

@Composable
private fun Newest(scale: Float, how: String) {
    val density = LocalDensity.current
    val sizes = checkNotNull(NEWEST[scale]) { "no numbers for $scale" }
    val off = sizes.filter { (sp, dp) -> abs(with(density) { sp.sp.toDp().value } - dp) > .002f }.map { (sp, dp) -> "$sp sp is ${with(density) { sp.sp.toDp().value }} dp, on Android 15 $dp" }
    if (off.isNotEmpty()) System.err.println("PreviewsHaveTheNewestSizes at $scale, $how: $off")
    check(off.isEmpty()) { "at $scale, $how, a preview has not the text sizes of Android 15: $off" }
}

/** On a phone [width] dp wide, whatever the preview's is; [pixels], when a whole number of dp is not what it has. */
@Composable
internal fun OnScreen(width: Int, pixels: Int? = null, content: @Composable () -> Unit) {
    val phone = LocalConfiguration.current
    val density = LocalDensity.current
    val window = LocalWindowInfo.current
    CompositionLocalProvider(
        LocalConfiguration provides remember(phone, width) { Configuration(phone).apply { screenWidthDp = width } },
        LocalWindowInfo provides remember(window, width, pixels, density) { object : WindowInfo by window { override val containerSize = IntSize(pixels ?: with(density) { width.dp.roundToPx() }, window.containerSize.height) } },
    ) { Box(Modifier.requiredWidth(if (pixels == null) width.dp else with(density) { pixels.toDp() })) { content() } }
}

@Composable
internal fun Sized(size: TextSize, content: @Composable () -> Unit) {
    if (size.factor != null) remember(size) { plant(size.scale, size.factor) }
    BitikTheme(dark = false, fontScale = size.scale, content = content)
}

/**
 * Puts a table into Compose's list that makes every sp [factor] dp at the font size [scale]: with the font size itself as the factor,
 * what the design system does by itself on Android 7 to 13 (`PhoneText`).
 */
@SuppressLint("RestrictedApi")
private fun plant(scale: Float, factor: Float) {
    FontScaleConverterFactory.sLookupTables = FontScaleConverterFactory.sLookupTables.clone().apply { put((scale * 100).toInt(), FontScaleConverterTable(floatArrayOf(1f), floatArrayOf(factor))) }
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
