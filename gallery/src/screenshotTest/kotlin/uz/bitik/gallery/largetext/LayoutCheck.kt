package uz.bitik.gallery.largetext

import android.view.View
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/*
 * Looks at pieces that have been laid out, instead of a person looking at their pictures. What it finds:
 *  - a text that is cut at its bottom or its side without an "…";
 *  - a thing that sticks out of what it is in, by the box or by the letters;
 *  - two things over each other;
 *  - lines farther apart than any style of the design system has them;
 *  - something to tap that is smaller than the same thing at 100 %;
 *  - a word broken in two while another text stands beside it: that one should have made room;
 *  - an "…": right only where there is one at 100 % too, which the caller says ([Allowed]).
 *
 * It walks Compose's own tree of the preview's view. Semantics alone do not do: buttons, tags and wrapped texts hide their parts
 * from a screen reader. The tree is not public, so its three ways in are looked up by name ([ask]); a Compose version that renames
 * them stops the check with an error, not with a pass. Three kinds of node are known by the name of their class only ([KINDS]); a
 * renamed one would simply not be found any more and the check would see less without saying so. So it tells which of them it met
 * ([kinds]), and the caller that lays out every component fails when one was never met.
 *
 * An "…" is known in two ways: Compose says of its own (`TextOverflow.Ellipsis`) which line has one; the design system's single line
 * that is cut (CutText in `WebText.kt`) draws its dots itself, and says where through the node this check finds beside the text ([CUT_LINE]).
 */

/** One piece at one text size. [key] is the same for a piece at all sizes; [scale] 100 is what the others are compared with. */
internal data class Piece(val key: String, val percent: Int, val note: String = "") {
    override fun toString() = "$key at $percent %$note"
}

/** Marks what has to be looked at. */
internal data class PieceMark(val piece: Piece) : ModifierNodeElement<PieceMarkNode>() {
    override fun create() = PieceMarkNode(piece)
    override fun update(node: PieceMarkNode) { node.piece = piece }
}
internal class PieceMarkNode(var piece: Piece) : Modifier.Node()

/** What is known and right although [rule] says otherwise: in the pieces whose name begins with [piece], if [only] is true of what was found. */
internal class Allowed(val piece: String, val rule: String, val only: (Piece, String) -> Boolean = { _, _ -> true })

internal class LayoutCheck(view: View, private val density: Float, private val allowed: List<Allowed>) {
    /** Something that is seen: one line of a [text], or a thing with nothing in it. [broken]: this line ends in the middle of a word. */
    private class Leaf(val what: String, val text: String?, val at: Rect, val broken: String? = null)
    private class Found(val piece: Piece) {
        val leaves = ArrayList<Leaf>()
        val targets = ArrayList<Rect>()
        val problems = ArrayList<Pair<String, String>>()
        val firstLines = ArrayList<Pair<String, Float>>()
        var texts = 0
    }

    private val all = ArrayList<Found>()
    private val met = HashSet<String>()
    private val top: LayoutCoordinates

    init {
        val root = checkNotNull(ask(view, "getRoot"))
        top = (root as LayoutInfo).coordinates
        visit(root, null, null)
    }

    val pieces: Int get() = all.size
    val texts: Int get() = all.sumOf { it.texts }
    /** Every text of a piece with the height of its first line in pixels, as it was laid out: what the letters' real size shows in. */
    fun firstLines(piece: Piece): List<Pair<String, Float>> = all.filter { it.piece == piece }.flatMap { it.firstLines }

    /** Which of [KINDS] were met anywhere in the view, marked pieces or not. */
    val kinds: Set<String> get() = met

    private fun Modifier.Node.isA(kind: String): Boolean = javaClass.simpleName.let { if (kind.endsWith("…")) it.startsWith(kind.dropLast(1)) else it == kind }.also { if (it) met += kind }

    /** Every broken rule, one line each. */
    fun problems(): List<String> {
        val today = all.filter { it.piece.percent == 100 }.associateBy { it.piece.key }
        return all.flatMap { f ->
            overlaps(f); targets(f, today[f.piece.key])
            f.problems.filter { (rule, what) -> allowed.none { it.rule == rule && f.piece.key.startsWith(it.piece) && it.only(f.piece, what) } }.map { (rule, what) -> "${f.piece}: $rule: $what" }
        }
    }

