package io.github.linnnnnn42.tagtunesa.ui

import android.Manifest
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import io.github.linnnnnn42.tagtunesa.ui.theme.seededColorScheme
import io.github.linnnnnn42.tagtunesa.ui.theme.colorScheme
import io.github.linnnnnn42.tagtunesa.domain.ThemeSeed
import io.github.linnnnnn42.tagtunesa.ui.theme.animateColorScheme
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.ui.components.LocalShownArtists
import io.github.linnnnnn42.tagtunesa.ui.components.tagChipSections
import androidx.compose.runtime.rememberCoroutineScope
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerViewModel
import io.github.linnnnnn42.tagtunesa.ui.player.Upright
import io.github.linnnnnn42.tagtunesa.ui.player.animatedPlayerPalette
import io.github.linnnnnn42.tagtunesa.ui.screens.StartupSplash
import io.github.linnnnnn42.tagtunesa.ui.screens.PermissionScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeOut
import kotlinx.coroutines.flow.Flow

private val audioPermission =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun AppRoot(container: AppContainer, openPlayerRequests: Flow<Unit>, openZenRequests: Flow<Unit>) {
    val context = LocalContext.current
    val libraryVm: LibraryViewModel = viewModel { LibraryViewModel(container) }
    val startup by libraryVm.startup.collectAsStateWithLifecycle()

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        libraryVm.onPermissionResult(it)
    }
    LaunchedEffect(Unit) {
        if (hasPermission()) libraryVm.onPermissionResult(true) else permissionLauncher.launch(audioPermission)
    }
    // Coming back from the system settings after granting the permission there.
    LifecycleResumeEffect(startup) {
        if (startup == StartupState.NeedsPermission && hasPermission()) libraryVm.onPermissionResult(true)
        onPauseOrDispose { }
    }

    Box(Modifier.fillMaxSize()) {
        when (startup) {
            StartupState.Ready -> MainScaffold(container, libraryVm, openPlayerRequests, openZenRequests)
            StartupState.NeedsPermission -> PermissionScreen(onRequest = { permissionLauncher.launch(audioPermission) })
            else -> Unit
        }
        // Over the app for at least a second, while the main screen behind it settles, then a quick
        // fade. Once per launch: not again when the activity is recreated.
        var splashTimeUp by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!splashTimeUp) {
                delay(1_000)
                splashTimeUp = true
            }
        }
        AnimatedVisibility(
            visible = startup == StartupState.Checking || !splashTimeUp,
            enter = EnterTransition.None,
            exit = fadeOut(tween(250)),
        ) {
            StartupSplash()
        }
    }
}

/**
 * The app in its theme color: a preset, the playing song's cover or the wallpaper (see
 * [ThemeColorSource]). Changes glide from one scheme to the next.
 */
@Composable
private fun MainScaffold(
    container: AppContainer,
    libraryVm: LibraryViewModel,
    openPlayerRequests: Flow<Unit>,
    openZenRequests: Flow<Unit>,
) {
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(container, libraryVm.songsById) }
    val settings by libraryVm.settings.collectAsStateWithLifecycle()
    val songColors by playerVm.themeColors.collectAsStateWithLifecycle()
    // Light or dark was decided by the theme around us (the app's own, with the user's mode).
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val context = LocalContext.current
    val source = settings.themeColorSource
    val preset = settings.themePreset
    val style = settings.songThemeStyle
    val scheme = remember(source, preset, style, songColors, dark) {
        val song = if (source == ThemeColorSource.Song) {
            ThemeSeed.songTheme(songColors, matchPlayer = style == SongThemeStyle.Player)?.colorScheme(dark)
        } else {
            null
        }
        when {
            source == ThemeColorSource.Wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            song != null -> song
            else -> seededColorScheme(preset.seed.toInt(), dark)
        }
    }
    MaterialTheme(colorScheme = animateColorScheme(scheme), typography = MaterialTheme.typography) {
        val shownArtists by container.shownArtists.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalShownArtists provides shownArtists) {
            MainScaffoldContent(container, libraryVm, openPlayerRequests, openZenRequests)
        }
    }
}

@Composable
private fun MainScaffoldContent(
    container: AppContainer,
    libraryVm: LibraryViewModel,
    openPlayerRequests: Flow<Unit>,
    openZenRequests: Flow<Unit>,
) {
    val vms = rememberAppViewModels(container, libraryVm)

    val tags by vms.tags.orderedTags.collectAsStateWithLifecycle()
    val tagGraph by vms.tags.graph.collectAsStateWithLifecycle()
    // Group tags only organize sub-tags; they can't be attached to songs.
    // Plain tags to put on songs, under the groups they belong to.
    val tagSections = remember(tags, tagGraph) { tagChipSections(tags, tagGraph) }
    val coverColors by vms.player.colors.collectAsStateWithLifecycle()

    val nav = rememberAppNavigation()
    val snackbar = remember { SnackbarHostState() }
    val palette = animatedPlayerPalette(coverColors, MaterialTheme.colorScheme.surfaceContainerHighest)

    LaunchedEffect(Unit) { openPlayerRequests.collect { nav.playerOpen = true } }
    LaunchedEffect(Unit) { openZenRequests.collect { nav.openZenFromNotification() } }
    // Back on a secondary tab returns to the first one, the Presets, before leaving the app.
    BackHandler(enabled = nav.tab != Tab.Presets && !nav.tabsCovered) { nav.tab = Tab.Presets }

    // Status bar icons: follow the cover color while the full player is open (it is drawn over every
    // other page), the theme otherwise.
    val view = LocalView.current
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val lightStatusBar = if (nav.playerOpen) palette.background.luminance() > 0.5f else lightTheme
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightStatusBar
        }
    }
    AppEvents(vms, snackbar)

    val scope = rememberCoroutineScope()

    val jumps = rememberAppJumps(vms, nav, snackbar, scope)
    val lyrico = rememberEditInLyrico(libraryVm, snackbar, scope)
    val upright = remember { Upright() }

    // The pages under the full player handle Back through their own dispatcher, switched off while the
    // player shows over them: Back then reaches the player first, however late a page joined. The
    // player itself stays on the activity's dispatcher.
    val underPlayerBack = rememberNavigationEventDispatcherOwner(enabled = !nav.playerOpen)
    // Likewise the pages under Zen mode, which is always composed: any page under it joined later.
    val underZenBack = rememberNavigationEventDispatcherOwner(enabled = !nav.zenOpen, parent = underPlayerBack)

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underZenBack) {
            AppTabs(vms, nav, jumps, snackbar, palette, tagSections)
            TagiPage(vms, nav)
            SettingsPage(container, vms, nav)
            // Under the full player: the song notification opens the player over a running Zen page,
            // and Back returns to it.
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underPlayerBack) {
                ZenPage(vms, nav)
            }
        }
        PlayerPage(vms, nav, jumps, palette, tagSections, lyrico, upright)
    }

    OneSongMatch(vms, nav, palette, upright)
    EditedSongTags(vms, nav, tagSections, lyrico)
    SplitArtist(vms, nav)
}
