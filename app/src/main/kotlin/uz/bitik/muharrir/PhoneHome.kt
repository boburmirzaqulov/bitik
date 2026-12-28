package uz.bitik.muharrir

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import uz.bitik.home.FileFacts
import uz.bitik.home.HomeClock
import uz.bitik.home.HomeHost
import uz.bitik.home.HomeModel
import uz.bitik.home.HomeStart
import uz.bitik.home.HomeView
import uz.bitik.home.Kept
import uz.bitik.home.LibraryHomeStore
import uz.bitik.home.Opened
import uz.bitik.home.Opening
import uz.bitik.home.PictureFolder
import uz.bitik.i18n.Lang
import java.io.File
import java.util.TimeZone
import java.util.concurrent.Executors
import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.JournalEntry
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

/**
 * The native home page and Settings of the launcher's screen: joins what :feature:home shows and does with the store, the files and the page of this app.
 * The only class here that names Compose, so it is loaded when the native home page is really wanted and not before.
 *
 * What an activity must not forget is in "2.9 da ulanadigan ishlar" of docs/native-migration.md.
 */
internal class PhoneHome private constructor(private val screen: MainActivity) : NativeHome, HomeHost {
    companion object {
        /** null: it cannot be made, and the page's own home page is there as ever. */
        @JvmStatic
        fun open(screen: MainActivity): NativeHome? = try { PhoneHome(screen) } catch (e: Throwable) { Journal.log("home.open", e); null }

        /** One thread for all changes, whichever screen makes them: they keep their order. */
        private val WORK by lazy { Executors.newSingleThreadExecutor { Thread(it, "bitik-home").apply { isDaemon = true } }.asCoroutineDispatcher() }
        /** Asks other apps about files. That may hang for ever, so nobody waits for the call itself, only for its answer. */
        private val ASKING by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

        private const val LATE = "page.late"
        /** As in web/index.html (#privRow): PrivacyPolicyTest compares them. */
        private const val PRIVACY = "https://claude.ai/artifact/63eks6HrSmFnH6pBCbfmTt"
    }

    private object Clock : HomeClock {
        override fun now() = System.currentTimeMillis()
        override fun elapsed() = SystemClock.elapsedRealtime()
        override fun zone(): TimeZone = TimeZone.getDefault()
    }

    private val prefs = screen.getSharedPreferences(StoreHost.PREFS, Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    // the handler itself and not Dispatchers.Main, which is looked for by its name
    private val scope = CoroutineScope(SupervisorJob() + main.asCoroutineDispatcher().immediate)
    private val store = LibraryHomeStore(StoreHost.library(screen))
    private val lookUp = LookUp(ASKING)

    private val install = StoreHost.install(screen)
    // the last one, needs all of the above: the model begins at once
    private val model = HomeModel(
        store, this, PictureFolder(screen.files.thumbDir()),
        HomeStart(
            version = PhoneFacts(screen).version.orEmpty(),
            lang = (if (I18n.hasLang(screen)) Lang.ofCode(I18n.lang(screen)) else null) ?: Lang.pick(null, phoneLanguage()),
            theme = ThemeChoice.entries.firstOrNull { it.code == screen.theme() } ?: ThemeChoice.System,
            isNew = install?.isFirstStart == true, asksLanguage = install?.asks == true, pageWasLate = prefs.getBoolean(LATE, false),
            text = TextSizes.of(screen),
        ),
        scope, WORK, Dispatchers.IO, Clock,
    )
    private val home = try { HomeView(screen, model) } catch (e: Throwable) { scope.cancel(); throw e }          // the model has begun already
    override val view: View get() = home.view

    init {
        // What was chosen, here or on a page: this side's own words, and the colours that the next start begins with
        scope.launch { model.state.map { it.settings.lang }.distinctUntilChanged().collect { I18n.setLang(screen, it.code) } }
        scope.launch { model.state.map { it.settings.theme }.distinctUntilChanged().collect { if (screen.keepTheme(it.code)) screen.themeChanged() } }
        if (sparing) scope.launch { store.changes.first { it.isRead }; screen.pageWhenIdle() }
    }

    // ---------------------------------------------------------------- NativeHome

    override fun colour(night: Boolean) = HomeView.colour(night)
    override fun inFront() = model.inFront()
    override fun opening(on: Boolean, cover: Boolean) { home.opening.value = if (!on) Opening.No else if (cover) Opening.Covered else Opening.Tapped }
    override fun openingLeft() = lookUp.leave()
    override fun back() = model.back()

    override fun removedInDocument(undo: String) {
        if (undo.isEmpty()) return
        try { JSONObject(undo).let { model.removedInDocument(it.getString("r"), it.getInt("i"), it.getLong("left").coerceAtMost(MOST_LEFT)) } }
        catch (e: Exception) { failed("home.undo", e.javaClass.name) }          // the message would quote the record
    }

    override fun textSize(now: TextSetting) = model.textSize(now)

    /** A phone with little memory has a page only while it is needed. */
    private val sparing get() = (screen.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    override fun wantsPage() = !sparing || store.library.let { it.isRead && !it.isSource }

    /** Date, time and zone: only while the page can be seen, and from the system alone. On the way back everything is looked at anyway. */
    private val clockChanged = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) = model.phoneChanged() }
    private var listens = false

