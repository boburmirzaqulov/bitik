package uz.bitik.muharrir

import android.webkit.ValueCallback

/**
 * Between a screen and its page. There may be no page (not made yet, or its renderer is gone), it may still be loading, or it may be
 * another one than the page that asked: whoever speaks to a page does it through here and need not know. No WebView in it,
 * so every order of events can be tested (PageQueueTest). Used on the main thread only.
 */
internal class PageQueue(private val home: String, private val showFile: (json: String) -> String) {
    /** One WebView, and with it everything that is bound to it. */
    interface Page {
        fun run(script: String, answer: ValueCallback<String>?)
        fun url(): String?
        fun load(url: String)
    }

    private var page: Page? = null
    /** The home page has said that it can take a file. */
    var isReady = false
        private set
    /** The file to show, as the page takes it (JSON), until [deliver] has handed it over. A newer one takes its place. */
    var waiting: String? = null

    val isThere get() = page != null

    fun attach(page: Page) { this.page = page; isReady = false }
    fun detach() { page = null; isReady = false }

    /** [from] loads something: the home page has to say again that it is ready. */
    fun started(from: Page) { if (from === page) isReady = false }

    /** false: it is a page that is no longer there. */
    fun ready(from: Page): Boolean { if (from !== page) return false; isReady = true; return true }

    /** Without a page there is nobody to tell. */
    fun tell(script: String) { page?.run(script, null) }

    /** Without a page the answer is null, at once: Back must work before there is one. */
    fun ask(script: String, answer: ValueCallback<String>) { page?.run(script, answer) ?: answer.onReceiveValue(null) }

    /** What a page had asked for, possibly long ago: only for that page. Its number may mean something else to another one. */
    fun answer(to: Page, script: String) { if (to === page) to.run(script, null) }

    /** Shows the waiting file if that is possible now, and answers it then. From the editor the home page is loaded first. */
    fun deliver(): String? {
        val json = waiting ?: return null
        val p = page ?: return null
        val url = p.url()
        if (url != null && !url.contains("/index.html")) { p.load(home); return null }
        if (!isReady) return null
        waiting = null
        p.run(showFile(json), null)
        return json
    }
}
