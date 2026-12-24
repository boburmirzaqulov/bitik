package uz.bitik.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.FileTypeColors

@PreviewTest
@Preview(device = PHONE, heightDp = 1612)
@Composable
fun ColorsLight() = Colors(dark = false)

@PreviewTest
@Preview(device = PHONE, heightDp = 1612)
@Composable
fun ColorsDark() = Colors(dark = true)

@Composable
private fun Colors(dark: Boolean) = Sheet(dark, if (dark) "Colours, dark" else "Colours, light") {
    val colors = BitikTheme.colors
    // a colour is an inline class: its field is a long
    for (row in tokensOf<Long>(colors).chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((name, value) in row) Swatch(name, Color(value.toULong()), Modifier.weight(1f))
    }
    for ((name, f) in tokensOf<FileTypeColors>(colors.files)) FileRow(name, f)
}

@Composable
private fun Swatch(name: String, color: Color, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    // a chequered ground, so that a transparent colour looks transparent
    Box(
        Modifier.size(44.dp, 36.dp).border(BitikTheme.dimens.hairline, BitikTheme.colors.muted, BitikTheme.shapes.tag).padding(BitikTheme.dimens.hairline).clip(BitikTheme.shapes.firstRunTag).drawBehind {
            drawRect(Color.White)
            val s = 6.dp.toPx()
            for (x in 0..(size.width / s).toInt()) for (y in 0..(size.height / s).toInt()) if ((x + y) % 2 == 0) drawRect(Color(0xFFBBBBBB), Offset(x * s, y * s), Size(s, s))
            drawRect(color)
        },
    )
    Column {
        Label(name, BitikTheme.type.coverName)
        Label("#%08X".format(color.toArgb()), BitikTheme.type.archiveMeta, muted = true)
    }
}

/** The five colours of a file type as they are used: the tag, the tile, the tag on a cover. */
@Composable
private fun FileRow(name: String, f: FileTypeColors) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val type = BitikTheme.type
    val d = BitikTheme.dimens
    Label(name, modifier = Modifier.width(60.dp))
    Box(Modifier.size(d.viewer.tagMinWidth, d.viewer.tagHeight).background(f.accent, BitikTheme.shapes.tag), Alignment.Center) {
        BasicText("DOCX", style = type.tag.copy(color = BitikTheme.colors.tagInk))
    }
    Box(Modifier.size(d.home.fileTile).background(f.tile, BitikTheme.shapes.fileTile), Alignment.Center) {
        BasicText("DOCX", style = type.fileTile.copy(color = f.tileInk))
    }
    Box(Modifier.background(BitikTheme.colors.sheet, BitikTheme.shapes.coverPage).height(d.home.fileTile).padding(horizontal = 6.dp), Alignment.Center) {
        Box(Modifier.background(f.coverTag, BitikTheme.shapes.coverTag).padding(d.home.coverTagPaddingH, d.home.coverTagPaddingV)) {
            BasicText("DOCX", style = type.coverTag.copy(color = f.coverTagInk))
        }
    }
    Label("#%06X".format(f.accent.toArgb() and 0xFFFFFF), type.archiveMeta, muted = true)
}
