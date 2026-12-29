package io.github.linnnnnn42.tagtunesa.ui.player

import android.icu.text.CompactDecimalFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import io.github.linnnnnn42.tagtunesa.ui.components.SongActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Locale

/** With less height than this, as over the keyboard of a phone on its side, only the needed is shown. */
private val CompactHeight = 260.dp

/** Sideways there is no header to scroll under, only the edge of the screen: [HeaderFadeHeight] would be a waste of height. */
private val SidewaysFadeHeight = 12.dp

private const val FOLDED_LINES = 8

/** Replies to a comment that are shown before the others are asked for. */
private const val FIRST_REPLIES = 2

/** Over and under who wrote a comment: around the badge on the user's own, and as much for a name, to have all lines alike. */
private val AuthorPadding = 2.dp

/** Half the height of who wrote a comment. The time may be on a line under it, and with large fonts no line is as high as its style says. */
private val MiddleOfAuthor = HorizontalAlignmentLine(::minOf)

/** What can be tapped of an icon button. */
private val MenuButtonSize = 48.dp

/** The next page is asked for when no more than this many comments are left below. */
private const val LOAD_AHEAD = 6

/** From this length on the input shows how much of [CommentsViewModel.MAX_LENGTH] is used. */
private const val COUNT_FROM = 900

private const val AFTER_EDIT_MS = 500L

