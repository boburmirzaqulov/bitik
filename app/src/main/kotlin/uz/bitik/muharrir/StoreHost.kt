package uz.bitik.muharrir

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import uz.bitik.data.LibraryStore
import uz.bitik.data.PageStore
import uz.bitik.data.StartTrace
import uz.bitik.i18n.Lang
import java.io.File
import java.util.concurrent.Executors
import java.util.function.Consumer

/**
 * The user's lists and settings (LibraryStore in :core:data) for the screens of the app: one store for the process, every page told of what the others
 * change. Nothing here throws: a page must go on with its own storage whatever happens to this side, and a failure goes to the journal as a
 * place and the class of the exception. Its message is left out on purpose, scrubbed or not: a database error may quote what the user stored.
 */
@SuppressLint("StaticFieldLeak")          // the application context only
internal object StoreHost {
    private const val TAG = "Bitik"
    const val PREFS = "bitik.store"
    private const val SLOW = "slow"
    /** The first page is busy with its lists; what nobody waits for comes after that. */
    private const val PRUNE_AFTER = 3000L

    private class Open(val store: LibraryStore, val pages: PageStore, val install: Install)
    @Volatile private var open: Open? = null
    private val main = Handler(Looper.getMainLooper())
    /** The pages that are there now. On the main thread only. */
    private val listeners = LinkedHashSet<PageQueue>()
    private var pruned = false

