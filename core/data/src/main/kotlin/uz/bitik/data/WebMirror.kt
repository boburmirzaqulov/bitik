package uz.bitik.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Process
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The way in for the JavaScript bridge. Every call returns at once; the work is done on one background thread in the
 * order of the calls ([MirrorQueue]: of several waiting values of one key only the newest is written). One per process: the main screen and a file screen opened by another app have a page each, but
 * share one localStorage, and so one mirror and one queue. The database is opened by the first work on that thread.
 */
class WebMirror internal constructor(private val store: MirrorStore, worker: ExecutorService) {
    private val queue = MirrorQueue(worker) { key, text -> if (text == null) store.remove(key) else store.set(key, text) }

    /** At every page start: all copied values as a JSON object. `done` hears on the background thread how many keys the
     *  database holds now and how many of them had to be written; it is not called if that failed. */
    fun snapshot(values: String, done: (keys: Int, written: Int) -> Unit) = queue.inOrder { store.snapshot(values)?.let { done(it.keys, it.written) } }

    fun set(key: String, text: String) = queue.change(key, text)

    fun remove(key: String) = queue.change(key, null)

    /** Answers on the background thread, after everything asked for before has been written; null if it could not be read. */
    fun state(answer: (MirrorState?) -> Unit) = queue.inOrder { answer(store.state()) }

    /** Answers like [state]: the last whole list of favourites, if it was damaged or lost since; "" if not, null if that cannot be told. */
    fun keptFavourites(answer: (String?) -> Unit) = queue.inOrder { answer(store.kept(WebKeys.FAVOURITES)) }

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
                        // the page and its document come first
                        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); work.run() }, "bitik-mirror").apply { isDaemon = true }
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
