package uz.bitik.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import kotlin.math.abs

/**
 * Compares the Kotlin tokens with the CSS, both ways: every token with the rule it comes from, and everything in the CSS
 * that is a design value with the tokens. [index] and [languageMenu] are the CSS of web/index.html and of the menu that
 * web/i18n-core.js adds to it, [editor] is the editor's. [kotlin] gives a token's value ([Tokens]); a test of this class
 * passes changed CSS or a changed token to see that it is noticed.
 */
class CssDrift(index: String, languageMenu: String, private val editor: String, private val kotlin: (name: String, dark: Boolean) -> Any?) {
    private val rules = Css.parse(index) + Css.parse(languageMenu)
    private val root = rootProperties(rules)
    private val scopes = listOf(false to CssScope(root, false), true to CssScope(root, true))
    private val problems = mutableListOf<String>()
    private val usedTokens = mutableSetOf<String>()

    /** How much was compared, to show that nothing was skipped. */
    val counts = linkedMapOf<String, Int>()

    fun problems(): List<String> {
        problems.clear(); usedTokens.clear(); counts.clear()
        section("custom properties", ::customProperties)
        section("colours in rules", ::ruleColors)
        section("text styles", ::text)
        section("radii", ::radii)
        section("shadows", ::shadows)
        section("transitions", ::transitions)
        section("numbers", ::numbers)
        section("sizes", ::sizes)
        section("gaps", ::gaps)
        section("breakpoints", ::breakpoints)
        section("editor", ::editor)
        staleExclusions()
        val existing = Tokens(false).names
        (existing - usedTokens).forEach { problems += "$it: a Kotlin token that no line of CssTokenMap.kt compares with the CSS" }
        return problems.toList()
    }

    private fun section(name: String, check: () -> Int) {
        val n = check()
        counts[name] = n
        if (n == 0) problems += "$name: nothing was compared"
    }

    // ---------- helpers ----------

    private fun rootProperties(rules: List<CssRule>) =
        rules.filter { it.selector == ":root" && it.media.isEmpty() }.flatMap { it.declarations }.filter { it.first.startsWith("--") }.toMap()

    private fun notNative(rule: CssRule) = NOT_NATIVE.keys.any { matches(it, rule.selector) }
    private fun matches(pattern: String, selector: String) =
        if (pattern.endsWith("*")) selector.startsWith(pattern.dropLast(1)) else selector == pattern

    /** The value of a property under exactly this selector; the last rule that sets it wins. */
    private fun css(selector: String, property: String): String? = rules.lastOrNull { it.selector == selector && it[property] != null }?.get(property)

    private inline fun compare(token: String, selector: String, property: String, body: (value: String) -> Pair<Any?, Any?>?) {
        usedTokens += token
        val v = css(selector, property) ?: run { problems += "$token: the CSS has no `$property` in `$selector` any more"; return }
        if (kotlin(token, false) == null) { problems += "$token: no such token in Kotlin (mapped to `$selector`)"; return }
        val (want, have) = body(v) ?: return
        if (want != have) problems += "$token is ${show(have)} in Kotlin, `$selector { $property: $v }` is ${show(want)}"
    }

    private fun show(v: Any?) = if (v is Int) "#%08X".format(v) else v.toString()
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-4

    // ---------- colours ----------

