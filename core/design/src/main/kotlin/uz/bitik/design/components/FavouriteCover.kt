package uz.bitik.design.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikOpacity
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.cssBorder
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How wide a cover in the strip of favourites is (`.shelf --cw`): three and a half fill the screen, within limits. With larger text
 * it is wider ([coverGrowth]), and fewer are seen at once.
 *
 * Call it, [allCoversColumns] and [allCoversWidth] with the density INSIDE [BitikTheme] (`with(LocalDensity.current) { … }` in its
 * content): the one outside is Compose's, which does not stop at 200 % and has not the phone's sizes on every Android.
 */
fun Density.shelfCoverWidth(screenWidth: Dp): Dp =
    ((screenWidth - BitikDimens.Home.coverWidthInset) / BitikDimens.Home.coverPerScreen).coerceIn(BitikDimens.Home.coverMinWidth, BitikDimens.Home.coverMaxWidth) * coverGrowth()

/**
 * Half of what its name grows by: 84 dp are 126 at 200 %. Enough for whole words in the name and for the type on the page; with all of
 * it a small phone would show one cover and a half. Never narrower than at the normal size: a cover is also something to tap.
 */
internal fun Density.coverGrowth(): Float = 1 + (textGrowth(BitikType.coverName) - 1).coerceAtLeast(0f) / 2

/** How many covers stand in a row of "Hammasi" (`.shelf.all`: as many of 84 dp, wider with larger text, as fit) that is [width] wide, without the gutters. With the density inside the theme: [shelfCoverWidth]. */
fun Density.allCoversColumns(width: Dp): Int = ((width + BitikSpace.gap14) / (BitikDimens.Home.coverMinWidth * coverGrowth() + BitikSpace.gap14)).toInt().coerceAtLeast(1)

/** How wide each of them is then: they share the row, less the gaps of 14 dp. With the density inside the theme: [shelfCoverWidth]. */
fun Density.allCoversWidth(width: Dp): Dp = allCoversColumns(width).let { n -> (width - BitikSpace.gap14 * (n - 1)) / n }

/**
 * A favourite on the home page's shelf (`.cov`): its first page and its name. Both together are one button: a tap opens the file,
 * a hold opens its actions; only the page shrinks while it is pressed. As with [RecentRow], a stable `key` and the way a removed one leaves are the screen's.
 *
 * @param width [shelfCoverWidth] in the strip, [allCoversWidth] in "Hammasi". It is not said with `Modifier.width`, which rounds it to
 *   whole pixels: the height of the page follows from the width, and grows by the error. A browser paints a cover of 226.5 px 226 or
 *   227 px wide, by the part of a pixel it starts at: so do [CoverStrip] and [CoverRow], and one that stands alone is 227
 * @param name [coverName]; two lines, cut with "…". The room is two lines high even for one, so that the covers of a row are equal
 * @param tag the type in big letters on the drawn page, in small ones on a picture: [fileTag]
 * @param family its colours; a [FileFamily.Sheet] has a grid drawn on its page, all others a few lines of text
 * @param picture the first page, about as large as the cover: cut to its shape from the top. Null (none yet, or pictures are
 *   turned off in Settings): the drawn page
 * @param missingLabel "Oçib bölmaydi" when the file is gone: the page is faint and the words stand in red under the name
 * @param longClickLabel what a hold does, for a screen reader ("Boşqa amallar")
 * @param onLongClick as in [RecentRow]: the screen gives the web's tick here
 */
@Composable
fun FavouriteCover(
    name: String,
    tag: String,
    family: FileFamily,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: ImageBitmap? = null,
    missingLabel: String? = null,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val missing = missingLabel != null
    val style = BitikTheme.type.coverName.wholePixelLines()
    val nameAt = remember { SubPixel() }
    val nameRoom = remember { ExactRoom() }
    val warningAt = remember { SubPixel() }
    val told = remember { ExactHeight() }
    // a browser rounds edges, not letters: these begin on the part of a pixel where the cover does
    val aside = Modifier.drawWithContent { translate(left = told.aside) { this@drawWithContent.drawContent() } }
    WebHold {
        Layout(
            content = {
                CoverPage(tag, family, picture, missing, source, width, told)
                ClampedText(name, style, if (missing) colors.muted else colors.ink, lines = if (missing) 1 else 2, aside.summedLines(BitikTheme.type.coverName) { nameAt.y }, nameRoom)
                if (missingLabel != null) {
                    BitikIcon(BitikIcons.Warn, tint = colors.danger, size = BitikDimens.Icon.warning)
                    WrappingText(missingLabel, style, aside.summedLines(BitikTheme.type.coverName) { warningAt.y }, colors.danger)
                }
            },
            modifier = modifier
                .inPixelRows(told)
                .focusRing(BitikTheme.shapes.cover)
                .combinedClickable(source, BitikPress.none, role = Role.Button, onLongClickLabel = longClickLabel, onLongClick = onLongClick, hapticFeedbackEnabled = false, onClick = onClick),
            measurePolicy = remember(width, nameAt, warningAt, nameRoom, told) { CoverLayout(width, nameAt, warningAt, nameRoom, told) },
        )
    }
}

