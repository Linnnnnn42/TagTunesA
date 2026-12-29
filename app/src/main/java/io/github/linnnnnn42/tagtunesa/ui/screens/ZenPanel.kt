package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.zenClock
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.KeepBarsHidden

/** What a running session's panel does, see [ZenPanelContent]. */
class ZenControls(
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onSkip: () -> Unit,
    /** Ends the session; asked about first, see [ZenEndDialog]. */
    val onEnd: () -> Unit,
    /** Changes the music of the running session's phase, the one given. */
    val onMusic: (ZenPhase, ZenMusicChoice) -> Unit,
    val onKeepScreenOn: (Boolean) -> Unit,
)

/**
 * What is on a session's panel, on its own page and over the full player: the phase and the time left, the phase's
 * music, to change it, a switch to keep the screen on, and the session's buttons. The time counts down while
 * [running], when the panel can be seen.
 */
@Composable
internal fun ZenPanelContent(
    state: ZenState,
    presets: List<PresetCard>,
    keepScreenOn: Boolean,
    running: Boolean,
    controls: ZenControls,
    /** The end button: to ask with [ZenEndDialog]. */
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    /** In two columns, for a low window: the time over the buttons, and the rest beside them. */
    wide: Boolean = false,
    /** Under the phase, the song, where nothing else on the screen names it. */
    song: (@Composable () -> Unit)? = null,
) {
    @Composable
    fun Settings() {
        ZenPanelMusic(state, presets, onMusic = controls.onMusic)
        ZenPanelSwitch(
            icon = Icons.Rounded.LightMode,
            title = stringResource(R.string.zen_keep_screen_on),
            checked = keepScreenOn,
            onChange = controls.onKeepScreenOn,
        )
    }
    if (wide) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                ZenPanelStatus(state, running, song)
                Spacer(Modifier.height(12.dp))
                ZenPanelButtons(state, controls, onEnd)
            }
            Column(Modifier.weight(1f)) { Settings() }
        }
        return
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ZenPanelStatus(state, running, song)
        Spacer(Modifier.height(8.dp))
        Settings()
        Spacer(Modifier.height(8.dp))
        ZenPanelButtons(state, controls, onEnd)
    }
}

/**
 * Whether the screen stays on for the session in [state], as [wanted] on its panel: where it [shows], which is its own page,
 * or the full player over it or over any other page, and only while it runs.
 */
internal fun keepsScreenOn(state: ZenState?, wanted: Boolean, shows: Boolean): Boolean =
    wanted && shows && state != null && !state.paused

/** Asks before the session in [state] is ended. */
@Composable
internal fun ZenEndDialog(state: ZenState, onEnd: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            KeepBarsHidden()
            Text(stringResource(R.string.zen_end_title))
        },
        text = { Text(stringResource(if (state.endRings) R.string.zen_end_text else R.string.zen_end_text_silent)) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onEnd()
            }) { Text(stringResource(R.string.zen_end)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** The panel's top: the phase and round with the time left, the [song] under them. */
@Composable
private fun ZenPanelStatus(state: ZenState, running: Boolean, song: (@Composable () -> Unit)?) {
    val context = LocalContext.current
    val remaining = rememberZenRemaining(state, running)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                ZenService.statusLine(context, state),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (song != null) {
                Spacer(Modifier.height(4.dp))
                song()
            }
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
internal fun zenNote(state: ZenState): String? = when {
    state.ending -> stringResource(R.string.zen_ending)
    state.paused -> stringResource(R.string.zen_paused)
    else -> null
}

/**
 * The panel's row with the current phase's music, picked anew from a menu, for this session only.
 * It is one line high whatever it says, so nothing in the panel moves as the music changes.
 */
@Composable
private fun ZenPanelMusic(state: ZenState, presets: List<PresetCard>, onMusic: (ZenPhase, ZenMusicChoice) -> Unit) {
    val busy = state.changing || state.ending
    // A menu left open is for the phase it was opened in.
    var open by remember(state.phase) { mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy) open = false }
    val preset = state.preset
    val choice = when {
        preset != null -> ZenMusicChoice.Preset(preset.id)
        state.keeps -> ZenMusicChoice.Keep
        else -> ZenMusicChoice.None
    }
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
                    if (preset == null) stringResource(choice.title)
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
        MusicMenu(
            open = open && !busy,
            onDismiss = { open = false },
            choice = choice,
            presets = presets,
            onPick = { onMusic(state.phase, it) },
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
private fun ZenPanelButtons(state: ZenState, controls: ZenControls, onEnd: () -> Unit) {
    val busy = state.changing || state.ending
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = if (state.paused) controls.onResume else controls.onPause,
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
        OutlinedButton(onClick = controls.onSkip, enabled = !busy, modifier = Modifier.weight(1f)) {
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
