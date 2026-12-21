package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal val TopBarHeight = 32.dp
internal const val MAIN_TITLE_SP = 22f
internal const val HEADER_TITLE_SP = 15f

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
    // Sideways the main page has two lyrics views: in the cover's place (beside the controls) or in
    // the controls' place (beside the cover). Upright both show in the cover's place, and turning
    // sideways again brings back the one that was open.
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var lyricsInCover by rememberSaveable { mutableStateOf(false) }
    var lyricsInControls by rememberSaveable { mutableStateOf(false) }
    val showLyrics = lyricsInCover || (lyricsInControls && !landscape)
    val lyricsBeside = lyricsInControls && landscape
    fun showCover() {
        lyricsInCover = false
        lyricsInControls = false
    }
    // The "more" panel lives with the controls: it folds away while the lyrics take their place.
    LaunchedEffect(lyricsBeside, showMore) { if (lyricsBeside && showMore) onShowMoreChange(false) }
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
    // The title and play button, drawn on top, give way to the lyrics beside the cover.
    val controlsShown by animateFloatAsState(if (lyricsBeside) 0f else 1f, tween(250), label = "controlsShown")

    // The page lines, and upright the folded "more" chevron with them, fade away when the player is
    // left alone and come back on any touch; never while a screen reader explores the screen by touch.
    val dotsFade = rememberIdleFade(alwaysShown = rememberTouchExplorationEnabled())

    val closeLabel = stringResource(R.string.player_close)
    val moreLabel = stringResource(R.string.player_show_more)
    val lyricsLabel = stringResource(
        when {
            showLyrics -> R.string.player_show_cover
            lyricsBeside -> R.string.player_show_controls
            else -> R.string.player_show_lyrics
        },
    )
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPlaced { anchors.root = it }
            .idleFadeTouches(dotsFade)
            // Swipes and taps have no buttons any more; screen reader users get them as actions.
            .semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction(closeLabel) { actions.onDismiss(); true })
                    if (onMain) {
                        add(
                            CustomAccessibilityAction(lyricsLabel) {
                                if (showLyrics || lyricsBeside) showCover() else lyricsInCover = true
                                true
                            },
                        )
                    }
                    // Sideways the folded "more" panel has no chevron to tap.
                    if (onMain && landscape && hasSong && !showMore && !lyricsBeside) {
                        add(CustomAccessibilityAction(moreLabel) { onShowMoreChange(true); true })
                    }
                }
            },
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        // The cover's largest size: the width upright, the height sideways.
        val coverPx = with(LocalDensity.current) { minOf(maxWidth, maxHeight).toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = hasSong,
                    state = rememberDraggableState { delta ->
                        val low = if (dragStart > 0f) 0f else -1f
                        val high = if (dragStart < 0f) 0f else 1f
                        // Undispatched: the move lands at once, so a move still queued when the finger lifts
                        // can't cancel the settling animation and leave it stuck halfway.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { page.snapTo((page.value - delta / widthPx).coerceIn(low, high)) }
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
            MainPage(
                song = song,
                playback = playback,
                lyrics = lyrics,
                lyricsStyle = lyricsStyle,
                palette = palette,
                anchors = anchors,
                position = position,
                landscape = landscape,
                onMain = onMain,
                showLyrics = showLyrics,
                lyricsBeside = lyricsBeside,
                onShowCover = ::showCover,
                onShowLyricsBeside = { lyricsInControls = true },
                onPickWords = { bigBang = it },
                showMore = showMore,
                onShowMoreChange = onShowMoreChange,
                chevronFade = dotsFade,
                actions = actions,
            )
            SidePages(
                song = song,
                playback = playback,
                lyrics = lyrics,
                lineWordByWord = lyricsStyle.lineWordByWord,
                palette = palette,
                anchors = anchors,
                position = position,
                progress = progress,
                landscape = landscape,
                queueShown = queueShown,
                tagsShown = tagsShown,
                queue = queue,
                ai = ai,
                tagSections = tagSections,
                attachedTagIds = attachedTagIds,
                inheritedTagIds = inheritedTagIds,
                onNewTag = { creatingTag = true },
                actions = actions,
            )

            // ---- The parts that travel between the pages ---------------------------------
            Box(Modifier.fillMaxSize()) {
                CoverArt(
                    path = song?.coverPath,
                    corner = 0.dp,
                    placeholderTint = palette.title.copy(alpha = 0.4f),
                    placeholderBackground = palette.title.copy(alpha = 0.1f),
                    // Always at the main page's size (never beyond the player's shorter side), even when the
                    // song changes while the cover is small in a side page's header.
                    loadSizePx = coverPx.roundToInt(),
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
                                // Beside the lyrics, a tap on the cover brings the controls back.
                                Modifier.clickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = stringResource(
                                        if (lyricsBeside) R.string.player_show_controls else R.string.player_show_lyrics,
                                    ),
                                ) { if (lyricsBeside) showCover() else lyricsInCover = true }
                            } else {
                                Modifier
                            },
                        ),
                )
                Box(
                    Modifier
                        .morph({ anchors.mainTitle }, { anchors.tagsTitle }, progress, scaleContent = true)
                        .graphicsLayer { alpha = lerp(controlsShown, 1f, progress()) },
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
                    enabled = hasSong && !(lyricsBeside && onMain),
                    shape = CircleShape,
                    color = palette.title,
                    contentColor = palette.onTitle,
                    modifier = Modifier
                        .morph({ anchors.mainPlay }, { anchors.tagsPlay }, progress)
                        .graphicsLayer { alpha = lerp(controlsShown, 1f, progress()) },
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
                        .height(TopBarHeight)
                        .graphicsLayer { alpha = dotsFade.alpha.value },
                    contentAlignment = Alignment.Center,
                ) {
                    // A tap on the hidden lines only brings them back.
                    PageDots(palette, position, currentPage) { if (!dotsFade.pressedWhileHidden) goTo(it.toFloat()) }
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
