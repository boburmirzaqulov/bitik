package uz.bitik.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import java.lang.reflect.Modifier as JavaModifier
import uz.bitik.design.BitikTheme

/** A phone 411 dp wide at 420 dpi: the density (2.625) at which the browser side is measured too. */
const val PHONE = "spec:width=411dp,height=891dp,dpi=420"

/** The tokens of a holder in the order they are declared, so that a sheet shows a new one without anybody adding it. */
inline fun <reified T> tokensOf(holder: Any): List<Pair<String, T>> = holder.javaClass.declaredFields
    .filter { it.type == (T::class.javaPrimitiveType ?: T::class.java) }
    .map { it.isAccessible = true; it.name to it.get(if (JavaModifier.isStatic(it.modifiers)) null else holder) as T }
    .also { check(it.isNotEmpty()) { "no tokens in ${holder.javaClass.simpleName}" } }

@Composable
fun Sheet(dark: Boolean, title: String, content: @Composable ColumnScope.() -> Unit) = BitikTheme(dark) {
    Column(
        Modifier.fillMaxWidth().background(BitikTheme.colors.desk).wholeSheet().padding(BitikTheme.dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(title, BitikTheme.type.dialogTitle)
        content()
    }
}

/** A column squeezes what does not fit into nothing, without a word: a sheet that outgrows its picture must fail instead. */
private fun Modifier.wholeSheet() = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    check(p.height <= constraints.maxHeight) { "the sheet needs heightDp = ${kotlin.math.ceil(p.height / density).toInt()}" }
    layout(p.width, constraints.maxHeight) { p.place(0, 0) }
}

@Composable
fun Label(text: String, style: androidx.compose.ui.text.TextStyle = BitikTheme.type.fine, muted: Boolean = false, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style.copy(color = if (muted) BitikTheme.colors.muted else BitikTheme.colors.ink))
