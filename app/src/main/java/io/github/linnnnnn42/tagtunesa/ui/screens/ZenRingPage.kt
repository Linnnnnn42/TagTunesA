package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import io.github.linnnnnn42.tagtunesa.ui.components.HideStatusBar
import io.github.linnnnnn42.tagtunesa.ui.player.CameraOnScreen
import io.github.linnnnnn42.tagtunesa.ui.player.ZenRingSample
import io.github.linnnnnn42.tagtunesa.ui.player.cornerSizeInRange
import io.github.linnnnnn42.tagtunesa.ui.player.rememberCamera
import io.github.linnnnnn42.tagtunesa.ui.player.strokeInRange
import java.text.NumberFormat
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** In dp: about two pixels of most screens, or fewer. */
private const val SIZE_STEP = 0.5f
private const val FINE_STEP = 0.25f

/** A value this near a step, as a part of one, is on it. */
private const val STEP_SLACK = 0.001f

/** Where the ring is with [style], for the row that leads to its page. */
@Composable
internal fun zenRingSummary(style: ZenRingStyle): String = stringResource(
    if (style.place == ZenRingPlace.Camera && rememberCamera().value != null) R.string.zen_ring_camera else R.string.zen_ring_corner,
)

/**
 * The place, size and thickness of the ring that shows in the player how far Zen mode is. The ring itself is drawn
 * over the page where the player has it, see [ZenRingPreview]. [style] changes with every move of a finger on a
 * slider ([onChange]) and is to be kept once that is done ([onChanged]).
 */
@Composable
internal fun ZenRingPage(style: () -> ZenRingStyle, onChange: (ZenRingStyle) -> Unit, onChanged: () -> Unit) {
    val camera = rememberCamera().value
    val density = LocalDensity.current.density
    val place by remember(camera) {
        derivedStateOf { if (camera == null) ZenRingPlace.Corner else style().place }
    }
    if (camera != null) {
        SettingsSection(stringResource(R.string.zen_ring_place)) {
            Column(Modifier.selectableGroup()) {
                listOf(
                    Triple(ZenRingPlace.Corner, R.string.zen_ring_corner, Icons.Rounded.NorthEast),
                    Triple(ZenRingPlace.Camera, R.string.zen_ring_camera, Icons.Rounded.PhotoCamera),
                ).forEach { (option, label, icon) ->
                    SettingsRow(
                        icon = icon,
                        title = stringResource(label),
                        modifier = Modifier.selectable(
                            selected = place == option,
                            role = Role.RadioButton,
                            onClick = {
                                onChange(style().copy(place = option))
                                onChanged()
                            },
                        ),
                        trailing = { RadioButton(selected = place == option, onClick = null) },
                    )
                }
            }
        }
    }
    SettingsSection(stringResource(R.string.zen_ring_adjust)) {
        if (camera != null && place == ZenRingPlace.Camera) {
            CameraSliders(style, camera, density, onChange, onChanged)
        } else {
            RingSlider(
                label = stringResource(R.string.zen_ring_size),
                value = { style().cornerSizeInRange },
                range = { ZenRingStyle.CORNER_SIZES },
                step = SIZE_STEP,
                onChange = { onChange(style().copy(cornerSize = it)) },
                onChanged = onChanged,
            )
        }
        RingSlider(
            label = stringResource(R.string.zen_ring_stroke),
            value = { style().strokeInRange },
            range = { ZenRingStyle.STROKES },
            step = FINE_STEP,
            onChange = { onChange(style().copy(stroke = it)) },
            onChanged = onChanged,
        )
        if (camera != null && place == ZenRingPlace.Camera) {
            RestoreRow(Icons.Rounded.CenterFocusStrong, stringResource(R.string.zen_ring_align), { style().isAligned }) {
                onChange(style().aligned())
                onChanged()
            }
        } else {
            RestoreRow(Icons.Rounded.RestartAlt, stringResource(R.string.zen_ring_restore), { style().isDefaultInCorner }) {
                onChange(style().defaultInCorner())
                onChanged()
            }
        }
    }
}

/** Takes back what the sliders above it changed; dimmed while there is nothing to take back ([isRestored]). */
@Composable
private fun RestoreRow(icon: ImageVector, title: String, isRestored: () -> Boolean, onRestore: () -> Unit) {
    val isDone by remember { derivedStateOf(isRestored) }
    SettingsRow(
        icon = icon,
        title = title,
        modifier = Modifier
            .clickable(enabled = !isDone, role = Role.Button, onClick = onRestore)
            .alpha(if (isDone) 0.38f else 1f),
    )
}

