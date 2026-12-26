package uz.bitik.muharrir

import android.webkit.ValueCallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a screen says to its page, in every order in which the page can come, go and be replaced. */
class PageQueueTest {
    private val home = "https://app/index.html"
    private val q = PageQueue(home) { "show($it)" }

    private inner class Page(var url: String? = home) : PageQueue.Page {
        val said = ArrayList<String>()
        val asked = ArrayList<ValueCallback<String>>()
        override fun run(script: String, answer: ValueCallback<String>?) { said += script; if (answer != null) asked += answer }
        override fun url() = url
        override fun load(url: String) { said += "load"; this.url = url; q.started(this) }
    }

    @Test fun `a file tapped before there is a page waits for it, and is shown once`() {
        q.waiting = "1"
        assertNull(q.deliver())
        val page = Page(url = null)          // a WebView that has not begun to load has no address
        q.attach(page); assertNull(q.deliver())
        page.url = home; q.started(page); assertNull("it is loading", q.deliver())
        assertTrue(q.ready(page))
        assertEquals("1", q.deliver()); assertNull(q.deliver())
        assertEquals(listOf("show(1)"), page.said)
    }

    @Test fun `of two files that wait the newer one is shown`() {
        val page = Page(); q.attach(page)
        q.waiting = "1"; q.deliver(); q.waiting = "2"; q.deliver()
        q.ready(page); assertEquals("2", q.deliver())
        assertEquals(listOf("show(2)"), page.said)
    }

    @Test fun `from the editor the home page is loaded first, and shows the file when it is ready again`() {
        val page = Page(); q.attach(page); q.ready(page)
        page.url = "https://app/editor.html"; q.started(page)
        q.waiting = "1"; assertNull(q.deliver())
        assertEquals(listOf("load"), page.said); assertFalse(q.isReady)
        q.ready(page); assertEquals("1", q.deliver())
        assertEquals(listOf("load", "show(1)"), page.said)
    }

    @Test fun `a page that is about to go gets no file any more, also when it says only now that it is ready`() {
        val page = Page(); q.attach(page); q.ready(page)
        q.leave(); q.waiting = "1"; assertNull(q.deliver())
        assertFalse(q.ready(page)); assertNull(q.deliver())
        page.url = "https://app/editor.html"; q.started(page); page.load(home)
        assertTrue(q.ready(page)); assertEquals("1", q.deliver())
        assertEquals(listOf("load", "show(1)"), page.said)
    }

    @Test fun `without a page Back gets its answer at once, and what is only told is dropped`() {
        val answers = ArrayList<String?>()
        q.ask("back") { answers += it }
        assertEquals(listOf<String?>(null), answers)
        q.tell("saved")
        val page = Page(); q.attach(page)
        assertEquals("nothing is said later that was meant for nobody", emptyList<String>(), page.said)
        q.ask("back") { answers += it }; page.asked.single().onReceiveValue("true")
        assertEquals(listOf(null, "true"), answers)
        q.detach(); assertFalse(q.isThere)
        q.ask("back") { answers += it }; assertEquals(listOf(null, "true", null), answers)
    }

    @Test fun `an answer reaches the page that asked and no other`() {
        val old = Page(); q.attach(old)
        q.answer(old, "cb(1)"); assertEquals(listOf("cb(1)"), old.said)
        q.detach(); q.answer(old, "cb(2)")
        val new = Page(); q.attach(new)
        q.answer(old, "cb(3)"); q.answer(new, "cb(4)")
        assertEquals(listOf("cb(1)"), old.said); assertEquals(listOf("cb(4)"), new.said)
    }

    @Test fun `a page that is gone says nothing about the one that is there`() {
        val old = Page(); q.attach(old); q.ready(old)
        val new = Page(); q.attach(new)
        assertFalse("a new page has to say it itself", q.isReady)
        q.waiting = "1"
        assertFalse(q.ready(old)); assertFalse(q.isReady); assertNull(q.deliver())
        assertTrue(q.ready(new)); q.started(old); assertTrue(q.isReady)
        assertEquals("1", q.deliver()); assertEquals(listOf("show(1)"), new.said)
        q.detach(); assertFalse(q.isReady)
    }

    @Test fun `when the page is gone for good every open question is answered with nothing, once`() {
        val page = Page(); q.attach(page); q.ready(page)
        val answers = ArrayList<String?>()
        q.ask("a") { answers += it }; q.ask("b") { answers += it }
        page.asked[0].onReceiveValue("1")
        assertTrue(q.isCurrent(page))
        q.abandon()
        assertEquals(listOf("1", null), answers); assertFalse(q.isCurrent(page)); assertFalse(q.isReady)
        page.asked[1].onReceiveValue("late")
        assertEquals("its own answer comes too late", listOf("1", null), answers)
    }

    @Test fun `a question that is asked while the others are given up is for the next page`() {
        val page = Page(); q.attach(page)
        val answers = ArrayList<String?>()
        q.ask("a") { q.ask("again") { a -> answers += a } }
        q.abandon(); assertEquals(listOf<String?>(null), answers)
    }
}
