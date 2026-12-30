package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.domain.QueueEntry
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.RisingSheet
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.SheetPull
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarHeight
import io.github.linnnnnn42.tagtunesa.ui.screens.keepsScreenOn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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
    /** Whether Lyrico is installed; its button is greyed when it isn't. */
    val hasLyrico: Boolean = false,
    /** Opens the song in Lyrico, or says that it isn't installed. */
    val onEditInLyrico: (Song) -> Unit = {},
    /**
     * Opens what the song with this id is on platforms, in a sheet over the player. With a platform it is looked
     * for there at once.
     */
    val onMatch: (songId: Long, on: String?) -> Unit = { _, _ -> },
    /** The platform the song with this id is matched on, or null. */
    val matchedOn: (Long) -> Flow<String?> = { flowOf(null) },
    /** Leaves the player for the page with the plugins. */
    val onOpenPlugins: () -> Unit = {},
    /** Plays the song at this index of the player's queue (see [QueueEntry.index]). */
    val onPlayAt: (Int) -> Unit = {},
    /** The song's artists, with where each is a link in its artist line. */
    val artistLinks: (Song) -> List<Pair<String, IntRange>> = ArtistNames.Automatic::links,
    /** Shows the songs of this artist (a tap on the artist's name). */
    val onArtist: (String) -> Unit = {},
    /** Searches the songs' lyrics for this query (words picked from a lyric line). */
    val onSearchLyrics: (String) -> Unit = {},
)

/**
 * Full-screen player sliding over the app. Drag it down (or press back) to close.
 * Tap the cover to switch to the scrolling lyrics view. Swipe left for the song's tags, right
 * for the play queue, up for its comments (see [PlayerContent]). The player turns sideways
 * with the phone (see [PlayerOrientation]). While Zen mode runs, a ring opens its panel (see [ZenRing]).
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
    comments: CommentsViewModel,
    actions: FullPlayerActions,
    /** The AI's suggestion for the song, or null to leave the AI out. */
    ai: PlayerAi? = null,
    /** Zen mode, or null to leave it out. */
    zen: PlayerZen? = null,
    /** For what leaves the player from somewhere else, such as a sheet over it. */
    upright: Upright = remember { Upright() },
    /** It has risen and covers the app. */
    onUp: () -> Unit = {},
) {
    PlayerOrientation(open = visible, upright)
    // What leaves the player (closing it, showing songs found from it, going to the plugins) waits for the
    // screen to turn upright first, so the app under it never shows sideways.
    val playerActions = remember(actions, upright) {
        actions.copy(
            onDismiss = { upright.then(actions.onDismiss) },
            onOpenPlugins = { upright.then(actions.onOpenPlugins) },
            onArtist = { name -> upright.then { actions.onArtist(name) } },
            onSearchLyrics = { query -> upright.then { actions.onSearchLyrics(query) } },
        )
    }
    val pager = rememberPlayerPager()
    val playing by rememberUpdatedState(song)

    var wasOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(visible) {
        // Every time the player opens it starts on the main page; when only the activity was recreated
        // under it, it stays where it is.
        if (visible && !wasOpen) pager.jumpTo(PlayerPage.Main)
        wasOpen = visible
        if (!visible) return@LaunchedEffect
        // The comments are those of the song that plays as they come in, and stay with it.
        snapshotFlow { Triple(pager.areCommentsShown, pager.areCommentsAtRest, playing) }.collect { (areShown, areAtRest, song) ->
            when {
                !areShown -> comments.close()
                comments.song.value == null && song != null -> comments.open(song)
            }
            if (areAtRest) comments.arrive()
        }
    }
    var isZenOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) isZenOpen = false }
    if (zen != null && isZenOpen && visible) {
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        ZenSheet(zen, palette, wide = landscape, onDismiss = { isZenOpen = false })
    }
    val pull = remember(pager) { CommentsPull(pager) { playing != null } }
    RisingSheet(
        visible = visible,
        onDismiss = playerActions.onDismiss,
        pull = pull,
        // Not sooner, or they would vanish while the player slides away with them.
        onAway = comments::close,
        onUp = onUp,
        modifier = Modifier
            .background(palette.background)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = BACKGROUND_SHADE),
                ),
            )
            .then(if (keepsScreenOn(zen?.state, zen?.keepScreenOn == true, shows = visible)) Modifier.keepScreenOn() else Modifier),
        // Sideways the player stays until the screen has turned upright.
        dismissWaits = { upright.pending != null },
        ignoredTop = steadyStatusBarHeight(),
    ) { below ->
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
            pager = pager,
            comments = comments,
            zen = zen,
            isUp = visible,
            below = below,
            onOpenZen = { isZenOpen = true },
            actions = playerActions,
        )
    }
}

/** Drags on the player that are for the comments: up from the main page, and back down from them. */
private class CommentsPull(private val pager: PlayerPager, private val hasSong: () -> Boolean) : SheetPull {
    override fun begin(up: Boolean): Boolean {
        val isMine = when (pager.current) {
            PlayerPage.Main -> up && hasSong()
            PlayerPage.Comments -> true
            PlayerPage.Queue, PlayerPage.Tags -> false
        }
        if (isMine) pager.start()
        return isMine
    }

    override fun drag(by: Float) = pager.drag(by, Orientation.Vertical)

    override fun end(velocity: Float) = pager.release(velocity, Orientation.Vertical)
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
    /** How far lyrics without times are scrolled; synced ones find their own place. */
    plainScroll: ScrollState = rememberScrollState(),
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
                    .verticalScroll(plainScroll)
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
