package uz.bitik.muharrir

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import uz.bitik.data.WebMirror
import java.io.File
import java.util.function.Consumer

/**
 * Between the JavaScript bridge and the native store (:core:data). The page must never notice this side: nothing here
 * throws, and a failure goes to the journal as a place and the class of the exception. Its message is left out on
 * purpose, scrubbed or not: a database or JSON error may quote what the user stored.
 */
internal object MirrorHost {
    /** Logged in numbers only; the emulator tests look for both lines (tests/device). */
    @JvmStatic
    fun snapshot(context: Context, values: String?) = quietly("snapshot") {
        Log.i(TAG, "mirror: snapshot received")
        if (values != null) mirror(context).snapshot(values) { keys, written -> Log.i(TAG, "mirror: $keys keys, $written written") }
    }

    @JvmStatic
    fun set(context: Context, key: String?, text: String?) = quietly("set") { if (key != null && text != null) mirror(context).set(key, text) }

    @JvmStatic
    fun remove(context: Context, key: String?) = quietly("remove") { if (key != null) mirror(context).remove(key) }

    @JvmStatic
    fun state(context: Context, answer: Consumer<String>) = quietly("state") {
        mirror(context).state { state ->
            quietly("answer") {
                val o = JSONObject()
                if (state == null) o.put("error", true)
                else {
                    val stores = JSONObject()
                    for ((key, s) in state.stores) stores.put(key, JSONArray().put(s.records).put(s.digest))
                    o.put("stores", stores).put("snapshot", state.lastSnapshot).put("failures", state.failures)
                }
                answer.accept(o.toString())
            }
        }
    }

    /** The page's list of favourites (a JSON array of addresses, only sent when it could be read): what happens to the copies it does not name, FavCopies says. */
    @JvmStatic
    fun prune(context: Context, uris: String?) = quietly("prune") {
        val list = JSONArray(uris)
        val keep = requireNotNull(FavCopies.ids(List(list.length()) { list.opt(it) })) { "list" }
        val app = context.applicationContext
        mirror(app).keptFavourites { known ->
            quietly("prune") {
                if (known != null) {
                    val done = FavCopies.prune(FavProvider.root(app), File(app.noBackupFilesDir, "fav.old"), keep, known, System.currentTimeMillis())
                    if (done != FavCopies.Pruned(0, 0, 0)) Journal.note("fav.prune", "aside ${done.aside}, back ${done.back}, gone ${done.gone}, kept list ${known.length}", "")
                }
            }
        }
    }

    private const val TAG = "Bitik"

    private fun mirror(context: Context) = WebMirror.get(context, ::failed)

    private inline fun quietly(place: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { failed(place, e) }          // Throwable: also a class that an old Android cannot load
    }

    private fun failed(place: String, e: Throwable) {
        val at = e.stackTrace.firstOrNull { it.className.startsWith("uz.bitik.") }
        val what = e.javaClass.name + if (at == null) "" else " at ${at.fileName}:${at.lineNumber}"
        Journal.note("mirror.$place", what, "")
        Log.i(TAG, "mirror: failed $place $what")          // level I like every other line of the app: the emulator tests read those
    }
}
