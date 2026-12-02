package io.github.linnnnnn42.tagtunesa.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/** A palette color extracted from a cover, with its perceived luminance (0..255). */
data class NamedColor(val name: String, val argb: Int, val luminance: Int) {
    val isLight: Boolean get() = luminance > 128
}

/**
 * Colors used to theme the player from the album cover. Null values mean "use the app default".
 */
data class PlayerColors(
    val background: Int? = null,
    val title: Int? = null,
    val lyrics: Int? = null,
    val byLuminance: List<NamedColor> = emptyList(),
    /** The player's accent ([title] or [lyrics]) as a theme color, or null when both are grey. */
    val accentSeed: Int? = null,
    /** Material's pick of a theme color from the whole cover, or null when it is all near-grey. */
    val coverSeed: Int? = null,
    /** The cover's faint hue (see [ThemeSeed.TINT_MIN_CHROMA]), or null when it is plain grey. */
    val coverTint: Int? = null,
)

/** The eight swatches the original app read from the cover (react-native-image-colors on Android). */
data class CoverSwatches(
    val dominant: Int?,
    val average: Int?,
    val vibrant: Int?,
    val darkVibrant: Int?,
    val lightVibrant: Int?,
    val darkMuted: Int?,
    val lightMuted: Int?,
    val muted: Int?,
    /** See [PlayerColors.coverSeed]. */
    val coverSeed: Int? = null,
    /** See [PlayerColors.coverTint]. */
    val coverTint: Int? = null,
)

object CoverColorPicker {
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    /** Minimum luminance distance between text and background before falling back to black/white. */
    private const val MIN_LUMINANCE_GAP = 60

    fun luminance(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b).roundToInt()
    }

    /**
     * Picks title / lyrics colors from the cover swatches:
     * colors are sorted from light to dark; on a dark background (dominant) the two lightest
     * are used, on a light background the two darkest, avoiding the background color itself.
     * Unlike the original, text that would not be readable on the background is replaced by
     * plain black or white.
     */
    fun pick(swatches: CoverSwatches?): PlayerColors {
        if (swatches == null) return PlayerColors()
        val named = listOf(
            "Dominant" to swatches.dominant,
            "Average" to swatches.average,
            "Vibrant" to swatches.vibrant,
            "Dark Vibrant" to swatches.darkVibrant,
            "Light Vibrant" to swatches.lightVibrant,
            "Dark Muted" to swatches.darkMuted,
            "Light Muted" to swatches.lightMuted,
            "Muted" to swatches.muted,
        ).mapNotNull { (name, color) -> color?.let { NamedColor(name, it, luminance(it)) } }
            .sortedByDescending { it.luminance }

        if (named.isEmpty()) return PlayerColors()

        val dominant = swatches.dominant
        val backgroundIsDark = dominant?.let { luminance(it) <= 128 } ?: true

        var title: Int
        var lyrics: Int
        if (named.size >= 8) {
            if (backgroundIsDark) {
                title = named[0].argb
                lyrics = named[1].argb
                if (named[0].argb == dominant || named[1].argb == dominant) {
                    title = named[6].argb
                    lyrics = named[7].argb
                }
            } else {
                title = named[6].argb
                lyrics = named[7].argb
                if (named[6].argb == dominant || named[7].argb == dominant) {
                    title = named[0].argb
                    lyrics = named[1].argb
                }
            }
        } else {
            title = named[0].argb
            lyrics = named[minOf(1, named.lastIndex)].argb
        }

        if (dominant != null) {
            title = ensureReadable(title, dominant)
            lyrics = ensureReadable(lyrics, dominant)
        }

        return PlayerColors(background = dominant, title = title, lyrics = lyrics, byLuminance = named)
    }

    private fun ensureReadable(text: Int, background: Int): Int {
        val bg = luminance(background)
        return if (abs(luminance(text) - bg) >= MIN_LUMINANCE_GAP) text
        else if (bg <= 128) WHITE else BLACK
    }
}
