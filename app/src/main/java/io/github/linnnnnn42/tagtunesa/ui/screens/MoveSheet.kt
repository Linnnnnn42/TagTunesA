package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.res.Resources
import android.os.Build
import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.library.LastMove
import io.github.linnnnnn42.tagtunesa.data.library.MoveOutcome
import io.github.linnnnnn42.tagtunesa.data.library.MoveProgress
import io.github.linnnnnn42.tagtunesa.data.library.MoveResult
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.MovePreview
import io.github.linnnnnn42.tagtunesa.ui.MoveData
import io.github.linnnnnn42.tagtunesa.ui.MoveViewModel
import kotlinx.coroutines.launch

private val StringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * Moves the songs of [tag] into a folder inside `Music/`: where to and from which folders, then the
 * progress, then how it went. It can be closed meanwhile; a move that is running shows again when
 * it is opened, for whatever tag. The last move can be undone from here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveSheet(tag: TagWithCount, viewModel: MoveViewModel, onDismiss: () -> Unit) {
    val data by remember(tag.id) { viewModel.dataOf(tag.id) }.collectAsStateWithLifecycle(initialValue = null)
    val lastMove by viewModel.lastMove.collectAsStateWithLifecycle(initialValue = null)
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle(initialValue = false)
    val result by viewModel.result.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) {
        viewModel.onSheet(open = true)
        onDispose { viewModel.onSheet(open = false) }
    }
    val close = {
        viewModel.onResultSeen()
        onDismiss()
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // The result counts as seen only once the sheet is gone, or the choices would show on its way out.
    // A finger on the sheet cancels the hiding and with it the closing; a second tap takes both over.
    val slideAway: () -> Unit = {
        scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) close()
        }
    }

    ModalBottomSheet(onDismissRequest = close, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding(),
        ) {
            val running = progress
            val current = result
            when {
                running != null -> Running(running)
                current is MoveResult.Done -> Done(current.outcome, lastMove, busy, viewModel::undo, slideAway)
                else -> Choosing(tag, data, lastMove, busy, current, viewModel)
            }
        }
    }
}

