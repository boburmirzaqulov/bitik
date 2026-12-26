package uz.bitik.home.language

import androidx.compose.runtime.Immutable
import uz.bitik.i18n.Lang

/**
 * The first thing a new user sees: which language Bitik is to speak. [lang] is the one chosen so far, at first the phone's, and the words of the window
 * itself are in it. Not [ready]: the store has not been read yet, and with it whether there is anything to ask; there is only the page's colour until then.
 */
@Immutable
data class LanguageState(val lang: Lang, val ready: Boolean = true)

sealed interface LanguageEvent {
    /** Another one is to be chosen; nothing is stored yet. */
    data class Picked(val lang: Lang) : LanguageEvent
    /** The button: [LanguageState.lang] it is. It may be tapped twice; the model takes the first. */
    data object Continue : LanguageEvent
}
