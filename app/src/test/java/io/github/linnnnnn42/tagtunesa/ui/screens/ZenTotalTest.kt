package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The line that tells how long Zen mode has run in all. */
@RunWith(AndroidJUnit4::class)
class ZenTotalTest {
    private val sec = 1_000L
    private val min = 60_000L

    private fun total(ms: Long) = zenTotal(InstrumentationRegistry.getInstrumentation().targetContext.resources, ms)

    @Test
    fun nothingBeforeAFullMinute() {
        assertNull(total(0))
        assertNull(total(min - 1))
    }

    @Test
    fun minutesThenHoursAndMinutes() {
        assertEquals(ZenTotal("1 min in all", "1 minute in all"), total(min))
        assertEquals(ZenTotal("59 min in all", "59 minutes in all"), total(59 * min + 59 * sec))
        assertEquals(ZenTotal("1 h 0 min in all", "1 hour 0 minutes in all"), total(60 * min))
        assertEquals(ZenTotal("12 h 34 min in all", "12 hours 34 minutes in all"), total((12 * 60 + 34) * min))
        assertEquals("1234 h 5 min in all", total((1234 * 60 + 5) * min)?.text)
    }

    @Test
    @Config(qualifiers = "zh")
    fun inChinese() {
        assertNull(total(min - 1))
        assertEquals("累计 34 分钟", total(34 * min)?.text)
        assertEquals("累计 12 小时 34 分钟", total((12 * 60 + 34) * min)?.text)
        assertEquals("累计 12 小时 34 分钟", total((12 * 60 + 34) * min)?.spoken)
    }
}
