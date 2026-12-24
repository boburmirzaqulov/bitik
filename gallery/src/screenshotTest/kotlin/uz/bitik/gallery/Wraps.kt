package uz.bitik.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.DialogButtons
import uz.bitik.design.components.PrimaryButton
import uz.bitik.design.components.SecondaryButton
import uz.bitik.design.components.SettingsCard
import uz.bitik.design.components.SettingsRow
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikIcons

/**
 * Words that do not fit, which no capture of the web app has: the lines of a button are centred (in the first frame, the only one
 * here), a dialog's two buttons both give way, a text with its own line break can be a toast, and a word of a setting stays whole,
 * running under the flag as on the web.
 */
@PreviewTest @Preview(device = "spec:width=320dp,height=540dp,dpi=420") @Composable fun Wraps() = Sheet(dark = false, "Words that do not fit") {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Saqlaş va yopiş hamda davom etiş", {}, Modifier.width(150.dp))
        SecondaryButton("Saqlaş va yopiş", {}, Modifier.width(130.dp), icon = BitikIcons.Down)
    }
    DialogButtons("Bekor qiliş va orqaga qaytiş", {}, "Saqlaş va yopiş hamda davom", {}, Modifier.fillMaxWidth())
    DialogButtons("Yöq", {}, "Saqlaş va yopiş hamda davom", {}, Modifier.fillMaxWidth())
    // a name with a hyphen AND a line break of its own (a file from another app can have one): the toast asks such a text
    // how wide it would like to be, which once could not be answered and ended the app
    BitikToast("«hisobot-2026\nyakuniy.pdf» saqlandi")
    SettingsCard {
        SettingsRow(BitikIcons.SettingsLanguage, "Qosımsha tili", {}, value = "Qaraqalpaqsha", flag = BitikFlags.Kk)
        SettingsRow(BitikIcons.SettingsLanguage, "Qosımsha tili", {}, value = "Qaraqalpaqsha hám basqa tiller", flag = BitikFlags.Kk, divider = false)
    }
}