/** Where the ring is around the hole, and how large: from the automatic result, within the room there is for it. */
@Composable
private fun CameraSliders(
    style: () -> ZenRingStyle,
    camera: CameraOnScreen,
    density: Float,
    onChange: (ZenRingStyle) -> Unit,
    onChanged: () -> Unit,
) {
    fun offset() = camera.offset(style(), density)
    fun room() = camera.offsets(camera.hole.size(style(), density), density)
    fun move(to: Offset) = onChange(camera.moved(style(), to))
    RingSlider(
        label = stringResource(R.string.zen_ring_across),
        value = { offset().x },
        range = { room().let { it.left..it.right } },
        step = FINE_STEP,
        onChange = { move(offset().copy(x = it)) },
        onChanged = onChanged,
        signed = true,
    )
    RingSlider(
        label = stringResource(R.string.zen_ring_down),
        value = { offset().y },
        range = { room().let { it.top..it.bottom } },
        step = FINE_STEP,
        onChange = { move(offset().copy(y = it)) },
        onChanged = onChanged,
        signed = true,
    )
    RingSlider(
        label = stringResource(R.string.zen_ring_size),
        value = { camera.hole.size(style(), density) },
        range = { camera.hole.sizes(density) },
        step = SIZE_STEP,
        onChange = { size ->
            style().let { onChange(it.copy(growth = size - camera.hole.fittingSize(it.strokeInRange, density))) }
        },
        onChanged = onChanged,
    )
}

/**
 * A length in dp, chosen in steps of [step]. [value] and [range] are functions so that a move of one slider is
 * nothing to the page around them.
 */
@Composable
private fun RingSlider(
    label: String,
    value: () -> Float,
    range: () -> ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    onChanged: () -> Unit,
    /** From a middle: what is more than 0 says so. */
    signed: Boolean = false,
) {
    val now = value()
    val limits = range()
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    // Not "-0".
    val shown = (now * 100).roundToInt() / 100f + 0f
    val length = stringResource(R.string.zen_ring_dp, (if (signed && shown > 0f) "+" else "") + numbers.format(shown))
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        // The slider says both.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(length, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // A screen reader and the keyboard move by a part of the whole length, which may be less than half a step; a
        // finger that hardly moves mustn't take one. What tells a finger is there from its first touch until the
        // slider is done with its drag, which it may be only after the finger has gone.
        val interactions = remember { MutableInteractionSource() }
        val isDragged by interactions.collectIsDraggedAsState()
        val touch = remember { SliderTouch() }
        Slider(
            value = now,
            onValueChange = { onChange(slidTo(it, now, step, limits, byFinger = touch.isOn || isDragged)) },
            onValueChangeFinished = onChanged,
            valueRange = limits,
            enabled = limits.endInclusive > limits.start,
            interactionSource = interactions,
            modifier = Modifier
                .pointerInput(touch) {
                    awaitPointerEventScope {
                        while (true) {
                            if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) {
                                touch.isOn = true
                            } else {
                                // A tap is the slider's in between.
                                awaitPointerEvent(PointerEventPass.Final)
                                touch.isOn = false
                            }
                        }
                    }
                }
                .semantics {
                    contentDescription = label
                    stateDescription = length
                },
        )
    }
}

/** Whether a finger is on a slider; nothing is drawn from it. */
private class SliderTouch {
    var isOn = false
}

/**
 * The value a slider at [now] goes to when it is moved to [raw]: the nearest one in steps of [step], within [limits].
 * Unless it is moved [byFinger], it goes at least to the next one that way.
 */
internal fun slidTo(raw: Float, now: Float, step: Float, limits: ClosedFloatingPointRange<Float>, byFinger: Boolean): Float {
    val nearest = ((raw / step).roundToInt() * step).coerceIn(limits)
    // Now may be between two steps, where the room ends.
    val steps = now / step
    return when {
        byFinger -> nearest
        raw > now && nearest <= now -> ((floor(steps + STEP_SLACK) + 1f) * step).coerceIn(limits)
        raw < now && nearest >= now -> ((ceil(steps - STEP_SLACK) - 1f) * step).coerceIn(limits)
        else -> nearest
    }
}

/**
 * While the ring's page is open ([visible]): the ring at its place on the screen, over the whole page, and the status
 * bar out of its way as in the player.
 */
@Composable
internal fun ZenRingPreview(visible: Boolean, style: () -> ZenRingStyle) {
    HideStatusBar(hidden = visible)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize()) {
            ZenRingSample(style, rememberCamera().value, MaterialTheme.colorScheme.primary)
        }
    }
}