    override fun started() {
        if (listens) return
        val what = IntentFilter().apply { for (a in listOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) addAction(a) }
        listens = true
        if (Build.VERSION.SDK_INT >= 33) screen.registerReceiver(clockChanged, what, Context.RECEIVER_NOT_EXPORTED) else screen.registerReceiver(clockChanged, what)
    }
    override fun stopped() { if (listens) { listens = false; screen.unregisterReceiver(clockChanged) } }

    override fun close() { stopped(); scope.cancel() }

    // ---------------------------------------------------------------- HomeHost

    override fun pickFile() = screen.pickFile(null)
    override fun newDocument(): Boolean = screen.openOther("editor.html")
    override fun openLicences(): Boolean = screen.openOther("licenses.html")
    override fun hasOldHome(): Boolean = HomeLook.of(screen).hasOld
    override fun oldHome(): Boolean = screen.changeHome(true)
    override fun openPrivacyPolicy(): Boolean = screen.confirmExternal(Uri.parse(PRIVACY))

    override suspend fun open(uri: String, favouriteId: String?): Opened {
        screen.front.lookUp()
        var settled = false
        try {
            val file = lookUp.ask { screen.files.reopen(uri) }
            if (file != null && file.isEmpty()) return Opened.Gone
            settled = true
            if (file == null) return Opened.Left
            // Left: without a WebView the home page is in front as before, and has to hear the next tap
            return if (screen.showFile(if (favouriteId == null) file else JSONObject(file).put("favId", favouriteId).toString())) Opened.Yes else Opened.Left
        } finally {
            if (!settled) screen.front.notFound()          // gone, or it took too long
        }
    }

    private suspend fun <T> ask(what: () -> T): T = ASKING.async { what() }.await()

    override suspend fun look(uri: String): FileFacts? = ask { screen.files.reachable(uri)?.let(screen.files::describe) }?.let { FileFacts(it.name, it.mime, it.size.takeIf { n -> n >= 0 }) }

    override suspend fun keep(uri: String): Kept = ask {
        val file = screen.files.reachable(uri)?.let(screen.files::describe) ?: return@ask Kept.Failed
        val kept = screen.files.keep(file) ?: return@ask Kept.TooBig
        Kept.File(kept.uri.toString(), FileFacts(file.name, file.mime, kept.size.takeIf { it >= 0 }), kept.copied)
    }

    override suspend fun available(uris: List<String>): List<Boolean> = ask { uris.map { try { screen.files.available(Uri.parse(it)) } catch (_: Exception) { false } } }
    override fun deleteCopy(uri: String) = StoreHost.removeCopy(screen, uri)

    override suspend fun diagnostics(lang: Lang, theme: ThemeChoice): Diagnostics {
        val metrics = screen.resources.displayMetrics
        val text = TextSizes.of(screen)
        val look = Diagnostics.Look(
            lang, (view.width / metrics.density).toInt(), (view.height / metrics.density).toInt(), metrics.density, screen.night(), theme,
            textScale = text.used, phoneTextScale = text.phone, textIsChosen = text.choice != TextChoice.Phone,
        )
        return ask {
            val f = PhoneFacts(screen)
            Diagnostics(
                Diagnostics.AppAndPhone(f.version.orEmpty(), f.code, f.android, f.sdk, f.maker, f.model, f.webView, f.webViewVersion, f.locale), look.copy(settingsTextScale = TextSizes.inSettings(screen)),
                now = System.currentTimeMillis(), zone = TimeZone.getDefault(), page = entries(Journal.pageEntries()), android = entries(Journal.entries()),
            )
        }
    }

    private fun entries(all: JSONArray) = (0 until all.length()).mapNotNull(all::optJSONObject).map { o ->
        fun time(k: String) = if (o.opt(k) is Number) o.getLong(k) else null
        JournalEntry(
            time("t"), time("l"), o.optInt("n", 1), o.optString("p"), o.optString("w"), o.optString("k"), o.optString("x"), o.optString("v"),
            o.optString("e"), o.optString("m"), o.optString("s"),
        )
    }

    override fun clearJournals() { Journal.clear(); Journal.clearPage(); screen.clearPageJournal() }
    override fun copy(text: String) = screen.copy(text)
    override fun chooseText(choice: TextChoice) = TextSizes.choose(TextSizes.prefs(screen), choice)          // comes back as [textSize]
    override fun phoneLanguage(): String? = StoreHost.phoneLanguage(screen)
    override fun pageIsLate() = prefs.edit().putBoolean(LATE, true).apply()
    override fun languageIsChosen() { install?.answered() }

    override fun failed(place: String, what: String) {
        Journal.note(place, what, "")
        Log.i("Bitik", "home: failed $place $what")
    }
}

/** How long a document offers "Qaytariş", in ms (removeFav of web/index.html): the page's word for what is left is not taken for more. */
private const val MOST_LEFT = 5000L
