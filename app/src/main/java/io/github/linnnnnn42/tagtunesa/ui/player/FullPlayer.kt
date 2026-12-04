package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.domain.QueueEntry
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class FullPlayerActions(
    val onDismiss: () -> Unit,
    val onPlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onCycleRepeat: () -> Unit,
    val onToggleShuffle: () -> Unit,
    val onToggleTag: (Long) -> Unit,
    /** Creates a tag and attaches it to the song. */
    val onCreateTag: (songId: Long, name: String, onResult: (TagResult) -> Unit) -> Unit,
    /** Opens the song in Lyrico; null when Lyrico is not installed (the entry is greyed out). */
    val onEditInLyrico: ((Song) -> Unit)? = null,
    /** Plays the song at this index of the player's queue (see [QueueEntry.index]). */
    val onPlayAt: (Int) -> Unit = {},
    /** Shows the songs of this artist (a tap on the artist's name). */
    val onArtist: (String) -> Unit = {},
    /** Searches the songs' lyrics for this query (words picked from a lyric line). */
    val onSearchLyrics: (String) -> Unit = {},
)

/**
 * Full-screen player sliding over the app. Drag it down (or press back) to close.
 * Tap the cover to switch to the scrolling lyrics view. Swipe left for the song's tags, right
 * for the play queue (see [PlayerContent]); swipe up for more actions. The player turns sideways
 * with the phone (see [rememberPlayerOrientation]).
 */
@Composable
fun FullPlayer(
    visible: Boolean,
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    lyricsStyle: LyricsStyle,
    palette: PlayerPalette,
    tagSections: List<TagChipSection>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    queue: PlayQueue,
    actions: FullPlayerActions,
    /** The AI's suggestion for the song, or null to leave the AI out. */
    ai: PlayerAi? = null,
) {
    val upright = rememberPlayerOrientation(open = visible)
    // What leaves the player (closing it, showing songs found from it) waits for the screen to
    // turn upright first, so the app under it never shows sideways.
    val playerActions = remember(actions, upright) {
        actions.copy(
            onDismiss = { upright.then(actions.onDismiss) },
            onArtist = { name -> upright.then { actions.onArtist(name) } },
            onSearchLyrics = { query -> upright.then { actions.onSearchLyrics(query) } },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        // Never let the sheet travel above the top edge: that would uncover the screen underneath
        // along the bottom.
        val offset = remember { Animatable(heightPx).apply { updateBounds(lowerBound = 0f) } }
        val scope = rememberCoroutineScope()
        val canShowMore = song != null
        var showMore by rememberSaveable { mutableStateOf(false) }
        // -1 = queue page, 0 = main page, 1 = tags page; follows the finger while swiping.
        val page = remember { Animatable(0f) }
        // How far the current drag went upwards while the sheet was fully open.
        var upDrag by remember { mutableFloatStateOf(0f) }
        val revealPx = with(LocalDensity.current) { 48.dp.toPx() }

        // Every time the player opens it starts on the main page, with "more" folded away.
        LaunchedEffect(visible) {
            if (visible) {
                showMore = false
                page.snapTo(0f)
            }
        }
        LaunchedEffect(visible, heightPx) {
            offset.animateTo(
                targetValue = if (visible) 0f else heightPx,
                animationSpec = if (visible) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f) else tween(260),
            )
        }
        BackHandler(enabled = visible) { playerActions.onDismiss() }

        if (!visible && offset.value >= heightPx - 1f) return@BoxWithConstraints

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, offset.value.roundToInt()) }
                .background(palette.background)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.22f),
                    ),
                )
                // Swallow touches so they don't reach the screen underneath.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        if (delta < 0 && offset.value <= 0f) upDrag -= delta
                        // Undispatched: the move lands at once, so a move still queued when the finger lifts
                        // can't cancel the settling animation and leave it stuck halfway.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
                    },
                    onDragStarted = { upDrag = 0f },
                    onDragStopped = { velocity ->
                        when {
                            offset.value > heightPx * 0.22f || velocity > 2200f -> {
                                playerActions.onDismiss()
                                // Sideways the player stays until the screen has turned upright.
                                if (upright.pending != null) {
                                    offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f))
                                }
                            }
                            else -> {
                                // On the main page a swipe up opens "more"; a short pull down closes it.
                                val onMain = abs(page.value) < 0.5f
                                if (onMain && canShowMore && (upDrag > revealPx || velocity < -1200f)) {
                                    showMore = true
                                } else if (showMore && (offset.value > revealPx || velocity > 1200f)) {
                                    showMore = false
                                }
                                offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f))
                            }
                        }
                    },
                ),
        ) {
            PlayerContent(
                song = song,
                playback = playback,
                lyrics = lyrics,
                lyricsStyle = lyricsStyle,
                palette = palette,
                tagSections = tagSections,
                attachedTagIds = attachedTagIds,
                inheritedTagIds = inheritedTagIds,
                queue = queue,
                ai = ai,
                page = page,
                showMore = showMore && canShowMore,
                onShowMoreChange = { showMore = it },
                actions = playerActions,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekBar(playback: PlaybackState, palette: PlayerPalette, enabled: Boolean, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = playback.durationMs
    val progress = if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shown = if (dragging) dragValue else progress

    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = shown,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                if (duration > 0) onSeek((dragValue * duration).toLong())
                dragging = false
            },
            enabled = enabled && duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = palette.title,
                activeTrackColor = palette.title,
                inactiveTrackColor = palette.title.copy(alpha = 0.25f),
                disabledThumbColor = palette.title.copy(alpha = 0.3f),
                disabledInactiveTrackColor = palette.title.copy(alpha = 0.15f),
            ),
            thumb = {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(palette.title, CircleShape),
                )
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    thumbTrackGapSize = 0.dp,
                    drawStopIndicator = null,
                    modifier = Modifier.height(4.dp),
                    colors = SliderDefaults.colors(
                        activeTrackColor = palette.title,
                        inactiveTrackColor = palette.title.copy(alpha = 0.25f),
                        disabledActiveTrackColor = palette.title.copy(alpha = 0.3f),
                        disabledInactiveTrackColor = palette.title.copy(alpha = 0.15f),
                    ),
                    enabled = enabled && duration > 0,
                )
            },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                formatDuration(if (dragging) (dragValue * duration).toLong() else playback.positionMs),
                color = palette.title.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(formatDuration(duration), color = palette.title.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}

