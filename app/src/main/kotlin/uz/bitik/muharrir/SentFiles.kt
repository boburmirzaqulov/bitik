package uz.bitik.muharrir

/**
 * Files that other apps send to one screen (OpenActivity), one after the other. Which of them does the screen come back to: after the editor, when what was
 * saved cannot be shown, when the screen is made anew while the app lives on and takes the intent that was set here? The one that is on the page, and that need
 * not be the newest: over a table with unsaved changes the page asks first, and the user may keep the table. The page tells what it shows with every change
 * (setOpenDoc), so nothing else has to be asked. After the process has died none of this counts: Android then brings the intent the screen was first started
 * with, and what was shown is in the saved state (MainActivity). No Android in it, so every order can be tested (SentFilesTest). On the main thread only.
 */
internal class SentFiles<I : Any>(private val setIntent: (I) -> Unit) {
    private class Sent<I>(val token: String, val json: String, val intent: I)
    private var shown: Sent<I>? = null
    private var offered: Sent<I>? = null

    /** What to hand to the page again; null: nothing was sent. */
    val json get() = shown?.json

    /** The first one has nothing before it that could stay. [json]: as the page takes it, with that [token]. */
    fun came(token: String, json: String, intent: I) {
        val file = Sent(token, json, intent)
        if (shown == null) shown = file else offered = file
        setIntent(intent)          // until the page has spoken: if the screen is made anew before that, the newer one is wanted
    }

    /** The page shows the file with this token; "": none of the phone's. */
    fun isShown(token: String) {
        val next = offered ?: return
        if (token.isEmpty()) return
        if (token == next.token) { shown = next; offered = null }          // otherwise it stays offered: the question may still be on the screen
        shown?.let { setIntent(it.intent) }
    }
}
