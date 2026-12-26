package uz.bitik.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.android.tools.screenshot.PreviewTest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import uz.bitik.design.BitikDialog
import uz.bitik.design.BitikPopup
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikTheme

/** An element with every kind of press look, at rest, pressed, hovered and focused: only "pressed" may differ from "rest". */
@PreviewTest @Preview(device = PHONE, heightDp = 460) @Composable fun PressLight() = Press(dark = false)
@PreviewTest @Preview(device = PHONE, heightDp = 460) @Composable fun PressDark() = Press(dark = true)

@Composable
private fun Press(dark: Boolean) = Sheet(dark, "Rest, pressed, hovered, focused") {
    val shape = BitikTheme.shapes.button
    for ((name, look) in listOf("clickable, no choice" to LocalIndication.current, "fill" to BitikPress.fill(shape), "button" to BitikPress.button, "fab" to BitikPress.fab, "cover" to BitikPress.cover)) {
        Label(name, muted = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (i in listOf(null, PressInteraction.Press(Offset.Zero), HoverInteraction.Enter(), FocusInteraction.Focus())) Pressable(look, i, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Pressable(look: Indication, interaction: Interaction?, modifier: Modifier) {
    val source = remember(interaction) { StuckAt(interaction) }
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.button
    // for "fill" the background has to come first, for the scales the click
    val background = Modifier.background(colors.chrome, shape).border(BitikTheme.hairline, colors.line, shape)
    val click = Modifier.clickable(source, look) { }
    Box(modifier.height(48.dp).then(if (look == BitikPress.fill(shape)) background.then(click) else click.then(background)), Alignment.Center) { Label("Oçiş") }
}

/** The renderer takes one frame and runs no effects: the interaction is there from the start. */
private class StuckAt(interaction: Interaction?) : MutableInteractionSource {
    override val interactions = if (interaction == null) emptyFlow() else flowOf(interaction)
    override suspend fun emit(interaction: Interaction) {}
    override fun tryEmit(interaction: Interaction) = true
}

/**
 * The phone's font size is doubled here. Bars: the font scale that text gets, 100 dp for a scale of 1. The first four (read by
 * tests/web/design.test.js) with the theme pinned to 1: in the theme, in BitikPopup, in BitikDialog and, to show that the picture can tell, in
 * Compose's own Popup. The others with the theme as a screen has it, following the phone: in the theme, BitikPopup and BitikDialog.
 */
@PreviewTest
@Preview(device = PHONE, heightDp = 120, fontScale = 2f)
@Composable
fun WindowFontScale() {
    // windows are composed before the first frame is drawn, so that frame can already show what they saw
    val seen = remember { arrayOfNulls<Pair<Float, Boolean>>(7) }
    @Composable fun Look(i: Int) {
        val themed = LocalIndication.current == BitikPress.none && LocalTextSelectionColors.current.handleColor == BitikTheme.colors.accent && BitikTheme.colors.isDark
        seen[i] = LocalDensity.current.fontScale to themed
        Box(Modifier.size(1.dp))
    }
    BitikTheme(dark = true, fontScale = 1f) {
        Look(0)
        BitikPopup(Corner) { Look(1) }
        BitikDialog(onDismissRequest = {}) { Look(2) }
        Popup(Corner) { Look(3) }
    }
    BitikTheme(dark = true) {
        Look(4)
        BitikPopup(Corner) { Look(5) }
        BitikDialog(onDismissRequest = {}) { Look(6) }
    }
    Canvas(Modifier.fillMaxSize()) {
        check(seen.map { it?.first } == listOf(1f, 1f, 1f, 2f, 2f, 2f, 2f)) { "font scales: ${seen.toList()}" }
        drawRect(Color.White)
        seen.forEachIndexed { i, look -> if (look != null) drawRect(if (look.second) Color.Black else Color.Red, Offset(0f, (4 + 16 * i).dp.toPx()), Size((100 * look.first).dp.toPx(), 8.dp.toPx())) }
    }
}

private object Corner : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}
