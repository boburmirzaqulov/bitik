package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikShadows
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.components.ActionSheetPanel
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.DialogContentRoom
import uz.bitik.design.components.ForPreviews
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
import kotlin.math.min
import kotlin.math.roundToInt

// The sheets, the toast, Settings and the naming dialog, with the words and names of the captures.

/** 8 dp of the screen and 8 of the sheet on each side */
@Composable
private fun InSheet(row: @Composable () -> Unit) = Stage({ chrome }, gutter = 16.dp, content = row)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun SheetRow() = InSheet { SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SheetRowDanger() = InSheet { SheetRow(BitikIcons.Trash, words("Röyxatdan öçiriş"), {}, danger = true) }

/**
 * A toast as the capture has it: in the middle of its screen, with the room of its shadow around it, which at the sides is cut off
 * where the screen ends. At the normal text size a toast takes half of its screen at most and the whole shadow is in the picture;
 * with larger text it may reach to 16 dp from each side, and the capture keeps those 16 dp of the shadow's 30.
 *
 * The toast is offered the whole screen, whatever this is offered: the renderer lays a preview out twice, the second time in the
 * size it found the first time.
 */
@Composable
private fun ToastOnScreen(toast: @Composable () -> Unit) {
    val room = shadowRoom(BitikShadows.toast)
    val screen = screenWidth()
    Stage({ desk }, room = PaddingValues(top = room.calculateTopPadding(), bottom = room.calculateBottomPadding())) {
        Layout(toast) { (it), _ ->
            val all = screen.roundToPx()
            val placed = it.measure(Constraints(maxWidth = all))
            val reach = room.calculateLeftPadding(LayoutDirection.Ltr).roundToPx()
            val left = min(reach, ((all - placed.width) / 2f).roundToInt())          // as ToastHost's Alignment rounds it
            val right = min(reach, all - placed.width - left)
            layout(left + placed.width + right, placed.height) { placed.place(left, 0) }
        }
    }
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun Toast() = ToastOnScreen { BitikToast(words("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.")) }

/** What is said about an archive: as wide as the screen lets it, */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun ToastWide() = ToastOnScreen { BitikToast(words("Arxiv töliq emas: ayrim fayllar yöq yoki oçilmasligi mumkin."), wide = true) }

/** and as its text where that is less, but more than half of the screen. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun ToastWideOneLine() = ToastOnScreen { BitikToast(words("Bu faylning paroli boşqa. Uni kiriting."), wide = true) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun ToastAction() = ToastOnScreen { BitikToast(words("Tanlanganlardan olib taşlandi"), action = words("Qaytariş")) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SettingsCard() = Stage({ desk }, gutter = 16.dp) {
    SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, words("Ilova tili"), {}, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) }
}

/** `.s-card` with three switches: hairlines between them, round corners around them */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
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

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SwitchRowOn() = Awake(true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun BtnPrimary() = Stage({ chrome }) { PrimaryButton(words("Saqlaş"), {}, Modifier.dialogButton()) }

/** In the dialog it is as high as the button beside it: here that height is given, 53.33 dp at 100 %; with larger text the least height of a dialog's buttons is more than that, and counts. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun BtnSecondary() = Stage({ chrome }) {
    val line = rememberTextMeasurer().measure("Ş", BitikType.buttonPrimary).size.height
    val inside = BitikDimens.buttonPrimaryPadding + BitikTheme.hairline
    SecondaryButton(words("Bekor qiliş"), {}, Modifier.dialogButton().height(with(LocalDensity.current) { (line + 2 * inside.roundToPx()).toDp() }))
}

/** `.dlg`: 360 dp at most, 16 dp from the edges of the screen. */
@Composable
internal fun panelWidth() = min(BitikDimens.dialog.maxWidth, screenWidth() - BitikDimens.dialog.screenPadding * 2)

/**
 * As wide as the dialog leaves it, between the pixels on which a browser paints the edges of the dialog's content: the dialog stands
 * in the middle of the screen, and its content 18 dp inside of it. At 412 dp and 2.625 px per dp those edges fall on 116 and 966 px
 * (`contentEdges` of the design system), 850 px apart, where 324 dp are 850.5: the design system's own room, with both of these.
 */
@OptIn(ForPreviews::class)
@Composable
private fun Field(text: String, source: MutableInteractionSource = remember { MutableInteractionSource() }) {
    val screen = screenWidth()
    val panel = panelWidth()
    val inside = BitikDimens.dialog.padding
    Stage({ chrome }, gutter = (screen - panel) / 2 + inside) {
        DialogContentRoom(screen) { NameField(remember { TextFieldState(text) }, words("Nomi"), words("Tozalaş"), placeholder = "qidiruv", caption = false, interactionSource = source) }
    }
}

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun NameField() = Field("qidiruv")

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun NameFieldFocus() = Field("qidiruv", remember { Focused })

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun NameFieldEmpty() = Field("")

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun NameFieldLong() = Field("Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi")

/** The desk under a dialog's scrim, as the browser mixes it */
private fun BitikColors.dimmed() = if (isDark) Color(0xFF0B0F0E) else Color(0xFF949796)

/** The whole dialog, without its window. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun NameDialog() = Naming()

@Composable
private fun Naming(field: Modifier = Modifier, cancel: String = words("Bekor qiliş"), save: String = words("Saqlaş")) {
    val words = NameDialogWords(words("Tanlanganlarga qöşiş"), words("Nomi"), words("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi."), words("Tozalaş"), cancel, save)
    DialogOnScreen(words.title) { NameDialogContent(words, remember { TextFieldState("qidiruv") }, "qidiruv", {}, {}, field) }
}

/** The panel of a [TitledDialog][uz.bitik.design.components.TitledDialog] as the captures have it, with the room of its shadow around it. */
@Composable
internal fun DialogOnScreen(title: String, content: @Composable () -> Unit) = QuestionOnScreen { DialogPanel(title, Modifier.requiredWidth(panelWidth()), screenWidth(), content) }

/** The same for a [panel] that is no [DialogPanel]. */
@Composable
internal fun QuestionOnScreen(panel: @Composable () -> Unit) {
    // `.dlg`: 360 dp at most, 16 dp from the edges of the screen; in the middle of it, and the capture is cut off where the screen ends
    val screen = screenWidth()
    val wide = panelWidth()
    // the part of a pixel in the middle goes to the left: 55.5 px on both sides are 56 and 55, not 55 and 55, which is a narrower screen
    val density = stageDensity()
    val left = (((screen - wide).value * density / 2 * 64).roundToInt() / 64f).roundToInt() / density
    val room = shadowRoom(BitikShadows.dialog)
    Stage({ dimmed() }, room = PaddingValues(left.dp, room.calculateTopPadding(), screen - wide - left.dp, room.calculateBottomPadding())) {
        panel()
    }
}

/** The whole sheet, without its window. */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ActionSheet() = Stage({ dimmed() }, room = shadowRoom(BitikShadows.dialog).let { PaddingValues(8.dp, it.calculateTopPadding(), 8.dp, it.calculateBottomPadding()) }) {
    ActionSheetPanel("Shartnoma.docx", Modifier.requiredWidth(screenWidth() - 16.dp)) {
        SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {})
        SheetRow(BitikIcons.StarFilled, words("Tanlanganlardan olib taşlaş"), {})
        SheetRow(BitikIcons.Trash, words("Röyxatdan öçiriş"), {}, danger = true)
        SheetRow(BitikIcons.X, words("Bekor qiliş"), {})
    }
}

/** `.s-card` with three rows of 52 dp: 409.5 px, not three times 137 */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SettingsCardRows() = Stage({ desk }, gutter = 16.dp) {
    SettingsCard {
        SettingsRow(BitikIcons.SettingsPrivacy, words("Maxfiylik siyosati"), {})
        SettingsRow(BitikIcons.SettingsLicenses, words("Litsenziyalar"), {})
        SettingsRow(BitikIcons.SettingsDiagnostics, words("Diagnostika"), {}, divider = false)
    }
}

// ---------- the ring of `:focus-visible` ----------

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun SettingsRowFocus() = Stage({ desk }, gutter = 16.dp) {
    WithKeys { focused -> SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, words("Ilova tili"), {}, focused, value = Lang.UZ.label, flag = BitikFlags.Uz, divider = false) } }
}

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun SwitchRowFocus() = Stage({ chrome }, gutter = 16.dp) {
    WithKeys { focused -> SwitchRow(words("Ekran öçmasin"), false, {}, focused, hint = words("Hujjat oçiq turganda")) }
}