    private fun visit(node: Any, parent: Rect?, inside: Found?) {
        node as LayoutInfo
        if (!node.isPlaced) return
        val outer = (ask(node, "getOuterCoordinator") as LayoutCoordinates).rect()
        val inner = node.coordinates.rect()
        val chain = generateSequence(ask(checkNotNull(ask(node, "getNodes")), "getHead") as Modifier.Node?) { ask(it, "getChild") as Modifier.Node? }.toList()
        for (part in chain) for (kind in KINDS) part.isA(kind)          // also outside the pieces: which kinds there are at all
        val mark = chain.firstNotNullOfOrNull { it as? PieceMarkNode }
        val found = mark?.let { Found(it.piece).also(all::add) } ?: inside
        val children = ask(node, "getChildren") as List<*>
        if (found != null) {
            var text = false
            for (part in chain) {
                val config = part.semantics()
                // what counts is where it can be tapped: the element with the click, not what it is drawn in
                if (config != null && (SemanticsActions.OnClick in config || SemanticsActions.SetText in config)) found.targets += part.requireLayoutCoordinates().rect()
                val laidOut = part.textLayout(config) ?: continue
                if (laidOut.layoutInput.text.isEmpty()) continue
                text = true
                if (config != null && SemanticsActions.SetText in config) continue          // a field: its text scrolls, and what is in it is looked at as well
                text(found, laidOut, part.requireLayoutCoordinates().rect(), if (mark == null) parent else null, chain.firstOrNull { it.isA(CUT_LINE) }?.let(::Dots))
            }
            // (what has no width shows nothing and says no place: the find bar's counter before anything is searched)
            if (mark == null && parent != null && outer.width > 0) outside(outer, parent)?.let { found.problems += "sticks out" to "${name(children, chain)} $it" }
            // the letters of a text field are drawn by a part that does not say so; its decoration shows the same text again
            val field = chain.any { it.isA(TEXT_FIELD) }
            if (children.isEmpty() && !text && !field && outer.width > 3 && outer.height > 3) found.leaves += Leaf("a thing of ${outer.dp()}", null, outer)
        }
        for (child in children) visit(checkNotNull(child), inner, found)
    }

    private fun name(children: List<*>, chain: List<Modifier.Node>) =
        chain.firstNotNullOfOrNull { it.textLayout(it.semantics())?.layoutInput?.text?.text?.let { "«$it»" } }
            ?: if (children.isEmpty()) "a thing" else "a box of ${children.size}"

    /** What this one modifier says, also under one that silences it. (An old kind of modifier is wrapped in a node that claims to be everything.) */
    private fun Modifier.Node.semantics(): SemanticsConfiguration? =
        if (this !is SemanticsModifierNode || isA(OLD_MODIFIER)) null else SemanticsConfiguration().also { it.applySemantics() }

    /** The text of a [BasicText], or of the design system's WrappingText, which draws its lines itself. */
    private fun Modifier.Node.textLayout(config: SemanticsConfiguration?): TextLayoutResult? {
        if (isA(WEB_LINES)) return ask(checkNotNull(ask(this, "getLines")), "getShown") as TextLayoutResult?
        val get = config?.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return null
        return ArrayList<TextLayoutResult>().apply { if (!get(this)) return null }.firstOrNull()
    }

    /** What a CutText says of its one line: how many [letters] stand before the dots, which end at [end]; null: nothing is cut. */
    private class Dots(node: Modifier.Node) {
        private val line = checkNotNull(ask(node, "getLine"))
        val letters = ask(line, "getLetters") as Int
        val end = ask(line, "getEnd") as Float
    }

    private fun text(found: Found, r: TextLayoutResult, box: Rect, parent: Rect?, cut: Dots?) {
        found.texts++
        val said = r.layoutInput.text.text
        found.firstLines += said to r.getLineBottom(0) - r.getLineTop(0)
        val own = cut != null && cut.letters >= 0          // dots that the design system draws by itself
        val dots = r.layoutInput.overflow == TextOverflow.Ellipsis || own
        if (r.didOverflowHeight && !dots) found.problems += "cut" to "«$said»: more lines than it may have"
        val font = with(r.layoutInput.density) { r.layoutInput.style.fontSize.toPx() }
        // a line with a button in it is as high as the button
        val line = if (r.lineCount > 1) r.getLineBaseline(1) - r.getLineBaseline(0) else r.getLineBottom(0) - r.getLineTop(0)
        if (r.placeholderRects.isEmpty() && line > LINE * font + SLACK) found.problems += "loose lines" to "«$said»: ${"%.2f".format(line / font)} of its font's size"
        val holes = r.placeholderRects.filterNotNull()
        for (i in 0 until r.lineCount) {
            val from = r.getLineStart(i)
            val to = if (own) from + cut!!.letters else r.getLineEnd(i, visibleEnd = true)
            if (r.isLineEllipsized(i) || own) found.problems += "…" to "«$said» shows ${to - from} letters"
            if (to <= from && !own) continue
            val left = min(r.getLineLeft(i), r.getBoundingBox(from).left)
            // without the space at the end of the line, and without the room of something that stands in the text
            val right = if (own) cut!!.end else if (r.isLineEllipsized(i)) r.getLineRight(i) else holes.firstOrNull { it.center.y in r.getLineTop(i)..r.getLineBottom(i) }?.left ?: r.getBoundingBox(to - 1).right
            val at = Rect(left, r.getLineTop(i), right, r.getLineBottom(i))
            if (at.bottom > box.height + SLACK) found.problems += "cut" to "«$said»: ${(at.bottom / density).toInt()} dp high in ${(box.height / density).toInt()}"
            if (left < -SLACK || right > box.width + SLACK) found.problems += "cut" to "«$said»: ${(at.width / density).toInt()} dp wide in ${(box.width / density).toInt()}"
            // the letters, too: a text may be given more room than what it is in has, and then its box says nothing of that
            if (parent != null) outside(at.translate(box.topLeft), parent)?.let { found.problems += "sticks out" to "the letters of «$said» $it" }
            val next = r.getLineEnd(i)
            val broken = if (i + 1 < r.lineCount && next < said.length && said[next - 1].isLetterOrDigit() && said[next].isLetterOrDigit())
                said.substring(0, next).takeLastWhile { it.isLetterOrDigit() } + "|" + said.substring(next).takeWhile { it.isLetterOrDigit() } else null
            found.leaves += Leaf("«$said»", said, at.translate(box.topLeft), broken)
        }
    }