@Composable
private fun ColumnScope.Choosing(
    tag: TagWithCount,
    data: MoveData?,
    lastMove: LastMove?,
    busy: Boolean,
    error: MoveResult?,
    viewModel: MoveViewModel,
) {
    var name by rememberSaveable(tag.id) { mutableStateOf(tag.name) }
    // The chosen one of the folders there are; null for the one called [name].
    var picked by rememberSaveable(tag.id) { mutableStateOf<String?>(null) }
    var listOpen by rememberSaveable(tag.id) { mutableStateOf(false) }
    var unticked by rememberSaveable(tag.id, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }

    val target = data?.let { picked ?: FolderMoving.target(it.volume, name, it.targets) }
    val preview: MovePreview? = remember(data, target) {
        if (data == null || target == null) null else FolderMoving.preview(data.songs, target)
    }
    val sources = preview?.sources.orEmpty().filter { it.folder !in unticked }
    val moving = remember(sources) { sources.flatMapTo(HashSet()) { it.songIds } }

    val scroll = rememberScrollState()

    Column(Modifier.padding(start = TextMargin, end = TextMargin, bottom = 8.dp)) {
        Text(
            stringResource(R.string.move_title, tag.name),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(R.string.move_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Column(
        Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = CardMargin),
    ) {
        if (lastMove != null) LastMoveCard(lastMove, enabled = !busy, onUndo = viewModel::undo)
        if (data == null) {
            CircularProgressIndicator(
                Modifier
                    .padding(32.dp)
                    .align(Alignment.CenterHorizontally),
            )
            return@Column
        }

        SectionLabel(stringResource(R.string.move_target))
        SheetCard {
            ChoiceRow(
                title = stringResource(R.string.move_target_new),
                details = null,
                selected = picked == null,
                onClick = { picked = null },
            )
            if (picked == null) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    isError = target == null,
                    supportingText = {
                        Text(
                            when {
                                target == null -> stringResource(R.string.move_target_no_name)
                                data.targets.any { it.folder == target } ->
                                    stringResource(R.string.move_target_there, folderName(target))
                                else -> folderName(target)
                            },
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
                )
            }
            if (data.targets.isNotEmpty()) {
                val chosen = picked
                ChoiceRow(
                    title = stringResource(R.string.move_target_existing),
                    details = if (chosen != null) {
                        folderName(chosen)
                    } else {
                        pluralStringResource(R.plurals.move_target_count, data.targets.size, data.targets.size)
                    },
                    selected = chosen != null,
                    expanded = listOpen,
                    onClick = { listOpen = !listOpen },
                )
                if (listOpen) {
                    data.targets.forEach { folder ->
                        FolderChoice(
                            name = folderName(folder.folder),
                            details = pluralStringResource(R.plurals.library_folder_songs, folder.songCount, folder.songCount),
                            onClick = {
                                picked = folder.folder
                                listOpen = false
                            },
                        )
                    }
                }
            }
        }

        if (preview != null) {
            if (preview.sources.isNotEmpty()) {
                SectionLabel(stringResource(R.string.move_sources))
                SheetCard {
                    preview.sources.forEach { source ->
                        SourceRow(
                            name = folderName(source.folder),
                            count = source.songIds.size,
                            ticked = source.folder !in unticked,
                            onTick = { unticked = if (it) unticked - source.folder else unticked + source.folder },
                        )
                    }
                }
            }
            val noReturn = sources.filterNot {
                FolderMoving.canReturnTo(it.folder, renames = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            }.sumOf { it.songIds.size }
            val lyrics = moving.count { it in data.withLyricsFile }
            listOf(
                R.plurals.move_already to preview.already,
                R.plurals.move_elsewhere to preview.elsewhere,
                R.plurals.move_lyrics to lyrics,
                R.plurals.move_no_return to noReturn,
            ).forEach { (text, count) ->
                if (count > 0) SideNote(pluralStringResource(text, count, count))
            }
        }
    }
    // Only while there is more below; its place stays, so that nothing moves.
    HorizontalDivider(
        Modifier.graphicsLayer { alpha = if (scroll.canScrollForward) 1f else 0f },
        color = MaterialTheme.colorScheme.outlineVariant,
    )
    Column(Modifier.padding(start = TextMargin, end = TextMargin, top = 12.dp, bottom = 16.dp)) {
        when (error) {
            MoveResult.TargetHidden -> ErrorText(stringResource(R.string.move_target_hidden))
            MoveResult.Failed -> ErrorText(stringResource(R.string.move_error))
            else -> Unit
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (target != null && moving.isNotEmpty()) {
                    Text(
                        pluralStringResource(R.plurals.move_summary, moving.size, moving.size, folderName(target)),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(R.string.move_system_asks),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (data != null) {
                    Text(
                        stringResource(R.string.move_nothing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = { if (target != null) viewModel.move(tag.name, target, moving) },
                enabled = !busy && target != null && moving.isNotEmpty(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.move_button))
            }
        }
    }
}

@Composable
private fun Running(progress: MoveProgress) {
    Column(Modifier.padding(start = TextMargin, end = TextMargin, top = 8.dp, bottom = 32.dp)) {
        Text(
            stringResource(if (progress.undo) R.string.move_undoing else R.string.move_running, progress.done, progress.total),
            style = MaterialTheme.typography.titleLarge,
        )
        LinearProgressIndicator(
            progress = { if (progress.total == 0) 0f else progress.done.toFloat() / progress.total },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
        )
        Text(
            stringResource(R.string.move_running_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ColumnScope.Done(outcome: MoveOutcome, lastMove: LastMove?, busy: Boolean, onUndo: () -> Unit, onClose: () -> Unit) {
    // Of this move, or of what is left after an undo; not of the move before one that did nothing.
    val canUndo = lastMove != null && (outcome.undo || outcome.moved > 0)
    Column(Modifier.padding(horizontal = TextMargin)) {
        Text(moveOutcomeText(LocalResources.current, outcome), style = MaterialTheme.typography.titleLarge)
        if (!outcome.undo && canUndo) {
            Text(
                stringResource(R.string.move_undo_later, lastMove.tagName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    if (outcome.hasProblems) {
        SheetCard(
            Modifier
                .weight(1f, fill = false)
                .padding(start = CardMargin, end = CardMargin, top = 16.dp),
        ) {
            ProblemSongs(outcome, PaddingValues(horizontal = 16.dp, vertical = 12.dp))
        }
    }
    Row(Modifier.padding(horizontal = TextMargin, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        // After an undo, for the songs that couldn't be put back.
        if (canUndo) {
            TextButton(onClick = onUndo, enabled = !busy) {
                Text(stringResource(if (outcome.undo) R.string.move_undo_again else R.string.alert_undo))
            }
            Spacer(Modifier.width(8.dp))
        }
        Button(onClick = onClose) { Text(stringResource(R.string.alert_close)) }
    }
}

/** "Moved 12 songs to Music/Voice", or back. */
internal fun moveOutcomeText(resources: Resources, outcome: MoveOutcome): String = if (outcome.undo) {
    resources.getQuantityString(R.plurals.move_undone, outcome.moved, outcome.moved)
} else {
    resources.getQuantityString(R.plurals.move_done, outcome.moved, outcome.moved, folderName(resources, outcome.target))
}

/** Whether there are songs the user should know of. */
internal val MoveOutcome.hasProblems: Boolean get() = failed.isNotEmpty() || misnamed.isNotEmpty()

/** The songs of [outcome] that stayed where they were, and those whose files have other names now. */
@Composable
private fun ProblemSongs(outcome: MoveOutcome, contentPadding: PaddingValues = PaddingValues()) {
    LazyColumn(Modifier.heightIn(max = 320.dp), contentPadding = contentPadding) {
        problems(if (outcome.undo) R.plurals.move_undo_failed else R.plurals.move_failed, outcome.failed)
        problems(R.plurals.move_misnamed, outcome.misnamed)
    }
}

private fun LazyListScope.problems(@PluralsRes title: Int, songs: List<String>) {
    if (songs.isEmpty()) return
    item { ErrorText(pluralStringResource(title, songs.size, songs.size)) }
    items(songs) {
        Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
    }
}

/** Tells of the songs that made trouble when the sheet is closed by then. */
@Composable
internal fun MoveProblemsDialog(outcome: MoveOutcome, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
        title = { Text(moveOutcomeText(LocalResources.current, outcome)) },
        text = { ProblemSongs(outcome) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_close)) } },
    )
}

@Composable
private fun LastMoveCard(move: LastMove, enabled: Boolean, onUndo: () -> Unit) {
    SheetCard {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                pluralStringResource(R.plurals.move_last, move.count, move.count, move.tagName, folderName(move.target)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onUndo, enabled = enabled) { Text(stringResource(R.string.alert_undo)) }
        }
    }
}

/** Of the cards from the sides of the sheet. */
private val CardMargin = 12.dp

/** Of texts from the sides of the sheet, in a card or not. */
private val TextMargin = CardMargin + 16.dp

@Composable
private fun SheetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        content = content,
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** One of the two ways to choose the target; [expanded] is null where nothing folds out. */
@Composable
private fun ChoiceRow(title: String, details: String?, selected: Boolean, expanded: Boolean? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (details != null) SmallText(details)
        }
        if (expanded != null) {
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
        }
    }
}

@Composable
private fun FolderChoice(name: String, details: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 56.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderNameAndCount(name, details)
    }
}

@Composable
private fun SourceRow(name: String, count: Int, ticked: Boolean, onTick: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = ticked, role = Role.Checkbox, onValueChange = onTick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FolderNameAndCount(name, pluralStringResource(R.plurals.library_folder_songs, count, count))
            }
        }
        // The row carries the toggle.
        Checkbox(checked = ticked, onCheckedChange = null)
    }
}

@Composable
private fun FolderNameAndCount(name: String, details: String) {
    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Column {
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        SmallText(details)
    }
}

@Composable
private fun SmallText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SideNote(text: String) {
    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) { SmallText(text) }
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/** A folder as the user knows it: "Music/Voice" on the internal storage, with its card's name elsewhere. */
private fun folderName(resources: Resources, folder: String): String {
    val volume = LibraryFolders.volumeOf("$folder/")
    val storage = when {
        volume == null || LibraryFolders.isInternal(volume) -> null
        else -> resources.getString(R.string.library_storage_card, volume.substringAfterLast('/'))
    }
    return listOfNotNull(storage, FolderMoving.relativeOf(folder).ifEmpty { null }).joinToString("/")
        .ifEmpty { resources.getString(R.string.library_storage_internal) }
}

@Composable
private fun folderName(folder: String): String = folderName(LocalResources.current, folder)
