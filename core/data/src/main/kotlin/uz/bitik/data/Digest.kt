package uz.bitik.data

/**
 * A short fingerprint of a text, computed the same way by digest() in web/store.js, which notices with it that a
 * text in localStorage is not the one its revision was written for; here it guards every key in both files. Two 32-bit multiplicative hashes over the UTF-16 units. It only has to notice
 * a difference, not to resist somebody who looks for a collision: both sides are the app itself.
 */
internal fun digest(text: String): String {
    var a = 0x811C9DC5.toInt()
    var b = 0x1B873593
    for (c in text) {
        a = (a xor c.code) * 0x01000193
        b = (b xor c.code) * 0x5BD1E995
        b = b xor (b ushr 15)
    }
    return hex(a) + hex(b)
}

private fun hex(v: Int) = Integer.toHexString(v).padStart(8, '0')
