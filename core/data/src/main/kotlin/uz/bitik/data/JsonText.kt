package uz.bitik.data

/**
 * Reads JSON as text and hands out the pieces exactly as they were written.
 *
 * Why not a JSON library: they give values, and values written back are not the same text (1.0 and 1, the order and the
 * repetition of keys, numbers too long for a Double). Here every record must survive byte for byte, also the parts of
 * it this version of the app knows nothing about. org.json is no way out either: it accepts what the page's JSON.parse
 * refuses, and in unit tests it is only a stub.
 *
 * Strict like JSON.parse: whatever the page would call broken is broken here (the answer is null, never an exception).
 */
internal object JsonText {
    /** One member of an object: its name, decoded, and its value as written. */
    data class Member(val name: String, val raw: String)

    /** The elements of an array as written; null if the text is not a valid JSON array. */
    fun items(text: String): List<String>? {
        val out = ArrayList<String>()
        val r = Reader(text) { _, from, to -> out.add(text.substring(from, to)) }
        return if (r.document('[')) out else null
    }

    /** The members of an object in the order of the text, a repeated name as often as it is there; null if it is not a valid JSON object. */
    fun members(text: String): List<Member>? {
        val out = ArrayList<Member>()
        val r = Reader(text) { name, from, to -> out.add(Member(name, text.substring(from, to))) }
        return if (r.document('{')) out else null
    }

    /** The children of an array ([open] is '[', the names are empty) or object ('{'); of a damaged text those before the damage. */
    fun readable(text: String, open: Char): List<Member> {
        val out = ArrayList<Member>()
        Reader(text) { name, from, to -> out.add(Member(name, text.substring(from, to))) }.document(open)
        return out
    }

    /** The members by name; of a repeated name the last one counts, as in JSON.parse. */
    fun fields(text: String): Map<String, String>? = members(text)?.associate { it.name to it.raw }

    /** The value of a JSON string, null for anything else. */
    fun string(raw: String?): String? {
        if (raw == null || raw.length < 2 || raw[0] != '"') return null
        val r = Reader(raw) { _, _, _ -> }
        val value = r.string() ?: return null
        return if (r.atEnd()) value else null
    }

