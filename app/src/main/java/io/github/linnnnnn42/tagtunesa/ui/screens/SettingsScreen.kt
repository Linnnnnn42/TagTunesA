package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.PlainProgressBar
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.domain.FolderNode
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import io.github.linnnnnn42.tagtunesa.data.PresetView
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.data.ZenStartPage
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager

/** The pages of the settings: the main one, and those opened from their [parent], where back leads. */
private enum class SettingsPage(val parent: SettingsPage?) {
    Main(null),
    Library(Main),
    Duplicates(Main),
    ArtistNames(Main),
    Appearance(Main),
    Playback(Main),

    /** The ring in the player that shows how far Zen mode is. */
    ZenRing(Playback),
    Ai(Main),
    AiPrompts(Ai),

    /** One prompt's editor. */
    AiPrompt(AiPrompts),
    Plugins(Main),

    /** One of the [Plugins]. */
    Plugin(Plugins),
    PluginSources(Plugins),

    /** Matching many songs with the help of the [Plugins]. */
    Matching(Plugins),

    /** The playlists imported with the help of the [Plugins]. */
    Playlists(Plugins),

    /** What importing or updating one would change. */
    PlaylistPreview(Playlists),
    Backup(Main),
    Libraries(Main),

    /** The license of one of the [Libraries]. */
    LibraryLicense(Libraries);

    /** How many steps down from [Main]. */
    val depth: Int = if (parent == null) 0 else parent.depth + 1