/** `.cov-pg`: the corner of `BitikShapes.coverPage`, which does not tell its number; what lies inside the border has less. */
private val PageRadius = 6.dp

/** `.cov`. Not a Column: the height of the page and the gap are added before they are rounded, as a browser does. */
private class CoverLayout(private val asked: Dp, private val nameAt: SubPixel, private val warningAt: SubPixel, private val nameRoom: ExactRoom, private val told: ExactHeight) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        // The strip and the rows of covers say how many whole pixels it has where it stands; anybody else gets the nearest number.
        val width = if (constraints.hasFixedWidth && abs(constraints.maxWidth - asked.toPx()) < 1) constraints.maxWidth else asked.toPx().roundToInt()
        val pageHeight = asked.toPx() / BitikDimens.Home.coverAspectRatio
        nameRoom.px = asked.toPx()
        val name = measurables[1].measure(Constraints(maxWidth = width))
        val icon = measurables.getOrNull(2)?.measure(Constraints())
        val textX = (BitikDimens.Icon.warning + BitikSpace.gap4).toPx()
        // At the normal text size a word that is too long is not broken here but sticks out, as on the web (Russian "открывается": into
        // the gap between covers). Larger, it would reach into the next cover, and is broken.
        val room = (width - textX).toInt()
        val warning = measurables.getOrNull(3)?.let { it.measure(Constraints(maxWidth = if (isTextLarger) room else max(room, it.minIntrinsicWidth(Constraints.Infinity)))) }
        // from where it really begins; the page stands on its pixel
        val begins = told.begins
        val page = measurables[0].measure(Constraints.fixed(width, (begins + pageHeight).roundToInt()))
        val y = coverLines(begins + pageHeight, exactLine(BitikTheme.type.coverName), name.height, warning?.height, icon?.height ?: 0)
        val height = (y.exact - begins).roundToInt()
        told.tell(y.exact - begins, height)
        nameAt.set(0f, 0, y.nameExact, y.name)
        warningAt.set(0f, 0, y.warningExact, y.warning)
        return layout(width, height) {
            page.placeRelative(0, 0)
            name.placeRelative(0, y.name)
            icon?.placeRelative(0, y.icon)
            warning?.placeRelative(textX.roundToInt(), y.warning)
        }
    }
}

/** The height of a cover with its texts ([exact]: before rounding), and where these start, the texts before rounding. [icon] and the warning mean nothing when the file is there. */
internal data class CoverLines(val exact: Float, val nameExact: Float, val icon: Int, val warningExact: Float) {
    val height: Int get() = exact.roundToInt()
    val name: Int get() = nameExact.roundToInt()
    val warning: Int get() = warningExact.roundToInt()
}

/** [name] and [warning] have whole pixels a line (wholePixelLines); the web's keep their fraction, [line], and three of them are 1 px more. */
internal fun Density.coverLines(page: Float, line: Float, name: Int, warning: Int?, icon: Int): CoverLines {
    fun exact(height: Int) = (height / line).roundToInt() * line
    val gap = BitikSpace.gap6.toPx()
    val nameTop = page + gap
    val nameEnd = nameTop + exact(name)
    if (warning == null) return CoverLines(nameEnd, nameTop, 0, 0f)
    val top = nameEnd + gap
    val height = exact(warning)
    return CoverLines(top + height, nameTop, (top + (height - icon) / 2).roundToInt(), top)
}

/** `.cov-pg`: a sheet of paper, light in both themes. Silent for a screen reader, as on the web. */
@Composable
private fun CoverPage(tag: String, family: FileFamily, picture: ImageBitmap?, missing: Boolean, source: InteractionSource, width: Dp, at: ExactHeight) {
    val colors = BitikTheme.colors
    val line = BitikTheme.hairline
    val shape = BitikTheme.shapes.coverPage
    val quiet = Modifier.clearAndSetSemantics { }
    Box(
        (if (missing) quiet.alpha(BitikOpacity.missingCover) else quiet)
            .indication(source, BitikPress.cover)
            // Only up to the middle of the border: the browser does the same, or the light sheet would shine through the smooth
            // outer edge of a dark border and round the corners off less than they are.
            .drawBehind {
                val half = line.toPx() / 2
                drawRoundRect(colors.sheet, Offset(half, half), Size(size.width - line.toPx(), size.height - line.toPx()), CornerRadius(PageRadius.toPx() - half))
            }
            .border(line, colors.line, shape)
            .padding(line),
        propagateMinConstraints = true,
    ) {
        if (picture == null) DrawnPage(tag, family, width, at) else PicturePage(tag, family, picture, Modifier.clip(remember(line) { RoundedCornerShape(PageRadius - line) }))
    }
}

