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

    @Test
    fun `the player's accent leads, unless it is grey`() {
        val gold = 0xFFF5C04A.toInt()
        assertEquals(gold, ThemeSeed.fromPlayer(PlayerColors(background = tintedBlack, title = gold, lyrics = orange)))
        // Grey title: no accent, even with colored lyrics; they aren't a source.
        assertNull(ThemeSeed.fromPlayer(PlayerColors(title = grey, lyrics = orange)))
        assertNull(ThemeSeed.fromPlayer(PlayerColors(title = grey, lyrics = 0xFFFFFFFF.toInt())))
        // Nor for the faint tint: grey title, cream lyrics on black give grey.
        val greyTitle = PlayerColors(background = 0xFF101010.toInt(), title = 0xFF9A9A9A.toInt(), lyrics = 0xFFE8DFCB.toInt(), coverSeed = orange)
        assertEquals(SongTheme.Grey, ThemeSeed.songTheme(greyTitle, matchPlayer = true))
    }

    @Test
    fun `a colorful background leads, a black one leaves it to the text`() {
        // Measured from the player: pink background with dark olive text...
        val pink = 0xFFE0C0D0.toInt()
        val olive = 0xFF606040.toInt()
        assertEquals(pink, ThemeSeed.fromPlayer(PlayerColors(background = pink, title = olive, lyrics = olive)))
        // ...and a faintly purple black with gold text.
        val gold = 0xFFF8D070.toInt()
        assertEquals(gold, ThemeSeed.fromPlayer(PlayerColors(background = 0xFF181018.toInt(), title = gold, lyrics = orange)))
        // White or grey backgrounds leave it to the text too.
        assertEquals(olive, ThemeSeed.fromPlayer(PlayerColors(background = 0xFFF4F4F4.toInt(), title = olive)))
    }

    @Test
    fun `a song's colors make a vivid, a tinted or a grey theme`() {
        // Measured from an ink painting on rice paper: the player's beige background, black text.
        val paper = 0xFFE0D8C8.toInt()
        val black = 0xFF101010.toInt()
        val ink = PlayerColors(background = paper, title = black, lyrics = black, coverTint = 0xFFD9D0BE.toInt())
        assertEquals(SongTheme.Tint(paper), ThemeSeed.songTheme(ink, matchPlayer = true))
        // Without matching the player, the cover's own faint hue.
        assertEquals(SongTheme.Tint(0xFFD9D0BE.toInt()), ThemeSeed.songTheme(ink, matchPlayer = false))

        val photo = PlayerColors(background = black, title = 0xFFF0F0F0.toInt(), lyrics = 0xFFC0C0C0.toInt())
        assertEquals(SongTheme.Grey, ThemeSeed.songTheme(photo, matchPlayer = true))

        val gold = 0xFFF8D070.toInt()
        val flame = PlayerColors(background = black, title = gold, accentSeed = gold, coverSeed = orange)
        assertEquals(SongTheme.Vivid(gold, faithful = true), ThemeSeed.songTheme(flame, matchPlayer = true))
        assertEquals(SongTheme.Vivid(orange, faithful = false), ThemeSeed.songTheme(flame, matchPlayer = false))

        // No cover: the preset.
        assertNull(ThemeSeed.songTheme(PlayerColors(), matchPlayer = true))
    }

    @Test
    fun `matching the player never takes a cover color the player doesn't show`() {
        // Measured from 不死鸟: a cream and black ink painting with red details (about 3% of it).
        // The player shows it black with cream text, so the app goes cream; the cover's own pick
        // is still the red.
        val black = 0xFF101010.toInt()
        val cream = 0xFFE8DFCB.toInt()
        val red = 0xFFE26F5D.toInt()
        val phoenix = PlayerColors(background = black, title = cream, lyrics = cream, coverSeed = red, coverTint = 0xFF879C9D.toInt())
        assertEquals(SongTheme.Tint(cream), ThemeSeed.songTheme(phoenix, matchPlayer = true))
        assertEquals(SongTheme.Vivid(red, faithful = false), ThemeSeed.songTheme(phoenix, matchPlayer = false))

        // White text on black: grey, even though the cover has a color of its own.
        val photo = PlayerColors(background = black, title = 0xFFF0F0F0.toInt(), lyrics = 0xFFC0C0C0.toInt(), coverSeed = red)
        assertEquals(SongTheme.Grey, ThemeSeed.songTheme(photo, matchPlayer = true))
    }

    @Test
    fun `a faint hue is found among greys, plain greys give none`() {
        val paper = 0xFFE3DAC9.toInt()
        assertEquals(paper, ThemeSeed.tintFrom(mapOf(paper to 2500, 0xFF2E2D2B.toInt() to 700)))
        assertNull(ThemeSeed.tintFrom(mapOf(0xFF808080.toInt() to 2500, 0xFF101010.toInt() to 700)))
    }
}
