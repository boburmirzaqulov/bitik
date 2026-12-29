package uz.bitik.gallery.behaviour

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * A composition that lives: other than a preview, which has one frame, it recomposes, animates and is tapped. It stands in a preview, for
 * that is where this project has Android's classes without a device, and has a clock of its own that goes on only when it is told to ([frame],
 * [run]): so what is seen 48 ms after a removal is the same on every machine. `delay` waits by that clock too: the page counter's two and a
 * half seconds are 157 frames, however fast or slow they are drawn. Everything happens on the caller's thread.
 *
 * What it does not have: windows (dialogs are drawn in place, `LocalDialogsInPlace`, so Back, which is the window's, closes none of them); the keyboard. Those are for a device.
 *
 * @param machineTime `delay` waits by the machine's clock instead, for what also looks at that clock itself: a toast, whose time goes on in another window
 * @param around the view that the app has around this one, which gets the fingers and the keys first
 */
internal class Living(private val of: View, private var width: Int, private var height: Int, private val machineTime: Boolean = false, around: (Context) -> ViewGroup? = { null }, private val content: @Composable () -> Unit) {
    private val waiting = ArrayDeque<Runnable>()
    private open inner class Queue : CoroutineDispatcher() { override fun dispatch(context: CoroutineContext, block: Runnable) { synchronized(waiting) { waiting += block } } }
    /** `delay` asks the dispatcher that it runs on whether it knows the time, and the machine only if that does not. */
    @OptIn(InternalCoroutinesApi::class)
    private inner class QueueWithTime : Queue(), Delay {
        override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
            val end = End(now + timeMillis.coerceIn(0, Int.MAX_VALUE.toLong())) { continuation.resume(Unit) }
            ends += end
            continuation.invokeOnCancellation { ends -= end }
        }
    }
    /** What waits until the clock says [at]. */
    private class End(val at: Long, val then: () -> Unit)
    private val ends = ArrayList<End>()
    private val queue: CoroutineDispatcher = if (machineTime) Queue() else QueueWithTime()
    private val clock = BroadcastFrameClock()
    private val job = Job()
    /**
     * What ended the composition. On a phone that is the app; here nobody would see it: the renderer has switched Compose to "hot reload", in which it keeps a crash to itself. The last picture
     * stays, and whatever is asked of it is answered.
     */
    private val died: Throwable? get() = (Recomposer::class.java.getDeclaredField("errorState").apply { isAccessible = true }.get(recomposer) as StateFlow<*>).value
        ?.let { it.javaClass.getMethod("getCause").apply { isAccessible = true }.invoke(it) as Throwable }
    private val recomposer = Recomposer(queue + clock + job)
    /** The outermost view of the preview: it is drawn, not laid out again, when something is put into it. */
    private val host = of.rootView as ViewGroup
    private val view = ComposeView(host.context)
    private val outer: View = around(host.context)?.also { it.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) } ?: view
    private val life = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private var now = 1_000L
    private val root: RootForTest get() = view.getChildAt(0) as RootForTest
    private val oneByOne get() = root.semanticsOwner.unmergedRootSemanticsNode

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
        if (outer !== view) touches(true)          // a phone in a hand, before the view of the app is there
        host.addView(outer, ViewGroup.LayoutParams(width, height))
        try { settle(); repeat(3) { frame() }; return block() } finally { if (outer !== view) touches(false); host.removeView(outer); view.disposeComposition(); recomposer.cancel(); job.cancel(); settle(); handler.set(attached(), before) }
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
        outer.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        outer.layout(0, 0, width, height)
        root.measureAndLayoutForTest()
    }

    /** The phone is turned: the same activity in another window. */
    fun turn(width: Int, height: Int) { this.width = width; this.height = height; frame() }

    /** The next frame, 16 ms later. */
    fun frame() { settle(); lay(); now += FRAME; ends.filter { it.at <= now }.sortedBy { it.at }.forEach { ends -= it; it.then() }; settle(); clock.sendFrame(now * 1_000_000); settle(); lay(); settle(); died?.let { System.err.println("the composition has crashed: $it"); throw IllegalStateException("the composition has crashed", it) } }
    /** As many frames as go into [ms]. */
    fun run(ms: Int) = repeat(ms / FRAME) { frame() }

    /** What it looks like now. A picture and not a drawing on the preview's own canvas: that one only remembers the layers, which are gone when this ends. */
    fun picture(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    /** What a screen reader has: other than Compose's own tree, which also holds what is drawn without any alpha. */
    private fun nodes(from: SemanticsNode = root.semanticsOwner.rootSemanticsNode): Sequence<SemanticsNode> = (if (HIDDEN.invoke(from) as Boolean) emptySequence() else sequenceOf(from)) + from.children.asSequence().flatMap(::nodes)
    private fun SemanticsNode.says(text: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } || text in config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun apart(from: SemanticsNode): Sequence<SemanticsNode> = if (HIDDEN.invoke(from) as Boolean) emptySequence() else sequenceOf(from) + if (from.config.isClearingSemantics) emptySequence() else from.children.asSequence().flatMap(::apart)

    /** What a screen reader finds under this name, in the order it reads. */
    fun find(text: String): List<SemanticsNode> = nodes().filter { it.says(text) }.toList()
    /** Where that is, whole, also where an edge cuts it. */
    fun place(text: String): Rect? = find(text).firstOrNull()?.let { Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    /** What a screen reader reads where the keys are. */
    fun focusedText(): String? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }?.let { nodes(it).flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.joinToString() }
    /** What can be pressed there, and what is heard of it: the button's names in the order in which they are read. */
    fun buttons(): List<String> = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }.map { it.spoken() + if (SemanticsProperties.Disabled in it.config) " (off)" else "" }.toList()
    /** A screen reader puts the name of a thing without one together itself, from the texts in it that can be seen. Compose's merged tree has the others too, so they are asked for one by one. */
    private fun SemanticsNode.spoken() = (config.getOrNull(SemanticsProperties.ContentDescription)
        ?: apart(apart(oneByOne).first { it.id == id }).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }.toList()).joinToString(" ")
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
        outer.dispatchTouchEvent(event)
        event.recycle()
        settle()
    }

    /** A key of a keyboard, down and up. [shift]: with Shift held. It goes where the focus is, and with [around] nowhere at all when nothing has it, as in a window. Only one that the piece takes before a text field does: that asks the machine what is written on the key, and there is no machine. */
    fun key(code: Int, shift: Boolean = false, repeat: Int = 0) {
        val now = SystemClock.uptimeMillis()
        for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) (if (outer === view) view else host).dispatchKeyEvent(KeyEvent(now, now, what, code, repeat, if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0))
        settle()
    }

    /** What a screen reader does on a double tap. */
    fun click(text: String) = checkNotNull(find(text).first().config[SemanticsActions.OnClick].action)().also { settle() }
    fun type(text: String) = checkNotNull(nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action)(androidx.compose.ui.text.AnnotatedString(text)).also { settle() }
    /** The cursor goes behind so many letters, as after a tap there. Not with a tap: it brings the cursor's handle, which is a window. */
    fun cursor(at: Int) = checkNotNull(nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetSelection].action)(at, at, true).also { settle() }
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

    /** Whether the last thing that was used is a finger: then hardly anything can have the focus. The first key of a keyboard ends that ([givesTheKeys]). */
    fun touchMode(isOn: Boolean) {
        touches(isOn)
        val observer = view.viewTreeObserver
        observer.javaClass.getDeclaredMethod("dispatchOnTouchModeChanged", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(observer, isOn)
        settle()
    }

    private fun touches(isOn: Boolean) = attached().let { it.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(it, isOn) }

    /** What Android does with a window that gets the keys and has given them to nobody: the first thing that can have them gets them. */
    fun givesTheKeys() { if (view.findFocus() == null) view.requestFocus(); settle() }

    private companion object {
        const val FRAME = 16
        /** `SemanticsNode.isTransparent`, by which Compose tells Android that something cannot be seen; it is internal, and its name in the class file ends with the module's. */
        val HIDDEN: java.lang.reflect.Method = SemanticsNode::class.java.declaredMethods.single { it.name.startsWith("isTransparent") }.apply { isAccessible = true }
    }
}
