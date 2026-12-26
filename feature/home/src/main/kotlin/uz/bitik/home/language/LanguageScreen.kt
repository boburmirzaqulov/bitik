package uz.bitik.home.language

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filter
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.LanguageCard
import uz.bitik.design.components.PrimaryButton
import uz.bitik.home.settings.LANGUAGES
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/**
 * The first window of a new user: a title, the five languages as the menu of Settings has them, one button. It has no page on the web. In the middle of
 * the window; when that is too low, title and languages scroll, the chosen one into sight, and the button stays where it can be reached. It fills the window like [HomeScreen][uz.bitik.home.HomeScreen],
 * in whose place it stands. Back is not its business: whoever shows it leaves the app.
 */
@Composable
fun LanguageScreen(state: LanguageState, onEvent: (LanguageEvent) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.safeDrawing) {
    val say by rememberUpdatedState(onEvent)
    val title = Words.t("Ilova tili", state.lang)
    Box(modifier.fillMaxSize().background(BitikTheme.colors.desk).windowInsetsPadding(insets), Alignment.Center) {
        if (state.ready) Column(
            Modifier.widthIn(max = WIDTH).semantics { paneTitle = title }.padding(horizontal = BitikDimens.gutter, vertical = BitikSpace.gap16), Arrangement.spacedBy(BitikSpace.gap20),
        ) {
            val chosen = remember { BringIntoViewRequester() }
            val scroll = rememberScrollState()
            // when it has a place, and when that is another one because the phone was turned; what the user scrolls to in between stays where it is
            LaunchedEffect(Unit) { snapshotFlow { scroll.viewportSize }.filter { it > 0 }.collect { chosen.bringIntoView() } }
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), Arrangement.spacedBy(BitikSpace.gap20)) {
                BitikText(title, BitikTheme.type.firstRunTitle, Modifier.fillMaxWidth().semantics { heading() })
                LanguageCard(LANGUAGES, state.lang.ordinal, { say(LanguageEvent.Picked(Lang.entries[it])) }, ofChosen = Modifier.bringIntoViewRequester(chosen))
            }
            PrimaryButton(Words.t("Davom etiş", state.lang), { say(LanguageEvent.Continue) }, Modifier.fillMaxWidth())
        }
    }
}

/** On a tablet the names and the button are not drawn apart. */
private val WIDTH = 440.dp
