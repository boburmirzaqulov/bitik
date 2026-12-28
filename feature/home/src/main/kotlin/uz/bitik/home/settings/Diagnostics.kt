package uz.bitik.home.settings

import androidx.compose.runtime.Immutable
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/**
 * What the Diagnostika sheet is written from: the app, the phone, and the two error journals. Plain values: who shows the sheet has asked
 * the phone for them and read the journals. Nothing in here may name a file or a place: the journals are scrubbed before they are kept
 * (errlog.js, Journal.java), and the rest is numbers and the names of devices.
 *
 * [text] is, letter for letter, what diagText() of web/index.html writes (tests/fixtures/diag.tsv, held by the page's own functions),
 * but for what the page does not have: the lines of [startMs] and [Look.settingsTextScale], and the word that the text size was chosen here ([Look.textIsChosen]).
 */
@Immutable
data class Diagnostics(
    val app: AppAndPhone,
    val look: Look,
    /** The moment the sheet was opened or its journals were cleared. */
    val now: Long,
    val zone: TimeZone,
    /** The page's errors, oldest first: the native copy of what errlog.js keeps. */
    val page: List<JournalEntry> = emptyList(),
    /** The errors of the Android side, oldest first. */
    val android: List<JournalEntry> = emptyList(),
    /** How long the app took to start this time, until the home page was there. Null: not measured (it was started for a document), and no line. */
    val startMs: Long? = null,
) {
    /** The app and the phone it runs on. */
    @Immutable
    data class AppAndPhone(
        val version: String, val code: Long?, val android: String, val sdk: Int, val maker: String, val model: String,
        /** The WebView's package and version; Android 7 names none. */
        val webView: String?, val webViewVersion: String?,
        /** The phone's language, a BCP 47 tag. */
        val locale: String,
    )

    /** The window and how the interface looks in it. */
    @Immutable
    data class Look(
        val lang: Lang, val widthDp: Int, val heightDp: Int, val density: Float, val dark: Boolean, val theme: ThemeChoice,
        /** The font size of the interface, and the one of the phone's setting, which it goes along with up to a limit (TextSizes.kt). */
        val textScale: Float, val phoneTextScale: Float,
        /** [textScale] was chosen in Bitik's own Settings, whatever the phone's is. */
        val textIsChosen: Boolean = false,
        /** The number in the phone's settings itself. Where a phone enlarges its own screens more than it tells the apps, it may be another one than [phoneTextScale]; only then there is a line for it. Null: not known. */
        val settingsTextScale: Float? = null,
    )

    /** Nobody has anything to report: "Hozirça heç qanday xato yozilmagan." */
    val noErrors: Boolean get() = page.isEmpty() && android.isEmpty()

    /** [text] in pieces that are laid out one by one: the lines about the phone, the title of a journal, an entry. Joined with a line break they are the text. */
    val parts: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { listOf(head()) + block("Page errors", page) + block("Android errors", android) }
    val text: String get() = parts.joinToString("\n")

    private fun head(): String = listOfNotNull(
        "Bitik ${app.version}" + if (app.code == null) "" else " (${app.code})",
        "Android ${app.android} (API ${app.sdk}) · ${app.maker} ${app.model}".trim(),
        if (app.webView == null) "WebView: -" else "WebView ${app.webView} ${app.webViewVersion.orEmpty()}".trim(),
        "Locale ${app.locale} · UI ${look.lang.code} · ${look.widthDp}×${look.heightDp} @${density()}" + (if (look.dark) " · dark" else "") + if (look.theme == ThemeChoice.System) "" else " (set)",
        textSize(),
        look.settingsTextScale?.let { percent(it) }?.takeIf { it != percent(look.phoneTextScale) }?.let { "Settings.System.FONT_SCALE: $it%" },
        "Time ${stamp(now).take(16)} ${offset()}",
        startMs?.let { "Start $it ms" },
    ).joinToString("\n")

    /** Two places at most, a half away from nothing: 2.625 is "2.63", 3 is "3". */
    private fun density(): String = BigDecimal(look.density.toDouble()).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun percent(scale: Float): Long = Math.round(scale * 100.0)

    private fun textSize(): String {
        val n = percent(look.textScale)
        val p = percent(look.phoneTextScale)
        if (look.textIsChosen) return Words.t("Şrift ölçami: {n}% (Bitikda tanlangan, telefon sozlamasida {p}%)", look.lang, mapOf("n" to n, "p" to p))
        return if (n == p) Words.t("Şrift ölçami: {n}%", look.lang, mapOf("n" to n)) else Words.t("Şrift ölçami: {n}% (telefon sozlamasida {p}%)", look.lang, mapOf("n" to n, "p" to p))
    }

    /** Newest first. */
    private fun block(title: String, entries: List<JournalEntry>): List<String> = listOf("\n$title: ${entries.size}") + entries.asReversed().mapIndexed { i, e ->
        val times = if (e.count > 1) " ×${e.count} (last ${stamp(e.last).drop(11)})" else ""
        val head = listOf("#${i + 1} ${stamp(e.time)}$times", e.page, e.where, e.kind, e.view, if (e.version.isEmpty()) "" else "v${e.version}")
        val error = e.error.ifEmpty { "Error" } + if (e.message.isEmpty()) "" else ": ${e.message}"
        (listOf(head.filter { it.isNotEmpty() }.joinToString(" · "), error) + if (e.stack.isEmpty()) emptyList() else e.stack.split('\n').map { "  $it" }).joinToString("\n")
    }

    /** "2026-03-12 15:30:00" in the phone's time zone; "?" for what is no moment (JavaScript's Date ends there too). */
    private fun stamp(time: Long?): String {
        if (time == null || abs(time) > LAST_MOMENT) return "?"
        val c = Calendar.getInstance(zone).apply { timeInMillis = time }
        fun two(field: Int, more: Int = 0) = (c.get(field) + more).toString().padStart(2, '0')
        return "${c.get(Calendar.YEAR)}-${two(Calendar.MONTH, 1)}-${two(Calendar.DAY_OF_MONTH)} ${two(Calendar.HOUR_OF_DAY)}:${two(Calendar.MINUTE)}:${two(Calendar.SECOND)}"
    }

    private fun offset(): String {
        val minutes = zone.getOffset(now) / 60_000
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "UTC" + (if (minutes < 0) "-" else "+") + two(abs(minutes) / 60) + ":" + two(abs(minutes) % 60)
    }

    private companion object { const val LAST_MOMENT = 8_640_000_000_000_000L }
}

