package uz.bitik.design.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow

/**
 * The home page of somebody who has opened nothing yet (`.h-first`): three sheets, [title], what Bitik opens ([text]) and that files can
 * come from other apps too ([hint]). In the middle of the room that the list would have, over the floating buttons; it scrolls when it is
 * higher than that. [rows]: of the [HomePane] it stands in. A screen reader hears the three texts, not the sheets.
 */
@Composable
fun FirstRun(rows: HomeRows, title: String, text: String, hint: String, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val home = BitikDimens.Home
    val colors = BitikTheme.colors
    val room = with(density) { min(maxWidth.toPx(), BitikDimens.contentMaxWidth.toPx()) - 2 * BitikDimens.gutter.toPx() }
    // `@container (max-width:21.99em)`, in the letters' size of the sheets
    val narrow = with(density) { isTextLarger && room <= NARROW_EM * BitikType.firstRunTile.fontSize.toPx() }
    val under = density.homeListPaddingBottom()
    val high = constraints.maxHeight
    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Layout(
            content = {
                if (narrow) SheetsBeside() else SheetsFanned()
                CentredText(title, BitikTheme.type.firstRunTitle, colors.ink, Modifier.semantics { heading() })
                CentredText(text, BitikTheme.type.firstRunText, colors.firstRunText)
                CentredText(hint, BitikTheme.type.firstRunHint, colors.muted)
            },
            measurePolicy = remember(high, under, rows) { FirstRunLayout(high, under, rows) },
        )
    }
}

/** `@container (max-width:21.99em)`: the three fanned sheets take 22 of their letters' sizes. */
private const val NARROW_EM = 21.99f

/** A column in the middle of the page, 20 dp between its parts, added before it is rounded. [high]: the room of the list, [under]: its lower padding. */
private class FirstRunLayout(private val high: Int, private val under: Dp, private val rows: HomeRows) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val width = constraints.maxWidth
        val room = min(width.toFloat(), BitikDimens.contentMaxWidth.toPx()) - 2 * BitikDimens.gutter.toPx()
        val above = rows.top(0)          // the list's upper padding, and the part of a pixel that the header left
        val padding = home.firstRunPaddingV.toPx()
        val gap = BitikSpace.gap20.toPx()
        // The width of a text is said to it in whole pixels; which words go into a line is decided by that, as on the web by 340 dp.
        val texts = min(room, home.firstRunTextMaxWidth.toPx()).toInt().coerceAtLeast(0)
        val things = measurables.mapIndexed { i, it -> it.measure(if (i == 0) Constraints(maxWidth = room.toInt().coerceAtLeast(0)) else Constraints.fixedWidth(if (i == 1) room.toInt().coerceAtLeast(0) else texts)) }
        fun exact(i: Int) = measurables[i].exact(things[i])
        val content = things.indices.sumOf { exact(it).toDouble() }.toFloat() + gap * (things.size - 1)
        val page = max(high - above - under.toPx(), content + 2 * padding)
        var y = above + (page - content) / 2
        val tops = things.indices.map { i -> y.roundToInt().also { measurables[i].told?.putAt(y, it); y += exact(i) + gap } }
        return layout(width, max(high, (above + page + under.toPx()).roundToInt())) {
            things.forEachIndexed { i, it -> it.place(((width - it.width) / 2f).roundToInt(), tops[i]) }
        }
    }
}

@Composable
private fun CentredText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    WrappingText(text, style.wholePixelLines(), modifier.browserLines(style), color, centred = true)
}

// ---------- the three sheets ----------

/** How much larger than at the normal text size the sheets are: with their letters (`--x10`). */
private fun Density.sheetGrowth() = textGrowth(BitikType.firstRunTile)

/** `.h-tiles`: the outer two lean outwards, the later ones lie over the earlier. */
@Composable
private fun SheetsFanned() {
    val home = BitikDimens.Home
    val growth = LocalDensity.current.sheetGrowth()
    val told = remember { ExactHeight() }
    val places = remember { List(3) { ExactHeight() } }
    Layout(
        content = {
            val files = BitikTheme.colors.files
            Sheet("DOCX", files.word.accent, places[0], Modifier.graphicsLayer { rotationZ = -home.firstRunTileTilt })
            Sheet("PDF", files.pdf.accent, places[1])
            Sheet("XLSX", files.sheet.accent, places[2], Modifier.graphicsLayer { rotationZ = home.firstRunTileTilt })
        },
        modifier = Modifier.clearAndSetSemantics { }.inPixelRows(told),
    ) { sheets, _ ->
        val tops = listOf(home.firstRunTileOuterTop, home.firstRunTileMiddleTop, home.firstRunTileOuterTop).map { told.begins + (it * growth).toPx() }
        val placed = sheets.mapIndexed { i, it ->
            val high = places[i].sheet(tops[i], (home.firstRunTileHeight * growth).toPx())
            it.measure(Constraints.fixed((home.firstRunTileWidth * growth).roundToPx(), high))
        }
        val high = (home.firstRunTilesHeight * growth).toPx()
        told.tell(high, high.roundToInt())
        layout((home.firstRunTilesWidth * growth).roundToPx(), high.roundToInt()) {
            val lefts = listOf(home.firstRunTile1Left, home.firstRunTile2Left, home.firstRunTile3Left)
            placed.forEachIndexed { i, it -> it.place((lefts[i] * growth).roundToPx(), tops[i].roundToInt()) }
        }
    }
}

