package uz.bitik.muharrir

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Whether the bars over a document are native (PhoneViewer.kt). They are, unless they failed as they came up: then this version has the page's own, which look the same, and nobody
 * has to choose. The next version tries again. Not in the preferences: a folder of those that is not empty means that Bitik has run here (Install), and a backup must
 * not bring it to another phone.
 *
 * Only what happens from the making of the bars until they are drawn for the first time counts. Later it may be the document's fault, and the WebView's own is never theirs.
 */
internal class ViewerLook(private val folder: File, /** The version code; 0: not known. */ private val version: Int, private val elapsed: () -> Long) {
    private val file get() = File(folder, FAILED)

    /** One answer as long as the process lives: the page asks for it when it starts, and what is made must be what it was told. */
    val isNative: Boolean get() = !isBroken && notFailed
    private val notFailed by lazy { try { !file.exists() || file.readText() != "$version" } catch (_: IOException) { true } }

    /** They could not be made, and the app goes on without them: not one page more is told of them, whatever the folder can keep. */
    fun broken() { until = 0; isBroken = true; try { file.writeText("$version") } catch (_: IOException) { } }
    @Volatile private var isBroken = false

    @Volatile private var until = 0L
    fun comesUp() { until = elapsed() + COMES_UP_MS }
    fun works() { until = 0 }

    /** The process is about to die, on whatever thread. true: the next start has the page's own. */
    fun crashed(e: Throwable): Boolean {
        if (elapsed() >= until || generateSequence(e) { it.cause }.take(8).any { c -> c.stackTrace.any { it.className.startsWith("android.webkit.") } }) return false
        until = 0
        return try { file.writeText("$version"); true } catch (_: IOException) { false }
    }

    companion object {
        private const val FAILED = "viewer.failed"
        const val COMES_UP_MS = 10_000L

        @Volatile private var here: ViewerLook? = null

        @JvmStatic @Synchronized          // a page asks on its own thread
        fun of(context: Context): ViewerLook = here ?: context.applicationContext.let { app -> ViewerLook(app.noBackupFilesDir, StoreHost.versionCode(app), SystemClock::elapsedRealtime).also { here = it } }

        /** From the crash handler (Journal). */
        @JvmStatic
        fun processCrashed(e: Throwable): Boolean = (here?.crashed(e) == true).also { if (it) Log.i("Bitik", "viewer: failed as it came up, the page's own bars are next") }
    }
}
