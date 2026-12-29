package uz.bitik.rules.viewer

/**
 * What the page sends and what it is told, as JSON. An own reader, because the text is written beside a hostile document: it goes no deeper than [DEEPEST]
 * (Android's reader calls itself until the stack is full), and there is one for every phone and for the tests.
 *
 * Objects are maps, arrays lists, numbers Double, null is null.
 */
internal object Json {
    private const val DEEPEST = 8

    class Bad : Exception() { override fun fillInStackTrace(): Throwable = this }

    /** @throws Bad if it is not JSON, or deeper than anything the page sends */
    fun read(text: String): Any? = Reader(text).whole()

    private class Reader(private val text: String) {
        private var at = 0

        fun whole(): Any? { val v = value(0); blank(); return if (at == text.length) v else throw Bad() }

        private fun blank() { while (at < text.length && text[at] in " \t\n\r") at++ }
        private fun next(): Char { blank(); return if (at < text.length) text[at] else throw Bad() }
        private fun take(c: Char): Boolean { if (next() != c) return false; at++; return true }
        private fun must(c: Char) { if (!take(c)) throw Bad() }
        private fun word(word: String, value: Any?): Any? { if (!text.startsWith(word, at)) throw Bad(); at += word.length; return value }

        private fun value(depth: Int): Any? {
            if (depth > DEEPEST) throw Bad()
            return when (next()) {
                '{' -> {
                    at++
                    val out = LinkedHashMap<String, Any?>()
                    if (take('}')) return out
                    do { if (next() != '"') throw Bad(); val key = string(); must(':'); out[key] = value(depth + 1) } while (take(','))
                    must('}'); out
                }
                '[' -> {
                    at++
                    val out = ArrayList<Any?>()
                    if (take(']')) return out
                    do out += value(depth + 1) while (take(','))
                    must(']'); out
                }
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> number()
            }
        }

        private fun number(): Double {
            val from = at
            while (at < text.length && text[at] in "+-.0123456789Ee") at++
            return text.substring(from, at).toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw Bad()
        }

        private fun string(): String {
            at++
            val out = StringBuilder()
            while (true) {
                val c = if (at < text.length) text[at++] else throw Bad()
                when {
                    c == '"' -> return out.toString()
                    c < ' ' -> throw Bad()
                    c != '\\' -> out.append(c)
                    else -> when (val e = if (at < text.length) text[at++] else throw Bad()) {
                        '"', '\\', '/' -> out.append(e)
                        'b' -> out.append('\b'); 'f' -> out.append('\u000C'); 'n' -> out.append('\n'); 'r' -> out.append('\r'); 't' -> out.append('\t')
                        'u' -> {
                            if (at + 4 > text.length) throw Bad()
                            var code = 0
                            repeat(4) { val d = "0123456789abcdef".indexOf(text[at++].lowercaseChar()); if (d < 0) throw Bad(); code = code * 16 + d }
                            out.append(code.toChar())
                        }
                        else -> throw Bad()
                    }
                }
            }
        }
    }

    /** A string as JSON and as JavaScript: U+2028 and U+2029 end a line in the scripts of an old WebView. */
    fun quote(text: String): String {
        val out = StringBuilder(text.length + 2).append('"')
        for (c in text) when {
            c == '"' || c == '\\' -> out.append('\\').append(c)
            c < ' ' || c == '\u2028' || c == '\u2029' || c.isSurrogate() -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> out.append(c)
        }
        return out.append('"').toString()
    }
}
