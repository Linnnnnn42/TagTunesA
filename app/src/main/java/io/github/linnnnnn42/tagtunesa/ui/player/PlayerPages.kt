package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.ListScrollbar
import io.github.linnnnnn42.tagtunesa.ui.components.MarqueeLine
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.PlayingBars
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val TopBarHeight = 32.dp
private const val MAIN_TITLE_SP = 22f
private const val HEADER_TITLE_SP = 15f

/**
 * Where the moving parts of the player sit on each page, relative to the player. Measured from
 * invisible stand-ins laid out on both pages; the real cover, title and play button are drawn
 * on top and glide between the two as the pages are swiped.
 */
@Stable
private class MorphAnchors {
    var root: LayoutCoordinates? = null
    var mainCover by mutableStateOf<Rect?>(null)
    var mainTitle by mutableStateOf<Rect?>(null)
    var mainPlay by mutableStateOf<Rect?>(null)
    var tagsCover by mutableStateOf<Rect?>(null)
    var tagsTitle by mutableStateOf<Rect?>(null)
    var tagsPlay by mutableStateOf<Rect?>(null)
}

/** Reports this element's bounds within the player to [store]. */
private fun Modifier.anchor(anchors: MorphAnchors, store: (Rect) -> Unit): Modifier =
    onGloballyPositioned { coordinates ->
        val root = anchors.root ?: return@onGloballyPositioned
        if (root.isAttached && coordinates.isAttached) store(root.localBoundingBoxOf(coordinates, clipBounds = false))
    }

/**
 * Lays the element out over the whole player at the bounds between [from] (progress 0) and
 * [to] (progress 1). Reads the progress only while placing, so a swipe never recomposes.
 * When [scaleContent] is set the content keeps its [from] size and is scaled down instead of
 * relaid out (for text, which should shrink, not rewrap).
 */
private fun Modifier.morph(
    from: () -> Rect?,
    to: () -> Rect?,
    progress: () -> Float,
    scaleContent: Boolean = false,
): Modifier = layout { measurable, constraints ->
    val b = to()
    val a = from() ?: b
    if (a == null || b == null) {
        val placeable = measurable.measure(Constraints.fixed(0, 0))
        return@layout layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }
    val p = progress()
    val r = lerp(a, b, p)
    if (scaleContent && a.height > 0f) {
        val scale = lerp(1f, b.height / a.height, p)
        val placeable = measurable.measure(
            Constraints.fixed((r.width / scale).roundToInt().coerceAtLeast(1), a.height.roundToInt().coerceAtLeast(1)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = r.left
                translationY = r.top
            }
        }
    } else {
        val placeable = measurable.measure(
            Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                translationX = r.left
                translationY = r.top
            }
        }
    }
}

/**
 * Fades out as a side page comes in, sliding the other way: left as the tags page comes in from
 * the right, right as the queue comes in from the left. [position] is the page, -1 through 1.
 */
private fun Modifier.mainFade(position: () -> Float): Modifier = graphicsLayer {
    val p = position()
    alpha = (1f - abs(p) * 1.6f).coerceIn(0f, 1f)
    translationX = -p * 48.dp.toPx()
}

/** Comes in from the right as the tags page comes in. */
private fun Modifier.tagsFade(position: () -> Float): Modifier = graphicsLayer {
    val p = position().coerceAtLeast(0f)
    alpha = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f)
    translationX = (1f - p) * 64.dp.toPx()
}

/** Comes in from the left as the queue page comes in. */
private fun Modifier.queueFade(position: () -> Float): Modifier = graphicsLayer {
    val p = (-position()).coerceAtLeast(0f)
    alpha = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f)
    translationX = -(1f - p) * 64.dp.toPx()
}

