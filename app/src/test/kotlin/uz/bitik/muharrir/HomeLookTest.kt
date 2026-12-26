package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Which home page there is: the new one, unless the user or a crash says otherwise. Every `look()` is another start of the app. */
class HomeLookTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 5_000L
    private fun look(version: Int = 50) = HomeLook(folder.root, version) { now }
    private val broken = IllegalStateException("x")
    /** As on nearly every phone. */
    @Before fun `the page has run here`() = look().pageRuns()

    @Test fun `the new one is there for everybody, who chose the old one keeps it after an update too, until the new one is chosen`() {
        assertTrue(look().isNative)
        assertTrue(look().choose(old = true)); assertTrue("again", look().choose(old = true))
        assertFalse(look().isNative); assertFalse(look(51).isNative)
        assertTrue(look(51).choose(old = false)); assertTrue(look(51).isNative)
        assertEquals("nothing else is left behind", listOf("page.runs"), folder.root.list()!!.toList())
    }

    @Test fun `a crash as it comes up brings the old one, in this version`() {
        look().run { comesUp(); now += 300; assertTrue(isNative); assertTrue(crashed(broken)); assertFalse("one crash is told once", crashed(broken)) }
        assertFalse(look().isNative); assertTrue("the next version tries again", look(51).isNative)
        assertTrue("so does whoever asks for it", look().choose(old = false)); assertTrue(look().isNative)
    }

    @Test fun `any other crash changes nothing`() {
        look().run { assertFalse("the old one, or a file from another app", crashed(broken)) }
        look().run { comesUp(); now += HomeLook.COMES_UP_MS; assertFalse("it has long been there", crashed(broken)) }
        look().run { comesUp(); works(); assertFalse("a document is opened", crashed(broken)) }
        look().run {
            comesUp(); val web = RuntimeException("no WebView").apply { stackTrace = arrayOf(StackTraceElement("android.webkit.WebViewFactory", "getProvider", "WebViewFactory.java", 1)) }
            assertFalse("no WebView: the old one needs it even more", crashed(web)); assertFalse(crashed(RuntimeException(web)))
        }
        assertTrue(look().isNative)
    }

    @Test fun `where the page has never run nothing leads to the old one, which would be a blank screen`() {
        folder.root.listFiles()!!.forEach { it.delete() }
        look().run { assertFalse(hasOld); assertFalse(choose(old = true)); comesUp(); assertFalse(crashed(broken)) }
        assertTrue(look().isNative)
        look().run { pageRuns(); pageRuns(); assertTrue(hasOld) }
        assertTrue("remembered", look(51).hasOld); assertTrue(look().choose(old = true)); assertFalse(look().isNative)
    }

    @Test fun `what cannot be written changes nothing`() {
        val nowhere = HomeLook(File(folder.root, "none"), 50) { now }
        nowhere.pageRuns(); assertFalse(nowhere.hasOld); assertFalse(nowhere.choose(old = true)); nowhere.comesUp(); assertFalse(nowhere.crashed(broken)); assertTrue(nowhere.isNative)
    }
}
