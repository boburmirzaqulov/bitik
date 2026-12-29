package uz.bitik.design.icons

/** The text of BitikIcons.kt. */
fun iconSource(icons: List<Icon>, flags: Flags): String = buildString {
    append("// Made from the web app's SVG (web/index.html, tests/parity/reference/index.html, web/i18n-core.js).\n")
    append("// Do not edit: IconDriftTest compares this file with them and says how to renew it. Names are in WebIconNames.kt of the tests.\n")
    append("package uz.bitik.design.icons\n\n")
    for (name in listOf("graphics.Color", "graphics.StrokeCap.Companion.Round", "graphics.StrokeJoin", "unit.DpSize", "unit.dp").map { "import androidx.compose.ui.$it" }) append(name).append('\n')
    append("\n/** Every icon of the interface. Draw one with [BitikIcon]; the comments say where the web shows it and how large. */\nobject BitikIcons {\n")
    icons.forEachIndexed { i, it -> if (i > 0) append('\n'); value(it, it.use) }
    append("}\n\n/** The flags of the languages. Draw one with [BitikFlag]. */\nobject BitikFlags {\n")
    append("    /** In the language row of Settings. */\n    val row = DpSize(${flags.row.first}.dp, ${flags.row.second}.dp)\n")
    append("    /** In the language menu. */\n    val menu = DpSize(${flags.menu.first}.dp, ${flags.menu.second}.dp)\n")
    for (f in flags.icons) { append('\n'); value(f, f.use) }
    append("}\n")
}

private fun StringBuilder.value(icon: Icon, use: String) {
    append("    /** ${icon.at.joinToString(", ") { if ('`' in it) "`${it.substringBefore(' ')}` ${it.substringAfter(' ')}" else "`$it`" }}: $use. */\n")
    append("    val ${icon.name} = BitikSvg(\n        ${float(icon.picture.width)}, ${float(icon.picture.height)},\n")
    for (e in icon.picture.elements) append("        SvgShape(${paint(e)}) { ${draw(e.geometry)} },\n")
    append("    )\n")
}

private fun paint(e: SvgElement) = buildList {
    if (e.fill != Paint.None) add("fill = ${color(e.fill)}")
    if (e.stroke != Paint.None) {
        add("stroke = ${color(e.stroke)}")
        add("width = ${float(e.width)}")
        if (e.cap != "butt") add("cap = " + if (e.cap == "round") "Round" else "StrokeCap.Square")
        if (e.join != "miter") add("join = StrokeJoin." + e.join.replaceFirstChar { it.uppercase() })
    }
}.joinToString()

private fun color(p: Paint) = when (p) { Paint.Ink -> "Ink"; is Paint.Solid -> "Color(0xFF%06X)".format(p.rgb); Paint.None -> error("no paint") }

private fun draw(g: Geometry): String = when (g) {
    is Geometry.Oval -> "oval(${floats(g.cx, g.cy, g.rx, g.ry)})"
    is Geometry.Box -> "box(${floats(g.x, g.y, g.width, g.height, g.rx, g.ry)})"
    is Geometry.Path -> g.segments.joinToString("; ") {
        when (it) {
            is Segment.Move -> "moveTo(${floats(it.x, it.y)})"
            is Segment.Line -> "lineTo(${floats(it.x, it.y)})"
            is Segment.Quad -> "quadraticTo(${floats(it.x1, it.y1, it.x, it.y)})"
            is Segment.Cubic -> "cubicTo(${floats(it.x1, it.y1, it.x2, it.y2, it.x, it.y)})"
            is Segment.Arc -> "arc(${floats(it.cx, it.cy, it.rx, it.ry, it.start, it.sweep)})"
            Segment.Close -> "close()"
        }
    }
}

private fun floats(vararg n: Double) = n.joinToString { float(it) }
/** The nearest float: what a browser calculates with, too. Sums in Double and one rounding at the end leave 16.5 and not 16.500002. */
private fun float(n: Double): String = (n.toFloat() + 0f).toString().removeSuffix(".0") + "f"
