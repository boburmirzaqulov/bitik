package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test

/** Files that other apps send to a screen that has one already: which one it comes back to. */
class SentFilesTest {
    private var intent = ""
    private val sent = SentFiles<String> { intent = it }
    private fun came(name: String) = sent.came("token of $name", "json of $name", "intent of $name")
    private fun shown(name: String) = sent.isShown("token of $name")
    private fun comesBackTo(name: String) { assertEquals("json of $name", sent.json); assertEquals("intent of $name", intent) }

    @Test fun `the first one, also before the page has said anything`() {
        assertEquals(null, sent.json)
        came("a"); comesBackTo("a"); shown("a"); comesBackTo("a")
    }

    @Test fun `the next one when the page shows it`() {
        came("a"); shown("a"); came("b"); shown("b"); comesBackTo("b")
        shown("b"); comesBackTo("b")          // an entry inside it, or Back to its list
    }

    @Test fun `a table with unsaved changes that is kept`() {
        came("a"); shown("a"); came("b")
        shown("a"); comesBackTo("a")          // the page asks, and says that the table is still there
        shown("a"); comesBackTo("a")
    }

    @Test fun `a table that is given up only after the question`() {
        came("a"); shown("a"); came("b"); shown("a"); shown("b"); comesBackTo("b")
    }

    @Test fun `one more while the question is on the screen`() {
        came("a"); shown("a"); came("b"); shown("a"); came("c"); shown("a"); comesBackTo("a")
        shown("c"); comesBackTo("c")
    }

    @Test fun `made anew before the page has spoken, it is the newer one`() {
        came("a"); shown("a"); came("b"); assertEquals("intent of b", intent)
        sent.isShown(""); assertEquals("intent of b", intent)          // no document of the phone's: that says nothing about either
    }

    @Test fun `what was restored after a restart is neither, and the file of the intent stays the one to come back to`() {
        came("a"); sent.isShown("token of what was saved"); comesBackTo("a")
        came("b"); sent.isShown("token of what was saved"); comesBackTo("a")
    }
}