/** `.cov-gen`: no picture yet: faint lines of text, or a grid for tables, and the type in a big soft tag. */
@Composable
private fun DrawnPage(tag: String, family: FileFamily, width: Dp, at: ExactHeight) {
    val colors = BitikTheme.colors
    val heading = colors.coverHeading
    val lines = colors.sheetLine
    val files = colors.files.of(family)
    val home = BitikDimens.Home
    val style = tagStyle(BitikTheme.type.coverTag)
    val word = tagWord(tag, BitikTheme.type.coverTag)
    Layout(
        content = {
            Spacer(Modifier.background(files.coverTag, BitikTheme.shapes.coverTag))
            BitikText(tag, style, color = files.coverTagInk, maxLines = 1, softWrap = false)
        },
        modifier = Modifier.drawWithCache {
            val drawing = if (family == FileFamily.Sheet) coverGrid(size.width, at.aside, at.begins) else coverText(size.width, at.aside, at.begins)
            onDrawBehind {
                drawing.heading?.let { drawRect(heading, it.topLeft, it.size) }
                for (i in drawing.lines.indices) drawing.lines[i].let { drawRect(lines, it.topLeft, it.size) }
            }
        },
        measurePolicy = remember(word, width, at) { CoverTagLayout(word, width, at) },
    )
}

/**
 * `.cov-gen b`: the type's tag in the middle of the page's width, 16 dp above its lower edge, and the letters in it. One layout
 * that adds before it rounds: as paddings, a least size and three alignments around the letters, each rounded by itself, the letters
 * stood 1.3 px to the right and a pixel low at 200 %.
 */
private class CoverTagLayout(private val word: Float, private val cover: Dp, private val begins: ExactHeight) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val letters = measurables[1].measure(Constraints())
        // The paper inside the page's border as it is before rounding: the cover's width, and the height that follows from it. The whole
        // pixels this is given (291 for 290.98) would put the letters on the other side of a half. And it is given none by a parent that
        // asks how large a cover would like to be: that follows from the cover's width too.
        val border = 2 * cssBorder(BitikDimens.hairline).roundToPx()
        val paperWidth = cover.toPx() - border
        val paperHeight = cover.toPx() / BitikDimens.Home.coverAspectRatio - border
        val at = coverTagPlaces(paperWidth, paperHeight, word, letters.height, begins.aside, begins.begins)
        val box = measurables[0].measure(Constraints.fixed(at.right - at.left, at.bottom - at.top))
        return layout(if (constraints.hasBoundedWidth) constraints.maxWidth else paperWidth.roundToInt(), if (constraints.hasBoundedHeight) constraints.maxHeight else paperHeight.roundToInt()) {
            box.place(at.left, at.top)
            letters.place(at.letters, at.lettersTop)
        }
    }
}

/** The tag's box on a page [width] by [height] pixels inside its border (before rounding), and where its letters begin, in pixels from the inner edge of that border. */
internal data class CoverTagPlaces(val left: Int, val top: Int, val right: Int, val bottom: Int, val letters: Int, val lettersTop: Int)

/**
 * The box is as wide as the browser's [word] ([tagWord]: with the space after its last letter) with its paddings, 44 dp at least; five
 * wide letters may be wider than the page: then they stick out on both sides. It is as high as the letters' size (`line-height:1`) and
 * the paddings, added before they are rounded: 71 px at 2.625, not 18 + 34 + 18. [letters] is how high the letters are by their font,
 * more than that line: they begin above it by a whole number of pixels ([halfLeading]).
 * [x] and [y]: where the page begins, from its pixel.
 */
internal fun Density.coverTagPlaces(width: Float, height: Float, word: Float, letters: Int, x: Float = 0f, y: Float = 0f): CoverTagPlaces {
    val home = BitikDimens.Home
    val wide = tagWidth(word, home.coverTagMinWidth.toPx(), home.coverTagPaddingH.toPx())
    val line = exactLine(BitikType.coverTag)
    val high = line + 2 * home.coverTagPaddingV.toPx()
    val left = x + (width - wide) / 2
    val top = y + height - home.coverPaddingBottom.toPx() - high
    return CoverTagPlaces(
        left.roundToInt(), top.roundToInt(), (left + wide).roundToInt(), (top + high).roundToInt(),
        letters = (x + (width - word) / 2).roundToInt(), lettersTop = tagTop(high, line, letters, top),
    )
}