/**
 * The page below the player's main one: the comments on the song [viewModel] has open, and the input
 * at its foot, over the keyboard. Upright it is under the header the cover, title and play button
 * land in (see [SidePages]), and begins with what else can be done with the song. Sideways it takes
 * the cover's place and the height of the top bar above it, whose lines are gone by the time it glides
 * up there, and those actions are under the play buttons (see [MainPage]).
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
                            Modifier.padding(horizontal = 24.dp).startHalf()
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
            // Back in its place: the rest of the way up is for the comments again, and this drag is over for the page.
            isPulling = false
            pager.release(0f, Orientation.Vertical)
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
    val latest by viewModel.comments.collectAsStateWithLifecycle()
    // One value for all of the page: the list reads what is in it once more while it is laid out, and if a page of
    // comments came just then, it would have the new ones with the old key at the end.
    val comments = latest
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
            // Sideways it is at the very top of the screen.
            modifier = Modifier.fillMaxWidth().padding(horizontal = edge).padding(top = if (landscape) 4.dp else 0.dp),
        ) {
            Text(stringResource(R.string.comments_to_playing), textAlign = TextAlign.Center)
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        // Another song's comments begin at their top.
        val listState = key(open?.id) { rememberLazyListState() }
        ScrollToNewest(open?.id, comments, listState, isCompact)
        val others = comments.platform
        val progress = others.progress.takeIf { others.hasPart && !comments.isOnlyMine }
        val message = when {
            comments.own == CommentList.Unreadable -> R.string.comments_unreadable
            comments.items.isNotEmpty() -> null
            others.hasPart -> R.string.comments_none_mine.takeIf { comments.isOnlyMine }
            others.progress == PlatformComments.Progress.Unknown -> null
            else -> R.string.comments_empty
        }
        val hasEnd = progress != null && progress != PlatformComments.Progress.End
        val platform = if (landscape || playing == null) null else matchedOn(playing, actions)
        val top = @Composable {
            Column(Modifier.fillMaxWidth().padding(horizontal = edge)) {
                if (!landscape && playing != null) SongActionButtons(playing, platform, actions)
                Heading(open?.title?.takeIf { isOther }, comments, viewModel::showOnlyMine, viewModel::choosePlatform)
            }
        }
        val fade = if (landscape) SidewaysFadeHeight else HeaderFadeHeight
        // The list comes with the comments: without them it would lose its place, when the app was ended
        // meanwhile. What is above them is there from the start.
        if (comments.own == CommentList.Loading) {
            Box(Modifier.fillMaxSize().headerFade(fade).padding(top = fade)) { top() }
            return@Box
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = fade, bottom = 12.dp),
            modifier = Modifier.fillMaxSize().headerFade(fade),
        ) {
            // One item, with or without the actions, so that turning the phone keeps the place in the list.
            item(key = "top") { top() }
            if (message != null) item(key = "message") { NoComments(stringResource(message), isCompact) }
            items(comments.items, key = { it.key }, contentType = { it::class }) { item ->
                val modifier = Modifier.animateItem()
                when (item) {
                    is CommentItem.Own -> OwnComment(
                        item.comment,
                        onEdit = { viewModel.draftOf(item.comment.songId).edit(item.comment) },
                        onDelete = { viewModel.delete(item.comment) },
                        menuOverhang = edge / 2,
                        modifier.padding(horizontal = edge),
                    )

                    is CommentItem.OfPlatform -> PlatformCommentRow(item.comment, modifier.padding(horizontal = edge))
                }
            }
            if (hasEnd) {
                // Another one after each page: the list keeps to the first item in sight, and if that is this one, as
                // over the keyboard, it would stay at the end and load page after page.
                item(key = "end ${others.round}/${others.comments.size}", contentType = "end") {
                    PlatformEnd(
                        progress,
                        matchOn = others.matchOn,
                        onRetry = viewModel::retry,
                        onMatch = { open?.let { actions.onMatch(it.id, others.matchOn) } },
                        modifier = Modifier.padding(horizontal = edge, vertical = if (isCompact) 0.dp else 8.dp),
                    )
                }
            }
        }
        if (progress == PlatformComments.Progress.More) {
            // The heading is an item too, and so is what stands at the end.
            LoadAhead(listState, count = comments.items.size + 2 + (if (message != null) 1 else 0), onLoad = viewModel::loadMore)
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

/** An own comment that joins the others, just written or brought back, is shown at once. */
@Composable
private fun ScrollToNewest(songId: Long?, comments: ShownComments, listState: LazyListState, isCompact: Boolean) {
    val newest = (comments.own as? CommentList.Loaded)?.let { it.comments.firstOrNull()?.createdAt ?: 0L }
    val place by rememberUpdatedState(comments.items.indexOfFirst { it is CommentItem.Own })
    var shownNewest by remember(songId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(songId, newest) {
        if (newest == null) return@LaunchedEffect
        val isNew = shownNewest?.let { newest > it } == true
        shownNewest = newest
        if (!isNew) return@LaunchedEffect
        // The heading comes before them.
        val index = place + 1
        when {
            // With hardly any height the heading would be all there is to see.
            index <= 1 -> listState.animateScrollToItem(if (isCompact) 1 else 0)
            // Brought back to where it was among the platform's.
            listState.layoutInfo.visibleItemsInfo.none { it.index == index } -> listState.animateScrollToItem(index)
        }
    }
}

/** Calls [onLoad] once the end of the list is near, with all [count] items in it: just after some have joined it isn't yet. */
@Composable
private fun LoadAhead(listState: LazyListState, count: Int, onLoad: () -> Unit) {
    val load by rememberUpdatedState(onLoad)
    LaunchedEffect(listState, count) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            layout.totalItemsCount == count && last != null && last.index >= count - 1 - LOAD_AHEAD
        }.first { it }
        load()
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
            onClick = { actions.onMatch(song.id, null) },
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

/**
 * Says whose comments these are when they aren't those of the song that plays; and at its end, which platform's
 * are among them, and whether they are.
 */
@Composable
internal fun Heading(otherSong: String?, comments: ShownComments, onOnlyMine: (Boolean) -> Unit, onChoose: (id: String) -> Unit) {
    val platform = comments.platform
    HeadingRow(
        title = {
            Text(
                if (otherSong == null) stringResource(R.string.comments_title) else stringResource(R.string.comments_title_of, otherSong),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        },
        onlyMine = { if (platform.hasPart) OnlyMineSwitch(comments.isOnlyMine, onOnlyMine) },
        platform = { platform.current?.let { PlatformName(it, platform.platforms, onChoose) } },
    )
}

/**
 * All on one row. When that is narrow or the font large, the platform's name is cut first, then the title takes
 * two lines; and before a word of it would be cut, the other two go under it.
 */
@Composable
private fun HeadingRow(title: @Composable () -> Unit, onlyMine: @Composable () -> Unit, platform: @Composable () -> Unit) {
    Layout(contents = listOf(title, onlyMine, platform), modifier = Modifier.fillMaxWidth()) { (titles, switches, names), constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val switch = switches.firstOrNull()?.measure(Constraints(maxWidth = width))
        val name = names.firstOrNull()
        val besideName = if (switch == null) 0 else switch.width + gap
        val nameWhole = name?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        // The arrow and a few letters.
        val nameLeast = minOf(nameWhole, 32.dp.roundToPx() + 32.sp.roundToPx())
        val titleWhole = titles.single().maxIntrinsicWidth(Constraints.Infinity)
        val longestWord = titles.single().minIntrinsicWidth(Constraints.Infinity).coerceAtMost(width * 3 / 5)
        val titleLeast = minOf(titleWhole, maxOf(longestWord, width * 2 / 5))
        val left = width - besideName - (if (name == null) 0 else gap)
        val isOneRow = titleLeast + nameLeast <= left

        val nameWidth = if (isOneRow) (left - titleWhole).coerceIn(nameLeast, nameWhole) else minOf(nameWhole, width - besideName).coerceAtLeast(0)
        val placedName = name?.measure(Constraints(maxWidth = nameWidth))
        val placedTitle = titles.single().measure(Constraints(maxWidth = if (isOneRow) left - nameWidth else width))
        val row = 48.dp.roundToPx()
        val endHeight = maxOf(switch?.height ?: 0, placedName?.height ?: 0)
        val titleHeight = maxOf(row, placedTitle.height, if (isOneRow) endHeight else 0)
        layout(width, if (isOneRow) titleHeight else titleHeight + endHeight) {
            fun centered(height: Int) = if (isOneRow) (titleHeight - height) / 2 else titleHeight + (endHeight - height) / 2
            placedTitle.placeRelative(0, (titleHeight - placedTitle.height) / 2)
            val nameAt = width - (placedName?.width ?: 0)
            placedName?.placeRelative(nameAt, centered(placedName.height))
            switch?.placeRelative(nameAt - (if (placedName == null) 0 else gap) - switch.width, centered(switch.height))
        }
    }
}

/** Leaves out the platform's comments. */
@Composable
private fun OnlyMineSwitch(isOn: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        checked = isOn,
        onCheckedChange = onChange,
        shape = RoundedCornerShape(50),
        color = if (isOn) colors.primary else colors.onSurface.copy(alpha = 0.08f),
        contentColor = if (isOn) colors.onPrimary else colors.onSurface,
        modifier = Modifier.semantics { role = Role.Switch },
    ) {
        Text(
            stringResource(R.string.comments_only_mine),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** Where the comments that aren't the user's are from. With several platforms a tap switches between them. */
@Composable
private fun PlatformName(current: CommentPlatform, platforms: List<CommentPlatform>, onChoose: (id: String) -> Unit) {
    val name = @Composable { modifier: Modifier ->
        Text(
            current.name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
    if (platforms.size < 2) {
        val from = stringResource(R.string.comments_from, current.name)
        return name(Modifier.semantics { contentDescription = from })
    }
    var isOpen by remember { mutableStateOf(false) }
    Box {
        val label = stringResource(R.string.comments_platform)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.DropdownList) { isOpen = true }
                .semantics {
                    contentDescription = label
                    stateDescription = current.name
                }
                .heightIn(min = 48.dp)
                .padding(start = 8.dp),
        ) {
            name(Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            // Told apart from the page.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            for (platform in platforms) {
                val isCurrent = platform.id == current.id
                DropdownMenuItem(
                    text = { Text(platform.name) },
                    trailingIcon = if (isCurrent) ({ Icon(Icons.Rounded.Check, contentDescription = null) }) else null,
                    onClick = {
                        isOpen = false
                        onChoose(platform.id)
                    },
                    modifier = Modifier.semantics { selected = isCurrent },
                )
            }
        }
    }
}

/** What stands after the comments while there may be more of a platform: that they are coming, or what to do for that. */
@Composable
private fun PlatformEnd(
    progress: PlatformComments.Progress,
    /** See [PlatformComments.matchOn]. */
    matchOn: String?,
    onRetry: () -> Unit,
    onMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        when (progress) {
            PlatformComments.Progress.Loading, PlatformComments.Progress.More -> {
                val loading = stringResource(R.string.comments_loading)
                CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = loading }, strokeWidth = 2.dp)
            }

            PlatformComments.Progress.Failed -> FlowRow(
                horizontalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.comments_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.ai_retry)) }
            }

            PlatformComments.Progress.Unmatched -> TextButton(onClick = onMatch) {
                Icon(SongActions.MatchIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (matchOn == null) stringResource(R.string.comments_match_first) else stringResource(R.string.comments_match_on, matchOn),
                )
            }

            PlatformComments.Progress.Unknown, PlatformComments.Progress.NoPlugin, PlatformComments.Progress.End -> Unit
        }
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

