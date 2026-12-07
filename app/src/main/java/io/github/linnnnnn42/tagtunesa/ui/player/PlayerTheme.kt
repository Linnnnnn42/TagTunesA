package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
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

    /**
     * [base] recolored with this palette, for dialogs shown over the player: the surface is the
     * cover color, text and accents use the title color. Colors that would read poorly on the
     * surface (WCAG contrast below 4.5:1) fall back to black or white.
     */
    fun dialogColorScheme(base: ColorScheme): ColorScheme {
        val surface = title.copy(alpha = 0.10f).compositeOver(background)
        val dark = surface.luminance() < 0.5f
        val plain = if (dark) Color.White else Color.Black
        val content = title.takeIf { contrast(it, surface) >= 4.5f } ?: plain
        val muted = content.copy(alpha = 0.72f).compositeOver(surface).takeIf { contrast(it, surface) >= 4.5f } ?: content
        val error = if (dark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)
        return base.copy(
            primary = content,
            onPrimary = if (content.luminance() > 0.5f) Color.Black else Color.White,
            secondary = content,
            surface = surface,
            onSurface = content,
            onSurfaceVariant = muted,
            surfaceContainer = surface,
            surfaceContainerHigh = surface,
            surfaceContainerHighest = content.copy(alpha = 0.10f).compositeOver(surface),
            outline = content.copy(alpha = 0.6f).compositeOver(surface),
            outlineVariant = content.copy(alpha = 0.3f).compositeOver(surface),
            error = error,
        )
    }
}

/** WCAG contrast ratio between two opaque colors. */
private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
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
    return currentSyncedLine(lyrics, positionMs)?.displayText?.takeIf { it.isNotBlank() } ?: placeholder
}

/** The synced lyric line being sung at [positionMs], if any. */
fun currentSyncedLine(lyrics: Lyrics, positionMs: Long): LyricLine? {
    if (lyrics !is Lyrics.Synced) return null
    return lyrics.lines.getOrNull(LrcParser.currentIndex(lyrics.lines, positionMs))
}

/**
 * One line for the floating player out of a lyric entry that may hold an original line followed
 * by its translation(s). Without a translation, the original is shown whatever the [mode].
 */
fun miniLyricText(line: String, mode: MiniLyricsMode): String {
    val parts = line.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size < 2) return parts.firstOrNull() ?: line
    return when (mode) {
        MiniLyricsMode.Original -> parts.first()
        MiniLyricsMode.Translation -> parts.drop(1).joinToString(MINI_LYRICS_SEPARATOR)
        MiniLyricsMode.Both -> parts.joinToString(MINI_LYRICS_SEPARATOR)
    }
}
