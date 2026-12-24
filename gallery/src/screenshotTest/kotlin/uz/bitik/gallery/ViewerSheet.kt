package uz.bitik.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.IconButton
import uz.bitik.design.components.IconButtonKind
import uz.bitik.design.components.MenuItem
import uz.bitik.design.components.MenuPanel
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.components.ViewerPhotoBar
import uz.bitik.design.components.ViewerTopBar
import uz.bitik.design.icons.BitikIcons

// What tests/parity has no picture of: the bar from 420 dp of width on, names that do not fit, the menu as a whole, a photo's
// buttons, and everything at a font scale of 1.3, where nothing may be cut off at the top or the bottom.

private const val WIDE = "spec:width=432dp,height=960dp,dpi=420"

@PreviewTest @Preview(device = WIDE, heightDp = 800) @Composable fun ViewerPiecesLight() = Pieces(dark = false)
@PreviewTest @Preview(device = WIDE, heightDp = 800) @Composable fun ViewerPiecesDark() = Pieces(dark = true)
@PreviewTest @Preview(device = PHONE, heightDp = 860) @Composable fun ViewerPiecesLargeText() = Pieces(dark = false, fontScale = 1.3f)

@Composable
private fun Pieces(dark: Boolean, fontScale: Float = 1f) = BitikTheme(dark, fontScale) {
    val long = "Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).xlsx"
    Column(Modifier.fillMaxWidth().background(BitikTheme.colors.desk), Arrangement.spacedBy(12.dp)) {
        for (edit in listOf(null, ViewerEdit("Tahrirlaş") {}, ViewerEdit("Saqlaş", editing = true) {}))
            ViewerTopBar("XLSX", BitikTheme.colors.files.sheet.accent, long, "Excel · 5,1 KB · 12 varaq · 1 204 qator · saqlanmagan", "Orqaga", {}, "Boşqa amallar", {}, edit = edit)
        ViewerPhotoBar("rasm.jpg", "Rasm", "Orqaga", {}, "Boşqa amallar", {}, Modifier.background(BitikTheme.colors.photoBackground).padding(bottom = 10.dp))
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            for (kind in IconButtonKind.entries) IconButton(BitikIcons.HomeClear, "Tozalaş", {}, kind = kind)
            IconButton(BitikIcons.FindPrev, "Oldingi", {}, enabled = false)
        }
        SearchField(remember { TextFieldState(long) }, "Fayl nomi böyiça qidiriş", "Tozalaş", Modifier.padding(horizontal = 16.dp))
        PagePill("1024 / 2048", "1024-sahifa, jami 2048. Sahifaga ötiş", {}, Modifier.padding(horizontal = 40.dp, vertical = 20.dp))
        MenuPanel(
            listOf(
                MenuItem("page", BitikIcons.Page, "Sahifaga ötiş", value = "1 / 3") {},
                MenuItem("land", BitikIcons.Land, "Ekranni yotqiziş", checked = true, stay = true) {},
                MenuItem("night", BitikIcons.Moon, "Tungi öqiş", checked = false, stay = true) {},
                MenuItem("fav", BitikIcons.StarFilled, "Tanlanganlardan olib taşlaş va yana ikki qatorga sığmaydigan söz") {},
                MenuItem("info", BitikIcons.Info, "Fayl haqida") {},
            ),
            onPick = {},
        )
    }
}
