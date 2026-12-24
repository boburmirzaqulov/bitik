package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.coroutines.flow.flowOf
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.BitikToast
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

/** The screen's edge and the dialog's padding; the dialog is never wider than 360 dp. There it starts at half a pixel, which leaves its field 850 px, not 850.5 (44.1). */
@Composable
private fun Field(text: String, source: MutableInteractionSource = remember { MutableInteractionSource() }) = Stage({ it.chrome }, gutter = if (LocalConfiguration.current.screenWidthDp < 392) 34.dp else 44.1.dp) {
    NameField(remember { TextFieldState(text) }, word("Nomi"), word("Tozalaş"), placeholder = "qidiruv", caption = false, interactionSource = source)
}

@PreviewTest @Parity360 @Parity412
@Composable
fun NameField() = Field("qidiruv")

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldFocus() = Field("qidiruv", remember { Focused })

private object Focused : MutableInteractionSource {
    override val interactions = flowOf(FocusInteraction.Focus())
    override suspend fun emit(interaction: Interaction) {}
    override fun tryEmit(interaction: Interaction) = true
}

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldEmpty() = Field("")

@PreviewTest @Parity360 @Parity412
@Composable
fun NameFieldLong() = Field("Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi")
