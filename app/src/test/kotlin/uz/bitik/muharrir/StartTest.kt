package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * Compose is 2000 classes, and Android loads a class when code that names it is run or checked. A file opened from Telegram shows no
 * native screen, and neither does the start of the app yet: so nothing in this module may name Compose, or a module that is drawn
 * with it, except the classes listed here. They are what is loaded when a native screen is really wanted.
 */
class StartTest {
    private val nativeScreens = emptySet<String>()

    private val drawn = listOf("androidx/compose/", "uz/bitik/design/", "uz/bitik/home/")

    @Test
    fun nothingNamesComposeBeforeItIsNeeded() {
        val classes = ourClasses()
        assertTrue("MainActivity is not among ${classes.keys}", "MainActivity" in classes && "StoreHost" in classes && "WebHost" in classes)
        // a class file holds every name that its code uses as plain text
        val naming = classes.filterValues { bytes -> String(bytes, Charsets.ISO_8859_1).let { text -> drawn.any { it in text } } }.keys
        assertEquals("classes that load Compose", nativeScreens, naming.map { it.substringBefore('$') }.toSet())
    }

    /** Read, not loaded: they are written for Android. */
    private fun ourClasses(): Map<String, ByteArray> {
        val folder = "uz/bitik/muharrir/"
        return System.getProperty("java.class.path").split(File.pathSeparator).map(::File).flatMap { place ->
            when {
                place.isDirectory -> place.resolve(folder).listFiles { f -> f.extension == "class" }.orEmpty().map { it.nameWithoutExtension to it.readBytes() }
                place.extension == "jar" -> ZipFile(place).use { zip ->
                    zip.entries().asSequence().filter { it.name.startsWith(folder) && it.name.endsWith(".class") }
                        .map { it.name.removePrefix(folder).removeSuffix(".class") to zip.getInputStream(it).readBytes() }.toList()
                }
                else -> emptyList()
            }
        }.toMap().filterKeys { !it.endsWith("Test") && "Test$" !in it }
    }
}
