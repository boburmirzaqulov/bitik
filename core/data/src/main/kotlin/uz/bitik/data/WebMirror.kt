package uz.bitik.data

import android.annotation.SuppressLint
import android.content.Context
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The way in for the JavaScript bridge. Every call returns at once; the work is done on one background thread in the
 * order of the calls. One per process: the main screen and a file screen opened by another app have a page each, but
 * share one localStorage, and so one mirror and one queue. The database is opened by the first work on that thread.
 */
class WebMirror internal constructor(private val store: MirrorStore, private val worker: ExecutorService) {
    /** At every page start: all bitik.* values as a JSON object, and the keys whose long values follow as a JSON array.
     *  `done` hears on the background thread how many keys the database holds now, null if that failed. */
    fun snapshot(values: String, later: String, done: (Int?) -> Unit) = inOrder { done(store.snapshot(values, later)) }

    fun set(key: String, text: String) = inOrder { store.set(key, text) }

    fun remove(key: String) = inOrder { store.remove(key) }

    /** Answers on the background thread, after everything asked for before has been written; null if it could not be read. */
    fun state(answer: (MirrorState?) -> Unit) = inOrder { answer(store.state()) }

    /** An exception that leaves a background thread ends the app: MirrorStore lets none out, and this is for the rest. */
    private fun inOrder(work: () -> Unit) = worker.execute { try { work() } catch (_: Throwable) { /* reported where it happened */ } }

    companion object {
        // the application context only: nothing here outlives its owner
        @SuppressLint("StaticFieldLeak") @Volatile private var instance: WebMirror? = null

        /** `onFailure` hears where something failed and with which exception. Its message may quote the user's data: never record it. */
        @JvmStatic
        fun get(context: Context, onFailure: (place: String, error: Throwable) -> Unit): WebMirror =
            instance ?: synchronized(this) {
                instance ?: run {
                    val app = context.applicationContext
                    WebMirror(MirrorStore({ Databases.get(app) }, System::currentTimeMillis, onFailure), Executors.newSingleThreadExecutor { work ->
                        Thread(work, "bitik-mirror").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }      // "background" on Android: the page and its document come first
                    })
                }.also { instance = it }
            }
    }
}

/** The one open database of the process, shared by the mirror and the repository: Room tells observers only about changes made through the same instance. */
internal object Databases {
    @Volatile private var database: BitikDatabase? = null

    fun get(context: Context): BitikDatabase = database ?: synchronized(this) { database ?: BitikDatabase.open(context.applicationContext).also { database = it } }
}
