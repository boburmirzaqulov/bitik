package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.bitik.rules.Family
import uz.bitik.rules.viewer.ShownCard

class CardPlaceTest {
    private val drawn = ArrayList<() -> Unit>()
    private var on: Long? = null
    private val place = CardPlace({ drawn += it }) { on = it?.d }
    private fun card(d: Long) = ShownCard(d, "BIN", Family.OTHER, "a.bin", false, emptyList(), "", emptyList())
    private fun put(d: Long?, isHidden: Boolean = false) = place.put(d?.let(::card), isHidden)

    @Test fun aCardComesAtOnceAndGoesWhenThePageHasDrawnWhatFollows() {
        put(1); assertEquals(1L, on)
        put(null); assertEquals("the page's old card would be seen", 1L, on)
        put(null); assertEquals("it was asked already", 1, drawn.size)
        drawn[0](); assertEquals(null, on)
    }

    @Test fun aLateAnswerOfThePageTakesNoLaterCardAway() {
        put(1); put(null); put(2); assertEquals(2L, on)
        drawn[0](); assertEquals("a late answer", 2L, on)
        put(null); drawn[0](); assertEquals("the page has not drawn what follows the second one", 2L, on)
        drawn[1](); assertEquals(null, on)
    }

    @Test fun underTheHomePageNothingIsWaitedFor() {
        put(1); put(null, isHidden = true); assertEquals(null, on); assertEquals(0, drawn.size)
        put(1); put(null); put(null, isHidden = true); assertEquals(null, on)
        put(3); drawn[0](); assertEquals(3L, on)
    }

    @Test fun withoutACardThePageIsNotAsked() { put(null); put(null); assertEquals(0, drawn.size) }
}
