package uz.bitik.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import kotlin.math.abs

/** What the test reads from the repository; a test of the guard itself passes a changed copy. */
data class WebSources(
    /** The text of the page: [WebPage.index]. */
    val index: String,
    /** The scripts web/\*.js by name: they hold the language menu's CSS and templates of HTML. */
    val scripts: Map<String, String>,
    /** The text of web/editor-src.html. */
    val editor: String,
)

/**
 * Compares the Kotlin tokens with the CSS, both ways: every token with the rule it comes from, and every design value in
 * the CSS (colours, type, lengths, radii, shadows, motion, opacity, filters) with the tokens. [kotlin] gives a token's
 * value ([Tokens]).
 *
 * What it does not see: WHICH token a rule uses where the value is a reference (`background:var(--chrome)`), keywords and
 * counts of the layout (`display`, `-webkit-line-clamp`), what a more specific rule overrides with a known value, and the
 * styles that scripts set while the app runs (see INLINE_STYLES). Pictures of whole screens are for those.
 */
class CssDrift(private val written: WebSources, private val kotlin: (name: String, dark: Boolean) -> Any?) {
    private val problems = mutableListOf<String>()
    /** The sources with every text size as it is at 100 % (see [CssSp]): that is what the tokens hold. */
    private lateinit var web: WebSources
    private val usedTokens = mutableSetOf<String>()
    private lateinit var rules: List<CssRule>
    private lateinit var root: Map<String, String>
    private lateinit var scopes: List<Pair<Boolean, CssScope>>
    /** (rule key, property) to the values it is declared with, all of them. */
    private lateinit var declared: Map<Pair<String, String>, List<String>>
    /** The rules as they are WRITTEN, with `var(--sp15,15px)` and `var(--x10,1)` in them: for [GROWING]. */
    private lateinit var writtenRules: List<CssRule>
    private lateinit var writtenDeclared: Map<Pair<String, String>, List<String>>

    /** How much was compared, to show that nothing was skipped. */
    val counts = linkedMapOf<String, Int>()

    fun problems(): List<String> {
        problems.clear(); usedTokens.clear(); counts.clear()
        fun at100(file: String, text: String) = CssSp.at100(text) { problems += "$file: $it" }
        web = WebSources(at100("web/index.html", written.index), written.scripts.mapValues { (f, s) -> at100("web/$f", s) }, at100("web/editor-src.html", written.editor))
        val menu = MENU.find(web.scripts.getValue("i18n-core.js"))?.groupValues?.get(1) ?: error("the language menu's CSS was not found")
        val css = styleSheets("web/index.html", web.index)
        rules = Css.parse(css) + Css.parse(menu)
        root = rootProperties(rules)
        scopes = listOf(false to CssScope(root, false), true to CssScope(root, true))
        declared = rules.flatMap { r -> r.declarations.map { (p, v) -> (r.key to p) to v } }.groupBy({ it.first }, { it.second })
        writtenRules = Css.parse(STYLE.findAll(written.index).joinToString("\n") { it.groupValues[2] }) +
            Css.parse(MENU.find(written.scripts.getValue("i18n-core.js"))?.groupValues?.get(1).orEmpty())
        writtenDeclared = writtenRules.flatMap { r -> r.declarations.map { (p, v) -> (r.key to p) to v } }.groupBy({ it.first }, { it.second })
        section("custom properties", ::customProperties)
        section("colours in rules", ::ruleColors)
        section("text styles", ::text)
        section("radii", ::radii)
        section("shadows", ::shadows)
        section("transitions", ::transitions)
        section("lengths", ::sizes)
        section("lengths that follow the text", ::growing)
        section("gap steps", ::gapSteps)
        section("pressed", ::pressed)
        section("media queries", ::mediaQueries)
        section("inline styles", ::inlineStyles)
        section("editor", ::editor)
        otherStyleSheets()
        staleExclusions()
        (TOKEN_NAMES - usedTokens).forEach { problems += "$it: a Kotlin token that no line of the maps compares with the CSS" }
        return problems.toList()
    }

    private fun section(name: String, check: () -> Int) {
        val n = check()
        counts[name] = n
        if (n == 0) problems += "$name: nothing was compared"
    }

    // ---------- helpers ----------

