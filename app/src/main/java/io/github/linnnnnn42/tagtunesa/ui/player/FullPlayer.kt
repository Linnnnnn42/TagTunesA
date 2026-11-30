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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.draggable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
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
    /** Creates a tag and attaches it to the song. */
    val onCreateTag: (songId: Long, name: String, onResult: (TagResult) -> Unit) -> Unit,
    /** Opens the song in Lyrico; null (Lyrico not installed) hides the button. */
    val onEditInLyrico: ((Song) -> Unit)? = null,
)

/**
 * Full-screen player sliding over the app. Drag it down (or press back) to close.
 * Tap the cover to switch to the scrolling lyrics view. The song's tags stay folded away at the
 * bottom until the user swipes up (or taps the chevron).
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
    actions: FullPlayerActions,
    /** The AI's suggestion for the song, or null to leave the AI out. */
    ai: PlayerAi? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        // Never let the sheet travel above the top edge: that would uncover the screen underneath
        // along the bottom.
        val offset = remember { Animatable(heightPx).apply { updateBounds(lowerBound = 0f) } }
        val scope = rememberCoroutineScope()
        val canShowTags = song != null
        var showTags by rememberSaveable { mutableStateOf(false) }
        // How far the current drag went upwards while the sheet was fully open.
        var upDrag by remember { mutableFloatStateOf(0f) }
        val revealPx = with(LocalDensity.current) { 48.dp.toPx() }

        // Every time the player opens it starts with the tags folded away.
        LaunchedEffect(visible) {
            if (visible) showTags = false
        }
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
                        if (delta < 0 && offset.value <= 0f) upDrag -= delta
                        scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
                    },
                    onDragStarted = { upDrag = 0f },
                    onDragStopped = { velocity ->
                        when {
                            offset.value > heightPx * 0.22f || velocity > 2200f -> actions.onDismiss()
                            else -> {
                                // Swipe up opens the tags; a short pull down closes them again.
                                if (canShowTags && (upDrag > revealPx || velocity < -1200f)) {
                                    showTags = true
                                } else if (showTags && (offset.value > revealPx || velocity > 1200f)) {
                                    showTags = false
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
                ai = ai,
                showTags = showTags && canShowTags,
                canShowTags = canShowTags,
                onShowTagsChange = { showTags = it },
                actions = actions,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PlayerContent(
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    lyricsStyle: LyricsStyle,
    palette: PlayerPalette,
    tagSections: List<TagChipSection>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    ai: PlayerAi?,
    showTags: Boolean,
    canShowTags: Boolean,
    onShowTagsChange: (Boolean) -> Unit,
    actions: FullPlayerActions,
) {
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var creatingTag by rememberSaveable { mutableStateOf(false) }
    if (creatingTag && song != null) {
        // Colored like the player, so creating a tag doesn't break the mood.
        MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
            NewTagDialog(
                allowGroup = false,
                note = stringResource(R.string.tags_new_attach_note),
                onCreate = { name, _, onResult -> actions.onCreateTag(song.id, name, onResult) },
                onDismiss = { creatingTag = false },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top bar
        // The handle stays centred on the screen however many buttons sit on either side.
        Box(Modifier.fillMaxWidth()) {
            IconButton(onClick = actions.onDismiss, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_close),
                    tint = palette.title,
                    modifier = Modifier.size(32.dp),
                )
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(width = 36.dp, height = 4.dp)
                    .background(palette.title.copy(alpha = 0.35f), CircleShape),
            )
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                val onEditInLyrico = actions.onEditInLyrico
                if (song != null && onEditInLyrico != null) {
                    IconButton(onClick = { onEditInLyrico(song) }) {
                        Icon(
                            Icons.Rounded.EditNote,
                            contentDescription = stringResource(R.string.lyrico_edit),
                            tint = palette.title,
                        )
                    }
                }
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
                        style = lyricsStyle,
                        positionMs = playback.positionMs,
                        playing = playback.isPlaying,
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

        // Current lyric line (cover mode only; the lyrics view shows it already).
        AnimatedVisibility(
            visible = !showLyrics,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(Modifier.height(64.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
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

        // Tags of the current song (tap to attach / detach), folded away until asked for.
        if (canShowTags) {
            val toggleLabel = stringResource(if (showTags) R.string.player_hide_tags else R.string.player_show_tags)
            // A flat chevron drawn like the drag handle at the top: points up while the tags are
            // folded away and bends down once they are shown.
            val bend by animateFloatAsState(if (showTags) 1f else -1f, label = "tagsChevron")
            val chevronColor = palette.title.copy(alpha = 0.35f)
            IconButton(
                onClick = { onShowTagsChange(!showTags) },
                modifier = Modifier
                    .size(width = 64.dp, height = 32.dp)
                    .semantics { contentDescription = toggleLabel },
            ) {
                Canvas(Modifier.size(width = 36.dp, height = 12.dp)) {
                    val stroke = 4.dp.toPx()
                    val rise = 3.dp.toPx() * bend
                    val midY = size.height / 2
                    val half = stroke / 2
                    val path = Path().apply {
                        moveTo(half, midY - rise)
                        lineTo(size.width / 2, midY + rise)
                        lineTo(size.width - half, midY - rise)
                    }
                    drawPath(
                        path,
                        chevronColor,
                        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            AnimatedVisibility(
                visible = showTags,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    if (ai != null) {
                        val tagNames = remember(tagSections) {
                            tagSections.flatMap { it.tags }.associate { it.id to it.name }
                        }
                        PlayerAiSuggestions(ai, attachedTagIds, tagNames, palette)
                    }
                    SectionedTagChips(
                        sections = tagSections,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 4.dp, bottom = 12.dp),
                        titleColor = palette.title.copy(alpha = 0.7f),
                        centered = true,
                        // First, so it stays in view however many tags there are.
                        leading = {
                            AssistChip(
                                onClick = { creatingTag = true },
                                label = { Text(stringResource(R.string.tags_new_title)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                                },
                                shape = RoundedCornerShape(50),
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = palette.title,
                                    leadingIconContentColor = palette.title,
                                ),
                                border = AssistChipDefaults.assistChipBorder(
                                    enabled = true,
                                    borderColor = palette.title.copy(alpha = 0.45f),
                                ),
                            )
                        },
                    ) { tag ->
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
    style: LyricsStyle,
    positionMs: Long,
    playing: Boolean,
    palette: PlayerPalette,
    onSeek: (Long) -> Unit,
    onShowCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tapToCover = Modifier.clickable(interactionSource = null, indication = null, onClick = onShowCover)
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

        is Lyrics.Plain -> Text(
            text = lyrics.text,
            color = palette.title,
            fontSize = 17.sp,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            modifier = modifier
                .then(fadeEdges)
                .then(tapToCover)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 96.dp),
        )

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
}
