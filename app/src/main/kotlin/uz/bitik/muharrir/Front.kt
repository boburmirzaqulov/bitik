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
        /** Another page has come up, left meanwhile, and a document is wanted: the page for those has to be loaded. */
        fun documents()
    }

    enum class At { HOME, OPENING, PAGE }

    /** What is on its way while something is opening. */
    private enum class Wanted {
        /** A tapped file that another app is still asked about: the page knows nothing of it, so nothing that the page says ends the waiting. */
        LOOKED_UP,
        /** The page has it, or gets it as soon as it can take one. */
        DOCUMENT,
        /** What was there before the process was stopped: a document, or the editor. */
        RESTORED,
        /** A page of the app itself: the editor, the licences. */
        OTHER,
    }

    var at = At.HOME
        private set
    private var wanted = Wanted.DOCUMENT
    private var covered = false

    /** Would something be missed that was asked for, if the page went now? */
    val needsPage get() = at == At.PAGE || at == At.OPENING && wanted != Wanted.LOOKED_UP

    fun lookUp() = ask(Wanted.LOOKED_UP)
    fun document() = ask(Wanted.DOCUMENT)
    fun other() = ask(Wanted.OTHER)
    fun restore() = ask(Wanted.RESTORED, cover = true)

    private fun ask(what: Wanted, cover: Boolean = false) {
        covered = cover || at == At.PAGE || at == At.OPENING && covered          // no home page between two documents
        wanted = what
        at = At.OPENING
        stage.opening(covered)
    }

    /** The WebView begins a page. [index]: the one that shows documents. */
    fun started(index: Boolean) {
        when {
            index -> if (at == At.PAGE) home()          // back from the editor or the licences. OPENING: the page that is to show the document, or one that was still loading when the editor was asked for
            at == At.HOME -> stage.clear()
            at == At.OPENING && (wanted == Wanted.LOOKED_UP || wanted == Wanted.DOCUMENT) -> stage.documents()
            else -> page()
        }
    }

    /** The page shows a document. */
    fun shown() {
        when {
            at == At.HOME || at == At.OPENING && wanted == Wanted.LOOKED_UP -> stage.clear()          // Back was quicker
            at == At.OPENING && wanted == Wanted.OTHER -> {}          // it is about to go
            else -> page()
        }
    }

    private fun page() {
        val was = at
        at = At.PAGE
        if (was != At.PAGE) stage.page()
    }

    /** The document is closed. While something newer is on its way, that comes. */
    fun closed() { if (at == At.PAGE) home() }

    /** The page that shows documents is ready, and there is none for it. */
    fun nothingToShow() { if (at == At.OPENING && (wanted == Wanted.DOCUMENT || wanted == Wanted.RESTORED)) home() }
    /** The file that was looked up is gone, or did not come in time. */
    fun notFound() { if (at == At.OPENING && wanted == Wanted.LOOKED_UP) home() }
    /** What was to be restored cannot be. */
    fun notRestored() { if (at == At.OPENING && wanted == Wanted.RESTORED) home() }

    /** Also when it is there already: whoever lay over it is gone. */
    fun home() { at = At.HOME; stage.home() }
}
