package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZEN_NEW_LOOP_BLOCKS
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenDurations
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenItem
import io.github.linnnnnn42.tagtunesa.domain.ZenLoop
import io.github.linnnnnn42.tagtunesa.domain.ZenLoops
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenRounds
import io.github.linnnnnn42.tagtunesa.domain.ZenRow
import io.github.linnnnnn42.tagtunesa.domain.ZenRows
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.ZenWalk
import io.github.linnnnnn42.tagtunesa.domain.addBell
import io.github.linnnnnn42.tagtunesa.domain.addLoop
import io.github.linnnnnn42.tagtunesa.domain.addPhase
import io.github.linnnnnn42.tagtunesa.domain.choice
import io.github.linnnnnn42.tagtunesa.domain.room
import io.github.linnnnnn42.tagtunesa.domain.setTimes
import io.github.linnnnnn42.tagtunesa.domain.unwrap
import io.github.linnnnnn42.tagtunesa.domain.updateBlock
import io.github.linnnnnn42.tagtunesa.domain.with
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import kotlinx.coroutines.delay

/**
 * Zen mode's setup: the flow as a timeline of blocks, each a row that opens in place to be edited,
 * one at a time, and is dragged by its handle into any order, loops included. Under them a block is
 * added, and the whole flow set to repeat. [onDelete] deletes the block or loop of an id.
 */
@Composable
internal fun ZenSetup(
    flow: ZenFlow,
    presets: List<PresetCard>,
    preview: ZenBellPreview,
    onUpdate: ((ZenFlow) -> ZenFlow) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val arranger = rememberZenArranger(scroll) { from, to ->
        // Changed since, and not shown yet: the change stays, the move goes.
        onUpdate { if (it.items == from) it.copy(items = to) else it }
    }
    // The key of the row that is open.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val own = remember(flow.items) { ZenRows.of(flow.items) }
    // Once its row is gone nothing is: a new one may come to have the same key.
    SideEffect { if (open != null && open != REPEAT_KEY && own.none { it.key == open }) open = null }
    val leftOut = remember(flow) { ZenWalk.neverPlayed(flow) }
    val inLoops = remember(own) { ZenRows.inLoops(own) }
    Column(
        modifier
            .verticalScroll(scroll)
            .padding(top = 4.dp, bottom = 16.dp),
    ) {
        ZenArrangement(arranger, own) { row ->
            val key = row.key
            val stage = StageScope(
                open = open == key,
                onOpen = { open = if (open == key) null else key },
                dragged = arranger.dragged == key,
                handle = Modifier.zenHandle(arranger, key, own, onStart = { open = null }),
                moves = moveActions(own, key, onUpdate),
            )
            when (row) {
                is ZenRow.LoopHead -> LoopStage(row, stage, onUpdate, onDelete)
                is ZenRow.LoopFoot -> Spacer(Modifier.height(6.dp + ZEN_ROW_GAP))
                is ZenRow.Block -> {
                    val block = row.block
                    val place = stringResource(
                        if (key in inLoops) R.string.zen_block_place_loop else R.string.zen_block_place,
                        flow.blocks.indexOfFirst { it.id == block.id } + 1,
                        flow.blocks.size,
                    )
                    val delete = {
                        open = null
                        onDelete(block.id)
                    }
                    when (block) {
                        is ZenPhaseBlock -> PhaseStage(block, stage, place, block.id in leftOut, presets, delete) { next ->
                            onUpdate { it.updateBlock(block.id) { old -> (old as ZenPhaseBlock).copy(stage = next) } }
                        }
                        is ZenBellBlock -> BellStage(block, stage, place, preview, delete) { next ->
                            onUpdate { it.updateBlock(block.id) { next } }
                        }
                    }
                }
            }
        }
        AddStage(flow, onUpdate)
        RepeatStage(flow.repeats, open == REPEAT_KEY, { open = if (open == REPEAT_KEY) null else REPEAT_KEY }) { repeats ->
            onUpdate { it.copy(repeats = repeats) }
        }
    }
}

private const val REPEAT_KEY = "repeat"

/** What a row of the timeline has from the page: whether it is open or dragged, and how it is. */
private class StageScope(
    val open: Boolean,
    val onOpen: () -> Unit,
    val dragged: Boolean = false,
    /** For its handle: what drags it. */
    val handle: Modifier? = null,
    /** The moves a screen reader offers in place of dragging. */
    val moves: List<CustomAccessibilityAction> = emptyList(),
)