    private fun customProperties(): Int {
        for (name in rules.flatMap { it.declarations }.map { it.first }.filter { it.startsWith("--") }.toSet())
            if (name !in CUSTOM_PROPERTY_COLORS && name !in OTHER_CUSTOM_PROPERTIES)
                problems += "$name: a custom property in the CSS that Kotlin does not know"
        for (name in OTHER_CUSTOM_PROPERTIES.keys) if (rules.none { it[name] != null }) problems += "$name: not in the CSS any more"
        var n = 0
        for ((name, token) in CUSTOM_PROPERTY_COLORS) {
            usedTokens += token
            val value = root[name] ?: run { problems += "$token: the CSS has no $name any more"; null } ?: continue
            for ((dark, scope) in scopes) {
                n++
                val want = scope.color(value)
                val have = kotlin(token, dark)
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
            compare(c.token, c.selector, c.property) { v -> n++; scope.color(v) to kotlin(c.token, dark) }
        coverBrightness()
        val known = RULE_COLORS.map { it.selector to it.property }.toSet()
        for (r in rules) {
            if (r.selector == ":root" || notNative(r)) continue
            for ((p, v) in r.declarations) {
                if (p.startsWith("--") || p == "box-shadow" || r.selector to p in known) continue      // shadows have their own check
                val pair = Regex("""var\(--[LD],""").containsMatchIn(v)
                val named = namedColor.containsMatchIn(v) && Regex("""color|background|border|outline|fill|stroke""").containsMatchIn(p)
                val visible = CssScope.COLOR.findAll(v).any { it.value == "color-mix" || scopes[0].second.color(it.value + mixTail(v, it)) ushr 24 != 0 }
                if (visible || named || pair && p != "filter") problems += "`$r { $p: $v }`: a colour in the CSS that Kotlin does not know"
            }
        }
        return n
    }
    private val namedColor = Regex("""(?<![-\w])(white|black|red|green|blue|gr[ae]y|yellow|orange|purple|pink|brown|silver|gold|teal|navy|maroon|olive|lime|aqua|cyan|magenta|fuchsia|crimson|tomato)(?![-\w(])""")
    /** `color-mix` is found by its name only; its arguments follow in the value. */
    private fun mixTail(v: String, m: MatchResult) = if (m.value == "color-mix") v.substring(m.range.last + 1) else ""

    private fun coverBrightness() {
        for ((dark, scope) in scopes) compare("colors.coverBrightness", ".cov-pg img", "filter") { v ->
            val f = scope.resolve(v)
            val want = Regex("""^brightness\(([\d.]+)\)$""").find(f)?.groupValues?.get(1)?.toFloat() ?: if (f == "none") 1f else Float.NaN
            want to kotlin("colors.coverBrightness", dark)
        }
    }

    // ---------- type ----------

    private data class Text(var family: String = "", var size: Double = 0.0, var weight: Int = 400, var line: String = "normal", var spacing: String = "0", var tabular: Boolean = false) {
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
                "font-style" -> require(v == "normal") { "$r: font-style $v" }
                "text-transform" -> error("$r: text-transform is not supported")
            }
        }
        private fun px(v: String) = Css.numbers(v, "px").singleOrNull() ?: error("font-size: $v is not in px")
        fun lineHeight() = if (line == "normal") 1.2 else line.toDouble()                   // Golos Text: (980 + 220) / 1000
        fun letterSpacingEm() = when {                                                      // in em, whatever the CSS unit
            spacing == "0" || spacing == "normal" -> 0.0
            spacing.endsWith("em") -> spacing.removeSuffix("em").toDouble()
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
                val rs = if (sel == "<b>") listOf(bold) else rules.filter { it.selector == sel }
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
            if (!near(t.lineHeight(), em(s.lineHeight, size))) differ("line height", t.line, s.lineHeight)
            if (!near(t.letterSpacingEm(), em(s.letterSpacing, size))) differ("letter spacing", t.spacing, s.letterSpacing)
            if (t.tabular != (s.fontFeatureSettings == "tnum")) differ("tabular digits", t.tabular, s.fontFeatureSettings)
        }
        val props = setOf("font", "font-size", "font-weight", "font-family", "font-style", "font-variant-numeric", "line-height", "letter-spacing", "text-transform")
        for (r in rules) if (!notNative(r) && r.selector !in claimed && r.declarations.any { it.first in props && it.second != "inherit" })
            problems += "`$r` sets type and no text style of Kotlin is compared with it"
        return TEXT.size
    }

    // ---------- shapes, shadows, motion ----------

    /** Every rule that sets [property] to something must be in the list. */
    private fun covered(property: String, known: Collection<String>, ignore: (String) -> Boolean) {
        for (r in rules) { val v = r[property] ?: continue; if (r.selector !in known && !notNative(r) && !ignore(v)) problems += "`$r { $property: $v }`: Kotlin does not know it" }
    }

    private fun radii(): Int {
        val size = Size(1000f, 1000f)
        for (s in RADII) compare(s.token, s.selector, s.property) { v ->
            val css = when (v) {
                "50%", "999px" -> List(4) { 500f }                                            // as round as it can be
                else -> v.split(' ').map { if (it == "0") 0f else Css.numbers(it, "px").single().toFloat() }.let { if (it.size == 1) List(4) { _ -> it[0] } else it }
            }
            require(css.size == 4) { "border-radius: $v" }
            val k = kotlin(s.token, false) as RoundedCornerShape
            css to listOf(k.topStart, k.topEnd, k.bottomEnd, k.bottomStart).map { it.toPx(size, Density(1f)) }
        }
        covered("border-radius", RADII.map { it.selector }) { false }
        return RADII.size
    }

