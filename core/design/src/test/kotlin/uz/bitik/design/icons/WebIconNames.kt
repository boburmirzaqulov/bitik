package uz.bitik.design.icons

/**
 * One icon of the web side and its name in Kotlin.
 * [at]: where the web keeps it, see [WebIcons]: `IC.x`, a constant (`TRASH`), or the element around it (`#setBtn`).
 * [rule]: a CSS rule that fills the outline there; it makes another icon out of the same drawing.
 * [use]: where the user sees it and how large: the KDoc of the generated icon.
 */
class IconName(val at: String, val name: String, val use: String, val rule: String? = null)

private const val MENU = "21 dp, `accent`"
private const val SHEET = "actions sheet, 22 dp"

/**
 * Every icon that native screens will draw. A new icon on the web fails IconDriftTest until it has a line here; a line whose
 * icon is gone fails too. Several lines may have one name, but only if they are the same drawing to the last number.
 *
 * The same shape is drawn with different line widths in different places (the folder: 1.9 and 2), so those are different
 * icons with different names. Names follow the web: `IC` and `MI` keys and constants as they are; `Menu…` for a key that `MI`
 * draws in another way than `IC`; icons that are written in the HTML are named after their place.
 */
val ICON_NAMES = listOf(
    IconName("IC.down", "Down", "save to the phone: button 22 dp; menu $MENU"),
    IconName("IC.folder", "Folder", "a folder of an archive, 20 dp, `accent` on `accentSoft`"),
    IconName("IC.chev", "Chev", "the end of a folder's row in an archive, 22 dp, `muted`"),
    IconName("IC.share", "Share", "share, on the card of a file that cannot be shown: button 22 dp. The menu has [MenuShare]"),
    IconName("IC.ext", "Ext", "open in another app, on the card of a file that cannot be shown: button 22 dp. The menu has [MenuExt]"),
    IconName("IC.edit", "Edit", "edit: menu $MENU. The viewer's bar has [BarEdit]"),
    IconName("IC.x", "X", "$SHEET; clears the name of a favourite, 18 dp, `muted`"),
    IconName("IC.copy", "Copy", "copy: small button 22 dp"),
    IconName("IC.search", "Search", "find in the document: menu $MENU. The home page has [HomeSearch]"),
    IconName("IC.music", "Music", "a sound, 52 dp, `accent` on `accentSoft`"),

    IconName("MI.page", "Page", "go to a page: menu $MENU"),
    IconName("MI.rotl", "Rotl", "turn left: menu $MENU"),
    IconName("MI.land", "Land", "turn the screen: menu $MENU"),
    IconName("MI.moon", "Moon", "night reading: menu $MENU"),
    IconName("MI.star", "Star", "add to favourites: menu $MENU; $SHEET"),
    IconName("MI.star", "StarFilled", "remove from favourites: menu $MENU; $SHEET", rule = ".vs-row .vs-ic.fill svg path"),
    IconName("MI.share", "MenuShare", "share: menu $MENU"),
    IconName("MI.ext", "MenuExt", "open in another app: menu $MENU"),
    IconName("MI.info", "Info", "about the file: menu $MENU"),
    IconName("MI.tag", "Tag", "rename a favourite: menu $MENU; $SHEET"),

    IconName("STAR", "Star", ""),
    IconName("STAR", "StarFilled", "", rule = ".act-sheet .acts button[data-a=\"unfav\"] svg path"),
    IconName("STAR_S", "RowStar", "marks a favourite in the list of recent files, 14 dp, `accent`", rule = ".rr svg path"),
    IconName("WARN", "Warn", "a favourite that cannot be opened, 13 dp, `danger`"),
    IconName("TRASH", "Trash", "$SHEET, `danger`"),
    IconName("#playDisc", "Play", "play a sound, 52 dp, `accent` on `accentSoft`"),

    IconName(".h-logo", "Logo", "home page, 40 dp; its own colours, the tint changes nothing"),
    IconName("#setBtn", "HomeSettings", "home page: Settings, 22 dp"),
    IconName(".h-qi", "HomeSearch", "home page: the search field, 18 dp, `fieldInk`"),
    IconName("#hqClear", "HomeClear", "home page: clears the search field, 22 dp"),
    IconName("#newBtn", "HomeNew", "home page: a new document, 22 dp"),
    IconName("#openBtn", "HomeOpen", "home page: open a file, 20 dp, `onFabOpen`"),
    IconName("#setBack", "Back", "back, 22 dp"),
    IconName("#backBtn", "Back", ""),
    IconName("#langRow", "SettingsLanguage", "Settings: language, 20 dp, `accent`"),
    IconName("#privRow", "SettingsPrivacy", "Settings: privacy policy, 20 dp, `accent`"),
    IconName("#licRow", "SettingsLicenses", "Settings: licences, 20 dp, `accent`"),
    IconName("#diagBtn", "SettingsDiagnostics", "Settings: diagnostics, 20 dp, `accent`"),
    IconName("#langVal", "SettingsChev", "the end of a row in Settings, 18 dp, `muted`"),
    IconName("#privRow (2)", "SettingsChev", ""),
    IconName("#licRow (2)", "SettingsChev", ""),
    IconName("#diagBtn (2)", "SettingsChev", ""),
    IconName(".ic-edit", "BarEdit", "the viewer's bar: edit, 22 dp; 17 dp from 420 dp of width on"),
    IconName(".ic-save", "BarSave", "the viewer's bar: save, 22 dp; 17 dp from 420 dp of width on"),
    IconName("#moreBtn", "BarMore", "the viewer's bar: the menu, 22 dp"),
    IconName("#findPrev", "FindPrev", "the find bar, 22 dp"),
    IconName("#findNext", "FindNext", "the find bar, 22 dp"),
    IconName("#findClose", "FindClose", "the find bar, 22 dp"),
)

