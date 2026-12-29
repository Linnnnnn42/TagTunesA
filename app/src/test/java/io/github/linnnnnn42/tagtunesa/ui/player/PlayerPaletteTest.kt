package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import io.github.linnnnnn42.tagtunesa.domain.CoverColorPicker
import io.github.linnnnnn42.tagtunesa.domain.CoverSwatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The colors of sheets and dialogs over the player, for covers that make them hard. */
class PlayerPaletteTest {
    private val covers = mapOf(
        "black" to 0xFF000000, "near black" to 0xFF0A0A0C, "white" to 0xFFFFFFFF, "near white" to 0xFFF8F6F2, "yellow" to 0xFFFFD900,
        "red" to 0xFFE3000F, "grey" to 0xFF808080, "dark blue" to 0xFF0B1E5B, "orange" to 0xFFF07800, "green" to 0xFF2E7D32,
    ).mapValues { Color(it.value) } + (0..255 step 5).associate { "grey $it" to Color(it, it, it) }

    /** With what the picker gives for each cover: titles of its other colors, or black or white where they can't be read. */
    private val palettes = covers.flatMap { (name, background) ->
        listOf(Color.White, Color.Black, Color(0xFFF07800), Color(0xFFFFD900), Color(0xFFE3000F), Color(0xFF7A8CC0), Color(0xFF808080)).map { other ->
            val swatches = CoverSwatches(background.toArgb(), null, other.toArgb(), null, null, null, null, null)
            val title = Color(CoverColorPicker.pick(swatches).title!!)
            "$name with ${Integer.toHexString(title.toArgb())}" to PlayerPalette(background, title, title)
        }
    }.toMap()

    private fun each(check: (name: String, palette: PlayerPalette, scheme: ColorScheme) -> Unit) = palettes.forEach { (name, palette) ->
        check(name, palette, palette.dialogColorScheme(lightColorScheme()))
    }

    private val ColorScheme.levels
        get() = listOf(
            surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest, secondaryContainer,
        )

    private fun contrast(a: Color, b: Color) = (max(a.luminance(), b.luminance()) + 0.05f) / (min(a.luminance(), b.luminance()) + 0.05f)

    @Test
    fun `all text can be read on every level`() = each { name, _, scheme ->
        val texts = with(scheme) {
            mapOf("text" to onSurface, "secondary text" to onSurfaceVariant, "accent" to primary, "error" to error, "on selected" to onSecondaryContainer)
        }
        scheme.levels.forEachIndexed { level, color ->
            texts.forEach { (what, text) -> contrast(text, color).let { assertTrue("$name: $what on level $level has $it", it >= 4.5f) } }
        }
        contrast(scheme.onPrimary, scheme.primary).let { assertTrue("$name: a button has $it", it >= 4.5f) }
        contrast(scheme.inverseOnSurface, scheme.inverseSurface).let { assertTrue("$name: a tooltip has $it", it >= 4.5f) }
    }

    @Test
    fun `each level is a visible step further from the surface`() = each { name, _, scheme ->
        val steps = scheme.levels.map { Hct.fromInt(it.toArgb()).tone }.zipWithNext { a, b -> b - a }
        assertTrue("$name: $steps", steps.all { it > 2 } || steps.all { it < -2 })
    }

    @Test
    fun `levels get lighter on dark covers and darker on light ones`() {
        fun step(background: Long, title: Color) = PlayerPalette(Color(background), title, title).dialogColorScheme(lightColorScheme())
            .let { Hct.fromInt(it.surfaceContainer.toArgb()).tone - Hct.fromInt(it.surface.toArgb()).tone }
        assertTrue(step(0xFF0A0A0C, Color.White) > 0)
        assertTrue(step(0xFF0B1E5B, Color.White) > 0)
        assertTrue(step(0xFFF8F6F2, Color.Black) < 0)
        assertTrue(step(0xFFFFD900, Color.Black) < 0)
    }

    @Test
    fun `the surface and a title that can be read stay as they are`() {
        each { name, palette, scheme ->
            assertEquals(name, palette.title.copy(alpha = 0.10f).compositeOver(palette.background), scheme.surface)
        }
        for ((background, title) in listOf(0xFF0A0A0C to 0xFFFFD900, 0xFF0B1E5B to 0xFFFFFFFF, 0xFFF8F6F2 to 0xFF0B1E5B)) {
            assertEquals(Color(title), PlayerPalette(Color(background), Color(title), Color(title)).dialogColorScheme(lightColorScheme()).onSurface)
        }
    }

    @Test
    fun `a title that is too dark keeps its hue`() {
        val title = Color(0xFFF07800)
        val content = PlayerPalette(Color(0xFF16161A), title, title).dialogColorScheme(lightColorScheme()).onSurface
        val (was, now) = listOf(title, content).map { Hct.fromInt(it.toArgb()) }
        assertTrue("${was.tone} to ${now.tone}", now.tone > was.tone)
        assertTrue("${was.hue} to ${now.hue}", abs(now.hue - was.hue) < 6)
        assertTrue("${now.chroma}", now.chroma > 20)
    }

    @Test
    fun `secondary text is quieter where there is room for it`() {
        for ((background, title) in listOf(Color(0xFF0A0A0C) to Color.White, Color(0xFFF8F6F2) to Color.Black)) {
            val scheme = PlayerPalette(background, title, title).dialogColorScheme(lightColorScheme())
            assertTrue(contrast(scheme.onSurface, scheme.surface) > 1.3f * contrast(scheme.onSurfaceVariant, scheme.surface))
        }
    }