    private fun shadows(): Int {
        for (s in SHADOWS) compare(s.token, s.selector, s.property) { v ->
            val px = Css.numbers(v.substringBefore("rgb"), "px")
            val k = kotlin(s.token, false) as BitikShadow
            require(v.startsWith("0 ") && px.size == 2) { "box-shadow: $v: only `0 <y>px <blur>px <colour>` is understood" }
            Triple(px[0].toFloat(), px[1].toFloat(), show(scopes[0].second.color(v))) to Triple(k.y.value, k.blur.value, show(argb(k.color)))
        }
        covered("box-shadow", SHADOWS.map { it.selector } + SIZES.filter { it.property == "box-shadow" }.map { it.selector }) { it == "none" }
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
            val v = rules.firstOrNull { it.selector == t.selector && it[t.property] != null }?.get(t.property) ?: run { problems += "${t.duration}: the CSS has no `${t.property}` in `${t.selector}` any more"; null } ?: continue
            val first = Css.splitTop(v, ',').first()
            usedTokens += t.duration; usedTokens += t.easing
            val ms = Math.round(Css.numbers(first, "s").first() * 1000).toInt()
            if (kotlin(t.duration, false) != ms) problems += "${t.duration} is ${kotlin(t.duration, false)} ms in Kotlin, `${t.selector}` has $first"
            if (kotlin(t.easing, false) != easing(first)) problems += "${t.easing} is ${kotlin(t.easing, false)} in Kotlin, `${t.selector}` has $first"
        }
        // "none" and the .01s fade belong to reduced motion: see BitikMotion
        covered("transition", TRANSITIONS.filter { it.property == "transition" }.map { it.selector }) { it == "none" || it == "opacity .01s" }
        covered("animation", TRANSITIONS.filter { it.property == "animation" }.map { it.selector }) { false }
        return TRANSITIONS.size
    }

    private fun numbers(): Int {
        for (n in NUMBERS) compare(n.token, n.selector, n.property) { v ->
            val css = Css.numbers(v, n.unit).getOrNull(n.index) ?: Double.NaN
            val have = (kotlin(n.token, false) as kotlin.Number).toDouble()
            val want = if (n.unit == "s") css * 1000 else css
            if (near(want, have)) null else want to have
        }
        compare("dimens.Home.coverAspectRatio", ".cov-pg", "aspect-ratio") { v ->
            val (w, h) = v.split('/').map { it.trim().toFloat() }
            w / h to kotlin("dimens.Home.coverAspectRatio", false)
        }
        val known = NUMBERS.filter { it.property == "opacity" }.map { it.selector }
        covered("opacity", known) { it == "0" || it == "1" }
        covered("transform", NUMBERS.filter { it.property == "transform" }.map { it.selector }) { "scale(" !in it }
        return NUMBERS.size + 1
    }

    // ---------- sizes ----------

    private fun sizes(): Int {
        for (s in SIZES) compare(s.token, s.selector, s.property) { v -> Css.numbers(v, "px").getOrNull(s.index)?.toFloat() to kotlin(s.token, false) }
        return SIZES.size
    }

    private fun gaps(): Int {
        val css = rules.filterNot(::notNative).flatMap { r -> listOfNotNull(r["gap"], r["row-gap"]) }.flatMap { Css.numbers(it, "px") }.map { it.toFloat() }.toSortedSet()
        val steps = Tokens(false).names.filter { it.startsWith("space.") }
        usedTokens += steps
        val have = steps.map { kotlin(it, false) as Float }.toSortedSet()
        if (css != have) problems += "gaps of the CSS $css, BitikSpace has $have"
        for (s in steps) if (s != "space.gap${(kotlin(s, false) as Float).toInt()}") problems += "$s has the value ${kotlin(s, false)}"
        return css.size
    }

    private fun breakpoints(): Int {
        val media = rules.map { it.media }.toSet()
        fun check(token: String, query: String, want: Float) {
            usedTokens += token
            if (query !in media) problems += "$token: the CSS has no `$query` any more"
            if (kotlin(token, false) != want) problems += "$token is ${kotlin(token, false)} in Kotlin, the CSS has `$query`"
        }
        check("dimens.narrowScreen", "@media (max-width:419.98px)", 420f)
        check("dimens.wideScreen", "@media (min-width:700px)", 700f)
        val widths = media.filter { "width" in it }
        if (widths.size != 2) problems += "width queries of the CSS: $widths; Kotlin knows two"
        return widths.size
    }

    // ---------- the editor's own copy of the palette ----------

    private fun editor(): Int {
        val own = rootProperties(Css.parse(editor))
        for ((name, value) in own) when {
            name in EDITOR_CUSTOM_PROPERTIES -> {}
            name !in root -> problems += "$name: a custom property of the editor that Kotlin does not know"
            root[name] != value -> problems += "$name differs between the editor ($value) and web/index.html (${root[name]})"
        }
        return own.size
    }

    private fun staleExclusions() {
        for (p in NOT_NATIVE.keys) if (rules.none { matches(p, it.selector) }) problems += "NOT_NATIVE \"$p\": the CSS has no such rule any more"
    }
}