    /** All `<style>` blocks of a page. A `media` attribute would change what a block means, so it is not accepted. */
    private fun styleSheets(file: String, html: String): String {
        val blocks = STYLE.findAll(html).toList()
        check(blocks.isNotEmpty()) { "no <style> in $file" }
        blocks.filter { "media" in it.groupValues[1] }.forEach { problems += "$file: <style${it.groupValues[1]}>: the test does not understand its media" }
        return blocks.joinToString("\n") { it.groupValues[2] }
    }

    private fun rootProperties(rules: List<CssRule>) =
        rules.filter { it.key == ":root" }.flatMap { it.declarations }.filter { it.first.startsWith("--") }.toMap()

    private fun notNative(rule: CssRule) = Css.splitTop(rule.key, ',').all { one -> NOT_NATIVE.keys.any { matches(it, one.trim()) } }
    private fun matches(pattern: String, selector: String) =
        if (pattern.endsWith("*")) selector.startsWith(pattern.dropLast(1)) else selector == pattern

    private inline fun compare(token: String, selector: String, property: String, body: (value: String) -> Pair<Any?, Any?>?) {
        usedTokens += token
        val values = declared[selector to property] ?: run { problems += "$token: the CSS has no `$property` in `$selector` any more"; return }
        if (kotlin(token, false) == null) { problems += "$token: no such token in Kotlin (mapped to `$selector`)"; return }
        if (values.size > 1) problems += "$token: `$selector` declares `$property` ${values.size} times: $values"
        val v = values.last()
        val (want, have) = body(v) ?: return
        if (want != have) problems += "$token is ${show(have)} in Kotlin, `$selector { $property: $v }` is ${show(want)}"
    }

    private fun show(v: Any?): String = when (v) { is Int -> "#%08X".format(v); is List<*> -> v.map(::show).toString(); else -> v.toString() }
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-4

    // ---------- colours ----------

    /** Custom properties outside the plain `:root` would change a colour behind this test's back. */
    private fun declaredElsewhere(where: String, rules: List<CssRule>) {
        for (r in rules) for ((p, v) in r.declarations) {
            if (!p.startsWith("--") || r.key == ":root") continue
            val allowed = DECLARED_ELSEWHERE[r.key]?.get(p)
            if (allowed == null) problems += "$where: `$r` declares $p: only the plain :root is compared with Kotlin"
            else if (allowed != "SIZES" && allowed != v) problems += "$where: `$r { $p: $v }` is not the theme switch any more"
        }
        for ((name, n) in rules.filter { it.key == ":root" }.flatMap { it.declarations }.map { it.first }.filter { it.startsWith("--") }.groupingBy { it }.eachCount())
            if (n > 1) problems += "$where: :root declares $name $n times"
    }

    private fun customProperties(): Int {
        declaredElsewhere("web/index.html", rules)
        for (name in root.keys) if (name !in CUSTOM_PROPERTY_COLORS && name !in OTHER_CUSTOM_PROPERTIES)
            problems += "$name: a custom property in the CSS that Kotlin does not know"
        for (name in OTHER_CUSTOM_PROPERTIES.keys) if (name !in root) problems += "$name: not in the CSS any more"
        var n = 0
        for ((name, token) in CUSTOM_PROPERTY_COLORS) {
            usedTokens += token
            val value = root[name] ?: run { problems += "$token: the CSS has no $name any more"; null } ?: continue
            for ((dark, scope) in scopes) {
                n++
                val want = scope.color(value)
                val have = kotlin(token, dark)
                if (!Regex("""${CssScope.COLOR.pattern}""").matches(scope.resolve(value))) problems += "$name: `${scope.resolve(value)}` is not one colour"
                if (want != have) problems += "$token (${if (dark) "dark" else "light"}) is ${show(have)} in Kotlin, $name is ${show(want)}"
            }
        }
        // the stacks that BitikFonts stands for
        if (root["--ui"]?.startsWith("\"Golos Text\"") != true) problems += "--ui does not start with Golos Text: BitikFonts.ui"
        if (root["--mono"]?.endsWith("monospace") != true) problems += "--mono does not end with monospace: BitikFonts.mono"
        return n
    }

