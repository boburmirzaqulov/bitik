package uz.bitik.i18n.generator

internal enum class Kind { CODE, TEXT, END }

/** CODE: a word or one punctuation mark; TEXT: a quoted string, its escapes resolved; END: always the last one. */
internal class Token(val kind: Kind, val value: String, val line: Int) {
    fun isCode(s: String) = kind == Kind.CODE && value == s

    override fun toString() = when (kind) {
        Kind.CODE -> "'$value'"
        Kind.TEXT -> "the text '$value'"
        Kind.END -> "the end of the file"
    }
}

private const val PUNCTUATION = "(){}[],;:=."

/** The little JavaScript a dictionary needs. Everything else (template strings, `+`, rare escapes) is an error. */
internal fun tokens(source: String): List<Token> = ArrayList<Token>().apply {
    var i = 0
    var line = 1

    fun hex(from: Int, length: Int): Char {
        val digits = source.substring(from, minOf(from + length, source.length))
        if (digits.length != length || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) throw DictionaryError(line, "a broken escape '\\${source[from - 1]}$digits'")
        return digits.toInt(16).toChar()
    }

    fun text(quote: Char): String {
        val out = StringBuilder()
        i++
        while (true) {
            val c = source.getOrNull(i++)
            when {
                c == null || c == '\n' || c == '\r' -> throw DictionaryError(line, "a text without its closing $quote: $quote$out")
                c == quote -> return out.toString()
                c != '\\' -> out.append(c)
                else -> when (val e = source.getOrNull(i++)) {
                    '\\', '\'', '"' -> out.append(e)
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'u' -> { out.append(hex(i, 4)); i += 4 }
                    else -> throw DictionaryError(line, "an escape this parser does not know: \\${e ?: ""}")
                }
            }
        }
    }

    while (i < source.length) {
        val c = source[i]
        when {
            c == '\n' -> { line++; i++ }
            c == ' ' || c == '\t' || c == '\r' -> i++
            source.startsWith("//", i) -> while (i < source.length && source[i] != '\n') i++
            source.startsWith("/*", i) -> {
                val end = source.indexOf("*/", i + 2)
                if (end < 0) throw DictionaryError(line, "a comment without its end")
                line += source.substring(i, end).count { it == '\n' }
                i = end + 2
            }
            c == '\'' || c == '"' -> add(Token(Kind.TEXT, text(c), line))
            c in PUNCTUATION -> { add(Token(Kind.CODE, c.toString(), line)); i++ }
            c in 'a'..'z' || c in 'A'..'Z' || c == '_' -> {
                val from = i
                while (i < source.length && (source[i] in 'a'..'z' || source[i] in 'A'..'Z' || source[i] in '0'..'9' || source[i] == '_')) i++
                add(Token(Kind.CODE, source.substring(from, i), line))
            }
            else -> throw DictionaryError(line, "'$c' is not something this parser understands")
        }
    }
    add(Token(Kind.END, "", line))
}
