package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode
import io.github.linnnnnn42.tagtunesa.ui.components.LyricoIconButton
import io.github.linnnnnn42.tagtunesa.ui.components.MatchIconButton

// playAnchor goes on the play button rather than the row, so it isn't the composable's `modifier`.
@Suppress("ModifierParameter")
@Composable
internal fun Controls(
    playback: PlaybackState,
    palette: PlayerPalette,
    enabled: Boolean,
    actions: FullPlayerActions,
    /** On each button but the play button, which goes its own way. */
    fade: Modifier,
    playAnchor: Modifier,
    verticalPadding: Dp = 12.dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = verticalPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
 * Sideways: the seek bar and the controls under it. As the comments come in on the other half, the
 * seek bar goes, the controls move up into its place, and what else can be done with the song comes
 * in under them. The height stays, so nothing around it moves.
 */
@Composable
internal fun SidewaysControls(
    song: Song?,
    playback: PlaybackState,
    palette: PlayerPalette,
    anchors: MorphAnchors,
    pager: PlayerPager,
    /** Whether the main page is shown, with the seek bar. */
    onMain: Boolean,
    /** Whether the controls can be used, on the main page and beside the comments. */
    enabled: Boolean,
    actions: FullPlayerActions,
) {
    Box(contentAlignment = Alignment.BottomCenter) {
        Column {
            Box(
                Modifier
                    .onSizeChanged { anchors.seekBarHeight = it.height.toFloat() }
                    .mainFade(pager),
            ) {
                SeekBar(playback, palette, enabled = song != null && onMain, onSeek = actions.onSeek)
            }
            Controls(
                playback = playback,
                palette = palette,
                enabled = enabled,
                actions = actions,
                fade = Modifier.stayingFade(pager) { anchors.seekBarHeight },
                playAnchor = Modifier.anchor(anchors) { anchors.mainPlay = it },
                verticalPadding = 4.dp,
            )
        }
        if (song != null && pager.areCommentsShown) {
            Row(
                Modifier
                    .height(with(LocalDensity.current) { anchors.seekBarHeight.toDp() })
                    .graphicsLayer { alpha = comingAlpha(pager.up) },
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MatchIconButton(matchedOn(song, actions), palette.title, onClick = { actions.onMatch(song.id, null) })
                LyricoIconButton(actions.hasLyrico, palette.title, onClick = { actions.onEditInLyrico(song) })
            }
        }
    }
}

/** The platform the [song] is matched on, or null. */
@Composable
internal fun matchedOn(song: Song, actions: FullPlayerActions): String? =
    remember(song.id, actions) { actions.matchedOn(song.id) }.collectAsStateWithLifecycle(null).value