/**
 * The full player's three pages: the main page (cover or lyrics, controls) in the middle, the
 * song's tags swiped in from the right and the play queue swiped in from the left. Between the
 * main page and either side page the cover, title and play button move into a compact header
 * like the floating player's, shared by both side pages. [page] runs from -1 (queue) through 0
 * (main) to 1 (tags) and follows the finger. Swiping up on the main page opens the "more" panel
 * at the bottom.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerContent(
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    lyricsStyle: LyricsStyle,
    palette: PlayerPalette,
    tagSections: List<TagChipSection>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    queue: PlayQueue,
    ai: PlayerAi?,
    page: Animatable<Float, AnimationVector1D>,
    showMore: Boolean,
    onShowMoreChange: (Boolean) -> Unit,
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

    // A long-pressed lyric line, split into words to search for.
    var bigBang by remember { mutableStateOf<BigBangLyrics?>(null) }
    bigBang?.let { lyrics ->
        LyricsBigBangSheet(
            lyrics = lyrics,
            palette = palette,
            onSearch = actions.onSearchLyrics,
            onDismiss = { bigBang = null },
        )
    }

    val scope = rememberCoroutineScope()
    val anchors = remember { MorphAnchors() }
    // The page itself (-1 through 1), and how far it is from the main page (0 through 1): the
    // header morphs the same way towards either side page.
    val position = remember(page) { { page.value } }
    val progress = remember(page) { { abs(page.value) } }
    // Only thresholds recompose; the swipe itself is drawn from the progress directly.
    val currentPage by remember(page) { derivedStateOf { page.value.roundToInt() } }
    val onMain = currentPage == 0
    val tagsShown by remember(page) { derivedStateOf { page.value > 0f } }
    val queueShown by remember(page) { derivedStateOf { page.value < 0f } }
    val hasSong = song != null
    fun goTo(target: Float) {
        scope.launch { page.animateTo(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)) }
    }
    BackHandler(enabled = !onMain) { goTo(0f) }
    // The page a drag started on: one drag moves at most one page from it, never past the main page.
    var dragStart by remember { mutableFloatStateOf(0f) }
    val coverShown by animateFloatAsState(if (showLyrics) 0f else 1f, tween(250), label = "coverShown")

    val closeLabel = stringResource(R.string.player_close)
    val lyricsLabel = stringResource(if (showLyrics) R.string.player_show_cover else R.string.player_show_lyrics)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPlaced { anchors.root = it }
            // Swipes and taps have no buttons any more; screen reader users get them as actions.
            .semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction(closeLabel) { actions.onDismiss(); true })
                    if (onMain) add(CustomAccessibilityAction(lyricsLabel) { showLyrics = !showLyrics; true })
                }
            },
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = hasSong,
                    state = rememberDraggableState { delta ->
                        val low = if (dragStart > 0f) 0f else -1f
                        val high = if (dragStart < 0f) 0f else 1f
                        scope.launch { page.snapTo((page.value - delta / widthPx).coerceIn(low, high)) }
                    },
                    onDragStarted = { dragStart = page.value.roundToInt().toFloat() },
                    onDragStopped = { velocity ->
                        val p = page.value
                        goTo(
                            when {
                                velocity < -800f -> ceil(p)
                                velocity > 800f -> floor(p)
                                else -> p.roundToInt().toFloat()
                            },
                        )
                    },
                ),
        ) {
            // ---- Main page ---------------------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(TopBarHeight))
                // Stand-in for the title, which is drawn on top.
                Text(
                    text = song?.title ?: stringResource(R.string.player_empty_title),
                    fontSize = MAIN_TITLE_SP.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .anchor(anchors) { anchors.mainTitle = it }
                        .graphicsLayer { alpha = 0f },
                )
                // Each artist in the line is a link to the songs of that artist.
                val artistLine = song?.artist ?: stringResource(R.string.player_empty_artist)
                val artistText = remember(song, artistLine, onMain, palette.title, actions) {
                    buildAnnotatedString {
                        append(artistLine)
                        if (song?.artist == null || !onMain) return@buildAnnotatedString
                        val pressed = TextLinkStyles(pressedStyle = SpanStyle(color = palette.title))
                        for ((name, range) in ArtistNames.ranges(artistLine, ArtistNames.of(song))) {
                            addLink(
                                LinkAnnotation.Clickable(name, pressed) { actions.onArtist(name) },
                                range.first,
                                range.last + 1,
                            )
                        }
                    }
                }
                MarqueeLine(
                    text = artistText,
                    style = LocalTextStyle.current.copy(
                        color = palette.title.copy(alpha = 0.6f),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 16.dp)
                        .fillMaxWidth()
                        .mainFade(position),
                )

                // Cover (drawn on top, see below) or lyrics.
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
                                onPickWords = { bigBang = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .mainFade(position),
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                        .anchor(anchors) { anchors.mainCover = it },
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
                    Box(
                        Modifier
                            .height(64.dp)
                            .fillMaxWidth()
                            .mainFade(position),
                        contentAlignment = Alignment.Center,
                    ) {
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

                Box(Modifier.mainFade(position)) {
                    SeekBar(playback, palette, enabled = hasSong && onMain, onSeek = actions.onSeek)
                }

                Controls(
                    playback = playback,
                    palette = palette,
                    enabled = onMain,
                    actions = actions,
                    position = position,
                    playAnchor = Modifier.anchor(anchors) { anchors.mainPlay = it },
                )

                // The "more" panel, folded away until swiped up.
                if (hasSong) {
                    Column(Modifier.mainFade(position), horizontalAlignment = Alignment.CenterHorizontally) {
                        MoreChevron(showMore, palette, enabled = onMain) { onShowMoreChange(!showMore) }
                        AnimatedVisibility(
                            visible = showMore,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            MorePanel(song, palette, actions.onEditInLyrico, enabled = onMain)
                        }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }

            // ---- Side pages: tags and queue, under a shared header --------------------------
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(TopBarHeight))
                // Header like the floating player's; the cover, title and play button land here.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(52.dp).anchor(anchors) { anchors.tagsCover = it })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = song?.title ?: stringResource(R.string.player_empty_title),
                            fontSize = HEADER_TITLE_SP.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .fillMaxWidth()
                                .anchor(anchors) { anchors.tagsTitle = it }
                                .graphicsLayer { alpha = 0f },
                        )
                        Text(
                            text = currentLyricLine(lyrics, playback.positionMs),
                            color = palette.lyrics,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .graphicsLayer { alpha = ((progress() - 0.5f) * 2f).coerceIn(0f, 1f) }
                                .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.size(44.dp).anchor(anchors) { anchors.tagsPlay = it })
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (queueShown && hasSong) {
                        QueueList(
                            queue = queue,
                            playing = playback.isPlaying,
                            palette = palette,
                            onPlayAt = actions.onPlayAt,
                            modifier = Modifier
                                .fillMaxSize()
                                .queueFade(position),
                        )
                    }
                    if (tagsShown && hasSong) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .tagsFade(position)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 12.dp, bottom = 24.dp),
                        ) {
                            if (ai != null) {
                                val tagNames = remember(tagSections) {
                                    tagSections.flatMap { it.tags }.associate { it.id to it.name }
                                }
                                PlayerAiSuggestions(ai, attachedTagIds, tagNames, palette, Modifier.padding(bottom = 8.dp))
                            }
                            SectionedTagChips(
                                sections = tagSections,
                                modifier = Modifier.fillMaxWidth(),
                                titleColor = palette.title.copy(alpha = 0.7f),
                                centered = true,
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
                }
            }

            // ---- The parts that travel between the pages ---------------------------------
            Box(Modifier.fillMaxSize()) {
                CoverArt(
                    path = song?.coverPath,
                    corner = 0.dp,
                    placeholderTint = palette.title.copy(alpha = 0.4f),
                    placeholderBackground = palette.title.copy(alpha = 0.1f),
                    // Always at the main page's size (never wider than the player), even when the
                    // song changes while the cover is small in a side page's header.
                    loadSizePx = widthPx.roundToInt(),
                    modifier = Modifier
                        .morph({ anchors.mainCover }, { anchors.tagsCover }, progress)
                        .graphicsLayer {
                            val p = progress()
                            alpha = lerp(coverShown, 1f, p)
                            shape = RoundedCornerShape(lerp(20f, 14f, p).dp)
                            clip = true
                            shadowElevation = lerp(18f, 4f, p).dp.toPx() * alpha
                        }
                        .then(
                            if (!showLyrics && onMain) {
                                Modifier.clickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = stringResource(R.string.player_show_lyrics),
                                ) { showLyrics = true }
                            } else {
                                Modifier
                            },
                        ),
                )
                Box(
                    Modifier.morph({ anchors.mainTitle }, { anchors.tagsTitle }, progress, scaleContent = true),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        text = song?.title ?: stringResource(R.string.player_empty_title),
                        color = palette.title,
                        fontSize = MAIN_TITLE_SP.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
                    )
                }
                Surface(
                    onClick = actions.onPlayPause,
                    enabled = hasSong,
                    shape = CircleShape,
                    color = palette.title,
                    contentColor = palette.onTitle,
                    modifier = Modifier.morph({ anchors.mainPlay }, { anchors.tagsPlay }, progress),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (playback.isPlaying) R.string.player_pause else R.string.player_play,
                            ),
                            modifier = Modifier.fillMaxSize(0.56f),
                        )
                    }
                }
            }

            // ---- Page dots, shared by all pages ------------------------------------------
            if (hasSong) {
                Box(
                    Modifier
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .height(TopBarHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    PageDots(palette, position, currentPage) { goTo(it.toFloat()) }
                }
            }
        }
    }
}

/**
 * Three short lines at the top, for the queue, main and tags pages: the current page's is long.
 * Tap one to go to its page.
 */