@Composable
internal fun OwnComment(
    comment: SongComment,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    /** How far the button at the end reaches over it, so that its icon isn't far from there. */
    menuOverhang: Dp,
    modifier: Modifier = Modifier,
) {
    CommentRow(
        author = { OwnBadge() },
        text = comment.text,
        time = comment.createdAt,
        trailing = {
            // Higher than the line, the button reaches over the text a little instead of keeping it away.
            Box(Modifier.width(MenuButtonSize - menuOverhang).wrapContentWidth(Alignment.Start, unbounded = true)) {
                OwnCommentMenu(onEdit, onDelete)
            }
        },
        modifier = modifier,
    )
}

/** A stranger's comment, or a reply to one: only to be read, with nothing in it to tap but what unfolds it. */
@Composable
internal fun PlatformCommentRow(comment: PlatformComment, modifier: Modifier = Modifier, isReply: Boolean = false) {
    CommentRow(
        author = {
            Text(
                comment.user.ifBlank { stringResource(R.string.comments_someone) },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = AuthorPadding),
            )
        },
        text = comment.text,
        time = comment.time,
        trailing = { comment.likes?.takeIf { it > 0 }?.let { Likes(it) } },
        modifier = modifier,
        isReply = isReply,
        below = { if (!isReply && comment.replies.isNotEmpty()) Replies(comment.replies) },
    )
}

