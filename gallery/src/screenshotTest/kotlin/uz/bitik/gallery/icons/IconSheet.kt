package uz.bitik.gallery.icons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikTheme
import uz.bitik.design.icons.BitikFlag
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg
import uz.bitik.gallery.PHONE
import uz.bitik.gallery.tokensOf

private class Use(val name: String, val icon: BitikSvg, val size: Dp, val tint: BitikColors.() -> Color, val on: BitikColors.() -> Color)
private val icons = tokensOf<BitikSvg>(BitikIcons).toMap()
private fun use(name: String, size: Dp, on: BitikColors.() -> Color = { chrome }, tint: BitikColors.() -> Color) = Use(name, icons.getValue(name), size, tint, on)

private val icon = BitikDimens.icon
/**
 * Every icon at every size and in the colour that the app uses it in: six in a row, 64 dp apart, 6 dp from the left and the top
 * of the cell. tests/web/icons.test.js reads the names from this list and lays the web's icons out in the same order.
 */
private val USES = listOf(
    use("Logo", BitikDimens.home.logo, { desk }) { danger },
    use("HomeSettings", icon.standard, { desk }) { ink },
    use("HomeSearch", icon.small, { field }) { fieldInk },
    use("HomeClear", icon.standard, { field }) { ink },
    use("HomeNew", icon.standard) { ink },
    use("HomeOpen", icon.fab, { fabOpen }) { onFabOpen },

    use("Back", icon.standard, { desk }) { ink },
    use("SettingsLanguage", icon.settings) { accent },
    use("SettingsPrivacy", icon.settings) { accent },
    use("SettingsLicenses", icon.settings) { accent },
    use("SettingsDiagnostics", icon.settings) { accent },
    use("SettingsChev", icon.chevron) { muted },

    use("BarEdit", icon.standard) { ink },
    use("BarSave", icon.standard, { accent }) { onAccent },
    use("BarMore", icon.standard) { ink },
    use("FindPrev", icon.standard) { ink },
    use("FindNext", icon.standard) { ink },
    use("FindClose", icon.standard) { ink },

    use("Search", icon.menu) { accent },
    use("Page", icon.menu) { accent },
    use("Rotl", icon.menu) { accent },
    use("Land", icon.menu) { accent },
    use("Moon", icon.menu) { accent },
    use("Star", icon.menu) { accent },

    use("StarFilled", icon.menu) { accent },
    use("Tag", icon.menu) { accent },
    use("MenuShare", icon.menu) { accent },
    use("MenuExt", icon.menu) { accent },
    use("Down", icon.menu) { accent },
    use("Edit", icon.menu) { accent },

    use("Info", icon.menu) { accent },
    use("Star", icon.standard) { ink },
    use("StarFilled", icon.standard) { ink },
    use("Tag", icon.standard) { ink },
    use("Trash", icon.standard) { danger },
    use("X", icon.standard) { ink },

    use("X", icon.clear) { muted },
    use("RowStar", icon.rowState) { accent },
    use("Warn", icon.warning, { desk }) { danger },
    use("Copy", icon.standard) { ink },
    use("Copy", icon.standard, { accent }) { onAccent },
    use("Down", icon.standard, { accent }) { onAccent },

    use("Ext", icon.standard, { accent }) { onAccent },
    use("Share", icon.standard) { ink },
    use("Folder", icon.folder, { accentSoft }) { accent },
    use("Chev", icon.standard) { muted },
    use("Play", icon.audio, { accentSoft }) { accent },
    use("Music", icon.audio, { accentSoft }) { accent },

    // from 420 dp of width on the button has a word next to a smaller icon
    use("BarEdit", icon.pill, { chrome2 }) { ink },
    use("BarSave", icon.pill, { accent }) { onAccent },

    // not a size of the app: 97.1 pixels, to see that nothing is painted beyond the box
    use("Logo", 37.dp, { desk }) { danger },
)
private val FLAGS = listOf(BitikFlags.row, BitikFlags.menu).flatMap { size -> tokensOf<BitikSvg>(BitikFlags).map { it.second to size } }

@PreviewTest @Preview(device = PHONE, heightDp = 704) @Composable fun IconsLight() = Icons(dark = false)
@PreviewTest @Preview(device = PHONE, heightDp = 704) @Composable fun IconsDark() = Icons(dark = true)

@Composable
private fun Icons(dark: Boolean) = BitikTheme(dark) {
    val missing = icons.keys - USES.map { it.name }.toSet()
    check(missing.isEmpty()) { "not on the sheet: $missing" }
    val colors = BitikTheme.colors
    Column(Modifier.fillMaxSize().background(colors.desk)) {
        for (row in USES.chunked(6)) Row {
            for (u in row) Cell(u.on(colors)) { BitikIcon(u.icon, tint = u.tint(colors), size = u.size) }
        }
        for (row in FLAGS.chunked(6)) Row {
            for ((flag, size) in row) Cell(colors.chrome) { BitikFlag(flag, size = size) }
        }
    }
}

@Composable
private fun Cell(background: Color, content: @Composable () -> Unit) = Box(Modifier.size(64.dp).background(background).padding(start = 6.dp, top = 6.dp)) { content() }
