package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDurations
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenRounds
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import kotlinx.coroutines.delay

/**
 * Zen mode's setup: the cycle as a timeline, start bell -> focus -> end bell -> break, then back
 * to the top for the next round, one card per stage, each edited in place.
 */
@Composable
internal fun ZenSetup(
    config: ZenConfig,
    presets: List<PresetCard>,
    preview: ZenBellPreview,
    onUpdate: ((ZenConfig) -> ZenConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp)) {
        BellStage(ZenBellKind.Start, config.startBell, preview, first = true) { bell ->
            onUpdate { it.copy(startBell = bell) }
        }
        PhaseStage(ZenPhaseKind.Focus, config.focus, presets) { stage -> onUpdate { it.copy(focus = stage) } }
        BellStage(ZenBellKind.End, config.endBell, preview) { bell -> onUpdate { it.copy(endBell = bell) } }
        PhaseStage(ZenPhaseKind.Rest, config.rest, presets) { stage -> onUpdate { it.copy(rest = stage) } }
        RoundsStage(config.rounds) { rounds -> onUpdate { it.copy(rounds = rounds) } }
    }
}

/**
 * One stage of the timeline: a dot with its icon on the line on the left, its card on the right.
 * The line runs on below to the next stage, except after the [last].
 */
@Composable
private fun TimelineStage(
    icon: ImageVector,
    title: String,
    first: Boolean = false,
    last: Boolean = false,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.height(IntrinsicSize.Min)) {
        Box(
            Modifier
                .width(40.dp)
                .fillMaxHeight()
                .drawBehind {
                    val x = size.width / 2
                    val dot = 20.dp.toPx() + 8.dp.toPx()
                    val stroke = 2.dp.toPx()
                    if (!first) drawLine(line, Offset(x, 0f), Offset(x, dot), stroke)
                    if (!last) drawLine(line, Offset(x, dot), Offset(x, size.height), stroke)
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (last) 0.dp else 12.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 10.dp)) {
                Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    trailing()
                }
                content()
            }
        }
    }
}