    private fun ruleColors(): Int {
        var n = 0
        for (c in RULE_COLORS) for ((dark, scope) in scopes)
            compare(c.token, c.selector, c.property) { v -> n++; scope.literalColors(v) to List(c.count) { kotlin(c.token, dark) } }
        for ((dark, scope) in scopes) compare("colors.coverBrightness", ".cov-pg img", "filter") { v ->
            val f = scope.resolve(v)
            (Regex("""^brightness\(([\d.]+)\)$""").find(f)?.groupValues?.get(1)?.toFloat() ?: if (f == "none") 1f else Float.NaN) to kotlin("colors.coverBrightness", dark)
        }
        // the caret and the selection have no rule: BitikColors.caret and selection say what the browser does then
        for (r in rules) {
            if (notNative(r)) continue
            if ("::selection" in r.selector || r["caret-color"] != null || r["accent-color"] != null) problems += "`$r`: BitikColors.caret and selection describe the browser's defaults"
        }
        if (declared["body" to "-webkit-tap-highlight-color"] != listOf("transparent")) problems += "body: the tap highlight is not transparent any more: BitikPress"
        val known = RULE_COLORS.map { it.selector to it.property }.toSet() + (".cov-pg img" to "filter")
        for (r in rules) {
            if (r.key == ":root" || r.selector.startsWith("@") || notNative(r)) continue
            for ((p, v) in r.declarations) {
                val strange = strangeWords(p, v)
                if (strange.isNotEmpty()) problems += "`$r { $p: $v }`: ${strange.joinToString()}: a colour, or a word that COLOR_WORDS does not know"
                if (p.startsWith("--") || p == "box-shadow" || r.key to p in known) continue      // shadows have their own check
                val visible = scopes.any { (_, scope) -> scope.literalColors(v).any { it ushr 24 != 0 } }
                if (visible || Regex("""var\(--[LD],""").containsMatchIn(v)) problems += "`$r { $p: $v }`: a colour in the CSS that Kotlin does not know"
            }
        }
        return n
    }

    /** In a property that takes a colour, every word that is not known not to be one: there are 148 named colours. */
    private fun strangeWords(property: String, value: String): List<String> {
        if (!COLOR_PROPERTY.containsMatchIn(property) || property in setOf("border-radius", "color-scheme")) return emptyList()
        val rest = value.replace(Regex("""--[\w-]+"""), " ").replace(Regex("""#\w+"""), " ").replace(Regex("""[\d.]+[a-z%]*"""), " ")
        return Regex("""[A-Za-z][\w-]*""").findAll(rest).map { it.value }.filter { it !in COLOR_WORDS }.toList()
    }

    // ---------- type ----------

    private data class Text(var family: String = "", var size: Double = 0.0, var weight: Int = 400, var line: String = "normal", var spacing: String = "0", var tabular: Boolean = false, var underline: Boolean = false) {
        fun apply(r: CssRule) {
            for ((p, v) in r.declarations) when (p) {
                "font" -> if (v != "inherit") {
                    val m = requireNotNull(Regex("""^(?:(\d{3}) )?([\d.]+)px(?:/([\d.]+))? (.+)$""").find(v)) { "font shorthand not understood: $r { $v }" }
                    weight = m.groupValues[1].ifEmpty { "400" }.toInt()
                    size = m.groupValues[2].toDouble(); line = m.groupValues[3].ifEmpty { "normal" }; family = m.groupValues[4]; tabular = false
                }
                "font-size" -> size = px(v)
                "font-weight" -> weight = v.toInt()
                "font-family" -> family = v
                "line-height" -> line = v
                "letter-spacing" -> spacing = v
                "font-variant-numeric" -> tabular = when (v) { "tabular-nums" -> true; "normal" -> false; else -> error("font-variant-numeric: $v") }
                "text-decoration" -> underline = when (v) { "underline" -> true; "none" -> false; else -> error("text-decoration: $v") }
                "font-style" -> require(v == "normal") { "$r: font-style $v" }
                "text-transform" -> error("$r: text-transform is not supported")
            }
        }
        private fun px(v: String) = Css.numbers(v, "px").singleOrNull() ?: error("font-size: $v is not in px")
        private val CALC_EM = Regex("""calc\((-?[\d.]+)em / ([\d.]+)\)""")
        fun letterSpacingEm() = when {                                                      // in em, whatever the CSS unit
            spacing == "0" || spacing == "normal" -> 0.0
            spacing.endsWith("em") -> spacing.removeSuffix("em").toDouble()
            // calc(-1em / 60): a sixtieth of the letters' size, exactly (-0.5 px at 30 px; "-.0166667em" came to -0.500001 px)
            CALC_EM.matches(spacing) -> CALC_EM.find(spacing)!!.let { it.groupValues[1].toDouble() / it.groupValues[2].toDouble() }
            spacing.endsWith("px") -> spacing.removeSuffix("px").toDouble() / size
            else -> error("letter-spacing: $spacing")
        }
    }

