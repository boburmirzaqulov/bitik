package uz.bitik.home

import android.content.Context
import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.home.language.LanguageEvent
import uz.bitik.home.language.LanguageScreen
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/** Whether a document is on its way to the page behind this view. */
enum class Opening { No, /** Tapped: the home page stays for a moment, usually long enough, but takes no other tap. */ Tapped, /** There was no home page before it, and none is to be seen. */ Covered }

/**
 * The native pages as one view, for an activity that is written without Compose (its module does not have the compiler: see StartTest there). It leaves room
 * for no bars and no keyboard: whoever places the view does that, for the WebView beside it too.
 */
class HomeView(context: Context, model: HomeModel) {
    val opening = MutableStateFlow(Opening.No)
    val view: View = ComposeView(context).apply { setContent { Pages(model, opening.collectAsState().value) } }

    companion object {
        /** The colour of the pages, for the bars. */
        fun colour(dark: Boolean): Int = (if (dark) BitikColors.Dark else BitikColors.Light).desk.toArgb()
    }
}

private val NO_ROOM = WindowInsets(0, 0, 0, 0)

@Composable
private fun Pages(model: HomeModel, opening: Opening) = AppPages(model.state.collectAsState().value, opening, model::on, model::on, model::on, model::on)

/** Whatever of [state] is on the screen, in the colours and the text size that were chosen. Apart from [HomeView] only for the gallery, which has no model but taps it. */
@Composable
fun AppPages(state: AppState, opening: Opening, onHome: (HomeEvent) -> Unit, onSettings: (SettingsEvent) -> Unit, onLanguage: (LanguageEvent) -> Unit, onToast: (ToastEvent) -> Unit) {
    val dark = when (state.settings.theme) { ThemeChoice.System -> isSystemInDarkTheme(); ThemeChoice.Light -> false; ThemeChoice.Dark -> true }
    val place = remember { HomePlace() }          // out here: it outlives the page, which goes for Settings and for a document
    val scroll = remember(state.inSettings) { ScrollState(0) }          // for the licences
    var covered by remember { mutableStateOf(false) }
    LaunchedEffect(opening) { covered = if (opening == Opening.Tapped) { delay(SOON_MS); true } else false }
    BitikTheme(dark, state.settings.text?.used ?: LocalDensity.current.fontScale) {
        AppToasts(state.toast, onToast, insets = NO_ROOM) {
            val language = state.language
            when {
                opening == Opening.Covered || covered && opening == Opening.Tapped -> OpeningPage(state.home.lang)
                language != null -> LanguageScreen(language, onLanguage, insets = NO_ROOM)
                state.inSettings -> SettingsScreen(state.settings, onSettings, insets = NO_ROOM, scroll = scroll)
                else -> HomeScreen(state.home, onHome, insets = NO_ROOM, place = place)
            }
            if (opening != Opening.No) Box(Modifier.fillMaxSize().pointerInput(Unit) { })          // what is under it is not touched
        }
    }
}

/** What the page itself shows while it reads a file: `.loading` of web/index.html. */
@Composable
private fun OpeningPage(lang: Lang) {
    val colors = BitikTheme.colors
    Box(Modifier.fillMaxSize().background(colors.desk), Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)))
            Box(Modifier.size(28.dp).drawBehind {
                val line = 3.dp.toPx()
                val at = Offset(line / 2, line / 2)
                val inner = Size(size.width - line, size.height - line)
                drawArc(colors.line, 0f, 360f, false, at, inner, style = Stroke(line))
                drawArc(colors.accent, turn - 135f, 90f, false, at, inner, style = Stroke(line))
            })
            BitikText(Words.t("Oçilmoqda…", lang), BitikTheme.type.body, color = colors.muted)
        }
    }
}

/** Shorter than that nobody has to be told that a file is being opened. */
private const val SOON_MS = 400L
