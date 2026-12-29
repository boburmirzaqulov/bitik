package uz.bitik.muharrir

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Which crash is told of as the home page's. */
class HomeWatchTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 5_000L
    private val watch = HomeWatch { now }
    private val broken = IllegalStateException("x")

    @Test fun `a crash as it comes up is its own, and is told once`() {
        watch.comesUp(); now += HomeWatch.COMES_UP_MS - 1
        assertTrue(watch.crashed(broken)); assertFalse(watch.crashed(broken))
    }

    @Test fun `any other crash is not`() {
        assertFalse("a file from another app: there is no home page", watch.crashed(broken))
        watch.comesUp(); now += HomeWatch.COMES_UP_MS; assertFalse("it has long been there", watch.crashed(broken))
        watch.comesUp(); watch.works(); assertFalse("a document is opened", watch.crashed(broken))
        val web = RuntimeException("no WebView").apply { stackTrace = arrayOf(StackTraceElement("android.webkit.WebViewFactory", "getProvider", "WebViewFactory.java", 1)) }
        watch.comesUp(); assertFalse("the WebView could not be made", watch.crashed(web)); assertFalse(watch.crashed(RuntimeException(web)))
    }

    /** Whoever comes from 3.14 with the old home page chosen, or after a crash, gets this one like everybody. */
    @Test fun `what 3_14 noted about its two home pages goes, and nothing else`() {
        for (name in listOf("home.old", "home.failed", "page.runs", "viewer.failed", "bitik.store")) File(folder.root, name).writeText("50")
        HomeWatch.forgetTheOldOne(folder.root); HomeWatch.forgetTheOldOne(folder.root)
        assertEquals(listOf("bitik.store", "viewer.failed"), folder.root.list()!!.sorted())
    }
}
