package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * Compose is 2000 classes, and Android loads a class when code that names it is run or checked. A file opened from Telegram shows no
 * native screen, and neither does the start of the app while its home page is the web one (HomeLook): so nothing in this module may name Compose, or a module that is drawn
 * with it, except the classes listed here. They are what is loaded when a native screen is really wanted.
 */
class StartTest {
    private val nativeScreens = setOf("PhoneHome", "PhoneViewer")

    private val drawn = listOf("androidx/compose/", "uz/bitik/design/", "uz/bitik/home/", "uz/bitik/viewer/")

    @Test
    fun nothingNamesComposeBeforeItIsNeeded() {
        val classes = ourClasses()
        assertTrue("MainActivity is not among ${classes.keys}", "MainActivity" in classes && "StoreHost" in classes && "WebHost" in classes)
        // a class file holds every name that its code uses as plain text
        val naming = classes.filterValues { bytes -> String(bytes, Charsets.ISO_8859_1).let { text -> drawn.any { it in text } } }.keys
        assertEquals("classes that load Compose", nativeScreens, naming.map { it.substringBefore('$') }.toSet())
    }

    /** Back has one owner, MainActivity.handleBack: what registers with ComponentActivity's dispatcher is heard on Android 13 and later only, beside that and in an order of its own. */
    @Test
    fun nobodyElseTakesBack() {
        val all = ourClasses() + ourClasses("uz/bitik/home/") + ourClasses("uz/bitik/viewer/") + ourClasses("uz/bitik/design/")
        assertTrue("the native pages are not among ${all.keys.size} classes", "HomeModel" in all && "ViewerPanels" in all && "BitikTheme" in all)
        val others = listOf("androidx/activity/OnBackPressed", "androidx/activity/compose/", "androidx/navigationevent/", "onBackPressedDispatcher", "getOnBackPressedDispatcher")
        val taking = all.filterValues { bytes -> String(bytes, Charsets.ISO_8859_1).let { text -> others.any { it in text } } }.keys
        assertEquals("classes that know another way for Back", emptySet<String>(), taking)
    }

    /** Read, not loaded: they are written for Android. */
    private fun ourClasses(folder: String = "uz/bitik/muharrir/"): Map<String, ByteArray> {
        return System.getProperty("java.class.path").orEmpty().split(File.pathSeparator).map(::File).flatMap { place ->
            when {
                place.isDirectory -> place.resolve(folder).walk().filter { it.extension == "class" }.map { it.relativeTo(place.resolve(folder)).path.removeSuffix(".class") to it.readBytes() }.toList()
                place.extension == "jar" -> ZipFile(place).use { zip ->
                    zip.entries().asSequence().filter { it.name.startsWith(folder) && it.name.endsWith(".class") }
                        .map { it.name.removePrefix(folder).removeSuffix(".class") to zip.getInputStream(it).readBytes() }.toList()
                }
                else -> emptyList()
            }
        }.toMap().filterKeys { !it.endsWith("Test") && "Test$" !in it }
    }
}
