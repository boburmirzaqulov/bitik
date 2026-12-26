package uz.bitik.muharrir

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import kotlin.math.roundToInt
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

/**
 * How large the app's own text is on this phone. The one place that decides it, for the native screens (PhoneHome) and the web screens
 * (web/textsize.js) alike: the phone's font size, or the one that the user chose in Settings ([TextSetting]). Nobody else asks the phone for its font size.
 * What that makes of a text of N sp Android itself works out: a plain factor up to Android 13, a table that enlarges small text more than
 * large text since 14. docs/large-text.md is the guide.
 */
internal object TextSizes {
    /**
     * Where the choice is kept: with the language and the theme of this side in the small settings file (I18n), as the per cent. Nothing there: as the phone.
     * Not in the store: no page has this setting, and it has to be known before the first frame, also when the database is slow or cannot be read.
     */
    const val KEY = "text"

    @JvmStatic
    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(MainActivity.THEME_PREFS, Context.MODE_PRIVATE)

    /** What counts for this screen now. */
    @JvmStatic
    fun of(context: Context) = TextSetting(phone(context), chosen(prefs(context)))

    fun chosen(prefs: SharedPreferences): TextChoice =
        TextChoice.of(try { if (prefs.contains(KEY)) prefs.getInt(KEY, 0) else null } catch (_: ClassCastException) { null })          // damaged: something else than a number

    /** Every screen of the app hears of it: MainActivity listens to the file. */
    fun choose(prefs: SharedPreferences, choice: TextChoice) = prefs.edit().apply { choice.percent.let { if (it == null) remove(KEY) else putInt(KEY, it) } }.apply()

    /** The font size this screen is set to by the phone. 0 is Android's "not set". */
    @JvmStatic
    fun phone(context: Context): Float = context.resources.configuration.fontScale.let { if (it > 0f) it else 1f }

    /**
     * The number in the phone's settings, which on some phones may be another one than what apps are told ([phone]; Xiaomi, docs/large-text.md).
     * Only for Diagnostika: nothing goes by it. Null: there is none, or none that can be a font size. Asks another process.
     */
    fun inSettings(context: Context): Float? = try { Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE, 0f).takeIf { it > 0f && it < 100f } } catch (_: RuntimeException) { null }

    /**
     * For what Android itself draws for us, the question about a link and the player: what to lay over their configuration. Null without a choice:
     * Android then goes by the phone alone, beyond 200 % too, as it always has.
     */
    @JvmStatic
    fun forAndroid(context: Context): Configuration? = chosen(prefs(context)).percent?.let { only(it / 100f) }

    /** Everything else in it is "not set", so that it stays what the phone says. */
    private fun only(scale: Float) = Configuration().apply { fontScale = scale }

    /** The most sizes a page may ask for at once (web/textsize.js asks for 65), and the largest of them. */
    private const val MOST = 200
    private const val LARGEST = 1000f

    /** What a page was answered, and what the answer is for (the screen remembers it: MainActivity.syncText). */
    class Answer(@JvmField val setting: TextSetting, @JvmField val json: String)

    /**
     * [asked]: a JSON array of sizes in sp. The answer: {"scale": the font size in use, "phone": the one the phone is set
     * to, "px": the same sizes in dp, which are CSS px, in the same order}; "" if it cannot be told (the page then keeps
     * the text it has).
     */
    @JvmStatic
    fun answer(context: Context, asked: String?): Answer {
        val setting = of(context)
        return try {
            val metrics = measuredBy(setting, context) { context.createConfigurationContext(only(it)) }.resources.displayMetrics
            val dp = { sp: Float -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) / metrics.density }
            val json = reply(setting, asked, dp)
            // Numbers only; the emulator tests compare it with the table that the browser tests use (tests/fixtures/font-scale.json).
            // One line each time a page asks: at its start, and when the font size has changed. A turn of the phone or the
            // keyboard does not make it ask (MainActivity.syncText), so they write nothing here.
            Log.i("Bitik", note(setting, dp(14f)))
            Answer(setting, json)
        } catch (e: Exception) {
            Journal.log("textSizes", e)
            Answer(setting, "")
        }
    }

    /* ---- below: no Android in it, so that it can be tested on a computer (TextSizesTest) ---- */

    /** Whom to ask how large a text is: the screen itself ([own]) only where it has the very size that counts, otherwise what [at] makes for that size. */
    fun <T> measuredBy(setting: TextSetting, own: T, at: (Float) -> T): T = if (setting.used == setting.phone) own else at(setting.used)

    /** The answer for the page. [dp]: what the phone makes of a size at the font size in use. Throws for a question that is not a list of sizes. */
    @JvmStatic
    fun reply(setting: TextSetting, asked: String?, dp: (Float) -> Float): String {
        val px = sizes(asked).joinToString(",") { number(thousandths(dp(it))) }
        return """{"scale":${number(thousandths(setting.used))},"phone":${number(thousandths(setting.phone))},"px":[$px]}"""
    }

    /** The line for the log: numbers only. */
    @JvmStatic
    fun note(setting: TextSetting, dp14: Float) = "text: phone ${thousandths(setting.phone)}, used ${thousandths(setting.used)}, 14 sp = ${thousandths(dp14)} dp"

    /**
     * The sizes of a question like "[8,8.5,9]": plain numbers above 0, nothing else. The page is ours and sends exactly
     * that (JSON.stringify of its list); anything else is refused rather than guessed at.
     */
    @JvmStatic
    fun sizes(asked: String?): List<Float> {
        val list = asked?.trim() ?: throw IllegalArgumentException("no sizes")
        require(list.startsWith("[") && list.endsWith("]")) { "not a list" }
        val parts = list.substring(1, list.length - 1).split(',').map { it.trim() }
        require(parts.size <= MOST) { "too many sizes" }
        return parts.map { p ->
            require(PLAIN.matches(p)) { "not a size" }
            p.toFloat().also { require(it > 0f && it <= LARGEST) { "not a size" } }
        }
    }
    private val PLAIN = Regex("""\d{1,4}(\.\d{1,3})?""")

    /** Without the noise of a float: 15 sp at 100 % must come out as 15, not as 15.000001. */
    @JvmStatic
    fun thousandths(v: Float): Double = (v * 1000).roundToInt() / 1000.0

    /** A number as JSON writes it: 15, 18.2, 36.167. */
    private fun number(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else v.toString()
}
