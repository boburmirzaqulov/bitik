package uz.bitik.gallery.parity

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.tools.screenshot.PreviewTest

// THROWAWAY: two pieces rebuilt from literal values of the spec sheets, only to show that tests/parity works from end to
// end (tests/parity/README.md, "The demonstration"). Not components, nothing may use them; delete them with
// tests/parity/demo.pairs.json once real components are compared.

/** Golos Text, if someone has put a converted file into res/font for the demonstration; otherwise the system font. */
@Composable
private fun demoFont(): FontFamily {
    val c = LocalContext.current
    val id = c.resources.getIdentifier("golos_demo_600", "font", c.packageName)
    return if (id != 0) FontFamily(Font(id, FontWeight.SemiBold)) else FontFamily.Default
}

@PreviewTest
@Parity360
@Composable
fun BtnPrimary() {
    val dark = isSystemInDarkTheme()
    Box(Modifier.background(if (dark) Color(0xFF19211F) else Color(0xFFF8F9F8))) {
        Box(
            Modifier
                .background(if (dark) Color(0xFF52B5BE) else Color(0xFF0F6E7A), RoundedCornerShape(12.dp))
                .defaultMinSize(minWidth = 88.dp, minHeight = 44.dp)
                .padding(16.76.dp),          // the padding and the border, which has the colour of the fill
            contentAlignment = Alignment.Center,
        ) {
            BasicText("Saqlaş", style = TextStyle(color = if (dark) Color(0xFF0A1A1C) else Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = demoFont(), textMotion = TextMotion.Animated))
        }
    }
}

@PreviewTest
@Parity360
@Composable
fun SectionTitle() {
    val dark = isSystemInDarkTheme()
    Box(Modifier.background(if (dark) Color(0xFF111816) else Color(0xFFE4E8E6)).width(328.dp).padding(PaddingValues(start = 4.dp, top = 14.dp, end = 4.dp, bottom = 6.dp))) {
        BasicText(
            "Bugun",
            style = TextStyle(
                color = if (dark) Color(0xFF93A19D) else Color(0xFF5C6966), fontSize = 13.sp, lineHeight = 16.9.sp, fontWeight = FontWeight.SemiBold, fontFamily = demoFont(), textMotion = TextMotion.Animated,
                // CSS puts half of the extra line height above the letters and half below, on the first and last line too
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
        )
    }
}
