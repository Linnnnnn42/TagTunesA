package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import com.materialkolor.contrast.Contrast
import com.materialkolor.hct.Hct
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayerColors
import kotlin.math.abs

/** Cover-derived colors resolved against the app theme, animated between songs. */
@Immutable
data class PlayerPalette(
    val background: Color,
    val title: Color,
    val lyrics: Color,
    /** What it becomes while it fades from one song's colors to the next one's; null when it isn't one that fades. */
    private val target: PlayerPalette? = null,
) {
    /** The palette it comes to rest at. For colors that are picked and not mixed: they would jump on the way there. */
    val settled: PlayerPalette get() = target ?: this

    /** Color for content drawn on top of [title] (e.g. the play button icon). */
    val onTitle: Color get() = if (title.luminance() > 0.5f) Color.Black else Color.White

    /**
     * [base] recolored with this palette, for sheets and dialogs shown over the player: the surface is the
     * cover color, text and accents use the title color. The containers are steps away from the surface, each
     * further than the last, in the order of their names; also the lowest, which Material puts on the other
     * side of the surface, where there may be no room for it. All text can be read on all of them (WCAG
     * contrast of 4.5:1 at least): a color that couldn't gets lighter or darker until it can.
     */
    fun dialogColorScheme(base: ColorScheme): ColorScheme {
        val surface = title.copy(alpha = 0.10f).compositeOver(background)
        val levels = SurfaceLevels(surface, prefersLight = title.luminance() > surface.luminance())
        val content = levels.readable(title)
        val muted = levels.readable(content.copy(alpha = 0.72f).compositeOver(surface))
        val onContent = if (contrast(Color.White, content) >= contrast(Color.Black, content)) Color.White else Color.Black
        val selected = levels.at(SELECTED_STEP)
        val highest = levels.at(5 * LEVEL_STEP)
        return base.copy(
            primary = content,
            onPrimary = onContent,
            primaryContainer = selected,
            onPrimaryContainer = content,
            secondary = content,
            onSecondary = onContent,
            secondaryContainer = selected,
            onSecondaryContainer = content,
            surface = surface,
            onSurface = content,
            surfaceVariant = highest,
            onSurfaceVariant = muted,
            surfaceContainerLowest = levels.at(LEVEL_STEP),
            surfaceContainerLow = levels.at(2 * LEVEL_STEP),
            surfaceContainer = levels.at(3 * LEVEL_STEP),
            surfaceContainerHigh = levels.at(4 * LEVEL_STEP),
            surfaceContainerHighest = highest,
            // Tooltips.
            inverseSurface = content,
            inverseOnSurface = onContent,
            outline = content.copy(alpha = 0.6f).compositeOver(surface),
            outlineVariant = content.copy(alpha = 0.3f).compositeOver(surface),
            error = levels.readable(if (levels.isTextLight) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)),
        )
    }

    /**
     * What marks a row on the player's background, which gets darker towards the bottom, so the mark lets it
     * through. It is a shade of the title color, unless the text could then not be read (on a color neither
     * light nor dark): then it goes the other way. The title color gets lighter or darker where it has to.
     */
    fun markedRow(): MarkedRow {
        val isTextLight = title.luminance() > background.luminance()
        val (strongest, opposite) = if (isTextLight) Color.White to Color.Black else Color.Black to Color.White
        fun hardest(mark: Color) = grounds.map { mark.compositeOver(it) }.minBy { contrast(strongest, it) }
        val towards = strongest.copy(alpha = MARK_ALPHA)
        val hasRoom = contrast(strongest, hardest(towards)) >= MIN_RATIO
        val away = opposite.copy(alpha = MARK_ALPHA)
        val content = title.readableOn(Hct.fromInt(hardest(if (hasRoom) towards else away).toArgb()).tone, isTextLight)
        return MarkedRow(container = if (hasRoom) content.copy(alpha = MARK_ALPHA) else away, content = content)
    }

    /** A thin line at the top of the player's background: the title color, lighter or darker where it couldn't be seen well. */
    fun line(): Color {
        val prefersLight = title.luminance() > background.luminance()
        val hasRoom = contrast(if (prefersLight) Color.White else Color.Black, background) >= MIN_RATIO
        return title.readableOn(Hct.fromInt(background.toArgb()).tone, isLight = if (hasRoom) prefersLight else !prefersLight)
    }

    /** The player's background at the top and at the bottom. */
    private val grounds get() = listOf(background, Color.Black.copy(alpha = BACKGROUND_SHADE).compositeOver(background))

    /**
     * Cards that scroll over the player's background, and blocks a level deeper in them. As that gets darker towards
     * the bottom, they let it through, and are the same step away from it everywhere. Like [markedRow] they go
     * towards the color of the text, or the other way where it could then not be read; on a color neither light
     * nor dark that may take more than the usual step, and if far more, the other text color.
     */
    fun cards(): CardColors {
        val prefersLight = title.luminance() > background.luminance()
        /**
         * The least of white or black that lets white or black text be read everywhere, with [step] tones between
         * what lies on each other, or null if [most] isn't enough.
         */
        fun fit(isTextLight: Boolean, isMarkLight: Boolean, most: Int, step: Double = LEVEL_STEP): CardColors? {
            val strongest = if (isTextLight) Color.White else Color.Black
            for (percent in CARD_PERCENT..most step 2) {
                val mark = (if (isMarkLight) Color.White else Color.Black).copy(alpha = percent / 100f)
                val layers = grounds.map { ground -> mark.compositeOver(ground).let { listOf(ground, it, mark.compositeOver(it)) } }
                val hardest = layers.flatMap { it.drop(1) }.minBy { contrast(strongest, it) }
                if (contrast(strongest, hardest) < MIN_RATIO) continue
                val steps = layers.flatMap { of -> of.map { Hct.fromInt(it.toArgb()).tone }.zipWithNext { a, b -> abs(b - a) } }
                if (steps.min() < step) continue
                val tone = Hct.fromInt(hardest.toArgb()).tone
                val content = title.readableOn(tone, isTextLight)
                return CardColors(mark, content, content.copy(alpha = 0.72f).compositeOver(hardest).readableOn(tone, isTextLight))
            }
            return null
        }
        return fit(prefersLight, isMarkLight = prefersLight, most = CARD_PERCENT)
            ?: fit(prefersLight, isMarkLight = !prefersLight, most = 3 * CARD_PERCENT)
            ?: fit(!prefersLight, isMarkLight = !prefersLight, most = CARD_PERCENT)
            ?: fit(!prefersLight, isMarkLight = prefersLight, most = 100)
            // All white or all black, if need be.
            ?: checkNotNull(fit(!prefersLight, isMarkLight = prefersLight, most = 100, step = 0.0))
    }
}

