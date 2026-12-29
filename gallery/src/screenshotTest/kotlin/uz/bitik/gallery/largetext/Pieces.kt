package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.ActionSheetPanel
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.CardAction
import uz.bitik.design.components.FileCard
import uz.bitik.design.components.MediaCard
import uz.bitik.design.components.DialogButtons
import uz.bitik.design.components.DialogPanel
import uz.bitik.design.components.FavouriteCover
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.FileTile
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FactsDialogContent
import uz.bitik.design.components.FindBar
import uz.bitik.design.components.FindCount
import uz.bitik.design.components.FindWords
import uz.bitik.design.components.IconButton
import uz.bitik.design.components.IconButtonKind
import uz.bitik.design.components.MenuItem
import uz.bitik.design.components.MenuPanel
import uz.bitik.design.components.NameDialogContent
import uz.bitik.design.components.HtmlFoot
import uz.bitik.design.components.NameDialogWords
import uz.bitik.design.components.NameField
import uz.bitik.design.components.NewDocumentButton
import uz.bitik.design.components.OpenFileButton
import uz.bitik.design.components.PageDialogContent
import uz.bitik.design.components.PageDialogWords
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.PrimaryButton
import uz.bitik.design.components.QuestionPanel
import uz.bitik.design.components.QuestionWords
import uz.bitik.design.components.ReaderPill
import uz.bitik.design.components.ReaderView
import uz.bitik.design.components.ReaderWords
import uz.bitik.design.components.RecentCard
import uz.bitik.design.components.RecentRow
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.SecondaryButton
import uz.bitik.design.components.SectionTitle
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SettingsRow
import uz.bitik.design.components.SheetRow
import uz.bitik.design.components.SheetTabs
import uz.bitik.design.components.ShelfCaption
import uz.bitik.design.components.SwitchRow
import uz.bitik.design.components.TextFoot
import uz.bitik.design.components.TextFootWords
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.components.ViewerPhotoBar
import uz.bitik.design.components.ViewerTopBar
import uz.bitik.design.components.allCoversWidth
import uz.bitik.design.components.dialogButton
import uz.bitik.design.components.shelfCoverWidth
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

// Every component of the design system with the longest words it can get in the app, as wide as a screen gives it.

/** The app's own words in one language. */
internal class Say(val lang: Lang) {
    operator fun invoke(source: String, vararg vars: Pair<String, Any>) = Words.t(source, lang, vars.toMap())
}

/** [name] with [content]; [spoken]: it has words of the app in it and is looked at in every language; [wide]: it is another one from 420 dp on;
 *  [whole]: a screen, which nobody asks how large it would like to be (a lazy list cannot tell). */
internal class Sample(val name: String, val spoken: Boolean = true, val wide: Boolean = false, val whole: Boolean = false, val content: @Composable (Say) -> Unit)

internal const val LONG_NAME = "Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).xhtml"
/** A text that only a browser breaks after its hyphen: the design system lays such a one out by itself (`WrappingText`). The app has none in its own words. */
internal const val HYPHEN_TEXT = "Hisobotlarning 2026-yil uçun nusxasi topilmadi. Uni qaytadan oçing."

