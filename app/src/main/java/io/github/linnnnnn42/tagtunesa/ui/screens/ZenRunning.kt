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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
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
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    // The page lines and the chevron come back on any touch; they never fade while a screen reader
    // explores the screen by touch.
    val fade = rememberIdleFade(alwaysShown = rememberTouchExplorationEnabled())
    val styles = ZenStyle.entries
    // Nothing until the look last left is known, so the page never flashes another.
    val pager = display?.let { rememberPagerState(initialPage = it.style.ordinal) { styles.size } }
    val scope = rememberCoroutineScope()

    // Only while the session can be watched: not under the full player, nor while it is paused.
    val keepOn = display?.keepScreenOn == true && !covered && !state.paused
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
                isPlaying = isPlaying,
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
            songTitle = zenSong(state, song, isPlaying)?.title,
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
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text(stringResource(R.string.zen_end_title)) },
            text = { Text(stringResource(if (state.endRings) R.string.zen_end_text else R.string.zen_end_text_silent)) },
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
    isPlaying: Boolean,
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
            ZenStyle.Digits -> ZenDigitsPage(state, song, isPlaying, covered, display.clock, actions.onClock, safe)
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
 * tapped, then over the picture, which stays as it is. It tells the phase, the time left and the
 * song, and has the phase's preset, to change it, and the session's buttons.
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
            Column(
                Modifier
                    // Touches between the buttons stay off the page underneath.
                    .pointerInput(Unit) {}
                    // Only where it doesn't fit (a small window, very large text): a pull down on it
                    // folds it away otherwise.
                    .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                    .widthIn(max = PANEL_MAX_WIDTH)
                    .padding(start = SIDE_PADDING, end = SIDE_PADDING, top = 8.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ZenPanelStatus(state, songTitle, covered)
                Spacer(Modifier.height(8.dp))
                ZenPanelMusic(state, presets, onMusic = actions.onMusic)
                ZenPanelSwitch(
                    icon = Icons.Rounded.LightMode,
                    title = stringResource(R.string.zen_keep_screen_on),
                    checked = keepScreenOn,
                    onChange = actions.onKeepScreenOn,
                )
                Spacer(Modifier.height(8.dp))
                ZenPanelButtons(state, actions, onEnd)
            }
        }
    }
}

private val PANEL_CORNER = 28.dp
private val PANEL_MAX_WIDTH = 520.dp

/** The panel's top: the phase and round with the time left, the song under them. */
@Composable
private fun ZenPanelStatus(state: ZenState, songTitle: String?, covered: Boolean) {
    val context = LocalContext.current
    val remaining = rememberZenRemaining(state, running = !covered)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                ZenService.statusLine(context, state),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            ZenSongLine(songTitle)
        }
        Spacer(Modifier.width(16.dp))
        Column(horizontalAlignment = Alignment.End) {
            val left = stringResource(R.string.zen_clock_remaining)
            Text(
                zenClock(remaining),
                // Every digit as wide as the others, so the time holds still as it counts.
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.semantics { stateDescription = left },
            )
            ZenTimeNote(note = zenNote(state) ?: left, left = left)
        }
    }
}

/**
 * The small line under the panel's time: [note], which is [left] ("time left") unless the time stands
 * still. Every line it can say is laid out all along and only fades, so nothing moves as it changes.
 */
@Composable
private fun ZenTimeNote(note: String, left: String) {
    Box(contentAlignment = Alignment.TopEnd) {
        for (text in listOf(left, stringResource(R.string.zen_paused), stringResource(R.string.zen_ending))) {
            val alpha = animateFloatAsState(if (text == note) 1f else 0f, tween(NOTE_FADE_MS), label = "zen note")
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer { this.alpha = alpha.value }
                    // The time itself says already that it's what is left.
                    .then(if (text == note && text != left) Modifier else Modifier.clearAndSetSemantics {}),
            )
        }
    }
}

private const val NOTE_FADE_MS = 120

/** Why the time stands still, if it does for long: the session is paused, or ending. */
@Composable
private fun zenNote(state: ZenState): String? = when {
    state.ending -> stringResource(R.string.zen_ending)
    state.paused -> stringResource(R.string.zen_paused)
    else -> null
}

/**
 * The panel's row with the current phase's preset, picked anew from a menu, for this session only.
 * It is one line high whatever it says, so nothing in the panel moves as the music changes.
 */
@Composable
private fun ZenPanelMusic(state: ZenState, presets: List<PresetCard>, onMusic: (ZenPhase, Long?) -> Unit) {
    val busy = state.changing || state.ending
    // A menu left open is for the phase it was opened in.
    var open by remember(state.phase) { mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy) open = false }
    val preset = state.preset
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    enabled = !busy,
                    onClickLabel = stringResource(R.string.zen_music_change),
                    role = Role.DropdownList,
                ) { open = true }
                .heightIn(min = 52.dp)
                .graphicsLayer { alpha = if (busy) DISABLED_ALPHA else 1f },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Layers,
                contentDescription = stringResource(R.string.zen_music),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Row(Modifier.weight(1f)) {
                Text(
                    // As it is called now; one deleted since keeps the name the session knows.
                    if (preset == null) stringResource(R.string.zen_music_none)
                    else presets.firstOrNull { it.id == preset.id }?.name ?: preset.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .alignByBaseline(),
                )
                // Why the phase is quiet with a preset set.
                if (preset != null && state.silent) {
                    Text(
                        " · " + pluralStringResource(R.plurals.songs_count, 0, 0),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PresetMenu(
            open = open && !busy,
            onDismiss = { open = false },
            presetId = preset?.id,
            presets = presets,
            onPick = { onMusic(state.phase, it) },
            onNone = { onMusic(state.phase, null) },
        )
    }
}

/** How faint a row that can't be used is, like the buttons under it. */
private const val DISABLED_ALPHA = 0.38f

/** One of the panel's rows between the session's state and its buttons: a setting, on or off. */
@Composable
private fun ZenPanelSwitch(icon: ImageVector, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Pause and skip side by side, sharing the width; End on a line of its own below. */
@Composable
private fun ZenPanelButtons(state: ZenState, actions: ZenActions, onEnd: () -> Unit) {
    val busy = state.changing || state.ending
    Row(
        Modifier.fillMaxWidth(),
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
        onClick = onEnd,
        enabled = !state.ending,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Icon(Icons.Rounded.Stop, contentDescription = null)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(R.string.zen_end), maxLines = 1)
    }
}

/**
 * The digits style's page: the phase and round, the time in a ring (see [ZenDigits]), Tagi sitting
 * calmly, the song. Together they sit a little above the middle, the ring as large as the page
 * takes. Drawn on the app's own background; [safe] is kept clear.
 */
@Composable
private fun ZenDigitsPage(
    state: ZenState,
    song: Song?,
    isPlaying: Boolean,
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
                zenSong(state, song, isPlaying)?.let { playing ->
                    listOfNotNull(playing.title, playing.artist).filter { it.isNotBlank() }.joinToString(" · ")
                },
                Modifier.padding(horizontal = SIDE_PADDING),
            )
            Spacer(Modifier.weight(1.3f))
        }
    }
}

/** The song to name in a session: none in a quiet phase, unless the user plays something of their own. */
private fun zenSong(state: ZenState, song: Song?, isPlaying: Boolean): Song? =
    song?.takeUnless { state.silent && !isPlaying }

/** The song, named [text], on one line; that the phase is a quiet one when null. */
@Composable
private fun ZenSongLine(text: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text ?: stringResource(R.string.zen_quiet),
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
