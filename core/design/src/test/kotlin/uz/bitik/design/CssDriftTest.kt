package uz.bitik.design

import java.io.File
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The guard between the web's CSS and the Kotlin tokens while both exist: a change on either side alone fails here.
 * What to do then is written in CssTokenMap.kt.
 */
class CssDriftTest {
    private val light = Tokens(false)
    private val dark = Tokens(true)
    private val kotlin = { name: String, isDark: Boolean -> (if (isDark) dark else light)[name] }

    @Test fun `Kotlin tokens equal the CSS`() {
        val drift = CssDrift(indexCss, menuCss, editorCss, kotlin)
        val problems = drift.problems()
        println("compared: ${drift.counts}; tokens in Kotlin: " + light.names.groupingBy { it.substringBefore('.') }.eachCount())
        assertTrue(problems.isEmpty(), "\n" + problems.joinToString("\n"))
    }

    // ---------- the guard itself: each of these changes must be noticed, and nothing else reported ----------
    // (nothing else than what differs already: a real drift fails the test above and not twenty of these;
    // a change of web/index.html alone also makes it differ from the editor's copy, and a rule counts once per theme)

    private val already by lazy { CssDrift(indexCss, menuCss, editorCss, kotlin).problems().toSet() }

    private fun change(from: String, to: String): String {
        assertEquals(2, indexCss.split(from).size, "`$from` must be in the CSS exactly once")
        return indexCss.replace(from, to)
    }
    private fun expect(vararg parts: String, problems: Int = 1, index: String = indexCss, menu: String = menuCss, editor: String = editorCss, tokens: (String, Boolean) -> Any? = kotlin) {
        val p = CssDrift(index, menu, editor, tokens).problems() - already
        assertEquals(problems, p.size, "other problems than expected:\n" + p.joinToString("\n"))
        for (x in parts) assertTrue(p.any { x in it }, "'$x' is not in:\n" + p.joinToString("\n"))
    }

    @Test fun `a new custom property`() = expect("--fake", "does not know", index = change("--paper:#FFFFFF;", "--paper:#FFFFFF; --fake:var(--L,#123456) var(--D,#654321);"))
    @Test fun `a new custom property outside root`() = expect("--fake", index = "$indexCss .x{--fake:3px}")
    @Test fun `a changed light side`() = expect("colors.desk (light)", "#FFE4E8E7", "--desk differs between the editor", problems = 2, index = change("--desk:var(--L,#E4E8E6)", "--desk:var(--L,#E4E8E7)"))
    @Test fun `a changed dark side`() = expect("colors.files.word.tile (dark)", index = change("var(--D,#22314A)", "var(--D,#22314B)"))
    @Test fun `a colour changed in Kotlin`() = expect("colors.accent (dark)", tokens = { n, d -> if (n == "colors.accent" && d) 0xFF52B5BF.toInt() else kotlin(n, d) })
    @Test fun `a new palette pair in a rule`() = expect(".x", "does not know", index = "$indexCss .x{border-color:var(--L,var(--ink)) var(--D,var(--line))}")
    @Test fun `a new colour in a rule`() = expect(".x", "does not know", index = "$indexCss .x{color:#ABCDEF}")
    @Test fun `a changed transparency`() = expect("colors.menuScrim", "#80000000", problems = 2, index = change("rgba(0,0,0,.45)", "rgba(0,0,0,.5)"))
    @Test fun `a colour by its name`() = expect(".x", "does not know", index = "$indexCss .x{border:1px solid red}")
    @Test fun `a changed mix`() = expect("colors.toggleOff", problems = 2, index = change("var(--muted) 70%", "var(--muted) 60%"))
    @Test fun `a removed rule`() = expect("dimens.Settings.versionPadding", "any more", index = change(".s-ver{margin:0;padding:16px 16px 0;", ".s-ver{margin:0;"))
    @Test fun `a new text size`() = expect(".x", "sets type", index = "$indexCss .x{font-size:21px}")
    @Test fun `a changed text size`() = expect("type.settingsTitle", "size is 23", index = change("font-size:22px;font-weight:700}", "font-size:23px;font-weight:700}"))
    @Test fun `a new radius`() = expect(".x", "border-radius", index = "$indexCss .x{border-radius:5px}")
    @Test fun `a changed shadow`() = expect("shadows.dialog", index = change("0 16px 40px rgba(0,0,0,.3)", "0 16px 41px rgba(0,0,0,.3)"))
    @Test fun `a changed curve`() = expect("motion.sheetEasing", index = change("cubic-bezier(.2,0,0,1)", "cubic-bezier(.3,0,0,1)"))
    @Test fun `a changed duration`() = expect("motion.sheetMs", index = change("transform .22s", "transform .25s"))
    @Test fun `a changed size`() = expect("dimens.Home.fileTile", index = change("width:36px;height:36px", "width:38px;height:36px"))
    @Test fun `a new gap`() = expect("gaps of the CSS", index = "$indexCss .x{gap:7px}")
    @Test fun `a change in the language menu`() = expect("shadows.languageMenu", menu = menuCss.replace("36px", "30px"))
    @Test fun `the editor's palette goes its own way`() = expect("--ink differs", editor = editorCss.replace("--ink:var(--L,#1A2422)", "--ink:var(--L,#1A2423)"))

    /** A transition of a rule that native code does not know, and a new breakpoint. */
    @Test fun `a new transition or breakpoint`() {
        expect(".x", "transition", index = "$indexCss .x{transition:opacity .4s ease}")
        expect("width queries", index = "$indexCss @media (min-width:900px){.x{margin:0}}")
    }

    companion object {
        /** The test runs in the module's directory; the CSS is the repository's. */
        private val repository = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        private fun style(file: String): String =
            Regex("""<style>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL).findAll(File(repository, file).readText()).map { it.groupValues[1] }.toList()
                .also { check(it.isNotEmpty()) { "no <style> in $file" } }.joinToString("\n")

        val indexCss = style("web/index.html")
        val editorCss = style("editor-src.html").also { check("--paper-shadow" in it) }
        /** web/i18n-core.js adds the language menu's CSS to the page. */
        val menuCss = Regex("""css\.textContent = `([^`]*)`""").find(File(repository, "web/i18n-core.js").readText())!!.groupValues[1].also { check(".bk-langmenu" in it) }
    }
}