    private fun em(v: TextUnit, size: Double) = when (v.type) {
        TextUnitType.Em -> v.value.toDouble()
        TextUnitType.Sp -> v.value / size
        else -> Double.NaN
    }

    private fun text(): Int {
        val bold = CssRule("", "<b>", listOf("font-weight" to "700"))
        val claimed = mutableSetOf<String>()
        for (u in TEXT) {
            usedTokens += u.token
            val t = Text()
            for (sel in u.rules) {
                claimed += sel
                val rs = if (sel == "<b>") listOf(bold) else rules.filter { it.key == sel }
                if (rs.isEmpty()) problems += "${u.token}: the CSS has no rule `$sel` any more"
                rs.forEach(t::apply)
            }
            val s = kotlin(u.token, false) as? TextStyle ?: run { problems += "${u.token}: no such text style in Kotlin"; null } ?: continue
            val size = s.fontSize.value.toDouble()
            val family = when (s.fontFamily) { BitikFonts.ui -> "var(--ui"; BitikFonts.mono -> "var(--mono"; BitikFonts.reader -> "Tinos"; else -> "?" }
            val where = "${u.token} / `${u.rules.last()}`"
            fun differ(what: String, css: Any?, have: Any?) { problems += "$where: $what is $css in the CSS and $have in Kotlin" }
            if (!t.family.startsWith(family)) differ("font", t.family, s.fontFamily)
            if (!near(t.size, size)) differ("size", t.size, size)
            if (s.fontWeight?.weight != t.weight) differ("weight", t.weight, s.fontWeight?.weight)
            // "normal" is an unset line height in Kotlin too: both sides then take the font's own ascent and descent
            if (if (t.line == "normal") s.lineHeight.type != TextUnitType.Unspecified else !near(t.line.toDouble(), em(s.lineHeight, size))) differ("line height", t.line, s.lineHeight)
            if (!near(t.letterSpacingEm(), em(s.letterSpacing, size))) differ("letter spacing", t.spacing, s.letterSpacing)
            if (t.tabular != (s.fontFeatureSettings == "tnum")) differ("tabular digits", t.tabular, s.fontFeatureSettings)
            if (t.underline != (s.textDecoration == TextDecoration.Underline)) differ("underline", t.underline, s.textDecoration)
        }
        for (r in rules) if (!notNative(r) && r.key !in claimed && r.declarations.any { it.first in TEXT_PROPERTIES && it.second != "inherit" })
            problems += "`$r` sets type and no text style of Kotlin is compared with it"
        return TEXT.size
    }

    // ---------- shapes, shadows, motion ----------

    /** Every rule that sets [property] to something must be in the list. */
    private fun covered(property: String, known: Collection<String>, ignore: (String) -> Boolean) {
        for (r in rules) for ((p, v) in r.declarations)
            if (p == property && r.key !in known && !notNative(r) && !ignore(v)) problems += "`$r { $property: $v }`: Kotlin does not know it"
    }
    private fun inSizes(property: String) = (SIZES.filter { property in it.properties }.flatMap { it.selectors.toList() } + NOT_A_TOKEN.filter { property in it.properties }.flatMap { it.selectors.toList() }).toSet()