/** Moving the row of [key] a place up and down, into and out of loops, where it can. */
@Composable
private fun moveActions(rows: List<ZenRow>, key: String, onUpdate: ((ZenFlow) -> ZenFlow) -> Unit): List<CustomAccessibilityAction> {
    val up = stringResource(R.string.zen_block_up)
    val down = stringResource(R.string.zen_block_down)
    return remember(rows, key, up, down, onUpdate) {
        listOf(up to true, down to false).mapNotNull { (label, isUp) ->
            val moved = ZenRows.step(rows, key, isUp) ?: return@mapNotNull null
            CustomAccessibilityAction(label) {
                onUpdate { it.copy(items = ZenRows.items(moved)) }
                true
            }
        }
    }
}

/** One row of the timeline: a dot with its [icon] on the line on the left, its card on the right. */
@Composable
private fun TimelineRow(icon: ImageVector, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = ZEN_ROW_GAP),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .padding(top = ZEN_DOT_Y - DOT_SIZE / 2)
                .size(DOT_SIZE),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

private val DOT_SIZE = 36.dp

/**
 * A stage's card: its [title] and [summary] in one row with its handle, and what edits it under them
 * once open. A tap on the row opens and folds it. [actions] are for screen readers.
 */
@Composable
private fun StageCard(
    title: String,
    summary: String,
    stage: StageScope,
    description: String? = null,
    faint: Boolean = false,
    actions: List<CustomAccessibilityAction> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shadow by animateDpAsState(if (stage.dragged) 8.dp else 0.dp, label = "zen card shadow")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = shadow,
    ) {
        Column {
            StageHead(stage, description, actions) {
                Column(
                    Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (faint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StageBody(stage.open, content)
        }
    }
}

/** The row of a stage that is always there: a tap opens and folds it, its handle at the end. */
@Composable
private fun StageHead(
    stage: StageScope,
    description: String?,
    actions: List<CustomAccessibilityAction>,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                onClickLabel = stringResource(if (stage.open) R.string.zen_block_fold else R.string.zen_block_open),
                onClick = stage.onOpen,
            )
            .semantics {
                if (description != null) stateDescription = description
                customActions = stage.moves + actions
            }
            .heightIn(min = ZEN_DOT_Y * 2)
            .padding(start = 16.dp, end = if (stage.handle == null) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        if (stage.handle != null) {
            Box(stage.handle.size(48.dp), contentAlignment = Alignment.Center) {
                // Screen readers have the moves as actions of the row.
                Icon(Icons.Rounded.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What edits a stage, unfolding under its row while it is [open]. */
@Composable
private fun StageBody(open: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp), content = content)
    }
}

/** The button at the foot of an open block that deletes it. */
@Composable
private fun ColumnScope.DeleteButton(onDelete: () -> Unit) {
    TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) {
        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.alert_delete))
    }
}

@Composable
private fun deleteAction(onDelete: () -> Unit) = CustomAccessibilityAction(stringResource(R.string.alert_delete)) {
    onDelete()
    true
}

