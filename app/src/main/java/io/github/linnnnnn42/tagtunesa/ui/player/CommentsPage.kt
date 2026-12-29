package io.github.linnnnnn42.tagtunesa.ui.player

import android.icu.text.CompactDecimalFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import io.github.linnnnnn42.tagtunesa.ui.components.SongActions
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarHeight
import kotlinx.coroutines.flow.first
import java.util.Locale

/** Sideways there is no header to scroll under, only the edge of the screen: [HeaderFadeHeight] would be a waste of height. */
private val SidewaysFadeHeight = 12.dp

private const val FOLDED_LINES = 8

/** Replies to a comment that are shown before the others are asked for. */
private const val FIRST_REPLIES = 2

/** Between the edge of a card and what is on it. */
private val CardPadding = 16.dp

/** The same for the replies in it, and between them. */
private val ReplyPadding = 12.dp

/** The next page is asked for when no more than this many comments are left below. */
private const val LOAD_AHEAD = 6

/**
 * The page below the player's main one: what is said on platforms about the song [viewModel] has open.
 * Upright it is under the header the cover, title and play button land in (see [SidePages]), and begins
 * with what else can be done with the song. Sideways it takes the cover's place and the height of the top
 * bar above it, whose lines are gone by the time it glides up there, and those actions are under the play
 * buttons (see [MainPage]).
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
    // Sideways the comments go up to the screen's edge: a pull from there is for the hidden status bar, not for the page.
    val ignoredTop = if (landscape) steadyStatusBarHeight() else 0.dp
    // Colored like the player, as the sheet for picking words is.
    MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                Modifier
                    .fillMaxSize()
                    .playerBars(landscape)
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
                    // Touches beside the comments stay off the main page too, which is still there.
                    .pointerInput(pullBack, ignoredTop) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (down.position.y < ignoredTop.toPx()) return@awaitEachGesture
                            pullBack.touch {
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    }
                    .nestedScroll(pullBack)
                    .semantics { paneTitle = paneName },
            ) {
                Comments(viewModel, playing, animatedCardColors(palette), landscape, actions)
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

@Composable
private fun ColumnScope.Comments(
    viewModel: CommentsViewModel,
    playing: Song?,
    colors: CardColors,
    landscape: Boolean,
    actions: FullPlayerActions,
) {
    val song by viewModel.song.collectAsStateWithLifecycle()
    val latest by viewModel.comments.collectAsStateWithLifecycle()
    // One value for all of the page: the list reads what is in it once more while it is laid out, and if a page of
    // comments came just then, it would have the new ones with the old key at the end.
    val comments = latest
    val open = song
    val isOther = open != null && open.id != playing?.id
    // Sideways the page is no wider than the cover was, with its margins outside.
    val edge = if (landscape) 0.dp else 24.dp
    AnimatedVisibility(visible = isOther && playing != null) {
        Button(
            onClick = { playing?.let(viewModel::open) },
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
        val progress = comments.progress
        val isEmpty = comments.comments.isEmpty()
        val mayHaveMore = when (progress) {
            PlatformComments.Progress.Loading, PlatformComments.Progress.More, PlatformComments.Progress.Failed -> true
            else -> false
        }
        val platform = if (landscape || playing == null) null else matchedOn(playing, actions)
        val fade = if (landscape) SidewaysFadeHeight else HeaderFadeHeight
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = fade, bottom = 12.dp),
            modifier = Modifier.fillMaxSize().headerFade(fade),
        ) {
            // One item, with or without the actions, so that turning the phone keeps the place in the list.
            item(key = "top") {
                Column(Modifier.fillMaxWidth().padding(horizontal = edge)) {
                    if (!landscape && playing != null) SongActionButtons(playing, platform, actions)
                    Heading(open?.title?.takeIf { isOther }, comments, viewModel::choosePlatform)
                }
            }
            if (isEmpty && !mayHaveMore && progress != PlatformComments.Progress.Unknown) {
                item(key = "message") {
                    NoComments(comments, onMatch = { open?.let { actions.onMatch(it.id, comments.matchOn) } }, actions.onOpenPlugins)
                }
            }
            items(comments.comments, key = { it.key }, contentType = { "comment" }) {
                CommentCard(it.comment, colors, Modifier.animateItem().padding(horizontal = edge, vertical = 4.dp))
            }
            if (mayHaveMore) {
                // Another one after each page: the list keeps to the first item in sight, and if that is this one, as
                // in a low window, it would stay at the end and load page after page.
                item(key = "end ${comments.round}/${comments.comments.size}", contentType = "end") {
                    // With nothing over it yet it stands where the message for none would.
                    PlatformEnd(progress, viewModel::retry, Modifier.padding(horizontal = edge, vertical = if (isEmpty) 40.dp else 8.dp))
                }
            }
        }
        if (progress == PlatformComments.Progress.More) {
            // The heading is an item too, and so is what stands at the end.
            LoadAhead(listState, count = comments.comments.size + 2, onLoad = viewModel::loadMore)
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

/** Says whose comments these are when they aren't those of the song that plays; and at its end, which platform they are from. */
@Composable
internal fun Heading(otherSong: String?, comments: PlatformComments, onChoose: (id: String) -> Unit) {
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
        platform = { comments.current?.let { PlatformName(it, comments.platforms, onChoose) } },
    )
}

