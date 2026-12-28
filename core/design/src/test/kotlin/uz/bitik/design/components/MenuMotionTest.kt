package uz.bitik.design.components

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The menu's sheet as [MenuSheet] drives it, with frames made by hand. */
class MenuMotionTest {
    private class Stage(private val clock: BroadcastFrameClock, private val scope: CoroutineScope, val motion: MenuMotion) {
        var open = false
        var asked = 0
        private var effect: Job? = null
        private var now = 0L

        /** What `LaunchedEffect(open)` does. */
        fun set(value: Boolean) { open = value; effect?.cancel(); effect = scope.launch { motion.slide(value) } }
        fun letGo() = scope.launch { motion.letGo(open, FAR) { asked++; set(false) } }

        suspend fun frames(ms: Int) {
            repeat(5) { yield() }
            repeat(ms / 10) { now += 10_000_000L; clock.sendFrame(now); repeat(5) { yield() } }
        }
        suspend fun opened() { set(true); frames(400); assertEquals(0f, motion.shift(HEIGHT)) }
        fun gone() { assertFalse(motion.there, "the window is still there"); assertEquals(0f, motion.dim) }
    }

    private fun stage(motion: MenuMotion = MenuMotion(), test: suspend Stage.() -> Unit) {
        val clock = BroadcastFrameClock()
        runBlocking(clock) { Stage(clock, this, motion).test() }
    }

    @Test fun `it slides in and out`() = stage {
        assertFalse(motion.there)
        assertEquals(HEIGHT, motion.shift(HEIGHT))
        opened()
        assertTrue(motion.there)
        assertEquals(1f, motion.dim)
        set(false); frames(100)
        assertTrue(motion.there && motion.shift(HEIGHT) in 1f..HEIGHT - 1)
        frames(300)
        gone()
    }

    @Test fun `in a preview it is open from the first frame on, and closes like any other`() = stage(MenuMotion(openAtOnce = true)) {
        fun open() { assertTrue(motion.there); assertEquals(0f, motion.shift(HEIGHT)); assertEquals(1f, motion.dim) }
        open()
        set(true); frames(50); open()
        set(false); frames(400)
        gone()
    }

    /** Back, or a second finger beside the sheet, while the first is on the handle: the handle is turned off and says "stopped". */
    @Test fun `closing under the hand goes on to the end`() {
        for (px in listOf(30f, 200f)) for (framesBefore in listOf(0, 50)) stage {
            opened()
            motion.grab(); motion.pull(px)
            set(false); frames(framesBefore)
            letGo()
            frames(400)
            gone()
            assertEquals(0, asked, "closing already: nobody asks again")
        }
    }

    @Test fun `a hand that lets go just before closing does not hold it`() = stage {
        opened()
        motion.grab(); motion.pull(30f); letGo(); frames(50)
        set(false); frames(400)
        gone()
    }

    @Test fun `closed and opened again on the way it ends open`() = stage {
        opened()
        motion.grab(); motion.pull(50f)
        set(false); letGo(); frames(100)
        set(true); frames(400)
        assertTrue(motion.there)
        assertEquals(0f, motion.shift(HEIGHT))
        assertEquals(1f, motion.dim)
        set(false); frames(100); set(true); frames(50); set(false); frames(400)
        gone()
    }

    @Test fun `a short pull goes back up and a long one asks once`() = stage {
        opened()
        motion.grab(); motion.pull(FAR); letGo(); frames(400)
        assertEquals(0, asked)
        assertEquals(0f, motion.shift(HEIGHT))
        motion.grab(); motion.pull(FAR + 1); letGo(); frames(50)
        assertEquals(1, asked)
        assertTrue(motion.shift(HEIGHT) > FAR, "it goes down from where it was let go")
        frames(400)
        gone()
    }

    @Test fun `the sheet follows the hand down but not up`() = stage {
        opened()
        motion.grab(); motion.pull(-100f)
        assertEquals(0f, motion.shift(HEIGHT))
        motion.pull(150f)          // 50 px below where the hand went down, not 150
        assertEquals(50f, motion.shift(HEIGHT))
        motion.pull(5000f)
        assertEquals(HEIGHT, motion.shift(HEIGHT))
    }

    @Test fun `a hand takes hold of a sheet on its way back up`() = stage {
        opened()
        motion.grab(); motion.pull(50f); letGo(); frames(50)
        motion.grab(); motion.pull(20f); frames(400)
        assertEquals(20f, motion.shift(HEIGHT))
    }

    /** The web takes the menu away after 400 ms even if its transition never ends. */
    @Test fun `without a single frame it is still gone in time`() = stage {
        opened()
        set(false)
        delay(MenuMotion.CLOSED_AFTER_MS + 200)
        assertFalse(motion.there)
    }

    private companion object {
        const val HEIGHT = 1000f
        const val FAR = 60f
    }
}
