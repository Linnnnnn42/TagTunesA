package io.github.linnnnnn42.tagtunesa.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TagiStyleTest {
    @Test
    fun `with nothing stored, the default is the smooth kaomoji`() {
        assertEquals(TagiStyle(TagiShape.Kaomoji, TagiMotion.Smooth), TagiStyle.from(null, null, null))
    }

    @Test
    fun `an option chosen before shape and motion were separate is kept`() {
        assertEquals(TagiStyle(TagiShape.Pixel, TagiMotion.Smooth), TagiStyle.from(null, null, "Smooth"))
        assertEquals(TagiStyle(TagiShape.Pixel, TagiMotion.Stepped), TagiStyle.from(null, null, "Stepped"))
        assertEquals(TagiStyle(TagiShape.Kaomoji, TagiMotion.Smooth), TagiStyle.from(null, null, "Kaomoji"))
    }

    @Test
    fun `the separate options win over the old one`() {
        assertEquals(TagiStyle(TagiShape.Pixel, TagiMotion.Stepped), TagiStyle.from("Pixel", "Stepped", "Kaomoji"))
        assertEquals(TagiStyle(TagiShape.Kaomoji, TagiMotion.Stepped), TagiStyle.from("Kaomoji", "Stepped", null))
    }

    @Test
    fun `an unknown stored name falls back like a missing one`() {
        assertEquals(TagiStyle(), TagiStyle.from("Hologram", "Teleport", null))
        assertEquals(TagiStyle(TagiShape.Pixel, TagiMotion.Stepped), TagiStyle.from("Hologram", null, "Stepped"))
    }
}
