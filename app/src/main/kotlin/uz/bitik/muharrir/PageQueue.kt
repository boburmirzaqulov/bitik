package uz.bitik.muharrir

import android.webkit.ValueCallback

/**
 * Between a screen and its page. There may be no page (not made yet, or its renderer is gone), it may still be loading, or it may be
 * another one than the page that asked: whoever speaks to a page does it through here and need not know. No WebView in it,
 * so every order of events can be tested (PageQueueTest). Used on the main thread only, but for [isCurrent].
 */
internal class PageQueue(private val home: String, private val showFile: (json: String) -> String) {
    /** One WebView, and with it everything that is bound to it. */
    interface Page {
        fun run(script: String, answer: ValueCallback<String>?)
        fun url(): String?
        fun load(url: String)
    }

    @Volatile private var page: Page? = null
    /** Questions that wait for their answer. */
    private val asked = LinkedHashSet<ValueCallback<String>>()
    /** The home page has said that it can take a file. */
    var isReady = false
        private set
    private var leaving = false
    /** The file to show, as the page takes it (JSON), until [deliver] has handed it over. A newer one takes its place. */
    var waiting: String? = null

    val isThere get() = page != null

    /** false: what this page says comes late, there is another one now or none. From any thread. */
    fun isCurrent(page: Page) = page === this.page

    fun attach(page: Page) { this.page = page; isReady = false; leaving = false }
    fun detach() { page = null; isReady = false }

    /** The page is gone and the screen goes on without it: what was asked will never be answered, and gets null now. */
    fun abandon() { detach(); for (a in asked.toList()) a.onReceiveValue(null) }

    /** [from] loads something: the home page has to say again that it is ready. */
    fun started(from: Page) { if (from === page) { isReady = false; leaving = false } }

    /** Another page is to be loaded: what is handed over from now on would go with the old one. */
    fun leave() { isReady = false; leaving = true }

    /** false: it is a page that is no longer there, or about to go. */
    fun ready(from: Page): Boolean { if (from !== page || leaving) return false; isReady = true; return true }

    /** Without a page there is nobody to tell. */
    fun tell(script: String) { page?.run(script, null) }

    /** Without a page the answer is null, at once: Back must work before there is one. */
    fun ask(script: String, answer: ValueCallback<String>) {
        val p = page ?: return answer.onReceiveValue(null)
        val once = object : ValueCallback<String> { override fun onReceiveValue(value: String?) { if (asked.remove(this)) answer.onReceiveValue(value) } }
        asked += once
        p.run(script, once)
    }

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