    private fun radii(): Int {
        val size = GeometrySize(1000f, 1000f)
        for (s in RADII) compare(s.token, s.selector, s.property) { v ->
            val css = when (v) {
                "50%", "999px" -> List(4) { 500f }                                            // as round as it can be
                else -> v.split(' ').map { if (it == "0") 0f else Css.numbers(it, "px").single().toFloat() }.let { if (it.size == 1) List(4) { _ -> it[0] } else it }
            }
            require(css.size == 4) { "border-radius: $v" }
            val k = kotlin(s.token, false) as RoundedCornerShape
            css to listOf(k.topStart, k.topEnd, k.bottomEnd, k.bottomStart).map { it.toPx(size, Density(1f)) }
        }
        // a radius that is no token of the design system (a rule for larger text that has no native piece) is in NOT_A_TOKEN with its reason, and sizes() holds its value
        covered("border-radius", RADII.map { it.selector } + NOT_A_TOKEN.filter { "border-radius" in it.properties }.flatMap { it.selectors.toList() }) { false }
        for (r in rules) if (!notNative(r)) r.declarations.filter { it.first.endsWith("-radius") && it.first != "border-radius" }.forEach { problems += "`$r { ${it.first} }`: the test knows border-radius only" }
        return RADII.size
    }

    private fun shadows(): Int {
        for (s in SHADOWS) compare(s.token, s.selector, s.property) { v ->
            val k = kotlin(s.token, false) as BitikShadow
            val m = requireNotNull(Regex("""^0 (-?[\d.]+)px ([\d.]+)px (rgba\([^)]*\))$""").find(v)) { "box-shadow: $v: only `0 <y>px <blur>px rgba()` is understood" }
            Triple(m.groupValues[1].toFloat(), m.groupValues[2].toFloat(), show(scopes[0].second.color(m.groupValues[3]))) to Triple(k.y.value, k.blur.value, show(argb(k.color)))
        }
        covered("box-shadow", SHADOWS.map { it.selector } + inSizes("box-shadow")) { it == "none" }
        return SHADOWS.size
    }

    private fun easing(v: String): Easing = Regex("""cubic-bezier\(([^)]+)\)""").find(v)?.let { m ->
        val (a, b, c, d) = m.groupValues[1].split(',').map { it.trim().toFloat() }
        CubicBezierEasing(a, b, c, d)
    } ?: if (Regex("""\blinear\b""").containsMatchIn(v)) LinearEasing else {
        require(!Regex("""ease-|steps\(""").containsMatchIn(v)) { "easing of `$v` is not understood" }
        CubicBezierEasing(.25f, .1f, .25f, 1f)                                              // ease, also the default
    }

    private fun transitions(): Int {
        for (t in TRANSITIONS) {
            usedTokens += t.duration; usedTokens += t.easing
            val v = declared[t.selector to t.property]?.singleOrNull() ?: run { problems += "${t.duration}: the CSS has no (single) `${t.property}` in `${t.selector}` any more"; null } ?: continue
            for (one in Css.splitTop(v, ',')) {
                // `visibility` only follows the opacity: it waits until the fade is over
                val time = if (one.startsWith("visibility 0s linear ")) one.removePrefix("visibility 0s linear ") else one
                val ms = Css.numbers(time, "s").singleOrNull()?.let { Math.round(it * 1000).toInt() }
                if (kotlin(t.duration, false) != ms) problems += "${t.duration} is ${kotlin(t.duration, false)} ms in Kotlin, `${t.selector}` has $one"
                if (time == one && kotlin(t.easing, false) != easing(one)) problems += "${t.easing} is ${kotlin(t.easing, false)} in Kotlin, `${t.selector}` has $one"
            }
        }
        covered("transition", TRANSITIONS.filter { it.property == "transition" }.map { it.selector } + inSizes("transition")) { false }
        covered("animation", TRANSITIONS.filter { it.property == "animation" }.map { it.selector }) { false }
        for (r in rules) {
            if (notNative(r)) continue
            r.declarations.filter { Regex("""^(transition|animation)-""").containsMatchIn(it.first) && r.key to it.first !in listOf("@reduced .spin" to "animation-duration") }
                .forEach { problems += "`$r { ${it.first} }`: the test knows the short forms only" }
        }
        val frames = rules.filter { it.selector.startsWith("@keyframes") }.map { it.selector to it.declarations.single().second }
        if (frames != listOf("@keyframes sp" to "to{transform:rotate(360deg)}")) problems += "@keyframes: Kotlin knows one, a full turn: $frames"
        return TRANSITIONS.size
    }