    /** The background at the top, in the middle and at the bottom of the player. */
    private val PlayerPalette.grounds
        get() = listOf(0f, 0.5f, 1f).map { Color.Black.copy(alpha = it * BACKGROUND_SHADE).compositeOver(background) }

    @Test
    fun `the playing song's row stands out and can be read on every cover`() = palettes.forEach { (name, palette) ->
        val row = palette.markedRow()
        palette.grounds.forEach { ground ->
            val container = row.container.compositeOver(ground)
            val step = abs(Hct.fromInt(container.toArgb()).tone - Hct.fromInt(ground.toArgb()).tone)
            assertTrue("$name: $step tones", step >= 5)
            val now = contrast(row.content, container)
            // White on a light grey, say, can't be read well on the background either: there the row helps it.
            assertTrue("$name: title has $now", now >= 4.5f || now > 1.3f * contrast(palette.title, ground))
            val artist = contrast(row.content.copy(alpha = 0.8f).compositeOver(container), container)
            assertTrue("$name: artist has $artist", artist >= 3f || now < 4.5f)
        }
    }

    @Test
    fun `a thin line can be seen on every cover`() {
        palettes.forEach { (name, palette) ->
            val line = palette.line()
            assertTrue("$name: ${contrast(line, palette.background)}", contrast(line, palette.background) >= 4.5f)
            // What a ring has gone of its way, and what is left.
            val track = line.copy(alpha = 0.25f).compositeOver(palette.background)
            assertTrue("$name: ${contrast(line, track)}", contrast(line, track) >= 2.5f)
        }
        val gold = Color(0xFFFFD900)
        assertEquals("a title that can be seen stays", gold, PlayerPalette(Color(0xFF0A0A0C), gold, gold).line())
    }

    @Test
    fun `cards and the blocks in them stand out and can be read on every cover`() = palettes.forEach { (name, palette) -> checkCards(name, palette) }

    @Test
    fun `and on every other color`() {
        for (hue in 0..330 step 30) for (chroma in listOf(0.0, 24.0, 64.0)) for (tone in 0..100 step 2) {
            val background = Color(Hct.from(hue.toDouble(), chroma, tone.toDouble()).toInt())
            for (title in listOf(Color.White, Color.Black)) {
                if (contrast(title, background) >= 3f) checkCards("$hue/$chroma/$tone with $title", PlayerPalette(background, title, title))
            }
        }
    }

    private fun checkCards(name: String, palette: PlayerPalette) {
        val cards = palette.cards()
        val steps = palette.grounds.flatMap { ground ->
            val card = cards.container.compositeOver(ground)
            val block = cards.container.compositeOver(card)
            for ((what, color) in listOf("card" to card, "block" to block)) {
                contrast(cards.content, color).let { assertTrue("$name: text on a $what has $it", it >= 4.5f) }
                contrast(cards.muted, color).let { assertTrue("$name: secondary text on a $what has $it", it >= 4.5f) }
            }
            listOf(ground, card, block).map { Hct.fromInt(it.toArgb()).tone }.zipWithNext { a, b -> b - a }
        }
        assertTrue("$name: $steps", steps.all { it >= 3 } || steps.all { it <= -3 })
    }

    @Test
    fun `cards are lighter on dark covers and darker on light ones, with the title's color where it can be read`() {
        for ((background, title) in listOf(0xFF0A0A0C to 0xFFFFD900, 0xFF0B1E5B to 0xFFFFFFFF, 0xFFF8F6F2 to 0xFF0B1E5B)) {
            val cards = PlayerPalette(Color(background), Color(title), Color(title)).cards()
            assertEquals(Color(title), cards.content)
            assertEquals(Color(title).luminance() > Color(background).luminance(), cards.container.luminance() > 0.5f)
            assertTrue("the quieter one is quieter", contrast(cards.muted, Color(background)) < contrast(cards.content, Color(background)))
        }
    }

    @Test
    fun `the playing song's row keeps a title color that can be read`() {
        for ((background, title) in listOf(0xFF0A0A0C to 0xFFFFD900, 0xFF0B1E5B to 0xFFFFFFFF, 0xFFF8F6F2 to 0xFF0B1E5B)) {
            assertEquals(Color(title), PlayerPalette(Color(background), Color(title), Color(title)).markedRow().content)
        }
    }

    @Test
    fun `nothing the sheets use is left of the app's own colors`() {
        val own = Color(0xFFFF00FF)
        val base = lightColorScheme().copy(
            primary = own, onPrimary = own, primaryContainer = own, onPrimaryContainer = own, secondary = own, onSecondary = own,
            secondaryContainer = own, onSecondaryContainer = own, surface = own, onSurface = own, surfaceVariant = own, onSurfaceVariant = own,
            surfaceContainerLowest = own, surfaceContainerLow = own, surfaceContainer = own, surfaceContainerHigh = own,
            surfaceContainerHighest = own, inverseSurface = own, inverseOnSurface = own, outline = own, outlineVariant = own, error = own,
        )
        val scheme = PlayerPalette(Color(0xFF0B1E5B), Color.White, Color.White).dialogColorScheme(base)
        val shown = with(scheme) {
            levels + listOf(
                primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, onSecondary, onSecondaryContainer, onSurface, surfaceVariant,
                onSurfaceVariant, inverseSurface, inverseOnSurface, outline, outlineVariant, error,
            )
        }
        assertTrue(own !in shown)
    }
}