/**
 * The colors of cards: see [PlayerPalette.cards]. The [container] is translucent, and lies on itself for a block in a
 * card. [content] and the quieter [muted] can be read on both.
 */
@Immutable
data class CardColors(val container: Color, val content: Color, val muted: Color)

/** The colors of a marked row: see [PlayerPalette.markedRow]. The [container] is translucent. */
@Immutable
data class MarkedRow(val container: Color, val content: Color)

/** How much of its color a marked row has. */
private const val MARK_ALPHA = 0.2f

/** How much white or black a card adds to what it lies on, unless it takes more. */
private const val CARD_PERCENT = 10

/** How much black lies over the player's background at the bottom; none at the top. */
internal const val BACKGROUND_SHADE = 0.22f

/** How far a container is from the one before it, in tones (0 is black, 100 is white). */
private const val LEVEL_STEP = 3.0

/** How far from the surface something selected in a container is. */
private const val SELECTED_STEP = 20.0

/**
 * The shades of [surface] for what lies on it. They get closer to the text's color, as in Material's schemes,
 * unless that would leave too little contrast (on a color neither light nor dark): then they go the other way.
 */
private class SurfaceLevels(surface: Color, prefersLight: Boolean) {
    private val color = Hct.fromInt(surface.toArgb())

    /** Text is lighter than all levels, else darker. */
    val isTextLight = Contrast.ratioOfTones(if (prefersLight) 100.0 else 0.0, color.tone).let { ratio ->
        if (ratio >= MIN_RATIO) prefersLight else !prefersLight
    }
    private val direction: Int
    private val worst: Double

    init {
        val towards = if (isTextLight) 1 else -1
        val far = (color.tone + towards * SELECTED_STEP).coerceIn(0.0, 100.0)
        val hasRoom = Contrast.ratioOfTones(if (isTextLight) 100.0 else 0.0, far) >= MIN_RATIO
        direction = if (hasRoom) towards else -towards
        worst = if (hasRoom) far else color.tone
    }

    /** The color [step] tones away from the surface. */
    fun at(step: Double): Color = Color(color.withTone(color.tone + direction * step).toInt())

    /** [text], or the closest shade of it that can be read on the surface and on all levels. */
    fun readable(text: Color): Color = text.readableOn(worst, isTextLight)
}

/** This color, or the closest lighter ([isLight]) or darker shade of it that can be read on something of this [tone]. */
private fun Color.readableOn(tone: Double, isLight: Boolean): Color {
    val hct = Hct.fromInt(toArgb())
    val limit = if (isLight) Contrast.lighterUnsafe(tone, MIN_RATIO) else Contrast.darkerUnsafe(tone, MIN_RATIO)
    val isReadable = if (isLight) hct.tone >= limit else hct.tone <= limit
    return if (isReadable) this else Color(hct.withTone(limit).toInt())
}

/** A little more than the 4.5:1 of WCAG, as colors are rounded. */
private const val MIN_RATIO = 4.55

/** WCAG contrast ratio between two opaque colors. */
private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

@Composable
fun animatedPlayerPalette(colors: PlayerColors, fallbackBackground: Color): PlayerPalette {
    val scheme = MaterialTheme.colorScheme
    val target = PlayerPalette(
        background = colors.background?.let(::Color) ?: fallbackBackground,
        title = colors.title?.let(::Color) ?: scheme.onSurface,
        lyrics = colors.lyrics?.let(::Color) ?: scheme.onSurfaceVariant,
    )
    val background by animateColorAsState(target.background, SongFade, label = "bg")
    val title by animateColorAsState(target.title, SongFade, label = "title")
    val lyrics by animateColorAsState(target.lyrics, SongFade, label = "lyrics")
    return PlayerPalette(background, title, lyrics, target)
}

/**
 * [PlayerPalette.cards], fading along with the [palette]: from those of one song straight to those of the next. Worked
 * out from the colors on the way, they would switch between lighter and darker, and back.
 */
@Composable
internal fun animatedCardColors(palette: PlayerPalette): CardColors {
    val target = remember(palette.settled) { palette.settled.cards() }
    val container by animateColorAsState(target.container, SongFade, label = "card")
    val content by animateColorAsState(target.content, SongFade, label = "card text")
    val muted by animateColorAsState(target.muted, SongFade, label = "card secondary text")
    return CardColors(container, content, muted)
}

/** [PlayerPalette.line], fading along with the [palette] in the same way. */
@Composable
internal fun animatedLineColor(palette: PlayerPalette): State<Color> =
    animateColorAsState(remember(palette.settled) { palette.settled.line() }, SongFade, label = "line")

/** From one song's colors to the next one's. */
private val SongFade = tween<Color>(durationMillis = 600)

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
