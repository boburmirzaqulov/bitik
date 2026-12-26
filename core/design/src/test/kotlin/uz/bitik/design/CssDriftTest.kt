package uz.bitik.design

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

/**
 * The guard between the web's CSS and the Kotlin tokens while both exist: a change on either side alone fails here.
 * What to do then is written in CssTokenMap.kt; what the guard cannot see, in CssDrift.kt.
 */
class CssDriftTest {
    private val light = Tokens(false)
    private val dark = Tokens(true)
    private val kotlin = { name: String, isDark: Boolean -> (if (isDark) dark else light)[name] }

    @Test fun `Kotlin tokens equal the CSS`() {
        val drift = CssDrift(web, kotlin)
        val problems = drift.problems()
        println("compared: ${drift.counts}; tokens in Kotlin: " + light.names.groupingBy { it.substringBefore('.') }.eachCount())
        assertTrue(problems.isEmpty(), "\n" + problems.joinToString("\n"))
    }

    // ---------- the guard itself: each of these changes must be noticed ----------
    // Only what a change adds is looked at (a real drift fails the test above and not all of these). A change of
    // web/index.html alone also makes it differ from the editor's copy, and a colour counts once per theme.

    private val already by lazy { CssDrift(web, kotlin).problems().toSet() }

    private fun changed(from: String, to: String): WebSources {
        assertEquals(2, web.index.split(from).size, "`$from` must be in web/index.html exactly once")
        return web.copy(index = web.index.replace(from, to))
    }
    /** One more rule at the end of the page's style sheet. */
    private fun rule(css: String) = web.copy(index = web.index.replaceFirst("</style>", "$css\n</style>"))

    private fun expect(vararg parts: String, problems: Int = 1, of: WebSources = web, tokens: (String, Boolean) -> Any? = kotlin) {
        val p = CssDrift(of, tokens).problems() - already
        assertEquals(problems, p.size, "other problems than expected:\n" + p.joinToString("\n"))
        for (x in parts) assertTrue(p.any { x in it }, "'$x' is not in:\n" + p.joinToString("\n"))
    }

    // custom properties
    @Test fun `a new custom property`() = expect("--fake", "does not know", of = changed("--paper:#FFFFFF;", "--paper:#FFFFFF; --fake:var(--L,#123456) var(--D,#654321);"))
    @Test fun `a changed light side`() = expect("colors.desk (light)", "#FFE4E8E7", "--desk differs between the editor", problems = 2, of = changed("--desk:var(--L,#E4E8E6)", "--desk:var(--L,#E4E8E7)"))
    @Test fun `a changed dark side`() = expect("colors.files.word.tile (dark)", of = changed("var(--D,#22314A)", "var(--D,#22314B)"))
    @Test fun `a colour changed in Kotlin`() = expect("colors.muted (dark)", tokens = { n, d -> if (n == "colors.muted" && d) 0xFF93A19E.toInt() else kotlin(n, d) })
    @Test fun `an override for the dark theme`() = expect("declares --accent", "declares --chrome", problems = 2,
        of = changed(":root[data-theme=\"dark\"]{--L: ; --D:initial; color-scheme:dark}", ":root[data-theme=\"dark\"]{--L: ; --D:initial; color-scheme:dark; --accent:#FF0000; --chrome:#000000}"))
    @Test fun `an override for the phone's dark mode`() = expect("declares --ink", of = rule("@media (prefers-color-scheme: dark){:root{--ink:#FFFFFF}}"))
    @Test fun `an override in any rule`() = expect("declares --ink", of = rule(".x{--ink:var(--muted)}"))
    @Test fun `an override with another selector of the root`() = expect("declares --ink", of = rule("html{--ink:#000}"))
    @Test fun `a second plain root`() = expect(":root declares --desk 2 times", problems = 4, of = rule(":root{--desk:#000000}"))          // both themes, and the editor's copy
    @Test fun `a broken theme switch`() = expect("is not the theme switch", of = changed(":root[data-theme=\"dark\"]{--L: ;", ":root[data-theme=\"dark\"]{--L:initial;"))
    @Test fun `the editor's palette goes its own way`() = expect("--ink differs", of = web.copy(editor = web.editor.replace("--ink:var(--L,#1A2422)", "--ink:var(--L,#1A2423)")))
    @Test fun `an override in the editor`() = expect("web/editor-src.html", "declares --accent", of = web.copy(editor = web.editor.replaceFirst("</style>", ".x{--accent:#FF0000}</style>")))

