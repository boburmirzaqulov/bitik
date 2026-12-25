package uz.bitik.gallery.largetext

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.MenuPanel
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.RecentCard
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.SectionTitle
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SettingsRow
import uz.bitik.design.components.ShelfCaption
import uz.bitik.design.components.SwitchRow
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang

// For a person: the components on the narrowest phone (320 dp), on the left at 130 % in the light theme, on the right at 200 % in the
// dark one, every sheet in another language. What is right and wrong in them, LargeTextCheck knows; whether they look well, it does not.

/** As high as it gets; few pixels, because these pictures are kept in the repository. */
private const val SHEET = "spec:width=648dp,height=1600dp,dpi=200"

@PreviewTest @Preview(device = SHEET) @Composable fun LargeTextHome() = Sheet(Lang.UZ) { say ->
    Column(Modifier.padding(horizontal = 16.dp)) {
        SearchField(remember { TextFieldState() }, say("Fayl nomi böyiça qidiriş"), say("Tozalaş"), Modifier.padding(vertical = 6.dp))
        ShelfCaption(say("Tanlanganlar"), action = say("Kamroq körsatiş"), expanded = true)
        Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp)) {
            Cover(say, "Pasport nusxasi va boşqa hujjatlar", "XHTML", FileFamily.Text)
            Cover(say, "Jadval", "XLSX", FileFamily.Sheet, missing = true)
        }
        SectionTitle(say("Bugun"))
        RecentCard(3) {
            Recent(say, 0, "Shartnoma.docx", "Word · 81 KB", "DOCX", FileFamily.Word)
            Recent(say, 1, LONG_NAME, say("Matn") + " · 1 204 KB", "XHTML", FileFamily.Text, star = false, time = "09:30")
            Recent(say, 2, "Buyruq.pdf", "PDF · 156 KB", "PDF", FileFamily.Pdf, star = false, time = null)
        }
    }
    FloatingButtons(say)
}

@PreviewTest @Preview(device = SHEET) @Composable fun LargeTextSettings() = Sheet(Lang.RU) { say ->
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        SettingsCard {
            SettingsRow(BitikIcons.SettingsLanguage, say("Ilova tili"), {}, value = Lang.RU.label, flag = BitikFlags.Ru)
            SettingsRow(BitikIcons.SettingsLanguage, say("Ilova tili"), {}, value = Lang.KAA.label, flag = BitikFlags.Kk, divider = false)
        }
        SettingsCard {
            SwitchRow(say("Tungi öqiş"), false, {}, hint = say("Qoronğida hujjat sahifasi xiralaşadi"))
            SwitchRow(say("Fayl körinişlari"), true, {}, hint = say("Tanlanganlar va rasmlarning kiçik surati"), divider = false)
        }
        SettingsCard { SettingsRow(BitikIcons.SettingsPrivacy, say("Maxfiylik siyosati"), {}); SettingsRow(BitikIcons.SettingsDiagnostics, say("Diagnostika"), {}, divider = false) }
    }
}

@PreviewTest @Preview(device = SHEET) @Composable fun LargeTextViewer() = Sheet(Lang.KAA) { say ->
    Bar(say, "XHTML", ViewerEdit(say("Tahrirlaş")) {})
    PagePill("1024 / 2048", "", {}, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    MenuPanel(menuItems(say, "1024 / 2048").filter { it.id in setOf("page", "land", "fav", "edit") }, {}, insets = WindowInsets())
}

@PreviewTest @Preview(device = SHEET) @Composable fun LargeTextDialogs() = Sheet(Lang.UZC) { say ->
    NameDialogPanel(say, LONG_NAME)
    ActionsPanel(say)
    Box(Modifier.width(320.dp).padding(horizontal = 16.dp)) { BitikToast(say("Tanlanganlardan olib taşlandi"), action = say("Qaytariş")) }
}

@Composable
private fun Sheet(lang: Lang, pieces: @Composable (Say) -> Unit) = Row(Modifier.width(648.dp), Arrangement.spacedBy(8.dp)) {
    for (percent in listOf(130, 200)) BitikTheme(dark = percent == 200, fontScale = percent / 100f) {
        OnScreen(320) { Column(Modifier.background(BitikTheme.colors.desk).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) { pieces(Say(lang)) } }
    }
}
