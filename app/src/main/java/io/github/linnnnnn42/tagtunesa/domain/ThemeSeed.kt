package io.github.linnnnnn42.tagtunesa.domain

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score

/** The kind of theme a song's colors make. */
sealed interface SongTheme {
    /**
     * A real color. [faithful] keeps it as vivid as it is (matching the player); otherwise it
     * gets Material's softer tonal-spot scheme.
     */
    data class Vivid(val seed: Int, val faithful: Boolean) : SongTheme

    /** Only a faint hue (paper beige, a cool grey): a low-chroma scheme that keeps it. */
    data class Tint(val seed: Int) : SongTheme

    /** Black, white and grey only: a grey scheme. */
    data object Grey : SongTheme
}

/** The vivid and the faint theme color of a cover. */
data class CoverSeeds(val vivid: Int?, val tint: Int?)

/** Picks the color to theme the whole app with from a song's cover and player colors. */
object ThemeSeed {
    /**
     * Below this chroma a color reads as grey. Material's own filter lets anything from 5 through,
     * so a large, faintly tinted dark area (a "black" with a hint of purple) could win on its size
     * alone; the tonal palette then blows that hint up into a full purple theme.
     */
    const val MIN_CHROMA = 15.0

    /**
     * From here to [MIN_CHROMA] a color is a faint tint: not enough for a colored theme, but a
     * hue worth keeping (the beige of rice paper behind an ink painting). Below it, grey.
     */
    const val TINT_MIN_CHROMA = 4.0

    /** The most suitable theme color among [pixels] (ARGB), or null when they are all near-grey. */
    fun pick(pixels: IntArray): Int? = pickFrom(QuantizerCelebi.quantize(pixels, 128))

    /** Both the vivid and the faint theme color among [pixels] (ARGB). */
    fun seeds(pixels: IntArray): CoverSeeds {
        val population = QuantizerCelebi.quantize(pixels, 128)
        return CoverSeeds(pickFrom(population), tintFrom(population))
    }

    /** Same as [pick], from quantized colors and how many pixels each stands for. */
    fun pickFrom(population: Map<Int, Int>): Int? =
        Score.score(population, CANDIDATES, null, true).firstOrNull { Hct.fromInt(it).chroma >= MIN_CHROMA }

    /** The best ranked color with at least a faint hue, not near black or white; null when all grey. */
    fun tintFrom(population: Map<Int, Int>): Int? =
        Score.score(population, CANDIDATES, null, false).firstOrNull { Hct.fromInt(it).isTint() }

    /**
     * The color that defines the player's look, as the app's theme color. That is its background
     * when the background has a color of its own (a pink cover gives a pink app); the text on a
     * light background is only a dark color picked to be readable. On a near-black, near-white or
     * grey background the text carries the color instead (gold text on black gives a gold app):
     * the title, else the lyrics. Null when none of them has color enough.
     */
    fun fromPlayer(colors: PlayerColors): Int? {
        colors.background?.takeIf { Hct.fromInt(it).isColorfulBackground() }?.let { return it }
        return listOfNotNull(colors.title, colors.lyrics).firstOrNull { Hct.fromInt(it).chroma >= MIN_CHROMA }
    }

    /**
     * The theme a song's [colors] make: a vivid color when there is one, else a faint tint, else
     * grey. Null without a cover to take colors from.
     *
     * [matchPlayer] takes only the colors the player shows: its vivid color ([fromPlayer]), else a
     * faint one of its background or text (cream text on black gives a cream app), else grey. It
     * never reaches for a color of the cover the player doesn't show, such as a red detail on a
     * cover the player shows as black and cream. Otherwise only Material's picks from the cover
     * count.
     */
    fun songTheme(colors: PlayerColors, matchPlayer: Boolean): SongTheme? {
        if (colors.background == null && colors.byLuminance.isEmpty()) return null
        if (matchPlayer) {
            colors.accentSeed?.let { return SongTheme.Vivid(it, faithful = true) }
            val tint = listOfNotNull(colors.background, colors.title, colors.lyrics).firstOrNull { Hct.fromInt(it).isTint() }
            return tint?.let { SongTheme.Tint(it) } ?: SongTheme.Grey
        }
        colors.coverSeed?.let { return SongTheme.Vivid(it, faithful = false) }
        return colors.coverTint?.let { SongTheme.Tint(it) } ?: SongTheme.Grey
    }

    /** A background reads as a color, not as black, white or grey. */
    private fun Hct.isColorfulBackground() = chroma >= BACKGROUND_MIN_CHROMA && tone in 15.0..95.0

    /** At least a faint hue, and light or dark enough apart from black and white to show it. */
    private fun Hct.isTint() = chroma >= TINT_MIN_CHROMA && tone in 15.0..95.0

    /**
     * Below this a background reads as grey. Lower than [MIN_CHROMA]: a large area shows its
     * color at lower chroma than a line of text does.
     */
    private const val BACKGROUND_MIN_CHROMA = 12.0

    private const val CANDIDATES = 8
}