    val isAboutPlugins: Boolean get() = this == Plugins || parent == Plugins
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
    onZenStartPage: (ZenStartPage) -> Unit,
    onZenRing: (ZenRingStyle) -> Unit,
    onPresetView: (PresetView) -> Unit,
    onResetSettings: () -> Unit,
    aiActions: AiSettingsActions,
    /** The line under the entry of [duplicatesPage]. */
    duplicatesSummary: String,
    duplicatesPage: @Composable () -> Unit,
    artistNamesPage: @Composable () -> Unit,
    backupPage: @Composable () -> Unit,
    plugins: PluginManager,
    onPluginsHttpsOnly: (Boolean) -> Unit,
    /** Given what leads to the plugins page. */
    matchPage: @Composable (onOpenPlugins: () -> Unit) -> Unit,
    /** Given what leads to the preview and to the plugins page. */
    playlistsPage: @Composable (onOpenPreview: () -> Unit, onOpenPlugins: () -> Unit) -> Unit,
    /** Given what leads back, once there is nothing more to confirm. */
    playlistPreviewPage: @Composable (onDone: () -> Unit) -> Unit,
    /** The plugins page is to be shown, which [onPluginsShown] tells of. */
    showsPlugins: Boolean,
    onPluginsShown: () -> Unit,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(if (showsPlugins) SettingsPage.Plugins else SettingsPage.Main) }
    LaunchedEffect(showsPlugins) {
        if (showsPlugins) {
            page = SettingsPage.Plugins
            onPluginsShown()
        }
    }
    // Kept here, as the main page leaves the screen while another one is open.
    val mainScroll = rememberScrollState()
    var openPrompt by rememberSaveable { mutableStateOf(AiPromptId.SongTags) }
    /** The library whose license is open, by its place in [libraries]. */
    var openLibrary by rememberSaveable { mutableIntStateOf(0) }
    // The list keeps its place while a license is open, and starts at the top when opened anew.
    var librariesScroll by rememberSaveable(stateSaver = ScrollState.Saver) { mutableStateOf(ScrollState(0)) }
    /** The plugin whose page is open, by its id. */
    var openPlugin by rememberSaveable { mutableStateOf("") }
    // As with the libraries.
    var pluginsScroll by rememberSaveable(stateSaver = LazyListState.Saver) { mutableStateOf(LazyListState()) }
    // Zen mode's ring as it is being changed on its page, ahead of the settings; null for as it is kept.
    val zenRingDraft = remember { mutableStateOf<ZenRingStyle?>(null) }
    val savedZenRing = rememberUpdatedState(settings.zenRing)
    val zenRing = remember { { zenRingDraft.value ?: savedZenRing.value } }
    // The prompt editor has unsaved changes: leaving it asks first.
    var promptDirty by remember { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = {
        val parent = page.parent
        when {
            parent == null -> onBack()
            page == SettingsPage.AiPrompt && promptDirty -> confirmDiscard = true
            else -> page = parent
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

    // Outside of the pages, two of which are there while one gives way to another.
    if (page.isAboutPlugins) PluginDialogs(plugins)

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
                        SettingsPage.ArtistNames -> R.string.artist_names
                        SettingsPage.Appearance -> R.string.settings_appearance
                        SettingsPage.Playback -> R.string.settings_playback
                        SettingsPage.ZenRing -> R.string.zen_ring
                        SettingsPage.Backup -> R.string.backup
                        SettingsPage.Ai -> R.string.settings_ai
                        SettingsPage.AiPrompts -> R.string.ai_prompts
                        SettingsPage.AiPrompt -> openPrompt.title
                        SettingsPage.Plugins -> R.string.plugins
                        SettingsPage.Plugin -> R.string.plugin_details
                        SettingsPage.PluginSources -> R.string.plugins_sources
                        SettingsPage.Matching -> R.string.match_songs
                        SettingsPage.Playlists -> R.string.playlists
                        SettingsPage.PlaylistPreview -> R.string.playlist_preview
                        SettingsPage.Libraries -> R.string.about_libraries
                        SettingsPage.LibraryLicense -> R.string.about_license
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
        if (shown == SettingsPage.ArtistNames) {
            artistNamesPage()
            return@AnimatedContent
        }
        if (shown == SettingsPage.Plugins) {
            PluginsPage(
                plugins = plugins,
                httpsOnly = settings.pluginsHttpsOnly,
                onHttpsOnly = onPluginsHttpsOnly,
                listState = pluginsScroll,
                onOpen = {
                    openPlugin = it
                    page = SettingsPage.Plugin
                },
                onOpenSources = { page = SettingsPage.PluginSources },
                onOpenMatching = { page = SettingsPage.Matching },
                onOpenPlaylists = { page = SettingsPage.Playlists },
            )
            return@AnimatedContent
        }
        if (shown == SettingsPage.Matching) {
            matchPage { page = SettingsPage.Plugins }
            return@AnimatedContent
        }
        if (shown == SettingsPage.Playlists) {
            playlistsPage({ page = SettingsPage.PlaylistPreview }, { page = SettingsPage.Plugins })
            return@AnimatedContent
        }
        if (shown == SettingsPage.PlaylistPreview) {
            // It may tell while it is leaving already.
            playlistPreviewPage { if (page == SettingsPage.PlaylistPreview) page = SettingsPage.Playlists }
            return@AnimatedContent
        }
        if (shown == SettingsPage.LibraryLicense) {
            LibraryLicensePage(libraries[openLibrary.coerceIn(libraries.indices)])
            return@AnimatedContent
        }
        if (shown != SettingsPage.Main) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Above the keyboard, for the prompt editor's text fields and its Save.
                    .imePadding()
                    .verticalScroll(if (shown == SettingsPage.Libraries) librariesScroll else rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when (shown) {
                    SettingsPage.Library -> LibraryScopePage(settings, folderTree, onLibraryScope, onLibraryFolders)
                    SettingsPage.Appearance -> AppearancePage(
                        settings = settings,
                        onThemeMode = onThemeMode,
                        onThemeColorSource = onThemeColorSource,
                        onThemePreset = onThemePreset,
                        onSongThemeStyle = onSongThemeStyle,
                        onPresetView = onPresetView,
                    )
                    SettingsPage.Playback -> PlaybackPage(
                        settings = settings,
                        onMiniLyricsMode = onMiniLyricsMode,
                        onMiniLyricsWordByWord = onMiniLyricsWordByWord,
                        onLyricsWordByWord = onLyricsWordByWord,
                        onLineLyricsWordByWord = onLineLyricsWordByWord,
                        onLyricsPronunciation = onLyricsPronunciation,
                        onStatusBarLyrics = onStatusBarLyrics,
                        onRoundedNotificationIcons = onRoundedNotificationIcons,
                        onLocateFallback = onLocateFallback,
                        onZenStartPage = onZenStartPage,
                        onOpenZenRing = {
                            zenRingDraft.value = null
                            page = SettingsPage.ZenRing
                        },
                    )
                    SettingsPage.ZenRing -> ZenRingPage(
                        style = zenRing,
                        onChange = { zenRingDraft.value = it },
                        onChanged = { onZenRing(zenRing()) },
                    )
                    SettingsPage.Backup -> backupPage()
                    SettingsPage.Plugin -> PluginPage(plugins, openPlugin, onGone = { page = SettingsPage.Plugins })
                    SettingsPage.PluginSources -> PluginSourcesPage(plugins)
                    SettingsPage.Libraries -> LibrariesPage(
                        onOpen = {
                            openLibrary = it
                            page = SettingsPage.LibraryLicense
                        },
                    )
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
                .verticalScroll(mainScroll)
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
                SettingsRow(
                    icon = Icons.Rounded.Groups,
                    title = stringResource(R.string.artist_names_entry),
                    subtitle = stringResource(R.string.artist_names_entry_desc),
                    modifier = Modifier.clickable { page = SettingsPage.ArtistNames },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
            }

            SettingsSection(stringResource(R.string.settings_personalization)) {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_appearance),
                    subtitle = appearanceSummary(),
                    modifier = Modifier.clickable { page = SettingsPage.Appearance },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
                SettingsRow(
                    icon = Icons.Rounded.Lyrics,
                    title = stringResource(R.string.settings_playback),
                    subtitle = stringResource(R.string.settings_playback_desc),
                    modifier = Modifier.clickable { page = SettingsPage.Playback },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
            }

            AiSettingsEntry(settings.ai, onOpen = { page = SettingsPage.Ai })

            SettingsSection(stringResource(R.string.plugins)) {
                SettingsRow(
                    icon = Icons.Rounded.Extension,
                    title = stringResource(R.string.plugins),
                    subtitle = pluginsSummary(plugins.state.collectAsStateWithLifecycle().value),
                    modifier = Modifier.clickable {
                        pluginsScroll = LazyListState()
                        page = SettingsPage.Plugins
                    },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
            }

            SettingsSection(stringResource(R.string.settings_data)) {
                SettingsRow(
                    icon = Icons.Rounded.SettingsBackupRestore,
                    title = stringResource(R.string.backup_entry),
                    subtitle = stringResource(R.string.backup_entry_desc),
                    modifier = Modifier.clickable { page = SettingsPage.Backup },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                )
                SettingsRow(
                    icon = Icons.Rounded.RestartAlt,
                    title = stringResource(R.string.settings_reset),
                    subtitle = stringResource(R.string.settings_reset_desc),
                    modifier = Modifier.clickable { confirmReset = true },
                )
            }

            AboutSection(
                onOpenLibraries = {
                    librariesScroll = ScrollState(0)
                    page = SettingsPage.Libraries
                },
            )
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
    // Over the whole screen, and not moving with the pages.
    ZenRingPreview(visible = page == SettingsPage.ZenRing, style = zenRing)
    }
}

@Composable
internal fun SettingsSection(title: String?, content: @Composable () -> Unit) {
    Column {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector?,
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
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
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
internal fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
    )
}
