package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.zenClock
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.IdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.MoreChevron
import io.github.linnnnnn42.tagtunesa.ui.components.PageLines
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.idleFadeTouches
import io.github.linnnnnn42.tagtunesa.ui.components.rememberIdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.rememberTouchExplorationEnabled
import io.github.linnnnnn42.tagtunesa.ui.components.shownArtist
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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
 * A running session, filling the screen: one of the [ZenStyle]s' pages, swiped through sideways,
 * and nothing else until the screen is touched. Then lines at the top show which page is on and a
 * chevron at the foot opens the panel with the session's buttons ([panelShown]); both fade away
 * when left alone, as in the full player. A paused session shows a pause icon in the chevron's
 * place, which stays.
 */
@Composable
internal fun ZenRunning(
    state: ZenState,
    display: ZenDisplay?,
    presets: List<PresetCard>,
    song: Song?,
    isPlaying: Boolean,
    covered: Boolean,
    panelShown: Boolean,
    onPanelShown: (Boolean) -> Unit,
    actions: ZenActions,
) {
    val plays = rememberPlays(state, isPlaying)
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    // The page lines and the chevron come back on any touch; they never fade while a screen reader
    // explores the screen by touch.
    val fade = rememberIdleFade(alwaysShown = rememberTouchExplorationEnabled())
    val styles = ZenStyle.entries
    // Nothing until the look last left is known, so the page never flashes another.
    val pager = display?.let { rememberPagerState(initialPage = it.style.ordinal) { styles.size } }
    val scope = rememberCoroutineScope()

    // Under the full player that is the player's to do.
    val keepOn = keepsScreenOn(state, wanted = display?.keepScreenOn == true, shows = !covered)
    val title = stringResource(R.string.zen_title)
    val closeLabel = stringResource(R.string.zen_close)
    val panelLabel = stringResource(if (panelShown) R.string.zen_controls_hide else R.string.zen_controls_show)
    val styleLabels = styles.map { stringResource(R.string.zen_style_show, stringResource(it.label)) }
    Box(
        Modifier
            .fillMaxSize()
            .idleFadeTouches(fade)
            .then(if (keepOn) Modifier.keepScreenOn() else Modifier)
            // Swipes have no buttons; screen reader users get them as actions, as in the player.
            .semantics {
                paneTitle = title
                customActions = buildList {
                    add(CustomAccessibilityAction(closeLabel) { actions.onClose(); true })
                    add(CustomAccessibilityAction(panelLabel) { onPanelShown(!panelShown); true })
                    if (pager != null) {
                        styles.indices.filter { it != pager.settledPage }.forEach { page ->
                            add(
                                CustomAccessibilityAction(styleLabels[page]) {
                                    scope.launch { pager.animateScrollToPage(page) }
                                    true
                                },
                            )
                        }
                    }
                }
            },
    ) {
        val bars = zenSafeInsets()
        if (pager != null) {
            ZenStylePages(
                pager = pager,
                state = state,
                display = display,
                song = song,
                plays = plays,
                covered = covered,
                panelShown = panelShown,
                safe = bars.add(WindowInsets(top = LINES_HEIGHT, bottom = HANDLE_HEIGHT)).asPaddingValues(),
                actions = actions,
            )
        }
        // The colour of what lies over the pages, changing over as a swipe passes half way.
        val ink by animateColorAsState(styles[pager?.currentPage ?: 0].ink(display?.chart ?: XiaohanChart.DEFAULT), label = "zen ink")
        if (pager != null) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(bars.only(WindowInsetsSides.Top))
                    .height(LINES_HEIGHT)
                    .graphicsLayer { alpha = fade.alpha.value },
                contentAlignment = Alignment.Center,
            ) {
                PageLines(
                    names = styles.map { stringResource(it.label) },
                    color = ink,
                    position = { pager.currentPage + pager.currentPageOffsetFraction },
                    current = pager.settledPage,
                    // A tap on the hidden lines only brings them back.
                    onSelect = { if (!fade.pressedWhileHidden) scope.launch { pager.animateScrollToPage(it) } },
                )
            }
        }
        ZenPanel(
            shown = panelShown,
            onShown = onPanelShown,
            state = state,
            presets = presets,
            songTitle = zenSong(state, song, plays)?.title,
            keepScreenOn = display?.keepScreenOn == true,
            covered = covered,
            ink = ink,
            fade = fade,
            bars = bars,
            actions = actions,
            onEnd = { confirmEnd = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (confirmEnd) {
        ZenEndDialog(state, onEnd = actions.controls.onEnd, onDismiss = { confirmEnd = false })
    }
}

/**
 * What the system may draw or take touches over: the cutout, the navigation bar, and the status
 * bar's place even while it is hidden, so that nothing moves as it comes and goes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun zenSafeInsets(): WindowInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

private val SIDE_PADDING = 24.dp

/** The height of the page lines' row, at the top, and of the chevron's, at the foot. */
private val LINES_HEIGHT = 32.dp
private val HANDLE_HEIGHT = 32.dp

/**
 * The styles' pages, swiped through sideways. Each style owns the whole screen: it paints its own
 * background from edge to edge and chooses what it shows of the session (the phase, Tagi, the
 * song). What has to be seen keeps clear of `safe`: the cutout, the system's bars, and the rows
 * of the page lines and the chevron, which are drawn over it in the style's [ink].
 */
@Composable
private fun ZenStylePages(
    pager: PagerState,
    state: ZenState,
    display: ZenDisplay,
    song: Song?,
    plays: Boolean,
    covered: Boolean,
    panelShown: Boolean,
    safe: PaddingValues,
    actions: ZenActions,
) {
    val styles = ZenStyle.entries
    // The style swiped to is kept for next time; the one the page opens on is already kept.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { actions.onStyle(styles[it]) } }
    // The winter charts are painted off the main thread, from the page beside theirs on, so that
    // they're there when swiped to.
    var size by remember { mutableStateOf(IntSize.Zero) }
    val spec = rememberXiaohanPageSpec(size, safe)
    val dark = xiaohanDark()
    val density = LocalDensity.current.density
    val near = abs(pager.currentPage - ZenStyle.WinterChart.ordinal) <= 1
    val charts = rememberXiaohanPictures(spec, wanted = near, first = display.chart)
    val silk = remember(dark, density) { plumGround(dark, density) }
    val paper = remember(dark, density, spec?.safe) { textGround(dark, density, spec?.safe) }
    HorizontalPager(
        state = pager,
        key = { styles[it].name },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it },
    ) { page ->
        when (styles[page]) {
            ZenStyle.Digits -> ZenDigitsPage(state, song, plays, covered, display.clock, actions.onClock, safe)
            ZenStyle.Wall -> ZenWallPage(
                session = state,
                covered = covered,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(safe)
                    .padding(horizontal = SIDE_PADDING),
            )
            ZenStyle.WinterChart -> ZenChartPage(
                session = state,
                covered = covered,
                chart = display.chart,
                pictures = charts,
                groundOf = { if (it == XiaohanChart.Plum) silk else paper },
                // With the panel open a touch beside it isn't meant for the picture.
                onChart = actions.onChart.takeUnless { panelShown },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The colour of the page lines and the chevron over a style, showing [chart]: one that shows on its background. */
@Composable
private fun ZenStyle.ink(chart: XiaohanChart): Color = when (this) {
    ZenStyle.Digits, ZenStyle.Wall -> MaterialTheme.colorScheme.onBackground
    ZenStyle.WinterChart -> when (chart) {
        // The same ink on silk and on paper.
        XiaohanChart.Plum, XiaohanChart.Characters -> XiaohanPalette.of(xiaohanDark()).ink
    }
}

/**
 * The session's panel, under a chevron at the foot of the page: folded away until swiped up or
 * tapped, then over the picture, which stays as it is. What is on it is [ZenPanelContent].
 *
 * The folded chevron fades with [fade] and is drawn in [ink]; the open one, which folds the panel
 * away, never fades, nor does the pause icon a paused session has in its place.
 */
@Composable
private fun ZenPanel(
    shown: Boolean,
    onShown: (Boolean) -> Unit,
    state: ZenState,
    presets: List<PresetCard>,
    songTitle: String?,
    keepScreenOn: Boolean,
    covered: Boolean,
    ink: Color,
    fade: IdleFade,
    bars: WindowInsets,
    actions: ZenActions,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paused = state.paused && !state.ending
    val open = animateFloatAsState(if (shown) 1f else 0f, label = "zen panel")
    // Folding the panel away keeps its chevron shown until the fade has been woken, so it starts
    // shown and fades again after the idle time.
    val held = animateFloatAsState(if (shown || paused) 1f else 0f, label = "zen handle")
    var wasShown by remember { mutableStateOf(shown) }
    LaunchedEffect(shown) {
        if (wasShown && !shown) fade.wake()
        wasShown = shown
    }
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // Rounded at the top only: the bottom corners lie below the screen.
                val corner = PANEL_CORNER.toPx()
                drawRoundRect(
                    color = surface,
                    size = size.copy(height = size.height + corner),
                    cornerRadius = CornerRadius(corner),
                    alpha = open.value,
                )
            }
            .windowInsetsPadding(bars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.graphicsLayer { alpha = maxOf(held.value, fade.alpha.value) }) {
            // A tap on the hidden chevron only brings it back.
            val toggle = { if (shown || paused || !fade.pressedWhileHidden) onShown(!shown) }
            val color by animateColorAsState(
                if (shown) MaterialTheme.colorScheme.onSurface else ink,
                label = "zen handle color",
            )
            Crossfade(paused && !shown, label = "zen handle icon") { pause ->
                if (pause) {
                    IconButton(onClick = toggle, modifier = Modifier.size(width = 64.dp, height = HANDLE_HEIGHT)) {
                        Icon(
                            Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.zen_controls_show_paused),
                            tint = color.copy(alpha = 0.75f),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                } else {
                    MoreChevron(
                        open = shown,
                        color = color,
                        label = stringResource(if (shown) R.string.zen_controls_hide else R.string.zen_controls_show),
                        enabled = true,
                        onClick = toggle,
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = shown,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            val scroll = rememberScrollState()
            ZenPanelContent(
                state = state,
                presets = presets,
                keepScreenOn = keepScreenOn,
                running = !covered,
                controls = actions.controls,
                onEnd = onEnd,
                song = { ZenSongLine(songTitle, state.keeps) },
                modifier = Modifier
                    // Touches between the buttons stay off the page underneath.
                    .pointerInput(Unit) {}
                    // Only where it doesn't fit (a small window, very large text): a pull down on it
                    // folds it away otherwise.
                    .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                    .widthIn(max = PANEL_MAX_WIDTH)
                    .padding(start = SIDE_PADDING, end = SIDE_PADDING, top = 8.dp, bottom = 8.dp),
            )
        }
    }
}

private val PANEL_CORNER = 28.dp
private val PANEL_MAX_WIDTH = 520.dp

/**
 * The digits style's page: the phase and round, the time in a ring (see [ZenDigits]), Tagi sitting
 * calmly, the song. Together they sit a little above the middle, the ring as large as the page
 * takes. Drawn on the app's own background; [safe] is kept clear.
 */
@Composable
private fun ZenDigitsPage(
    state: ZenState,
    song: Song?,
    plays: Boolean,
    covered: Boolean,
    clock: ZenClockMode,
    onClock: (ZenClockMode) -> Unit,
    safe: PaddingValues,
) {
    val context = LocalContext.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(safe),
    ) {
        val ring = minOf(maxWidth * RING_WIDTH_SHARE, maxHeight * RING_HEIGHT_SHARE, RING_MAX_SIZE)
            .coerceAtLeast(RING_MIN_SIZE)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Text(
                ZenService.statusLine(context, state),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = SIDE_PADDING),
            )
            Spacer(Modifier.height(36.dp))
            ZenDigits(state, covered, clock, onClock, ring)
            Spacer(Modifier.height(36.dp))
            // The only Tagi on this page, which covers the rest of the app.
            val steady = remember { SteadyMood() }
            val mood = zenTagiMood(state, steady.mood)
            SideEffect { if (!state.changing) steady.mood = mood }
            Tagi(mood, size = 48.dp)
            Spacer(Modifier.height(24.dp))
            ZenSongLine(
                // With the artist: there is room for it here.
                zenSong(state, song, plays)?.let { playing ->
                    listOfNotNull(playing.title, shownArtist(playing)).filter { it.isNotBlank() }.joinToString(" · ")
                },
                state.keeps,
                Modifier.padding(horizontal = SIDE_PADDING),
            )
            Spacer(Modifier.weight(1.3f))
        }
    }
}

/**
 * The song to name in a session. In a phase that plays none of its own, quiet or keeping what plays, only one
 * that [plays]: the player may hold songs nobody has started.
 */
private fun zenSong(state: ZenState, song: Song?, plays: Boolean): Song? =
    song?.takeUnless { (state.silent || state.keeps) && !plays }

/**
 * Whether music plays, or is only paused with the session in [state]. It holds for a moment after the music stops, as
 * [isPlaying] is false for an instant while the player goes to another song or starts again; and while the
 * session ends, it stays as it was.
 */
@Composable
private fun rememberPlays(state: ZenState, isPlaying: Boolean): Boolean {
    val now = isPlaying || state.resumes
    var plays by remember { mutableStateOf(now) }
    LaunchedEffect(now, state.ending) {
        if (!now) {
            if (state.ending) return@LaunchedEffect
            delay(PLAYS_HOLD_MS)
        }
        plays = now
    }
    return plays || now
}

private const val PLAYS_HOLD_MS = 600L

/** The song, named [text], on one line. When null, that the phase is a quiet one, or, when it [keeps] the music, that nothing plays. */
@Composable
private fun ZenSongLine(text: String?, keeps: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text ?: stringResource(if (keeps) R.string.zen_nothing_plays else R.string.zen_quiet),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
        )
    }
}

/** The ring's size the digits and its line are drawn for; they grow and shrink with it. */
private val RING_SIZE = 260.dp
private val RING_MIN_SIZE = 160.dp
private val RING_MAX_SIZE = 320.dp

/** The most of the page's width and height the ring takes. */
private const val RING_WIDTH_SHARE = 0.76f
private const val RING_HEIGHT_SHARE = 0.42f

private val ZenStyle.label: Int
    get() = when (this) {
        ZenStyle.Digits -> R.string.zen_style_digits
        ZenStyle.Wall -> R.string.zen_style_wall
        ZenStyle.WinterChart -> R.string.zen_style_winter_chart
    }

/**
 * The digits style: the time in a ring, as left or gone as [clock] says; a tap on it switches
 * between the two. [size] is the ring's, and the digits go with it. The ring shows the same as the digits, emptying as the time left runs out or
 * filling as the time gone grows.
 */
@Composable
private fun ZenDigits(state: ZenState, covered: Boolean, clock: ZenClockMode, onClock: (ZenClockMode) -> Unit, size: Dp) {
    val remaining = rememberZenRemaining(state, running = !covered)
    val scale = size / RING_SIZE
    val fontSize = CLOCK_SIZE * scale
    val elapsed = clock == ZenClockMode.Elapsed
    val other = if (elapsed) ZenClockMode.Remaining else ZenClockMode.Elapsed
    val clockState = stringResource(if (elapsed) R.string.zen_clock_elapsed else R.string.zen_clock_remaining)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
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
            val stroke = (10.dp * scale).toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(
                color, -90f, 360f * shown.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        // The digits sit in the very middle, whatever shows under them.
        Text(
            if (elapsed) zenClock(gone, roundUp = false) else zenClock(remaining),
            fontSize = fontSize,
            fontWeight = FontWeight.Light,
            // Every digit as wide as the others, so the time holds still as it counts.
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.centerDigits(fontSize),
        )
        val note = zenNote(state)
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.offset(y = 50.dp * scale),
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

/**
 * The time left in a session's phase, counting down on screen while [running] (nothing covers it);
 * 0 without a session.
 */
@Composable
fun rememberZenRemaining(state: ZenState?, running: Boolean = true): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle, running) {
        now = SystemClock.elapsedRealtime()
        if (!running || state == null || state.paused || state.ending || state.changing) return@LaunchedEffect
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
