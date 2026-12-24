package uz.bitik.design

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.fontscaling.FontScaleConverterTable

/**
 * A density whose sp are as large as THIS phone makes them (`TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`), which is also what the
 * web side is given. [phone] is the phone's setting or a pinned one; the answer is the same for both. The interface goes along
 * from [SMALLEST] to [LARGEST], as the web screens do (`TextSizes.kt` of the app); outside it has the text of the nearest end.
 *
 * Compose alone does not do that on every phone. It carries Android's table of sizes in itself (small text grows more than large text)
 * and uses it on every version. Android has one only since 14, and that version does not bend between 1 and its first table at 1.15; up
 * to 13 an sp is simply so many times larger. From 15 on both give the same number. (Compose 1.13.1 against
 * `FontScaleConverterFactory` of Android 14, 15 and 16, run side by side.)
 */
internal fun phoneDensity(density: Float, phone: Float, android: Int = Build.VERSION.SDK_INT): Density {
    val fontScale = phone.coerceIn(SMALLEST, LARGEST)
    if (fontScale > 1f && (android < 34 || android == 34 && fontScale < FIRST_TABLE)) enlargePlainly(fontScale)
    return Density(density, fontScale)
}

/** The letters of a file's type (10 sp) would come under 8 dp, the least that a WebView draws. */
internal const val SMALLEST = .8f
/** The largest that Android's settings offer and its table is made for: above it a title of 30 sp would jump from 38 dp to 60. */
internal const val LARGEST = 2f

/** `FontScaleConverterFactory` of Android 14: below it a plain factor. */
private const val FIRST_TABLE = 1.15f

/**
 * Puts a table without a bend into Compose's own list, for this [fontScale]. A density of our own that converts in another way would not
 * do: a text is measured by its layout node, and that takes only the two numbers of a density and asks this list again.
 *
 * The list is public for Compose's own modules only. Should an update of Compose close or change it, this does not compile or
 * `HelpersTest` fails.
 */
@SuppressLint("RestrictedApi")
private fun enlargePlainly(fontScale: Float) {
    val key = (fontScale * 100).toInt()          // FontScaleConverterFactory.getKey
    val plain = FontScaleConverterTable(floatArrayOf(1f), floatArrayOf(fontScale))
    synchronized(FontScaleConverterFactory) {
        val tables = FontScaleConverterFactory.sLookupTables
        // a changed copy, as Compose does it: others may be reading
        if (tables[key] != plain) FontScaleConverterFactory.sLookupTables = tables.clone().apply { put(key, plain) }
    }
}