    // colours in rules
    @Test fun `a new palette pair in a rule`() = expect(".x", "does not know", of = rule(".x{border-color:var(--L,var(--ink)) var(--D,var(--line))}"))
    @Test fun `a new colour in a rule`() = expect(".x", "does not know", of = rule(".x{color:#ABCDEF}"))
    @Test fun `a colour by its name`() {
        for (name in listOf("red", "darkred", "rebeccapurple", "white")) expect(".x", name, of = rule(".x{background:$name}"))
    }
    @Test fun `a changed transparency`() = expect("colors.menuScrim", "#80000000", problems = 2, of = changed("rgba(0,0,0,.45)", "rgba(0,0,0,.5)"))
    @Test fun `a changed mix`() = expect("colors.toggleOff", problems = 2, of = changed("var(--muted) 70%", "var(--muted) 60%"))
    @Test fun `the second colour of a gradient`() = expect("colors.coverHeading", "Kotlin has linear-gradient(#8E9A96,#8E9A96)", problems = 3, of = changed("linear-gradient(#8E9A96,#8E9A96)", "linear-gradient(#8E9A96,#FF0000)"))
    @Test fun `a caret or a selection of its own`() {
        expect("BitikColors.caret", of = rule(".x{caret-color:var(--accent)}"))
        expect("BitikColors.caret", of = rule("::selection{background:var(--accent-soft)}"))
    }

    // type
    @Test fun `a new text size`() = expect(".x", "sets type", of = rule(".x{font-size:21px}"))
    @Test fun `a changed text size`() = expect("type.settingsTitle", "size is 23", of = changed(SETTINGS_TITLE, "font-size:var(--sp23,23px);font-weight:700}"))
    @Test fun `a line height where there was none`() = expect("type.settingsTitle", "line height is 1.2", of = changed(SETTINGS_TITLE, "font-size:var(--sp22,22px);font-weight:700;line-height:1.2}"))
    @Test fun `a text size whose name is not its px`() {
        expect("var(--sp22,23px)", "size is 23", problems = 2, of = changed(SETTINGS_TITLE, "font-size:var(--sp22,23px);font-weight:700}"))
        for (v in listOf("var(--sp22)", "var(--sp15.5,15.5px)", "var(--sp15-3,15.3px)", "var(--sp,15px)", "var(--sp15,15)"))
            assertTrue(CssDrift(rule(".paper{font-size:$v}"), kotlin).problems().any { "must be the same number" in it }, v)
    }
    @Test fun `a length that follows a text size is compared as it is at 100 %`() {
        fun at100(css: String) = CssSp.at100(css) { error(it) }
        assertEquals("width:36px;height:84px", at100("width:calc(var(--sp10,10px) * 3.6);height:calc(42px + var(--sp12,12px)*3.5)"))
        assertEquals("a:calc(100% - 15px);b:calc(24px + env(x,0px));c:max(44px, 15px)", at100("a:calc(100% - var(--sp15,15px));b:calc(24px + env(x,0px));c:max(44px, var(--sp15,15px))"))
        assertEquals("width:36px;margin:max(44px, 20px)", at100("width:calc(36px * var(--x10,1));margin:max(44px, calc(20px * (1 + (var(--x12-5,1) - 1) / 2)))"))
        // at 100 % a tile of plain 36px is the token's size; that it no longer follows its letters is another finding (below)
        val tile = changed(TILE, "width:36px;height:36px")
        assertEquals(emptyList(), (CssDrift(tile, kotlin).problems() - already).filterNot { "follows the text" in it })
        expect("dimens.Home.fileTile", "follows the text", problems = 3, of = changed(TILE, "width:calc(37px * var(--x10,1));height:36px"))
        for (v in listOf("var(--x10,2)", "var(--x10)", "var(--x10.5,1)"))
            assertTrue(CssDrift(rule(".paper{width:calc(36px * $v)}"), kotlin).problems().any { "must be written like" in it }, v)
    }
    @Test fun `a length that follows a text size is compared as it is written too`() {
        // all of these are what they were at 100 %
        expect(".ft { width: 36px }", "follows the text", problems = 2, of = changed(TILE, "width:36px;height:36px"))
        expect("--cw", "follows the text", of = changed("100px) * (.5 + var(--x12,1) / 2))", "100px) * (.5 + var(--x10,1) / 2))"))                       // another size
        expect("padding-left", "follows the text", of = changed("padding-left:calc(12px + 36px * var(--x10,1) + 12px)", "padding-left:calc(8px + 40px * var(--x10,1) + 12px)"))          // more of it
        expect(".rr", "follows the text", problems = 2, of = changed("+ 6px + 3em)", "+ 6px + 2.9em)"))          // the width every recent row is counted with (and what it comes to at 100 %)
        expect(".findbar .cnt", "GROWS_ELSEWHERE has [--x13]", of = changed("min-width:calc(58px * var(--x13,1))", "min-width:calc(58px * var(--x12,1))"))          // a rule of another screen: which size
        expect(".zz", "add it to GROWING", problems = 2, of = rule(".zz{width:calc(10px * var(--x10,1))}"))                                                  // and a size that Kotlin does not know
        expect(".zz", "add it to GROWING", problems = 2, of = rule(".zz{margin-top:calc(44px - var(--sp15,15px))}"))                                      // also with a text size itself in a sum
    }
    @Test fun `an underline`() = expect("type.toastAction", "underline", of = changed("padding:4px 2px;text-decoration:underline", "padding:4px 2px"))

