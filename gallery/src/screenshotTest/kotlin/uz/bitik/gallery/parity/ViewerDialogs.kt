package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FactsDialogContent
import uz.bitik.design.components.PageDialogContent
import uz.bitik.design.components.PageDialogWords

// "Go to page" and "About the file", without their window.

@Composable
private fun GoTo(number: String, wrong: Boolean = false, source: MutableInteractionSource? = null) = DialogOnScreen(words("Sahifaga ötiş")) {
    val words = PageDialogWords(words("Sahifaga ötiş"), words("Sahifa raqami") + " (1–3)", words("1 dan {n} gaça raqam yozing.", "n" to 3), words("Bekor qiliş"), words("Ötiş"))
    PageDialogContent(words, remember { TextFieldState(number) }, 3, {}, {}, wrong, interactionSource = source)
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun PageDialog() = GoTo("1")

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun PageDialogFocus() = GoTo("1", source = Focused)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun PageDialogWrong() = GoTo("99", wrong = true)

@Composable
private fun Facts(name: String, type: String) = DialogOnScreen(words("Fayl haqida")) {
    FactsDialogContent(listOf(Fact(words("Nomi"), name), Fact(words("Turi"), type), Fact(words("Hajmi"), "2,4 KB"), Fact(words("Sahifalar"), "3")), words("Yopiş"), {})
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun FactsDialog() = Facts("qidiruv.pdf", "PDF")

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FactsDialogLong() = Facts("Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx", "Buyruq_2026-yil_yanvar_fevral_mart_nusxasi_yakuniy.pdf")