/** From the window's pixels, as a screen of the app asks: `screenWidthDp` is a whole number of dp. */
@Composable internal fun screenWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** `.gut` */
@Composable private fun Gutter(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { content() }

/** What a phone of 568 dp, or one that lies on its side, leaves for a window: they are the lowest there are. */
@Composable private fun Low(height: Dp, content: @Composable () -> Unit) = Box(Modifier.heightIn(max = height)) { content() }

@Composable
internal fun NameDialogPanel(say: Say, name: String, modifier: Modifier = Modifier) {
    val words = NameDialogWords(say("Tanlanganlarga qöşiş"), say("Nomi"), say("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi."), say("Tozalaş"), say("Bekor qiliş"), say("Saqlaş"))
    Box(Modifier.padding(horizontal = 16.dp)) { DialogPanel(words.title, modifier, screenWidth()) { NameDialogContent(words, remember { TextFieldState(name) }, LONG_NAME, {}, {}) } }
}

@Composable
private fun Texts(say: Say, pretty: Boolean?) =
    TextFoot(TextFootWords(say("Çiroyli"), say("Asl"), say("Qatorni öraş"), say("Nusxa")), pretty, true, {}, {}, {}, insets = WindowInsets(0))

@Composable
private fun Reading(say: Say, view: ReaderView?, open: Boolean) = ReaderPill(
    ReaderWords(say("Öqiş"), say("Sahifa"), say("Hujjat körinişi"), say("Matn ölçami"), say("Kiçikroq matn"), say("Kattaroq matn")), view, 100, open, {}, {}, {},
)

@Composable
internal fun FormulaSample(say: Say) = Box(Modifier.padding(horizontal = 16.dp)) {
    QuestionPanel(QuestionWords(say("Formula oxirigaça yozilmagan."), say("Tahrirlaş"), say("Formulasiz davom etiş")), {}, {}, {}, screen = screenWidth())
}

/** With the longest answers there are: "Tugatiş" of a table that was changed. */
@Composable
internal fun QuestionSample(say: Say) = Box(Modifier.padding(horizontal = 16.dp)) {
    QuestionPanel(QuestionWords(say("Jadvaldagi özgarişlar saqlanmagan."), say("Saqlaş"), say("Saqlamasdan tugatiş"), say("Bekor qiliş")), {}, {}, {}, screen = screenWidth())
}

/** After a number that is none of the pages: with everything that can stand in it. */
@Composable
internal fun PageDialogPanel(say: Say) = Box(Modifier.padding(horizontal = 16.dp)) {
    val words = PageDialogWords(say("Sahifaga ötiş"), say("Sahifa raqami") + " (1–2048)", say("1 dan {n} gaça raqam yozing.", "n" to 2048), say("Bekor qiliş"), say("Ötiş"))
    DialogPanel(words.title, screen = screenWidth()) { PageDialogContent(words, remember { TextFieldState("999999") }, 2048, {}, {}, wrong = true) }
}

/** All the names that `fileFacts()` has, though no file has all of them. */
@Composable
internal fun FactsPanel(say: Say) = Box(Modifier.padding(horizontal = 16.dp)) {
    val values = listOf("Nomi" to HYPHEN_TEXT, "Fayl nomi" to LONG_NAME, "Turi" to "Excel (XLSX)", "Hajmi" to "1 024,5 MB", "Sahifalar" to "2048", "Slaydlar" to "12", "Varaqlar" to "3", "Ölçamlari" to "4000 × 3000", "Davomiyligi" to "12:05", "Fayllar" to "1204")
    DialogPanel(say("Fayl haqida"), screen = screenWidth()) { FactsDialogContent(values.map { (name, value) -> Fact(say(name), value) }, say("Yopiş"), {}) }
}

@Composable
internal fun ActionsPanel(say: Say, modifier: Modifier = Modifier) = Box(Modifier.padding(horizontal = 8.dp)) {
    ActionSheetPanel(LONG_NAME, modifier) {
        SheetRow(BitikIcons.Tag, say("Nomini özgartiriş"), {})
        SheetRow(BitikIcons.StarFilled, say("Tanlanganlardan olib taşlaş"), {})
        SheetRow(BitikIcons.Trash, say("Röyxatdan öçiriş"), {}, danger = true)
        SheetRow(BitikIcons.X, say("Bekor qiliş"), {})
    }
}

/** All the rows of the web's `menuRows()`. */
internal fun menuItems(say: Say, page: String) = listOf(
    MenuItem("find", BitikIcons.Search, say("Hujjatdan qidiriş")) {},
    MenuItem("page", BitikIcons.Page, say("Sahifaga ötiş"), value = page) {},
    MenuItem("rot", BitikIcons.Rotl, say("Çapga buriş"), stay = true) {},
    MenuItem("land", BitikIcons.Land, say("Ekranni yotqiziş"), checked = true, stay = true) {},
    MenuItem("night", BitikIcons.Moon, say("Tungi öqiş"), checked = false, stay = true) {},
    MenuItem("fav", BitikIcons.StarFilled, say("Tanlanganlardan olib taşlaş")) {},
    MenuItem("name", BitikIcons.Tag, say("Nomini özgartiriş")) {},
    MenuItem("with", BitikIcons.Ext, say("Boşqa ilovada oçiş")) {},
    MenuItem("save", BitikIcons.Down, say("Qurilmaga saqlaş")) {},
    MenuItem("edit", BitikIcons.Edit, say("Bitik muharririda tahrirlaş")) {},
    MenuItem("info", BitikIcons.Info, say("Fayl haqida")) {},
)

@Composable
internal fun Recent(say: Say, index: Int, name: String, meta: String, tag: String, family: FileFamily, star: Boolean = true, time: String? = "12:48") =
    RecentRow(name, meta, tag, family, index, {}, time = time, favouriteLabel = if (star) say("Tanlangan") else null, longClickLabel = say("Boşqa amallar"), onLongClick = {})

@Composable
internal fun Cover(say: Say, name: String, tag: String, family: FileFamily, missing: Boolean = false, picture: ImageBitmap? = null, width: Dp = with(LocalDensity.current) { shelfCoverWidth(screenWidth()) }) =
    FavouriteCover(name, tag, family, width, {}, picture = picture, missingLabel = if (missing) say("Oçib bölmaydi") else null)

@Composable
internal fun Bar(say: Say, tag: String, edit: ViewerEdit?) =
    ViewerTopBar(tag, BitikTheme.colors.files.text.accent, LONG_NAME, "Excel · 5,1 KB · 12 varaq · 1 204 qator", say("Orqaga"), {}, say("Boşqa amallar"), {}, edit = edit, insets = WindowInsets())

@Composable
internal fun Find(say: Say, text: String, count: FindCount) =
    FindBar(remember { TextFieldState(text) }, FindWords(say("Qidiriş…"), say("Hujjatdan qidiriş"), say("Tozalaş"), say("Oldingi"), say("Keyingi"), say("Yopiş")), count, {}, {}, {}, insets = WindowInsets())

/** The home page's floating buttons as `.h-fab` lays them out. */
@Composable
internal fun FloatingButtons(say: Say, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp, Alignment.End), Alignment.CenterVertically) {
    NewDocumentButton(say("Yangi hujjat yoziş"), {})
    OpenFileButton(say("Fayl oçiş"), {}, Modifier.weight(1f, fill = false))
}

