package io.github.linnnnnn42.tagtunesa.ui.player

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Windows lower than this (a phone on its side, a small split screen) have no room for half a sheet. */
private const val SHORT_WINDOW_DP = 480

/** The part of the window's height that stays free above the sheet when it is pulled up. */
private const val GAP_ABOVE = 0.07f

/** With less height than this, as over the keyboard of a phone on its side, only the needed is shown. */
private val CompactHeight = 260.dp

private const val FOLDED_LINES = 8

/** From this length on the input shows how much of [CommentsViewModel.MAX_LENGTH] is used. */
private const val COUNT_FROM = 900

private const val AFTER_EDIT_MS = 500L

/**
 * The user's comments on the song [viewModel] has open, over the player and in its colors. It opens
 * at half the height and can be pulled up; the input stays at its bottom in both.
 */
@Composable
internal fun CommentsSheet(song: CommentedSong, viewModel: CommentsViewModel, palette: PlayerPalette) {
    val isShort = LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP
    // Colored like the player, as the sheet for picking words is.
    MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
        // A sheet that can stand at half its height and one that can't are two: after turning the phone it opens anew.
        key(isShort) { Sheet(song, viewModel, isShort) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(song: CommentedSong, viewModel: CommentsViewModel, isShort: Boolean) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = isShort)
    val scope = rememberCoroutineScope()
    var windowHeight by remember { mutableIntStateOf(0) }
    ModalBottomSheet(
        onDismissRequest = viewModel::close,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { Handle() },
        modifier = Modifier.layout { measurable, constraints ->
            windowHeight = constraints.maxHeight
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        },
    ) {
        // The sheet's own Back would only take it down to half.
        BackHandler(enabled = sheetState.currentValue == SheetValue.Expanded && sheetState.hasPartiallyExpandedState) {
            scope.launch {
                sheetState.hide()
                if (!sheetState.isVisible) viewModel.close()
            }
        }
        var isCompact by remember { mutableStateOf(false) }
        val compactHeight = with(LocalDensity.current) { CompactHeight.roundToPx() }
        Column(
            Modifier
                .fillShownPart(sheetState) { windowHeight }
                .onSizeChanged { isCompact = it.height < compactHeight },
        ) {
            Comments(
                song,
                viewModel,
                isCompact,
                onWriting = {
                    scope.launch {
                        // Opened with an edit unfinished, the input has the focus before the sheet has come up:
                        // that would only take it to half its height afterwards.
                        snapshotFlow { sheetState.hasExpandedState && sheetState.targetValue != SheetValue.Hidden }.first { it }
                        sheetState.expand()
                    }
                },
            )
        }
    }
}

/**
 * Makes the sheet as high as it gets, less [GAP_ABOVE], but the content only as high as the part that
 * is on the screen: a sheet is moved down to show less of it, and the input at its bottom would be
 * out of sight. Below half the height the content goes down with the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.fillShownPart(sheetState: SheetState, windowHeight: () -> Int): Modifier = layout { measurable, constraints ->
    val window = windowHeight()
    val gap = (window * GAP_ABOVE).toInt()
    val height = (constraints.maxHeight - gap).coerceAtLeast(0)
    val offset = if (sheetState.hasExpandedState) sheetState.requireOffset().toInt() else window / 2
    val lowest = if (sheetState.hasPartiallyExpandedState || !sheetState.hasExpandedState) window / 2 else gap
    val hidden = (offset - gap).coerceIn(0, (lowest - gap).coerceAtLeast(0))
    val shown = (height - hidden).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minHeight = shown, maxHeight = shown))
    layout(placeable.width, height) { placeable.place(0, 0) }
}

/** Material's own takes 48 dp, too much of a low window. */
@Composable
private fun Handle() {
    Box(
        Modifier
            .padding(vertical = 12.dp)
            .size(width = 32.dp, height = 4.dp)
            .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
    )
}

@Composable
private fun ColumnScope.Comments(song: CommentedSong, viewModel: CommentsViewModel, isCompact: Boolean, onWriting: () -> Unit) {
    val comments by viewModel.comments.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val draft = remember(song.id) { viewModel.draftOf(song.id) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        val message = when (shown) {
            is CommentNotice.Deleted -> if (shown.undoFailed) {
                resources.getString(R.string.comments_undo_failed)
            } else {
                resources.getQuantityString(R.plurals.comments_deleted, shown.comments.size, shown.comments.size)
            }

            CommentNotice.SongGone -> resources.getString(R.string.comments_song_gone)
        }
        val undo = if (shown is CommentNotice.Deleted) resources.getString(R.string.alert_undo) else null
        val answer = snackbar.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Long)
        if (answer == SnackbarResult.ActionPerformed) viewModel.undoDelete() else viewModel.forget(shown)
    }

    if (!isCompact) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.comments_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when (val list = comments) {
            CommentList.Loading -> Unit
            CommentList.Unreadable -> NoComments(stringResource(R.string.comments_unreadable), isCompact)
            is CommentList.Loaded -> if (list.comments.isEmpty()) {
                NoComments(stringResource(R.string.comments_empty), isCompact)
            } else {
                OwnComments(list.comments, onEdit = draft::edit, onDelete = viewModel::delete)
            }
        }
        if (!isCompact) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { Notice(it) }
    }
    // Over the keyboard of a phone on its side the list has hardly any height to show it in.
    if (isCompact) SnackbarHost(snackbar) { Notice(it, Modifier.padding(horizontal = 16.dp)) }
    // Nor is there room for that and the line about editing.
    CommentInput(draft, isCompact, saysEditing = !isCompact || notice == null, onWriting, onSubmit = viewModel::submit)
}

