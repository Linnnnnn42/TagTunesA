package io.github.linnnnnn42.tagtunesa.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.domain.SongTheme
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

    @Test
    fun `a song's gold stays gold`() {
        val gold = 0xFFF5C04A.toInt()
        val seed = Hct.fromInt(gold)
        // Light: the gold itself fills the containers; text and icons need a darker gold.
        val light = songColorScheme(gold, dark = false)
        assertEquals(gold, light.primaryContainer.toArgb())
        // Dark: gold on a warm near-black, about as vivid as the seed.
        val dark = songColorScheme(gold, dark = true)
        val primary = Hct.fromInt(dark.primary.toArgb())
        assertTrue("chroma ${primary.chroma}", primary.chroma > seed.chroma - 8)
        assertTrue(abs(primary.hue - seed.hue) < 10)
        assertTrue(dark.background.luminance() < 0.02f)
        assertTrue(Hct.fromInt(dark.primary.toArgb()).chroma > Hct.fromInt(seededColorScheme(gold, true).primary.toArgb()).chroma)
    }

    @Test
    fun `a pastel seed gets color enough, keeping its hue`() {
        val pink = 0xFFE0C0D0.toInt()
        val scheme = songColorScheme(pink, dark = false)
        val primary = Hct.fromInt(scheme.primary.toArgb())
        assertTrue("chroma ${primary.chroma}", primary.chroma > 25)
        assertTrue(abs(primary.hue - Hct.fromInt(pink).hue) < 15)
    }

    @Test
    fun `a tint stays soft and keeps its hue, grey has no hue at all`() {
        val paper = 0xFFE0D8C8.toInt()
        listOf(false, true).forEach { dark ->
            val tint = SongTheme.Tint(paper).colorScheme(dark)
            val primary = Hct.fromInt(tint.primary.toArgb())
            assertTrue("chroma ${primary.chroma}", primary.chroma in 4.0..20.0)
            assertTrue(abs(primary.hue - Hct.fromInt(paper).hue) < 20)
            // Backgrounds tinted as much as a vivid song's (tonal spot), not nearly white.
            val surface = Hct.fromInt(tint.surfaceContainer.toArgb())
            val vividSurface = Hct.fromInt(SongTheme.Vivid(0xFFDC745F.toInt(), faithful = false).colorScheme(dark).surfaceContainer.toArgb())
            assertTrue("dark=$dark surface ${surface.chroma} vs ${vividSurface.chroma}", abs(surface.chroma - vividSurface.chroma) < 1.5)
            assertTrue(abs(surface.hue - Hct.fromInt(paper).hue) < 20)
            val grey = SongTheme.Grey.colorScheme(dark)
            // Plain greys: red, green and blue (nearly) equal.
            listOf(grey.primary, grey.surface, grey.secondaryContainer).forEach {
                assertTrue("dark=$dark $it", maxOf(abs(it.red - it.green), abs(it.green - it.blue)) < 0.02f)
            }
        }
    }
}