/** From the field three steps on: the button to clear it, "Bekor qiliş", "Saqlaş". */
@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun NameDialogKeys() {
    val field = remember { FocusRequester() }
    CompositionLocalProvider(LocalInputModeManager provides Keys) {
        val focus = LocalFocusManager.current
        Naming(Modifier.focusRequester(field).onGloballyPositioned { field.requestFocus(); repeat(3) { focus.moveFocus(FocusDirection.Next) } })
    }
}

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun BtnPrimaryFocus() = Stage({ chrome }, room = RingRoom) { WithKeys { PrimaryButton(words("Saqlaş"), {}, it.dialogButton()) } }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun SheetRowFocus() = Stage({ chrome }, gutter = 16.dp, room = RingRoom) { WithKeys { SheetRow(BitikIcons.Tag, words("Nomini özgartiriş"), {}, it) } }

// ---------- a line that ends at a hyphen: texts of targets.js (HYPHEN), the app has none here that needs two lines ----------

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ToastHyphen() = ToastOnScreen { BitikToast("Hisobotlarning 2026-yil uçun nusxasi topilmadi. Uni qaytadan oçing.") }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SheetRowHyphen() = InSheet { SheetRow(BitikIcons.Tag, "Tanlangan hujjatdan yagona 2026-yil uçun yakuniy nusxa oliş", {}) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun SwitchRowHyphen() = Stage({ chrome }, gutter = 16.dp) {
    SwitchRow("Tanlangan hisobotingizni 2026-yil böyiça körsatiş", false, {}, hint = "Bu hujjatlarning röyxatida ham 2026-yil uçun saqlangan nusxalar")
}

/** Both buttons: how they share the width follows from where their texts may break. */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun NameDialogHyphen() = Naming(cancel = "Bekor qiliş, 2026-yil qolsin", save = "Saqlaş, 2026-yil uçun")
