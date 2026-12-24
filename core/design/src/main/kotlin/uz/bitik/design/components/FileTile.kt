package uz.bitik.design.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikFileColors
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.FileTypeColors
import java.util.Locale

/** The kinds of files that have a colour of their own: the keys of `FAM` in web/index.html. */
enum class FileFamily { Word, Sheet, Slide, Pdf, Text, Image, Video, Audio, Archive, Other }

/** The colours of a [family]: `tint()` and `famColor()` of the web. */
fun BitikFileColors.of(family: FileFamily): FileTypeColors = when (family) {
    FileFamily.Word -> word
    FileFamily.Sheet -> sheet
    FileFamily.Slide -> slide
    FileFamily.Pdf -> pdf
    FileFamily.Text -> text
    FileFamily.Image -> image
    FileFamily.Video -> video
    FileFamily.Audio -> audio
    FileFamily.Archive -> archive
    FileFamily.Other -> other
}

/**
 * The letters on a file's tile and cover, `tagFor()` of the web: the extension of [fileName] in capitals, at most five of them,
 * or [familyName] (`FAM[…].name`, in Uzbek in every language: the web does not translate tags) for a file without one.
 */
fun fileTag(fileName: String, familyName: String): String =
    (EXTENSION.find(fileName)?.groupValues?.get(1) ?: familyName).uppercase(Locale.ROOT).take(5)

/**
 * The name under a cover, `favLabel()` of the web: the [title] its owner gave it, else [fileName] without its folder and its
 * extension (the cover shows the type). A name that is nothing but an extension (".env") stays whole.
 */
fun coverName(fileName: String, title: String? = null): String {
    if (!title.isNullOrEmpty()) return title
    val name = fileName.substringAfterLast('/')
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}

/** `extOf()` of the web: Latin letters and digits only, so "Hisobot.yakuniy nusxa" has no extension. `\z`: Java's `$` also matches before a line break at the end, JavaScript's does not. */
private val EXTENSION = Regex("""\.([a-zA-Z0-9]+)\z""")

/**
 * A file's type as a quiet tile (`.ft`): [tag] in the colours of its [family]. A photo shows itself: give it its [picture] when
 * there is one. Silent for a screen reader, as on the web: the row says the name and the type.
 * It is 36 dp and grows with the text size of the phone: its letters would be cut off otherwise.
 */
@Composable
fun FileTile(tag: String, family: FileFamily, modifier: Modifier = Modifier, picture: ImageBitmap? = null) {
    val colors = BitikTheme.colors.files.of(family)
    Box(modifier.clearAndSetSemantics { }.size(LocalDensity.current.fileTileSize()).clip(BitikTheme.shapes.fileTile).background(colors.tile), Alignment.Center) {
        if (picture == null) BitikText(tag, BitikTheme.type.fileTile, Modifier.fillMaxWidth().wrapContentWidth(tagLetters(BitikTheme.type.fileTile), unbounded = true), colors.tileInk, maxLines = 1, softWrap = false)
        else Image(picture, null, Modifier.matchParentSize().background(BitikTheme.colors.chrome2), contentScale = ContentScale.Crop)
    }
}

/** `.ft`: 36 dp for letters of 10 sp. Measured by the letters: above 1.03 Android enlarges small text more than the font scale says. */
internal fun Density.fileTileSize(): Dp = BitikDimens.Home.fileTile * textGrowth(BitikType.fileTile)

/** How much larger than at the normal text size [style] is on this phone. */
internal fun Density.textGrowth(style: TextStyle): Float = style.fontSize.toPx() / (style.fontSize.value * density)
