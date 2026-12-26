package uz.bitik.muharrir

import android.view.View
import uz.bitik.rules.TextSetting

/** The native home page, as MainActivity knows it. It names nothing that is drawn with Compose: a screen without one must not load that (StartTest). */
internal interface NativeHome {
    val view: View
    /** The page's colour, for the phone's bars above and below it. */
    fun colour(night: Boolean): Int

    /** It is in front (again): the days, and which files are still there, are looked at anew. */
    fun inFront()
    /** Something was asked for and is not there yet: "Oçilmoqda…", [cover] at once or when it takes a moment. false: no longer. */
    fun opening(on: Boolean, cover: Boolean)
    /** Back came before the file did: nothing opens any more, and nobody is told that it could not. */
    fun openingLeft()

    /** Back, while it is in front. false: there is nothing to close. */
    fun back(): Boolean
    /** A favourite was taken off in the document that has just been closed: see `homeIsWanted` in Bridge. */
    fun removedInDocument(undo: String)
    /** What decides the size of the text now: Android does not always say that the phone's has changed (MainActivity.syncText). */
    fun textSize(now: TextSetting)

    /** Is a page needed although nothing is to be shown on it? Then the first document need not wait for one; and as long as the lists are only in the page's storage, it has to hand them over. */
    fun wantsPage(): Boolean
    fun started()
    fun stopped()
    fun close()
}
