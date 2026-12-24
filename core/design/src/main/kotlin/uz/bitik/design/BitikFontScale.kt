package uz.bitik.design

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
import androidx.compose.ui.unit.fontscaling.FontScaleConverterTable

/**
 * A density whose sp are as large as THIS phone makes them (`TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`), which is also what the
 * web side is given. [fontScale] is the phone's setting or a pinned one; the answer is the same for both.
 *
 * Compose alone does not do that on every phone. It carries Android's table of sizes in itself (small text grows more than large text)
 * and uses it on every version. Android has one only since 14, and that version does not bend between 1 and its first table at 1.15; up
 * to 13 an sp is simply so many times larger. From 15 on both give the same number. (Compose 1.13.1 against
 * `FontScaleConverterFactory` of Android 14, 15 and 16, run side by side.)
 */
internal fun phoneDensity(density: Float, fontScale: Float, android: Int = Build.VERSION.SDK_INT): Density {
    if (fontScale > 1f && (android < 34 || android == 34 && fontScale < FIRST_TABLE)) enlargePlainly(fontScale)
    return Density(density, fontScale)
}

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