    private fun overlaps(f: Found) {
        for (i in f.leaves.indices) for (j in 0 until i) {
            val a = f.leaves[i]; val b = f.leaves[j]
            if (a.text != null && a.text == b.text && a.at.topLeft == b.at.topLeft) continue          // the two texts of a name field: one of them is drawn
            val both = a.at.intersect(b.at)
            for ((one, other) in listOf(a to b, b to a))
                if (one.broken != null && other.text != null && one.text != other.text && both.height > SLACK) f.problems += "broken word" to "${one.broken} beside ${other.what}"
            if (both.width > SLACK && both.height > SLACK) f.problems += "over each other" to "${b.what} and ${a.what}, ${both.dp()}"
        }
    }

    /**
     * Not smaller than [today]. With smaller text a thing that is as high as its text is lower, on the web too: then it must keep
     * [TOUCH], up to which Compose enlarges what can be touched by itself.
     */
    private fun targets(f: Found, today: Found?) {
        if (today == null || f === today) return
        if (today.targets.size != f.targets.size) { f.problems += "touch" to "${f.targets.size} things to tap, ${today.targets.size} at 100 %"; return }
        for ((now, was) in f.targets.zip(today.targets)) {
            val floor = if (f.piece.percent < 100) TOUCH * density else Float.MAX_VALUE
            fun small(now: Float, was: Float) = maxOf(now, if (f.piece.percent < 100) floor else 0f) < min(was, floor) - SLACK
            if (small(now.width, was.width) || small(now.height, was.height)) f.problems += "touch" to "${now.dp()}, ${was.dp()} at 100 %"
        }
    }

    private fun outside(it: Rect, of: Rect): String? {
        val by = listOf("left" to of.left - it.left, "top" to of.top - it.top, "right" to it.right - of.right, "bottom" to it.bottom - of.bottom).filter { (_, px) -> px > SLACK }
        return if (by.isEmpty()) null else by.joinToString { (side, px) -> "${"%.1f".format(px / density)} dp on the $side" }
    }

    private fun LayoutCoordinates.rect(): Rect = top.localBoundingBoxOf(this, clipBounds = false)
    private fun Rect.dp() = "${(width / density).toInt()}×${(height / density).toInt()} dp"

    companion object {
        /** Compose's wrapper around a modifier of the old kind, which claims to be every kind of node. */
        private const val OLD_MODIFIER = "BackwardsCompatNode"
        /** Compose's nodes of a text field ("…": the name begins like this). */
        private const val TEXT_FIELD = "TextField…"
        /** The node of the design system's WrappingText (`WebText.kt`). */
        private const val WEB_LINES = "WebLinesNode"
        /** The node beside the design system's CutText, a single line that draws its own "…" (`WebText.kt`). */
        private const val CUT_LINE = "CutLineNode"
        /** The classes this check knows by their name alone. */
        val KINDS = listOf(OLD_MODIFIER, TEXT_FIELD, WEB_LINES, CUT_LINE)

        /** Everything is rounded to whole pixels, some of it twice. */
        private const val SLACK = 1.5f
        /** The largest `line-height` in the components: `.dlg p`. */
        private const val LINE = 1.45f
        /** `ViewConfiguration.minimumTouchTargetSize` */
        private const val TOUCH = 48f

        private val ways = ConcurrentHashMap<Pair<Class<*>, String>, Method>()

        /** Calls a function that is `internal` in Compose: in the class file its name goes on with the module's. */
        private fun ask(on: Any, name: String): Any? = ways.getOrPut(on.javaClass to name) {
            generateSequence<Class<*>>(on.javaClass) { it.superclass }.flatMap { it.declaredMethods.asSequence() }
                .firstOrNull { it.parameterCount == 0 && (it.name == name || it.name.startsWith("$name$")) }?.apply { isAccessible = true }
                ?: error("${on.javaClass.name} has no $name any more: LayoutCheck.kt has to learn the new Compose version")
        }.invoke(on)
    }
}
