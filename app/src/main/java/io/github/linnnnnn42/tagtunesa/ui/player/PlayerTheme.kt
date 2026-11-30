package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayerColors

/** Cover-derived colors resolved against the app theme, animated between songs. */
@Immutable
data class PlayerPalette(
    val background: Color,
    val title: Color,
    val lyrics: Color,
) {
    /** Color for content drawn on top of [title] (e.g. the play button icon). */
    val onTitle: Color get() = if (title.luminance() > 0.5f) Color.Black else Color.White
}

@Composable
fun animatedPlayerPalette(colors: PlayerColors, fallbackBackground: Color): PlayerPalette {
    val scheme = MaterialTheme.colorScheme
    val spec = tween<Color>(durationMillis = 600)
    val background by animateColorAsState(
        colors.background?.let(::Color) ?: fallbackBackground, spec, label = "bg",
    )
    val title by animateColorAsState(colors.title?.let(::Color) ?: scheme.onSurface, spec, label = "title")
    val lyrics by animateColorAsState(colors.lyrics?.let(::Color) ?: scheme.onSurfaceVariant, spec, label = "lyrics")
    return PlayerPalette(background, title, lyrics)
}

/**
 * The lyric line to show at [positionMs]. Empty lines and songs without synced lyrics show the
 * "........" placeholder, like the original app.
 */
@Composable
fun currentLyricLine(lyrics: Lyrics, positionMs: Long): String {
    val placeholder = stringResource(R.string.player_empty_lyrics)
    if (lyrics !is Lyrics.Synced) return placeholder
    val index = LrcParser.currentIndex(lyrics.lines, positionMs)
    return lyrics.lines.getOrNull(index)?.text?.takeIf { it.isNotBlank() } ?: placeholder
}