    // shapes, shadows, motion
    @Test fun `a new radius`() = expect(".x", "border-radius", of = rule(".x{border-radius:5px}"))
    @Test fun `a changed shadow`() = expect("shadows.dialog", of = changed("0 16px 40px rgba(0,0,0,.3)", "0 16px 41px rgba(0,0,0,.3)"))
    @Test fun `a changed curve`() = expect("motion.sheetEasing", of = changed("cubic-bezier(.2,0,0,1)", "cubic-bezier(.3,0,0,1)"))
    @Test fun `a changed duration`() = expect("motion.sheetMs", of = changed("transform .22s", "transform .25s"))
    @Test fun `a new transition`() = expect(".x", "transition", of = rule(".x{transition:opacity .4s ease}"))
    @Test fun `a new effect when pressed`() = expect("PRESSED does not know", of = rule(".pill:active{background:var(--chrome-2)}"))
    @Test fun `another effect when pressed`() = expect("BitikPress.fill", of = changed(".rmain:active{background:var(--chrome-2)}", ".rmain:active{background:var(--accent-soft)}"))
    @Test fun `what reduced motion does`() = expect("reducedFadeMs", of = changed("transition:opacity .01s", "transition:opacity .02s"))

    // lengths
    @Test fun `a new size`() = expect(".zz", "77px", of = rule(".zz{width:77px}"))
    @Test fun `a new size in another unit`() {
        for (v in listOf("5em", "10vw", "33%", "1rem", "calc(100% - 3px)")) expect(".zz", v, of = rule(".zz{width:$v}"))
    }
    @Test fun `an override of a mapped size`() = expect("#home .btn", of = rule("#home .btn{padding:20px 30px}"))
    @Test fun `an override in a media query`() = expect(".btn", "20px", of = rule("@media (min-width:700px){.btn{padding:20px}}"))
    @Test fun `the same rule twice`() = expect(".btn { padding: 12px 16px / 20px }", of = rule(".btn{padding:20px}"))
    @Test fun `a changed size`() = expect("dimens.Home.fileTile", problems = 3, of = changed(TILE, "width:38px;height:36px"))          // and neither side follows its letters any more
    @Test fun `the height of a square`() = expect("dimens.iconButton", of = changed(".icon-btn{width:42px;height:42px", ".icon-btn{width:42px;height:48px"))
    @Test fun `a touch target`() = expect("dimens.Settings.segmentMinHeight", of = changed(".s-seg button{min-width:0;min-height:44px", ".s-seg button{min-width:0;min-height:50px"))
    @Test fun `one number of several`() = expect("dimens.Viewer.infoCardPaddingV", of = changed("padding:24px 20px;background", "padding:26px 20px;background"))
    @Test fun `another unit inside a mapped value`() = expect("dimens.Home.coverMinWidth", of = changed(".shelf{--cw:clamp(84px,calc((100vw - 58px)", ".shelf{--cw:clamp(84px,calc((90vw - 58px)"))
    @Test fun `a px that became an em`() = expect("dimens.Home.rowMinHeight", of = changed("min-height:56px", "min-height:56em"))
    @Test fun `a length that is not a token`() = expect("two lines of type.coverName", of = changed("height:2.5em", "height:3.75em"))
    @Test fun `a removed size`() = expect("dimens.Settings.versionPadding", "any more", of = changed(".s-ver{margin:0;padding:16px 16px 0;", ".s-ver{margin:0;"))
    @Test fun `a gap`() = expect("space.gap10", of = changed("justify-content:center;gap:10px;border", "justify-content:center;gap:12px;border"))
    @Test fun `a new effect`() = expect(".x", "scale(.5)", of = rule(".x{transform:scale(.5)}"))
    @Test fun `a changed opacity`() = expect("opacity.pageCounter", of = changed("opacity:.94", "opacity:.9"))
    @Test fun `a change in the language menu`() = expect("shadows.languageMenu", of = web.copy(scripts = web.scripts.mapValues { it.value.replace("0 12px 36px", "0 12px 30px") }))

