package uz.bitik.muharrir

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import android.util.TypedValue
import kotlin.math.roundToInt

/**
 * How large this phone makes a text of N sp, for the web screens (web/textsize.js, docs/large-text.md). Android itself
 * does the conversion: a plain factor up to Android 13, a table that enlarges small text more than large text since 14.
 */
internal object TextSizes {
    /**
     * The phone's font sizes that the interface goes along with; outside, it has the text of the nearest end.
     * 2.0 is the largest that Android's own settings offer and the largest that its table is made for: above it Android
     * goes back to the plain factor, and a title of 30 sp would jump from 38 dp to 60 and more. No screen is laid out for that.
     * Below 0.8 the smallest letters (10 sp) would fall under 8 px, the least a WebView draws: they would stay while the
     * rest went on shrinking.
     */
    const val MIN = .8f
    const val MAX = 2f

    /** The most sizes a page may ask for at once (web/textsize.js asks for 65), and the largest of them. */
    private const val MOST = 200
    private const val LARGEST = 1000f

    /** The font size this screen is set to by the phone. 0 is Android's "not set". */
    @JvmStatic
    fun phone(context: Context): Float = context.resources.configuration.fontScale.let { if (it > 0f) it else 1f }

    /** The font size the interface has on a phone set to [phone]. */
    @JvmStatic
    fun used(phone: Float): Float = phone.coerceIn(MIN, MAX)

    /** What a page was answered, and the phone's font size that the answer is for (the screen remembers it: MainActivity.syncText). */
    class Answer(@JvmField val phone: Float, @JvmField val json: String)

    /**
     * [asked]: a JSON array of sizes in sp. The answer: {"scale": the font size in use, "phone": the one the phone is set
     * to, "px": the same sizes in dp, which are CSS px, in the same order}; "" if it cannot be told (the page then keeps
     * the text it has).
     */
    @JvmStatic
    fun answer(context: Context, asked: String?): Answer {
        val phone = phone(context)
        return try {
            val scale = used(phone)
            val from = if (scale == phone) context else context.createConfigurationContext(Configuration().apply { fontScale = scale })
            val metrics = from.resources.displayMetrics
            val dp = { sp: Float -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) / metrics.density }
            val json = reply(phone, asked, dp)
            // Numbers only; the emulator tests compare it with the table that the browser tests use (tests/fixtures/font-scale.json).
            // One line each time a page asks: at its start, and when the font size has changed. A turn of the phone or the
            // keyboard does not make it ask (MainActivity.syncText), so they write nothing here.
            Log.i("Bitik", note(phone, dp(14f)))
            Answer(phone, json)
        } catch (e: Exception) {
            Journal.log("textSizes", e)
            Answer(phone, "")
        }
    }

    /* ---- below: no Android in it, so that it can be tested on a computer (TextSizesTest) ---- */

    /** The answer for the page. [dp]: what the phone makes of a size at the font size in use. Throws for a question that is not a list of sizes. */
    @JvmStatic
    fun reply(phone: Float, asked: String?, dp: (Float) -> Float): String {
        val px = sizes(asked).joinToString(",") { number(thousandths(dp(it))) }
        return """{"scale":${number(thousandths(used(phone)))},"phone":${number(thousandths(phone))},"px":[$px]}"""
    }

    /** The line for the log: numbers only. */
    @JvmStatic
    fun note(phone: Float, dp14: Float) = "text: phone ${thousandths(phone)}, used ${thousandths(used(phone))}, 14 sp = ${thousandths(dp14)} dp"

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
