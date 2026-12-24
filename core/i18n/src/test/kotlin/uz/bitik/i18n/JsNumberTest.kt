package uz.bitik.i18n

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/** Kotlin's kinds of numbers that the fixture cannot hold: each is written as the JavaScript number nearest to it. */
class JsNumberTest {
    private fun shown(n: Any) = Words.t("{n} ta fayl", Lang.UZ, mapOf("n" to n)).removeSuffix(" ta fayl")

    @Test fun `big numbers`() {
        assertEquals("2.5", shown(BigDecimal("2.500")))
        assertEquals("100", shown(BigDecimal("1E+2")))
        assertEquals("0", shown(BigDecimal("0.00")))
        assertEquals("1e+21", shown(BigDecimal("1000000000000000000000")))
        assertEquals("1e-7", shown(BigDecimal("0.0000001")))
        assertEquals("0.1234567890123457", shown(BigDecimal("0.12345678901234567890").setScale(16, java.math.RoundingMode.HALF_UP)))
        assertEquals("42", shown(BigInteger("42")))
        assertEquals("1.2345678901234568e+29", shown(BigInteger("123456789012345678901234567890")))
        assertEquals("Infinity", shown(BigInteger.TEN.pow(400)))
    }

    @Test fun `whole numbers and floats`() {
        assertEquals("9007199254740992", shown(9007199254740992L))
        assertEquals("9007199254740992", shown(9007199254740993L))          // JavaScript cannot count this far exactly
        assertEquals("9223372036854776000", shown(Long.MAX_VALUE))
        assertEquals("-9223372036854776000", shown(Long.MIN_VALUE))
        assertEquals("-7", shown((-7).toShort()))
        assertEquals("0.1", shown(0.1f))
        assertEquals("3", shown(3f))
        assertEquals("0", shown(-0.0))
    }
}
