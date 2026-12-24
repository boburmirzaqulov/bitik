package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.ActionSheetPanel
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.DialogPanel
import uz.bitik.design.components.NameDialogContent
import uz.bitik.design.components.NameDialogWords
import uz.bitik.design.components.NameField
import uz.bitik.design.components.PrimaryButton
import uz.bitik.design.components.SecondaryButton
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SettingsRow
import uz.bitik.design.components.SheetRow
import uz.bitik.design.components.SwitchRow
import uz.bitik.design.components.dialogButton
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

// The sheets, the toast, Settings and the naming dialog, with the words and names of the captures.

@Composable
private fun word(source: String): String { val code = parityLang(); return Words.t(source, Lang.entries.first { it.code == code }) }

@Composable
private fun Stage(behind: (BitikColors) -> Color, gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), piece: @Composable () -> Unit) =
    BitikTheme(isSystemInDarkTheme()) { ParityStage(behind(BitikTheme.colors), gutter, room, piece) }

/** 8 dp of the screen and 8 of the sheet on each side */
@Composable
private fun InSheet(row: @Composable () -> Unit) = Stage({ it.chrome }, gutter = 16.dp, piece = row)

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun SheetRow() = InSheet { SheetRow(BitikIcons.Tag, word("Nomini özgartiriş"), {}) }

@PreviewTest @Parity360 @Parity412
@Composable
fun SheetRowDanger() = InSheet { SheetRow(BitikIcons.Trash, word("Röyxatdan öçiriş"), {}, danger = true) }

private val ToastRoom = PaddingValues(30.1.dp, 24.dp, 30.1.dp, 36.19.dp)
/** A toast takes half of the width it is offered. The renderer offers the screen at first, and the second time what the toast took of it. */
@Composable
private fun wholeScreen() = Modifier.requiredWidthIn(max = LocalConfiguration.current.screenWidthDp.dp)

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun Toast() = Stage({ it.desk }, room = ToastRoom) { BitikToast(word("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing."), wholeScreen()) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun ToastAction() = Stage({ it.desk }, room = ToastRoom) { BitikToast(word("Tanlanganlardan olib taşlandi"), wholeScreen(), action = word("Qaytariş")) }

@PreviewTest @Parity360 @Parity412
@Composable
fun SettingsCard() = Stage({ it.desk }, gutter = 16.dp) {
    SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, word("Ilova tili"), {}, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) }
}

/** `.s-card` with three switches: hairlines between them, round corners around them */
@PreviewTest @Parity360 @Parity412
@Composable
fun SettingsCardSwitches() = Stage({ it.desk }, gutter = 16.dp) {
    SettingsCard {
        SwitchRow(word("Tungi öqiş"), false, {}, hint = word("Qoronğida hujjat sahifasi xiralaşadi"))
        SwitchRow(word("Ekran öçmasin"), false, {}, hint = word("Hujjat oçiq turganda"))
        SwitchRow(word("Fayl körinişlari"), true, {}, hint = word("Tanlanganlar va rasmlarning kiçik surati"), divider = false)
    }
}

