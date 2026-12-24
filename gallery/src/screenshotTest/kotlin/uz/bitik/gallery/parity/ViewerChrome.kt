package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.IconButton
import uz.bitik.design.components.IconButtonKind
import uz.bitik.design.components.MenuRow
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.components.ViewerTopBar
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

// The viewer's bar, page counter and menu rows, the icon button and the search field, with what the web captures show.

@Composable
private fun words(source: String, vararg vars: Pair<String, Any>) = Words.t(source, checkNotNull(Lang.ofCode(parityLang())), vars.toMap())

/** The stage in the app's theme, on the colour of it that lies [behind] the piece. */
@Composable
private fun Stage(behind: BitikColors.() -> Color, gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), content: @Composable () -> Unit) =
    BitikTheme(dark = isSystemInDarkTheme()) { ParityStage(BitikTheme.colors.behind(), gutter, room, content) }

/** The renderer takes one frame and nothing can be focused in it: the field hears that it has the focus. */
private object Focused : MutableInteractionSource {
    override val interactions: Flow<Interaction> = flowOf(FocusInteraction.Focus())
    override suspend fun emit(interaction: Interaction) {}
    override fun tryEmit(interaction: Interaction) = true
}

@PreviewTest @Parity360 @Parity412
@Composable
fun IconBtn() = Stage({ desk }) { IconButton(BitikIcons.HomeSettings, words("Sozlamalar"), {}, kind = IconButtonKind.Round) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun SearchField() = Stage({ desk }, gutter = 16.dp) {
    SearchField(remember { TextFieldState() }, words("Fayl nomi böyiça qidiriş"), words("Tozalaş"))
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SearchFieldOn() = Stage({ desk }, gutter = 16.dp) {
    SearchField(remember { TextFieldState("şartnoma") }, words("Fayl nomi böyiça qidiriş"), words("Tozalaş"), interactionSource = Focused)
}

@PreviewTest @Parity360 @Parity412
@Composable
fun ViewerTop() = Stage({ desk }) {
    ViewerTopBar("PDF", BitikTheme.colors.files.pdf.accent, "qidiruv.pdf", "PDF · 2,4 KB · 3 sahifa", words("Orqaga"), {}, words("Boşqa amallar"), {})
}

@PreviewTest @Parity360 @Parity412
@Composable
fun ViewerTopEdit() = Stage({ desk }) {
    ViewerTopBar(
        "TXT", BitikTheme.colors.files.text.accent, "qidiruv.txt", "Matn · 4,2 KB · UTF-8 · 202 qator", words("Orqaga"), {}, words("Boşqa amallar"), {},
        edit = ViewerEdit(words("Tahrirlaş")) {},
    )
}

@PreviewTest @Parity360 @Parity412
@Composable
fun PagePill() = Stage({ desk }, room = PaddingValues(30.1.dp, 24.dp, 30.1.dp, 36.19.dp)) {
    PagePill("1 / 3", words("{p}-sahifa, jami {n}. Sahifaga ötiş", "p" to 1, "n" to 3), {})
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun MenuRow() = Stage({ chrome }) { MenuRow(BitikIcons.Star, words("Tanlanganlarga qöşiş"), {}) }

@PreviewTest @Parity360 @Parity412
@Composable
fun MenuRowValue() = Stage({ chrome }) { MenuRow(BitikIcons.Page, words("Sahifaga ötiş"), {}, value = "1 / 3") }

// ---------- more states ----------

@PreviewTest @Parity360 @Parity412
@Composable
fun IconBtnDisabled() = Stage({ chrome }) { IconButton(BitikIcons.FindNext, words("Keyingi"), {}, enabled = false) }

@PreviewTest @Parity360 @Parity412
@Composable
fun IconBtnPhoto() = Stage({ photoBackground }) { IconButton(BitikIcons.Back, words("Orqaga"), {}, kind = IconButtonKind.OnPhoto) }

@PreviewTest @Parity360 @Parity412
@Composable
fun ViewerTopSave() = Stage({ desk }) {
    ViewerTopBar(
        "XLSX", BitikTheme.colors.files.sheet.accent, "normal.xlsx", "Excel · 5,1 KB · 1 varaq · 4 qator", words("Orqaga"), {}, words("Boşqa amallar"), {},
        edit = ViewerEdit(words("Saqlaş"), editing = true) {},
    )
}

@PreviewTest @Parity360 @Parity412
@Composable
fun MenuRowOff() = Stage({ chrome }) { MenuRow(BitikIcons.Land, words("Ekranni yotqiziş"), {}, checked = false) }

@PreviewTest @Parity360 @Parity412
@Composable
fun MenuRowOn() = Stage({ chrome }) { MenuRow(BitikIcons.Land, words("Ekranni yotqiziş"), {}, checked = true) }
