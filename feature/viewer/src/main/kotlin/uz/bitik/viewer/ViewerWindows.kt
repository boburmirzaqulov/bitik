package uz.bitik.viewer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import uz.bitik.design.components.FactsDialog
import uz.bitik.design.components.MenuSheet
import uz.bitik.design.components.NameDialog
import uz.bitik.design.components.PageDialog
import uz.bitik.design.components.QuestionDialog
import uz.bitik.i18n.Lang
import uz.bitik.rules.baseName
import uz.bitik.rules.viewer.Ask
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerFacts
import uz.bitik.rules.viewer.ViewerState
import uz.bitik.rules.viewer.Window

/** "Fayl haqida" is asked of the page, which may be laying out a long document: longer than this nobody waits for a window. */
private const val ABOUT_MS = 1000L

/**
 * The one window that lies over the document, [ViewerState.window], if there is one. Each belongs to its document: when another one is there, or none, it is gone at once, also a menu that
 * is still sliding out.
 */
@Composable
internal fun ViewerWindows(state: ViewerState, lang: Lang, viewer: Viewer<*>) {
    val facts = state.facts ?: return
    key(state.d) {
        MenuSheet(state.window == Window.Menu, lang.say("Hujjat menyusi"), menuOf(state, lang, viewer::tap), { viewer.close(Window.Menu) })
        when (val window = state.window) {
            Window.GoToPage -> PageDialog(pageWords(facts.pages, lang), state.page.no, facts.pages, { viewer.close(window) }, viewer::goTo)
            is Window.Name -> Name(window, facts, lang, viewer)
            is Window.About -> About(window, facts, lang, viewer)
            // by its number: a finger that came down on one question must not come up on the next
            is Window.Question -> key(window.ask.no) {
                val (words, first) = questionOf(window.ask.about, lang)
                fun answer(answer: Ask.Answer) = viewer.answer(window.ask.no, answer)
                QuestionDialog(words, { answer(first) }, { answer(Ask.Answer.DROP) }, { answer(Ask.Answer.KEEP) })
            }
            Window.Menu, null -> {}
        }
    }
}

/** askFavName() of web/index.html; the page makes a name of what was typed, "" is the file's own. */
@Composable
private fun Name(window: Window.Name, facts: ViewerFacts, lang: Lang, viewer: Viewer<*>) {
    val own = baseName(facts.name)
    NameDialog(nameWords(window.adds, lang), remember { TextFieldState(facts.title.ifEmpty { own }) }, own, window.adds, { viewer.close(window) }, viewer::name)
}

@Composable
private fun About(window: Window.About, facts: ViewerFacts, lang: Lang, viewer: Viewer<*>) {
    if (window.rows == null && !window.isLate) LaunchedEffect(Unit) { delay(ABOUT_MS); viewer.aboutIsLate() }
    FactsDialog(lang.say("Fayl haqida"), aboutOf(window, facts, lang) ?: return, lang.say("Yopiş"), { viewer.close(window) })
}