@Composable
private fun PageDots(palette: PlayerPalette, position: () -> Float, current: Int, onSelect: (Int) -> Unit) {
    val names = listOf(R.string.player_page_queue, R.string.player_page_main, R.string.player_page_tags)
        .map { stringResource(it) }
    Row(
        Modifier
            .semantics { stateDescription = names[current + 1] }
            .padding(horizontal = 9.dp),
    ) {
        // Short lines; the current page's one is long. They stretch as the pages are swiped.
        names.forEachIndexed { index, name ->
            val target = index - 1
            Box(
                Modifier
                    .clickable(role = Role.Button, onClickLabel = name, interactionSource = null, indication = null) {
                        onSelect(target)
                    }
                    .padding(horizontal = 3.dp, vertical = 8.dp)
                    .layout { measurable, _ ->
                        val active = (1f - abs(position() - target)).coerceIn(0f, 1f)
                        val width = lerp(8.dp.toPx(), 24.dp.toPx(), active).roundToInt()
                        val height = 4.dp.roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        val active = (1f - abs(position() - target)).coerceIn(0f, 1f)
                        alpha = lerp(0.3f, 0.75f, active)
                    }
                    .background(palette.title, CircleShape),
            )
        }
    }
}

/**
 * The play queue in play order (shuffled while shuffle is on), opened on the current song.
 * Songs already played are dimmed. Tap a song to play it.
 */