/**
 * Both on one row. When that is narrow or the font large, the platform's name is cut first, then the title takes
 * two lines; and before a word of it would be cut, the name goes under it.
 */
@Composable
private fun HeadingRow(title: @Composable () -> Unit, platform: @Composable () -> Unit) {
    Layout(contents = listOf(title, platform), modifier = Modifier.fillMaxWidth()) { (titles, names), constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val name = names.firstOrNull()
        val nameWhole = name?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        // The arrow and a few letters.
        val nameLeast = minOf(nameWhole, 32.dp.roundToPx() + 32.sp.roundToPx())
        val titleWhole = titles.single().maxIntrinsicWidth(Constraints.Infinity)
        val longestWord = titles.single().minIntrinsicWidth(Constraints.Infinity).coerceAtMost(width * 3 / 5)
        val titleLeast = minOf(titleWhole, maxOf(longestWord, width * 2 / 5))
        val left = width - (if (name == null) 0 else gap)
        val isOneRow = titleLeast + nameLeast <= left

        val nameWidth = if (isOneRow) (left - titleWhole).coerceIn(nameLeast, nameWhole) else minOf(nameWhole, width)
        val placedName = name?.measure(Constraints(maxWidth = nameWidth))
        val placedTitle = titles.single().measure(Constraints(maxWidth = if (isOneRow) left - nameWidth else width))
        val nameHeight = placedName?.height ?: 0
        val titleHeight = maxOf(48.dp.roundToPx(), placedTitle.height, if (isOneRow) nameHeight else 0)
        layout(width, if (isOneRow) titleHeight else titleHeight + nameHeight) {
            placedTitle.placeRelative(0, (titleHeight - placedTitle.height) / 2)
            placedName?.placeRelative(width - placedName.width, if (isOneRow) (titleHeight - nameHeight) / 2 else titleHeight)
        }
    }
}

/** Where the comments are from. With several platforms a tap switches between them. */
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
    onRetry: () -> Unit,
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

            PlatformComments.Progress.Unknown, PlatformComments.Progress.NoPlugin,
            PlatformComments.Progress.Unmatched, PlatformComments.Progress.End,
            -> Unit
        }
    }
}

/** In the place of the comments: why there are none, and what can be done about it. */
@Composable
private fun NoComments(comments: PlatformComments, onMatch: () -> Unit, onOpenPlugins: () -> Unit) = when (comments.progress) {
    PlatformComments.Progress.NoPlugin ->
        Message(stringResource(R.string.comments_no_plugin), stringResource(R.string.match_open_plugins), onOpenPlugins)

    PlatformComments.Progress.Unmatched -> Message(
        comments.matchOn?.let { stringResource(R.string.comments_match_on, it) } ?: stringResource(R.string.comments_match_first),
        stringResource(R.string.match_song),
        onMatch,
    )

    else -> Message(stringResource(R.string.comments_empty))
}

