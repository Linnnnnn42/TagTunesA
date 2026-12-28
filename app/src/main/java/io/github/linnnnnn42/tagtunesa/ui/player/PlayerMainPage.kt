package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.ui.components.IdleFade
import io.github.linnnnnn42.tagtunesa.ui.components.MarqueeLine
import io.github.linnnnnn42.tagtunesa.ui.components.MoreChevron

/**
 * The player's main page: title and artist, the cover (drawn on top by [PlayerContent], which
 * moves it between the pages) or the lyrics, the current lyric line, the seek bar and the
 * controls, and the "more" panel folded away below them.
 */
@Composable
internal fun MainPage(
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    lyricsStyle: LyricsStyle,
    palette: PlayerPalette,
    anchors: MorphAnchors,
    /** The pager's position, see [PlayerContent]. */
    position: () -> Float,
    /** Sideways: the cover or lyrics on the left, the rest on the right. */
    landscape: Boolean,
    onMain: Boolean,
    /** The lyrics in the cover's place. */
    showLyrics: Boolean,
    /** Sideways only: the lyrics in the controls' place, beside the cover. */
    lyricsBeside: Boolean,
    onShowCover: () -> Unit,
    onShowLyricsBeside: () -> Unit,
    onPickWords: (BigBangLyrics) -> Unit,
    showMore: Boolean,
    onShowMoreChange: (Boolean) -> Unit,
    /** Upright, the folded chevron fades with this (the page lines' fade); sideways it has none. */
    chevronFade: IdleFade,
    actions: FullPlayerActions,
) {
    val hasSong = song != null
    if (landscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp),
        ) {
            CoverOrLyrics(
                playback = playback,
                lyrics = lyrics,
                lyricsStyle = lyricsStyle,
                palette = palette,
                anchors = anchors,
                position = position,
                showLyrics = showLyrics,
                onShowCover = onShowCover,
                onPickWords = onPickWords,
                onSeek = actions.onSeek,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = TopBarHeight, bottom = 16.dp),
            )
            Spacer(Modifier.width(32.dp))
            // A tap on the current lyric line opens the lyrics here, in the controls' place.
            AnimatedContent(
                targetState = lyricsBeside,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                label = "controlsOrLyrics",
            ) { beside ->
                if (beside) {
                    LyricsPanel(
                        lyrics = lyrics,
                        style = lyricsStyle,
                        positionMs = playback.positionMs,
                        playing = playback.isPlaying,
                        palette = palette,
                        onSeek = actions.onSeek,
                        onShowCover = onShowCover,
                        onPickWords = onPickWords,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = TopBarHeight)
                            .mainFade(position),
                    )
                    return@AnimatedContent
                }
                // Below the page dots, centered in the height left: the screen is short sideways,
                // so the "more" panel takes the current lyric line's place.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = TopBarHeight),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TitleAndArtist(song, palette, anchors, position, onMain, actions, artistGap = 8.dp)
                    CurrentLyricLine(
                        visible = !showLyrics && !showMore,
                        lyrics = lyrics,
                        playback = playback,
                        wordByWord = lyricsStyle.lineWordByWord,
                        onMain = onMain,
                        palette = palette,
                        position = position,
                        height = 48.dp,
                        onClick = onShowLyricsBeside.takeIf { onMain },
                    )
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
                        verticalPadding = 4.dp,
                    )
                    // Sideways the chevron only comes with the open panel, to fold it away again;
                    // a swipe up still opens it.
                    More(song, palette, position, onMain, showMore, onShowMoreChange, actions, foldedChevron = false)
                }
            }
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(TopBarHeight))
        TitleAndArtist(song, palette, anchors, position, onMain, actions)
        CoverOrLyrics(
            playback = playback,
            lyrics = lyrics,
            lyricsStyle = lyricsStyle,
            palette = palette,
            anchors = anchors,
            position = position,
            showLyrics = showLyrics,
            onShowCover = onShowCover,
            onPickWords = onPickWords,
            onSeek = actions.onSeek,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        // Current lyric line (cover mode only; the lyrics view shows it already).
        CurrentLyricLine(
            visible = !showLyrics,
            lyrics = lyrics,
            playback = playback,
            wordByWord = lyricsStyle.lineWordByWord,
            onMain = onMain,
            palette = palette,
            position = position,
            height = 64.dp,
        )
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
        More(song, palette, position, onMain, showMore, onShowMoreChange, actions, chevronFade = chevronFade)
    }
}

