package io.github.linnnnnn42.tagtunesa.ui.player

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.ui.components.SongActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** With less height than this, as over the keyboard of a phone on its side, only the needed is shown. */
private val CompactHeight = 260.dp

private const val FOLDED_LINES = 8

/** From this length on the input shows how much of [CommentsViewModel.MAX_LENGTH] is used. */
private const val COUNT_FROM = 900

private const val AFTER_EDIT_MS = 500L

/**
 * The page below the player's main one: the comments on the song [viewModel] has open, and the input
 * at its foot, over the keyboard. Upright it is under the header the cover, title and play button
 * land in (see [SidePages]), and begins with what else can be done with the song. Sideways it takes
 * the cover's place, and those actions are under the play buttons (see [MainPage]).
 *
 * The comments stay with their song when the next one plays; everything else here is about the one
 * that is [playing].
 */
@Composable
internal fun CommentsPage(
    viewModel: CommentsViewModel,
    playing: Song?,
    pager: PlayerPager,
    palette: PlayerPalette,
    landscape: Boolean,
    actions: FullPlayerActions,
) {
    val paneName = stringResource(R.string.comments_title)
    val pullBack = remember(pager) { PullBack(pager) }
    var isCompact by remember { mutableStateOf(false) }
    val compactHeight = with(LocalDensity.current) { CompactHeight.roundToPx() }
    // Colored like the player, as the sheet for picking words is.
    MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                Modifier
                    .fillMaxSize()
                    .playerBars(landscape)
                    .imePadding()
                    .then(
                        if (landscape) {
                            Modifier.topBarUnlessTyping(WindowInsets.ime).padding(horizontal = 24.dp).startHalf()
                        } else {
                            Modifier
                                .padding(top = TopBarHeight + HeaderHeight)
                                .wrapContentWidth()
                                .widthIn(max = SidePageMaxWidth)
                                .fillMaxWidth()
                        },
                    )
                    .commentsFade(pager)
                    // Touches between the comments and the input stay off the main page too, which is still there.
                    .pointerInput(pullBack) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            pullBack.touch {
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    }
                    .nestedScroll(pullBack)
                    .onSizeChanged { isCompact = it.height < compactHeight }
                    .semantics { paneTitle = paneName },
            ) {
                Comments(viewModel, playing, pager, landscape, isCompact, actions)
            }
        }
    }
}

/** Clear of the top bar, as the cover is, until the keyboard comes up: then every bit of height is needed. */
private fun Modifier.topBarUnlessTyping(ime: WindowInsets): Modifier = layout { measurable, constraints ->
    val top = (TopBarHeight.roundToPx() - ime.getBottom(this)).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(vertical = -top))
    layout(placeable.width, placeable.height + top) { placeable.placeRelative(0, top) }
}

/** As wide as the cover's half of the main page sideways, see [MainPage]. */
private fun Modifier.startHalf(): Modifier = layout { measurable, constraints ->
    val width = ((constraints.maxWidth - SidewaysGap.roundToPx()) / 2).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
}

/**
 * With the comments at their top, a finger that goes on down pulls the page itself back down. Only a finger:
 * a screen reader and the keyboard scroll as [NestedScrollSource.UserInput] too, but without a fling at the
 * end, which is what settles the page.
 */
private class PullBack(private val pager: PlayerPager) : NestedScrollConnection {
    private var isTouched = false
    private var isPulling = false
    private var hasScrolled = false