@Composable
private fun Awake(on: Boolean) = Stage({ it.chrome }, gutter = 16.dp) { SwitchRow(word("Ekran öçmasin"), on, {}, hint = word("Hujjat oçiq turganda")) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun SwitchRowOff() = Awake(false)

@PreviewTest @Parity360 @Parity412
@Composable
fun SwitchRowOn() = Awake(true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun BtnPrimary() = Stage({ it.chrome }) { PrimaryButton(word("Saqlaş"), {}, Modifier.dialogButton()) }

/** In the dialog it is as high as the button beside it: here that height is given. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun BtnSecondary() = Stage({ it.chrome }) { SecondaryButton(word("Bekor qiliş"), {}, Modifier.dialogButton().height(53.33.dp)) }

/** As wide as the dialog leaves it: at 412 dp its edges fall on 116 and 966 px (`contentEdges`, which NameDialog shows at work). */
@Composable
private fun Field(text: String, source: MutableInteractionSource = remember { MutableInteractionSource() }) = Stage({ it.chrome }, gutter = if (narrow()) 34.dp else 44.dp) {
    Box(Modifier.width(with(LocalDensity.current) { (if (narrow()) 767 else 850).toDp() })) {
        NameField(remember { TextFieldState(text) }, word("Nomi"), word("Tozalaş"), placeholder = "qidiruv", caption = false, interactionSource = source)
    }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun NameField() = Field("qidiruv")

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldFocus() = Field("qidiruv", remember { Focused })

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldEmpty() = Field("")

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldLong() = Field("Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi")

@Composable
private fun narrow() = LocalConfiguration.current.screenWidthDp < 392

/** The desk under a dialog's scrim, as the browser mixes it */
private fun dimmed(c: BitikColors) = if (c.isDark) Color(0xFF0B0F0E) else Color(0xFF949796)

/** The whole dialog, without its window. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun NameDialog() = Naming()

@Composable
private fun Naming(field: Modifier = Modifier) {
    val side = if (narrow()) 16.dp else 26.dp
    val words = NameDialogWords(word("Tanlanganlarga qöşiş"), word("Nomi"), word("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi."), word("Tozalaş"), word("Bekor qiliş"), word("Saqlaş"))
    Stage(::dimmed, room = PaddingValues(side, 44.19.dp, side, 76.19.dp)) {
        DialogPanel(words.title, Modifier.requiredWidth(if (narrow()) 328.dp else 360.dp), LocalConfiguration.current.screenWidthDp.dp) {
            NameDialogContent(words, remember { TextFieldState("qidiruv") }, "qidiruv", {}, {}, field)
        }
    }
}

/** The whole sheet, without its window. */
@PreviewTest @Parity360 @Parity412
@Composable
fun ActionSheet() = Stage(::dimmed, room = PaddingValues(8.dp, 44.19.dp, 8.dp, 76.19.dp)) {
    ActionSheetPanel("Shartnoma.docx", Modifier.requiredWidth(LocalConfiguration.current.screenWidthDp.dp - 16.dp)) {
        SheetRow(BitikIcons.Tag, word("Nomini özgartiriş"), {})
        SheetRow(BitikIcons.StarFilled, word("Tanlanganlardan olib taşlaş"), {})
        SheetRow(BitikIcons.Trash, word("Röyxatdan öçiriş"), {}, danger = true)
        SheetRow(BitikIcons.X, word("Bekor qiliş"), {})
    }
}

/** `.s-card` with three rows of 52 dp: 409.5 px, not three times 137 */
@PreviewTest @Parity360 @Parity412
@Composable
fun SettingsCardRows() = Stage({ it.desk }, gutter = 16.dp) {
    SettingsCard {
        SettingsRow(BitikIcons.SettingsPrivacy, word("Maxfiylik siyosati"), {})
        SettingsRow(BitikIcons.SettingsLicenses, word("Litsenziyalar"), {})
        SettingsRow(BitikIcons.SettingsDiagnostics, word("Diagnostika"), {}, divider = false)
    }
}

// The ring of `:focus-visible`. The real focus, not a source that speaks of one: a phone used with keys, and the first (or
// second) thing in the piece asks for it as soon as it has a place, which is before the one frame is drawn.

private object Keys : InputModeManager {
    override val inputMode get() = InputMode.Keyboard
    override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
}

@Composable
private fun WithKeys(piece: @Composable (focused: Modifier) -> Unit) {
    val here = remember { FocusRequester() }
    CompositionLocalProvider(LocalInputModeManager provides Keys) { piece(Modifier.focusRequester(here).onGloballyPositioned { here.requestFocus() }) }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SettingsRowFocus() = Stage({ it.desk }, gutter = 16.dp) {
    WithKeys { focused -> SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, word("Ilova tili"), {}, focused, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) } }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SwitchRowFocus() = Stage({ it.chrome }, gutter = 16.dp) {
    WithKeys { focused -> SwitchRow(word("Ekran öçmasin"), false, {}, focused, hint = word("Hujjat oçiq turganda")) }
}

/** From the field three steps on: the button to clear it, "Bekor qiliş", "Saqlaş". */
@PreviewTest @Parity360 @Parity412
@Composable
fun NameDialogKeys() {
    val field = remember { FocusRequester() }
    CompositionLocalProvider(LocalInputModeManager provides Keys) {
        val focus = LocalFocusManager.current
        Naming(Modifier.focusRequester(field).onGloballyPositioned { field.requestFocus(); repeat(3) { focus.moveFocus(FocusDirection.Next) } })
    }
}
