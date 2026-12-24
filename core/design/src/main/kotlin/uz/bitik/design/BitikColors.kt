package uz.bitik.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Every colour of the interface, named after its role in the web app's CSS (`web/index.html`; the CSS name or rule is in
 * the comment). There are exactly two sets, [Light] and [Dark]: the values of the CSS pairs `var(--L,light) var(--D,dark)`.
 * Colours with a default value are the same in both themes on the web side too.
 *
 * Do not change a value here alone: `CssDriftTest` compares every one of them with the CSS.
 */
@Immutable
class BitikColors internal constructor(
    /** False in [Light], true in [Dark]: for the few things that are not a colour (the status bar's icons). */
    val isDark: Boolean,

    // ---------- surfaces and text ----------
    /** `--desk`: the screen behind everything; also the hairline between rows of a card. */
    val desk: Color,
    /** `--chrome`: bars, cards, sheets, dialogs. */
    val chrome: Color,
    /** `--chrome-2`: a pressed row or button; the pill. */
    val chrome2: Color,
    /** `--line`: borders and separators. */
    val line: Color,
    /** `--ink`: main text and icons. */
    val ink: Color,
    /** `--muted`: secondary text and icons. */
    val muted: Color,
    /** `--accent`: links, icons, the filled primary button, the focus ring. */
    val accent: Color,
    /** `--accent-soft`: a selected segment, notices. */
    val accentSoft: Color,
    /** `--on-accent`: text on [accent]. */
    val onAccent: Color,
    /** `--danger`: errors and destructive actions. */
    val danger: Color,
    /** `--field`: the search field of the home page. */
    val field: Color,
    /** `--field-ink`: its placeholder and icon. */
    val fieldInk: Color,

    // ---------- documents ----------
    /** `--paper`: a document page; white in both themes (night reading turns it dark: [BitikNightReading]). */
    val paper: Color = Color(0xFFFFFFFF),
    /** `--paper-ink`: text on [paper]. */
    val paperInk: Color = Color(0xFF111111),
    /** `--sheet`: a cover on the home page. */
    val sheet: Color,
    /** `--sheet-line`: the faint lines of text (or cells) on a cover without a picture. */
    val sheetLine: Color = Color(0xFFC9D2CE),

    // ---------- file types ----------
    /** `--f-*`, `--tb-*`, `--tf-*`, `--tbl-*`, `--tfl-*`. */
    val files: BitikFileColors,
    /** `--on-tag`: letters on a first-run tile's tag, whose background is [FileTypeColors.accent]. */
    val onTag: Color,

    // ---------- the text and code viewer ----------
    /** `--code-bg` */
    val codeBackground: Color,
    /** `--c-key` */
    val codeKey: Color,
    /** `--c-str` */
    val codeString: Color,
    /** `--c-num` */
    val codeNumber: Color,
    /** `--c-lit` */
    val codeLiteral: Color,
    /** `--c-punc`: punctuation and line numbers. */
    val codePunctuation: Color,

    // ---------- colours that the CSS writes in the rule itself ----------
    /** `.tag`: letters of the type tag in the viewer's bar. White in both themes, unlike [onTag]. */
    val tagInk: Color = Color(0xFFFFFFFF),
    /** `.fab-open` background: [accent] glares as a filled button in the dark theme, so it gets a deeper fill there. */
    val fabOpen: Color,
    /** `.fab-open` text. */
    val onFabOpen: Color = Color(0xFFFFFFFF),
    /** `.cov-gen`: the darker first line on a cover without a picture. */
    val coverHeading: Color = Color(0xFF8E9A96),
    /** `.cov-pg img` filter: pictures of covers are multiplied by this in the dark theme (`brightness(.9)`). */
    val coverBrightness: Float,
    /** `.h-first p` */
    val firstRunText: Color,
    /** `.s-seg button`: a segment that is not selected. */
    val segmentInk: Color,
    /** `.s-tog`: the track of a switch that is off (Settings). */
    val toggleOff: Color,
    /** `.s-tog::after`: the thumb of a switch (Settings). */
    val toggleThumb: Color = Color(0xFFFFFFFF),
    /** `.pw input`, `.cellbar input`: text of the fields that stay white in both themes. */
    val paperFieldInk: Color = Color(0xFF000000),

    // ---------- scrims and things that float over a document ----------
    /** `.dlg-back`: behind a dialog and the actions sheet. */
    val dialogScrim: Color = Color(0x59000000),
    /** `.vsheet-back.open`: behind the viewer's menu. */
    val menuScrim: Color = Color(0x73000000),
    /** `.zhud`: the zoom percentage. */
    val zoomHud: Color = Color(0xD1141A18),
    val onZoomHud: Color = Color(0xFFFFFFFF),
    /** `#viewer.photo`, `.media`: a photo or a video sits on black. */
    val photoBackground: Color = Color(0xFF000000),
    /** `#viewer.photo .loading` */
    val photoLoading: Color = Color(0xFFB8C2BF),
    /** `#viewer.photo #backBtn`: the round buttons over a photo. */
    val photoButton: Color = Color(0xB81E1E1E),
    val onPhotoButton: Color = Color(0xFFFFFFFF),

    // ---------- PDF pages and search matches ----------
    /** `.pdfpage` */
    val pdfPage: Color = Color(0xFFFFFFFF),
    /** `.pdfpage .pn`: the number in the page's corner. */
    val pdfPageNumber: Color = Color(0xFF8A9894),
    /** `#viewer.night .pdfpage`: the page while it is being drawn, in night reading. */
    val pdfPageNight: Color = Color(0xFF262626),
    /** `#viewer.night .pdfpage .pn` */
    val pdfPageNumberNight: Color = Color(0xFF7F8D89),
    /** `::highlight(bk-find)`: a match in text. */
    val findMatch: Color = Color(0xFFFFE066),
    /** `::highlight(bk-find-cur)`: the current match. */
    val findCurrent: Color = Color(0xFFFF8A1F),
    /** Text on [findMatch] and [findCurrent]. */
    val onFind: Color = Color(0xFF111111),
    /** `.pdfhl i`: a match on a PDF page, multiplied into the page with [BitikOpacity.pdfMatch]. */
    val pdfMatch: Color = Color(0xFFFFD400),
    /** `.pdfhl i.cur`, with [BitikOpacity.pdfCurrent]. */
    val pdfCurrent: Color = Color(0xFFFF7A00),
) {
    // The CSS has no rule for these three: they are what the browser does without one (CssDriftTest fails if it gets one).

    /** The cursor of a text field: a browser draws it in the field's text colour. Pass `SolidColor(caret)` as `cursorBrush`:
     *  Compose's own default is black, which cannot be seen on the dark [field]. */
    val caret: Color get() = ink
    /** The cursor of the fields that stay white in both themes ([paperFieldInk]). */
    val paperFieldCaret: Color get() = paperFieldInk
    /** Behind selected text. The page has no `::selection`, so the WebView uses Chromium's colour for Android,
     *  0x6633B5E5 (Blink's `LayoutThemeAndroid`; read in its source, not measured on a phone); the handles are the activity's `colorAccent`, which is [accent]. */
    val selection: Color get() = Color(0x6633B5E5)

    companion object {
        val Light = BitikColors(
            isDark = false,
            desk = Color(0xFFE4E8E6), chrome = Color(0xFFF8F9F8), chrome2 = Color(0xFFEDF1EF), line = Color(0xFFD2D9D6),
            ink = LightInk, muted = LightMuted,
            accent = Color(0xFF0F6E7A), accentSoft = Color(0xFFD5EBEC), onAccent = Color(0xFFFFFFFF), danger = Color(0xFFB3261E),
            field = Color(0xFFD9DFDC), fieldInk = Color(0xFF52605C),
            sheet = Color(0xFFFFFFFF),
            files = BitikFileColors.Light, onTag = Color(0xFFFFFFFF),
            codeBackground = Color(0xFFFBFCFB), codeKey = Color(0xFF0F6E7A), codeString = Color(0xFF2E7D4F),
            codeNumber = Color(0xFFB4541A), codeLiteral = Color(0xFF7D3C98), codePunctuation = Color(0xFF7A8784),
            fabOpen = Color(0xFF0F6E7A), coverBrightness = 1f,
            firstRunText = mixSrgb(LightInk, .78f, LightMuted), segmentInk = mixSrgb(LightInk, .80f, LightMuted),
            toggleOff = mixSrgb(LightMuted, .70f, Color(0xFFD2D9D6)),
        )
        val Dark = BitikColors(
            isDark = true,
            desk = Color(0xFF111816), chrome = Color(0xFF19211F), chrome2 = Color(0xFF232D2A), line = Color(0xFF2F3B38),
            ink = DarkInk, muted = DarkMuted,
            accent = Color(0xFF52B5BE), accentSoft = Color(0xFF1D3A3D), onAccent = Color(0xFF0A1A1C), danger = Color(0xFFF2867E),
            field = Color(0xFF232D2A), fieldInk = Color(0xFF93A19D),
            sheet = Color(0xFFDDE3E1),
            files = BitikFileColors.Dark, onTag = Color(0xFF0E1412),
            codeBackground = Color(0xFF151D1B), codeKey = Color(0xFF6FC7CF), codeString = Color(0xFF8BD3A5),
            codeNumber = Color(0xFFF0A36B), codeLiteral = Color(0xFFC9A3E0), codePunctuation = Color(0xFF7F8D89),
            fabOpen = Color(0xFF17808C), coverBrightness = .9f,
            firstRunText = mixSrgb(DarkInk, .78f, DarkMuted), segmentInk = mixSrgb(DarkInk, .80f, DarkMuted),
            toggleOff = mixSrgb(DarkMuted, .70f, Color(0xFF2F3B38)),
        )
    }
}

