package uz.bitik.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikFonts
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType

// Uzbek (Latin, Cyrillic), Russian, Karakalpak: words of the interface with the letters that fonts tend to lack.
// ǵ is not in Golos Text at all: the phone's own font draws it, on the web side too.
private val SAMPLES = listOf(
    "Sönggi öqilgan fayl, yoruğ, uçun, qoşiş 0123",
    "Сўнгги ўқилган файл, ёруғ, ҳужжат, қўшиш 0123",
    "Объём файла, щёлкните, ещё, эту 0123",
    "Ózgertiw, jańa fayl, ashıw, súwret, qosıń, aqırǵı 0123",
)

@PreviewTest @Preview(device = PHONE, heightDp = 2268) @Composable fun Type1() = TypePage(0)
@PreviewTest @Preview(device = PHONE, heightDp = 2756) @Composable fun Type2() = TypePage(1)
@PreviewTest @Preview(device = PHONE, heightDp = 2110) @Composable fun Type3() = TypePage(2)
@PreviewTest @Preview(device = PHONE, heightDp = 2112) @Composable fun Type4() = TypePage(3)

private const val PAGES = 4

@Composable
private fun TypePage(page: Int) = Sheet(dark = false, "Text styles ${page + 1} / $PAGES") {
    val all = tokensOf<TextStyle>(BitikType)
    val perPage = (all.size + PAGES - 1) / PAGES
    for ((name, style) in all.drop(page * perPage).take(perPage)) {
        val line = if (style.lineHeight.isEm) "line ${style.lineHeight.value}" else "line normal"
        val spacing = style.letterSpacing.let { if (it.value == 0f) "" else ", spacing $it" }
        Label("$name: ${style.fontSize.value} / ${style.fontWeight?.weight}, $line$spacing${if (style.fontFeatureSettings != null) ", tabular" else ""}", BitikTheme.type.viewerMeta, muted = true)
        Column(Modifier.fillMaxWidth().background(BitikTheme.colors.chrome, BitikTheme.shapes.input).padding(10.dp)) {
            // the reader font has four characters only
            for (s in if (style.fontFamily == BitikFonts.reader) listOf("AaA−A+") else SAMPLES) Label(s, style)
        }
    }
}
