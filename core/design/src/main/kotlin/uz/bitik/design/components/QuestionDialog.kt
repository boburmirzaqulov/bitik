package uz.bitik.design.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import uz.bitik.design.BitikDialog
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikType
import uz.bitik.design.cssBorder

/**
 * The words of [QuestionDialog]: "Özgarişlar saqlanmagan.", "Saqlaş", "Saqlamasdan çiqiş", "Bekor qiliş". A question whose first answer already leaves
 * everything as it is has no third: [cancel] is null for "Formula oxirigaça yozilmagan.", "Tahrirlaş", "Formulasiz davom etiş".
 */
@Immutable
data class QuestionWords(val question: String, val confirm: String, val other: String, val cancel: String? = null)

/**
 * A question with two or three answers under each other (`dialog(text, buttons)`): what is lost when a table is left without saving it, or a cell with half a formula
 * in it. [onConfirm] is the filled button, [onOther] the way on without it. [onCancel]: the last button if there are three, Back, a tap beside the dialog. None of
 * them closes it.
 *
 * As on the web none of its buttons has the focus, so that no key answers it by accident ([holdsTheKeys]), and it has no title: a screen reader is told the question as its name.
 */
@Composable
fun QuestionDialog(words: QuestionWords, onConfirm: () -> Unit, onOther: () -> Unit, onCancel: () -> Unit) = BitikDialog(onCancel) {
    BoxWithConstraints {
        val screen = maxWidth
        DialogLayer(onCancel, Alignment.Center, DialogRoom.Usual.margin) { QuestionPanel(words, onConfirm, onOther, onCancel, Modifier.holdsTheKeys(), screen) }
    }
}

/**
 * The first focus of the window, for a panel that shows and says nothing of it. Android gives a window with nothing focused in it to the first thing that can have the focus,
 * when it opens and also when the first key is pressed after a touch, before that key is delivered: Enter would press the filled button, which nobody has chosen. The panel
 * does nothing with it; left to Compose, Enter would go on to the first button, and press it if it is held down. Tab goes on from it to the first button and Shift+Tab to the last, and once left it is no stop any more.
 *
 * `focusTarget` and not `focusable`: that one tells a screen reader that the panel is a thing to stop at.
 */
@Composable
private fun Modifier.holdsTheKeys(): Modifier {
    val here = remember { FocusRequester() }
    var isNew by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { here.requestFocus() }
    return focusRequester(here).focusProperties { canFocus = isNew }.onFocusChanged { if (it.hasFocus && !it.isFocused) isNew = false }
        .onKeyEvent { it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.DirectionCenter }.focusTarget()          // the buttons take theirs before this
}

/** The panel of [QuestionDialog] without the window and the dimmed screen: `.dlg`. [screen] as for a [DialogPanel]. */
@Composable
fun QuestionPanel(words: QuestionWords, onConfirm: () -> Unit, onOther: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, screen: Dp = Dp.Unspecified) {
    val exact = remember { ExactRoom() }
    val room = DialogRoom.Usual
    val told = remember { ExactHeight() }
    PixelRows(modifier.panel(words.question, BitikDimens.dialog.maxWidth, screen, room, exact), gap = room.gap, top = room.paddingV, bottom = room.paddingV, told = LocalPanelHeight.current) {
        CompositionLocalProvider(LocalExactWidth provides exact) {
            WrappingText(words.question, BitikType.dialogText.wholePixelLines(), Modifier.browserLines(BitikType.dialogText))
            Layout(
                {
                    PrimaryButton(words.confirm, onConfirm)
                    SecondaryButton(words.other, onOther)
                    if (words.cancel != null) SecondaryButton(words.cancel, onCancel)
                },
                Modifier.inPixelRows(told),
                remember(told) { AnswersLayout(told) },
            )
        }
    }
}

/** `.dlg .acts{display:flex;flex-direction:column;gap:8px}`: buttons as wide as the dialog, the first one filled, their heights added before they are rounded. */
private class AnswersLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.maxOf(each).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val tops = IntArray(measurables.size)
        var y = told.begins
        val placed = measurables.mapIndexed { i, it ->
            val padding = if (i == 0) keptHigh(BitikDimens.buttonPrimaryPadding, BitikType.buttonPrimary) else keptHigh(BitikDimens.buttonPaddingV, BitikType.button)
            val inside = padding + cssBorder(BitikDimens.hairline)
            val high = it.minIntrinsicHeight(width) - 2 * inside.roundToPx() + 2 * inside.toPx()
            tops[i] = y.roundToInt()
            val bottom = (y + high).roundToInt()
            y += high + BitikSpace.gap8.toPx()
            it.measure(Constraints.fixed(width, bottom - tops[i]))
        }
        val exact = y - BitikSpace.gap8.toPx() - told.begins
        val height = exact.roundToInt()
        told.tell(exact, height)
        return layout(width, height) { placed.forEachIndexed { i, it -> it.placeRelative(0, tops[i]) } }
    }
}
