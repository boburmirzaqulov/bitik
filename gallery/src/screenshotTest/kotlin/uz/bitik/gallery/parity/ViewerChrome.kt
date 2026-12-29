package uz.bitik.gallery.parity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikShadows
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.IconButton
import uz.bitik.design.components.IconButtonKind
import uz.bitik.design.components.MenuItem
import uz.bitik.design.components.MenuRow
import uz.bitik.design.components.MenuSheet
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.components.ViewerTopBar
import uz.bitik.design.icons.BitikIcons

// The viewer's bar, page counter and menu rows, the icon button and the search field, with what the web captures show.

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun IconBtn() = Stage({ desk }) { IconButton(BitikIcons.HomeSettings, words("Sozlamalar"), {}, kind = IconButtonKind.Round) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun SearchField() = Stage({ desk }, gutter = 16.dp) {
    SearchField(remember { TextFieldState() }, words("Fayl nomi böyiça qidiriş"), words("Tozalaş"))
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SearchFieldOn() = Stage({ desk }, gutter = 16.dp) {
    SearchField(remember { TextFieldState("şartnoma") }, words("Fayl nomi böyiça qidiriş"), words("Tozalaş"), interactionSource = Focused)
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ViewerTop() = Stage({ desk }) {
    ViewerTopBar("PDF", BitikTheme.colors.files.pdf.accent, "qidiruv.pdf", "PDF · 2,4 KB · 3 sahifa", words("Orqaga"), {}, words("Boşqa amallar"), {})
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ViewerTopEdit() = Stage({ desk }) {
    ViewerTopBar(
        "TXT", BitikTheme.colors.files.text.accent, "qidiruv.txt", "Matn · 4,2 KB · UTF-8 · 202 qator", words("Orqaga"), {}, words("Boşqa amallar"), {},
        edit = ViewerEdit(words("Tahrirlaş")) {},
    )
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun PagePill() = Stage({ desk }, room = shadowRoom(BitikShadows.pageCounter)) {
    PagePill("1 / 3", words("{p}-sahifa, jami {n}. Sahifaga ötiş", "p" to 1, "n" to 3), {})
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun MenuRow() = Stage({ chrome }) { MenuRow(BitikIcons.Star, words("Tanlanganlarga qöşiş"), {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun MenuRowValue() = Stage({ chrome }) { MenuRow(BitikIcons.Page, words("Sahifaga ötiş"), {}, value = "1 / 3") }

// ---------- more states ----------

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun IconBtnDisabled() = Stage({ chrome }) { IconButton(BitikIcons.FindNext, words("Keyingi"), {}, enabled = false) }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun IconBtnPhoto() = Stage({ photoBackground }) { IconButton(BitikIcons.Back, words("Orqaga"), {}, kind = IconButtonKind.OnPhoto) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ViewerTopSave() = Stage({ desk }) {
    ViewerTopBar(
        "XLSX", BitikTheme.colors.files.sheet.accent, "normal.xlsx", "Excel · 5,1 KB · 1 varaq · 4 qator", words("Orqaga"), {}, words("Boşqa amallar"), {},
        edit = ViewerEdit(words("Saqlaş"), editing = true) {},
    )
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun MenuRowOff() = Stage({ chrome }) { MenuRow(BitikIcons.Land, words("Ekranni yotqiziş"), {}, checked = false) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun MenuRowOn() = Stage({ chrome }) { MenuRow(BitikIcons.Land, words("Ekranni yotqiziş"), {}, checked = true) }

// ---------- the keyboard's focus ring ----------

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun IconBtnFocus() = Stage({ desk }, room = RingRoom) { WithKeys { IconButton(BitikIcons.HomeSettings, words("Sozlamalar"), {}, it, kind = IconButtonKind.Round) } }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun PagePillFocus() = Stage({ desk }, room = shadowRoom(BitikShadows.pageCounter)) {
    // the pill takes its modifier around itself, so the focus is given to the button in it
    WithKeys { PagePill("1 / 3", words("{p}-sahifa, jami {n}. Sahifaga ötiş", "p" to 1, "n" to 3), {}, it) }
}

/** Inside the row, over its line. */
@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun MenuRowFocus() = Stage({ chrome }) { WithKeys { MenuRow(BitikIcons.Page, words("Sahifaga ötiş"), {}, it, value = "1 / 3") } }

/** The menu of a PDF as it opens over a document: here over nothing, for the document stays the page's. */
@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenMenu() = Screen {
    Box(Modifier.fillMaxSize().background(BitikTheme.colors.desk))
    MenuSheet(
        true, words("Hujjat menyusi"),
        listOfNotNull(
            MenuItem("find", BitikIcons.Search, words("Hujjatdan qidiriş")) {}, MenuItem("page", BitikIcons.Page, words("Sahifaga ötiş"), value = "1 / 3") {},
            MenuItem("rot", BitikIcons.Rotl, words("Çapga buriş"), stay = true) {},
            if (BitikTheme.colors.isDark) MenuItem("night", BitikIcons.Moon, words("Tungi öqiş"), checked = false, stay = true) {} else null,
            MenuItem("fav", BitikIcons.Star, words("Tanlanganlarga qöşiş")) {},
            MenuItem("share", BitikIcons.MenuShare, words("Ulaşiş")) {}, MenuItem("with", BitikIcons.MenuExt, words("Boşqa ilovada oçiş")) {}, MenuItem("info", BitikIcons.Info, words("Fayl haqida")) {},
        ),
        {}, insets = WindowInsets(0),
    )
}
