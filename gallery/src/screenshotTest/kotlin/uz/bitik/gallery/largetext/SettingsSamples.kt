package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.DiagnosticsDialog
import uz.bitik.design.components.DiagnosticsWords
import uz.bitik.design.components.ForPreviews
import uz.bitik.design.components.LanguageChoice
import uz.bitik.design.components.LanguageMenu
import uz.bitik.design.components.MenuAnchor
import uz.bitik.design.icons.BitikFlags
import uz.bitik.gallery.parity.HEALTHY
import uz.bitik.gallery.parity.IN_STEP
import uz.bitik.gallery.parity.WITH_ERRORS
import uz.bitik.gallery.parity.parityLang
import uz.bitik.gallery.parity.settings
import uz.bitik.home.language.LanguageScreen
import uz.bitik.home.language.LanguageState
import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.JournalEntry
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextSetting

// Settings and, without the page under them, what lies over it: the check would find every word of the page under the sheet. Higher than a phone
// where all of a thing is to be looked at, for what scrolls is cut by its edge, and once as low as a phone on its side: the journal gives way to the buttons then.

@Composable
private fun Page(state: SettingsState, height: Dp = 1600.dp) = InPlace(height) { SettingsScreen(state, {}, insets = WindowInsets()) }

@OptIn(ForPreviews::class)
@Composable
private fun InPlace(height: Dp, content: @Composable () -> Unit) = Box(Modifier.height(height)) { CompositionLocalProvider(LocalDialogsInPlace provides true, content = content) }

@Composable
private fun Sheet(say: Say, about: Diagnostics, height: Dp) = InPlace(height) {
    val words = DiagnosticsWords(say("Diagnostika"), say("Bu matn heç qayerga özi yuborilmaydi va unda fayl nomlari yoki hujjat matni yöq."), say("Hozirça heç qanday xato yozilmagan."), say("Nusxalaş"), say("Tozalaş"), say("Eski boş sahifa"), say("Yopiş"))
    DiagnosticsDialog(words, about.parts, IN_STEP.line(checkNotNull(Lang.ofCode(parityLang()))), about.noErrors, {}, {}, {}, {})
}

internal val SETTINGS_SAMPLES = listOf(
    Sample("SettingsScreen", whole = true) { Page(settings()) },
    // with the row that the web has not, and the longest value it has at this size: "as on the phone", and from what per cent on
    Sample("SettingsScreen, text size", whole = true) { Page(settings().copy(text = TextSetting(LocalDensity.current.fontScale))) },
    Sample("LanguageScreen", whole = true) { InPlace(1000.dp) { LanguageScreen(LanguageState(checkNotNull(Lang.ofCode(parityLang()))), {}, insets = WindowInsets()) } },
    Sample("LanguageMenu", whole = true) { say -> InPlace(800.dp) { LanguageMenu(say("Ilova tili"), Lang.entries.map { LanguageChoice(it.label, BitikFlags.Uz) }, 3, {}, {}, remember { MenuAnchor() }) } },
    Sample("LanguageMenu of text sizes", whole = true) { say -> InPlace(800.dp) { LanguageMenu(say("Yozuv kattaligi"), listOf(say("Telefondagidek") + " · 130%", "100%", "200%").map { LanguageChoice(it, null) }, 0, {}, {}, remember { MenuAnchor() }) } },
    Sample("DiagnosticsDialog", whole = true) { say -> Sheet(say, HEALTHY, 2400.dp) },
    Sample("DiagnosticsDialog on a low screen", whole = true) { say -> Sheet(say, WITH_ERRORS, 320.dp) },
)

/** A journal that something has gone wrong with: words without an end, letters without a width. */
@Composable
internal fun OddSettings() = Page(settings(SettingsWindow.Diagnosis(WITH_ERRORS.copy(page = listOf(JournalEntry(0, page = ENDLESS_NAME, error = UNSEEN.repeat(2_000), message = "\uD83D\n\n", stack = ENDLESS_NAME))), null)))
