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
     * The player's accent as the app's theme color: its title color, else its lyrics color,
     * when one of them has color enough. Keeps the app in tune with the player (gold text on a
     * black cover gives a gold app).
     */
    fun fromPlayer(colors: PlayerColors): Int? =
        listOfNotNull(colors.title, colors.lyrics).firstOrNull { Hct.fromInt(it).chroma >= MIN_CHROMA }

    private const val CANDIDATES = 8
}
