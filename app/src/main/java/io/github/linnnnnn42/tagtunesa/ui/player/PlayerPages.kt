package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.PageLines
import io.github.linnnnnn42.tagtunesa.ui.components.RisingSheet
import io.github.linnnnnn42.tagtunesa.ui.components.idleFadeTouches
import io.github.linnnnnn42.tagtunesa.ui.components.rememberIdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.rememberTouchExplorationEnabled
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import kotlin.math.abs
import kotlin.math.roundToInt

internal val TopBarHeight = 32.dp
internal const val MAIN_TITLE_SP = 22f
internal const val HEADER_TITLE_SP = 15f

private val LinedPages = listOf(PlayerPage.Queue, PlayerPage.Main, PlayerPage.Tags)

/**
 * The full player's pages: the main page (cover or lyrics, controls) in the middle, the song's tags
 * swiped in from the right, the play queue from the left and the song's comments from below. Between
 * the main page and another the cover, title and play button move into a compact header like the
 * floating player's, shared by the others; only sideways the comments share the screen with the
 * controls instead. [pager] says where the player is, and follows the finger.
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
    pager: PlayerPager,
    comments: CommentsViewModel,
    zen: PlayerZen?,
    /** The player is open, and not on its way out. */
    isUp: Boolean,
    /** How far down the player is on its way in or out, in pixels, see [RisingSheet]. */
    below: () -> Float,
    onOpenZen: () -> Unit,
    actions: FullPlayerActions,
) {
    // Sideways the main page has two lyrics views: in the cover's place (beside the controls) or in
    // the controls' place (beside the cover). Upright both show in the cover's place, and turning
    // sideways again brings back the one that was open.
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var lyricsInCover by rememberSaveable { mutableStateOf(false) }
    var lyricsInControls by rememberSaveable { mutableStateOf(false) }
    val showLyrics = lyricsInCover || (lyricsInControls && !landscape)
    // The comments need the controls beside them; the lyrics come back when they go.
    val lyricsBeside = lyricsInControls && landscape && !pager.areCommentsShown
    // From the top each time they are opened there, and kept while the comments are in between.
    var besideOpened by rememberSaveable { mutableIntStateOf(0) }
    val besideScroll = key(lyrics, besideOpened) { rememberScrollState() }
    fun showCover() {
        lyricsInCover = false
        lyricsInControls = false
    }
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

    val anchors = remember { MorphAnchors() }
    // How far the traveling parts are in the header: they go there for every page but the comments
    // sideways, where the title and the controls stay and the comments take the cover's place.
    val progress = remember(pager, landscape) { { if (landscape) abs(pager.sideways) else pager.progress } }
    // Only thresholds recompose; the swipe itself is drawn from the progress directly.
    val onMain = pager.current == PlayerPage.Main
    val hasSong = song != null
    BackHandler(enabled = !onMain) { pager.goTo(PlayerPage.Main) }
    val coverShown by animateFloatAsState(if (showLyrics) 0f else 1f, tween(250), label = "coverShown")
    // The title and play button, drawn on top, give way to the lyrics beside the cover.
    val controlsShown by animateFloatAsState(if (lyricsBeside) 0f else 1f, tween(250), label = "controlsShown")

    // The page lines, and upright the chevron for the comments with them, fade away when the player is
    // left alone and come back on any touch; never while a screen reader explores the screen by touch.
    val dotsFade = rememberIdleFade(alwaysShown = rememberTouchExplorationEnabled())

    val closeLabel = stringResource(R.string.player_close)
    val commentsLabel = stringResource(R.string.player_show_comments)
    val backLabel = stringResource(R.string.player_show_main)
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
            .onSizeChanged { pager.size = it }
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
                    // Sideways there is no chevron to tap for them.
                    if (onMain && hasSong) {
                        add(CustomAccessibilityAction(commentsLabel) { pager.goTo(PlayerPage.Comments); true })
                    }
                    if (pager.current == PlayerPage.Comments) {
                        add(CustomAccessibilityAction(backLabel) { pager.goTo(PlayerPage.Main); true })
                    }
                }
            },
    ) {
        // The cover's largest size: the width upright, the height sideways.
        val coverPx = with(LocalDensity.current) { minOf(maxWidth, maxHeight).toPx() }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = hasSong,
                    state = rememberDraggableState { pager.drag(it, Orientation.Horizontal) },
                    onDragStarted = { pager.start() },
                    onDragStopped = { pager.release(it, Orientation.Horizontal) },
                ),
        ) {
            MainPage(
                song = song,
                playback = playback,
                lyrics = lyrics,
                lyricsStyle = lyricsStyle,
                palette = palette,
                anchors = anchors,
                pager = pager,
                landscape = landscape,
                onMain = onMain,
                showLyrics = showLyrics,
                lyricsBeside = lyricsBeside,
                besideScroll = besideScroll,
                onShowCover = ::showCover,
                onShowLyricsBeside = {
                    besideOpened++
                    lyricsInControls = true
                },
                onPickWords = { bigBang = it },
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
                pager = pager,
                headerProgress = progress,
                landscape = landscape,
                queue = queue,
                ai = ai,
                tagSections = tagSections,
                attachedTagIds = attachedTagIds,
                inheritedTagIds = inheritedTagIds,
                onNewTag = { creatingTag = true },
                actions = actions,
            )
            // Only once they are needed.
            if (pager.areCommentsShown) CommentsPage(comments, song, pager, palette, landscape, actions)

            // ---- The parts that travel between the pages ---------------------------------
            Box(Modifier.fillMaxSize()) {
                CoverArt(
                    path = song?.coverPath,
                    corner = 0.dp,
                    placeholderTint = palette.title.copy(alpha = 0.4f),
                    placeholderBackground = palette.title.copy(alpha = 0.1f),
                    // Always at the main page's size (never beyond the player's shorter side), even when the
                    // song changes while the cover is small in the header.
                    loadSizePx = coverPx.roundToInt(),
                    modifier = Modifier
                        .morph({ anchors.mainCover }, { anchors.tagsCover }, progress)
                        .graphicsLayer {
                            val p = progress()
                            // Sideways it gives its place to the comments, going up ahead of them.
                            val gone = if (landscape) pager.up else 0f
                            alpha = lerp(coverShown, 1f, p) * leavingAlpha(gone)
                            translationY = -gone * LeavingShift.toPx()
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
                        .morph(
                            { anchors.mainPlay },
                            { if (landscape && pager.areCommentsShown) anchors.commentsPlay else anchors.tagsPlay },
                            { pager.progress },
                        )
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

            // ---- Page dots, shared by the pages next to each other -----------------------
            if (hasSong && pager.current != PlayerPage.Comments) {
                Box(
                    Modifier
                        .windowInsetsPadding(playerInsets(landscape).only(WindowInsetsSides.Top))
                        .fillMaxWidth()
                        .height(TopBarHeight)
                        // From the comments there is no way sideways.
                        .graphicsLayer { alpha = dotsFade.alpha.value * (1f - pager.up * 2f).coerceAtLeast(0f) },
                    contentAlignment = Alignment.Center,
                ) {
                    // A line for each of the pages next to each other. A tap on the hidden lines only brings
                    // them back.
                    PageLines(
                        names = listOf(R.string.player_page_queue, R.string.player_page_main, R.string.player_page_tags)
                            .map { stringResource(it) },
                        color = palette.title,
                        position = { pager.sideways + 1f },
                        current = LinedPages.indexOf(pager.current),
                        onSelect = { if (!dotsFade.pressedWhileHidden) pager.goTo(LinedPages[it]) },
                    )
                }
            }
            // On every page: they all leave that corner and the camera's strip free.
            if (zen != null) ZenRing(zen.state, zen.ring, palette, landscape, running = isUp, below, onClick = onOpenZen)
        }
    }
}
