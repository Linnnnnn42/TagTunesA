package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.PresetView
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.ui.theme.seededColorScheme

/** What the entry to [AppearancePage] says is inside: the app language only where its row is there. */
@Composable
internal fun appearanceSummary(): String = stringResource(
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.settings_appearance_desc
    else R.string.settings_appearance_desc_no_language,
)

/** How the app looks: light or dark, its theme color, how presets are shown, and its language. */
@Composable
internal fun AppearancePage(
    settings: AppSettings,
    onThemeMode: (ThemeMode) -> Unit,
    onThemeColorSource: (ThemeColorSource) -> Unit,
    onThemePreset: (ThemePreset) -> Unit,
    onSongThemeStyle: (SongThemeStyle) -> Unit,
    onPresetView: (PresetView) -> Unit,
) {
    val context = LocalContext.current

    SettingsSection(stringResource(R.string.settings_theme_mode)) {
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(ThemeMode.System, R.string.theme_system, Icons.Rounded.BrightnessAuto),
                Triple(ThemeMode.Light, R.string.theme_light, Icons.Rounded.LightMode),
                Triple(ThemeMode.Dark, R.string.theme_dark, Icons.Rounded.DarkMode),
            ).forEach { (mode, label, icon) ->
                SettingsRow(
                    icon = icon,
                    title = stringResource(label),
                    modifier = Modifier.selectable(
                        selected = settings.themeMode == mode,
                        role = Role.RadioButton,
                        onClick = { onThemeMode(mode) },
                    ),
                    trailing = { RadioButton(selected = settings.themeMode == mode, onClick = null) },
                )
            }
        }
    }

    SettingsSection(stringResource(R.string.settings_theme_color)) {
        Column(Modifier.selectableGroup()) {
            buildList {
                add(Triple(ThemeColorSource.Song, R.string.theme_color_song, Icons.Rounded.Album))
                add(Triple(ThemeColorSource.Preset, R.string.theme_color_preset, Icons.Rounded.Palette))
                // Wallpaper colors arrived with Android 12.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Triple(ThemeColorSource.Wallpaper, R.string.theme_color_wallpaper, Icons.Rounded.Wallpaper))
                }
            }.forEach { (source, label, icon) ->
                SettingsRow(
                    icon = icon,
                    title = stringResource(label),
                    modifier = Modifier.selectable(
                        selected = settings.themeColorSource == source,
                        role = Role.RadioButton,
                        onClick = { onThemeColorSource(source) },
                    ),
                    trailing = { RadioButton(selected = settings.themeColorSource == source, onClick = null) },
                )
            }
        }
        if (settings.themeColorSource == ThemeColorSource.Song) {
            GroupLabel(stringResource(R.string.song_theme_style))
            Column(Modifier.selectableGroup()) {
                listOf(
                    Triple(SongThemeStyle.Cover, R.string.song_theme_cover, R.string.song_theme_cover_desc),
                    Triple(SongThemeStyle.Player, R.string.song_theme_player, R.string.song_theme_player_desc),
                ).forEach { (style, label, desc) ->
                    SettingsRow(
                        icon = if (style == SongThemeStyle.Player) Icons.Rounded.Contrast else Icons.Rounded.Gradient,
                        title = stringResource(label),
                        subtitle = stringResource(desc),
                        modifier = Modifier.selectable(
                            selected = settings.songThemeStyle == style,
                            role = Role.RadioButton,
                            onClick = { onSongThemeStyle(style) },
                        ),
                        trailing = { RadioButton(selected = settings.songThemeStyle == style, onClick = null) },
                    )
                }
            }
            GroupLabel(stringResource(R.string.theme_color_fallback_label))
        }
        if (settings.themeColorSource != ThemeColorSource.Wallpaper) {
            PresetSwatches(settings.themePreset, onThemePreset)
            if (settings.themeColorSource == ThemeColorSource.Song) {
                Text(
                    stringResource(R.string.theme_color_song_fallback),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                )
            }
        }
    }

    SettingsSection(stringResource(R.string.settings_presets)) {
        GroupLabel(stringResource(R.string.settings_preset_view))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(PresetView.Cards, R.string.preset_view_cards, R.string.preset_view_cards_desc),
                Triple(PresetView.List, R.string.preset_view_list, R.string.preset_view_list_desc),
            ).forEach { (option, label, desc) ->
                SettingsRow(
                    icon = if (option == PresetView.Cards) Icons.Rounded.ViewCarousel else Icons.AutoMirrored.Rounded.ViewList,
                    title = stringResource(label),
                    subtitle = stringResource(desc),
                    modifier = Modifier.selectable(
                        selected = settings.presetView == option,
                        role = Role.RadioButton,
                        onClick = { onPresetView(option) },
                    ),
                    trailing = { RadioButton(selected = settings.presetView == option, onClick = null) },
                )
            }
        }
    }

    // The system has a language setting for each app since Android 13.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        SettingsSection(stringResource(R.string.settings_language)) {
            SettingsRow(
                icon = Icons.Rounded.Translate,
                title = stringResource(R.string.settings_app_language),
                subtitle = stringResource(R.string.settings_app_language_desc),
                modifier = Modifier.clickable {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APP_LOCALE_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        ),
                    )
                },
            )
        }
    }
}

/** The preset colors as dots showing each one's primary color in the current light or dark mode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetSwatches(selected: ThemePreset, onSelect: (ThemePreset) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val names = stringArrayResource(R.array.theme_preset_names)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ThemePreset.entries.forEach { preset ->
            val scheme = remember(preset, dark) { seededColorScheme(preset.seed.toInt(), dark) }
            val chosen = preset == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(scheme.primary)
                    .then(if (chosen) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(preset) })
                    .semantics { contentDescription = names.getOrElse(preset.ordinal) { preset.name } },
            ) {
                if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.onPrimary)
            }
        }
    }
}
