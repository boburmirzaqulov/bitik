package uz.bitik.gallery.behaviour

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.gallery.largetext.Unseen
import uz.bitik.home.language.LanguageEvent
import uz.bitik.home.language.LanguageScreen
import uz.bitik.home.language.LanguageState
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/** The first window: what is tapped, what a screen reader hears, and that the button is in reach on every screen. */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun LanguageBehaves() = Behaves("LanguageBehaves")
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8, fontScale = 2f) @Composable fun LanguageBehavesWithLargeText() = Behaves("LanguageBehavesWithLargeText")

@Composable
private fun Behaves(name: String) {
    val view = LocalView.current
    Unseen({
        val wrong = ArrayList<String>()
        fun expect(what: String, right: Any?, is_: Any?) { if (right != is_) wrong += "$what: $is_, not $right" }
        for ((wide, high) in listOf(360 to 740, 320 to 568, 640 to 320, 800 to 1280)) {
            var state by mutableStateOf(LanguageState(Lang.UZ, ready = false))
            val events = ArrayList<LanguageEvent>()
            val width = wide * 21 / 8; val height = high * 21 / 8
            Living(view, width, height) { BitikTheme(dark = false) { LanguageScreen(state, { events += it }, insets = WindowInsets(0)) } }.use {
                val at = "$wide × $high"
                expect("$at: before it is known", emptyList<String>(), texts())
                for (lang in Lang.entries) {
                    state = LanguageState(lang); run(48)
                    val title = Words.t("Ilova tili", lang); val button = Words.t("Davom etiş", lang)
                    expect("$at $lang: the words", listOf(title) + Lang.entries.map { it.label } + button, texts())
                    expect("$at $lang: the title is a heading", true, find(title).first().config.contains(SemanticsProperties.Heading))
                    for (l in Lang.entries) find(l.label).first().config.let { c ->
                        expect("$at $lang: ${l.label}", listOf(Role.RadioButton, l == lang, l.tag), listOf(c.getOrNull(SemanticsProperties.Role), c.getOrNull(SemanticsProperties.Selected), c.getOrNull(SemanticsProperties.Text)?.single()?.spanStyles?.firstOrNull()?.item?.localeList?.get(0)?.toLanguageTag()))
                    }
                    val where = place(button)!!
                    if (where.top < 0 || where.bottom > height || where.left < 0 || where.right > width) wrong += "$at $lang: the button is at $where"
                    if (find(Lang.UZ.label).first().boundsInRoot.isEmpty) wrong += "$at $lang: no name is in sight"
                    events.clear(); tap(where.center); run(32); expect("$at $lang: the button", listOf<LanguageEvent>(LanguageEvent.Continue), events)
                }
                events.clear(); tap(find(Lang.UZ.label).first().boundsInRoot.center); run(32); expect("$at: a name", listOf<LanguageEvent>(LanguageEvent.Picked(Lang.UZ)), events)
                fun inSight(l: Lang) = find(l.label).first().boundsInRoot.let { it.height > 0 && it.height >= place(l.label)!!.height - 1 }
                val middle = Offset(width / 2f, place(Words.t("Davom etiş", Lang.EN))!!.top / 2)
                repeat(12) { if (!inSight(Lang.EN)) drag(middle, middle - Offset(0f, middle.y * .8f)) }
                if (!inSight(Lang.EN)) wrong += "$at: no finger comes to the last name"
                else { events.clear(); tap(find(Lang.EN.label).first().boundsInRoot.center); run(32); expect("$at: the last name", listOf<LanguageEvent>(LanguageEvent.Picked(Lang.EN)), events) }
            }
            Living(view, width, height) { BitikTheme(dark = false) { LanguageScreen(LanguageState(Lang.EN), {}, insets = WindowInsets(0)) } }.use {
                run(1_600)
                if (find(Lang.EN.label).first().boundsInRoot.height < place(Lang.EN.label)!!.height - 1) wrong += "$wide × $high: the chosen one is not in sight: ${find(Lang.EN.label).first().boundsInRoot}"
            }
            Living(view, width, height) { BitikTheme(dark = false) { LanguageScreen(LanguageState(Lang.EN), {}, insets = WindowInsets(0)) } }.use {
                run(1_600); turn(height, width); run(1_600)
                if (find(Lang.EN.label).first().boundsInRoot.height < place(Lang.EN.label)!!.height - 1) wrong += "$wide × $high, turned: the chosen one is not in sight: ${find(Lang.EN.label).first().boundsInRoot}"
            }
        }
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("$name: $it") } }
    }) {}
}
