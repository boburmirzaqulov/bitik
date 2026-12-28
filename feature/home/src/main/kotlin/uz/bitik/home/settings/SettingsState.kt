package uz.bitik.home.settings

import androidx.compose.runtime.Immutable
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

/** All that Settings show. As with [HomeState][uz.bitik.home.HomeState]: the screen knows nothing else and says what the user does as a [SettingsEvent]. */
@Immutable
data class SettingsState(
    val lang: Lang,
    val theme: ThemeChoice = ThemeChoice.System,
    /** "Yozuv kattaligi": the choice and what it comes to; the whole app is drawn by it (HomeView). null: not known, and no row (the pictures beside the web's Settings, which have none). */
    val text: TextSetting? = null,
    /** "Tungi öqiş": a document's page is dimmed in the dark theme. */
    val nightReading: Boolean = false,
    val keepAwake: Boolean = false,
    /** "Fayl körinişlari": small pictures of favourites and photos. */
    val filePictures: Boolean = true,
    /** The app's version name. */
    val version: String,
    val window: SettingsWindow? = null,
)

/** [code] is what is stored under `bitik.theme` (web/theme.js). */
enum class ThemeChoice(val code: String) { System("system"), Light("light"), Dark("dark") }

/** What lies over Settings; one at a time. */
@Immutable
sealed interface SettingsWindow {
    data object Languages : SettingsWindow
    data object TextSizes : SettingsWindow

    /** [store] is null until the store has answered: there is no row for it then. [oldHome]: it offers the old home page. */
    data class Diagnosis(val about: Diagnostics, val store: StoreCheck? = null, val oldHome: Boolean = false) : SettingsWindow {
        /** All that the sheet says, for "Nusxalaş". */
        fun copied(lang: Lang): String = about.text + if (store == null) "" else "\n\n" + store.line(lang)
    }
}

/** What the user did in Settings. What leads away from it ([Back], [PrivacyPolicy], [Licences], [OldHome]) is taken once by the view model, as in [HomeEvent][uz.bitik.home.HomeEvent]; all else may come twice and means the same. */
sealed interface SettingsEvent {
    data object Back : SettingsEvent
    /** The language row: [SettingsWindow.Languages]. */
    data object Languages : SettingsEvent
    /** Also the one that is chosen already; the menu goes in any case. */
    data class LanguagePicked(val lang: Lang) : SettingsEvent
    /** The row of the text size: [SettingsWindow.TextSizes]. */
    data object TextSizes : SettingsEvent
    /** Shows at once, and the menu stays, so that one size after the other can be looked at: at 200 % the way back is still under the finger. */
    data class TextSizePicked(val choice: TextChoice) : SettingsEvent
    data class ThemePicked(val theme: ThemeChoice) : SettingsEvent
    data class NightReading(val on: Boolean) : SettingsEvent
    data class KeepAwake(val on: Boolean) : SettingsEvent
    data class FilePictures(val on: Boolean) : SettingsEvent
    /** A page outside of the app: it is asked first whether to open it, as for every link. */
    data object PrivacyPolicy : SettingsEvent
    /** `licenses.html`, which stays a web page; Back comes back to Settings. */
    data object Licences : SettingsEvent
    /** The Diagnostika row: [SettingsWindow.Diagnosis]. */
    data object Diagnosis : SettingsEvent
    /** [text] goes to the clipboard, and nowhere else. */
    data class CopyDiagnosis(val text: String) : SettingsEvent          // answered with a toast, "Nusxa olindi" or "Nusxa olib bölmadi", as clearing is with "Jurnal tozalandi"
    data object ClearJournals : SettingsEvent
    /** "Eski boş sahifa" in the Diagnostika sheet: a way back for whoever the new home page fails, for one version. */
    data object OldHome : SettingsEvent
    data object WindowClosed : SettingsEvent
}
