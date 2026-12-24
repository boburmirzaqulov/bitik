package uz.bitik.gallery.parity

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.FavouriteCover
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.NewDocumentButton
import uz.bitik.design.components.OpenFileButton
import uz.bitik.design.components.RecentCard
import uz.bitik.design.components.RecentRow
import uz.bitik.design.components.SectionTitle
import uz.bitik.design.components.coverName
import uz.bitik.design.components.fileTag
import uz.bitik.design.components.shelfCoverWidth
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

// The pieces of the home page with the files that tests/parity/targets.js puts into the web app's lists.

/** The app's own word for [uz] in the preview's language. */
@Composable
private fun word(uz: String) = Words.t(uz, checkNotNull(Lang.ofCode(parityLang())) { "no language " + parityLang() })

@Composable
private fun Stage(gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), onCard: Boolean = false, content: @Composable () -> Unit) = BitikTheme(isSystemInDarkTheme()) {
    val behind: Color = if (onCard) BitikTheme.colors.chrome else BitikTheme.colors.desk
    ParityStage(behind, gutter, room, content)
}

private class Recent(val name: String, val family: FileFamily, val type: String, val size: String, val time: String, val favourite: Boolean = false)

private val TODAY = listOf(
    Recent("Hisobot.xlsx", FileFamily.Sheet, "Excel", "39 KB", "14:05"),
    Recent("Shartnoma.docx", FileFamily.Word, "Word", "81 KB", "12:48", favourite = true),
    Recent("Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx", FileFamily.Slide, "PowerPoint", "2,3 MB", "09:30"),
    Recent("Buyruq.pdf", FileFamily.Pdf, "PDF", "156 KB", "08:15"),
)

@Composable
private fun Row(index: Int) = with(TODAY[index]) {
    RecentRow(
        name, meta = word(type) + " · " + size, tag = fileTag(name, type), family, index, onClick = {}, time = time,
        favouriteLabel = if (favourite) word("Tanlangan") else null, longClickLabel = word("Boşqa amallar uçun bosib turing"), onLongClick = {},
    )
}

@Composable
private fun Cover(file: String, type: String, family: FileFamily, missing: Boolean = false) = Stage {
    FavouriteCover(
        coverName(file), fileTag(file, type), family, onClick = {}, width = shelfCoverWidth(LocalConfiguration.current.screenWidthDp.dp),
        missingLabel = if (missing) word("Oçib bölmaydi") else null, longClickLabel = word("Boşqa amallar uçun bosib turing"), onLongClick = {},
    )
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun SectionTitle() = Stage(gutter = 16.dp) { SectionTitle(word("Bugun")) }

@PreviewTest @Parity360 @Parity412
@Composable
fun FavCover() = Cover("Pasport nusxasi va boşqa hujjatlar.pdf", "PDF", FileFamily.Pdf)

@PreviewTest @Parity360 @Parity412
@Composable
fun FavCoverTable() = Cover("Jadval.xlsx", "Excel", FileFamily.Sheet)

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun FavCoverMissing() = Cover("Pasport nusxasi va boşqa hujjatlar.pdf", "PDF", FileFamily.Pdf, missing = true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun RecentRow() = Stage(gutter = 16.dp, onCard = true) { Row(1) }

@PreviewTest @Parity360 @Parity412
@Composable
fun RecentRowLong() = Stage(gutter = 16.dp, onCard = true) { Row(2) }

@PreviewTest @Parity360 @Parity412
@Composable
fun RecentCard() = Stage(gutter = 16.dp) { RecentCard(TODAY.size) { for (i in TODAY.indices) Row(i) } }

@PreviewTest @Parity360 @Parity412 @ParityLanguages
@Composable
fun FabOpen() = Stage(room = PaddingValues(20.95.dp, 17.14.dp, 20.95.dp, 25.14.dp)) { OpenFileButton(word("Fayl oçiş"), onClick = {}) }

@PreviewTest @Parity360 @Parity412
@Composable
fun FabNew() = Stage(room = PaddingValues(14.86.dp, 12.95.dp, 14.86.dp, 17.14.dp)) { NewDocumentButton(word("Yangi hujjat yoziş"), onClick = {}) }
