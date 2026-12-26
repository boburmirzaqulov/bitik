package uz.bitik.home

import android.content.Context
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.*
import uz.bitik.design.icons.BitikIcons

/** PROBE, not to be merged: the bars of phase 3 as two views over the page, from the pieces that exist. */
class ProbeBars(private val context: Context, private val say: (String) -> Unit) {
    private var name by mutableStateOf("")
    private var meta by mutableStateOf("")
    private var no by mutableIntStateOf(0)
    private var all by mutableIntStateOf(0)
    private var menu by mutableStateOf(false)
    private var find by mutableStateOf(false)
    private val word = TextFieldState()
    val text: String get() = word.text.toString()

    fun facts(name: String, meta: String) { this.name = name; this.meta = meta }
    fun page(no: Int, all: Int) { this.no = no; this.all = all }
    fun find(on: Boolean) { find = on }
    fun menu() { menu = true }

    fun top(): View = ComposeView(context).apply {
        setContent {
            BitikTheme(isSystemInDarkTheme()) {
                Column(Modifier.onSizeChanged { say("top is ${it.height} px high") }) {
                    var drawn by remember { mutableStateOf(false) }
                    ViewerTopBar(
                        "PDF", BitikTheme.colors.accent, name, meta, "trial back", { say("back tapped") }, "trial more", { say("more tapped") },
                        Modifier.drawBehind { if (!drawn) { drawn = true; say("bar drawn") } }, insets = WindowInsets(0, 0, 0, 0),
                    )
                    if (find) {
                        val focus = remember { FocusRequester() }
                        NameField(word, "trial word", "trial clear", Modifier.focusRequester(focus).onFocusChanged { say("field has the focus: ${it.hasFocus}") }, caption = false)
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    }
                }
            }
        }
    }

    /** Much higher than the pill: what is empty in it is what the trial is about. */
    fun bottom(): View = ComposeView(context).apply {
        setContent {
            BitikTheme(isSystemInDarkTheme()) {
                Box(Modifier.fillMaxWidth().height(160.dp).padding(bottom = 20.dp), Alignment.BottomCenter) {
                    if (all > 0) PagePill("$no / $all", "trial pill", { say("pill tapped") })
                }
            }
        }
    }

    /** What the page's own bar would open, made when nobody waits. */
    fun parts(): View = ComposeView(context).apply {
        setContent {
            BitikTheme(isSystemInDarkTheme()) {
                val rows = listOf("Hujjatdan qidiriş", "Sahifaga ötiş", "Çapga buriş", "Tanlanganlarga qöşiş", "Ulaşiş", "Boşqa ilovada oçiş", "Fayl haqida")
                MenuSheet(menu, "Hujjat menyusi", rows.mapIndexed { i, r -> MenuItem("$i", if (i % 2 == 0) BitikIcons.StarFilled else BitikIcons.Back, r, if (i == 1) "1 / 3" else null) { } }, { menu = false })
            }
        }
    }
}
