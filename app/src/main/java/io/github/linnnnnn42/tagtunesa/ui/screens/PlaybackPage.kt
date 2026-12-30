package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.data.ZenStartPage
import io.github.linnnnnn42.tagtunesa.playback.FlymeTicker

/** What shows while music plays: the player's lyrics, what Zen mode opens and its ring, the floating player and the notification; and going on in the background. */
@Composable
internal fun PlaybackPage(
    settings: AppSettings,
    onMiniLyricsMode: (MiniLyricsMode) -> Unit,
    onMiniLyricsWordByWord: (Boolean) -> Unit,
    onLyricsWordByWord: (Boolean) -> Unit,
    onLineLyricsWordByWord: (Boolean) -> Unit,
    onLyricsPronunciation: (Boolean) -> Unit,
    onStatusBarLyrics: (Boolean) -> Unit,
    onRoundedNotificationIcons: (Boolean) -> Unit,
    onLocateFallback: (LocateFallback) -> Unit,
    onZenStartPage: (ZenStartPage) -> Unit,
    onOpenZenRing: () -> Unit,
) {
    SettingsSection(stringResource(R.string.settings_player_lyrics)) {
        SettingsRow(
            icon = Icons.Rounded.RecordVoiceOver,
            title = stringResource(R.string.settings_lyrics_pronunciation),
            subtitle = stringResource(R.string.settings_lyrics_pronunciation_desc),
            modifier = Modifier.toggleable(
                value = settings.lyricsPronunciation,
                role = Role.Switch,
                onValueChange = onLyricsPronunciation,
            ),
            trailing = { Switch(checked = settings.lyricsPronunciation, onCheckedChange = null) },
        )
        SettingsRow(
            icon = Icons.Rounded.FormatColorText,
            title = stringResource(R.string.settings_lyrics_word_by_word),
            subtitle = stringResource(R.string.settings_lyrics_word_by_word_desc),
            modifier = Modifier.toggleable(
                value = settings.lyricsWordByWord,
                role = Role.Switch,
                onValueChange = onLyricsWordByWord,
            ),
            trailing = { Switch(checked = settings.lyricsWordByWord, onCheckedChange = null) },
        )
        SettingsRow(
            icon = Icons.AutoMirrored.Rounded.ShortText,
            title = stringResource(R.string.settings_line_lyrics_word_by_word),
            subtitle = stringResource(R.string.settings_line_lyrics_word_by_word_desc),
            modifier = Modifier.toggleable(
                value = settings.lineLyricsWordByWord,
                role = Role.Switch,
                onValueChange = onLineLyricsWordByWord,
            ),
            trailing = { Switch(checked = settings.lineLyricsWordByWord, onCheckedChange = null) },
        )
    }

    SettingsSection(stringResource(R.string.zen_title)) {
        GroupLabel(stringResource(R.string.settings_zen_start_page))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(ZenStartPage.Zen, R.string.zen_start_page_zen, Icons.Rounded.SelfImprovement),
                Triple(ZenStartPage.Player, R.string.zen_start_page_player, Icons.Rounded.PlayCircle),
            ).forEach { (option, label, icon) ->
                SettingsRow(
                    icon = icon,
                    title = stringResource(label),
                    modifier = Modifier.selectable(
                        selected = settings.zenStartPage == option,
                        role = Role.RadioButton,
                        onClick = { onZenStartPage(option) },
                    ),
                    trailing = { RadioButton(selected = settings.zenStartPage == option, onClick = null) },
                )
            }
        }
        SettingsRow(
            icon = Icons.Rounded.DonutLarge,
            title = stringResource(R.string.zen_ring),
            subtitle = zenRingSummary(settings.zenRing),
            modifier = Modifier.clickable(onClick = onOpenZenRing),
            trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
        )
    }

    SettingsSection(stringResource(R.string.settings_mini_player)) {
        GroupLabel(stringResource(R.string.settings_mini_player_lyrics))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(MiniLyricsMode.Original, R.string.mini_lyrics_original, Icons.Rounded.Lyrics),
                Triple(MiniLyricsMode.Translation, R.string.mini_lyrics_translation, Icons.Rounded.Translate),
                Triple(MiniLyricsMode.Both, R.string.mini_lyrics_both, Icons.Rounded.Subtitles),
            ).forEach { (mode, label, icon) ->
                SettingsRow(
                    icon = icon,
                    title = stringResource(label),
                    modifier = Modifier.selectable(
                        selected = settings.miniLyricsMode == mode,
                        role = Role.RadioButton,
                        onClick = { onMiniLyricsMode(mode) },
                    ),
                    trailing = { RadioButton(selected = settings.miniLyricsMode == mode, onClick = null) },
                )
            }
        }
        Text(
            stringResource(R.string.settings_mini_lyrics_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        )
        SettingsRow(
            icon = Icons.Rounded.FormatColorText,
            title = stringResource(R.string.settings_mini_lyrics_word_by_word),
            subtitle = stringResource(R.string.settings_mini_lyrics_word_by_word_desc),
            modifier = Modifier.toggleable(
                value = settings.miniLyricsWordByWord,
                role = Role.Switch,
                onValueChange = onMiniLyricsWordByWord,
            ),
            trailing = { Switch(checked = settings.miniLyricsWordByWord, onCheckedChange = null) },
        )
        GroupLabel(stringResource(R.string.settings_locate_fallback))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(LocateFallback.Songs, R.string.locate_fallback_songs, null),
                Triple(LocateFallback.Ask, R.string.locate_fallback_ask, R.string.locate_fallback_ask_desc),
            ).forEach { (option, label, desc) ->
                SettingsRow(
                    icon = if (option == LocateFallback.Ask) Icons.Rounded.ChatBubble else Icons.Rounded.LibraryMusic,
                    title = stringResource(label),
                    subtitle = desc?.let { stringResource(it) },
                    modifier = Modifier.selectable(
                        selected = settings.locateFallback == option,
                        role = Role.RadioButton,
                        onClick = { onLocateFallback(option) },
                    ),
                    trailing = { RadioButton(selected = settings.locateFallback == option, onClick = null) },
                )
            }
        }
    }

    SettingsSection(stringResource(R.string.settings_notification)) {
        SettingsRow(
            icon = Icons.Rounded.RoundedCorner,
            title = stringResource(R.string.settings_rounded_notification_icons),
            subtitle = stringResource(R.string.settings_rounded_notification_icons_desc),
            modifier = Modifier.toggleable(
                value = settings.roundedNotificationIcons,
                role = Role.Switch,
                onValueChange = onRoundedNotificationIcons,
            ),
            trailing = { Switch(checked = settings.roundedNotificationIcons, onCheckedChange = null) },
        )
        // Only Meizu's Flyme can show lyrics in the status bar.
        if (FlymeTicker.isSupported) {
            SettingsRow(
                icon = Icons.Rounded.MusicNote,
                title = stringResource(R.string.settings_status_bar_lyrics_title),
                subtitle = stringResource(R.string.settings_status_bar_lyrics_desc),
                modifier = Modifier.toggleable(
                    value = settings.statusBarLyrics,
                    role = Role.Switch,
                    onValueChange = onStatusBarLyrics,
                ),
                trailing = { Switch(checked = settings.statusBarLyrics, onCheckedChange = null) },
            )
        }
    }

    SettingsSection(stringResource(R.string.settings_background)) {
        BatteryExemptionRow()
    }
}