    // ---------- lengths, transforms, filters, opacities ----------

    /** The text of a value with the tokens' values in it. */
    private fun fill(value: String): String = Css.normal(Regex("""\{(#|%|s:)?([\w.]+)\}""").replace(value) { m ->
        val (kind, name) = m.destructured
        usedTokens += name
        val v = kotlin(name, false) ?: run { problems += "$name: no such token in Kotlin"; return@replace "?" }
        val number = when (v) { is TextStyle -> v.fontSize.value.toDouble(); is Number -> v.toString().toDouble(); else -> error("$name is not a number") }
        fun plain(x: Double) = java.math.BigDecimal(x).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        when (kind) { "#" -> plain(number); "%" -> plain(number * 100) + "%"; "s:" -> plain(number / 1000) + "s"; else -> plain(number) + "px" }
    })

    private fun sizes(): Int {
        class Expected(val value: String, val from: String)
        val expected = linkedMapOf<Pair<String, String>, MutableList<Expected>>()
        fun add(properties: String, selectors: Array<out String>, value: String, from: String) {
            for (s in selectors) for (p in properties.split(", ")) expected.getOrPut(s to p) { mutableListOf() } += Expected(value, from)
        }
        for (s in SIZES) add(s.properties, s.selectors, fill(s.value), Regex("""\{(?:#|%|s:)?([\w.]+)\}""").findAll(s.value).map { it.groupValues[1] }.distinct().joinToString())
        for (f in NOT_A_TOKEN) add(f.properties, f.selectors, Css.normal(f.value), "not a token: ${f.reason}")
        // what a length that follows the text comes to at 100 %; as it is written, it is compared in growing()
        for (g in GROWING) add(g.properties, g.selectors, Css.normal(CssSp.at100(fill(g.written)) { problems += "GROWING: $it" }),
            "GROWING: " + Regex("""\{(?:#|%|s:)?([\w.]+)\}""").findAll(g.written).map { it.groupValues[1] }.distinct().joinToString().ifEmpty { g.written })
        for ((where, want) in expected) {
            val (selector, property) = where
            val from = want.joinToString("; ") { it.from }
            val have = declared[where]?.map(Css::normal) ?: run { problems += "$from: the CSS has no `$property` in `$selector` any more"; null } ?: continue
            if (have.sorted() != want.map { it.value }.sorted())
                problems += "`$selector { $property: ${have.joinToString(" / ")} }`: Kotlin has ${want.joinToString(" / ") { it.value }} ($from)"
        }
        compare("dimens.Home.coverAspectRatio", ".cov-pg", "aspect-ratio") { v ->
            val (w, h) = v.split('/').map { it.trim().toFloat() }
            w / h to kotlin("dimens.Home.coverAspectRatio", false)
        }
        val mixed = RULE_COLORS.map { it.selector to it.property }.toSet()
        for (r in rules) {
            if (notNative(r) || r.selector.startsWith("@")) continue
            for ((p, v) in r.declarations) {
                if (r.key to p in expected || p in CHECKED_ELSEWHERE || r.key to p == ".cov-pg" to "aspect-ratio" || r.key to p == ".cov-pg img" to "filter") continue
                val value = if (r.key to p in mixed) v.replace(Regex("""color-mix\(.*"""), "") else v
                val effect = p in setOf("transform", "rotate", "scale", "translate", "filter", "backdrop-filter", "opacity", "aspect-ratio", "zoom") && v !in setOf("none", "0", "1")
                if (Css.hasLength(value) || effect) problems += "`$r { $p: $v }`: a size in the CSS that Kotlin does not know: add it to SIZES or to NOT_A_TOKEN"
            }
        }
        return expected.size
    }

