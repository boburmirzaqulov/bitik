package uz.bitik.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.DiagnosticsDialog
import uz.bitik.design.components.DiagnosticsWords
import uz.bitik.design.components.LanguageChoice
import uz.bitik.design.components.LanguageMenu
import uz.bitik.design.components.LocalToasts
import uz.bitik.design.components.MenuAnchor
import uz.bitik.design.components.SettingsCaption
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SettingsChoice
import uz.bitik.design.components.SettingsPane
import uz.bitik.design.components.SettingsRow
import uz.bitik.design.components.SettingsVersion
import uz.bitik.design.components.SwitchRow
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/**
 * Settings with all that can lie over them: `#settings` of web/index.html, the language menu, the Diagnostika sheet, the toast. Drawn from
 * [state] alone, and answers with [onEvent]. Inside a `BitikTheme`, whose colours are [SettingsState.theme]'s; it fills the window.
 *
 * [insets]: as in [HomeScreen]. [scroll]: whoever takes the page away for another one (the licences) and wants to come back to the same place
 * keeps it; opened from the home page, it begins at its top.
 *
 * Back is not its business but for what lies over it: the menu and the sheet are windows of their own and say [SettingsEvent.WindowClosed].
 */
@Composable
fun SettingsScreen(state: SettingsState, onEvent: (SettingsEvent) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.safeDrawing, scroll: ScrollState = rememberScrollState()) {
    val say by rememberUpdatedState(onEvent)
    val lang = state.lang
    val toasts = remember { ToastState() }
    // Not in an effect: that comes a frame later, and the pictures of the previews have only one.
    remember(state.toast?.id) { state.toast.let { t -> if (t == null) toasts.hide() else toasts.show(t.text, t.action, t.ms, onGone = { say(SettingsEvent.ToastGone(t.id)) }) } }
    val anchor = remember { MenuAnchor() }

    CompositionLocalProvider(LocalToasts provides toasts) {
        Box(modifier.fillMaxSize().background(BitikTheme.colors.desk).windowInsetsPadding(insets)) {
            SettingsPane(Words.t("Sozlamalar", lang), Words.t("Orqaga", lang), { say(SettingsEvent.Back) }, anchor.onPage, scroll) { Cards(state, anchor) { say(it) } }
            ToastHost(toasts)
        }
        when (val window = state.window) {
            SettingsWindow.Languages -> LanguageMenu(
                Words.t("Ilova tili", lang), Lang.entries.map { LanguageChoice(it.label, it.flag) }, lang.ordinal, { say(SettingsEvent.LanguagePicked(Lang.entries[it])) }, { say(SettingsEvent.WindowClosed) }, anchor, insets,
            )
            is SettingsWindow.Diagnosis -> DiagnosticsDialog(
                DiagnosticsWords(
                    Words.t("Diagnostika", lang), Words.t("Bu matn heç qayerga özi yuborilmaydi va unda fayl nomlari yoki hujjat matni yöq.", lang), Words.t("Hozirça heç qanday xato yozilmagan.", lang),
                    Words.t("Nusxalaş", lang), Words.t("Tozalaş", lang), Words.t("Yopiş", lang),
                ),
                window.about.parts, window.store?.line(lang), window.about.noErrors,
                onCopy = { say(SettingsEvent.CopyDiagnosis(window.copied(lang))) }, onClear = { say(SettingsEvent.ClearJournals) }, onClose = { say(SettingsEvent.WindowClosed) },
            )
            null -> {}
        }
    }
}

@Composable
private fun Cards(state: SettingsState, anchor: MenuAnchor, say: (SettingsEvent) -> Unit) {
    val lang = state.lang
    SettingsCard { SettingsRow(BitikIcons.SettingsLanguage, Words.t("Ilova tili", lang), { say(SettingsEvent.Languages) }, value = lang.label, flag = lang.flag, divider = false, anchor = anchor) }
    val look = Words.t("Körinişi", lang)
    SettingsCaption(look)
    SettingsChoice(
        look, listOf(Words.t("Tizimga mos", lang), Words.t("Yoruğ", lang), Words.t("Tungi", lang)), state.theme.ordinal, { say(SettingsEvent.ThemePicked(ThemeChoice.entries[it])) },
        longestWord = if (lang == Lang.KAA) 5.2f else 4.2f,          // "Sistemaǵa"
    )
    SettingsCard {
        SwitchRow(Words.t("Tungi öqiş", lang), state.nightReading, { say(SettingsEvent.NightReading(it)) }, hint = Words.t("Qoronğida hujjat sahifasi xiralaşadi", lang))
        SwitchRow(Words.t("Ekran öçmasin", lang), state.keepAwake, { say(SettingsEvent.KeepAwake(it)) }, hint = Words.t("Hujjat oçiq turganda", lang))
        SwitchRow(Words.t("Fayl körinişlari", lang), state.filePictures, { say(SettingsEvent.FilePictures(it)) }, hint = Words.t("Tanlanganlar va rasmlarning kiçik surati", lang), divider = false)
    }
    SettingsCaption(Words.t("Ilova haqida", lang))
    SettingsCard {
        SettingsRow(BitikIcons.SettingsPrivacy, Words.t("Maxfiylik siyosati", lang), { say(SettingsEvent.PrivacyPolicy) })
        SettingsRow(BitikIcons.SettingsLicenses, Words.t("Litsenziyalar", lang), { say(SettingsEvent.Licences) })
        SettingsRow(BitikIcons.SettingsDiagnostics, Words.t("Diagnostika", lang), { say(SettingsEvent.Diagnosis) }, divider = false)
    }
    SettingsVersion("Bitik ${state.version} · ${Words.t("internetga ulanmaydi", lang)}")
}

/** The web's `LANGS`: one flag for both ways to write Uzbek. */
private val Lang.flag: BitikSvg get() = when (this) { Lang.UZ, Lang.UZC -> BitikFlags.Uz; Lang.KAA -> BitikFlags.Kk; Lang.RU -> BitikFlags.Ru; Lang.EN -> BitikFlags.Gb }
