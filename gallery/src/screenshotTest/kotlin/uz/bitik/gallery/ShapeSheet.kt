package uz.bitik.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikShadow
import uz.bitik.design.BitikShadows
import uz.bitik.design.BitikShapes
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow

@PreviewTest
@Preview(device = PHONE, heightDp = 1420)
@Composable
fun RadiiAndSpacing() = Sheet(dark = false, "Radii") {
    for (row in tokensOf<RoundedCornerShape>(BitikShapes).chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((name, shape) in row) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp, 44.dp).background(BitikTheme.colors.accentSoft, shape).border(BitikTheme.hairline, BitikTheme.colors.accent, shape))
            Label(name, BitikTheme.type.viewerMeta)
        }
        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
    }
    Label("Gaps", BitikTheme.type.dialogTitle)
    // a Dp is an inline class: its field is a float
    for ((name, dp) in tokensOf<Float>(BitikSpace)) Row(verticalAlignment = Alignment.CenterVertically) {
        Label(name, BitikTheme.type.viewerMeta, modifier = Modifier.width(60.dp))
        Box(Modifier.size(12.dp).background(BitikTheme.colors.line))
        Box(Modifier.width(dp.dp).height(12.dp).background(BitikTheme.colors.accent))
        Box(Modifier.size(12.dp).background(BitikTheme.colors.line))
    }
}

/** White boxes of 96 x 40 on white, 120 dp apart: tests/web/design.test.js draws the same with CSS. (8 dp are 21 whole pixels here.) */
@PreviewTest
@Preview(device = PHONE, heightDp = 1580)
@Composable
fun Shadows() = BitikTheme(dark = false) {
    Box(Modifier.fillMaxWidth().height(1580.dp).background(Color.White)) {
        tokensOf<BitikShadow>(BitikShadows).forEachIndexed { i, (name, shadow) ->
            Box(Modifier.offset(64.dp, (40 + 120 * i).dp).size(96.dp, 40.dp).bitikShadow(shadow, BitikTheme.shapes.button).background(Color.White, BitikTheme.shapes.button))
            Label(name, modifier = Modifier.offset(240.dp, (50 + 120 * i).dp))
        }
    }
}