    /**
     * Lengths that follow a text size, as they are written. At 100 % `calc(24px + 36px * var(--x10,1))`, `calc(20px + 40px * var(--x10,1))`
     * and the same with `--x12` all come to 60px: only the text tells them apart.
     */
    private fun growing(): Int {
        var n = 0
        val known = mutableSetOf<Pair<String, String>>()
        for (g in GROWING) for (selector in g.selectors) for (property in g.properties.split(", ")) {
            n++
            known += selector to property
            val want = fill(g.written)
            val have = writtenDeclared[selector to property]?.map(Css::normal) ?: continue          // gone: sizes() has said so
            if (have != listOf(want)) problems += "`$selector { $property: ${have.joinToString(" / ")} }` follows the text, and GROWING has it as $want"
        }
        val size = Regex("""var\(\s*(--(?:sp|x)[\w-]*)""")
        for (r in writtenRules) {
            if (notNative(r) || r.selector.startsWith("@")) continue
            for ((property, value) in r.declarations) {
                val follows = size.findAll(value).map { it.groupValues[1] }.toSet()
                if (follows.isEmpty() || property in TEXT_PROPERTIES || r.key to property in known) continue
                n++
                val elsewhere = GROWS_ELSEWHERE[r.key to property]
                if (elsewhere == null) problems += "`$r { $property: $value }` follows a text size: add it to GROWING, as it is written"
                else if (elsewhere != follows) problems += "`$r { $property: $value }` follows $follows, and GROWS_ELSEWHERE has $elsewhere"
            }
        }
        for (where in GROWS_ELSEWHERE.keys) if (writtenDeclared[where].orEmpty().none { size.containsMatchIn(it) }) problems += "GROWS_ELSEWHERE $where: no such length follows a text size any more"
        return n
    }

    private fun gapSteps(): Int {
        val steps = TOKEN_NAMES.filter { it.startsWith("space.") }
        val inUse = SIZES.flatMap { Regex("""\{(space\.\w+)\}""").findAll(it.value).map { m -> m.groupValues[1] }.toList() }.toSet()
        for (s in steps) {
            if (s != "space.gap${(kotlin(s, false) as Float).toInt()}") problems += "$s has the value ${kotlin(s, false)}"
            if (s !in inUse) problems += "$s: no gap of the CSS has this step"
        }
        return steps.size
    }

    private fun pressed(): Int {
        val active = rules.filter { ":active" in it.selector && it.media.isEmpty() && !notNative(it) }
        val found = active.flatMap { r -> Css.splitTop(r.selector, ',').map { it.substringBefore(":active") to r } }
        for ((element, r) in found) {
            val how = PRESSED[element]
            val css = r.declarations.singleOrNull()
            when {
                how == null -> problems += "`$r`: PRESSED does not know what `$element` does when pressed"
                how == "fill" && css != ("background" to "var(--chrome-2)") -> problems += "`$r { $css }`: BitikPress.fill is background:var(--chrome-2)"
                how != "fill" && css?.first != "transform" -> problems += "`$r { $css }`: $how is a scale"
            }
        }
        for (e in PRESSED.keys - found.map { it.first }.toSet()) problems += "PRESSED \"$e\": the CSS has no `:active` rule for it any more"
        return found.size
    }

    private fun mediaQueries(): Int {
        val media = rules.map { it.media }.filter { it.isNotEmpty() }.toSet()
        for (m in media - MEDIA.keys) problems += "`$m`: a media query that Kotlin does not know"
        for (m in MEDIA.keys - media) problems += "MEDIA `$m`: not in the CSS any more"
        for ((token, query) in mapOf("dimens.narrowScreen" to "@narrow", "dimens.wideScreen" to "@wide", "dimens.lowScreen" to "@low")) {
            usedTokens += token
            // (max-width:419.98px) is the CSS way to write "narrower than 420"
            val css = Css.numbers(MEDIA.entries.single { it.value == query }.key.replace(Regex("[():]"), " "), "px").single().let { if (it % 1 == 0.0) it else Math.ceil(it) }.toFloat()
            if (kotlin(token, false) != css) problems += "$token is ${kotlin(token, false)} in Kotlin, $query is at $css"
        }
        // "narrower than 420" again for larger text, in letters of the edit button's words: 29.99em of type.buttonSmall is "narrower than 30 × 14"
        val letters = Css.numbers(MEDIA.entries.single { it.value == "@narrow-text" }.key.replace(Regex("[():]"), " "), "em").single()
        val size = (kotlin("type.buttonSmall", false) as TextStyle).fontSize.value
        if (Math.ceil(letters) * size != (kotlin("dimens.narrowScreen", false) as Float).toDouble())
            problems += "@narrow-text is at $letters letters of $size sp: not dimens.narrowScreen (${kotlin("dimens.narrowScreen", false)})"
        return media.size
    }

