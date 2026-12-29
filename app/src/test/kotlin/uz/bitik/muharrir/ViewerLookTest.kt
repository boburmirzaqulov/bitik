package uz.bitik.muharrir

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ViewerLookTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 1000L
    private fun start(version: Int = 46) = ViewerLook(folder.root, version) { now }

    @Test
    fun aFailureAsTheyComeUpBringsThePagesOwnForThisVersion() {
        val first = start()
        assertTrue(first.isNative)
        first.comesUp()
        assertTrue(first.crashed(IllegalStateException()))
        assertTrue("what the page was told holds until the process ends", first.isNative)
        assertFalse(start().isNative)
        assertFalse("not for one start only", start().isNative)
        assertTrue("the next version tries again", start(47).isNative)
    }

    @Test
    fun whatIsNotTheirFaultDoesNotCount() {
        val look = start()
        assertFalse("before they are made", look.crashed(IllegalStateException()))
        look.comesUp(); look.works()
        assertFalse("after they were drawn", look.crashed(IllegalStateException()))
        look.comesUp(); now += ViewerLook.COMES_UP_MS
        assertFalse("long after", look.crashed(IllegalStateException()))
        look.comesUp()
        val web = IllegalStateException(RuntimeException().apply { stackTrace = arrayOf(StackTraceElement("android.webkit.WebViewFactory", "getProvider", null, 1)) })
        assertFalse("the WebView's own", look.crashed(web))
        assertTrue(start().isNative)
    }
}
