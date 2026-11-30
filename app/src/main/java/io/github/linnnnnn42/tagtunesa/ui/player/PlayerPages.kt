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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TopBarHeight = 48.dp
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

/** Fades and slides out to the left as the tags page comes in. */
private fun Modifier.mainFade(progress: () -> Float): Modifier = graphicsLayer {
    val p = progress()
    alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
    translationX = -p * 48.dp.toPx()
}

/** Comes in from the right as the tags page comes in. */
private fun Modifier.tagsFade(progress: () -> Float): Modifier = graphicsLayer {
    val p = progress()
    alpha = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f)
    translationX = (1f - p) * 64.dp.toPx()
}

/**
 * The full player's two pages: the main page (cover or lyrics, controls) and, swiped in from
 * the right, the song's tags. Between them the cover, title and play button move into a compact
 * header like the floating player's. [page] runs from 0 (main) to 1 (tags) and follows the
 * finger. Swiping up on the main page opens the "more" panel at the bottom.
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

    val scope = rememberCoroutineScope()
    val anchors = remember { MorphAnchors() }
    val progress = remember(page) { { page.value } }
    // Only thresholds recompose; the swipe itself is drawn from the progress directly.
    val onMain by remember(page) { derivedStateOf { page.value < 0.5f } }
    val tagsShown by remember(page) { derivedStateOf { page.value > 0f } }
    val hasSong = song != null
    fun goTo(target: Float) {
        scope.launch { page.animateTo(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)) }
    }
    BackHandler(enabled = !onMain) { goTo(0f) }
    val coverShown by animateFloatAsState(if (showLyrics) 0f else 1f, tween(250), label = "coverShown")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPlaced { anchors.root = it },
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = hasSong,
                    state = rememberDraggableState { delta ->
                        scope.launch { page.snapTo((page.value - delta / widthPx).coerceIn(0f, 1f)) }
                    },
                    onDragStopped = { velocity ->
                        goTo(
                            when {
                                velocity < -800f -> 1f
                                velocity > 800f -> 0f
                                page.value > 0.5f -> 1f
                                else -> 0f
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
                Text(
                    text = song?.artist ?: stringResource(R.string.player_empty_artist),
                    color = palette.title.copy(alpha = 0.6f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 16.dp)
                        .mainFade(progress)
                        .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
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
                                modifier = Modifier
                                    .fillMaxSize()
                                    .mainFade(progress),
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
                            .mainFade(progress),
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

                Box(Modifier.mainFade(progress)) {
                    SeekBar(playback, palette, enabled = hasSong && onMain, onSeek = actions.onSeek)
                }

                Controls(
                    playback = playback,
                    palette = palette,
                    enabled = onMain,
                    actions = actions,
                    progress = progress,
                    playAnchor = Modifier.anchor(anchors) { anchors.mainPlay = it },
                )

                // The "more" panel, folded away until swiped up.
                if (hasSong) {
                    Column(Modifier.mainFade(progress), horizontalAlignment = Alignment.CenterHorizontally) {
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

            // ---- Tags page ---------------------------------------------------------------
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

                if (tagsShown && hasSong) {
                    Column(
                        Modifier
                            .weight(1f)
                            .tagsFade(progress)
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

            // ---- The parts that travel between the pages ---------------------------------
            Box(Modifier.fillMaxSize()) {
                CoverArt(
                    path = song?.coverPath,
                    corner = 0.dp,
                    placeholderTint = palette.title.copy(alpha = 0.4f),
                    placeholderBackground = palette.title.copy(alpha = 0.1f),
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
                                Modifier.clickable(interactionSource = null, indication = null) { showLyrics = true }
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

            // ---- Top bar, shared by both pages -------------------------------------------
            TopBar(
                palette = palette,
                progress = progress,
                onMain = onMain,
                hasSong = hasSong,
                showLyrics = showLyrics,
                onToggleLyrics = { showLyrics = !showLyrics },
                onTogglePage = { goTo(if (onMain) 1f else 0f) },
                onDismiss = actions.onDismiss,
            )
        }
    }
}

@Composable
private fun TopBar(
    palette: PlayerPalette,
    progress: () -> Float,
    onMain: Boolean,
    hasSong: Boolean,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onTogglePage: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The handle stays centred on the screen however many buttons sit on either side.
    Box(
        Modifier
            .statusBarsPadding()
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .height(TopBarHeight),
    ) {
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(R.string.player_close),
                tint = palette.title,
                modifier = Modifier.size(32.dp),
            )
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .background(palette.title.copy(alpha = 0.35f), CircleShape),
            )
            if (hasSong) PageDots(palette, progress, onMain, onTogglePage)
        }
        if (hasSong || showLyrics) {
            IconButton(
                onClick = onToggleLyrics,
                enabled = onMain,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .mainFade(progress),
            ) {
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
}

/** Two dots under the handle: which page is showing. Tap to switch. */
@Composable
private fun PageDots(palette: PlayerPalette, progress: () -> Float, onMain: Boolean, onToggle: () -> Unit) {
    val label = stringResource(if (onMain) R.string.player_page_tags else R.string.player_page_main)
    val state = stringResource(if (onMain) R.string.player_page_main else R.string.player_page_tags)
    Row(
        Modifier
            .clickable(role = Role.Button, onClickLabel = label, interactionSource = null, indication = null, onClick = onToggle)
            .semantics { stateDescription = state }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(2) { index ->
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        val p = progress()
                        val active = if (index == 0) 1f - p else p
                        alpha = lerp(0.25f, 0.75f, active)
                    }
                    .background(palette.title, CircleShape),
            )
        }
    }
}

@Composable
private fun Controls(
    playback: PlaybackState,
    palette: PlayerPalette,
    enabled: Boolean,
    actions: FullPlayerActions,
    progress: () -> Float,
    playAnchor: Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fade = Modifier.mainFade(progress)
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
