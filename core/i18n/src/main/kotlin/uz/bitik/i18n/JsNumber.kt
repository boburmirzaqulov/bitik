package uz.bitik.i18n

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

private const val EXACT = 9007199254740992L          // 2^53: up to here every whole number is a JavaScript number

/**
 * A number as JavaScript writes it: 2.0 is "2", 1e21 is "1e+21", 1e-7 is "1e-7".
 * JavaScript has one kind of number, the double. Whatever comes in (Long, BigDecimal, BigInteger...) is written as the
 * double nearest to it, so a value that needs more than about 16 digits loses the rest, as it would on the web side.
 */
internal fun jsNumber(value: Number): String = when (value) {
    is Int, is Short, is Byte -> value.toString()
    is Long -> if (value in -EXACT..EXACT) value.toString() else jsNumber(value.toDouble())
    // through its own text: 0.1f is meant as 0.1, not as 0.10000000149011612
    is Float -> jsNumber(value.toString().toDouble())
    else -> jsNumber(value.toDouble())
}

private fun jsNumber(d: Double): String {
    if (d.isNaN() || d.isInfinite()) return d.toString()
    if (abs(d) <= EXACT && d % 1 == 0.0) return d.toLong().toString()          // also -0.0, which is "0"
    val short = shortest(abs(d))
    val digits = short.unscaledValue().toString()
    val point = digits.length - short.scale()          // where the decimal point is, counted from the first digit
    val text = if (point in -5..21) short.toPlainString() else {
        val fraction = if (digits.length > 1) "." + digits.substring(1) else ""
        val exponent = point - 1
        digits.substring(0, 1) + fraction + (if (exponent > 0) "e+" else "e") + exponent
    }
    return if (d < 0) "-$text" else text
}

/**
 * The fewest digits that still read back as [d], and of those the nearest (JavaScript's rule). Not Double.toString(): it writes 5e-324 as
 * 4.9E-324, and before Java 19 (so on Android) it sometimes has a digit too many.
 */
private fun shortest(d: Double): BigDecimal {
    val exact = BigDecimal(d)
    for (precision in 1..17) {
        listOf(RoundingMode.DOWN, RoundingMode.UP)
            .map { exact.round(MathContext(precision, it)) }
            .filter { it.toString().toDouble() == d }
            .minWithOrNull(compareBy({ (it - exact).abs() }, { it.unscaledValue().testBit(0) }))          // as near: the even one
            ?.let { return it.stripTrailingZeros() }
    }
    error("17 digits are enough for every double: $d")
}