/** Under their comment, the first few until the others are asked for. */
@Composable
private fun Replies(replies: List<PlatformComment>) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val more = replies.size - FIRST_REPLIES
    Column(Modifier.padding(start = 16.dp)) {
        for (reply in if (isOpen) replies else replies.take(FIRST_REPLIES)) PlatformCommentRow(reply, isReply = true)
        if (more > 0) {
            FoldButton(if (isOpen) stringResource(R.string.comments_fold) else pluralStringResource(R.plurals.comments_replies, more, more)) {
                isOpen = !isOpen
            }
        }
    }
}

@Composable
private fun Likes(count: Long) {
    val locale = LocalConfiguration.current.locales[0]
    val short = remember(locale, count) { shortNumber(count, locale) }
    val spoken = pluralStringResource(R.plurals.comments_likes, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), short)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.padding(start = 12.dp).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ThumbUp, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(short, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** As the language shortens it: 12K, 1.2万. */
internal fun shortNumber(count: Long, locale: Locale): String =
    CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(count)

/**
 * A comment of anybody: who wrote it and when, with [trailing] at the end of that line, and under it the text, as
 * wide as all of it.
 */
@Composable
private fun CommentRow(
    author: @Composable () -> Unit,
    text: String,
    /** Null when it isn't known. */
    time: Long?,
    /** Beside [author], however high it is itself. */
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** Quieter, as part of another. */
    isReply: Boolean = false,
    below: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val written = remember(context, time) {
        // With the year only when it isn't this one.
        val format = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        time?.let { DateUtils.formatDateTime(context, it, format) }
    }
    // What is between two comments is over the lower one, where its button has room in it.
    Column(modifier.fillMaxWidth().padding(top = if (isReply) 6.dp else 14.dp, bottom = if (isReply) 4.dp else 0.dp)) {
        Row {
            // The time goes under a long name.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).alignBy(MiddleOfAuthor),
            ) {
                Box(
                    Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height, mapOf(MiddleOfAuthor to placeable.height / 2)) { placeable.place(0, 0) }
                    },
                ) { author() }
                if (written != null) {
                    Text(written, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(
                Modifier.alignBy(MiddleOfAuthor).layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    // Without a height, so that the line gets no higher.
                    layout(placeable.width, 0, mapOf(MiddleOfAuthor to 0)) { placeable.place(0, -placeable.height / 2) }
                },
            ) { trailing() }
        }
        FoldingText(text, isQuiet = isReply, modifier = Modifier.padding(top = if (isReply) 0.dp else 4.dp))
        below()
    }
}

/** Folded to [FOLDED_LINES] lines, with a button to open it when it is longer. */
@Composable
private fun FoldingText(text: String, isQuiet: Boolean, modifier: Modifier = Modifier) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var isLong by remember(text) { mutableStateOf(false) }
    Column(modifier) {
        Text(
            text,
            style = if (isQuiet) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color = if (isQuiet) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            maxLines = if (isOpen) Int.MAX_VALUE else FOLDED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { isLong = if (isOpen) it.lineCount > FOLDED_LINES else it.hasVisualOverflow },
        )
        if (isLong) {
            FoldButton(stringResource(if (isOpen) R.string.comments_fold else R.string.comments_unfold)) { isOpen = !isOpen }
        }
    }
}

/** Its [label] begins where the text over it does. */
@Composable
private fun FoldButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 0.dp)) {
        // The button would center a label that is narrower than itself.
        Text(label, Modifier.widthIn(min = ButtonDefaults.MinWidth))
    }
}

@Composable
private fun OwnBadge() {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primary) {
        Text(
            stringResource(R.string.comments_me),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = AuthorPadding),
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
