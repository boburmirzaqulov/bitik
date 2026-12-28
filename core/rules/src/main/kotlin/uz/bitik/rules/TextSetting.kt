package uz.bitik.rules

import kotlin.math.roundToInt

/**
 * "Yozuv kattaligi" in Settings: how large the app's own text is, the documents not. [percent] is what is stored; null, and nothing stored, is
 * [Phone]: as large as the phone's own setting has it, which is what everybody has until they choose.
 */
enum class TextChoice(val percent: Int?) {
    Phone(null), P100(100), P115(115), P130(130), P150(150), P175(175), P200(200);

    companion object {
        /** Whatever is not one of the sizes, from another version or a damaged file, is no choice. */
        fun of(stored: Int?): TextChoice = entries.firstOrNull { it.percent == stored } ?: Phone
    }
}

/**
 * What decides the size of the app's text, all in one: the font size that the [phone] tells the app (1 is 100 %) and what was chosen in Settings.
 * The number that counts is [used], for the native screens and the pages alike; what that makes of a text of N sp is Android's business.
 */
data class TextSetting(val phone: Float, val choice: TextChoice = TextChoice.Phone) {
    /** The phone's size as far as the app goes along with it. */
    private val asPhone: Float get() = phone.coerceIn(LEAST, MOST)
    val used: Float get() = choice.percent?.let { it / 100f } ?: asPhone

    /** The same in per cent, as it is shown; and what "as on the phone" comes to, whether that is chosen or not. */
    val percent: Int get() = percentOf(used)
    val phonePercent: Int get() = percentOf(asPhone)

    companion object {
        /**
         * The phone's font sizes that the interface goes along with; outside, it has the text of the nearest end.
         * 2.0 is the largest that Android's own settings offer and the largest that its table is made for: above it Android
         * goes back to the plain factor, and a title of 30 sp would jump from 38 dp to 60 and more. No screen is laid out for that.
         * Below 0.8 the smallest letters (10 sp) would fall under 8 px, the least a WebView draws: they would stay while the
         * rest went on shrinking.
         */
        const val LEAST = .8f
        const val MOST = 2f

        fun percentOf(scale: Float): Int = (scale * 100).roundToInt()
    }
}
