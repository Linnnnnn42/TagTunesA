package io.github.linnnnnn42.tagtunesa.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class ThemeColorsTest {
    @Test
    fun `the brand blue keeps its hand-tuned scheme`() {
        val light = seededColorScheme(ThemePreset.Blue.seed.toInt(), dark = false)
        assertEquals(0xFF0091D1.toInt(), light.primary.toArgb())
        assertEquals(0xFF8BCEFF.toInt(), seededColorScheme(ThemePreset.Blue.seed.toInt(), dark = true).primary.toArgb())
    }

    @Test
    fun `other seeds give a scheme of their own hue, readable in light and dark`() {
        ThemePreset.entries.filter { it != ThemePreset.Blue }.forEach { preset ->
            val seedHue = Hct.fromInt(preset.seed.toInt()).hue
            listOf(false, true).forEach { dark ->
                val scheme = seededColorScheme(preset.seed.toInt(), dark)
                val hue = Hct.fromInt(scheme.primary.toArgb()).hue
                val gap = abs(hue - seedHue).let { min(it, 360 - it) }
                assertTrue("$preset dark=$dark hue $hue vs $seedHue", gap < 25)
                // Text on the background stays far apart in lightness.
                assertTrue(abs(scheme.background.luminance() - scheme.onBackground.luminance()) > 0.5f)
                assertEquals(dark, scheme.background.luminance() < 0.5f)
            }
        }
        assertNotEquals(
            seededColorScheme(ThemePreset.Red.seed.toInt(), false).primary,
            seededColorScheme(ThemePreset.Green.seed.toInt(), false).primary,
        )
    }
}
