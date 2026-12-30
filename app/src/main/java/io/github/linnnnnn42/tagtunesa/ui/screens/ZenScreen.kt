package io.github.linnnnnn42.tagtunesa.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Resources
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.remove
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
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
    val onUpdate: ((ZenFlow) -> ZenFlow) -> Unit,
    val onStart: () -> Unit,
    val onStyle: (ZenStyle) -> Unit,
    val onClock: (ZenClockMode) -> Unit,
    val onChart: (XiaohanChart) -> Unit,
    /** Those of the running session's panel, which the full player has too. */
    val controls: ZenControls,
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
    /** The setup; null until it is loaded, and the presets chosen in it too. */
    flow: ZenFlow?,
    /** How long Zen mode has run in all, for the setup page. */
    totalMs: Long,
    state: ZenState?,
    /** How the running page looks; null until it is loaded. */
    display: ZenDisplay?,
    presets: List<PresetCard>,
    song: Song?,
    isPlaying: Boolean,
    /** The full player shows over the page: what only moves for the eye can rest. */
    covered: Boolean,
    actions: ZenActions,
    /**
     * The session started from the setup shows in the full player instead, which is rising over it: the setup
     * stays as it is, and the session's page away, until this closes under the player.
     */
    leaving: Boolean = false,
) {
    val running = open && state != null && !leaving
    // The setup a session was started from stays until the session's page has risen over it, so
    // that dragging the page down then shows the app.
    var setupUnder by remember { mutableStateOf(false) }
    // A session has been on screen since Zen mode was opened: the setup then takes its place
    // rather than sliding in.
    var sessionSeen by remember { mutableStateOf(false) }
    SideEffect {
        if (!open) sessionSeen = false else if (state != null) sessionSeen = true
        if (!open) setupUnder = false else if (state == null) setupUnder = true
    }
    // The session's page needs it on its way out, after the session is gone.
    val shownState = rememberShownZen(state)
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
            // Under the full player it is gone at once: the player may be pulled down the next moment.
            exit = if (open || covered) ExitTransition.None else slideOutHorizontally { it } + fadeOut(),
        ) {
            ZenSetupScreen(flow, totalMs, presets, actions)
        }

        var panelShown by rememberSaveable { mutableStateOf(false) }
        // Under the full player too, which hides it itself: it doesn't come back between the two.
        HideStatusBar(hidden = sessionUp)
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
                        presets = presets,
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

/** What is shown of the session in [state] until it is out of sight: once it is gone, how it was as it ended. */
@Composable
internal fun rememberShownZen(state: ZenState?): ZenState? {
    var last by remember { mutableStateOf(state) }
    SideEffect { if (state != null) last = state }
    return state ?: remember(last) { last?.ended() }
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

/** A line of [text], and how a screen reader says it. */
internal data class ZenTotal(val text: String, val spoken: String)

/** "12 h 34 min in all" for how long Zen mode has run, or "34 min in all"; null before the first full minute. */
internal fun zenTotal(resources: Resources, ms: Long): ZenTotal? {
    val total = ms / 60_000L
    if (total <= 0L) return null
    val hours = (total / 60).toInt()
    val minutes = (total % 60).toInt()
    val spokenMinutes = resources.getQuantityString(R.plurals.zen_minutes, minutes, minutes)
    if (hours == 0) {
        return ZenTotal(
            resources.getString(R.string.zen_total_minutes, minutes),
            resources.getString(R.string.zen_total_minutes_spoken, spokenMinutes),
        )
    }
    val spokenHours = resources.getQuantityString(R.plurals.zen_hours, hours, hours)
    return ZenTotal(
        resources.getString(R.string.zen_total_hours, hours, minutes),
        resources.getString(R.string.zen_total_hours_spoken, spokenHours, spokenMinutes),
    )
}

/** The setup, with its own top bar, which also tells how long Zen mode has run in all. */
@Composable
private fun ZenSetupScreen(flow: ZenFlow?, totalMs: Long, presets: List<PresetCard>, actions: ZenActions) {
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .steadyStatusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                // The usual height of a page's bar, but its two lines of text may use all of it: in
                // larger font sizes they still fit without making it taller.
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.zen_title), style = MaterialTheme.typography.titleLarge)
                    zenTotal(LocalResources.current, totalMs)?.let { total ->
                        Text(
                            total.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { contentDescription = total.spoken },
                        )
                    }
                }
                IconButton(onClick = { confirmRestore = true }, enabled = flow != null && flow != ZenFlow()) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.zen_restore))
                }
            }
            ZenSetupPage(flow, presets, actions)
        }
    }
    if (confirmRestore) {
        ConfirmDialog(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.zen_restore_title),
            text = stringResource(R.string.zen_restore_text),
            confirmLabel = stringResource(R.string.zen_restore_confirm),
            onConfirm = { actions.onUpdate { ZenFlow() } },
            onDismiss = { confirmRestore = false },
            destructive = true,
        )
    }
}

@Composable
private fun ZenSetupPage(flow: ZenFlow?, presets: List<PresetCard>, actions: ZenActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { ZenBellPreview(ZenBellPlayer(context), scope) }
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    // It can be taken back for as long as the flow stays as the deletion left it.
    var deletion by remember { mutableStateOf<ZenDeletion?>(null) }
    LaunchedEffect(deletion, flow) {
        val shown = deletion ?: return@LaunchedEffect
        if (flow != shown.after) {
            // Not there yet, or changed since.
            if (flow != shown.before) deletion = null
            return@LaunchedEffect
        }
        val result = snackbar.showSnackbar(
            resources.getString(R.string.zen_block_deleted, resources.getString(shown.name)),
            actionLabel = resources.getString(R.string.alert_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) actions.onUpdate { shown.before }
        deletion = null
    }
    val current by rememberUpdatedState(flow)
    val delete: (Long) -> Unit = delete@{ id ->
        val before = current ?: return@delete
        val item = (before.items + before.blocks).firstOrNull { it.id == id } ?: return@delete
        val after = before.remove(id)
        deletion = ZenDeletion(before, after, item.title)
        actions.onUpdate { after }
    }
    // The session's notification needs the permission on Android 13+; it starts either way.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        actions.onStart()
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (flow != null) {
                ZenSetup(flow, presets, preview, onUpdate = actions.onUpdate, onDelete = delete, modifier = Modifier.fillMaxSize())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        val canStart = flow?.hasFocus == true
        if (flow != null && !canStart) {
            Text(
                stringResource(R.string.zen_start_needs_focus),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
        Button(
            onClick = {
                preview.stop()
                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsPermission) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else actions.onStart()
            },
            enabled = canStart,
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

/** What was deleted on the setup page, called [name]: the flow [before] it and [after]. */
private class ZenDeletion(val before: ZenFlow, val after: ZenFlow, val name: Int)

/** Plays a bell from the setup page, one at a time, to hear it before picking it. */
@Stable
internal class ZenBellPreview(private val player: ZenBellPlayer, private val scope: CoroutineScope) {
    /** The id of the bell ringing now, if any. */
    var ringing by mutableStateOf<Long?>(null)
        private set
    private var job: Job? = null

    fun ring(block: ZenBellBlock) {
        job?.cancel()
        ringing = block.id
        lateinit var self: Job
        self = scope.launch {
            try {
                player.ring(block.kind, block.bell.copy(enabled = true))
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