/** A setting of an open stage, on or off. */
@Composable
private fun StageSwitch(icon: ImageVector, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

private val ZenBellKind.title: Int
    get() = if (this == ZenBellKind.Start) R.string.zen_bell_start else R.string.zen_bell_end

@Composable
private fun BellStage(
    block: ZenBellBlock,
    stage: StageScope,
    place: String,
    preview: ZenBellPreview,
    onDelete: () -> Unit,
    onChange: (ZenBellBlock) -> Unit,
) {
    val context = LocalContext.current
    val bell = block.bell
    val title = stringResource(block.kind.title)
    fun change(bell: ZenBell) = onChange(block.copy(bell = bell))
    val picker = rememberLauncherForActivityResult(SystemSoundPicker(title)) { picked ->
        val uri = picked ?: return@rememberLauncherForActivityResult
        change(bell.copy(soundUri = uri.toString(), soundName = ZenBellPlayer.titleOf(context, uri.toString())))
    }
    val sound = when {
        bell.soundUri == null -> stringResource(
            if (block.kind == ZenBellKind.Start) R.string.zen_bell_builtin_start else R.string.zen_bell_builtin_end,
        )
        bell.soundName != null -> stringResource(R.string.zen_bell_system, bell.soundName)
        else -> stringResource(R.string.zen_bell_system_unknown)
    }
    TimelineRow(if (block.kind == ZenBellKind.Start) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications) {
        StageCard(
            title = title,
            summary = if (bell.enabled) sound else stringResource(R.string.zen_bell_off),
            stage = stage,
            description = place,
            faint = !bell.enabled,
            actions = listOf(deleteAction(onDelete)),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZenBellKind.entries.forEach { kind ->
                    FilterChip(
                        selected = block.kind == kind,
                        onClick = { onChange(block.copy(kind = kind)) },
                        label = { Text(stringResource(kind.title)) },
                    )
                }
            }
            StageSwitch(Icons.Rounded.Notifications, stringResource(R.string.zen_bell_on), bell.enabled) { change(bell.copy(enabled = it)) }
            if (bell.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        sound,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val ringing = preview.ringing == block.id
                    IconButton(onClick = { if (ringing) preview.stop() else preview.ring(block) }) {
                        Icon(
                            if (ringing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.zen_bell_preview),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SoundMenu(
                        system = bell.soundUri != null,
                        onBuiltIn = { change(bell.copy(soundUri = null, soundName = null)) },
                        onSystem = { picker.launch(bell.soundUri) },
                    )
                }
            }
            DeleteButton(onDelete)
        }
    }
}

/** The button that changes a bell's sound: the built-in one, or one of the system's. */
@Composable
private fun SoundMenu(system: Boolean, onBuiltIn: () -> Unit, onSystem: () -> Unit) {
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
                leadingIcon = { if (!system) Icon(Icons.Rounded.Check, contentDescription = null) },
                onClick = {
                    menu = false
                    onBuiltIn()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zen_bell_use_system)) },
                leadingIcon = { if (system) Icon(Icons.Rounded.Check, contentDescription = null) },
                onClick = {
                    menu = false
                    onSystem()
                },
            )
        }
    }
}

/** What the block or loop is called. */
internal val ZenItem.title: Int
    get() = when (this) {
        is ZenPhaseBlock -> kind.title
        is ZenBellBlock -> kind.title
        is ZenLoop -> R.string.zen_loop
    }

private val ZenPhaseKind.title: Int
    get() = if (this == ZenPhaseKind.Focus) R.string.zen_phase_focus else R.string.zen_phase_rest

private val ZenPhaseKind.icon: ImageVector
    get() = if (this == ZenPhaseKind.Focus) Icons.Rounded.SelfImprovement else Icons.Rounded.Spa

