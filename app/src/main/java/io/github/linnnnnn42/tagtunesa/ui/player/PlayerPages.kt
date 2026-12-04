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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.MarqueeLine
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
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
