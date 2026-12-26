package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test

class WarmUpTest {
    private var now = 5000L
    private var calm = true
    private val waits = ArrayDeque<Long>()
    private var times = 0
    private val it = WarmUp(object : WarmUp.Stage {
        override fun now() = now
        override fun later(ms: Long) { waits.addLast(now + ms) }
        override fun isCalm() = calm
        override fun warmUp() { times++ }
    })

    private fun passes(ms: Long) {
        val end = now + ms
        while (waits.isNotEmpty() && waits.first() <= end) { now = waits.removeFirst(); it.due() }
        now = end
    }

    @Test fun `as soon as the page is ready, and once for each time it is wanted`() {
        it.wanted(); it.wanted()
        assertEquals("not in the middle of what says so", 0, times)
        passes(0); assertEquals(1, times)
        passes(60000); assertEquals("nothing goes on by itself", 1, times); assertEquals(0, waits.size)
        it.wanted(); passes(0); assertEquals(2, times)
    }

    @Test fun `a second after the last touch, when the page comes while somebody scrolls`() {
        it.touched(); passes(300)
        it.wanted(); passes(699); assertEquals(0, times)
        passes(1); assertEquals(1, times)
    }

    @Test fun `not while somebody scrolls`() {
        it.touched(); it.wanted()
        repeat(10) { _ -> passes(400); it.touched() }
        assertEquals(0, times)
        passes(999); assertEquals(0, times)
        passes(1); assertEquals(1, times)
    }

    @Test fun `not with a document in front or before the page is ready, and again when it is told so`() {
        calm = false
        it.wanted(); passes(5000); assertEquals(0, times); assertEquals("it does not ask again and again", 0, waits.size)
        calm = true
        it.wanted(); passes(1000); assertEquals(1, times)
    }

    @Test fun `never again when Android has asked for memory`() {
        it.wanted(); it.memoryIsShort(); passes(5000)
        it.wanted(); passes(5000)
        assertEquals(0, times); assertEquals(0, waits.size)
    }
}