/** The flags of `flag()` in web/i18n-core.js by its codes; `else` is what it draws for every other code. */
val FLAG_NAMES = listOf(
    IconName("ru", "Ru", "Russian"),
    IconName("gb", "Gb", "English"),
    IconName("kk", "Kk", "Karakalpak"),
    IconName("else", "Uz", "Uzbek, Latin and Cyrillic"),
)

/**
 * Which icon every place in the web's scripts takes ([WebIcons.uses]). The names above say that an icon exists; this list
 * notices when a place changes from one known icon to another.
 */
val ICON_USES = listOf(
    "class=\"chev\": svgI(IC.chev)",
    "class=\"disc\": svgI(IC.music)",
    "class=\"fwarn\": WARN",
    "class=\"rs\": STAR_S",
    "class=\"tag dir\": svgI(IC.folder)",
    "class=\"vs-ic\${r.fill ? ' fill' : ''}\": svgI(MI[r.ic])",
    "className = 'btn primary': svgI(IC.down)",
    "data-a=\"clr\": svgI(IC.x)",
    "data-a=\"copy\": svgI(IC.copy)",
    "del: svgI(TRASH)",
    "down: IC.down",
    "edit: IC.edit",
    "fav: STAR",
    "id=\"copyBtn\": svgI(IC.copy)",
    "id=\"playDisc\": svgI('…')",
    "id=\"uShare\": svgI(IC.share)",
    "id=\"uWith\": svgI(IC.ext)",
    "ren: svgI(MI.tag)",
    "row edit: MI.edit",
    "row fav: MI.star, fill: !!fav",
    "row find: MI.search",
    "row info: MI.info",
    "row land: MI.land",
    "row name: MI.tag",
    "row night: MI.moon",
    "row page: MI.page",
    "row rot: MI.rotl",
    "row save: MI.down",
    "row share: MI.share",
    "row with: MI.ext",
    "search: IC.search",
    "unfav: STAR",
    "x: svgI(IC.x)",
)
