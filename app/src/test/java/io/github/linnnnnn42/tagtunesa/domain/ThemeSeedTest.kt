package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeSeedTest {
    // Colors measured from a real cover: a large "black" with a faint purple tint, a lighter
    // grey, and the orange and yellow of a flame.
    private val tintedBlack = 0xFF0D0C10.toInt()
    private val grey = 0xFF9F99A1.toInt()
    private val orange = 0xFFE66B47.toInt()
    private val yellow = 0xFFF6BB5F.toInt()

    @Test
    fun `a big faintly tinted dark area loses to the vivid color`() {
        val population = mapOf(tintedBlack to 6000, grey to 1500, orange to 900, yellow to 400)
        assertEquals(orange, ThemeSeed.pickFrom(population))
    }

    @Test
    fun `a cover of greys has no seed`() {
        assertNull(ThemeSeed.pickFrom(mapOf(tintedBlack to 6000, grey to 1500)))
    }
}
