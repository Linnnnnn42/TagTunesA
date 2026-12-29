package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.KeepBarsHidden
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenControls
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenEndDialog
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenPanelContent
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenShown
import io.github.linnnnnn42.tagtunesa.ui.screens.rememberShownZen
import io.github.linnnnnn42.tagtunesa.ui.screens.rememberZenShown
import io.github.linnnnnn42.tagtunesa.ui.theme.animateColorScheme
import kotlin.math.ceil

/** Zen mode, as the full player has it: a ring that shows how far the phase is ([ZenRing]), and its panel ([ZenSheet]). */
@Immutable
class PlayerZen(
    /** The running session; null when none runs. */
    val state: ZenState?,
    val keepScreenOn: Boolean,
    val presets: List<PresetCard>,
    val controls: ZenControls,
)

private val RingSize = 18.dp
private val RingStroke = 2.dp
private val RingTouchSize = 48.dp

/** From the ring's edge to that of what can be touched. */
private val RingMargin = (RingTouchSize - RingSize) / 2

/** The padding of the player's pages at the sides. */
private val PagePadding = 24.dp

/** As a wall of so many squares would be redrawn: 256 times in a phase, about each time the ring's end has gone half a pixel. */
private const val RING_UNITS = 2

private const val TRACK_ALPHA = 0.25f
private const val PAUSED_ALPHA = 0.45f

/**
 * At the end of the player's top bar while a Zen [session] runs: a ring that fills clockwise from the top as the
 * phase goes on, and begins anew with the next one. A tap opens the panel ([onClick]); drags are for the player.
 * It is drawn only as often as it changes to the eye, and stands still when the player isn't up ([running]).
 */
@Composable
internal fun ZenRing(
    session: ZenState?,
    palette: PlayerPalette,
    landscape: Boolean,
    running: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = rememberShownZen(session)
    AnimatedVisibility(
        visible = session != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .playerBars(landscape)
            .padding(end = PagePadding - RingMargin)
            // Its middle is that of the top bar. Upright what can be touched ends over the title, and begins in
            // the status bar's place; sideways there is only the screen's edge above.
            .offset(y = if (landscape) 0.dp else (TopBarHeight - RingTouchSize) / 2),
    ) {
        if (shown == null) return@AnimatedVisibility
        val zen = rememberZenShown(shown, RING_UNITS, running, mostTickMs = Long.MAX_VALUE)
        val description = ringDescription(zen)
        val color = animatedLineColor(palette)
        val alpha = animateFloatAsState(if (shown.paused && !shown.ending) PAUSED_ALPHA else 1f, label = "zen ring")
        Box(
            Modifier
                .size(RingTouchSize)
                .clickable(
                    interactionSource = null,
                    indication = ripple(bounded = false, radius = 20.dp, color = { color.value }),
                    enabled = session != null,
                    onClickLabel = stringResource(R.string.zen_controls_show),
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.TopCenter,
        ) {
            Canvas(
                Modifier
                    .padding(top = if (landscape) (TopBarHeight - RingSize) / 2 else RingMargin)
                    .size(RingSize)
                    .graphicsLayer { this.alpha = alpha.value },
            ) {
                val stroke = RingStroke.toPx()
                val corner = Offset(stroke / 2, stroke / 2)
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(color.value, 0f, 360f, false, corner, arc, alpha = TRACK_ALPHA, style = Stroke(stroke))
                val filled = 360f * zen.progress.value.coerceIn(0f, 1f)
                if (filled > 0f) {
                    // It empties clockwise too: its beginning goes after its end.
                    val start = if (zen.isClearing.value) -90f + 360f - filled else -90f
                    drawArc(color.value, start, filled, false, corner, arc, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
        }
    }
}

/** The phase and the time left, for a screen reader: in minutes, so that it doesn't change all the time. */
@Composable
private fun ringDescription(zen: ZenShown): String {
    val state = zen.state
    val minutes by remember(state, zen.progress) {
        derivedStateOf { ceil((1f - zen.progress.value) * state.phaseMs / 60_000f).toInt() }
    }
    val left = when {
        state.ending -> stringResource(R.string.zen_ending)
        state.changing -> null
        else -> stringResource(
            if (state.paused) R.string.zen_paused_left else R.string.zen_left,
            pluralStringResource(R.plurals.zen_minutes, minutes, minutes),
        )
    }
    return listOfNotNull(stringResource(R.string.zen_title), ZenService.statusLine(LocalContext.current, state), left).joinToString(", ")
}

/**
 * The session's panel over the player, in its colors: the one of Zen mode's own page (see [ZenPanelContent]), without the
 * song, which the player shows. It goes when the session does. [wide] for a phone on its side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ZenSheet(zen: PlayerZen, palette: PlayerPalette, wide: Boolean, onDismiss: () -> Unit) {
    val state = rememberShownZen(zen.state)
    if (state == null) {
        // Restored after the session had gone.
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val isOver = zen.state == null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(isOver) {
        if (!isOver) return@LaunchedEffect
        // Also when a finger holds it back.
        try {
            sheetState.hide()
        } finally {
            onDismiss()
        }
    }
    var confirmsEnd by rememberSaveable { mutableStateOf(false) }
    // Skipping a phase changes the song: the colors fade to the next one's, as the player's do.
    val base = MaterialTheme.colorScheme
    val colors = remember(palette.settled, base) { palette.settled.dialogColorScheme(base) }
    MaterialTheme(colorScheme = animateColorScheme(colors)) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            KeepBarsHidden()
            val scroll = rememberScrollState()
            ZenPanelContent(
                state = state,
                presets = zen.presets,
                keepScreenOn = zen.keepScreenOn,
                running = true,
                controls = zen.controls,
                onEnd = { confirmsEnd = true },
                wide = wide,
                modifier = Modifier
                    .fillMaxWidth()
                    // Only where it doesn't fit, with very large text.
                    .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                    .padding(start = PagePadding, end = PagePadding, bottom = 16.dp),
            )
        }
        if (confirmsEnd && !isOver) ZenEndDialog(state, onEnd = zen.controls.onEnd, onDismiss = { confirmsEnd = false })
    }
}
