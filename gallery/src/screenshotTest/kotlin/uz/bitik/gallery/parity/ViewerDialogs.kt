package uz.bitik.gallery.parity

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.Fact
import uz.bitik.design.components.FactsDialogContent
import uz.bitik.design.components.PageDialogContent
import uz.bitik.design.components.PageDialogWords
import uz.bitik.design.components.QuestionPanel
import uz.bitik.design.components.QuestionWords

// "Go to page", "About the file" and the question about changes that are not saved, without their window.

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

@Composable
private fun Question(question: String, confirm: String, other: String, cancel: String? = "Bekor qiliş") = QuestionOnScreen {
    QuestionPanel(QuestionWords(words(question), words(confirm), words(other), cancel?.let { words(it) }), {}, {}, {}, Modifier.requiredWidth(panelWidth()), screenWidth())
}

/** Leaving a table that was changed. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun QuestionLeave() = Question("Jadvaldagi özgarişlar saqlanmagan.", "Saqlaş", "Saqlamasdan çiqiş")

/** "Tugatiş" of the same table. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun QuestionFinish() = Question("Özgarişlar saqlanmagan.", "Saqlaş", "Saqlamasdan tugatiş")

/** Half a formula in a cell: two answers. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun QuestionFormula() = Question("Formula oxirigaça yozilmagan.", "Tahrirlaş", "Formulasiz davom etiş", cancel = null)
