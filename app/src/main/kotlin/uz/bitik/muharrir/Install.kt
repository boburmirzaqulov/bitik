package uz.bitik.muharrir

import android.content.SharedPreferences
import java.io.File
import java.io.IOException

/**
 * How Bitik came to this phone. New: this version or a later one was the first to run here. Whoever had Bitik before keeps everything as it was, so
 * whatever cannot be told is "not new", and so are data that came from a backup.
 *
 * It is decided once, before the store, a page or anything else of the app has written a file, and noted in two places that differ in one thing:
 * the preferences go into a backup, for the language must be the same on the next phone; the file [asks] does not, for there nobody is new.
 */
internal class Install private constructor(val isNew: Boolean, /** Nothing of the app has ever run here before this process. */ val isFirstStart: Boolean, private val question: File, private val version: Int) {
    /**
     * A new user has not said yet in which language Bitik is to speak. Only in the version that was installed: it may never have come to the question (the web home page has none, a document
     * from another app does not wait for it), and after an update nobody is asked who has used Bitik for months.
     */
    val asks: Boolean get() = isNew && version > 0 && try { question.readText() == "$version" } catch (_: IOException) { false }

    /** For good. */
    fun answered() { question.delete() }

    companion object {
        private const val NEW = "new"
        private const val QUESTION = "ask.language"

        fun look(prefs: SharedPreferences, data: File, noBackup: File, /** The version code that runs now; 0: not known. */ version: Int): Install {
            val question = File(noBackup, QUESTION)
            if (prefs.getBoolean(NEW, false)) return Install(true, false, question, version)
            // The question first: killed in between, the next start still finds nothing and does it again. Noted before it holds, or the next start would decide otherwise.
            val isNew = !ranBefore(data) && ask(question, version) && prefs.edit().putBoolean(NEW, true).commit()
            return Install(isNew, isNew, question, version)
        }

        private fun ask(question: File, version: Int) = try { question.writeText("$version"); true } catch (_: IOException) { false }

        /** Every version made a WebView's folder with its first page and most of them more. Not everything counts: others put files here right after the installation (compiled profiles). */
        internal fun ranBefore(data: File): Boolean {
            val all = data.list() ?: return true
            fun holds(folder: String, what: (String) -> Boolean = { true }) = folder in all && File(data, folder).list()?.none(what) != true
            return all.any { it.startsWith("app_") && it.contains("webview", ignoreCase = true) } || holds("databases") || holds("shared_prefs") || holds("files") { it == "fav" || it.startsWith("bitik") }
        }
    }
}
