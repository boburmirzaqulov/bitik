package uz.bitik.muharrir

import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffTheScreenTest {
    private class Handed : AutoCloseable { var closed = 0; override fun close() { closed++ } }
    private val posted = LinkedBlockingQueue<() -> Unit>()
    private fun next() = checkNotNull(posted.poll(5, TimeUnit.SECONDS)) { "nothing was posted" }

    @Test(timeout = 15_000) fun `a file goes to whoever asked, open, and so does the news that there is none`() {
        val file = Handed(); val got = mutableListOf<Handed?>()
        Opening<Handed>(posted::add, got::add).begin { file }
        next()()
        Opening<Handed>(posted::add, got::add).begin { null }
        next()()
        assertEquals(listOf(file, null), got); assertEquals(0, file.closed)
    }

    @Test(timeout = 15_000) fun `a file that comes after they have gone is closed, and nobody hears of it`() {
        val file = Handed(); val got = mutableListOf<Handed?>(); val answer = CountDownLatch(1)
        val opening = Opening<Handed>(posted::add, got::add)
        opening.begin { answer.await(); file }
        opening.cancel(); answer.countDown()
        next()()
        assertEquals(1, file.closed); assertEquals(emptyList<Handed?>(), got)
    }

    private class Screen { val got = mutableListOf<Handed?>() }
    /** In a function of its own, so that nothing on the stack holds the screen. */
    private fun leave(answer: CountDownLatch): WeakReference<Screen> {
        val screen = Screen()
        val opening = Opening<Handed>(posted::add) { screen.got += it }
        opening.begin { answer.await(); null }
        opening.cancel()
        return WeakReference(screen)
    }

    @Test(timeout = 15_000) fun `an app that never answers holds a thread, but not the screen`() {
        val answer = CountDownLatch(1)
        try {
            val screen = leave(answer)
            repeat(50) { if (screen.get() != null) { System.gc(); Thread.sleep(20) } }
            assertNull(screen.get())
        } finally { answer.countDown() }
    }

    @Test(timeout = 15_000) fun `letting go keeps nobody waiting, and the next one is opened after it`() {
        val letting = LettingGo(mostMs = 20_000); val end = CountDownLatch(1); val order = LinkedBlockingQueue<String>()
        letting.go { end.await(); order += "gone" }          // here already the thread that draws would stand still
        val before = letting.before()
        val opens = Thread { before(); order += "opened" }.apply { start() }
        assertNull("not before the last one is gone", order.poll(100, TimeUnit.MILLISECONDS))
        end.countDown(); opens.join(5000)
        assertEquals(listOf("gone", "opened"), order.toList())
    }

    @Test(timeout = 15_000) fun `one that hangs holds up the next one only for a while`() {
        val letting = LettingGo(mostMs = 50); val end = CountDownLatch(1)
        try {
            letting.go { end.await() }
            val opened = CountDownLatch(1); val before = letting.before()
            Thread { before(); opened.countDown() }.start()
            assertTrue(opened.await(5, TimeUnit.SECONDS))
        } finally { end.countDown() }
    }
}