@Composable
private fun QueueList(
    queue: PlayQueue,
    playing: Boolean,
    palette: PlayerPalette,
    onPlayAt: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Created each time the page comes in, so it opens with the current song near the top.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (queue.current - 2).coerceAtLeast(0))
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // Songs fade out as they scroll up under the header, rather than being cut off.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 32.dp.toPx()),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        ) {
            itemsIndexed(queue.entries, key = { _, entry -> entry.index }) { i, entry ->
                QueueRow(
                    song = entry.song,
                    current = i == queue.current,
                    played = queue.current >= 0 && i < queue.current,
                    playing = playing,
                    palette = palette,
                    onClick = { onPlayAt(entry.index) },
                )
            }
        }
        // In the page's side margin, clear of the rows; below the faded top.
        ListScrollbar(
            state = listState,
            color = palette.title.copy(alpha = 0.45f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 14.dp)
                .padding(top = 20.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun QueueRow(
    song: Song,
    current: Boolean,
    played: Boolean,
    playing: Boolean,
    palette: PlayerPalette,
    onClick: () -> Unit,
) {
    val content = palette.title.copy(alpha = if (played) 0.5f else 1f)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (current) palette.title.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { selected = current }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            path = song.coverPath,
            corner = 8.dp,
            placeholderTint = palette.title.copy(alpha = 0.4f),
            placeholderBackground = palette.title.copy(alpha = 0.1f),
            decorative = true,
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer { alpha = if (played) 0.5f else 1f },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = content,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The playing song gets the bars the song lists show, in front of its artist.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (current) {
                    // As tall as the artist's letters, not the song lists' larger bars.
                    PlayingBars(playing = playing, color = palette.title, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = song.artist ?: stringResource(R.string.player_empty_artist),
                    color = content.copy(alpha = content.alpha * 0.6f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// playAnchor goes on the play button rather than the row, so it isn't the composable's `modifier`.
@Suppress("ModifierParameter")
@Composable
private fun Controls(
    playback: PlaybackState,
    palette: PlayerPalette,
    enabled: Boolean,
    actions: FullPlayerActions,
    position: () -> Float,
    playAnchor: Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fade = Modifier.mainFade(position)
        IconButton(onClick = actions.onToggleShuffle, enabled = enabled, modifier = fade) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.player_shuffle),
                tint = palette.title.copy(alpha = if (playback.shuffle) 1f else 0.4f),
            )
        }
        IconButton(onClick = actions.onPrevious, enabled = enabled, modifier = fade.size(56.dp)) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                tint = palette.title,
                modifier = Modifier.size(40.dp),
            )
        }
        // Stand-in for the play button, which is drawn on top.
        Box(Modifier.size(72.dp).then(playAnchor))
        IconButton(
            onClick = actions.onNext,
            enabled = enabled && playback.hasNext,
            modifier = fade.size(56.dp),
        ) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                tint = palette.title.copy(alpha = if (playback.hasNext) 1f else 0.35f),
                modifier = Modifier.size(40.dp),
            )
        }
        IconButton(onClick = actions.onCycleRepeat, enabled = enabled, modifier = fade) {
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
}