/** A focus or a break; one [leftOut] never comes in the flow as it is. */
@Composable
private fun PhaseStage(
    block: ZenPhaseBlock,
    scope: StageScope,
    place: String,
    leftOut: Boolean,
    presets: List<PresetCard>,
    onDelete: () -> Unit,
    onChange: (ZenStage) -> Unit,
) {
    val stage = block.stage
    val title = stringResource(block.kind.title)
    var typing by rememberSaveable { mutableStateOf(false) }
    // Read by the held buttons, which keep stepping from the latest value.
    val current by rememberUpdatedState(stage)
    val choice = stage.choice(presets.map { it.id })
    val music = when {
        leftOut -> stringResource(R.string.zen_block_left_out)
        choice is ZenMusicChoice.Preset -> presets.first { it.id == choice.id }.name
        choice == ZenMusicChoice.None -> stringResource(R.string.zen_block_no_music)
        else -> stringResource(R.string.zen_block_keep_music)
    }
    TimelineRow(block.kind.icon) {
        StageCard(
            title = title,
            summary = stringResource(R.string.zen_block_summary, stage.minutes, music),
            stage = scope,
            description = place,
            faint = leftOut,
            actions = listOf(deleteAction(onDelete)),
        ) {
            if (leftOut) {
                InfoLine(stringResource(R.string.zen_block_left_out_note))
                Spacer(Modifier.height(8.dp))
            }
            Stepper(
                less = stringResource(R.string.zen_minutes_less),
                more = stringResource(R.string.zen_minutes_more),
                canLess = stage.minutes > ZenDurations.MIN,
                canMore = stage.minutes < ZenDurations.MAX,
                onLess = { onChange(current.copy(minutes = ZenDurations.stepDown(current.minutes))) },
                onMore = { onChange(current.copy(minutes = ZenDurations.stepUp(current.minutes))) },
            ) {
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
            }
            HorizontalDivider(Modifier.padding(top = 10.dp, end = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            MusicPicker(choice, presets) { onChange(stage.with(it)) }
            DeleteButton(onDelete)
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

/** A loop's head, at the top of its frame: how many times it goes round, edited in place, and its menu. */
@Composable
private fun LoopStage(
    loop: ZenRow.LoopHead,
    stage: StageScope,
    onUpdate: ((ZenFlow) -> ZenFlow) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val times by rememberUpdatedState(loop.times)
    val unwrap = { onUpdate { it.unwrap(loop.id) } }
    val delete = { onDelete(loop.id) }
    val unwrapLabel = stringResource(R.string.zen_loop_unwrap)
    val deleteLabel = stringResource(R.string.zen_loop_delete)
    TimelineRow(Icons.Rounded.Loop) {
        Column {
            StageHead(
                stage,
                description = null,
                actions = listOf(
                    CustomAccessibilityAction(unwrapLabel) { unwrap(); true },
                    CustomAccessibilityAction(deleteLabel) { delete(); true },
                ),
            ) {
                Text(
                    stringResource(R.string.zen_loop),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    val spoken = pluralStringResource(R.plurals.zen_times, loop.times, loop.times)
                    Text(
                        stringResource(R.string.zen_loop_times, loop.times),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                            .semantics { contentDescription = spoken },
                    )
                }
                Spacer(Modifier.weight(1f))
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.zen_loop_more),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(unwrapLabel) },
                            leadingIcon = { Icon(Icons.Rounded.Deselect, contentDescription = null) },
                            onClick = {
                                menu = false
                                unwrap()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(deleteLabel) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = {
                                menu = false
                                delete()
                            },
                        )
                    }
                }
            }
            StageBody(stage.open) {
                CountStepper(
                    count = loop.times,
                    canLess = loop.times > ZenLoops.MIN,
                    canMore = loop.times < ZenLoops.MAX,
                    onLess = { onUpdate { it.setTimes(loop.id, ZenLoops.stepDown(times)) } },
                    onMore = { onUpdate { it.setTimes(loop.id, ZenLoops.stepUp(times)) } },
                )
            }
        }
    }
}

/** The button at the end of the timeline that adds a block there. */
@Composable
private fun AddStage(flow: ZenFlow, onUpdate: ((ZenFlow) -> ZenFlow) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    // Adding pushes the button down: the page follows, for the next one.
    val button = remember { BringIntoViewRequester() }
    var added by remember { mutableIntStateOf(0) }
    LaunchedEffect(added) { if (added > 0) button.bringIntoView() }
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = ZEN_LINE_X.toPx()
                drawLine(line, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
            .bringIntoViewRequester(button)
            .padding(start = 16.dp + DOT_SIZE + 12.dp, end = 16.dp, bottom = ZEN_ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FilledTonalButton(onClick = { menu = true }, enabled = flow.room > 0) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.zen_block_add))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun item(icon: ImageVector, title: Int, enabled: Boolean = true, add: (ZenFlow) -> ZenFlow) = DropdownMenuItem(
                    text = { Text(stringResource(title)) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    enabled = enabled,
                    onClick = {
                        menu = false
                        onUpdate(add)
                        added++
                    },
                )
                ZenPhaseKind.entries.forEach { kind -> item(kind.icon, kind.title) { it.addPhase(kind) } }
                item(Icons.Rounded.Notifications, R.string.zen_bell) { it.addBell() }
                item(Icons.Rounded.Loop, R.string.zen_loop, enabled = flow.room >= ZEN_NEW_LOOP_BLOCKS) { it.addLoop() }
            }
        }
        if (flow.room == 0) {
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.zen_block_full, ZenFlow.MAX_BLOCKS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The music of a phase, picked from a menu; a word when it is a preset without songs. */
@Composable
private fun MusicPicker(choice: ZenMusicChoice, presets: List<PresetCard>, onPick: (ZenMusicChoice) -> Unit) {
    val preset = (choice as? ZenMusicChoice.Preset)?.let { chosen -> presets.firstOrNull { it.id == chosen.id } }
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 12.dp, end = 8.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier
                    .clickable(
                        onClickLabel = stringResource(R.string.zen_music_change),
                        role = Role.DropdownList,
                    ) { open = true }
                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = stringResource(R.string.zen_music),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        preset?.name ?: stringResource(choice.title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MusicChoiceNote(choice, preset)
                }
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
        }
        MusicMenu(open, { open = false }, choice, presets, onPick)
    }
    if (preset != null && preset.songs.isEmpty()) {
        Spacer(Modifier.height(8.dp))
        InfoLine(stringResource(R.string.zen_preset_empty))
    }
}

/** What a choice of music is called; a preset has a name of its own. */
private val ZenMusicChoice.title: Int
    get() = if (this == ZenMusicChoice.None) R.string.zen_music_none else R.string.zen_music_keep

