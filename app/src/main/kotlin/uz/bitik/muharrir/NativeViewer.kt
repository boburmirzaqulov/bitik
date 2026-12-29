package uz.bitik.muharrir

import android.view.MotionEvent

/**
 * The native bars and windows over an open document, as MainActivity and Bridge know them. It names nothing that is drawn with Compose (StartTest).
 *
 * What the page says ([facts], [page], [found], [tapped], [key], [say]) comes on the thread of the bridge and is heard on the main thread in its order ([InOrder]). Everything else is called there.
 */
internal interface NativeViewer {
    /** For `nativeViewer()` of the page: "all", "parts" (only the windows and the toasts), "" (it has its own). From any thread. */
    val mode: String

    fun facts(from: PageQueue.Page, d: Long, json: String?)
    fun page(from: PageQueue.Page, d: Long, no: Int, moving: Boolean)
    fun found(from: PageQueue.Page, d: Long, seq: Int, state: String?, at: Int, all: Int)
    fun tapped(from: PageQueue.Page, d: Long)
    fun key(from: PageQueue.Page, d: Long, key: String?)
    fun say(from: PageQueue.Page, no: Long, key: String?, vars: String?, action: String?, ms: Int, wide: Boolean)

    /** A WebView was made: the bars are made with it, while something else still lies over them. */
    fun comesUp()
    /** Is the document in front, and nothing over it? The home page lies over the bars too, but not over their windows. */
    fun setSeen(on: Boolean)
    /** The keys go to the document: + and − for the zoom, Ctrl+F. */
    fun focusDocument()
    /** The room that the phone's bars, a cutout and the keyboard leave, as for the WebView. */
    fun setMargins(l: Int, t: Int, r: Int, b: Int)
    /** The language, the theme or the size of the text may be another one now. */
    fun look()

    /** The page can be told something. */
    fun ready()
    /** The page says that it shows no document any more. Nobody else may say so: see [uz.bitik.rules.viewer.Viewer.closed]. */
    fun closed()
    /** The page begins anew, or it is gone. */
    fun started()

    /** Back. false: nothing of this was open. */
    fun goBack(): Boolean
    /** Every touch on the screen, before it goes where it belongs. */
    fun touch(e: MotionEvent)
    /** The window has the focus again. */
    fun windowIsBack()
}
