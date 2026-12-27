package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.PlainProgressBar
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding
import io.github.linnnnnn42.tagtunesa.ui.theme.seededColorScheme
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.playback.FlymeTicker
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.domain.FolderNode
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import io.github.linnnnnn42.tagtunesa.data.PresetView
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.automirrored.rounded.ViewList
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId

/** The pages of the settings: the main one and those opened from it, [depth] steps down. */
private enum class SettingsPage(val depth: Int) {
    Main(0),
    Library(1),
    Duplicates(1),
    Backup(1),
    Ai(1),

    /** The AI's prompts, opened from [Ai]. */
    AiPrompts(2),

    /** One prompt's editor, opened from [AiPrompts]. */
    AiPrompt(3),
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    songCount: Int,
    scanState: ScanState,
    onBack: () -> Unit,
    folderTree: List<FolderNode>,
    onLibraryScope: (LibraryScope) -> Unit,
    onLibraryFolders: (Set<String>) -> Unit,
    onRescan: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onThemeColorSource: (ThemeColorSource) -> Unit,
    onThemePreset: (ThemePreset) -> Unit,
    onSongThemeStyle: (SongThemeStyle) -> Unit,
    onMiniLyricsMode: (MiniLyricsMode) -> Unit,
    onMiniLyricsWordByWord: (Boolean) -> Unit,
    onLyricsWordByWord: (Boolean) -> Unit,
    onLineLyricsWordByWord: (Boolean) -> Unit,
    onLyricsPronunciation: (Boolean) -> Unit,
    onStatusBarLyrics: (Boolean) -> Unit,
    onRoundedNotificationIcons: (Boolean) -> Unit,
    onLocateFallback: (LocateFallback) -> Unit,
    onPresetView: (PresetView) -> Unit,
    onResetSettings: () -> Unit,
    aiActions: AiSettingsActions,
    /** The line under the entry of [duplicatesPage]. */
    duplicatesSummary: String,
    duplicatesPage: @Composable () -> Unit,
    backupPage: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    // The library scope and the AI helper's settings are pages of their own, opened from the main one.
    var page by rememberSaveable { mutableStateOf(SettingsPage.Main) }
    var openPrompt by rememberSaveable { mutableStateOf(AiPromptId.SongTags) }
    // The prompt editor has unsaved changes: leaving it asks first.
    var promptDirty by remember { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = {
        when (page) {
            SettingsPage.Main -> onBack()
            SettingsPage.Library, SettingsPage.Duplicates, SettingsPage.Backup, SettingsPage.Ai -> page = SettingsPage.Main
            SettingsPage.AiPrompts -> page = SettingsPage.Ai
            SettingsPage.AiPrompt -> if (promptDirty) confirmDiscard = true else page = SettingsPage.AiPrompts
        }
    }
    BackHandler(onBack = back)
    if (confirmDiscard) {
        ConfirmDialog(
            icon = Icons.Rounded.EditNote,
            title = stringResource(R.string.ai_prompt_discard_title),
            text = stringResource(R.string.ai_prompt_discard_text),
            confirmLabel = stringResource(R.string.ai_prompt_discard),
            onConfirm = {
                promptDirty = false
                page = SettingsPage.AiPrompts
            },
            onDismiss = { confirmDiscard = false },
            destructive = true,
        )
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .steadyStatusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
            }
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(
                    when (page) {
                        SettingsPage.Main -> R.string.settings
                        SettingsPage.Library -> R.string.library_scope
                        SettingsPage.Duplicates -> R.string.duplicates
                        SettingsPage.Backup -> R.string.backup
                        SettingsPage.Ai -> R.string.settings_ai
                        SettingsPage.AiPrompts -> R.string.ai_prompts
                        SettingsPage.AiPrompt -> openPrompt.title
                    },
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                // Deeper pages come in from the right, like the tags page of the player.
                val forward = targetState.depth > initialState.depth
                (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
            },
            label = "settings page",
        ) { shown ->
        if (shown == SettingsPage.Duplicates) {
            // A long list with a bar under it: it scrolls by itself.
            duplicatesPage()
            return@AnimatedContent
        }
        if (shown != SettingsPage.Main) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Above the keyboard, for the prompt editor's text fields and its Save.
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when (shown) {
                    SettingsPage.Library -> LibraryScopePage(settings, folderTree, onLibraryScope, onLibraryFolders)
                    SettingsPage.Backup -> backupPage()
                    SettingsPage.AiPrompts -> AiPromptsPage(settings.ai.prompts, aiActions) {
                        openPrompt = it
                        page = SettingsPage.AiPrompt
                    }
                    SettingsPage.AiPrompt -> AiPromptEditor(openPrompt, settings.ai.prompts, settings.ai.mixCount, aiActions) {
                        promptDirty = it
                    }
                    else -> AiSettingsPage(settings.ai, aiActions) { page = SettingsPage.AiPrompts }
                }
                Spacer(Modifier.padding(bottom = 16.dp))
            }
            return@AnimatedContent
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingsSection(stringResource(R.string.settings_library)) {
                SettingsRow(
                    icon = Icons.Rounded.Folder,
                    title = stringResource(R.string.library_scope_entry),
                    subtitle = libraryScopeSummary(settings, folderTree),
                    modifier = Modifier.clickable { page = SettingsPage.Library },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
                val scanning = scanState as? ScanState.Scanning
                SettingsRow(
                    icon = Icons.Rounded.Refresh,
                    title = stringResource(R.string.songs_rescan),
                    subtitle = if (scanning != null && scanning.total > 0) {
                        stringResource(R.string.splash_scanning, scanning.done, scanning.total)
                    } else {
                        pluralStringResource(R.plurals.songs_count, songCount, songCount)
                    },
                    modifier = Modifier.clickable(enabled = scanning == null, onClick = onRescan),
                )
                if (scanning != null && scanning.total > 0) {
                    PlainProgressBar(
                        progress = { scanning.done.toFloat() / scanning.total },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                SettingsRow(
                    icon = Icons.Rounded.FileCopy,
                    title = stringResource(R.string.duplicates_entry),
                    subtitle = duplicatesSummary,
                    modifier = Modifier.clickable { page = SettingsPage.Duplicates },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
            }

            SettingsSection(stringResource(R.string.settings_appearance)) {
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

            AiSettingsEntry(settings.ai, onOpen = { page = SettingsPage.Ai })

            SettingsSection(stringResource(R.string.settings_data)) {
                SettingsRow(
                    icon = Icons.Rounded.SettingsBackupRestore,
                    title = stringResource(R.string.backup_entry),
                    subtitle = stringResource(R.string.backup_entry_desc),
                    modifier = Modifier.clickable { page = SettingsPage.Backup },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
            }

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

            AboutSection(onReset = { confirmReset = true })
            if (confirmReset) {
                ConfirmDialog(
                    icon = Icons.Rounded.RestartAlt,
                    title = stringResource(R.string.settings_reset_confirm_title),
                    text = stringResource(R.string.settings_reset_confirm_text),
                    confirmLabel = stringResource(R.string.settings_reset_confirm),
                    onConfirm = onResetSettings,
                    onDismiss = { confirmReset = false },
                    destructive = true,
                )
            }
            Spacer(Modifier.padding(bottom = 16.dp))
        }
        }
    }
    }
}

@Composable
internal fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** A small heading for a group of options inside a section. */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
    )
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