/** An error as the journals keep it (errlog.js, Journal.java; the letters are the names there): already scrubbed. "" where one says nothing. */
@Immutable
data class JournalEntry(
    /** `t`; null: it has none that can be read. */
    val time: Long?,
    /** `l`: when it happened the last time, `n`: how often. */
    val last: Long? = time, val count: Int = 1,
    /** `p`, `w`, `k`, `x`, `v`: the page or class, the place in the code, how it was caught, what was open (a kind and a size), the app's version. */
    val page: String = "", val where: String = "", val kind: String = "", val view: String = "", val version: String = "",
    /** `e`, `m`, `s`: name, message, top of the stack. */
    val error: String = "", val message: String = "", val stack: String = "",
)

/** Whether the store and its second file hold the same: the row "Maʼlumotlar nusxasi mos". On the web it compared the page with the store. */
@Immutable
sealed interface StoreCheck {
    /** There was no answer. */
    data object Failed : StoreCheck

    /** How many records there are [here][Count.here], in the store, and in its [copy][Count.copy]. [differ]: how many keys are not the same; [failures]: writes that did not succeed. */
    data class Counts(val favourites: Count, val recents: Count, val places: Count, val other: Count, val differ: Int, val failures: Int) : StoreCheck
    data class Count(val here: Int, val copy: Int)

    /** syncText() of web/index.html. */
    fun line(lang: Lang): String = when (this) {
        Failed -> Words.t("Maʼlumotlar nusxasini tekşirib bölmadi", lang)
        is Counts -> {
            fun shown(n: Count) = if (differ == 0) "${n.here}" else "${n.copy} / ${n.here}"
            val counts = mapOf("f" to shown(favourites), "r" to shown(recents), "p" to shown(places), "o" to shown(other), "d" to differ, "e" to failures)
            if (differ == 0) Words.t("Maʼlumotlar nusxasi mos: tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}", lang, counts)
            else Words.t("Maʼlumotlar nusxasi farq qiladi ({d}): tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}; xatolar {e}", lang, counts)
        }
    }
}
