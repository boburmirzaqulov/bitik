package uz.bitik.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.FileCardOnDesk
import uz.bitik.design.components.MediaCardOnDesk
import uz.bitik.design.components.of
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.CardButton
import uz.bitik.rules.viewer.ShownCard
import uz.bitik.rules.viewer.Viewer

/**
 * What stands in the document's place when the file cannot be shown, or when another screen plays it: over the page, which has the same card at the same place, and under the bars. It covers
 * all of the page, so nobody sees which of the two is in front, nor when one comes or goes.
 *
 * It is drawn from [card] alone, which may be of the document before: whoever shows it waits until the page has drawn what comes. Its taps are of its own document, and nothing comes of a late one.
 *
 * @param isFull the bars are away, and the card begins where they were
 * @param focusAsked goes up each time the keys are to be the document's: + and −, Ctrl+F, Escape. No button has the focus then, or Enter would press one that nobody has chosen
 * @param room knows where the bar above ends
 */
@Composable
fun ViewerCard(
    card: ShownCard?, isFull: Boolean, lang: Lang, viewer: Viewer<*>, modifier: Modifier = Modifier, insets: WindowInsets = NO_ROOM, focusAsked: Int = 0, room: BarRoom? = null,
) = Box(modifier.fillMaxSize().windowInsetsPadding(insets).documentKeys(viewer).holdsTheKeys(focusAsked)) {
    if (card == null) return@Box
    // by the document: the next card begins at its top
    key(card.d) {
        fun tap(button: CardButton) = viewer.tap(card.d, button)
        val beside = { viewer.tapped(card.d) }
        val from = if (isFull) 0f else room?.end ?: 0f
        if (card.isMedia) MediaCardOnDesk(card.name, textOf(card, lang), lang.say("Ijro etiş"), { tap(CardButton.PLAY) }, beside, from = from)
        else FileCardOnDesk(card.tag, BitikTheme.colors.files.of(card.family.look).accent, card.name, textOf(card, lang), actionsOf(card, lang, ::tap), beside, from = from)
    }
}

/**
 * The focus is here and in no button, as it is in a page that nobody has touched. Tab goes on from here to the first button. Once left it is no stop any more, neither from the bar above nor
 * back from the first button, until it is [asked] for again. `focusTarget` and not `focusable`: that one tells a screen reader that there is a thing to stop at.
 */
@Composable
private fun Modifier.holdsTheKeys(asked: Int): Modifier {
    val here = remember { FocusRequester() }
    var isHeld by remember { mutableStateOf(false) }
    LaunchedEffect(asked) { if (asked > 0) { isHeld = true; here.requestFocus() } }
    return focusRequester(here).focusProperties { canFocus = isHeld }.onFocusChanged { if (!it.isFocused) isHeld = false }
        .onKeyEvent { it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.DirectionCenter }.focusTarget()          // the buttons take theirs before this
}
