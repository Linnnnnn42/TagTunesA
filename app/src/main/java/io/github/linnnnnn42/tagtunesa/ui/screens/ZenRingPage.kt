package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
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
import kotlin.math.roundToInt

/** In dp: about two pixels of most screens, or fewer. */
private const val SIZE_STEP = 0.5f
private const val FINE_STEP = 0.25f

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
            val isAligned by remember { derivedStateOf { style().isAligned } }
            SettingsRow(
                icon = Icons.Rounded.CenterFocusStrong,
                title = stringResource(R.string.zen_ring_align),
                modifier = Modifier
                    .clickable(enabled = !isAligned, role = Role.Button) {
                        onChange(style().aligned())
                        onChanged()
                    }
                    .alpha(if (isAligned) 0.38f else 1f),
            )
        }
    }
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
        Slider(
            value = now,
            onValueChange = { onChange(((it / step).roundToInt() * step).coerceIn(limits)) },
            onValueChangeFinished = onChanged,
            valueRange = limits,
            enabled = limits.endInclusive > limits.start,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = length
            },
        )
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
