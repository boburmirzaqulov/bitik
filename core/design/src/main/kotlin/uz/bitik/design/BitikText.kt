package uz.bitik.design

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

/**
 * Text in one of the styles of [BitikType]. The colour goes in apart from the style: it is used when the text is drawn, so
 * no new [TextStyle] is made and the text is not measured again when only the colour changes. [overflow] is for the CSS's
 * `text-overflow: ellipsis`.
 */
@Composable
fun BitikText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = BitikTheme.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) = BasicText(text, modifier, style, overflow = overflow, softWrap = softWrap, maxLines = maxLines, color = { color })
