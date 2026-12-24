package uz.bitik.design

import java.lang.reflect.Modifier

/**
 * The tokens of :core:design by name ("dimens.Home.logo"), read from the compiled classes, so that the test sees every
 * token that exists and not only those somebody remembered to list. Colours are 0xAARRGGBB, sizes are px at density 1.
 */
class Tokens(dark: Boolean) {
    private val all: Map<String, Any> = buildMap {
        read("colors", if (dark) BitikColors.Dark else BitikColors.Light)
        read("type", BitikType); read("space", BitikSpace); read("dimens", BitikDimens); read("shapes", BitikShapes)
        read("shadows", BitikShadows); read("motion", BitikMotion); read("opacity", BitikOpacity)
        read("night", BitikNightReading)
    }
    val names: Set<String> get() = all.keys
    operator fun get(name: String): Any? = all[name]

    private fun MutableMap<String, Any>.read(path: String, holder: Any) {
        for (f in holder.javaClass.declaredFields) {
            if (f.name == "INSTANCE" || f.name == "Companion" || f.name.startsWith("$") || f.name == "Light" || f.name == "Dark" || f.name == "isDark") continue
            f.isAccessible = true
            val v = f.get(if (Modifier.isStatic(f.modifiers)) null else holder)!!
            when {
                v is FloatArray -> {}          // the colour matrices of BitikNightReading: NightReadingTest
                v is BitikFileColors || v is FileTypeColors -> read("$path.${f.name}", v)
                // an inline Color is a long, a Dp is a float
                v is Long -> put("$path.${f.name}", androidx.compose.ui.graphics.Color(v.toULong()).let { argb(it) })
                else -> put("$path.${f.name}", v)
            }
        }
        for (c in holder.javaClass.declaredClasses) {
            val inner = c.declaredFields.firstOrNull { it.name == "INSTANCE" } ?: continue
            read("$path.${c.simpleName}", inner.get(null)!!)
        }
    }
}

/** Without `toArgb()` on purpose: the four components as they are stored. */
fun argb(c: androidx.compose.ui.graphics.Color): Int {
    fun q(x: Float) = Math.round(x * 255)
    return q(c.alpha) shl 24 or (q(c.red) shl 16) or (q(c.green) shl 8) or q(c.blue)
}