    // where CSS can hide
    @Test fun `a second style block`() = expect("#extra-rule", of = web.copy(index = web.index.replaceFirst("</head>", "<style id=\"extra\">#extra-rule{width:99px}</style></head>")))
    @Test fun `a style sheet from a file`() = expect("extra.css", of = web.copy(index = web.index.replaceFirst("</head>", "<link rel=\"stylesheet\" href=\"extra.css\"></head>")))
    @Test fun `a style sheet from a script`() = expect("safe.js", of = web.copy(scripts = web.scripts + ("safe.js" to "document.createElement('style')")))
    @Test fun `an inline style`() {
        expect("padding:7px", of = web.copy(index = web.index.replaceFirst("<div id=\"home\"", "<div style=\"padding:7px\" id=\"home\"")))
        val inline = "style=\"color:var(--danger);font-size:var(--sp13-5,13.5px)\""
        assertTrue(inline in web.index)
        expect("font-size:14px", "nowhere in the pages", problems = 2, of = web.copy(index = web.index.replace(inline, inline.replace("13-5,13.5", "14,14"))))
    }
    @Test fun `a new media query`() {
        expect("(min-width:900px)", of = rule("@media (min-width:900px){.x{margin:0}}"))
        expect("@container (max-width:30em)", of = rule("@container (max-width:30em){.x{margin:0}}"))
        expect("(max-height:300px)", of = rule("@media (max-height:300px){.x{margin:0}}"))
    }
    @Test fun `a changed breakpoint`() {
        // the dialog's of the two blocks for a low window (the other is the viewer's, for the bar over a table at larger text)
        val p = CssDrift(changed("@media (max-height:430px){.dlg-back", "@media (max-height:440px){.dlg-back"), kotlin).problems()
        assertTrue(p.any { "(max-height:440px)" in it && "does not know" in it }, p.joinToString("\n"))
    }
    @Test fun `CSS that the parser does not understand`() {
        for (css in listOf("@supports (gap:1px){.x{color:red}}", "@layer a{.x{color:red}}", ".x{color:var(--ink);.y{color:red}}"))
            assertFailsWith<IllegalArgumentException> { CssDrift(rule(css), kotlin).problems() }
    }
    @Test fun `a list with a rule of the web engine in it`() = expect(".paper,.btn", of = rule(".paper,.btn{margin:9px}"))

