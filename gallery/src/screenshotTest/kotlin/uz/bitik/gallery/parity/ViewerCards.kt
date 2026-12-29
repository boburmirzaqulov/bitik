package uz.bitik.gallery.parity

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.CardAction
import uz.bitik.design.components.FileCard
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.MediaCard
import uz.bitik.design.components.of
import uz.bitik.design.icons.BitikIcons

// What stands in a document's place: the card of each kind of file, with the words and the buttons that the page gives it.

@Composable
private fun save() = CardAction(words("Qurilmaga saqlaş"), BitikIcons.Down) {}
@Composable
private fun play() = CardAction(words("Telefon pleyerida oçiş")) {}
@Composable
private fun others() = listOf(CardAction(words("Boşqa ilovada oçiş"), BitikIcons.Ext) {}, CardAction(words("Ulaşiş"), BitikIcons.Share) {})

@Composable
private fun Card(tag: String, family: FileFamily, name: String, text: String, actions: List<CardAction>) =
    Stage({ desk }, gutter = 16.dp) { FileCard(tag, BitikTheme.colors.files.of(family).accent, name, text, actions) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun CardBroken() = Card("DOCX", FileFamily.Word, "buzuq.docx", words("Bu faylni oçişda xato böldi. Fayl buzilgan yoki format qöllab-quvvatlanmaydi.") + "\n453 B", others())

/** Two sentences, and a name in two lines. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun CardOffice() = Card(
    "MPP", FileFamily.Other, "Qurilish loyihasi — 2026-yil birinçi bosqiçi (yakuniy nusxa).mpp",
    words("Project rejasi") + ". " + words("Bu turdagi faylni içida körsatib bölmaydi — uni Microsoft ilovasida oçing.") + "\n453 B", others(),
)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun CardUnknown() = Card("BIN", FileFamily.Other, "belgi.bin", words("Bu turdagi faylni içida körsatib bölmaydi.") + "\n141 KB", others())

/** Three buttons, the first without an icon. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun CardSound() = Card("MP3", FileFamily.Audio, "ovoz.mp3", words("Bu audio yoki videoni içki pleyer öqiy olmadi.") + "\n453 B", listOf(play()) + others())

/** Out of an archive: there is no such file on the phone, and it can only be saved. */
@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun CardEntry() = Card("BIN", FileFamily.Other, "belgi.bin", words("Bu turdagi faylni içida körsatib bölmaydi.") + "\n2,0 KB", listOf(save()))

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParitySmallText @ParityLargeText @ParityPhone
@Composable
fun CardMedia() = Stage({ desk }, gutter = 16.dp) { MediaCard("video.mp4", "141 KB · " + words("telefon pleyerida oçiladi"), words("Ijro etiş"), {}) }