@Composable
private fun BellStage(
    kind: ZenBellKind,
    bell: ZenBell,
    preview: ZenBellPreview,
    first: Boolean = false,
    onChange: (ZenBell) -> Unit,
) {
    val context = LocalContext.current
    val title = stringResource(if (kind == ZenBellKind.Start) R.string.zen_bell_start else R.string.zen_bell_end)
    val picker = rememberLauncherForActivityResult(SystemSoundPicker(title)) { picked ->
        val uri = picked ?: return@rememberLauncherForActivityResult
        onChange(bell.copy(soundUri = uri.toString(), soundName = ZenBellPlayer.titleOf(context, uri.toString())))
    }
    TimelineStage(
        icon = if (kind == ZenBellKind.Start) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
        title = title,
        first = first,
        trailing = {
            Switch(
                checked = bell.enabled,
                onCheckedChange = { onChange(bell.copy(enabled = it)) },
                modifier = Modifier.padding(end = 8.dp),
            )
        },
    ) {
        if (!bell.enabled) {
            Text(
                stringResource(R.string.zen_bell_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TimelineStage
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val name = when {
                bell.soundUri == null -> stringResource(
                    if (kind == ZenBellKind.Start) R.string.zen_bell_builtin_start else R.string.zen_bell_builtin_end,
                )
                bell.soundName != null -> stringResource(R.string.zen_bell_system, bell.soundName)
                else -> stringResource(R.string.zen_bell_system_unknown)
            }
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val ringing = preview.ringing == kind
            IconButton(onClick = { if (ringing) preview.stop() else preview.ring(kind, bell) }) {
                Icon(
                    if (ringing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.zen_bell_preview),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.zen_bell_change),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.zen_bell_use_builtin)) },
                        leadingIcon = { if (bell.soundUri == null) Icon(Icons.Rounded.Check, contentDescription = null) },
                        onClick = {
                            menu = false
                            onChange(bell.copy(soundUri = null, soundName = null))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.zen_bell_use_system)) },
                        leadingIcon = { if (bell.soundUri != null) Icon(Icons.Rounded.Check, contentDescription = null) },
                        onClick = {
                            menu = false
                            picker.launch(bell.soundUri)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PhaseStage(
    kind: ZenPhaseKind,
    stage: ZenStage,
    presets: List<PresetCard>,
    onChange: (ZenStage) -> Unit,
) {
    val title = stringResource(if (kind == ZenPhaseKind.Focus) R.string.zen_phase_focus else R.string.zen_phase_rest)
    var typing by rememberSaveable { mutableStateOf(false) }
    // Read by the held buttons, which keep stepping from the latest value.
    val current by rememberUpdatedState(stage)
    TimelineStage(
        icon = if (kind == ZenPhaseKind.Focus) Icons.Rounded.SelfImprovement else Icons.Rounded.Spa,
        title = title,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            RepeatingButton(
                icon = Icons.Rounded.Remove,
                description = stringResource(R.string.zen_minutes_less),
                enabled = stage.minutes > ZenDurations.MIN,
                onStep = { onChange(current.copy(minutes = ZenDurations.stepDown(current.minutes))) },
            )
            Column(
                Modifier
                    .widthIn(min = 112.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = stringResource(R.string.zen_minutes_edit)) { typing = true }
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stage.minutes.toString(),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.zen_minutes_unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RepeatingButton(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.zen_minutes_more),
                enabled = stage.minutes < ZenDurations.MAX,
                onStep = { onChange(current.copy(minutes = ZenDurations.stepUp(current.minutes))) },
            )
        }
        HorizontalDivider(Modifier.padding(top = 10.dp, end = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.zen_music), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(
                checked = stage.music,
                onCheckedChange = { onChange(stage.copy(music = it)) },
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        if (stage.music) {
            PresetPicker(stage.presetId, presets) { onChange(stage.copy(presetId = it)) }
        } else {
            Text(
                stringResource(R.string.zen_music_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (typing) {
        MinutesDialog(
            title = stringResource(R.string.zen_minutes_dialog_title, title),
            minutes = stage.minutes,
            onDismiss = { typing = false },
            onConfirm = {
                typing = false
                onChange(stage.copy(minutes = it))
            },
        )
    }
}

/** The preset a phase plays, picked from a menu; a word when it is missing or has no songs. */
@Composable
private fun PresetPicker(presetId: Long?, presets: List<PresetCard>, onPick: (Long) -> Unit) {
    val preset = presets.firstOrNull { it.id == presetId }
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
        ) {
            Row(
                Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        preset?.name ?: stringResource(R.string.zen_preset_pick),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (preset != null) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (preset != null) {
                        Text(
                            pluralStringResource(R.plurals.songs_count, preset.songs.size, preset.songs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            presets.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                pluralStringResource(R.plurals.songs_count, item.songs.size, item.songs.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = { if (item.id == presetId) Icon(Icons.Rounded.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onPick(item.id)
                    },
                )
            }
        }
    }
    val warning = when {
        preset == null -> R.string.zen_preset_missing
        preset.songs.isEmpty() -> R.string.zen_preset_empty
        else -> null
    }
    if (warning != null) {
        Row(Modifier.padding(top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Back to the top of the timeline, so many times: the number of rounds, or no limit. */
@Composable
private fun RoundsStage(rounds: Int?, onChange: (Int?) -> Unit) {
    // The number to go back to when "no limit" is turned off again.
    var lastCount by rememberSaveable { mutableIntStateOf(rounds ?: ZenRounds.DEFAULT) }
    LaunchedEffect(rounds) { if (rounds != null) lastCount = rounds }
    val count = rounds ?: lastCount
    TimelineStage(
        icon = Icons.Rounded.Repeat,
        title = stringResource(R.string.zen_rounds),
        last = true,
        trailing = {
            FilterChip(
                selected = rounds == null,
                onClick = { onChange(if (rounds == null) lastCount else null) },
                label = { Text(stringResource(R.string.zen_rounds_unlimited)) },
                leadingIcon = if (rounds == null) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                modifier = Modifier.padding(end = 8.dp),
            )
        },
    ) {
        val current by rememberUpdatedState(count)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            RepeatingButton(
                icon = Icons.Rounded.Remove,
                description = stringResource(R.string.zen_rounds_less),
                enabled = count > ZenRounds.MIN,
                onStep = { onChange(ZenRounds.stepDown(current)) },
            )
            Text(
                count.toString(),
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = if (rounds == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(min = 112.dp),
                textAlign = TextAlign.Center,
            )
            RepeatingButton(
                icon = Icons.Rounded.Add,
                description = stringResource(R.string.zen_rounds_more),
                enabled = count < ZenRounds.MAX,
                onStep = { onChange(ZenRounds.stepUp(current)) },
            )
        }
    }
}

/**
 * A − or + button: a tap is one step; held down, it keeps stepping, faster and faster, until let
 * go. [onStep] is read afresh at each step.
 */
@Composable
private fun RepeatingButton(icon: ImageVector, description: String, enabled: Boolean, onStep: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    val canStep by rememberUpdatedState(enabled)
    // Whether this press already stepped by being held, so letting go doesn't step once more.
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        held = false
        delay(HOLD_DELAY_MS)
        var interval = REPEAT_START_MS
        while (canStep) {
            held = true
            step()
            delay(interval)
            interval = (interval - REPEAT_SPEEDUP_MS).coerceAtLeast(REPEAT_FASTEST_MS)
        }
    }
    FilledTonalIconButton(
        onClick = {
            if (!held) step()
            held = false
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(icon, contentDescription = description)
    }
}

private const val HOLD_DELAY_MS = 400L
private const val REPEAT_START_MS = 180L
private const val REPEAT_SPEEDUP_MS = 15L
private const val REPEAT_FASTEST_MS = 60L

/** Typing a phase's length: any whole number of minutes from 1 to 180. */
@Composable
private fun MinutesDialog(title: String, minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(minutes.toString()) }
    val value = ZenDurations.parse(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { typed -> text = typed.filter { it in '0'..'9' }.take(3) },
                singleLine = true,
                suffix = { Text(stringResource(R.string.zen_minutes_unit)) },
                supportingText = { Text(stringResource(R.string.zen_minutes_hint)) },
                isError = text.isNotEmpty() && value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                keyboardActions = KeyboardActions(onDone = { value?.let(onConfirm) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { value?.let(onConfirm) }, enabled = value != null) {
                Text(stringResource(R.string.alert_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** Android's own sound picker, for a bell: notification sounds, with the current one ticked. */
private class SystemSoundPicker(private val title: String) : ActivityResultContract<String?, Uri?>() {
    override fun createIntent(context: Context, input: String?): Intent =
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
            .apply { if (input != null) putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, input.toUri()) }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        return IntentCompat.getParcelableExtra(intent, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    }
}
