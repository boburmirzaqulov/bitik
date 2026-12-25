package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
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

// The sheets, the toast, Settings and the naming dialog, with the words and names of the captures.

/** 8 dp of the screen and 8 of the sheet on each side */
@Composable
private fun InSheet(row: @Composable () -> Unit) = Stage({ chrome }, gutter = 16.dp, content = row)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText
@Composable
fun SheetRow() = InSheet { SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SheetRowDanger() = InSheet { SheetRow(BitikIcons.Trash, words("Röyxatdan öçiriş"), {}, danger = true) }

private val ToastRoom = PaddingValues(30.1.dp, 24.dp, 30.1.dp, 36.19.dp)
/** A toast takes half of the width it is offered. The renderer offers the screen at first, and the second time what the toast took of it. */
@Composable
private fun wholeScreen() = Modifier.requiredWidthIn(max = LocalConfiguration.current.screenWidthDp.dp)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun Toast() = Stage({ desk }, room = ToastRoom) { BitikToast(words("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing."), wholeScreen()) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText
@Composable
fun ToastAction() = Stage({ desk }, room = ToastRoom) { BitikToast(words("Tanlanganlardan olib taşlandi"), wholeScreen(), action = words("Qaytariş")) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SettingsCard() = Stage({ desk }, gutter = 16.dp) {
    SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, words("Ilova tili"), {}, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) }
}

/** `.s-card` with three switches: hairlines between them, round corners around them */
@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SettingsCardSwitches() = Stage({ desk }, gutter = 16.dp) {
    SettingsCard {
        SwitchRow(words("Tungi öqiş"), false, {}, hint = words("Qoronğida hujjat sahifasi xiralaşadi"))
        SwitchRow(words("Ekran öçmasin"), false, {}, hint = words("Hujjat oçiq turganda"))
        SwitchRow(words("Fayl körinişlari"), true, {}, hint = words("Tanlanganlar va rasmlarning kiçik surati"), divider = false)
    }
}

@Composable
private fun Awake(on: Boolean) = Stage({ chrome }, gutter = 16.dp) { SwitchRow(words("Ekran öçmasin"), on, {}, hint = words("Hujjat oçiq turganda")) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun SwitchRowOff() = Awake(false)

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SwitchRowOn() = Awake(true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun BtnPrimary() = Stage({ chrome }) { PrimaryButton(words("Saqlaş"), {}, Modifier.dialogButton()) }

/** In the dialog it is as high as the button beside it: here that height is given, 53.33 dp at 100 %. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText
@Composable
fun BtnSecondary() = Stage({ chrome }) {
    val line = rememberTextMeasurer().measure("Ş", BitikType.buttonPrimary).size.height
    val inside = BitikDimens.buttonPrimaryPadding + BitikTheme.hairline
    SecondaryButton(words("Bekor qiliş"), {}, Modifier.dialogButton().height(with(LocalDensity.current) { (line + 2 * inside.roundToPx()).toDp() }))
}

/** As wide as the dialog leaves it: at 412 dp its edges fall on 116 and 966 px (`contentEdges`, which NameDialog shows at work). */
@Composable
private fun Field(text: String, source: MutableInteractionSource = remember { MutableInteractionSource() }) = Stage({ chrome }, gutter = if (narrow()) 34.dp else 44.dp) {
    Box(Modifier.width(with(LocalDensity.current) { (if (narrow()) 767 else 850).toDp() })) {
        NameField(remember { TextFieldState(text) }, words("Nomi"), words("Tozalaş"), placeholder = "qidiruv", caption = false, interactionSource = source)
    }
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun NameField() = Field("qidiruv")

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun NameFieldFocus() = Field("qidiruv", remember { Focused })

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun NameFieldEmpty() = Field("")

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun NameFieldLong() = Field("Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi")

@Composable
private fun narrow() = LocalConfiguration.current.screenWidthDp < 392

/** The desk under a dialog's scrim, as the browser mixes it */
private fun BitikColors.dimmed() = if (isDark) Color(0xFF0B0F0E) else Color(0xFF949796)

/** The whole dialog, without its window. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun NameDialog() = Naming()

@Composable
private fun Naming(field: Modifier = Modifier, cancel: String = words("Bekor qiliş"), save: String = words("Saqlaş")) {
    val side = if (narrow()) 16.dp else 26.dp
    val words = NameDialogWords(words("Tanlanganlarga qöşiş"), words("Nomi"), words("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi."), words("Tozalaş"), cancel, save)
    Stage({ dimmed() }, room = PaddingValues(side, 44.19.dp, side, 76.19.dp)) {
        DialogPanel(words.title, Modifier.requiredWidth(if (narrow()) 328.dp else 360.dp), LocalConfiguration.current.screenWidthDp.dp) {
            NameDialogContent(words, remember { TextFieldState("qidiruv") }, "qidiruv", {}, {}, field)
        }
    }
}

/** The whole sheet, without its window. */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ActionSheet() = Stage({ dimmed() }, room = PaddingValues(8.dp, 44.19.dp, 8.dp, 76.19.dp)) {
    ActionSheetPanel("Shartnoma.docx", Modifier.requiredWidth(LocalConfiguration.current.screenWidthDp.dp - 16.dp)) {
        SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {})
        SheetRow(BitikIcons.StarFilled, words("Tanlanganlardan olib taşlaş"), {})
        SheetRow(BitikIcons.Trash, words("Röyxatdan öçiriş"), {}, danger = true)
        SheetRow(BitikIcons.X, words("Bekor qiliş"), {})
    }
}

/** `.s-card` with three rows of 52 dp: 409.5 px, not three times 137 */
@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SettingsCardRows() = Stage({ desk }, gutter = 16.dp) {
    SettingsCard {
        SettingsRow(BitikIcons.SettingsPrivacy, words("Maxfiylik siyosati"), {})
        SettingsRow(BitikIcons.SettingsLicenses, words("Litsenziyalar"), {})
        SettingsRow(BitikIcons.SettingsDiagnostics, words("Diagnostika"), {}, divider = false)
    }
}

// ---------- the ring of `:focus-visible` ----------

@PreviewTest @Parity360 @Parity412
@Composable
fun SettingsRowFocus() = Stage({ desk }, gutter = 16.dp) {
    WithKeys { focused -> SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, words("Ilova tili"), {}, focused, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) } }
}

@PreviewTest @Parity360 @Parity412
@Composable
fun SwitchRowFocus() = Stage({ chrome }, gutter = 16.dp) {
    WithKeys { focused -> SwitchRow(words("Ekran öçmasin"), false, {}, focused, hint = words("Hujjat oçiq turganda")) }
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

@PreviewTest @Parity360 @Parity412
@Composable
fun BtnPrimaryFocus() = Stage({ chrome }, room = RingRoom) { WithKeys { PrimaryButton(words("Saqlaş"), {}, it.dialogButton()) } }

/** 137 px high, as every other row of a sheet is, and as the browser paints the first: 52 dp are 136.5. */
@PreviewTest @Parity360 @Parity412
@Composable
fun SheetRowFocus() = Stage({ chrome }, gutter = 16.dp, room = RingRoom) {
    WithKeys { SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {}, it.heightIn(min = with(LocalDensity.current) { 137.toDp() })) }
}

// ---------- a line that ends at a hyphen: texts of targets.js (HYPHEN), the app has none here that needs two lines ----------

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun ToastHyphen() = Stage({ desk }, room = ToastRoom) { BitikToast("Hisobotlarning 2026-yil uçun nusxasi topilmadi. Uni qaytadan oçing.", wholeScreen()) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SheetRowHyphen() = InSheet { SheetRow(BitikIcons.Tag, "Tanlangan hujjatdan yagona 2026-yil uçun yakuniy nusxa oliş", {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun SwitchRowHyphen() = Stage({ chrome }, gutter = 16.dp) {
    SwitchRow("Tanlangan hisobotingizni 2026-yil böyiça körsatiş", false, {}, hint = "Bu hujjatlarning röyxatida ham 2026-yil uçun saqlangan nusxalar")
}

/** Both buttons: how they share the width follows from where their texts may break. */
@PreviewTest @Parity360 @Parity412 @ParityLargeText
@Composable
fun NameDialogHyphen() = Naming(cancel = "Bekor qiliş, 2026-yil qolsin", save = "Saqlaş, 2026-yil uçun")
