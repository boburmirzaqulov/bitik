package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which frames of a crash the journal keeps: ours, from every module, and not what the compiler puts between them. As R8 writes them into the package. */
class JournalTest {
    private fun ours(name: String, file: String) = Journal.ours(StackTraceElement(name, "run", file, 7))
    private val map = "r8-map-id-7b74f7a88cb1a9bccadbe93f22b5f88adc3a0c9892639264560d3cba51d8ede3"

    @Test fun `every module is ours`() {
        val seen = listOf(
            "uz.bitik.muharrir.MainActivity" to "MainActivity.java", "uz.bitik.data.RoomLibraryStore" to "RoomLibraryStore.kt",
            "uz.bitik.home.HomeModel" to map, "uz.bitik.home.HomeFilesKt\$\$ExternalSyntheticLambda13" to map,
        )
        assertEquals(seen, seen.filter { (name, file) -> ours(name, file) })
    }

    @Test fun `what says nothing takes no line`() {
        val empty = listOf(
            "uz.bitik.muharrir.MainActivity\$\$ExternalSyntheticLambda4" to "D8\$\$SyntheticClass", "uz.bitik.data.JsonText\$\$ExternalSyntheticLambda0" to "D8\$\$SyntheticClass",
            "uz.bitik.muharrir.AppFiles\$\$ExternalSyntheticApiModelOutline0" to "R8\$\$SyntheticClass", "uz.bitik.home.HomeView\$\$ExternalSyntheticApiModelOutline0" to map,
            "androidx.compose.ui.Modifier" to map, "android.os.Handler" to "Handler.java",
        )
        assertEquals(emptyList<Any>(), empty.filter { (name, file) -> ours(name, file) })
    }
}
