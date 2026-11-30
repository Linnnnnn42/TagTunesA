package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class FullPlayerActions(
    val onDismiss: () -> Unit,
    val onPlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onCycleRepeat: () -> Unit,
    val onToggleShuffle: () -> Unit,
    val onToggleTag: (Long) -> Unit,
)

/**
 * Full-screen player sliding over the app. Drag it down (or press back) to close.
 * Tap the cover to switch to the scrolling lyrics view.
 */
@Composable
fun FullPlayer(
    visible: Boolean,
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    palette: PlayerPalette,
    tags: List<TagWithCount>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    actions: FullPlayerActions,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        // Never let the sheet travel above the top edge: that would uncover the screen underneath
        // along the bottom.
        val offset = remember { Animatable(heightPx).apply { updateBounds(lowerBound = 0f) } }
        val scope = rememberCoroutineScope()

        LaunchedEffect(visible, heightPx) {
            offset.animateTo(
                targetValue = if (visible) 0f else heightPx,
                animationSpec = if (visible) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f) else tween(260),
            )
        }
        BackHandler(enabled = visible) { actions.onDismiss() }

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
                        scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
                    },
                    onDragStopped = { velocity ->
                        if (offset.value > heightPx * 0.22f || velocity > 2200f) {
                            actions.onDismiss()
                        } else {
                            offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f))
                        }
                    },
                ),
        ) {
            PlayerContent(song, playback, lyrics, palette, tags, attachedTagIds, inheritedTagIds, actions)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PlayerContent(
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    palette: PlayerPalette,
    tags: List<TagWithCount>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    actions: FullPlayerActions,
) {
    var showLyrics by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top bar
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions.onDismiss) {
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_close),
                    tint = palette.title,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .background(palette.title.copy(alpha = 0.35f), CircleShape),
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showLyrics = !showLyrics }) {
                Icon(
                    if (showLyrics) Icons.Rounded.Album else Icons.AutoMirrored.Rounded.Notes,
                    contentDescription = stringResource(
                        if (showLyrics) R.string.player_show_cover else R.string.player_show_lyrics,
                    ),
                    tint = palette.title,
                )
            }
        }

        // Title + artist
        Text(
            text = song?.title ?: stringResource(R.string.player_empty_title),
            color = palette.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 8.dp)
                .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
        )
        Text(
            text = song?.artist ?: stringResource(R.string.player_empty_artist),
            color = palette.title.copy(alpha = 0.6f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 2.dp, bottom = 16.dp)
                .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
        )

        // Cover or lyrics
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
                label = "coverOrLyrics",
            ) { lyricsMode ->
                if (lyricsMode) {
                    LyricsPanel(
                        lyrics = lyrics,
                        positionMs = playback.positionMs,
                        palette = palette,
                        onSeek = actions.onSeek,
                        onShowCover = { showLyrics = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CoverArt(
                            path = song?.coverPath,
                            corner = 20.dp,
                            placeholderTint = palette.title.copy(alpha = 0.4f),
                            placeholderBackground = palette.title.copy(alpha = 0.1f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .shadow(18.dp, RoundedCornerShape(20.dp))
                                .clickable { showLyrics = true },
                        )
                    }
                }
            }
        }

        // Current lyric line (cover mode only)
        Box(Modifier.height(64.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (!showLyrics) {
                Text(
                    text = currentLyricLine(lyrics, playback.positionMs),
                    color = palette.lyrics,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    lineHeight = 19.sp,
                )
            }
        }

        SeekBar(playback, palette, enabled = song != null, onSeek = actions.onSeek)

        // Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.onToggleShuffle) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = stringResource(R.string.player_shuffle),
                    tint = palette.title.copy(alpha = if (playback.shuffle) 1f else 0.4f),
                )
            }
            IconButton(onClick = actions.onPrevious, modifier = Modifier.size(56.dp)) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                    tint = palette.title,
                    modifier = Modifier.size(40.dp),
                )
            }
            Surface(
                onClick = actions.onPlayPause,
                shape = CircleShape,
                color = palette.title,
                contentColor = palette.onTitle,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.player_pause else R.string.player_play,
                        ),
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            IconButton(
                onClick = actions.onNext,
                enabled = playback.hasNext,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                    tint = palette.title.copy(alpha = if (playback.hasNext) 1f else 0.35f),
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = actions.onCycleRepeat) {
                val (icon, label) = when (playback.repeatMode) {
                    RepeatMode.Off -> Icons.Rounded.Repeat to R.string.player_repeat_off
                    RepeatMode.All -> Icons.Rounded.Repeat to R.string.player_repeat_all
                    RepeatMode.One -> Icons.Rounded.RepeatOne to R.string.player_repeat_one
                }
                Icon(
                    icon,
                    contentDescription = stringResource(label),
                    tint = palette.title.copy(alpha = if (playback.repeatMode == RepeatMode.Off) 0.4f else 1f),
                )
            }
        }

        // Tags of the current song: tap to attach / detach.
        if (song != null && tags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 112.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                tags.forEach { tag ->
                    AttachTagChip(
                        name = tag.name,
                        attached = tag.id in attachedTagIds,
                        inherited = tag.id in inheritedTagIds,
                        onClick = { actions.onToggleTag(tag.id) },
                        accent = palette.title,
                        onAccent = palette.onTitle,
                        idleContent = palette.title,
                    )
                }
            }
        } else {
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(playback: PlaybackState, palette: PlayerPalette, enabled: Boolean, onSeek: (Long) -> Unit) {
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
private fun LyricsPanel(
    lyrics: Lyrics,
    positionMs: Long,
    palette: PlayerPalette,
    onSeek: (Long) -> Unit,
    onShowCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tapToCover = Modifier.clickable(interactionSource = null, indication = null, onClick = onShowCover)
    when (lyrics) {
        Lyrics.None -> Box(modifier.then(tapToCover), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.player_no_lyrics), color = palette.lyrics, fontWeight = FontWeight.Bold)
        }

        is Lyrics.Plain -> Text(
            text = lyrics.text,
            color = palette.title,
            fontSize = 17.sp,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            modifier = modifier
                .then(tapToCover)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
        )

        is Lyrics.Synced -> {
            val listState = rememberLazyListState()
            val index = remember(lyrics, positionMs) { LrcParser.currentIndex(lyrics.lines, positionMs) }
            val userDragging by listState.interactionSource.collectIsDraggedAsState()
            var followPlayback by remember { mutableStateOf(true) }
            val browsing = !followPlayback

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
                val viewport = listState.layoutInfo.viewportSize.height
                listState.animateScrollToItem(index.coerceAtLeast(0), scrollOffset = -viewport / 3)
            }

            LazyColumn(
                state = listState,
                modifier = modifier.then(tapToCover),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 120.dp),
            ) {
                itemsIndexed(lyrics.lines) { i, line ->
                    val active = i == index
                    Text(
                        text = line.text.ifBlank { "•  •  •" },
                        color = if (active) palette.title else palette.lyrics.copy(alpha = 0.55f),
                        fontSize = if (active) 20.sp else 16.sp,
                        lineHeight = if (active) 28.sp else 23.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = null,
                                indication = if (browsing) ripple() else null,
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
