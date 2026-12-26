package uz.bitik.gallery.parity

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import java.util.Calendar
import java.util.TimeZone
import uz.bitik.design.components.SettingsChoice
import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.JournalEntry
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.home.settings.StoreCheck
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang

// Settings as a whole, and what lies over them, with the phone and the errors of tests/parity/targets.js (DIAGNOSIS).

private val TASHKENT: TimeZone = TimeZone.getTimeZone("Asia/Tashkent")
private fun at(day: Int, hour: Int, minute: Int, second: Int = 0): Long = Calendar.getInstance(TASHKENT).run { clear(); set(2026, Calendar.MARCH, day, hour, minute, second); timeInMillis }

internal val HEALTHY = Diagnostics(
    Diagnostics.AppAndPhone("3.14.0", 57, "15", 35, "Google", "Pixel 8", "com.google.android.webview", "143.0.7499.34", "uz-UZ"),
    Diagnostics.Look(Lang.UZ, 412, 892, 2.625f, false, ThemeChoice.System, 1f, 1f), at(12, 15, 30), TASHKENT,
)
internal val WITH_ERRORS = HEALTHY.copy(
    page = listOf(
        JournalEntry(at(11, 9, 12, 30), page = "index", where = "window", kind = "error", version = "3.14.0"),
        JournalEntry(
            at(12, 14, 6, 40), at(12, 15, 29, 59), 12, "index", "pdf.open", "caught", "pdf .pdf <100 KB", "3.14.0", "TypeError", "undefined is not a function (reading getPage)",
            "at openDocument (index.html:2210:14)\nat async pdfjs/pdf.min.js:1:104822",
        ),
    ),
    android = listOf(JournalEntry(at(10, 18, 0, 5), null, 1, "MainActivity", "renderer", "crash", "docx .docx 100 KB-1 MB", "3.13.0", "RenderProcessGone", "didCrash=false", "at uz.bitik.muharrir.MainActivity.open(MainActivity.java:469)")),
)

/** What the page counts with the lists of targets.js: they are the same in the store's two files. */
internal val IN_STEP = StoreCheck.Counts(count(3), count(5), count(0), count(1), differ = 0, failures = 0)
private fun count(n: Int) = StoreCheck.Count(n, n)

/** Settings in the preview's language, as they are when nobody has changed any. */
@Composable
internal fun settings(window: SettingsWindow? = null) = SettingsState(checkNotNull(Lang.ofCode(parityLang())), version = "3.14.0", window = window)

@Composable
private fun SettingsPage(state: SettingsState, scroll: ScrollState = rememberScrollState()) = Screen { SettingsScreen(state, {}, insets = WindowInsets(0), scroll = scroll) }

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenSettings() = SettingsPage(settings())

/** Scrolled to its end: more pixels than there are. */
@PreviewTest @ParityScreen
@Composable
fun ScreenSettingsEnd() = SettingsPage(settings(), rememberScrollState(99_999))

@PreviewTest @ParityScreen
@Composable
fun ScreenLanguage() = SettingsPage(settings(SettingsWindow.Languages))

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenDiagnostics() = SettingsPage(settings(SettingsWindow.Diagnosis(WITH_ERRORS, IN_STEP, oldHome = true)))

@PreviewTest @ParityScreen
@Composable
fun ScreenDiagnosticsClean() = SettingsPage(settings(SettingsWindow.Diagnosis(HEALTHY, IN_STEP, oldHome = true)))

@PreviewTest @Parity360 @Parity412 @ParityScreenLanguages @ParityLargeText @ParityPhone
@Composable
fun SettingsChoice() = Stage({ desk }, gutter = 16.dp) { SettingsChoice(words("Körinişi"), listOf(words("Tizimga mos"), words("Yoruğ"), words("Tungi")), 0, {}) }