/**
 * Larger text on a screen that has no room for the fan: the sheets stand side by side, each as wide as its letters ask for, and go to
 * another line before one is cut or covered.
 */
@Composable
private fun SheetsBeside() {
    val told = remember { ExactHeight() }
    val places = remember { List(3) { ExactHeight() } }
    val files = BitikTheme.colors.files
    val types = listOf("DOCX" to files.word.accent, "PDF" to files.pdf.accent, "XLSX" to files.sheet.accent)
    val style = BitikTheme.type.firstRunTile
    val words = types.map { (type) -> tagWord(type, style) }
    val line = BitikTheme.hairline
    Layout(
        content = { types.forEachIndexed { i, (type, color) -> Sheet(type, color, places[i]) } },
        modifier = Modifier.clearAndSetSemantics { }.inPixelRows(told),
    ) { sheets, constraints ->
        val home = BitikDimens.Home
        val gap = BitikSpace.gap10.toPx()
        val high = max(home.firstRunTileHeight.toPx(), 6 * BitikType.firstRunTile.fontSize.toPx())
        val inside = line.roundToPx() + home.firstRunTilePadding.toPx()
        val wide = words.map { max(home.firstRunTileWidth.toPx(), tagWidth(it, 0f, home.firstRunTagPaddingH.toPx()) + 2 * inside).coerceAtMost(constraints.maxWidth.toFloat()) }
        val lines = mutableListOf(mutableListOf(0))
        fun long(line: List<Int>) = line.sumOf { wide[it].toDouble() }.toFloat() + gap * (line.size - 1)
        for (i in 1..sheets.lastIndex) if (long(lines.last() + i) <= constraints.maxWidth) lines.last() += i else lines += mutableListOf(i)
        val all = lines.size * high + (lines.size - 1) * gap
        told.tell(all, all.roundToInt())
        val placed = lines.flatMapIndexed { n, line ->
            var x = (constraints.maxWidth - long(line)) / 2
            val y = told.begins + n * (high + gap)
            line.map { i ->
                val left = x.roundToInt()
                val width = (x + wide[i]).roundToInt() - left
                places[i].putAside(x, left)
                x += wide[i] + gap
                Triple(sheets[i].measure(Constraints.fixed(width, places[i].sheet(y, high))), left, y.roundToInt())
            }
        }
        layout(constraints.maxWidth, all.roundToInt()) { for ((sheet, x, y) in placed) sheet.place(x, y) }
    }
}

/** A sheet that begins at [y] and is [high] pixels high before rounding: how high it is painted. */
private fun ExactHeight.sheet(y: Float, high: Float): Int {
    val painted = (y + high).roundToInt() - y.roundToInt()
    putAt(y, y.roundToInt())
    tell(high, painted)
    return painted
}

/** `.h-tiles i`: a sheet with the [type] in a tag at its lower left corner, as large as it is told to be. [at]: its place and its height before rounding. */
@Composable
private fun Sheet(type: String, color: Color, at: ExactHeight, modifier: Modifier = Modifier) {
    val colors = BitikTheme.colors
    val line = BitikTheme.hairline
    val shape = BitikTheme.shapes.firstRunTile
    val home = BitikDimens.Home
    val style = BitikTheme.type.firstRunTile
    val word = tagWord(type, style)
    val tagAt = remember { SubPixel() }
    val tagHigh = with(LocalDensity.current) { exactLine(style).toDp() } + home.firstRunTagPaddingV * 2
    Layout(
        content = { TagLetters(type, style, colors.onTag, 0.dp, tagHigh, Modifier.background(color, BitikTheme.shapes.firstRunTag), home.firstRunTagPaddingH, tagAt) },
        modifier = modifier.bitikShadow(BitikTheme.shadows.firstRunTile, shape).backgroundInBorder(colors.chrome, line, shape).border(line, colors.line, shape),
    ) { (it), constraints ->
        val inside = line.roundToPx() + home.firstRunTilePadding.toPx()
        val bottom = at.begins + constraints.minHeight + at.spare - inside
        val top = bottom - tagHigh.toPx()
        val left = at.aside + inside
        tagAt.set(left, left.roundToInt(), top, top.roundToInt())
        val wide = (left + tagWidth(word, 0f, home.firstRunTagPaddingH.toPx())).roundToInt() - left.roundToInt()
        val tag = it.measure(Constraints.fixed(wide, bottom.roundToInt() - top.roundToInt()))
        layout(constraints.minWidth, constraints.minHeight) { tag.place(left.roundToInt(), top.roundToInt()) }
    }
}
