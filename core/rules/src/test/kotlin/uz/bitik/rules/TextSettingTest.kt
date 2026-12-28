package uz.bitik.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which font size the app's own text has: the phone's, or the one that was chosen. */
class TextSettingTest {
    @Test fun `without a choice it is the phone's, from 80 to 200 percent, and outside the nearest end`() {
        for (v in listOf(.8f, .85f, 1f, 1.15f, 1.3f, 1.5f, 2f)) assertEquals(v, TextSetting(v).used)
        assertEquals(2f, TextSetting(2.5f).used); assertEquals(.8f, TextSetting(.5f).used)
        assertEquals(TextChoice.Phone, TextSetting(1f).choice)
    }

    @Test fun `a chosen size counts whatever the phone says, also a smaller one than the phone's`() {
        val sizes = TextChoice.entries - TextChoice.Phone
        for (phone in listOf(.5f, 1f, 1.5f, 3f)) assertEquals(listOf(1f, 1.15f, 1.3f, 1.5f, 1.75f, 2f), sizes.map { TextSetting(phone, it).used }, "on a phone at $phone")
        assertTrue(sizes.all { TextSetting(1f, it).used in TextSetting.LEAST..TextSetting.MOST }, "no size is offered for which no screen is laid out")
    }

    @Test fun `what is stored is the per cent, and nothing is the phone's`() {
        for (c in TextChoice.entries) assertEquals(c, TextChoice.of(c.percent))
        assertEquals(listOf(null, 100, 115, 130, 150, 175, 200), TextChoice.entries.map { it.percent })
        for (broken in listOf(null, 0, -1, 1, 2, 99, 120, 201, 1_000, Int.MAX_VALUE, Int.MIN_VALUE)) assertEquals(TextChoice.Phone, TextChoice.of(broken), "$broken")
    }

    @Test fun `in whole per cent, and what the phone's would be beside a choice`() {
        assertEquals(listOf(100, 115, 130, 150, 175, 200), (TextChoice.entries - TextChoice.Phone).map { TextSetting(1f, it).percent })
        assertEquals(115 to 115, TextSetting(1.15f).let { it.percent to it.phonePercent })
        assertEquals(100 to 150, TextSetting(1.5f, TextChoice.P100).let { it.percent to it.phonePercent })
        assertEquals(130 to 200, TextSetting(2.5f, TextChoice.P130).let { it.percent to it.phonePercent }, "as large as it would be, not what the phone is set to")
    }
}