    private fun open(context: Context): Open = open ?: synchronized(this) {
        open ?: run {
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val install = Install.look(prefs, File(app.applicationInfo.dataDir), app.noBackupFilesDir, versionCode(app))          // before anything of ours is there
            if (install.isNew && !I18n.hasLang(app)) I18n.setLang(app, Lang.pick(null, Lang.phone(null, phone(), true)).code)          // a message may be shown before a page has asked
            val store = LibraryStore.open(app, onFailure = ::failed)
            store.onChange = ::tell
            fun thread(name: String) = Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }
            Open(store, PageStore(store, thread("bitik-page"), thread("bitik-files"), { prefs.getBoolean(SLOW, false) }, { slow -> prefs.edit().putBoolean(SLOW, slow).apply(); Log.i(TAG, "store: ${if (slow) "slow, the page goes on without it" else "in time again"}") }), install)
        }.also { open = it }
    }

    @Suppress("DEPRECATION")          // the long one came with Android 9, and ours is short
    fun versionCode(app: Context): Int = quietly("version", 0) { app.packageManager.getPackageInfo(app.packageName, 0).versionCode }

    /** Before the WebView is made: the database is read while the WebView starts, and is usually there when the page asks. */
    @JvmStatic
    fun start(context: Context) = quietly("start", Unit) { open(context); Unit }

    @JvmStatic fun attach(page: PageQueue) { listeners += page }
    @JvmStatic fun detach(page: PageQueue) { listeners -= page }

    /** Keys and revisions only: a page asks for the values itself (web/store.js). */
    private fun tell(changes: Map<String, Long>) {
        val list = changes.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }          // the keys are the app's own constants
        main.post { for (page in listeners) page.tell("window.BitikStore && window.BitikStore.changed($list)") }
    }

    // ---------------------------------------------------------------- asked by the pages, on the bridge's thread. The emulator tests read the log lines.

    /** The start of a page: see [PageStore.open]. The language is decided here and nowhere else, for this side's own words too. */
    @JvmStatic
    fun open(context: Context, said: String?): String = quietly("open", "") {
        Log.i(TAG, "store: a page asks")
        StartTrace.mark("open<")
        if (!StartTrace.hasStore) return@quietly "{\"lang\":\"uz\",\"variant\":5}"
        val began = SystemClock.elapsedRealtime()
        val o = open(context).pages.open(said.orEmpty())
        Log.i(TAG, "store: ${if (o.values == null) "not yet" else "answered"} after ${SystemClock.elapsedRealtime() - began} ms")
        val lang = Lang.pick(o.language, Lang.phone(o.phone, phone(), open(context).install.isNew))
        I18n.setLang(context, lang.code)
        Log.i(TAG, "store: language ${lang.code}, ${if (o.language == null) "the phone's" else "chosen"}, page ${tag(o.phone)}, phone ${tag(phone())}")
        if (o.values != null) main.post { pruneOnce(context.applicationContext) }
        StartTrace.mark("open>")
        "{\"variant\":${StartTrace.variant},\"lang\":\"${lang.code}\"" + (o.values?.let { ",\"values\":$it" } ?: "") + "}"
    }

    /** The first of the phone's list, or the language set for this app in Android's settings: Locale.getDefault() is only the first one this app has words for in its resources. */
    private fun phone(): String = LocaleList.getDefault()[0].toLanguageTag()

    /** For the native screens, where no page says it: what `Lang.pick` takes when nothing is chosen. */
    @JvmStatic
    fun phoneLanguage(context: Context): String? = quietly("phone", null) { Lang.phone(null, phone(), open(context).install.isNew) }

    /** The store itself, for the native screens. */
    @JvmStatic
    fun library(context: Context): LibraryStore = open(context).store

    /** This installation, as far as it is known; null: it is not, and then it is not new. */
    @JvmStatic
    fun install(context: Context): Install? = quietly("install", null) { open(context).install }

    /** The web home page is shown, which has no question about the language: whoever goes on to the native one in this version has been using the app by then. */
    @JvmStatic
    fun languageIsNotAsked(context: Context) = quietly("install", Unit) { open(context).install.answered() }

    /** The page's word, and it may be anything. */
    private fun tag(t: String?) = t?.takeIf { it.length <= 35 && it.all { c -> c == '-' || c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' } } ?: "?"

    @JvmStatic
    fun set(context: Context, key: String?, old: String?, new: String?): String = quietly("set", "") {
        if (key == null) return@quietly PageStore.REFUSED
        if (!StartTrace.hasStore) return@quietly ""
        val answer = StartTrace.of("set") { open(context).pages.set(key, old.orEmpty(), new) }
        if (answer == PageStore.REFUSED) Log.i(TAG, "store: refused")
        else if (key == LANGUAGE) Lang.ofCode(new)?.let { I18n.setLang(context, it.code) }
        answer
    }
    private val LANGUAGE = uz.bitik.data.WebSetting.LANGUAGE.key

    @JvmStatic
    fun get(context: Context, key: String?): String = quietly("get", "") { if (key == null) "" else open(context).pages.get(key) }

    /** Diagnostika: {"differ", "failures", "favs": [stored, in the second file], "recents", "places", "other"}, {} if that cannot be told. */
    @JvmStatic
    fun state(context: Context, answer: Consumer<String>) = quietly("state", Unit) {
        open(context).pages.later { store ->
            quietly("check", Unit) {
                val c = store.check()
                answer.accept(if (c == null) "{}" else """{"differ":${c.differ},"failures":${c.failures},"favs":[${c.here.favourites},${c.copy.favourites}],"recents":[${c.here.recent},${c.copy.recent}],""" +
                    """"places":[${c.here.places},${c.copy.places}],"other":[${c.here.other},${c.copy.other}]}""")
            }
        }
    }

    // ---------------------------------------------------------------- the private copies of favourites

    /** Deletes the private copy of a removed favourite, if the store agrees that nobody needs it (references are left alone). */
    @JvmStatic
    fun removeCopy(context: Context, uri: String?) = quietly("copy", Unit) {
        val u = Uri.parse(uri.orEmpty())
        if (FavProvider.AUTH != u.authority) return@quietly
        val app = context.applicationContext
        val dir = FavCopies.folder(FavProvider.root(app), u.pathSegments) ?: return@quietly
        // the address as the lists have it, not as it was written here
        open(app).pages.later { store -> quietly("copy", Unit) { if (!store.removeCopy("content://${FavProvider.AUTH}/${dir.name}/x") { AppFiles.deleteTree(dir) }) Log.i(TAG, "store: a copy is still needed") } }
    }

    /** Once in a process, and never in one that moved, healed or could not write something: FavCopies says what happens to a copy that no list names. */
    private fun pruneOnce(app: Context) {
        if (pruned) return
        pruned = true
        main.postDelayed({
            quietly("prune", Unit) {
                open(app).pages.later { store ->
                    quietly("prune", Unit) {
                        val named = store.namedCopies()
                        if (named != null) {
                            val done = FavCopies.prune(FavProvider.root(app), File(app.noBackupFilesDir, "fav.old"), named, System.currentTimeMillis())
                            if (done != FavCopies.Pruned(0, 0, 0)) Journal.note("fav.prune", "aside ${done.aside}, back ${done.back}, gone ${done.gone}", "")
                        }
                    }
                }
            }
        }, PRUNE_AFTER)
    }

    /** The app goes to the background, where it may be killed at any time. */
    @JvmStatic
    fun flush() = quietly("flush", Unit) { open?.store?.flush(); Unit }

    // ----------------------------------------------------------------

    private inline fun <T> quietly(place: String, otherwise: T, block: () -> T): T =
        try { block() } catch (e: Throwable) { failed(place, e); otherwise }          // Throwable: also a class that an old Android cannot load

    private fun failed(place: String, e: Throwable) {
        val at = e.stackTrace.firstOrNull { it.className.startsWith("uz.bitik.") }
        val what = e.javaClass.name + if (at == null) "" else " at ${at.fileName}:${at.lineNumber}"
        Journal.note("store.$place", what, "")
        Log.i(TAG, "store: failed $place $what")          // level I like every other line of the app: the emulator tests read those
    }
}
