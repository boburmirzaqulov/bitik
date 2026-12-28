package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.FindBar
import uz.bitik.design.components.FindCount
import uz.bitik.design.components.FindWords

// The bar that searches in the open document, in the states the web captures show.

@Composable
private fun Bar(text: String, count: FindCount, source: MutableInteractionSource? = null) = Stage({ desk }) {
    val words = FindWords(words("Qidiriş…"), words("Hujjatdan qidiriş"), words("Tozalaş"), words("Oldingi"), words("Keyingi"), words("Yopiş"))
    FindBar(remember { TextFieldState(text) }, words, count, {}, {}, {}, interactionSource = source)
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FindBar() = Bar("", FindCount.Untouched)

@PreviewTest @Parity360 @Parity412 @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FindBarFound() = Bar("matn", FindCount.found(3, 200), Focused)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FindBarBusy() = Bar("Qator 7:", FindCount.busy(1280))

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FindBarMore() = Bar("a", FindCount.found(99999, 100000, more = true))

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FindBarNone() = Bar("Faylda heç yöq va maydonga siğmaydigan juda uzun matn, yana bir neça söz", FindCount.Nothing)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FindBarNotext() = Bar("zzzz", FindCount.Nothing)
