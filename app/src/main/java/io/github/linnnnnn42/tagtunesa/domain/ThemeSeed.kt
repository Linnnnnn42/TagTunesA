package io.github.linnnnnn42.tagtunesa.domain

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score

/** Picks the color to theme the whole app with from a cover's pixels. */
object ThemeSeed {
    /**
     * Below this chroma a color reads as grey. Material's own filter lets anything from 5 through,
     * so a large, faintly tinted dark area (a "black" with a hint of purple) could win on its size
     * alone; the tonal palette then blows that hint up into a full purple theme.
     */
    const val MIN_CHROMA = 15.0

    /** The most suitable theme color among [pixels] (ARGB), or null when they are all near-grey. */
    fun pick(pixels: IntArray): Int? = pickFrom(QuantizerCelebi.quantize(pixels, 128))

    /** Same as [pick], from quantized colors and how many pixels each stands for. */
    fun pickFrom(population: Map<Int, Int>): Int? =
        Score.score(population, CANDIDATES, null, true).firstOrNull { Hct.fromInt(it).chroma >= MIN_CHROMA }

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

    /** A background reads as a color, not as black, white or grey. */
    private fun Hct.isColorfulBackground() = chroma >= BACKGROUND_MIN_CHROMA && tone in 15.0..95.0

    /**
     * Below this a background reads as grey. Lower than [MIN_CHROMA]: a large area shows its
     * color at lower chroma than a line of text does.
     */
    private const val BACKGROUND_MIN_CHROMA = 12.0

    private const val CANDIDATES = 8
}
