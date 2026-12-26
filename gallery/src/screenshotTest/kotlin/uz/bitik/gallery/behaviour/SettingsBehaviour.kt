package uz.bitik.gallery.behaviour

import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.ForPreviews
import uz.bitik.gallery.largetext.Unseen
import uz.bitik.gallery.parity.IN_STEP
import uz.bitik.gallery.parity.WITH_ERRORS
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

/** What is tapped in Settings and over it, and what the screen says then: as [HomeBehaves]. */
@OptIn(ForPreviews::class)
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun SettingsBehave() {
    val view = LocalView.current
    Unseen({
        val wrong = ArrayList<String>()
        var state by mutableStateOf(SettingsState(Lang.UZ, version = "1"))
        val events = ArrayList<SettingsEvent>()
        Living(view, 945, 2100) { BitikTheme(dark = false) { CompositionLocalProvider(LocalDialogsInPlace provides true) { SettingsScreen(state, { events += it }, insets = WindowInsets(0)) } } }.use {
            fun says(what: String, vararg right: SettingsEvent, act: () -> Unit) { events.clear(); act(); run(32); if (events != right.toList()) wrong += "$what: $events" }
            says("the language row", SettingsEvent.Languages) { tap(place("Ilova tili")!!.center) }
            for (caption in listOf("Sozlamalar", "Körinişi", "Ilova haqida")) if (find(caption).none { SemanticsProperties.Heading in it.config }) wrong += "«$caption» is no heading"
            says("Orqaga", SettingsEvent.Back) { tap(place("Orqaga")!!.center) }
            says("Tungi öqiş", SettingsEvent.NightReading(true)) { tap(place("Tungi öqiş")!!.center) }
            says("Ekran öçmasin", SettingsEvent.KeepAwake(true)) { tap(place("Ekran öçmasin")!!.center) }
            says("Fayl körinişlari", SettingsEvent.FilePictures(false)) { tap(place("Fayl körinişlari")!!.center) }
            says("Maxfiylik siyosati", SettingsEvent.PrivacyPolicy) { tap(place("Maxfiylik siyosati")!!.center) }
            says("Litsenziyalar", SettingsEvent.Licences) { tap(place("Litsenziyalar")!!.center) }
            says("Diagnostika", SettingsEvent.Diagnosis) { tap(place("Diagnostika")!!.center) }
            says("a theme", SettingsEvent.ThemePicked(ThemeChoice.Dark)) { tap(place("Tungi")!!.center) }
            state = state.copy(window = SettingsWindow.Languages); run(48)
            val english = find(Lang.EN.label)
            if (english.size != 1) wrong += "the menu has ${english.size} rows for ${Lang.EN.label}"
            else says("a language", SettingsEvent.LanguagePicked(Lang.EN)) { tap(place(Lang.EN.label)!!.center) }
            says("beside the menu", SettingsEvent.WindowClosed) { tap(Offset(40f, 1900f)) }
            val sheet = SettingsWindow.Diagnosis(WITH_ERRORS, IN_STEP, oldHome = true)
            state = state.copy(window = sheet); run(48)
            says("Nusxalaş", SettingsEvent.CopyDiagnosis(sheet.about.text + "\n\n" + IN_STEP.line(Lang.UZ))) { tap(place("Nusxalaş")!!.center) }
            says("Tozalaş", SettingsEvent.ClearJournals) { tap(place("Tozalaş")!!.center) }
            says("Eski boş sahifa", SettingsEvent.OldHome) { tap(place("Eski boş sahifa")!!.center) }
            says("Yopiş", SettingsEvent.WindowClosed) { tap(place("Yopiş")!!.center) }
            state = state.copy(window = SettingsWindow.Diagnosis(WITH_ERRORS, IN_STEP)); run(48)
            if (place("Yopiş") == null || place("Eski boş sahifa") != null) wrong += "the old home page is offered where there is none"
        }
        wrong += sizes(view)
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("SettingsBehave: $it") } }
    }) {}
}

/**
 * "Yozuv kattaligi" on a small phone, joined to the theme as the app does it (HomeView): a size shows at once, in the menu too, which stays; and from the
 * largest one the way back is there without scrolling for it.
 */
@OptIn(ForPreviews::class)
private fun sizes(view: View): List<String> {
    val wrong = ArrayList<String>()
    var state by mutableStateOf(SettingsState(Lang.UZ, version = "1"))
    fun on(event: SettingsEvent) { state = when (event) {
        SettingsEvent.TextSizes -> state.copy(window = SettingsWindow.TextSizes); SettingsEvent.WindowClosed -> state.copy(window = null)
        is SettingsEvent.TextSizePicked -> state.copy(text = state.text!!.copy(choice = event.choice)); else -> { wrong += "nobody did $event"; state }
    } }
    val high = 1491          // 568 dp
    // As in a preview, so that the theme does not ask this "phone" for its sizes: the renderer makes no context of another font size, and says that text is never larger
    Living(view, 840, high) { CompositionLocalProvider(LocalInspectionMode provides true, LocalDialogsInPlace provides true) { BitikTheme(dark = false, state.text?.used ?: 1f) { SettingsScreen(state, ::on, insets = WindowInsets(0)) } } }.use {
        fun reach(text: String) = place(text)?.takeIf { it.top >= 0 && it.bottom <= high }
        if (find("Yozuv kattaligi").isNotEmpty()) wrong += "a row for the text size where the size is not known"
        state = state.copy(text = TextSetting(1f)); run(48)
        val title = place("Ilova tili")!!.height
        if (find("Telefondagidek").size != 1 || find("Telefondagidek · 100%").isNotEmpty()) wrong += "as on the phone, at 100 %, the row says ${texts()}"
        state = state.copy(text = TextSetting(1.5f)); run(48)
        if (find("Telefondagidek · 150%").size != 1) wrong += "as on the phone, at 150 %, the row says ${texts()}"
        state = state.copy(text = TextSetting(1f)); run(48)
        tap(place("Yozuv kattaligi")!!.center); run(48)
        val missing = TextChoice.entries.filter { it.percent != null && find("${it.percent}%").isEmpty() }
        if (missing.isNotEmpty()) wrong += "the menu has no $missing"
        fun choose(what: String, right: TextChoice) {
            val at = reach(what); if (at == null) { wrong += "«$what» is out of reach at ${state.text}"; return }
            tap(at.center); run(48)
            if (state.text?.choice != right || state.window != SettingsWindow.TextSizes) wrong += "«$what» made it ${state.text}, over it ${state.window}"
        }
        val row = place("130%")!!.height
        choose("200%", TextChoice.P200)
        if (place("Ilova tili")!!.height < title * 1.3f || place("130%")!!.height < row * 1.3f) wrong += "at 200 % the page's text is ${place("Ilova tili")!!.height} px high, not much more than $title; in the menu ${place("130%")!!.height}, not much more than $row"
        choose("100%", TextChoice.P100)
        if (place("Ilova tili")!!.height != title) wrong += "back at 100 % the text is not as it was"
        choose("200%", TextChoice.P200); choose("Telefondagidek", TextChoice.Phone)
        tap(Offset(20f, high - 20f)); run(48)
        if (state.window != null) wrong += "beside the menu: it stays"
    }
    return wrong
}
