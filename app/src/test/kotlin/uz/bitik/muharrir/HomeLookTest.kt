package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Which home page there is: the new one, unless the user or a crash says otherwise. Every `look()` is another process of the app. */
class HomeLookTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 5_000L
    private fun look(version: Int = 50) = HomeLook(folder.root, version) { now }
    private val broken = IllegalStateException("x")
    /** As on nearly every phone. */
    @Before fun `the page has run here`() = look().pageRuns()

    @Test fun `the new one is there for everybody, who chose the old one keeps it after an update too, until the new one is chosen`() {
        assertTrue(look().startsNative())
        assertTrue(look().choose(old = true)); assertTrue("again", look().choose(old = true))
        assertFalse(look().startsNative()); assertFalse(look(51).startsNative())
        assertTrue(look(51).choose(old = false)); assertTrue(look(51).startsNative())
        assertEquals("nothing else is left behind", listOf("page.runs"), folder.root.list()!!.toList())
    }

    @Test fun `a crash as it comes up brings the old one, in this version`() {
        look().run { comesUp(); now += 300; assertTrue(startsNative()); assertTrue(crashed(broken)); assertFalse("one crash is told once", crashed(broken)) }
        assertFalse(look().startsNative()); assertTrue("the next version tries again", look(51).startsNative())
        assertTrue("so does whoever asks for it", look().choose(old = false)); assertTrue(look().startsNative())
    }

    @Test fun `any other crash changes nothing`() {
        look().run { assertFalse("the old one, or a file from another app", crashed(broken)) }
        look().run { comesUp(); now += HomeLook.COMES_UP_MS; assertFalse("it has long been there", crashed(broken)) }
        look().run { comesUp(); works(); assertFalse("a document is opened", crashed(broken)) }
        look().run {
            comesUp(); val web = RuntimeException("no WebView").apply { stackTrace = arrayOf(StackTraceElement("android.webkit.WebViewFactory", "getProvider", "WebViewFactory.java", 1)) }
            assertFalse("no WebView: the old one needs it even more", crashed(web)); assertFalse(crashed(RuntimeException(web)))
        }
        assertTrue(look().startsNative())
    }

    private fun `no page has run`() = folder.root.listFiles()!!.forEach { it.delete() }
    private fun `the native one crashes`() = look().run { assertTrue(startsNative()); comesUp(); assertTrue(crashed(broken)) }

    /** The page is made after the first picture of the native one, so whoever is updated to it or new has none yet. */
    @Test fun `it crashes before any page has run, the old one is shown and stays when its page runs`() {
        `no page has run`(); `the native one crashes`()
        look().run { assertFalse(startsNative()); assertFalse("asked again in the same start", startsNative()); pageRuns(); assertFalse(startsNative()) }
        assertFalse(look().startsNative()); assertFalse(look().startsNative()); assertTrue("the next version tries again", look(51).startsNative())
        look().run { assertFalse(startsNative()); assertTrue(choose(old = false)); assertTrue("in the same start", startsNative()) }
        assertTrue(look().startsNative())
    }

    @Test fun `it crashes and the page does not run either, so they take turns and nobody is left with a blank screen`() {
        `no page has run`()
        repeat(3) { `the native one crashes`(); assertFalse("the old one, on trust", look().startsNative()) }
        assertTrue("its page never came: back to the native one", look().startsNative()); assertTrue("which works now", look().startsNative())
        assertEquals("nothing is left behind", emptyList<String>(), folder.root.list()!!.toList())
    }

    /** A file from another app is opened after the crash: its page keeps its journal, or not, by what the home page will be, and nobody has seen that yet. */
    @Test fun `whoever only asks does not use up the start on trust`() {
        `no page has run`(); `the native one crashes`()
        look().run { assertFalse(isNative); assertFalse(isNative) }
        look().run { assertFalse(isNative); assertFalse("the launcher's screen in the same process", startsNative()); assertFalse("which has the old one", isNative) }
        look().run { assertTrue("its page never came", isNative); assertTrue(isNative) }
        assertTrue(look().startsNative()); assertEquals("nothing is left behind", emptyList<String>(), folder.root.list()!!.toList())
    }

    @Test fun `where the page has never run nobody can choose the old one, which would be a blank screen`() {
        `no page has run`()
        look().run { assertFalse(hasOld); assertFalse(choose(old = true)) }
        assertTrue(look().startsNative())
        look().run { pageRuns(); pageRuns(); assertTrue(hasOld) }
        assertTrue("remembered", look(51).hasOld); assertTrue(look().choose(old = true)); assertFalse(look().startsNative())
    }

    @Test fun `what cannot be written changes nothing`() {
        val nowhere = HomeLook(File(folder.root, "none"), 50) { now }
        nowhere.pageRuns(); assertFalse(nowhere.hasOld); assertFalse(nowhere.choose(old = true)); nowhere.comesUp(); assertFalse(nowhere.crashed(broken)); assertTrue(nowhere.startsNative())
    }
}
