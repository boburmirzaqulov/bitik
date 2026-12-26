package uz.bitik.muharrir

import java.util.ArrayDeque
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test

/** A tapped file and Back, in every order that two threads can bring them in. */
class LookUpTest {
    private class Thread : CoroutineDispatcher() {
        private val waiting = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }
        fun run() { while (true) (waiting.poll() ?: break).run() }
    }
    private val screen = Thread(); private val other = Thread()
    private val scope = CoroutineScope(screen + Job())
    private val lookUp = LookUp(CoroutineScope(other + Job()))
    private val said = ArrayList<String?>()
    private fun tap(what: () -> String) { scope.launch { said += lookUp.ask(what) }; screen.run() }

    @Test fun `the answer comes to whoever waits`() {
        tap { "file" }; other.run(); screen.run(); assertEquals(listOf<String?>("file"), said)
        tap { error("gone") }; other.run(); screen.run(); assertEquals(listOf<String?>("file", ""), said)
        lookUp.leave(); tap { "next" }; other.run(); screen.run(); assertEquals("next", said.last())
    }

    @Test fun `left before the answer`() { tap { "file" }; lookUp.leave(); screen.run(); assertEquals(listOf<String?>(null), said); other.run(); screen.run(); assertEquals(1, said.size) }

    /** On a phone: the page is being made, tap and Back wait for the screen's thread, and the other app is quick. */
    @Test fun `left when the answer is there but has not been heard yet`() { tap { "file" }; other.run(); lookUp.leave(); screen.run(); assertEquals(listOf<String?>(null), said) }

    @Test fun `left, and another file is tapped`() {
        tap { "first" }; other.run(); lookUp.leave(); tap { "second" }; other.run(); screen.run(); assertEquals(listOf(null, "second"), said)
    }

    @Test fun `given up`() { tap { "file" }; scope.cancel(); screen.run(); other.run(); lookUp.leave(); assertEquals(emptyList<String?>(), said) }
}