    private fun inlineStyles(): Int {
        val found = (web.scripts + ("index.html" to web.index)).flatMap { (file, text) ->
            Regex("""(?<![\w-])style\s*=\s*(\\?["'])(.*?)\1""").findAll(text).map { Css.normal(it.groupValues[2]) to file }.toList()
        }.toMap()
        val known = INLINE_STYLES.keys.associateBy(::fill)
        for ((style, file) in found) if (style !in known) problems += "$file: style=\"$style\": not in INLINE_STYLES"
        for ((style, line) in known) if (style !in found) problems += "INLINE_STYLES \"$line\" ($style): nowhere in the pages"
        return found.size
    }

    /** Other ways to bring CSS into the page: the font file, and scripts that make a `<style>`. */
    private fun otherStyleSheets() {
        val links = Regex("""<link\b[^>]*stylesheet[^>]*>""").findAll(web.index).map { it.value }.toList()
        if (links != listOf("""<link rel="stylesheet" href="fonts/fonts.css">""")) problems += "web/index.html: style sheets that the test does not read: $links"
        val makers = (web.scripts + ("index.html" to web.index)).mapValues { Regex("""createElement\(\s*['"`]style|new CSSStyleSheet|insertRule""").findAll(it.value).count() }.filterValues { it > 0 }
        // index.html: the styles of an opened HTML document, kept inside it (read twice: once to give the file's class names and
        // variables names of their own, once to confine its rules to the page; then put into the page); thumbs.js: the same for its small picture;
        // store.js: hides the page until it is in its language, and draws nothing; viewerbars.js: hides the page's own bars where native ones lie over them
        val known = mapOf("i18n-core.js" to 1, "index.html" to 3, "store.js" to 1, "thumbs.js" to 1, "viewerbars.js" to 1)
        if (makers != known) problems += "scripts that make style sheets: $makers, known: $known; the test reads only the one in i18n-core.js"
    }

    // ---------- the editor's own copy of the palette ----------

    private fun editor(): Int {
        val css = Css.parse(web.editor.substringAfter("<style>").substringBefore("</style>"))
        declaredElsewhere("web/editor-src.html", css)
        val own = rootProperties(css)
        for ((name, value) in own) when {
            name in EDITOR_CUSTOM_PROPERTIES -> {}
            name !in root -> problems += "$name: a custom property of the editor that Kotlin does not know"
            root[name] != value -> problems += "$name differs between the editor ($value) and web/index.html (${root[name]})"
        }
        return own.size
    }

    private fun staleExclusions() {
        val selectors = rules.flatMap { Css.splitTop(it.key, ',').map(String::trim) }
        for (p in NOT_NATIVE.keys) if (selectors.none { matches(p, it) }) problems += "NOT_NATIVE \"$p\": the CSS has no such rule any more"
    }

    private companion object {
        /** A `<style>` block of a page: its attributes and its text. */
        val STYLE = Regex("""<style\b([^>]*)>(.*?)</style>""", RegexOption.DOT_MATCHES_ALL)
        /** The language menu's CSS, which a script puts into the page (i18n-core.js). */
        val MENU = Regex("""css\.textContent = `([^`]*)`""")

        val TOKEN_NAMES: Set<String> = Tokens(false).names
        val TEXT_PROPERTIES = setOf("font", "font-size", "font-weight", "font-family", "font-style", "font-variant-numeric", "line-height", "letter-spacing", "text-transform", "text-decoration")
        /** Their units are looked at by the sections above. */
        val CHECKED_ELSEWHERE = TEXT_PROPERTIES + setOf("border-radius", "box-shadow", "transition", "animation", "animation-duration")
        val COLOR_PROPERTY = Regex("""color|background|^border|outline|fill|stroke|shadow|decoration|column-rule|filter""")
        /** Words in those properties that are not colours of their own. */
        val COLOR_WORDS = setOf(
            "var", "transparent", "inherit", "none", "currentColor", "solid", "underline", "no-repeat", "center", "circle", "inset", "in", "srgb",
            "color-mix", "rgba", "calc", "linear-gradient", "repeating-linear-gradient", "radial-gradient", "invert", "hue-rotate", "brightness",
            "collapse",
        )
    }
}