/** The colours of one kind of file. A cover is a sheet of paper in either theme, so its tag has colours of its own. */
@Immutable
class FileTypeColors internal constructor(
    /** `--f-*`: the filled tag in the viewer's bar and in archives. */
    val accent: Color,
    /** `--tb-*`: background of the quiet tile in the lists. */
    val tile: Color,
    /** `--tf-*`: its letters. */
    val tileInk: Color,
    /** `--tbl-*`: background of the tag on a cover. */
    val coverTag: Color,
    /** `--tfl-*`: its letters. */
    val coverTagInk: Color,
)

@Immutable
class BitikFileColors internal constructor(
    val word: FileTypeColors,
    val sheet: FileTypeColors,
    val slide: FileTypeColors,
    val pdf: FileTypeColors,
    val text: FileTypeColors,
    val image: FileTypeColors,
    val video: FileTypeColors,
    val audio: FileTypeColors,
    val archive: FileTypeColors,
    val other: FileTypeColors,
) {
    internal companion object {
        private fun light(accent: Long, tile: Long, ink: Long) =
            FileTypeColors(Color(accent), Color(tile), Color(ink), coverTag = Color(tile), coverTagInk = Color(ink))

        val Light = BitikFileColors(
            word = light(0xFF2F5DA8, 0xFFDFE7F5, 0xFF2F5DA8),
            sheet = light(0xFF2E7D4F, 0xFFDDEEE3, 0xFF2A6F47),
            slide = light(0xFFC0582B, 0xFFF8E4D9, 0xFFA3461C),
            pdf = light(0xFFB3261E, 0xFFF6E1DF, 0xFFB3261E),
            text = light(0xFF5C6966, 0xFFE3E8E6, 0xFF4F5B58),
            image = light(0xFF7D3C98, 0xFFEDE2F3, 0xFF6E3388),
            video = light(0xFF0F6E7A, 0xFFD7ECEE, 0xFF0D6470),
            audio = light(0xFF9A7412, 0xFFF3EAD0, 0xFF76580B),
            archive = light(0xFF7A5A3A, 0xFFEDE5DB, 0xFF6B4E32),
            other = light(0xFF6B6F76, 0xFFE5E7EA, 0xFF565A61),
        )

        private fun dark(accent: Long, tile: Long, ink: Long, light: FileTypeColors) =
            FileTypeColors(Color(accent), Color(tile), Color(ink), coverTag = light.coverTag, coverTagInk = light.coverTagInk)

        val Dark = BitikFileColors(
            word = dark(0xFF7DA2E0, 0xFF22314A, 0xFF9DBBF0, Light.word),
            sheet = dark(0xFF6CC08F, 0xFF1F3A2B, 0xFF8FD3A9, Light.sheet),
            slide = dark(0xFFEE9466, 0xFF42291D, 0xFFF2A983, Light.slide),
            pdf = dark(0xFFF2867E, 0xFF43231F, 0xFFF49A92, Light.pdf),
            text = dark(0xFFA9B6B2, 0xFF2A3532, 0xFFB7C3BF, Light.text),
            image = dark(0xFFC49ADB, 0xFF362841, 0xFFD3B1E6, Light.image),
            video = dark(0xFF52B5BE, 0xFF193A3E, 0xFF7CCBD3, Light.video),
            audio = dark(0xFFD9B45A, 0xFF3A3119, 0xFFE3C574, Light.audio),
            archive = dark(0xFFCDA27A, 0xFF3A2E22, 0xFFDDB891, Light.archive),
            other = dark(0xFFA4A9B0, 0xFF2C3036, 0xFFB8BDC4, Light.other),
        )
    }
}

private val LightInk = Color(0xFF1A2422)
private val LightMuted = Color(0xFF5C6966)
private val DarkInk = Color(0xFFE3EAE8)
private val DarkMuted = Color(0xFF93A19D)

/** CSS `color-mix(in srgb, a part, b)` of opaque colours. Compose's own `lerp` mixes in Oklab and gives other colours. */
private fun mixSrgb(a: Color, part: Float, b: Color) = Color(
    red = a.red * part + b.red * (1 - part),
    green = a.green * part + b.green * (1 - part),
    blue = a.blue * part + b.blue * (1 - part),
)