    /**
     * The whole of it at once: every number, colour and duration in every rule that native screens draw is changed, one at
     * a time, and each change must be noticed. What may change freely is listed here with the reason.
     */
    @Test fun `no number of the native CSS can change unnoticed`() {
        val layout = setOf("flex", "z-index", "-webkit-line-clamp", "tab-size", "order")      // counts and proportions of the layout, not design values
        val start = web.index.indexOf("<style>") + "<style>".length
        val end = web.index.indexOf("</style>")
        val rules = Css.parse(web.index.substring(start, end))
        val head = web.index.substring(0, start)
        // without the page's scripts, which take most of the time; what is missing for that reason is the same every time
        val small = web.copy(scripts = web.scripts.filterKeys { it == "i18n-core.js" })
        fun page(changedRule: Int, changedDeclaration: Int, value: String) = small.copy(index = head + rules.withIndex().joinToString("\n") { (i, r) ->
            val body = if (r.selector.startsWith("@")) r.declarations.single().second else
                r.declarations.withIndex().joinToString(";") { (j, d) -> d.first + ":" + if (i == changedRule && j == changedDeclaration) value else d.second }
            if (r.media.isEmpty()) "${r.selector}{$body}" else "${r.media}{${r.selector}{$body}}"
        } + "</style>")
        val before = CssDrift(page(-1, -1, ""), kotlin).problems().toSet()
        val unexpected = (before - already).filterNot { "INLINE_STYLES" in it || "inline styles" in it || "scripts that make" in it || "dimens.Viewer.noteMarginH" in it }
        assertTrue(unexpected.isEmpty(), "writing the parsed CSS out again must change nothing:\n" + unexpected.joinToString("\n"))

        val number = Regex("""#[0-9A-Fa-f]{6}\b|#[0-9A-Fa-f]{3}\b|(?<![\w#.-])-?(?:\d+\.?\d*|\.\d+)""")
        val missed = mutableListOf<String>()
        var tried = 0
        rules.forEachIndexed { i, r ->
            val native = !Css.splitTop(r.key, ',').all { one -> NOT_NATIVE.keys.any { if (it.endsWith("*")) one.trim().startsWith(it.dropLast(1)) else one.trim() == it } }
            if (native && !r.selector.startsWith("@")) r.declarations.forEachIndexed { j, (property, value) ->
                if (property !in layout) for (m in number.findAll(value)) {
                    val other = when {
                        m.value.startsWith("#") -> if (m.value.length == 4) "#123" else "#123456"
                        m.value == "0" -> "3px"
                        else -> (m.value.toBigDecimal() + java.math.BigDecimal.ONE).toPlainString()
                    }
                    tried++
                    // a value that the parser refuses is noticed too
                    val seen = runCatching { (CssDrift(page(i, j, value.replaceRange(m.range, other)), kotlin).problems() - before).isNotEmpty() }.getOrDefault(true)
                    if (!seen) missed += "`$r { $property: $value }`: ${m.value} -> $other"
                }
            }
        }
        println("changed $tried numbers and colours, one at a time")
        assertTrue(tried > 700, "only $tried were found")
        assertTrue(missed.isEmpty(), "${missed.size} not noticed:\n" + missed.joinToString("\n"))
    }

    companion object {
        /** The size of `.ft`, as it is written: it follows its letters. */
        private const val TILE = "width:calc(36px * var(--x10,1));height:calc(36px * var(--x10,1))"

        /** The end of `.s-top h1`, the only rule with this size. */
        private const val SETTINGS_TITLE = "font-size:var(--sp22,22px);font-weight:700}"

        /** The test runs in the module's directory; the CSS is the repository's. */
        private val repository = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val web = WebSources(
            index = File(repository, "web/index.html").readText(),
            scripts = File(repository, "web").listFiles { f -> f.name.endsWith(".js") }!!.associate { it.name to it.readText() },
            editor = File(repository, "web/editor-src.html").readText(),
        )
    }
}
