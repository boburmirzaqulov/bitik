package uz.bitik.gallery.parity

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikShadows
import uz.bitik.design.components.ReaderPill
import uz.bitik.design.components.ReaderView
import uz.bitik.design.components.ReaderWords
import kotlin.math.min

// The buttons that float over a document.

/** The pill with the room of its shadow. It is offered the whole screen, whatever this is offered: which pixels it takes depends on where the middle of the screen is. */
@Composable
private fun Pill(
    view: ReaderView?, percent: Int = 100, open: Boolean = false, canShrink: Boolean = true, canGrow: Boolean = true, busy: Boolean = false,
    read: String = words("Öqiş"), page: String = words("Sahifa"), modifier: Modifier = Modifier,
) {
    val screen = screenWidth()
    val words = ReaderWords(read, page, words("Hujjat körinişi"), words("Matn ölçami"), words("Kiçikroq matn"), words("Kattaroq matn"))
    val room = shadowRoom(BitikShadows.readerPill)
    Stage({ chrome }, room = PaddingValues(top = room.calculateTopPadding(), bottom = room.calculateBottomPadding())) {
        Layout({ ReaderPill(words, view, percent, open, {}, {}, {}, modifier, canShrink, canGrow, busy) }) { (it), _ ->
            val all = screen.roundToPx()
            val pill = it.measure(Constraints(maxWidth = all))
            // the capture is cut off where the screen ends, as for a toast
            val reach = room.calculateLeftPadding(LayoutDirection.Ltr).roundToPx()
            val before = Alignment.CenterHorizontally.align(pill.width, all, LayoutDirection.Ltr)
            val left = min(reach, before)
            layout(left + pill.width + min(reach, all - before - pill.width), pill.height) { pill.place(left, 0) }
        }
    }
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun Reader() = Pill(ReaderView.Page)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderRead() = Pill(ReaderView.Read)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderBusy() = Pill(ReaderView.Read, busy = true)

@PreviewTest @Parity360 @Parity412 @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun ReaderSize() = Pill(ReaderView.Read, open = true)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderSizeLeast() = Pill(ReaderView.Read, 85, open = true, canShrink = false)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderSizeMost() = Pill(null, 150, open = true, canGrow = false)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderAa() = Pill(null)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderLines() = Pill(ReaderView.Page, read = "Çtenie", page = "Sahifalarini")

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ReaderThree() = Pill(ReaderView.Page, read = "Öqiş uçun", page = "Sahifalar bilan")

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun ReaderFocus() = WithKeys { Pill(ReaderView.Page, modifier = it) }
