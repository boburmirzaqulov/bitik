package uz.bitik.muharrir

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import org.json.JSONArray
import org.json.JSONObject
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

    /**
     * [asked]: a JSON array of sizes in sp. The answer: {"scale": the font size in use, "phone": the one the phone is set
     * to, "px": the same sizes in dp, which are CSS px, in the same order}; "" if it cannot be told (the page then keeps
     * the text it has).
     */
    @JvmStatic
    fun answer(context: Context, asked: String?): String = try {
        val phone = context.resources.configuration.fontScale.let { if (it > 0f) it else 1f }          // 0: Android's "not set"
        val scale = phone.coerceIn(MIN, MAX)
        val from = if (scale == phone) context else context.createConfigurationContext(Configuration().apply { fontScale = scale })
        val metrics = from.resources.displayMetrics
        val sizes = JSONArray(asked)
        val px = JSONArray()
        for (i in 0 until sizes.length())
            px.put(dp(sizes.getDouble(i).toFloat(), metrics))
        // numbers only; the emulator tests compare it with the table that the browser tests use (tests/fixtures/font-scale.json)
        Log.i("Bitik", "text: phone ${thousandths(phone)}, used ${thousandths(scale)}, 14 sp = ${dp(14f, metrics)} dp")
        JSONObject().put("scale", thousandths(scale)).put("phone", thousandths(phone)).put("px", px).toString()
    } catch (e: Exception) {
        Journal.log("textSizes", e)
        ""
    }

    private fun dp(sp: Float, metrics: DisplayMetrics) = thousandths(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics) / metrics.density)

    /** Without the noise of a float: 15 sp at 100 % must come out as 15, not as 15.000001. */
    private fun thousandths(v: Float): Double = (v * 1000).roundToInt() / 1000.0
}
