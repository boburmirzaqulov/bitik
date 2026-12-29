package uz.bitik.muharrir

import uz.bitik.rules.viewer.ShownCard

/**
 * Which card stands over the page (PhoneViewer). The page has the same one at the same place and keeps it, so the native one may come whenever it is ready. But it goes only when the page has
 * drawn what comes instead ([whenDrawn], which calls once and not at once), or the page's old card would be seen for a moment. Until then it covers the page, and its buttons do nothing any more:
 * the rules know whose they are.
 */
internal class CardPlace(private val whenDrawn: (() -> Unit) -> Unit, private val show: (ShownCard?) -> Unit) {
    /** The one on the screen. */
    var card: ShownCard? = null
        private set
    private var no = 0L
    /** What the page is waited for with; 0: it is not. An answer to an older question takes no later card away, and asking again while one is under way would only put it off. */
    private var waits = 0L

    /** [isHidden]: something lies over all of it, or the page has drawn itself already. */
    fun put(next: ShownCard?, isHidden: Boolean) {
        if (next == null && card != null && !isHidden) {
            if (waits != 0L) return
            val mine = ++no
            waits = mine
            whenDrawn { if (waits == mine) set(null) }
        } else set(next)
    }

    private fun set(next: ShownCard?) { waits = 0; card = next; show(next) }
}
