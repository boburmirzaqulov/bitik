package uz.bitik.gallery.behaviour

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.util.ArrayDeque
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch

/**
 * A composition that lives: other than a preview, which has one frame, it recomposes, animates and is tapped. It stands in a preview, for
 * that is where this project has Android's classes without a device, and has a clock of its own that goes on only when it is told to ([frame],
 * [run]): so what is seen 48 ms after a removal is the same on every machine. Everything happens on the caller's thread.
 *
 * What it does not have: time for `delay` (a toast's three seconds, a finger held down), which is the machine's; windows (dialogs are drawn in
 * place, `LocalDialogsInPlace`); the keyboard. Those are for a device.
 */
internal class Living(private val of: View, private var width: Int, private var height: Int, private val content: @Composable () -> Unit) {
    private val waiting = ArrayDeque<Runnable>()
    private val queue = object : CoroutineDispatcher() { override fun dispatch(context: CoroutineContext, block: Runnable) { synchronized(waiting) { waiting += block } } }
    private val clock = BroadcastFrameClock()
    private val job = Job()
    private val recomposer = Recomposer(queue + clock + job)
    /** The outermost view of the preview: it is drawn, not laid out again, when something is put into it. */
    private val host = of.rootView as ViewGroup
    private val view = ComposeView(host.context)
    private val life = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private var now = 1_000L
    private val root: RootForTest get() = view.getChildAt(0) as RootForTest

    fun <T> use(block: Living.() -> T): T {
        CoroutineScope(queue + clock + job).launch { recomposer.runRecomposeAndApplyChanges() }
        // A life of its own: the preview's is still being told that it began, and tells nobody new before that is done.
        view.setViewTreeLifecycleOwner(life)
        view.setViewTreeSavedStateRegistryOwner(of.findViewTreeSavedStateRegistryOwner())
        view.setParentCompositionContext(recomposer)
        view.setContent(content)
        val handler = handler.apply { isAccessible = true }
        val before = handler.get(attached())
        handler.set(attached(), Handler(Looper.myLooper()!!))
        host.addView(view, ViewGroup.LayoutParams(width, height))
        try { settle(); repeat(3) { frame() }; return block() } finally { host.removeView(view); view.disposeComposition(); recomposer.cancel(); job.cancel(); settle(); handler.set(attached(), before) }
    }

    /**
     * The preview began on another looper than it is drawn on, and what is left to that one is never done. Compose leaves to it whatever does not happen on it:
     * the first composition, and to measure again what an animation has moved. So the views have a handler of this looper for as long as this lives.
     */
    private fun attached(): Any = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(host)!!
    private val handler get() = attached().javaClass.getDeclaredField("mHandler")

    private fun settle() {
        do { Snapshot.sendApplyNotifications(); while (true) (synchronized(waiting) { waiting.poll() } ?: break).run() } while (synchronized(waiting) { waiting.isNotEmpty() })
    }

    private fun lay() {
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        root.measureAndLayoutForTest()
    }

    /** The phone is turned: the same activity in another window. */
    fun turn(width: Int, height: Int) { this.width = width; this.height = height; frame() }

    /** The next frame, 16 ms later. */
    fun frame() { settle(); lay(); now += FRAME; clock.sendFrame(now * 1_000_000); settle(); lay(); settle() }
    /** As many frames as go into [ms]. */
    fun run(ms: Int) = repeat(ms / FRAME) { frame() }