/** As Material's own snackbar, but in the sheet's colors, and with no more room around it than [modifier] gives it. */
@Composable
private fun Notice(data: SnackbarData, modifier: Modifier = Modifier.padding(12.dp)) {
    val colors = MaterialTheme.colorScheme
    Snackbar(
        modifier = modifier,
        containerColor = colors.onSurface,
        contentColor = colors.surface,
        action = data.visuals.actionLabel?.let { label ->
            {
                TextButton(onClick = data::performAction, colors = ButtonDefaults.textButtonColors(contentColor = colors.surface)) {
                    Text(label)
                }
            }
        },
    ) {
        Text(data.visuals.message)
    }
}

/** The [message] in the place of the list. */
@Composable
private fun NoComments(message: String, isCompact: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        if (!isCompact) {
            Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = null, tint = color, modifier = Modifier.size(40.dp))
        }
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OwnComments(comments: List<SongComment>, onEdit: (SongComment) -> Unit, onDelete: (SongComment) -> Unit) {
    val listState = rememberLazyListState()
    // One that joins at the top, just written or brought back, is shown at once.
    val newest = comments.first().createdAt
    var shownNewest by remember { mutableStateOf(newest) }
    LaunchedEffect(newest) {
        val isNew = newest > shownNewest
        shownNewest = newest
        if (isNew) listState.animateScrollToItem(0)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(comments, key = { it.id }) { comment ->
            CommentRow(
                author = { OwnBadge() },
                text = comment.text,
                time = comment.createdAt,
                trailing = { OwnCommentMenu(onEdit = { onEdit(comment) }, onDelete = { onDelete(comment) }) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** A comment of anybody: who wrote it and when, the text, and at its end what can be done with it. */
@Composable
private fun CommentRow(
    author: @Composable () -> Unit,
    text: String,
    time: Long,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val written = remember(context, time) {
        // With the year only when it isn't this one.
        val format = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        DateUtils.formatDateTime(context, time, format)
    }
    Row(modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                author()
                Spacer(Modifier.width(8.dp))
                Text(written, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FoldingText(text, Modifier.padding(top = 6.dp))
        }
        trailing()
    }
}

/** Folded to [FOLDED_LINES] lines, with a button to open it when it is longer. */
@Composable
private fun FoldingText(text: String, modifier: Modifier = Modifier) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var isLong by remember(text) { mutableStateOf(false) }
    Column(modifier) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (isOpen) Int.MAX_VALUE else FOLDED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { isLong = if (isOpen) it.lineCount > FOLDED_LINES else it.hasVisualOverflow },
        )
        if (isLong) {
            TextButton(onClick = { isOpen = !isOpen }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(stringResource(if (isOpen) R.string.comments_fold else R.string.comments_unfold))
            }
        }
    }
}

@Composable
private fun OwnBadge() {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primary) {
        Text(
            stringResource(R.string.comments_me),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun OwnCommentMenu(onEdit: () -> Unit, onDelete: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.comments_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            // Told apart from the sheet, which has the color menus have.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            listOf(
                Triple(R.string.comments_edit, Icons.Rounded.Edit, onEdit),
                Triple(R.string.alert_delete, Icons.Rounded.Delete, onDelete),
            ).forEach { (label, icon, action) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = {
                        isOpen = false
                        action()
                    },
                )
            }
        }
    }
}

/** For a new comment, or the one being edited. */
@Composable
private fun CommentInput(
    draft: CommentDraft,
    isCompact: Boolean,
    saysEditing: Boolean,
    onWriting: () -> Unit,
    onSubmit: (editing: Long?) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val editing = draft.editing
    val isEditing = editing != null
    // After an edit the button posts the new comment that was kept meanwhile. It waits a moment with
    // that: the second tap of a double tap on "Save" isn't meant for it.
    var buttonIsFor by remember(draft) { mutableStateOf(editing) }
    LaunchedEffect(draft, editing) {
        if (editing == null && buttonIsFor != null) delay(AFTER_EDIT_MS)
        buttonIsFor = editing
    }
    val length by remember(draft) { derivedStateOf { CommentsViewModel.lengthOf(draft.field.text) } }
    val isTooLong = length > CommentsViewModel.MAX_LENGTH
    LaunchedEffect(editing) {
        if (editing != null) focus.requestFocus()
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
        if (isEditing && saysEditing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.comments_editing),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                IconButton(
                    onClick = {
                        draft.stopEditing()
                        focusManager.clearFocus()
                    },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.comments_stop_editing))
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            TextField(
                state = draft.field,
                placeholder = { Text(stringResource(R.string.comments_hint)) },
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = if (isCompact) 2 else 5),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    // Over the keyboard there isn't room for half a sheet.
                    .onFocusChanged { if (it.isFocused) onWriting() },
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                enabled = length > 0 && !isTooLong && buttonIsFor == editing,
                onClick = {
                    onSubmit(editing)
                    focusManager.clearFocus()
                },
                modifier = Modifier.padding(bottom = 4.dp).size(48.dp),
            ) {
                if (isEditing) {
                    Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.alert_save))
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.comments_send))
                }
            }
        }
        val note = when {
            isTooLong -> stringResource(R.string.comments_too_long, length, CommentsViewModel.MAX_LENGTH)
            draft.failed -> stringResource(R.string.comments_failed)
            length >= COUNT_FROM -> stringResource(R.string.comments_length, length, CommentsViewModel.MAX_LENGTH)
            else -> null
        }
        if (note != null) {
            val isProblem = isTooLong || draft.failed
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 16.dp, top = 4.dp)
                    .semantics { if (isProblem) liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
