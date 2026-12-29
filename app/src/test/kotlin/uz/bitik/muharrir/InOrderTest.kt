package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test

class InOrderTest {
    private val main = ArrayDeque<Runnable>()
    private val heard = mutableListOf<String>()
    private val order = InOrder { main += it }

    private fun facts(name: String) = order.newest { heard += name }
    private fun say(name: String) = order.say { heard += name }
    private fun run() { while (main.isNotEmpty()) main.removeFirst().run() }

    @Test
    fun onlyTheNewestFactsAreHeardWhenTheMainThreadIsBusy() {
        for (i in 1..50) facts("facts $i")
        assertEquals("one place in the queue", 1, main.size)
        run()
        assertEquals(listOf("facts 50"), heard)
        facts("later"); run()
        assertEquals(listOf("facts 50", "later"), heard)
    }

    /** The facts of document 6 would else be closed with document 5. */
    @Test
    fun newerFactsDoNotOvertakeWhatWasSaidBetween() {
        facts("facts of 5"); say("closed"); facts("facts of 6"); facts("more of 6"); say("page 2"); facts("last of 6")
        run()
        assertEquals(listOf("facts of 5", "closed", "more of 6", "page 2", "last of 6"), heard)
    }

    /** What is said while something is being heard comes after it and is not lost. */
    @Test
    fun saidWhileHeard() {
        order.newest { heard += "first"; facts("second") }
        run()
        assertEquals(listOf("first", "second"), heard)
    }
}
