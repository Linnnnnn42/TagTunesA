package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.zenClock
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.screens.rememberZenRemaining

/**
 * The floating player above the tab bar: cover, title, the current lyric line, play/pause and
 * next. Tap it (or swipe it up) to open the full player; long-press it to find the song in the
 * list ([onLocate]). [lyricLine] is a single line, already reduced to what the user chose to see
 * (see [miniLyricText]); [lyricSweep] is the same line to light up word by word instead, when
 * the user chose that and it is word-timed (see [miniLineSweep]). The sweep moves only while
 * [shown].
 *
 * While Zen mode runs ([zen]), the lyric line gives way to the phase and its time left
 * ("专注 18:42"); a tap on that line opens Zen mode's page ([onOpenZen]), anywhere else the player.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    song: Song?,
    playback: PlaybackState,
    lyricLine: String,
    lyricSweep: SweptLine?,
    shown: Boolean,
    palette: PlayerPalette,
    onOpen: () -> Unit,
    onLocate: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    zen: ZenState? = null,
    onOpenZen: () -> Unit = {},
) {
    val shape = RoundedCornerShape(22.dp)
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = shape,
        color = palette.background,
        contentColor = palette.title,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -48f) onOpen() },
                    onVerticalDrag = { _, dy -> total += dy },
                )
            },
    ) {
        // Clicks go on the content, which the surface clips to its shape, ripple included.
        Box(
            Modifier.combinedClickable(
                onClickLabel = stringResource(R.string.player_open),
                onClick = onOpen,
                onLongClickLabel = stringResource(R.string.mini_player_locate),
                onLongClick = {
                    if (song != null) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLocate()
                    }
                },
            ),
        ) {
            Row(
                modifier = Modifier
                    .height(68.dp)
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    path = song?.coverPath,
                    corner = 14.dp,
                    modifier = Modifier.size(52.dp),
                    placeholderTint = palette.title.copy(alpha = 0.5f),
                    placeholderBackground = palette.title.copy(alpha = 0.12f),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = song?.title ?: stringResource(R.string.player_empty_title),
                        color = palette.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
                    )
                    // Tucked up against the title; offset so the title keeps its place.
                    val tucked = Modifier.offset(y = (-2).dp)
                    if (zen != null) {
                        // Just where the lyric line sits, as tall as it is (the touch slack takes no room).
                        ZenMiniLine(zen, color = palette.lyrics, onClick = onOpenZen, modifier = tucked)
                    } else if (lyricSweep != null) {
                        KaraokeLine(
                            line = lyricSweep,
                            clock = rememberSteadyPlaybackClock(playback.positionMs, playback.isPlaying, enabled = shown),
                            color = palette.sweepLit,
                            dimColor = palette.sweepDim,
                            style = LocalTextStyle.current.merge(
                                TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                            ),
                            maxLines = 1,
                            modifier = tucked,
                        )
                    } else {
                        Text(
                            text = lyricLine,
                            color = palette.lyrics,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = tucked.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
                        )
                    }
                }
                IconButton(onClick = onPlayPause, enabled = song != null) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.player_pause else R.string.player_play,
                        ),
                        tint = palette.title,
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = onNext, enabled = playback.hasNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.player_next),
                        tint = palette.title.copy(alpha = if (playback.hasNext) 1f else 0.35f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            // Thin progress line along the bottom edge.
            val fraction = if (playback.durationMs > 0) {
                (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 18.dp)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.title.copy(alpha = 0.15f), MaterialTheme.shapes.small),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 18.dp)
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(palette.title.copy(alpha = 0.8f), MaterialTheme.shapes.small),
            )
        }
    }
}

/**
 * Zen mode's phase and its time left, counting down: "专注 18:42", in the lyric line's style and
 * place. A tap opens Zen mode's page, with a rounded ripple; the target reaches [TOUCH_SLACK]
 * beyond the line on every side without taking room, so nothing around it moves.
 */
@Composable
private fun ZenMiniLine(state: ZenState, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val remaining = rememberZenRemaining(state)
    val phase = stringResource(
        if (state.phase.kind == ZenPhaseKind.Focus) R.string.zen_phase_focus else R.string.zen_phase_rest,
    )
    Row(
        modifier
            .layout { measurable, constraints ->
                // Laid out as big as the line alone; the slack around it spills over its neighbours.
                val slack = TOUCH_SLACK.roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                val height = (placeable.height - 2 * slack).coerceAtLeast(0)
                layout(placeable.width, height) { placeable.place(0, -slack) }
            }
            .clip(RoundedCornerShape(50))
            .clickable(onClickLabel = stringResource(R.string.zen_title), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = TOUCH_SLACK),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.SelfImprovement,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (state.paused) stringResource(R.string.zen_paused_left, zenClock(remaining))
            else stringResource(R.string.zen_mini_status, phase, zenClock(remaining)),
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            // Every digit as wide as the others, so the line holds still as it counts.
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

/** How far the Zen line's touch target and ripple reach above and below the line itself. */
private val TOUCH_SLACK = 7.dp
