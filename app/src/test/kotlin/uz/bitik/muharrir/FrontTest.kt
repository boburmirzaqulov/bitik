package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** The native home page and the WebView: which is in front, in every order in which taps, Back and the page can come. */
class FrontTest {
    private val seen = ArrayList<String>()
    private val front = Front(object : Front.Stage {
        override fun home() { seen += "home" }
        override fun opening(cover: Boolean) { seen += if (cover) "covered" else "opening" }
        override fun page() { seen += "page" }
        override fun clear() { seen += "clear" }
        override fun documents() { seen += "documents" }
    })
    private fun saw(vararg what: String) { assertEquals(what.toList(), seen); seen.clear() }
    private fun at(at: Front.At) = assertEquals(at, front.at)

    @Test fun `a file is opened and closed`() {
        front.document(); saw("opening"); front.shown(); saw("page"); front.closed(); saw("home"); at(Front.At.HOME)
    }

    @Test fun `a file tapped before there is a page waits through its start`() {
        front.document(); front.started(index = true); saw("opening"); at(Front.At.OPENING)
        front.shown(); saw("page")
    }

    @Test fun `the page that is made for later changes nothing`() {
        front.started(index = true); front.nothingToShow(); saw()
    }

    @Test fun `after Back what was opened does not come any more`() {
        front.document(); front.home(); saw("opening", "home")
        front.shown(); saw("clear"); at(Front.At.HOME)
        front.closed(); saw()          // the page has closed it: the home page stays as it is
    }

    @Test fun `the editor from the home page and back`() {
        front.other(); front.started(index = false); saw("opening", "page")
        front.started(index = true); saw("home")
        front.nothingToShow(); saw()
    }

    @Test fun `the editor is asked for while the first page is still loading`() {
        front.other(); front.started(index = true); front.nothingToShow(); saw("opening")          // both are of the page that is about to go
        front.started(index = false); saw("page")
    }

    @Test fun `Back before the editor is there`() {
        front.other(); front.home(); seen.clear()
        front.started(index = false); saw("clear"); front.started(index = true); saw(); at(Front.At.HOME)
    }

    @Test fun `from a document to the editor, and back to the home page`() {
        front.document(); front.shown(); seen.clear()
        front.started(index = false); saw(); at(Front.At.PAGE)
        front.started(index = true); saw("home")
    }

    @Test fun `from one document to the next there is no home page in between`() {
        front.document(); front.shown(); front.document(); seen.clear()
        front.closed(); saw(); at(Front.At.OPENING)
        front.shown(); saw("page")
    }

    @Test fun `a newer file covers the one that is open`() {
        front.document(); front.shown(); seen.clear()
        front.document(); saw("covered"); front.document(); saw("covered")
        front.home(); front.document(); saw("home", "opening")
    }

    @Test fun `the page becomes ready while a file is still being looked up`() {
        front.lookUp(); front.started(index = true); front.nothingToShow(); saw("opening"); at(Front.At.OPENING)
        front.document(); front.shown(); saw("opening", "page")
        front.closed(); front.lookUp(); seen.clear(); front.notFound(); saw("home")
        front.lookUp(); front.home(); seen.clear(); front.notFound(); saw()
    }

    @Test fun `a page that goes while a file is still being looked up is not missed`() {
        front.lookUp(); assertEquals(false, front.needsPage)
        for (ask in listOf(front::document, front::other, front::restore)) { ask(); assertEquals(true, front.needsPage) }
        front.document(); front.shown(); assertEquals(true, front.needsPage)
        front.home(); assertEquals(false, front.needsPage)
    }

    @Test fun `what was left comes while the next file is still being looked up`() {
        front.document(); front.home(); front.lookUp(); seen.clear()
        front.shown(); saw("clear"); front.closed(); saw(); at(Front.At.OPENING)
        front.document(); front.shown(); saw("opening", "page")
    }

    @Test fun `the editor is left before it is there, and a file is tapped`() {
        for (ask in listOf(front::lookUp, front::document)) {
            front.other(); front.home(); ask(); seen.clear()
            front.started(index = false); saw("documents"); at(Front.At.OPENING)
            front.started(index = true); saw()
            front.document(); front.shown(); front.closed(); seen.clear()
        }
    }

    @Test fun `what is restored has no home page before it, and falls back to one`() {
        front.restore(); saw("covered"); front.notRestored(); saw("home")
        front.restore(); front.started(index = true); front.started(index = false); saw("covered", "page")          // the editor
        front.closed(); front.restore(); front.document(); seen.clear(); front.notRestored(); saw(); at(Front.At.OPENING)          // a newer one is on its way
    }

    /** Whatever happens: a tap always leads somewhere, Back always leads to the home page, and what was left is never shown. */
    @Test fun `any order`() {
        for (seed in 1..3000) {
            val random = Random(seed)
            var asked = ""          // the last thing that was asked for, until there is a home page again
            val any = Front(object : Front.Stage {
                override fun home() { asked = "" }
                override fun opening(cover: Boolean) {}
                override fun page() { assertEquals("seed $seed: a page that nobody can have now", true, asked in listOf("document", "other", "restore")) }
                override fun clear() { assertEquals("seed $seed: something that is wanted is closed", true, asked.isEmpty() || asked == "lookUp") }
                override fun documents() { assertEquals("seed $seed: a document is not what is wanted", true, asked == "document" || asked == "lookUp") }
            })
            repeat(30) {
                val was = asked; val wasAt = any.at
                fun ask(what: String, go: () -> Unit) { asked = what; go() }
                val step = random.nextInt(12)
                when (step) {
                    0 -> ask("document", any::document); 1 -> ask("other", any::other); 2 -> ask("restore", any::restore); 3 -> ask("lookUp", any::lookUp)
                    4 -> any.started(true); 5 -> any.started(false); 6 -> any.shown(); 7 -> any.closed(); 8 -> any.nothingToShow(); 9 -> any.notFound(); 10 -> any.notRestored()
                    else -> any.home()
                }
                if (was == "lookUp" && wasAt == Front.At.OPENING && step in 4..8) assertEquals("seed $seed: what the page says ends a look-up", Front.At.OPENING, any.at)
                assertEquals("seed $seed", asked.isEmpty(), any.at == Front.At.HOME)
            }
        }
    }
}
