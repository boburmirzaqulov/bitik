package uz.bitik.design

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.fontscaling.FontScaleConverterTable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A density whose sp are as large as THIS phone makes them (`TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`), which is also what the
 * web side is given. [phone] is the phone's setting or a pinned one; the answer is the same for both. The interface goes along
 * from [SMALLEST] to [LARGEST], as the web screens do (`TextSizes.kt` of the app); outside it has the text of the nearest end.
 *
 * Compose alone does not do that on every phone. It carries Android's table of sizes in itself (small text grows more than large text)
 * and uses it on every version. Android has none up to 13: an sp is simply so many times larger. Android 14 is three phones: its first
 * builds bend from 1.15 on, later ones from 1.1, the last ones like Android 15, whose numbers are Compose's. So nothing here goes by
 * the version: [ask] is the phone's own answer ([phoneSizes]), and where it is not Compose's, it takes the place of Compose's
 * ([PhoneText]). Without an answer (a preview, a test, a phone that fails to give one) the version decides as well as it can: [byVersion].
 */
internal fun phoneDensity(density: Float, phone: Float, android: Int = Build.VERSION.SDK_INT, ask: ((fontScale: Float) -> FloatArray?)? = null): Density =
    PhoneText(density, phone, android, ask).also { it.hold() }.density

/** The letters of a file's type (10 sp) would come under 8 dp, the least that a WebView draws. */
internal const val SMALLEST = .8f
/** The largest that Android's settings offer and its table is made for: above it a title of 30 sp would jump from 38 dp to 60. */
internal const val LARGEST = 2f

/**
 * The sizes of Android's own tables, and of Compose's (`CommonFontSizes`). Between two of them both go straight, below the first
 * towards nothing, above the last by its factor: a phone that is asked at these nine has said everything, a plain factor included.
 */
internal val TABLE_SIZES = floatArrayOf(8f, 10f, 12f, 14f, 18f, 20f, 24f, 30f, 100f)

/** `FontScaleConverterFactory` of the first builds of Android 14: below it a plain factor. */
private const val FIRST_TABLE = 1.15f

/** Sizes are compared, and given to the web, in thousandths of a dp (`TextSizes.thousandths`). */
private const val SAME = .002f

/**
 * What THIS phone makes of [TABLE_SIZES] at the font size [fontScale], in dp; null if it does not say. For the phone's own setting that
 * is what its screens have; for another one (a pinned size, or the nearest end for a setting beyond [SMALLEST] and [LARGEST]) the phone is
 * asked as if it were set to that, the way `TextSizes.answer` of the app asks for the web screens: both sides must come to the same numbers.
 */
internal fun phoneSizes(context: Context, fontScale: Float): FloatArray? = try {
    val set = context.resources.configuration.fontScale.let { if (it > 0f) it else 1f }          // 0 is Android's "not set"
    val from = if (fontScale == set) context else context.createConfigurationContext(Configuration().apply { this.fontScale = fontScale })
    val metrics = from.resources.displayMetrics
    FloatArray(TABLE_SIZES.size) { (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TABLE_SIZES[it], metrics) / metrics.density * 1000).roundToInt() / 1000f }
} catch (e: Exception) {
    null          // then by the version, which is better than no text
}

/**
 * Only where the phone cannot be asked. Up to Android 13 a plain factor, from 15 on Compose's own numbers (null). For 14 this is the
 * rule of its FIRST builds (AOSP r1 to r37), a plain factor below 1.15; on a later build that is wrong between 1.05 and 1.15 by up
 * to 3 dp in a title, which is why a phone is asked.
 */
internal fun byVersion(fontScale: Float, android: Int): FloatArray? =
    if (android < 34 || android == 34 && fontScale < FIRST_TABLE) FloatArray(TABLE_SIZES.size) { TABLE_SIZES[it] * fontScale } else null

/** An answer that can be a phone's: every size between half and three times its sp (the web's rule, `textsize.js`), none smaller than the one before. */
private fun sound(sizes: FloatArray): Boolean =
    sizes.size == TABLE_SIZES.size && sizes.indices.all { sizes[it] >= TABLE_SIZES[it] * .5f && sizes[it] <= TABLE_SIZES[it] * 3f && (it == 0 || sizes[it] >= sizes[it - 1]) }

/**
 * The [density] for a phone set to a font size, and the table that makes Compose convert as that phone does, if Compose's own does
 * not. A density of our own that converts in another way would not do: a text is measured by its layout node, and that takes only the
 * two numbers of a density and asks Compose's list of tables again. So the table goes into that list ([hold]).
 *
 * The list is no public API: `FontScaleConverterFactory` is `@RestrictTo(LIBRARY_GROUP)` and `sLookupTables` `@VisibleForTesting`.
 * What holds this in place:
 *  - if the list is closed or renamed, this file does not compile;
 *  - if a density converts in another way, `HelpersTest` and `FontScaleFixtureTest` fail;
 *  - if TEXT stops asking the list (should Compose one day hand a density's own converter to its paragraphs, as `Density(context)`
 *    already carries one), those tests still pass. That is seen only by `TextFollowsTheTable` in the gallery, which plants an absurd
 *    table and measures a drawn text, and it runs with the pictures, not with the unit tests.
 * So after every change of the Compose BOM: read `FontScaling.android.kt` and `FontScaleConverterFactory.android.kt` again, and
 * render the gallery.
 *
 * Nothing is written where the phone agrees with Compose: on Android 15 and later, and wherever [fontScale] is below the 1.03 from
 * which Compose (and Android) use tables at all.
 */
@SuppressLint("RestrictedApi")
internal class PhoneText(density: Float, phone: Float, android: Int = Build.VERSION.SDK_INT, ask: ((fontScale: Float) -> FloatArray?)? = null) {
    val fontScale = phone.coerceIn(SMALLEST, LARGEST)
    val density = Density(density, fontScale)
    private val key = (fontScale * 100).toInt()          // FontScaleConverterFactory.getKey
    private val table: FontScaleConverterTable? = run {
        val compose = FontScaleConverterFactory.forScale(fontScale) ?: return@run null          // below 1.03: no table is asked, an sp is so many dp
        val sizes = ask?.invoke(fontScale)?.takeIf(::sound) ?: byVersion(fontScale, android) ?: return@run null
        if (TABLE_SIZES.indices.all { abs(compose.convertSpToDp(TABLE_SIZES[it]) - sizes[it]) < SAME }) null else FontScaleConverterTable(TABLE_SIZES, sizes)
    }

    /**
     * Puts the phone's table into Compose's list, if it is not there. Called every time the theme is composed, not once: Compose
     * writes the list too (a table it works out for a font size it has none for), under a lock of its own that nobody else can take.
     * Both writers copy the list, change the copy and put it back, so one of two writes at the same moment is lost. Hence the look
     * afterwards and the next try; and should Compose's write land after the last look, the next composition of the theme finds it.
     * (Compose writes once for each new font size, mostly on the thread that composes, so this is rare; a lost table of Compose's
     * is worked out again when it is asked for.)
     */
    fun hold() {
        val table = table ?: return
        repeat(TRIES) {
            val tables = FontScaleConverterFactory.sLookupTables
            if (tables[key] == table) return
            // a changed copy, as Compose does it: others may be reading
            FontScaleConverterFactory.sLookupTables = tables.clone().apply { put(key, table) }
        }
    }

    private companion object {
        /** A write is lost only to another one at the same instant; that this happens four times in a row is not to be expected. */
        const val TRIES = 4
    }
}
