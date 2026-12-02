package io.github.linnnnnn42.tagtunesa.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeTonalSpot
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.domain.SongTheme

/** Brand blue of the original app. */
val Brand = Color(0xFF00B2FF)

/** Highlight color for the song that is playing. */
val BrandDeep = Color(0xFF0080FF)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0091D1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9E6FF),
    onPrimaryContainer = Color(0xFF001E2F),
    secondary = Color(0xFF50606E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E5F5),
    onSecondaryContainer = Color(0xFF0C1D29),
    tertiary = Color(0xFF64597B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEADDFF),
    onTertiaryContainer = Color(0xFF201634),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFCFCFF),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFCFCFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFDDE3EA),
    onSurfaceVariant = Color(0xFF5B6168),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F8FC),
    surfaceContainer = Color(0xFFEDF7FD),
    surfaceContainerHigh = Color(0xFFDEF3FD),
    surfaceContainerHighest = Color(0xFFCDF0FD),
    outline = Color(0xFF72787E),
    outlineVariant = Color(0xFFC1C7CE),
    inverseSurface = Color(0xFF2E3133),
    inverseOnSurface = Color(0xFFF0F0F3),
    inversePrimary = Color(0xFF8BCEFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8BCEFF),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF004C6E),
    onPrimaryContainer = Color(0xFFC9E6FF),
    secondary = Color(0xFFB7C9D9),
    onSecondary = Color(0xFF22323F),
    secondaryContainer = Color(0xFF384956),
    onSecondaryContainer = Color(0xFFD3E5F5),
    tertiary = Color(0xFFCFC0E8),
    onTertiary = Color(0xFF362B4A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111416),
    onBackground = Color(0xFFE2E2E5),
    surface = Color(0xFF111416),
    onSurface = Color(0xFFE2E2E5),
    surfaceVariant = Color(0xFF41474D),
    onSurfaceVariant = Color(0xFFC1C7CE),
    surfaceContainerLowest = Color(0xFF0C0F11),
    surfaceContainerLow = Color(0xFF191C1F),
    surfaceContainer = Color(0xFF1D2023),
    surfaceContainerHigh = Color(0xFF082431),
    surfaceContainerHighest = Color(0xFF0D2F3F),
    outline = Color(0xFF8B9198),
    outlineVariant = Color(0xFF41474D),
    inverseSurface = Color(0xFFE2E2E5),
    inverseOnSurface = Color(0xFF2E3133),
    inversePrimary = Color(0xFF00658F),
)

private val AppTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, fontSize = 34.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Bold),
    )
}

@Composable
fun TagTunesTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}

/**
 * The color scheme made from [seed] (ARGB) with Material's tonal-spot palette. The app's own
 * blue keeps its hand-tuned scheme.
 */
fun seededColorScheme(seed: Int, dark: Boolean): ColorScheme {
    if (seed == ThemePreset.Blue.seed.toInt()) return if (dark) DarkColors else LightColors
    return SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0).toColorScheme(dark)
}

/**
 * The color scheme for a song's color (the player's accent): Material's fidelity scheme, made for
 * content-based colors, keeps the seed's own chroma, and its primary container is the seed itself.
 * In dark mode its primary would be washed out to tone 90; tone 80 of the same palette is close to
 * the player's text on its dark background (gold on black stays gold on black).
 */
fun songColorScheme(seed: Int, dark: Boolean): ColorScheme {
    // A pale seed (a pastel pink background) keeps its hue and lightness but gets about the
    // chroma tonal spot would give it; a vivid one (gold) stays as it is.
    val source = Hct.fromInt(seed).let { if (it.chroma < SONG_MIN_CHROMA) Hct.from(it.hue, SONG_MIN_CHROMA, it.tone) else it }
    val scheme = SchemeFidelity(source, dark, 0.0)
    val colors = scheme.toColorScheme(dark)
    if (!dark) return colors
    val primary = Color(scheme.primaryPalette.tone(80))
    return colors.copy(primary = primary, onPrimary = Color(scheme.primaryPalette.tone(20)), surfaceTint = primary)
}

/** The color scheme for a song's theme: vivid, a faint tint, or grey. */
fun SongTheme.colorScheme(dark: Boolean): ColorScheme = when (this) {
    is SongTheme.Vivid -> if (faithful) songColorScheme(seed, dark) else seededColorScheme(seed, dark)
    is SongTheme.Tint -> tintScheme(Hct.fromInt(seed), dark).toColorScheme(dark)
    SongTheme.Grey -> SchemeMonochrome(Hct.fromInt(GREY), dark, 0.0).toColorScheme(dark)
}

private const val GREY = 0xFF808080.toInt()

/**
 * Material's neutral scheme for a faint tint, so paper beige stays paper beige in the accents,
 * but with the backgrounds and cards tinted as much as tonal spot tints them: the neutral scheme
 * alone leaves them nearly white, much paler than a song with a vivid color.
 */
