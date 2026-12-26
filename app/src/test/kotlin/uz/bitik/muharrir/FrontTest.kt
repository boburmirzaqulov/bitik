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

    @Test fun `what is restored has no home page before it, and falls back to one`() {
        front.document(cover = true); saw("covered"); front.nothingToShow(); saw("home")
    }

    /** Whatever happens: a tap always leads somewhere, Back always leads to the home page, and what was left is never shown. */
    @Test fun `any order`() {
        for (seed in 1..3000) {
            val random = Random(seed)
            var asked = false
            val any = Front(object : Front.Stage {
                override fun home() { asked = false }
                override fun opening(cover: Boolean) { asked = true }
                override fun page() { assertEquals("seed $seed: a page that nobody asked for", true, asked) }
                override fun clear() { assertEquals("seed $seed: something that was asked for is closed", false, asked) }
            })
            repeat(30) {
                when (random.nextInt(8)) {
                    0 -> any.document(); 1 -> any.other(); 2 -> any.started(true); 3 -> any.started(false)
                    4 -> any.shown(); 5 -> any.closed(); 6 -> any.nothingToShow(); else -> any.home()
                }
                assertEquals("seed $seed", asked, any.at != Front.At.HOME)
            }
        }
    }
}