    private fun nodes(from: SemanticsNode = root.semanticsOwner.rootSemanticsNode): Sequence<SemanticsNode> = sequenceOf(from) + from.children.asSequence().flatMap(::nodes)
    private fun SemanticsNode.says(text: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } || text in config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    /** What a screen reader finds under this name, in the order it reads. */
    fun find(text: String): List<SemanticsNode> = nodes().filter { it.says(text) }.toList()
    /** Where that is, whole, also where an edge cuts it. */
    fun place(text: String): Rect? = find(text).firstOrNull()?.let { Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    /** What a screen reader reads where the keys are. */
    fun focusedText(): String? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }?.let { nodes(it).flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.joinToString() }
    /** What can be pressed there, and what is heard of it: the button's names in the order in which they are read. */
    fun buttons(): List<String> = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }.map { it.spoken() + if (SemanticsProperties.Disabled in it.config) " (off)" else "" }.toList()
    private fun SemanticsNode.spoken() = (config.getOrNull(SemanticsProperties.ContentDescription) ?: nodes(this).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }.toList()).joinToString(" ")
    /** What of a few things is chosen or on, and what kind of thing each is: "RadioButton Asl", "Tab Yanvar (on)". */
    fun choices(): List<String> = nodes().filter { it.config.getOrNull(SemanticsProperties.Role).let { r -> r == Role.RadioButton || r == Role.Tab || r == Role.Switch } }.map {
        "${it.config[SemanticsProperties.Role]} ${it.spoken()}" + if (it.config.getOrNull(SemanticsProperties.Selected) == true || it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On) " (on)" else ""
    }.toList()
    /** How many windows a screen reader announces by this name. */
    fun panes(title: String): Int = nodes().count { it.config.getOrNull(SemanticsProperties.PaneTitle) == title }
    /** Everything there is to read. */
    fun texts(): List<String> = nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }.toList()

    /** A finger down and up again, [between]: what happens before it is up. */
    fun tap(at: Offset, between: () -> Unit = {}) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at); between(); touch(MotionEvent.ACTION_UP, down, at)
    }

    /** A finger that draws the page along, and holds still before it lets go. */
    fun drag(from: Offset, to: Offset) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, from)
        for (i in 1..10) { touch(MotionEvent.ACTION_MOVE, down, from + (to - from) * (i / 10f), i * 20L); frame() }
        for (i in 11..20) touch(MotionEvent.ACTION_MOVE, down, to, i * 20L)
        touch(MotionEvent.ACTION_UP, down, to, 420); run(320)
    }

    private fun touch(what: Int, down: Long, at: Offset, after: Long = if (what == MotionEvent.ACTION_DOWN) 0 else 20) {
        val event = MotionEvent.obtain(down, down + after, what, at.x, at.y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
        settle()
    }

    /** A key of a keyboard, down and up. [shift]: with Shift held. It goes where the focus is. Only one that the piece takes before a text field does: that asks the machine what is written on the key, and there is no machine. */
    fun key(code: Int, shift: Boolean = false, repeat: Int = 0) {
        val now = SystemClock.uptimeMillis()
        for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) view.dispatchKeyEvent(KeyEvent(now, now, what, code, repeat, if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0))
        settle()
    }

    /** What a screen reader does on a double tap. */
    fun click(text: String) = checkNotNull(find(text).first().config[SemanticsActions.OnClick].action)().also { settle() }
    fun type(text: String) = checkNotNull(nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(text)).also { settle() }
    /** The key of the phone's keyboard that ends the typing: search, go, done. */
    fun enter() = checkNotNull(nodes().first { SemanticsActions.OnImeAction in it.config }.config[SemanticsActions.OnImeAction].action)().also { settle() }
    fun field(): Rect = nodes().first { SemanticsActions.SetText in it.config }.boundsInRoot
    /** The cursor is in a field. */
    fun isTyping(): Boolean = nodes().any { SemanticsActions.SetText in it.config && it.config.getOrNull(SemanticsProperties.Focused) == true }
    /** What is selected in the field: the next letter takes its place. */
    fun selected(): String = nodes().first { SemanticsActions.SetText in it.config }.config.let { val r = it[SemanticsProperties.TextSelectionRange]; it[SemanticsProperties.EditableText].text.substring(r.min, r.max) }
    /** What a screen reader says is wrong with the field. */
    fun error(): String? = nodes().first { SemanticsActions.SetText in it.config }.config.getOrNull(SemanticsProperties.Error)
    fun typed(): String = nodes().first { SemanticsActions.SetText in it.config }.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    private companion object { const val FRAME = 16 }
}