/** The small line under a choice of music: how many songs [preset] has, or what the choice does. */
@Composable
private fun MusicChoiceNote(choice: ZenMusicChoice, preset: PresetCard?) = Text(
    when {
        preset != null -> pluralStringResource(R.plurals.songs_count, preset.songs.size, preset.songs.size)
        choice == ZenMusicChoice.None -> stringResource(R.string.zen_music_none_note)
        else -> stringResource(R.string.zen_music_keep_note)
    },
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * The menu a phase's music is picked from, the one it has ([choice]) ticked: to keep what plays (with
 * [canKeep]), no music, then the presets.
 */
@Composable
internal fun MusicMenu(
    open: Boolean,
    onDismiss: () -> Unit,
    choice: ZenMusicChoice,
    presets: List<PresetCard>,
    onPick: (ZenMusicChoice) -> Unit,
    canKeep: Boolean = true,
) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        @Composable
        fun item(item: ZenMusicChoice, preset: PresetCard? = null) = DropdownMenuItem(
            text = {
                Column {
                    Text(preset?.name ?: stringResource(item.title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MusicChoiceNote(item, preset)
                }
            },
            leadingIcon = { if (item == choice) Icon(Icons.Rounded.Check, contentDescription = null) },
            onClick = {
                onDismiss()
                onPick(item)
            },
            modifier = Modifier.semantics { if (item == choice) selected = true },
        )
        if (canKeep) item(ZenMusicChoice.Keep)
        item(ZenMusicChoice.None)
        presets.forEach { item(ZenMusicChoice.Preset(it.id), it) }
    }
}

/** A quiet word about a stage. */
@Composable
private fun InfoLine(text: String) {
    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The foot of the timeline: how many times the whole flow is gone through, or no limit. */
@Composable
private fun RepeatStage(repeats: Int?, open: Boolean, onOpen: () -> Unit, onChange: (Int?) -> Unit) {
    // The number to go back to when "no limit" is turned off again.
    var lastCount by rememberSaveable { mutableIntStateOf(repeats ?: ZenRounds.DEFAULT) }
    LaunchedEffect(repeats) { if (repeats != null) lastCount = repeats }
    val count = repeats ?: lastCount
    val current by rememberUpdatedState(count)
    val line = MaterialTheme.colorScheme.outlineVariant
    TimelineRow(
        Icons.Rounded.Repeat,
        Modifier.drawBehind {
            val x = ZEN_LINE_X.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, ZEN_DOT_Y.toPx()), 2.dp.toPx())
        },
    ) {
        StageCard(
            title = stringResource(R.string.zen_repeat),
            summary = if (repeats == null) {
                stringResource(R.string.zen_rounds_unlimited)
            } else {
                pluralStringResource(R.plurals.zen_times, repeats, repeats)
            },
            stage = StageScope(open, onOpen),
        ) {
            CountStepper(
                count = count,
                canLess = count > ZenRounds.MIN,
                canMore = count < ZenRounds.MAX,
                faint = repeats == null,
                onLess = { onChange(ZenRounds.stepDown(current)) },
                onMore = { onChange(ZenRounds.stepUp(current)) },
            )
            FilterChip(
                selected = repeats == null,
                onClick = { onChange(if (repeats == null) lastCount else null) },
                label = { Text(stringResource(R.string.zen_rounds_unlimited)) },
                leadingIcon = if (repeats == null) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

/** How many times something repeats, large between its − and +. */
@Composable
private fun CountStepper(
    count: Int,
    canLess: Boolean,
    canMore: Boolean,
    onLess: () -> Unit,
    onMore: () -> Unit,
    faint: Boolean = false,
) {
    Stepper(stringResource(R.string.zen_times_less), stringResource(R.string.zen_times_more), canLess, canMore, onLess, onMore) {
        Text(
            count.toString(),
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            color = if (faint) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
            modifier = Modifier.widthIn(min = 112.dp),
            textAlign = TextAlign.Center,
        )
    }
}

/** A number, [value], between a − and a + button in the middle of the card. */
@Composable
private fun Stepper(
    less: String,
    more: String,
    canLess: Boolean,
    canMore: Boolean,
    onLess: () -> Unit,
    onMore: () -> Unit,
    value: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        RepeatingButton(Icons.Rounded.Remove, less, canLess, onLess)
        value()
        RepeatingButton(Icons.Rounded.Add, more, canMore, onMore)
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