/** The [message], with a button under it that says [action]. */
@Composable
private fun Message(message: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = null, tint = color, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = color, textAlign = TextAlign.Center)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** A comment with its replies: only to be read, with nothing on it to tap but what unfolds it. */
@Composable
internal fun CommentCard(comment: PlatformComment, colors: CardColors, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.container, RoundedCornerShape(16.dp))
            .padding(start = CardPadding, top = CardPadding, end = CardPadding),
    ) {
        val hasReplies = comment.replies.isNotEmpty()
        CommentText(comment, colors, isReply = false, below = if (hasReplies) ReplyPadding else CardPadding)
        if (hasReplies) {
            Replies(comment.replies, colors)
            Spacer(Modifier.height(CardPadding))
        }
    }
}

/** In a block a level deeper, the first few until the others are asked for. */
@Composable
private fun Replies(replies: List<PlatformComment>, colors: CardColors) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val more = replies.size - FIRST_REPLIES
    val shown = if (isOpen) replies else replies.take(FIRST_REPLIES)
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.container, RoundedCornerShape(12.dp))
            .padding(start = ReplyPadding, top = ReplyPadding, end = ReplyPadding),
    ) {
        shown.forEachIndexed { index, reply ->
            CommentText(reply, colors, isReply = true, below = if (more > 0 && index == shown.lastIndex) 0.dp else ReplyPadding)
        }
        if (more > 0) {
            val label = if (isOpen) stringResource(R.string.comments_fold) else pluralStringResource(R.plurals.comments_replies, more, more)
            FoldButton(label, colors) { isOpen = !isOpen }
        }
    }
}

/** Who wrote it and when, and what; with a gap of [below] under it, for which a button there has room in itself. */
@Composable
private fun CommentText(comment: PlatformComment, colors: CardColors, isReply: Boolean, below: Dp) {
    val context = LocalContext.current
    val written = remember(context, comment.time) {
        // With the year only when it isn't this one.
        comment.time?.let { DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH) }
    }
    val style = MaterialTheme.typography.bodyMedium.let { if (isReply) it.copy(fontSize = 13.sp, lineHeight = 20.sp) else it.copy(lineHeight = 21.sp) }
    // A screen reader reads all that is over the text at once.
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                comment.user.ifBlank { stringResource(R.string.comments_someone) },
                style = style,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            comment.likes?.takeIf { it > 0 }?.let { Likes(it, colors.muted) }
        }
        if (written != null) Text(written, style = MaterialTheme.typography.bodySmall, color = colors.muted)
    }
    Spacer(Modifier.height(if (isReply) 4.dp else 8.dp))
    FoldingText(comment.text, style, colors, below)
}

@Composable
private fun Likes(count: Long, color: Color) {
    val locale = LocalConfiguration.current.locales[0]
    val short = remember(locale, count) { shortNumber(count, locale) }
    val spoken = pluralStringResource(R.plurals.comments_likes, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), short)
    Row(
        // As text and not as a description, which would be read in place of the name next to it.
        Modifier.padding(start = 12.dp).clearAndSetSemantics { text = AnnotatedString(spoken) },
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

/** Folded to [FOLDED_LINES] lines, with a button to open it when it is longer, or else a gap of [below]. */
@Composable
private fun FoldingText(text: String, style: TextStyle, colors: CardColors, below: Dp) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var isLong by remember(text) { mutableStateOf(false) }
    Text(
        text,
        style = style,
        color = colors.content,
        maxLines = if (isOpen) Int.MAX_VALUE else FOLDED_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { isLong = if (isOpen) it.lineCount > FOLDED_LINES else it.hasVisualOverflow },
    )
    if (isLong) {
        FoldButton(stringResource(if (isOpen) R.string.comments_fold else R.string.comments_unfold), colors) { isOpen = !isOpen }
    } else {
        Spacer(Modifier.height(below))
    }
}

/** Its [label] stands a little further in than the text over it: what shows while it is pressed goes as far around it on both sides. */
@Composable
private fun FoldButton(label: String, colors: CardColors, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = colors.content),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) { Text(label) }
}