/**
 * Scrolling lyrics. A tap goes back to the cover. Synced lyrics follow playback; after the user
 * drags them they are "browsing" for a few seconds, and during that time a tap on a line jumps
 * playback to it instead.
 */
@Composable
internal fun LyricsPanel(
    lyrics: Lyrics,
    style: LyricsStyle,
    positionMs: Long,
    playing: Boolean,
    palette: PlayerPalette,
    onSeek: (Long) -> Unit,
    onShowCover: () -> Unit,
    /** A long press on a line: the lyrics, from that line, to pick words from. */
    onPickWords: (BigBangLyrics) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tapToCover = Modifier.clickable(interactionSource = null, indication = null, onClick = onShowCover)
    val haptics = LocalHapticFeedback.current
    // Lines fade out towards the top and bottom; only the middle is fully clear.
    val fadeEdges = Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to Color.Black,
                    0.7f to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    when (lyrics) {
        Lyrics.None -> Box(modifier.then(tapToCover), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.player_no_lyrics), color = palette.lyrics, fontWeight = FontWeight.Bold)
        }

        is Lyrics.Plain -> {
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                text = lyrics.text,
                color = palette.title,
                fontSize = 17.sp,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center,
                onTextLayout = { layout = it },
                modifier = modifier
                    .then(fadeEdges)
                    .then(tapToCover)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 96.dp)
                    .pointerInput(lyrics) {
                        detectTapGestures(
                            onTap = { onShowCover() },
                            onLongPress = { at ->
                                // The line of the text under the finger, not just the wrapped row.
                                val offset = layout?.getOffsetForPosition(at) ?: return@detectTapGestures
                                val pressed = lyrics.text.substring(0, offset).count { it == '\n' }
                                BigBangLyrics.of(lyrics.text.split('\n').map { listOf(it) }, pressed)?.let {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPickWords(it)
                                }
                            },
                        )
                    },
            )
        }

        is Lyrics.Synced -> {
            val listState = rememberLazyListState()
            val index = remember(lyrics, positionMs) { LrcParser.currentIndex(lyrics.lines, positionMs) }
            val userDragging by listState.interactionSource.collectIsDraggedAsState()
            var followPlayback by remember { mutableStateOf(true) }
            val browsing = !followPlayback
            val wordTimed = remember(lyrics) { lyrics.lines.any { it.words.isNotEmpty() || it.pronunciationWords.isNotEmpty() } }
            val clock = rememberPlaybackClock(positionMs, playing, enabled = style.wordByWord && wordTimed)

            // Stop following while the user browses the lyrics; resume 3 s after they let go.
            LaunchedEffect(userDragging) {
                if (userDragging) {
                    followPlayback = false
                } else if (!followPlayback) {
                    delay(3_000)
                    followPlayback = true
                }
            }
            LaunchedEffect(index, followPlayback) {
                if (!followPlayback) return@LaunchedEffect
                val target = index.coerceAtLeast(0)
                // Bring the line on screen first if it is far away, then glide it to the middle.
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) listState.scrollToItem(target)
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return@LaunchedEffect
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                listState.animateScrollBy(item.offset + item.size / 2f - viewportCenter)
            }

            BoxWithConstraints(modifier) {
                // Half a screen of padding at both ends lets the first and last lines reach the middle.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(fadeEdges)
                        .then(tapToCover),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(vertical = maxHeight / 2),
                ) {
                itemsIndexed(lyrics.lines) { i, line ->
                    SyncedLyricLine(
                        line = line,
                        active = i == index,
                        style = style,
                        palette = palette,
                        clock = clock,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                interactionSource = null,
                                indication = if (browsing) ripple() else null,
                                onLongClick = {
                                    BigBangLyrics.of(lyrics.lines.map { listOf(it.text) + it.translations }, i)
                                        ?.let(onPickWords)
                                },
                            ) {
                                if (browsing) {
                                    onSeek(line.timeMs)
                                    followPlayback = true
                                } else {
                                    onShowCover()
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                    )
                }
                }
            }
        }
    }
}
