package io.github.linnnnnn42.tagtunesa.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.HideStatusBar
import io.github.linnnnnn42.tagtunesa.ui.components.RisingSheet
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarHeight
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ZenActions(
    /** Closes the page and goes back to the app; a session goes on. */
    val onClose: () -> Unit,
    val onUpdate: ((ZenConfig) -> ZenConfig) -> Unit,
    val onStart: () -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onSkip: () -> Unit,
    val onEnd: () -> Unit,
    val onStyle: (ZenStyle) -> Unit,
    val onClock: (ZenClockMode) -> Unit,
    val onKeepScreenOn: (Boolean) -> Unit,
)

/**
 * Zen mode over the app, while [open]. Without a session that is its setup, slid in from the side;
 * a session has a page of its own, filling the screen, which rises from the bottom like the full
 * player (see [ZenRunning]). Closing either goes back to the app, and leaves the session running;
 * a session that ends on screen gives way to the setup, once the style shown has filled up.
 */
@Composable
fun ZenScreen(
    open: Boolean,
    config: ZenConfig?,
    state: ZenState?,
    /** How the running page looks; null until it is loaded. */
    display: ZenDisplay?,
    presets: List<PresetCard>,
    song: Song?,
    isPlaying: Boolean,
    /** The full player shows over the page: what only moves for the eye can rest. */
    covered: Boolean,
    actions: ZenActions,
) {
    val running = open && state != null
    // The setup a session was started from stays until the session's page has risen over it, so
    // that dragging the page down then shows the app.
    var setupUnder by remember { mutableStateOf(false) }
    // A session has been on screen since Zen mode was opened: the setup then takes its place
    // rather than sliding in.
    var sessionSeen by remember { mutableStateOf(false) }
    // Kept for the session's page on its way out, after the session is gone.
    var lastState by remember { mutableStateOf(state) }
    SideEffect {
        if (!open) sessionSeen = false else if (state != null) sessionSeen = true
        if (!open) setupUnder = false else if (state == null) setupUnder = true
        if (state != null) lastState = state
    }
    // What the session's page shows: once the session is gone, how it was as it ended.
    val shownState = state ?: remember(lastState) { lastState?.ended() }
    // The page stays for a style still filling up: with no bell to ring and no music to fade, the
    // session is gone the moment it is ended.
    val filling = remember { ZenFilling() }
    val sessionUp = running || (open && state == null && filling.unfinished)

    Box(Modifier.fillMaxSize()) {
        // The setup's; not while it slides out, when Back is already for the page under it.
        BackHandler(enabled = open && !sessionUp, onBack = actions.onClose)
        AnimatedVisibility(
            visible = open && (state == null || setupUnder),
            enter = if (sessionSeen) EnterTransition.None else slideInHorizontally { it } + fadeIn(),
            exit = if (open) ExitTransition.None else slideOutHorizontally { it } + fadeOut(),
        ) {
            ZenSetupScreen(config, presets, actions)
        }

        var panelShown by rememberSaveable { mutableStateOf(false) }
        HideStatusBar(hidden = sessionUp && !covered)
        RisingSheet(
            visible = sessionUp,
            onDismiss = actions.onClose,
            moreShown = panelShown,
            onMoreChange = { panelShown = it },
            modifier = Modifier.background(MaterialTheme.colorScheme.background),
            foldsFirst = true,
            startsUp = true,
            // Ended on screen: it clears for the setup, already in place under it.
            fadesOut = open,
            ignoredTop = steadyStatusBarHeight(),
            // Folded away for the next time the page opens.
            onAway = { panelShown = false },
            onUp = { setupUnder = false },
        ) {
            if (shownState != null) {
                CompositionLocalProvider(LocalZenFilling provides filling) {
                    ZenRunning(
                        state = shownState,
                        display = display,
                        song = song,
                        isPlaying = isPlaying,
                        covered = covered,
                        panelShown = panelShown,
                        onPanelShown = { panelShown = it },
                        actions = actions,
                    )
                }
            }
        }
    }
}

/**
 * This state for a session that has just gone: ending, its clocks stopped where they are. The app
 * may never have been told that it was ending, when that took no time.
 */
private fun ZenState.ended(): ZenState {
    if (ending) return this
    val now = SystemClock.elapsedRealtime()
    return copy(
        remainingMs = remainingAt(now),
        focusMs = focusAt(now),
        atElapsed = now,
        paused = false,
        changing = false,
        ending = true,
    )
}

/** The setup, with its own top bar. */
@Composable
private fun ZenSetupScreen(config: ZenConfig?, presets: List<PresetCard>, actions: ZenActions) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .steadyStatusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                }
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.zen_title), style = MaterialTheme.typography.titleLarge)
            }
            ZenSetupPage(config, presets, actions)
        }
    }
}

@Composable
private fun ZenSetupPage(config: ZenConfig?, presets: List<PresetCard>, actions: ZenActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { ZenBellPreview(ZenBellPlayer(context), scope) }
    // The session's notification needs the permission on Android 13+; it starts either way.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        actions.onStart()
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (config != null) {
                ZenSetup(
                    config = config,
                    presets = presets,
                    preview = preview,
                    onUpdate = actions.onUpdate,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(top = 4.dp, bottom = 16.dp),
                )
            }
        }
        Button(
            onClick = {
                preview.stop()
                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsPermission) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else actions.onStart()
            },
            enabled = config != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(56.dp),
        ) {
            Icon(Icons.Rounded.SelfImprovement, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.zen_start), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Plays a bell from the setup page, one at a time, to hear it before picking it. */
@Stable
internal class ZenBellPreview(private val player: ZenBellPlayer, private val scope: CoroutineScope) {
    /** The bell ringing now, if any. */
    var ringing by mutableStateOf<ZenBellKind?>(null)
        private set
    private var job: Job? = null

    fun ring(kind: ZenBellKind, bell: ZenBell) {
        job?.cancel()
        ringing = kind
        lateinit var self: Job
        self = scope.launch {
            try {
                player.ring(kind, bell.copy(enabled = true))
            } finally {
                if (job === self) ringing = null
            }
        }
        job = self
    }

    fun stop() {
        job?.cancel()
        job = null
        ringing = null
    }
}