private fun tintScheme(source: Hct, dark: Boolean): DynamicScheme {
    val neutral = SchemeNeutral(source, dark, 0.0)
    return DynamicScheme(
        sourceColorHct = source,
        variant = neutral.variant,
        isDark = dark,
        contrastLevel = 0.0,
        primaryPalette = neutral.primaryPalette,
        secondaryPalette = neutral.secondaryPalette,
        tertiaryPalette = neutral.tertiaryPalette,
        neutralPalette = TonalPalette.fromHueAndChroma(source.hue, TINT_SURFACE_CHROMA),
        neutralVariantPalette = TonalPalette.fromHueAndChroma(source.hue, TINT_SURFACE_CHROMA + 2.0),
        platform = neutral.platform,
        specVersion = neutral.specVersion,
        errorPalette = neutral.errorPalette,
    )
}

/** Tonal spot's chroma for backgrounds and cards (and 2 more for their variants). */
private const val TINT_SURFACE_CHROMA = 6.0

private fun DynamicScheme.toColorScheme(dark: Boolean): ColorScheme {
    val s = this
    // Start from the matching baseline, so any role not set here still fits light or dark.
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(s.primary),
        onPrimary = Color(s.onPrimary),
        primaryContainer = Color(s.primaryContainer),
        onPrimaryContainer = Color(s.onPrimaryContainer),
        inversePrimary = Color(s.inversePrimary),
        secondary = Color(s.secondary),
        onSecondary = Color(s.onSecondary),
        secondaryContainer = Color(s.secondaryContainer),
        onSecondaryContainer = Color(s.onSecondaryContainer),
        tertiary = Color(s.tertiary),
        onTertiary = Color(s.onTertiary),
        tertiaryContainer = Color(s.tertiaryContainer),
        onTertiaryContainer = Color(s.onTertiaryContainer),
        background = Color(s.background),
        onBackground = Color(s.onBackground),
        surface = Color(s.surface),
        onSurface = Color(s.onSurface),
        surfaceVariant = Color(s.surfaceVariant),
        onSurfaceVariant = Color(s.onSurfaceVariant),
        surfaceTint = Color(s.surfaceTint),
        inverseSurface = Color(s.inverseSurface),
        inverseOnSurface = Color(s.inverseOnSurface),
        error = Color(s.error),
        onError = Color(s.onError),
        errorContainer = Color(s.errorContainer),
        onErrorContainer = Color(s.onErrorContainer),
        outline = Color(s.outline),
        outlineVariant = Color(s.outlineVariant),
        scrim = Color(s.scrim),
        surfaceBright = Color(s.surfaceBright),
        surfaceContainer = Color(s.surfaceContainer),
        surfaceContainerHigh = Color(s.surfaceContainerHigh),
        surfaceContainerHighest = Color(s.surfaceContainerHighest),
        surfaceContainerLow = Color(s.surfaceContainerLow),
        surfaceContainerLowest = Color(s.surfaceContainerLowest),
        surfaceDim = Color(s.surfaceDim),
    )
}

/** [target] with every color easing toward its new value, so a change of theme color glides. */
@Composable
fun animateColorScheme(target: ColorScheme): ColorScheme {
    @Composable
    fun Color.animated(): Color = animateColorAsState(this, tween(SCHEME_FADE_MS), label = "scheme").value
    return target.copy(
        primary = target.primary.animated(),
        onPrimary = target.onPrimary.animated(),
        primaryContainer = target.primaryContainer.animated(),
        onPrimaryContainer = target.onPrimaryContainer.animated(),
        inversePrimary = target.inversePrimary.animated(),
        secondary = target.secondary.animated(),
        onSecondary = target.onSecondary.animated(),
        secondaryContainer = target.secondaryContainer.animated(),
        onSecondaryContainer = target.onSecondaryContainer.animated(),
        tertiary = target.tertiary.animated(),
        onTertiary = target.onTertiary.animated(),
        tertiaryContainer = target.tertiaryContainer.animated(),
        onTertiaryContainer = target.onTertiaryContainer.animated(),
        background = target.background.animated(),
        onBackground = target.onBackground.animated(),
        surface = target.surface.animated(),
        onSurface = target.onSurface.animated(),
        surfaceVariant = target.surfaceVariant.animated(),
        onSurfaceVariant = target.onSurfaceVariant.animated(),
        surfaceTint = target.surfaceTint.animated(),
        inverseSurface = target.inverseSurface.animated(),
        inverseOnSurface = target.inverseOnSurface.animated(),
        outline = target.outline.animated(),
        outlineVariant = target.outlineVariant.animated(),
        surfaceBright = target.surfaceBright.animated(),
        surfaceDim = target.surfaceDim.animated(),
        surfaceContainer = target.surfaceContainer.animated(),
        surfaceContainerHigh = target.surfaceContainerHigh.animated(),
        surfaceContainerHighest = target.surfaceContainerHighest.animated(),
        surfaceContainerLow = target.surfaceContainerLow.animated(),
        surfaceContainerLowest = target.surfaceContainerLowest.animated(),
    )
}

private const val SCHEME_FADE_MS = 600

/** The least chroma a song's seed is given (tonal spot uses 36 for its primary). */
private const val SONG_MIN_CHROMA = 32.0