/** The song's title (a stand-in: the real one is drawn on top) and its artists, each a link. */
@Composable
private fun TitleAndArtist(
    song: Song?,
    palette: PlayerPalette,
    anchors: MorphAnchors,
    position: () -> Float,
    onMain: Boolean,
    actions: FullPlayerActions,
    artistGap: Dp = 16.dp,
) {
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
            .padding(top = 2.dp, bottom = artistGap)
            .fillMaxWidth()
            .mainFade(position),
    )
}

/** The cover's place (it's drawn on top, see [PlayerContent]) or the scrolling lyrics. */
@Composable
private fun CoverOrLyrics(
    playback: PlaybackState,
    lyrics: Lyrics,
    lyricsStyle: LyricsStyle,
    palette: PlayerPalette,
    anchors: MorphAnchors,
    position: () -> Float,
    showLyrics: Boolean,
    onShowCover: () -> Unit,
    onPickWords: (BigBangLyrics) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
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
                    onSeek = onSeek,
                    onShowCover = onShowCover,
                    onPickWords = onPickWords,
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
}

/**
 * The lyric line being sung, under the cover, swept word by word with [wordByWord] when it is
 * word-timed (the sweep moves only while the main page is shown, [onMain]).
 */
@Composable
private fun CurrentLyricLine(
    visible: Boolean,
    lyrics: Lyrics,
    playback: PlaybackState,
    wordByWord: Boolean,
    onMain: Boolean,
    palette: PlayerPalette,
    position: () -> Float,
    height: Dp,
    /** A tap on the line, when it does something. */
    onClick: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Box(
            Modifier
                .height(height)
                .fillMaxWidth()
                .mainFade(position)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.player_show_lyrics),
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            val line = currentSyncedLine(lyrics, playback.positionMs)
            val sweep = remember(line, wordByWord) { coverLineSweep(line?.takeIf { wordByWord }) }
            if (sweep != null) {
                KaraokeLine(
                    line = sweep,
                    clock = rememberSteadyPlaybackClock(playback.positionMs, playback.isPlaying, enabled = onMain),
                    color = palette.sweepLit,
                    dimColor = palette.sweepDim,
                    style = LocalTextStyle.current.merge(
                        TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp,
                        ),
                    ),
                    maxLines = 2,
                )
                return@Box
            }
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
}

/**
 * The "more" panel, folded away under its chevron until swiped up or tapped. Without a
 * [foldedChevron] the chevron shows only while the panel is open. With a [chevronFade] the folded
 * chevron fades with it, keeping its place; the open one, which folds the panel away, never fades.
 */
@Composable
private fun More(
    song: Song?,
    palette: PlayerPalette,
    position: () -> Float,
    onMain: Boolean,
    showMore: Boolean,
    onShowMoreChange: (Boolean) -> Unit,
    actions: FullPlayerActions,
    foldedChevron: Boolean = true,
    chevronFade: IdleFade? = null,
) {
    if (song == null) {
        Spacer(Modifier.height(12.dp))
        return
    }
    // Opening the panel brings its chevron in fully; folding it away keeps it shown until the fade
    // has been woken, so the folded chevron starts shown and fades again after the idle time.
    val open = animateFloatAsState(if (showMore) 1f else 0f, label = "moreOpen")
    if (chevronFade != null) {
        var wasOpen by remember { mutableStateOf(showMore) }
        LaunchedEffect(showMore) {
            if (wasOpen && !showMore) chevronFade.wake()
            wasOpen = showMore
        }
    }
    Column(Modifier.mainFade(position), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(
            visible = foldedChevron || showMore,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(
                if (chevronFade == null) {
                    Modifier
                } else {
                    Modifier.graphicsLayer { alpha = maxOf(open.value, chevronFade.alpha.value) }
                },
            ) {
                MoreChevron(
                    open = showMore,
                    color = palette.title,
                    label = stringResource(if (showMore) R.string.player_hide_more else R.string.player_show_more),
                    enabled = onMain,
                ) {
                    // A tap on the hidden folded chevron only brings it back.
                    if (showMore || chevronFade?.pressedWhileHidden != true) onShowMoreChange(!showMore)
                }
            }
        }
        AnimatedVisibility(
            visible = showMore,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            // Without a folded chevron this is the player sideways.
            MorePanel(song, palette, actions, enabled = onMain, inOneRow = !foldedChevron)
        }
    }
}