internal val SAMPLES: List<Sample> = listOf(
    // buttons
    Sample("PrimaryButton") { say -> Gutter { PrimaryButton(say("Saqlaş"), {}) } },
    Sample("PrimaryButton with an icon") { say -> Gutter { PrimaryButton(say("Bitik muharririda tahrirlaş"), {}, Modifier.fillMaxWidth(), BitikIcons.Edit) } },
    Sample("SecondaryButton") { say -> Gutter { SecondaryButton(say("Bekor qiliş"), {}, Modifier.dialogButton()) } },
    Sample("SecondaryButton with an icon") { say -> Gutter { SecondaryButton(say("Boşqa ilovada oçiş"), {}, icon = BitikIcons.Ext) } },
    Sample("IconButton", spoken = false) { Row { for (kind in IconButtonKind.entries) IconButton(BitikIcons.HomeClear, "Tozalaş", {}, kind = kind) } },
    Sample("OpenFileButton, NewDocumentButton") { say -> FloatingButtons(say) },
    // home
    Sample("SectionTitle") { say -> Gutter { Column { for (t in listOf("Bugun", "Keça", "Tanlanganlar", "Tanlangan fayllar")) SectionTitle(say(t)) } } },
    Sample("ShelfCaption") { say -> Gutter { ShelfCaption(say("Tanlanganlar"), action = say("Hammasi · {n}").replace("{n}", "128")) } },
    Sample("ShelfCaption open") { say -> Gutter { ShelfCaption(say("Tanlanganlar"), action = say("Kamroq körsatiş"), expanded = true) } },
    Sample("ShelfCaption without a button") { say -> Gutter { ShelfCaption(say("Tanlanganlar")) } },
    Sample("FileTile", spoken = false) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (t in listOf("PDF", "DOCX", "XHTML")) FileTile(t, FileFamily.Word) } },
    Sample("FavouriteCover", spoken = false) { say -> Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Cover(say, "Pasport nusxasi va boşqa hujjatlar", "XHTML", FileFamily.Text) } },
    Sample("FavouriteCover of a table", spoken = false) { say -> Cover(say, "Jadval", "XLSX", FileFamily.Sheet) },
    Sample("FavouriteCover with a picture", spoken = false) { say -> Cover(say, "Bayonnoma-yanvar oyi", "XHTML", FileFamily.Text, picture = ImageBitmap(8, 8)) },
    Sample("FavouriteCover missing") { say -> Cover(say, "Pasport nusxasi va boşqa hujjatlar", "XHTML", FileFamily.Text, missing = true) },
    Sample("FavouriteCover in all") { say -> with(LocalDensity.current) { Cover(say, "Pasport nusxasi va boşqa hujjatlar", "XHTML", FileFamily.Text, missing = true, width = allCoversWidth(screenWidth() - 32.dp)) } },
    Sample("RecentCard, RecentRow") { say ->
        Gutter {
            RecentCard(4) {
                Recent(say, 0, LONG_NAME, say("Matn") + " · 1 204 KB", "XHTML", FileFamily.Text)
                Recent(say, 1, LONG_NAME, "PDF · " + say("{p} / {n}-betda qolgansiz", "p" to 128, "n" to 256), "PDF", FileFamily.Pdf, star = false)
                Recent(say, 2, "a.txt", "Word", "TXT", FileFamily.Text, time = null)
                Recent(say, 3, LONG_NAME, "PowerPoint · 2,3 MB", "PPTX", FileFamily.Slide, star = false, time = null)
            }
        }
    },
    Sample("SearchField") { say -> Gutter { SearchField(remember { TextFieldState() }, say("Fayl nomi böyiça qidiriş"), say("Tozalaş")) } },
    Sample("SearchField with a text") { say -> Gutter { SearchField(remember { TextFieldState(LONG_NAME) }, say("Fayl nomi böyiça qidiriş"), say("Tozalaş")) } },
    // viewer
    Sample("ViewerTopBar", wide = true) { say -> Bar(say, "XHTML", null) },
    Sample("ViewerTopBar edit", wide = true) { say -> Bar(say, "XHTML", ViewerEdit(say("Tahrirlaş")) {}) },
    Sample("ViewerTopBar save", wide = true) { say -> Bar(say, "XLSX", ViewerEdit(say("Saqlaş"), editing = true) {}) },
    Sample("ViewerPhotoBar", spoken = false) { say -> ViewerPhotoBar(LONG_NAME, "Rasm", say("Orqaga"), {}, say("Boşqa amallar"), {}) },
    Sample("PagePill", spoken = false) { Gutter { PagePill("1024 / 2048", "1024-sahifa", {}) } },
    Sample("FindBar", wide = true) { say -> Find(say, "", FindCount.Untouched) },
    Sample("FindBar with a text", spoken = false, wide = true) { say -> Find(say, LONG_NAME, FindCount.found(99999, 100000, more = true)) },
    Sample("MenuPanel, MenuRow") { say -> MenuPanel(menuItems(say, "1024 / 2048"), {}, insets = WindowInsets()) },
    Sample("MenuPanel on a low screen") { say -> Low(568.dp - 24.dp) { MenuPanel(menuItems(say, "1 / 3"), {}, insets = WindowInsets()) } },
    // sheets and dialogs
    Sample("ActionSheetPanel, SheetRow") { say -> ActionsPanel(say) },
    Sample("ActionSheetPanel on a low screen") { say -> Low(320.dp - 16.dp) { ActionsPanel(say) } },
    Sample("NameDialog, DialogPanel, NameField") { say -> NameDialogPanel(say, LONG_NAME) },
    Sample("NameDialog on a low screen") { say -> Low(320.dp - 32.dp) { NameDialogPanel(say, "") } },
    Sample("TextFoot", wide = true) { say -> Texts(say, null) },
    Sample("TextFoot of JSON", wide = true) { say -> Texts(say, true) },
    Sample("HtmlFoot", wide = true) { say -> HtmlFoot(say("Sahifa"), say("Kod"), true, {}, insets = WindowInsets(0)) },
    Sample("SheetTabs", wide = true) { _ -> SheetTabs(listOf("Yanvar", "Iyul"), 1, {}, insets = WindowInsets(0)) },
    Sample("ReaderPill", wide = true) { say -> Reading(say, ReaderView.Page, false) },
    Sample("ReaderPill with the size open", wide = true) { say -> Reading(say, ReaderView.Read, true) },
    Sample("ReaderPill of a document with one view", wide = true) { say -> Reading(say, null, true) },
    Sample("PageDialog") { say -> PageDialogPanel(say) },
    Sample("PageDialog on a low screen") { say -> Low(320.dp - 32.dp) { PageDialogPanel(say) } },
    Sample("QuestionDialog") { say -> QuestionSample(say) },
    Sample("QuestionDialog with two answers") { say -> FormulaSample(say) },
    Sample("QuestionDialog on a low screen") { say -> Low(320.dp - 32.dp) { QuestionSample(say) } },
    Sample("FactsDialog") { say -> FactsPanel(say) },
    Sample("FactsDialog on a low screen") { say -> Low(320.dp - 32.dp) { FactsPanel(say) } },
    Sample("DialogButtons") { say ->
        Box(Modifier.padding(horizontal = 34.dp).widthIn(max = 324.dp)) {
            Column {
                for ((no, yes) in listOf("Bekor qiliş" to "Saqlaş", "Bekor qiliş" to "Ötiş", "Bekor qiliş" to "Oçiş", "Yopiş" to "Nusxalaş")) DialogButtons(say(no), {}, say(yes), {})
            }
        }
    },
    Sample("NameField") { say -> Gutter { Column { NameField(remember { TextFieldState(LONG_NAME) }, say("Nomi"), say("Tozalaş")); NameField(remember { TextFieldState() }, say("Nomi"), say("Tozalaş"), placeholder = LONG_NAME) } } },
    // settings
    Sample("SettingsCard, SettingsRow") { say ->
        Gutter {
            SettingsCard {
                for ((lang, flag) in listOf(Lang.UZ to BitikFlags.Uz, Lang.KAA to BitikFlags.Kk, Lang.UZC to BitikFlags.Uz)) SettingsRow(BitikIcons.SettingsLanguage, say("Ilova tili"), {}, value = lang.label, flag = flag)
                SettingsRow(BitikIcons.SettingsPrivacy, say("Maxfiylik siyosati"), {})
                SettingsRow(BitikIcons.SettingsLicenses, say("Litsenziyalar"), {})
                SettingsRow(BitikIcons.SettingsDiagnostics, say("Diagnostika"), {}, divider = false)
            }
        }
    },
    Sample("SwitchRow, SettingsSwitch") { say ->
        Gutter {
            SettingsCard {
                SwitchRow(say("Tungi öqiş"), false, {}, hint = say("Qoronğida hujjat sahifasi xiralaşadi"))
                SwitchRow(say("Ekran öçmasin"), true, {}, hint = say("Hujjat oçiq turganda"))
                SwitchRow(say("Fayl körinişlari"), true, {}, hint = say("Tanlanganlar va rasmlarning kiçik surati"), divider = false)
            }
        }
    },
    // toasts: as wide as the screen, they take the half of it
    // in the document's place, with everything that can stand on them
    Sample("FileCard") { say ->
        Gutter { FileCard("ONETO", BitikTheme.colors.files.other.accent, LONG_NAME, say("Bu faylni oçişda xato böldi. Fayl buzilgan yoki format qöllab-quvvatlanmaydi.") + "\n1 024,5 MB", listOf(
            CardAction(say("Qurilmaga saqlaş"), BitikIcons.Down) {}, CardAction(say("Telefon pleyerida oçiş")) {}, CardAction(say("Boşqa ilovada oçiş"), BitikIcons.Ext) {}, CardAction(say("Ulaşiş"), BitikIcons.Share) {},
        )) }
    },
    Sample("MediaCard") { say -> Gutter { MediaCard(LONG_NAME, "1 024,5 MB · " + say("telefon pleyerida oçiladi"), say("Ijro etiş"), {}) } },
    Sample("BitikToast") { say ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            for (t in listOf(
                "Fayl endi mavjud emas yoki unga ruxsat yöq. U tanlanganlarda qoladi — kerak bölmasa, uni bosib turib olib taşlang.",
                "Fayl juda katta: uni arxiv içida oçib bölmaydi. Arxivni boşqa ilovada oçing.", "Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.", "Nusxa olindi",
            )) BitikToast(say(t))
        }
    },
    Sample("BitikToast, wide") { say ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            for (t in listOf("Parol notöğri yoki Bitik arxiv içidagini oça olmaydi: u buzilgan yoki boşqaça siqilgan. Parolni tekşirib, qayta kiriting yoki arxivni boşqa ilovada oçing.", "Bu faylning paroli boşqa. Uni kiriting."))
                BitikToast(say(t), wide = true)
        }
    },
    Sample("BitikToast with a hyphen", spoken = false) { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { BitikToast(HYPHEN_TEXT) } },
    Sample("BitikToast with an action") { say -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { BitikToast(say("Tanlanganlardan olib taşlandi"), action = say("Qaytariş")) } },
)
