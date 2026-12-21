package io.github.linnnnnn42.tagtunesa.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenProgress
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.zenClock
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.IdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.PageLines
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.idleFadeTouches
import io.github.linnnnnn42.tagtunesa.ui.components.rememberIdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.rememberTouchExplorationEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ZenActions(
    val onBack: () -> Unit,
    val onUpdate: ((ZenConfig) -> ZenConfig) -> Unit,
    val onStart: () -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onSkip: () -> Unit,
    val onEnd: () -> Unit,
    val onStyle: (ZenStyle) -> Unit,
    val onClock: (ZenClockMode) -> Unit,
)

/**
 * Zen mode's page: the setup until a session starts, then the session, calm and plain. Leaving
 * the page leaves the session running; the page shows it again when opened.
 */
@Composable
fun ZenScreen(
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
    BackHandler(onBack = actions.onBack)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                }
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.zen_title), style = MaterialTheme.typography.titleLarge)
            }
            // Keyed on whether a session runs: the session fading out keeps its last state.
            AnimatedContent(
                targetState = state,
                contentKey = { it != null },
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(300)) },
                modifier = Modifier.weight(1f),
                label = "zen page",
            ) { shown ->
                if (shown != null) ZenRunning(shown, display, song, isPlaying, covered, actions) else ZenSetupPage(config, presets, actions)
            }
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

/**
 * Tagi in a session follows the phase only: meditating through a focus phase, enjoying the
 * music in a rest, whether or not anything plays. The music fades, pauses and changes around a
 * phase change, and Tagi shouldn't flicker with it: it changes once, when the next phase begins.
 * While a change is under way it keeps [beforeChange], the mood shown just before the change
 * began, whatever the change publishes meanwhile. Calm (Idle) while paused, and while the
 * session ends.
 */
internal fun zenTagiMood(state: ZenState, beforeChange: TagiMood? = null): TagiMood = when {
    state.paused || state.ending -> TagiMood.Idle
    state.changing && beforeChange != null -> beforeChange
    state.phase.kind == ZenPhaseKind.Focus -> TagiMood.Meditating
    else -> TagiMood.Grooving
}

/** Holds the mood Tagi showed outside a change of phase, see [zenTagiMood]. */
private class SteadyMood(var mood: TagiMood? = null)

/**
 * A running session: its phase and round, the time in one of the [ZenStyle]s (swiped through
 * sideways, with page lines under them), Tagi sitting calmly, the song.
 */
@Composable
private fun ZenRunning(
    state: ZenState,
    display: ZenDisplay?,
    song: Song?,
    isPlaying: Boolean,
    covered: Boolean,
    actions: ZenActions,
) {
    val context = LocalContext.current
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    val busy = state.changing || state.ending
    // The page lines fade away when the page is left alone and come back on any touch, as in the
    // full player; never while a screen reader explores the screen by touch.
    val linesFade = rememberIdleFade(alwaysShown = rememberTouchExplorationEnabled())
    Column(
        Modifier
            .fillMaxSize()
            .idleFadeTouches(linesFade),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(0.6f))
        Text(
            ZenService.statusLine(context, state),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = SIDE_PADDING),
        )
        Spacer(Modifier.height(28.dp))
        // Nothing until the look last left is known, so the page never flashes another.
        if (display != null) {
            ZenStyleArea(state, display, covered, linesFade, actions)
        } else {
            Spacer(Modifier.height(STYLE_HEIGHT + LINES_HEIGHT))
        }
        // The only Tagi on this page, which covers the rest of the app.
        val steady = remember { SteadyMood() }
        val mood = zenTagiMood(state, steady.mood)
        SideEffect { if (!state.changing) steady.mood = mood }
        Tagi(mood, size = 44.dp)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.padding(horizontal = SIDE_PADDING), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            // The song, unless the phase is a quiet one and nothing plays (the user may play
            // something of their own in it).
            Text(
                if (song == null || state.silent && !isPlaying) stringResource(R.string.zen_quiet)
                else listOfNotNull(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
            )
        }
        Spacer(Modifier.weight(1f))
        // Pause and skip side by side, sharing the width; End on a line of its own below.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = SIDE_PADDING),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = if (state.paused) actions.onResume else actions.onPause,
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) {
                Icon(if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                // Short on the button, spelled out for TalkBack.
                val description = stringResource(
                    if (state.paused) R.string.zen_resume_description else R.string.zen_pause_description,
                )
                Text(
                    stringResource(if (state.paused) R.string.zen_resume else R.string.zen_pause),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
            OutlinedButton(onClick = actions.onSkip, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                val description = stringResource(R.string.zen_skip_description)
                Text(
                    stringResource(R.string.zen_skip),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
        TextButton(
            onClick = { confirmEnd = true },
            enabled = !state.ending,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        ) {
            Icon(Icons.Rounded.Stop, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.zen_end), maxLines = 1)
        }
    }
    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text(stringResource(R.string.zen_end_title)) },
            text = { Text(stringResource(R.string.zen_end_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    actions.onEnd()
                }) { Text(stringResource(R.string.zen_end)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }) { Text(stringResource(R.string.alert_cancel)) }
            },
        )
    }
}

private val SIDE_PADDING = 24.dp

/** The height of the page lines' row, under the styles. */
private val LINES_HEIGHT = 24.dp

/**
 * The styles, swiped through sideways and starting at the one in [display], with page lines under
 * them that fade with [linesFade].
 */
