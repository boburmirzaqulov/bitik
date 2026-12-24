package uz.bitik.i18n.generator

import java.io.File
import kotlin.system.exitProcess

/** Arguments: web/i18n-dict.js and the folder for the generated source. */
fun main(args: Array<String>) {
    val (input, output) = args
    val dictionary = try {
        // damaged UTF-8 is an error here; readText() would put replacement characters into the app's words
        parseDictionary(File(input).readBytes().decodeToString(throwOnInvalidSequence = true))
    } catch (e: DictionaryError) {
        System.err.println(e.message)
        exitProcess(1)
    }
    File(output, "uz/bitik/i18n/Dictionary.kt").apply { parentFile.mkdirs() }.writeText(kotlinSource(dictionary))
}

/** One array per language, so that a language nobody chose is never loaded; the same position is the same row.
 *
 * This holds up to about 8,000 rows (there are a few hundred). Then the compiler says "Method too large": filling an array
 * takes 8 bytes of code per text and a method may have 64 KB. The other limit, 65,535 constants per class, is as near
 * (two for each different text), so more functions in this object would not help: write the rows in portions of a few
 * thousand into several objects (Dictionary0, Dictionary1...) and let Words.table() go through them.
 */
fun kotlinSource(dictionary: WebDictionary): String = buildString {
    append("// Generated from web/i18n-dict.js by :core:i18n:generateWords. Do not edit.\n")
    append("package uz.bitik.i18n\n\n")
    append("internal object Dictionary {\n")
    fun column(name: String, texts: Collection<String>) {
        append("    fun $name(): Array<String> = arrayOf(\n")
        texts.forEach { append("        ").append(literal(it)).append(",\n") }
        append("    )\n")
    }
    column("uz", dictionary.rows.map { it.uz })
    column("en", dictionary.rows.map { it.en })
    column("ru", dictionary.rows.map { it.ru })
    column("kaa", dictionary.rows.map { it.kaa })
    append("\n    // Uzbek Cyrillic written by hand, where deriving it would garble Latin examples\n")
    column("cyrillicKeys", dictionary.cyrillic.keys)
    column("cyrillicTexts", dictionary.cyrillic.values)
    append("}\n")
}

private fun literal(text: String) = buildString {
    append('"')
    for (c in text) when {
        c == '"' || c == '\\' || c == '$' -> append('\\').append(c)
        // control characters, invisible ones and halves of a pair would not survive (or not be seen) in a source file
        c < ' ' || c.isISOControl() || c.isSurrogate() || c.category == CharCategory.FORMAT || (c != ' ' && c.isWhitespace()) ->
            append("\\u").append(c.code.toString(16).padStart(4, '0'))
        else -> append(c)
    }
    append('"')
}