/** `.cov-pg.has-img`: the file's first page and the type in a small chip on it. */
@Composable
private fun PicturePage(tag: String, family: FileFamily, picture: ImageBitmap, modifier: Modifier) {
    val colors = BitikTheme.colors
    val files = colors.files.of(family)
    val home = BitikDimens.Home
    // `filter:brightness(.9)` in the dark theme; it covers the paper behind a picture with transparent parts too
    val filter = remember(colors.coverBrightness) {
        colors.coverBrightness.let { b -> if (b == 1f) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(b, b, b, 1f) }) }
    }
    Box(modifier, Alignment.BottomStart) {
        Image(picture, null, Modifier.matchParentSize().drawBehind { drawRect(colors.sheet, colorFilter = filter) }, Alignment.TopCenter, ContentScale.Crop, colorFilter = filter)
        BitikText(
            tag, BitikTheme.type.coverChip,
            Modifier.padding(home.coverChipInset).background(files.coverTag, BitikTheme.shapes.coverChip).padding(home.coverChipPaddingH, home.coverChipPaddingV),
            files.coverTagInk, maxLines = 1, softWrap = false,
        )
    }
}

/** What is drawn on a page without a picture, in pixels from the inner edge of its border. */
internal class CoverDrawing(val heading: Rect?, val lines: List<Rect>)

/*
 * These lines are CSS gradients on the web, and a browser paints those by two rules (read off the captured pictures). The tile
 * that a gradient fills starts at a whole pixel; its end keeps its fraction, as a paler last pixel, from half a pixel on.
 * Inside the tile a pixel has the colour that the gradient has at the pixel's middle: no paler edges there.
 */
private fun tileEnd(end: Float): Float = floor(end).let { if (end - it < .5f) it else end }
private fun firstPixel(from: Float): Float = floor(from + .5f)
private fun lastPixel(to: Float): Float = ceil(to - .5f)

/** `.cov-gen`: a darker first line, then four lines of text. [width] is that of the paper inside the border, which begins [x] and [y] of a pixel from its whole one. */
internal fun Density.coverText(width: Float, x: Float = 0f, y: Float = 0f): CoverDrawing {
    val home = BitikDimens.Home
    val left = firstPixel(x + home.coverPaddingH.toPx())
    val right = tileEnd(left + width - home.coverPatternInset.toPx())
    val headTop = firstPixel(y + home.coverPaddingTop.toPx())
    val heading = Rect(left, headTop, tileEnd(left + width * home.coverHeadingWidth), tileEnd(headTop + home.coverHeadingHeight.toPx()))
    val top = firstPixel(y + home.coverTextTop.toPx())
    val lines = stripes(top, home.coverTextGap.toPx(), home.coverTextStep.toPx(), home.coverTextStep.toPx(), home.coverTextHeight.toPx())
    return CoverDrawing(heading, lines.map { (from, to) -> Rect(left, from, right, to) })
}

/** `.cov-gen.grid`: a line on top and four rows under it, crossed by the lines of three columns. */
internal fun Density.coverGrid(width: Float, x: Float = 0f, y: Float = 0f): CoverDrawing {
    val home = BitikDimens.Home
    val line = home.coverGridLine.toPx()
    val left = firstPixel(x + home.coverPaddingH.toPx())
    val top = firstPixel(y + home.coverGridTop.toPx())
    val inner = width - home.coverPatternInset.toPx()
    val right = tileEnd(left + inner)
    val bottom = tileEnd(top + home.coverGridHeight.toPx())
    val step = (inner - line) / home.coverGridColumns
    val rows = stripes(firstPixel(y + home.coverGridRowsTop.toPx()), home.coverGridGap.toPx(), home.coverGridStep.toPx(), home.coverGridStep.toPx(), home.coverGridRowsHeight.toPx())
    val columns = stripes(left, 0f, line, step, inner)
    return CoverDrawing(
        heading = null,
        lines = listOf(Rect(left, top, right, tileEnd(top + line))) + rows.map { (from, to) -> Rect(left, from, right, to) } + columns.map { (from, to) -> Rect(from, top, to, bottom) },
    )
}

/** A `repeating-linear-gradient` with the colour between [from] and [to] of every [step], in a tile of [length] that starts at [start]. */
private fun stripes(start: Float, from: Float, to: Float, step: Float, length: Float): List<Pair<Float, Float>> {
    val end = tileEnd(start + length)
    // the first half pixel of a stripe that would begin at the very end does not count: float arithmetic, not a line
    val count = ceil((length - from - .5f) / step).toInt()
    return List(count) { i ->
        val at = start + i * step
        // never less than a pixel: at a density under 1 a line may lie between the middles of two
        val first = firstPixel(at + from)
        first to max(if (i == count - 1) end else lastPixel(at + to), first + 1)
    }
}
