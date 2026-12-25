package uz.bitik.gallery.parity

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikShadows
import uz.bitik.design.components.FavouriteCover
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.NewDocumentButton
import uz.bitik.design.components.OpenFileButton
import uz.bitik.design.components.RecentCard
import uz.bitik.design.components.RecentRow
import uz.bitik.design.components.SectionTitle
import uz.bitik.design.components.ShelfCaption
import uz.bitik.design.components.coverName
import uz.bitik.design.components.fileTag
import uz.bitik.design.components.shelfCoverWidth

// The pieces of the home page with the files that tests/parity/targets.js puts into the web app's lists.

private class Recent(val name: String, val family: FileFamily, val type: String, val size: String, val time: String, val favourite: Boolean = false)

private val TODAY = listOf(
    Recent("Hisobot.xlsx", FileFamily.Sheet, "Excel", "39 KB", "14:05"),
    Recent("Shartnoma.docx", FileFamily.Word, "Word", "81 KB", "12:48", favourite = true),
    Recent("Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx", FileFamily.Slide, "PowerPoint", "2,3 MB", "09:30"),
    Recent("Buyruq.pdf", FileFamily.Pdf, "PDF", "156 KB", "08:15"),
)

@Composable
private fun Row(index: Int, modifier: Modifier = Modifier) = with(TODAY[index]) {
    RecentRow(
        name, meta = words(type) + " · " + size, tag = fileTag(name, type), family, index, onClick = {}, modifier, time = time,
        favouriteLabel = if (favourite) words("Tanlangan") else null, longClickLabel = "Boşqa amallar", onLongClick = {},
    )
}

/** As the home page's strip asks for it on this phone. The phone's density: outside of the theme, but that has the same. */
@Composable
private fun stripCover() = with(LocalDensity.current) { shelfCoverWidth(LocalConfiguration.current.screenWidthDp.dp) }

@Composable
private fun Cover(file: String, type: String, family: FileFamily, missing: Boolean = false, width: Dp = stripCover()) = Stage({ desk }) {
    FavouriteCover(
        coverName(file), fileTag(file, type), family, width, onClick = {},
        missingLabel = if (missing) words("Oçib bölmaydi") else null, longClickLabel = "Boşqa amallar", onLongClick = {},
    )
}

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun SectionTitle() = Stage({ desk }, gutter = 16.dp) { SectionTitle(words("Bugun")) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FavCover() = Cover("Pasport nusxasi va boşqa hujjatlar.pdf", "PDF", FileFamily.Pdf)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FavCoverTable() = Cover("Jadval.xlsx", "Excel", FileFamily.Sheet)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun FavCoverMissing() = Cover("Pasport nusxasi va boşqa hujjatlar.pdf", "PDF", FileFamily.Pdf, missing = true)

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun RecentRow() = Stage({ chrome }, gutter = 16.dp) { Row(1) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun RecentRowLong() = Stage({ chrome }, gutter = 16.dp) { Row(2) }

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun RecentCard() = Stage({ desk }, gutter = 16.dp) { RecentCard(TODAY.size) { for (i in TODAY.indices) Row(i) } }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun FabOpen() = Stage({ desk }, room = shadowRoom(BitikShadows.fabOpen)) { OpenFileButton(words("Fayl oçiş"), onClick = {}) }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun FabNew() = Stage({ desk }, room = shadowRoom(BitikShadows.fabNew)) { NewDocumentButton(words("Yangi hujjat yoziş"), onClick = {}) }

// ---------- more states ----------

/**
 * A cover of which the browser paints 226 px at 360 dp, not 227 (KDoc of `width`): the same must come out here when it is told so.
 * At 2.625 px per dp and the normal text size only, where the cover is 226.5 px wide; the previews of the other densities show the
 * same cover a hair narrower, which changes nothing there.
 */
@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun FavCoverNarrow() = Cover("Jadval.xlsx", "Excel", FileFamily.Sheet, width = with(LocalDensity.current) { (shelfCoverWidth(LocalConfiguration.current.screenWidthDp.dp).toPx() - .1f).toDp() })

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FavCoverHyphen() = Cover("Ariza — 2026-yil uçun yakuniy nusxa.docx", "Word", FileFamily.Word)

@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun FavCoverHyphenMissing() = Cover("Bayonnoma-yanvar oyi.docx", "Word", FileFamily.Word, missing = true)

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun RecentRowFocus() = Stage({ chrome }, gutter = 16.dp) { WithKeys { Row(1, it) } }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun ShelfCaption() = Stage({ desk }) { ShelfCaption(words("Tanlanganlar"), Modifier.padding(horizontal = 16.dp), words("Hammasi · {n}").replace("{n}", "5")) }

@PreviewTest @Parity360 @Parity412 @ParityLanguages @ParityLargeText @ParityPhone
@Composable
fun ShelfCaptionOpen() = Stage({ desk }) { ShelfCaption(words("Tanlanganlar"), Modifier.padding(horizontal = 16.dp), words("Kamroq körsatiş"), expanded = true) }

/** Up to four favourites: nothing to unfold. */
@PreviewTest @Parity360 @Parity412 @ParityLargeText @ParityPhone
@Composable
fun ShelfCaptionFew() = Stage({ desk }) { ShelfCaption(words("Tanlanganlar"), Modifier.padding(horizontal = 16.dp)) }

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun FavCoverFocus() = Stage({ desk }, room = RingRoom) {
    WithKeys { FavouriteCover(coverName("Pasport nusxasi va boşqa hujjatlar.pdf"), "PDF", FileFamily.Pdf, stripCover(), {}, it) }
}

@PreviewTest @Parity360 @Parity412 @ParityPhone
@Composable
fun FabOpenFocus() = Stage({ desk }, room = shadowRoom(BitikShadows.fabOpen)) { WithKeys { OpenFileButton(words("Fayl oçiş"), onClick = {}, it) } }
