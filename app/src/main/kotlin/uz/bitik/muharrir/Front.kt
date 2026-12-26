package uz.bitik.muharrir

/**
 * What is in front on a screen that has a native home page: that, or the WebView. The two know nothing of each other and speak at different times: a page
 * may still be loading, answer late, or be gone. Every such order ends here, and there is no Android in it, so all of them can be tried (FrontTest).
 * On the main thread only.
 *
 * The rule: the page is in front while it shows what somebody asked for. A page without a document is the home page, and that is native.
 */
internal class Front(private val stage: Stage) {
    interface Stage {
        /** The native pages. */
        fun home()
        /** Something was asked for that the page does not show yet. [cover]: at once, there was no home page before it. */
        fun opening(cover: Boolean)
        /** The page, once it is drawn. */
        fun page()
        /** The page shows what nobody wants any more: it is to be without a document again. */
        fun clear()
    }

    enum class At { HOME, OPENING, PAGE }

    var at = At.HOME
        private set
    /** A page of the app itself, not a document, is on its way: the editor, the licences. */
    private var other = false

    /** A document is asked for. */
    fun document(cover: Boolean = false) = ask(false, cover)

    /** The editor or the licences are asked for. */
    fun other() = ask(true, false)

    private fun ask(other: Boolean, cover: Boolean) {
        this.other = other
        at = At.OPENING
        stage.opening(cover)
    }

    /** The WebView begins a page. [index]: the one that shows documents. */
    fun started(index: Boolean) {
        when {
            !index -> shown()
            at == At.PAGE -> home()          // back from the editor or the licences
            // OPENING: the page that is to show the document, or one that was still loading when the editor was asked for
        }
    }

    /** The page shows a document, or is one of the others. */
    fun shown() {
        if (at == At.HOME) { stage.clear(); return }          // Back was quicker
        val was = at
        at = At.PAGE; other = false
        if (was != At.PAGE) stage.page()
    }

    /** The document is closed. While something newer is on its way, that comes. */
    fun closed() { if (at == At.PAGE) home() }

    /** The page that shows documents is ready, and there is none for it. */
    fun nothingToShow() { if (at == At.OPENING && !other) home() }

    /** Also when it is there already: whoever lay over it is gone. */
    fun home() { at = At.HOME; other = false; stage.home() }
}