@Composable
private fun ZenStyleArea(
    state: ZenState,
    display: ZenDisplay,
    covered: Boolean,
    linesFade: IdleFade,
    actions: ZenActions,
) {
    val styles = ZenStyle.entries
    val pager = rememberPagerState(initialPage = display.style.ordinal) { styles.size }
    // The style swiped to is kept for next time; the one the page opens on is already kept.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { actions.onStyle(styles[it]) } }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Edge to edge, so a swipe can start anywhere across the page.
        HorizontalPager(
            state = pager,
            key = { styles[it].name },
            modifier = Modifier
                .fillMaxWidth()
                .height(STYLE_HEIGHT),
        ) { page ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (styles[page]) {
                    ZenStyle.Digits -> ZenDigits(state, display.clock, actions.onClock)
                    ZenStyle.Wall -> {
                        // Redrawn often enough for its squares, as many as fit, to deepen smoothly.
                        var squares by remember { mutableIntStateOf(0) }
                        val progress = rememberZenProgress(
                            state = state,
                            tickMs = ZenProgress.tickMsForUnits(state.phaseMs, squares),
                            running = !covered,
                        )
                        ZenWallStyle(
                            progress = { progress.value },
                            kind = state.phase.kind,
                            onUnits = { squares = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = SIDE_PADDING),
                        )
                    }
                }
            }
        }
        // The lines take the place of the gap that was under the ring, so nothing below moves.
        Box(
            Modifier
                .height(LINES_HEIGHT)
                .graphicsLayer { alpha = linesFade.alpha.value },
            contentAlignment = Alignment.Center,
        ) {
            val scope = rememberCoroutineScope()
            PageLines(
                names = styles.map { stringResource(it.label) },
                color = MaterialTheme.colorScheme.onBackground,
                position = { pager.currentPage + pager.currentPageOffsetFraction },
                current = pager.settledPage,
                // A tap on the hidden lines only brings them back.
                onSelect = { if (!linesFade.pressedWhileHidden) scope.launch { pager.animateScrollToPage(it) } },
            )
        }
    }
}

/** The height of the styles' area, the ring's size. */
private val STYLE_HEIGHT = 260.dp

private val ZenStyle.label: Int
    get() = when (this) {
        ZenStyle.Digits -> R.string.zen_style_digits
        ZenStyle.Wall -> R.string.zen_style_wall
    }

/**
 * The digits style: the time in a ring, as left or gone as [clock] says; a tap on it switches
 * between the two. The ring shows the same as the digits, emptying as the time left runs out or
 * filling as the time gone grows.
 */
@Composable
private fun ZenDigits(state: ZenState, clock: ZenClockMode, onClock: (ZenClockMode) -> Unit) {
    val remaining = rememberZenRemaining(state)
    val elapsed = clock == ZenClockMode.Elapsed
    val other = if (elapsed) ZenClockMode.Remaining else ZenClockMode.Elapsed
    val clockState = stringResource(if (elapsed) R.string.zen_clock_elapsed else R.string.zen_clock_remaining)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(STYLE_HEIGHT)
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(
                    if (elapsed) R.string.zen_clock_show_remaining else R.string.zen_clock_show_elapsed,
                ),
            ) { onClock(other) }
            .semantics { stateDescription = clockState },
    ) {
        // The theme's own colour in every phase: the theme follows the song's cover, and the
        // title tells the phases apart.
        val color = MaterialTheme.colorScheme.primary
        val track = MaterialTheme.colorScheme.surfaceContainerHighest
        val gone = (state.phaseMs - remaining).coerceAtLeast(0L)
        val fraction = if (state.phaseMs > 0) (if (elapsed) gone else remaining).toFloat() / state.phaseMs else 0f
        val shown by animateFloatAsState(fraction, tween(250, easing = LinearEasing), label = "zen ring")
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                color, -90f, 360f * shown.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        // The digits sit in the very middle, whatever shows under them.
        Text(
            if (elapsed) zenClock(gone, roundUp = false) else zenClock(remaining),
            fontSize = CLOCK_SIZE,
            fontWeight = FontWeight.Light,
            // Every digit as wide as the others, so the time holds still as it counts.
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.centerDigits(CLOCK_SIZE),
        )
        val note = when {
            state.ending -> stringResource(R.string.zen_ending)
            state.paused -> stringResource(R.string.zen_paused)
            else -> null
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.offset(y = 50.dp),
            )
        }
    }
}

private val CLOCK_SIZE = 56.sp

/**
 * Places digits of [fontSize] so that their middle, half their height above the baseline, is the
 * middle of the text's box: centered in its parent, they look centered.
 */
private fun Modifier.centerDigits(fontSize: TextUnit): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val baseline = placeable[FirstBaseline]
    val shift = if (baseline == AlignmentLine.Unspecified) 0 else {
        val digitHeight = fontSize.toPx() * DIGIT_HEIGHT
        (placeable.height / 2f - (baseline - digitHeight / 2f)).roundToInt()
    }
    layout(placeable.width, placeable.height) { placeable.place(0, shift) }
}

/** The height of a digit, in ems (Roboto's and most fonts' digits are as tall as capitals). */
private const val DIGIT_HEIGHT = 0.71f

/** The time left in a session's phase, counting down on screen; 0 without a session. */
@Composable
fun rememberZenRemaining(state: ZenState?): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) {
        now = SystemClock.elapsedRealtime()
        if (state == null || state.paused || state.ending || state.changing) return@LaunchedEffect
        // Only while the app is on screen; at 0 it waits for the session's next state.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                val left = state.remainingAt(now)
                if (left <= 0L) break
                // On the next whole second of the countdown.
                delay((left - 1) % 1000 + 1)
            }
        }
    }
    return state?.remainingAt(now) ?: 0L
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