    /** The value of a JSON number, null for anything else. */
    fun number(raw: String?): Double? {
        if (raw.isNullOrEmpty() || !(raw[0] == '-' || raw[0] in '0'..'9')) return null
        return raw.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** A whole number (a size, a time in ms) that JavaScript holds exactly; null for a fraction or a larger one. */
    fun long(raw: String?): Long? {
        val d = number(raw) ?: return null
        return if (d > -MAX_EXACT && d < MAX_EXACT && d == Math.rint(d)) d.toLong() else null
    }

    fun int(raw: String?): Int? = long(raw)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

    fun boolean(raw: String?): Boolean? = when (raw) { "true" -> true; "false" -> false; else -> null }

    /** The text as a JSON string, character for character what JSON.stringify writes. */
    fun quote(s: String): String {
        val b = StringBuilder(s.length + 2).append('"')
        for (i in s.indices) {
            val c = s[i]
            when {
                c == '"' -> b.append("\\\"")
                c == '\\' -> b.append("\\\\")
                c == '\b' -> b.append("\\b")
                c == '\u000c' -> b.append("\\f")
                c == '\n' -> b.append("\\n")
                c == '\r' -> b.append("\\r")
                c == '\t' -> b.append("\\t")
                c < ' ' || isHalf(s, i) -> b.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> b.append(c)
            }
        }
        return b.append('"').toString()
    }

    /** One half of a character outside the basic plane without its other half: UTF-8, and so SQLite, cannot hold it. */
    fun isHalf(s: String, i: Int): Boolean {
        val c = s[i]
        return when {
            !c.isSurrogate() -> false
            c.isHighSurrogate() -> !(i + 1 < s.length && s[i + 1].isLowSurrogate())
            else -> !(i > 0 && s[i - 1].isHighSurrogate())
        }
    }

    private const val MAX_EXACT = 9.007199254740992E15   // 2^53: beyond it a Double, and so JavaScript, no longer holds every whole number
    private const val MAX_DEPTH = 200                    // the app's records are 3 deep; a hostile text must not overflow the stack

    /** `found` is told about every direct child of the outermost array or object: (name or "", start, end). */
    private class Reader(private val s: String, private val found: (String, Int, Int) -> Unit) {
        private var at = 0

        fun atEnd() = at == s.length

        fun document(open: Char): Boolean {
            blanks()
            if (at >= s.length || s[at] != open) return false
            if (!value(0)) return false
            blanks()
            return atEnd()
        }

        private fun blanks() {
            while (at < s.length && (s[at] == ' ' || s[at] == '\t' || s[at] == '\n' || s[at] == '\r')) at++
        }

        private fun value(depth: Int): Boolean {
            if (at >= s.length || depth > MAX_DEPTH) return false
            return when (s[at]) {
                '[' -> children(depth, ']', named = false)
                '{' -> children(depth, '}', named = true)
                '"' -> skipString()
                't' -> word("true")
                'f' -> word("false")
                'n' -> word("null")
                else -> skipNumber()
            }
        }

        private fun children(depth: Int, close: Char, named: Boolean): Boolean {
            at++
            blanks()
            if (at < s.length && s[at] == close) { at++; return true }
            while (true) {
                blanks()
                var name = ""
                if (named) {
                    if (at >= s.length || s[at] != '"') return false
                    if (depth == 0) name = string() ?: return false else if (!skipString()) return false
                    blanks()
                    if (at >= s.length || s[at] != ':') return false
                    at++
                    blanks()
                }
                val from = at
                if (!value(depth + 1)) return false
                if (depth == 0) found(name, from, at)
                blanks()
                if (at >= s.length) return false
                val c = s[at++]
                if (c == close) return true
                if (c != ',') return false
            }
        }

        private fun word(w: String): Boolean {
            if (!s.startsWith(w, at)) return false
            at += w.length
            return true
        }

        private fun digits(): Boolean {
            val from = at
            while (at < s.length && s[at] in '0'..'9') at++
            return at > from
        }

        private fun skipNumber(): Boolean {
            if (at < s.length && s[at] == '-') at++
            if (at < s.length && s[at] == '0') at++ else if (!digits()) return false
            if (at < s.length && s[at] == '.') { at++; if (!digits()) return false }
            if (at < s.length && (s[at] == 'e' || s[at] == 'E')) {
                at++
                if (at < s.length && (s[at] == '+' || s[at] == '-')) at++
                if (!digits()) return false
            }
            return true
        }

        private fun skipString(): Boolean = string(null)

        fun string(): String? {
            val b = StringBuilder()
            return if (string(b)) b.toString() else null
        }

        private fun string(into: StringBuilder?): Boolean {
            at++
            while (at < s.length) {
                val c = s[at++]
                when {
                    c == '"' -> return true
                    c < ' ' -> return false
                    c != '\\' -> into?.append(c)
                    else -> {
                        if (at >= s.length) return false
                        val e = s[at++]
                        val plain = when (e) {
                            '"', '\\', '/' -> e
                            'b' -> '\b'
                            'f' -> '\u000c'
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            'u' -> hex4() ?: return false
                            else -> return false
                        }
                        into?.append(plain)
                    }
                }
            }
            return false
        }

        private fun hex4(): Char? {
            if (at + 4 > s.length) return null
            var v = 0
            repeat(4) {
                // not Char.digitToInt: that one accepts the digits of other scripts too
                val d = when (val c = s[at++]) { in '0'..'9' -> c - '0'; in 'a'..'f' -> c - 'a' + 10; in 'A'..'F' -> c - 'A' + 10; else -> return null }
                v = v * 16 + d
            }
            return v.toChar()
        }
    }
}