    /** A finger is on the page for as long as [untilUp] takes. */
    inline fun touch(untilUp: () -> Unit) {
        // The last one's fling hasn't come yet: the page mustn't stay on the way.
        if (isPulling) pager.release(0f, Orientation.Vertical)
        isPulling = false
        hasScrolled = false
        isTouched = true
        try {
            untilUp()
        } finally {
            isTouched = false
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!isPulling || source != NestedScrollSource.UserInput) return Offset.Zero
        if (available.y < 0f && pager.up >= 1f) {
            // Back in its place: the rest of the way up is for the comments again.
            isPulling = false
            return Offset.Zero
        }
        pager.drag(available.y, Orientation.Vertical)
        return Offset(0f, available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!isTouched || source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f) hasScrolled = true
        if (available.y <= 0f) return Offset.Zero
        isPulling = true
        pager.start()
        pager.drag(available.y, Orientation.Vertical)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val wasPulling = isPulling
        // Flung to the top of the comments: that speed was meant for them, only the way counts.
        val velocity = if (hasScrolled) 0f else available.y
        isPulling = false
        hasScrolled = false
        if (!wasPulling) return Velocity.Zero
        pager.release(velocity, Orientation.Vertical)
        return available
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Comments(
    viewModel: CommentsViewModel,
    playing: Song?,
    pager: PlayerPager,
    landscape: Boolean,
    isCompact: Boolean,
    actions: FullPlayerActions,
) {
    val song by viewModel.song.collectAsStateWithLifecycle()
    val comments by viewModel.comments.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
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

    var isWriting by remember { mutableStateOf(false) }
    // The keyboard takes Back itself as a rule; where it doesn't, it goes before the page does.
    BackHandler(enabled = isWriting && WindowInsets.isImeVisible) { focusManager.clearFocus() }
    val isLeaving = pager.current != PlayerPage.Comments
    LaunchedEffect(isLeaving) { if (isLeaving) focusManager.clearFocus() }

    val open = song
    val isOther = open != null && open.id != playing?.id
    // Sideways the page is no wider than the cover was, with its margins outside.
    val edge = if (landscape) 0.dp else 24.dp
    AnimatedVisibility(visible = isOther && playing != null && !isCompact) {
        Button(
            onClick = {
                focusManager.clearFocus()
                playing?.let(viewModel::open)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = edge),
        ) {
            Text(stringResource(R.string.comments_to_playing), textAlign = TextAlign.Center)
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        // Another song's comments begin at their top.
        val listState = key(open?.id) { rememberLazyListState() }
        ScrollToNewest(open?.id, comments, listState, isCompact)
        val platform = if (landscape || playing == null) null else matchedOn(playing, actions)
        val top = @Composable {
            Column(Modifier.fillMaxWidth().padding(horizontal = edge)) {
                if (!landscape && playing != null) SongActionButtons(playing, platform, actions)
                Heading(open?.title?.takeIf { isOther })
            }
        }
        // The list comes with the comments: without them it would lose its place, when the app was ended
        // meanwhile. What is above them is there from the start.
        if (comments == CommentList.Loading) {
            Box(Modifier.fillMaxSize().headerFade().padding(top = HeaderFadeHeight)) { top() }
            return@Box
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = HeaderFadeHeight, bottom = 12.dp),
            modifier = Modifier.fillMaxSize().headerFade(),
        ) {
            // One item, with or without the actions, so that turning the phone keeps the place in the list.
            item(key = "top") { top() }
            when (val list = comments) {
                CommentList.Loading -> Unit
                CommentList.Unreadable -> item(key = "message") { NoComments(stringResource(R.string.comments_unreadable), isCompact) }
                is CommentList.Loaded -> if (list.comments.isEmpty()) {
                    item(key = "message") { NoComments(stringResource(R.string.comments_empty), isCompact) }
                } else {
                    items(list.comments, key = { it.id }) { comment ->
                        CommentRow(
                            author = { OwnBadge() },
                            text = comment.text,
                            time = comment.createdAt,
                            trailing = {
                                OwnCommentMenu(
                                    onEdit = { viewModel.draftOf(comment.songId).edit(comment) },
                                    onDelete = { viewModel.delete(comment) },
                                )
                            },
                            modifier = Modifier.animateItem().padding(start = edge, end = edge / 2),
                        )
                    }
                }
            }
        }
        if (!isCompact) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { Notice(it) }
    }
    // Over the keyboard of a phone on its side the list has hardly any height to show it in.
    if (isCompact) SnackbarHost(snackbar) { Notice(it, Modifier.padding(horizontal = 16.dp)) }
    if (open != null) {
        CommentInput(
            draft = remember(open.id) { viewModel.draftOf(open.id) },
            isCompact = isCompact,
            // Nor is there room for that and the line about editing.
            saysEditing = !isCompact || notice == null,
            // An edit that was left unfinished is taken up once the page is there, not while it is pulled in.
            awaitPage = { snapshotFlow { pager.up }.first { it >= 1f } },
            onFocus = { isWriting = it },
            onSubmit = viewModel::submit,
            modifier = Modifier.padding(horizontal = if (landscape) 0.dp else 16.dp),
        )
    }
}

/** A comment that joins at the top, just written or brought back, is shown at once. */
@Composable
private fun ScrollToNewest(songId: Long?, comments: CommentList, listState: LazyListState, isCompact: Boolean) {
    val newest = (comments as? CommentList.Loaded)?.let { it.comments.firstOrNull()?.createdAt ?: 0L }
    var shownNewest by remember(songId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(songId, newest) {
        if (newest == null) return@LaunchedEffect
        val isNew = shownNewest?.let { newest > it } == true
        shownNewest = newest
        // With hardly any height the heading would be all there is to see.
        if (isNew) listState.animateScrollToItem(if (isCompact) 1 else 0)
    }
}

/** What else can be done with the song that plays: side by side, just as wide, on one line whatever the platform's name. */
@Composable
private fun SongActionButtons(song: Song, platform: String?, actions: FullPlayerActions) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton(
            icon = SongActions.MatchIcon,
            label = platform ?: stringResource(R.string.match_song_short),
            name = stringResource(R.string.match_song),
            state = SongActions.matchState(platform),
            onClick = { actions.onMatch(song) },
        )
        ActionButton(
            icon = SongActions.LyricoIcon,
            label = stringResource(R.string.lyrico_name),
            name = stringResource(R.string.lyrico_edit),
            state = SongActions.lyricoState(actions.hasLyrico),
            isGreyed = !actions.hasLyrico,
            onClick = { actions.onEditInLyrico(song) },
        )
    }
}

@Composable
private fun RowScope.ActionButton(
    icon: ImageVector,
    label: String,
    /** What it does, in full, for screen readers. */
    name: String,
    state: String?,
    isGreyed: Boolean = false,
    onClick: () -> Unit,
) {
    val color = MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = color.copy(alpha = 0.08f),
        contentColor = if (isGreyed) color.copy(alpha = SongActions.GREYED_ALPHA) else color,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .semantics {
                contentDescription = name
                if (state != null) stateDescription = state
            },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** Says whose comments these are when they aren't those of the song that plays. */
@Composable
private fun Heading(otherSong: String?) {
    // The end of the row is kept for what chooses the comments that are shown.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (otherSong == null) stringResource(R.string.comments_title) else stringResource(R.string.comments_title_of, otherSong),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
    }
}

/** As Material's own snackbar, but in the player's colors, and with no more room around it than [modifier] gives it. */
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

/** The [message] in the place of the comments. */
@Composable
private fun NoComments(message: String, isCompact: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = if (isCompact) 0.dp else 40.dp),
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
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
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
            // Told apart from the page.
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
    /** Waits until the page has come in. */
    awaitPage: suspend () -> Unit,
    onFocus: (Boolean) -> Unit,
    onSubmit: (editing: Long?) -> Unit,
    modifier: Modifier = Modifier,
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
    LaunchedEffect(draft, editing) {
        if (editing == null) return@LaunchedEffect
        awaitPage()
        focus.requestFocus()
    }
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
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
                    .onFocusChanged { onFocus(it.isFocused) },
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
