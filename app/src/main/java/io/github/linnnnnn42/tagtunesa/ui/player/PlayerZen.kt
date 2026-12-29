package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toOffset
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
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
import kotlin.math.roundToInt

/** Zen mode, as the full player has it: a ring that shows how far the phase is ([ZenRing]), and its panel ([ZenSheet]). */
@Immutable
class PlayerZen(
    /** The running session; null when none runs. */
    val state: ZenState?,
    val keepScreenOn: Boolean,
    val presets: List<PresetCard>,
    val controls: ZenControls,
    /** Where the ring is, and how large. */
    val ring: ZenRingStyle = ZenRingStyle(),
)

private val RingTouchSize = 48.dp

/** In the corner, from the edge of a ring of the usual size to that of what can be touched. */
private val RingMargin = (RingTouchSize - ZenRingStyle.CORNER_SIZE.dp) / 2

/** The padding of the player's pages at the sides. */
private val PagePadding = 24.dp

/** As a wall of so many squares would be redrawn: 256 times in a phase, about each time the ring's end has gone half a pixel. */
private const val RING_UNITS = 2

private const val TRACK_ALPHA = 0.25f
private const val PAUSED_ALPHA = 0.45f

/** The ring around the camera is gone once the player is this far from its place, and comes only then. */
private val CameraRingFade = 48.dp

/** How far the phase has come on the settings page, where no session has to run. */
private const val SAMPLE_PROGRESS = 0.65f

/**
 * While a Zen [session] runs: a ring that fills clockwise from the top as the phase goes on, and begins anew with the
 * next one. It is at the end of the player's top bar or around the camera, as [style] says. A tap opens the panel
 * ([onClick]); drags are for the player. It is drawn only as often as it changes to the eye, and stands still when
 * the player isn't up ([running]).
 *
 * The one in the corner moves with the player. The one around the camera stays with the hole while the player is
 * [below] its place, in pixels, and fades.
 */
@Composable
internal fun BoxScope.ZenRing(
    session: ZenState?,
    style: ZenRingStyle,
    palette: PlayerPalette,
    landscape: Boolean,
    running: Boolean,
    below: () -> Float,
    onClick: () -> Unit,
) {
    val shown = rememberShownZen(session)
    val camera = if (style.place == ZenRingPlace.Camera) rememberCamera().value else null
    AnimatedVisibility(
        visible = session != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = if (camera != null) Modifier.matchParentSize() else Modifier.align(Alignment.TopEnd).ringCorner(landscape) { style },
    ) {
        if (shown == null) return@AnimatedVisibility
        val zen = rememberZenShown(shown, RING_UNITS, running, mostTickMs = Long.MAX_VALUE)
        val description = ringDescription(zen)
        val color = animatedLineColor(palette)
        val alpha = animateFloatAsState(if (shown.paused && !shown.ending) PAUSED_ALPHA else 1f, label = "zen ring")
        val density = LocalDensity.current.density
        val touch = remember(camera, style, density) { camera?.touch(style, density)?.roundToIntRect() }
        // The camera's strip may cut what can be touched on one side only. The ripple is that of this square around the
        // ring's middle instead, whichever way the ring has been moved.
        val ring = remember(camera, style, density, touch) {
            if (touch == null) null else camera?.ring(style, density)?.let { it.copy(center = it.center - touch.topLeft.toOffset()) }
        }
        val square = remember(ring, density) { ring?.let { Rect(it.center, RingTouchSize.value * density / 2f).roundToIntRect() } }
        val interactions = remember { MutableInteractionSource() }
        Box(
            Modifier
                .then(if (touch != null) Modifier.placedAt(touch) { -below().roundToInt() } else Modifier.size(RingTouchSize))
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    // Not on the player's way out: the panel would come with the player the next time.
                    enabled = session != null && running,
                    onClickLabel = stringResource(R.string.zen_controls_show),
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = description },
        ) {
            Canvas(
                Modifier
                    .then(if (square != null) Modifier.placedAt(square) else Modifier.matchParentSize())
                    .indication(interactions, ripple(bounded = false, radius = 20.dp, color = { color.value }))
                    .graphicsLayer {
                        this.alpha = alpha.value * if (touch != null) cameraRingAlpha(below(), CameraRingFade.toPx()) else 1f
                    },
            ) {
                val shape = if (ring != null && square != null) {
                    ring.copy(center = ring.center - square.topLeft.toOffset())
                } else {
                    cornerRing(style)
                }
                drawRing(shape, color.value, zen.progress.value, zen.isClearing.value)
            }
        }
    }
}

/**
 * The ring as the player has it, with a sample of a phase, on a page as large as the screen; [style] is read only as
 * it is placed and drawn. The ring is around the camera where there is a hole for it ([camera]).
 */
@Composable
internal fun BoxScope.ZenRingSample(style: () -> ZenRingStyle, camera: CameraOnScreen?, color: Color) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isAroundCamera by remember(camera) { derivedStateOf { camera != null && style().place == ZenRingPlace.Camera } }
    if (isAroundCamera && camera != null) {
        Canvas(Modifier.matchParentSize()) { drawRing(camera.ring(style(), density), color, SAMPLE_PROGRESS) }
    } else {
        Canvas(Modifier.align(Alignment.TopEnd).ringCorner(landscape, style).size(RingTouchSize)) {
            drawRing(cornerRing(style()), color, SAMPLE_PROGRESS)
        }
    }
}

/** For what can be touched of the ring in the corner, which is in its middle; [style] is read only as it is placed. */
@Composable
private fun Modifier.ringCorner(landscape: Boolean, style: () -> ZenRingStyle): Modifier = this
    .playerBars(landscape)
    .padding(end = PagePadding - RingMargin)
    .offset {
        if (landscape) {
            // As far from the screen's top as from its side. The title begins just below a ring of the usual size,
            // so a larger one is further out in the corner.
            val out = ((style().cornerSizeInRange - ZenRingStyle.CORNER_SIZE) / 2f).coerceAtLeast(0f).dp.roundToPx()
            IntOffset(out, (PagePadding - RingMargin).roundToPx() - out)
        } else {
            // Its middle is that of the top bar: what can be touched ends over the title, and begins in the status
            // bar's place.
            IntOffset(0, ((TopBarHeight - RingTouchSize) / 2).roundToPx())
        }
    }

private fun DrawScope.cornerRing(style: ZenRingStyle) =
    RingShape(center, style.cornerSizeInRange.dp.toPx() / 2f, style.strokeInRange.dp.toPx())

private fun DrawScope.drawRing(ring: RingShape, color: Color, progress: Float, isClearing: Boolean = false) {
    val stroke = ring.stroke
    val arc = ring.bounds.deflate(stroke / 2)
    drawArc(color, 0f, 360f, false, arc.topLeft, arc.size, alpha = TRACK_ALPHA, style = Stroke(stroke))
    val filled = 360f * progress.coerceIn(0f, 1f)
    if (filled <= 0f) return
    // It empties clockwise too: its beginning goes after its end.
    val start = if (isClearing) -90f + 360f - filled else -90f
    drawArc(color, start, filled, false, arc.topLeft, arc.size, style = Stroke(stroke, cap = StrokeCap.Round))
}

/** At [bounds] in a parent it takes all the room of, moved down by [down], which is read only as it is placed. */
private fun Modifier.placedAt(bounds: IntRect, down: () -> Int = { 0 }): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(bounds.width, bounds.height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(bounds.left, bounds.top + down()) }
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