/**
 * A flat chevron drawn like the drag handle at the top: points up while the "more" panel is
 * folded away and bends down once it is shown.
 */
@Composable
private fun MoreChevron(open: Boolean, palette: PlayerPalette, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (open) R.string.player_hide_more else R.string.player_show_more)
    val bend by animateFloatAsState(if (open) 1f else -1f, label = "moreChevron")
    val color = palette.title.copy(alpha = 0.35f)
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(width = 64.dp, height = 32.dp)
            .semantics { contentDescription = label },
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
            drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Extra actions for the playing song. */
@Composable
private fun MorePanel(song: Song, palette: PlayerPalette, onEditInLyrico: ((Song) -> Unit)?, enabled: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MoreItem(
            icon = Icons.Rounded.EditNote,
            title = stringResource(R.string.lyrico_edit),
            // Not installed: shown greyed out, so the feature can be found.
            subtitle = if (onEditInLyrico == null) stringResource(R.string.lyrico_not_installed) else null,
            enabled = enabled && onEditInLyrico != null,
            palette = palette,
        ) { onEditInLyrico?.invoke(song) }
    }
}

@Composable
private fun MoreItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    palette: PlayerPalette,
    onClick: () -> Unit,
) {
    val content = palette.title.copy(alpha = if (enabled) 1f else 0.4f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = palette.title.copy(alpha = 0.08f),
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = content)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = content)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = content.alpha * 0.8f))
                }
            }
        }
    }
}
