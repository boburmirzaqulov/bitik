package uz.bitik.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MirrorQueueTest {
    /** A worker that does nothing until it is told to: what a slow disk looks like to the queue. */
    private class Stalled : Executor {
        val turns = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { turns.addLast(command) }
        fun work() { while (turns.isNotEmpty()) turns.removeFirst().run() }
    }

    private val worker = Stalled()
    private val done = mutableListOf<String>()
    private val queue = MirrorQueue(worker) { key, text -> done += "$key=$text" }

    @Test fun `every change is written when the worker keeps up`() {
        queue.change("a", "1"); worker.work()
        queue.change("a", "2"); worker.work()
        queue.change("a", null); worker.work()
        assertEquals(listOf("a=1", "a=2", "a=null"), done)
    }

    @Test fun `of the waiting values of a key only the newest is written, and only one turn waits for it`() {
        repeat(1000) { queue.change("pos", "value $it") }
        assertEquals(1, worker.turns.size, "a thousand megabytes must not wait in the queue")
        worker.work()
        assertEquals(listOf("pos=value 999"), done)
    }

    @Test fun `keys keep the order in which they first changed`() {
        queue.change("a", "1"); queue.change("b", "1"); queue.change("a", "2"); queue.change("c", "1"); queue.change("b", null)
        worker.work()
        assertEquals(listOf("a=2", "b=null", "c=1"), done)
    }

    @Test fun `set after remove and remove after set, the last one counts`() {
        queue.change("a", null); queue.change("a", "back")
        queue.change("b", "there"); queue.change("b", null)
        worker.work()
        assertEquals(listOf("a=back", "b=null"), done)
    }

    @Test fun `a change made after a snapshot is written after it, never before`() {
        queue.change("a", "old")
        queue.inOrder { done += "snapshot" }                 // holds the values of the moment it was taken: a=old
        queue.change("a", "new")                             // must not ride on the turn that waits before the snapshot
        worker.work()
        assertEquals(listOf("a=old", "snapshot", "a=new"), done)
    }

    @Test fun `changes between two walls are still joined`() {
        queue.inOrder { done += "first" }
        queue.change("a", "1"); queue.change("a", "2")
        queue.inOrder { done += "second" }
        queue.change("a", "3"); queue.change("a", "4")
        worker.work()
        assertEquals(listOf("first", "a=2", "second", "a=4"), done)
    }

    @Test fun `a key waits again once its turn has come`() {
        queue.change("a", "1"); worker.work()
        queue.change("a", "2"); queue.change("a", "3")
        assertEquals(1, worker.turns.size)
        worker.work()
        assertEquals(listOf("a=1", "a=3"), done)
    }

    @Test fun `work that throws does not stop what comes after it`() {
        val failing = MirrorQueue(worker) { key, _ -> if (key == "bad") throw IllegalStateException("disk") else done += key }
        failing.change("bad", "x"); failing.inOrder { throw OutOfMemoryError("big") }; failing.change("good", "x")
        worker.work()
        assertEquals(listOf("good"), done)
    }

    @Test fun `a worker that refuses a turn does not silence the key`() {
        var refuse = true
        val moody = MirrorQueue({ turn -> if (refuse) throw java.util.concurrent.RejectedExecutionException("no thread") else worker.execute(turn) }) { key, text -> done += "$key=$text" }
        assertTrue(runCatching { moody.change("a", "lost") }.isFailure, "the caller hears of it, as it did before there was a queue")
        refuse = false
        moody.change("a", "kept")
        worker.work()
        assertEquals(listOf("a=kept"), done)
    }

    @Test fun `from several threads at once, each key ends with a value that was really its last`() {
        val pool = Executors.newSingleThreadExecutor()
        val last = HashMap<String, String?>()
        val real = MirrorQueue(pool) { key, text -> synchronized(last) { last[key] = text } }
        val threads = 4; val each = 5000
        val start = CountDownLatch(1); val ended = CountDownLatch(threads)
        repeat(threads) { t ->
            Thread {
                start.await()
                // every thread has a key of its own (its last value is known) and all of them share one
                for (i in 0 until each) { real.change("own$t", "$i"); real.change("shared", "$t:$i"); if (i % 997 == 0) real.inOrder { } }
                ended.countDown()
            }.start()
        }
        start.countDown()
        assertTrue(ended.await(30, TimeUnit.SECONDS))
        val drained = CountDownLatch(1); real.inOrder { drained.countDown() }
        assertTrue(drained.await(30, TimeUnit.SECONDS))
        pool.shutdown()
        synchronized(last) {
            repeat(threads) { t -> assertEquals("${each - 1}", last["own$t"], "own$t") }
            assertTrue(last["shared"]!!.endsWith(":${each - 1}"), "the shared key ends with some thread's last value: ${last["shared"]}")
        }
    }
}
