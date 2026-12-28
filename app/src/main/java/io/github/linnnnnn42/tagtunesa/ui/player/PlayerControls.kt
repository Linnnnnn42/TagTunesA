package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.RepeatMode

// playAnchor goes on the play button rather than the row, so it isn't the composable's `modifier`.
@Suppress("ModifierParameter")
@Composable
internal fun Controls(
    playback: PlaybackState,
    palette: PlayerPalette,
    enabled: Boolean,
    actions: FullPlayerActions,
    position: () -> Float,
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

/** Extra actions for the playing song; next to each other when [inOneRow], where the height is short. */
@Composable
internal fun MorePanel(song: Song, palette: PlayerPalette, actions: FullPlayerActions, enabled: Boolean, inOneRow: Boolean) {
    val comments: @Composable (Modifier) -> Unit = { modifier ->
        MoreItem(
            icon = Icons.AutoMirrored.Rounded.Comment,
            title = stringResource(R.string.comments_title),
            subtitle = null,
            enabled = enabled,
            palette = palette,
            isTile = inOneRow,
            modifier = modifier,
        ) { actions.onComments(song) }
    }
    val matches by remember(song.id, actions) { actions.matchesOf(song.id) }.collectAsStateWithLifecycle(emptyList())
    val match: @Composable (Modifier) -> Unit = { modifier ->
        MoreItem(
            icon = Icons.Rounded.TravelExplore,
            title = stringResource(R.string.match_song),
            subtitle = matches.takeIf { it.isNotEmpty() }?.joinToString(stringResource(R.string.list_separator)) { it.platform }
                ?.let { stringResource(R.string.match_song_on, it) },
            enabled = enabled,
            palette = palette,
            isTile = inOneRow,
            modifier = modifier,
        ) { actions.onMatch(song) }
    }
    val lyrico: @Composable (Modifier) -> Unit = { modifier ->
        MoreItem(
            icon = Icons.Rounded.EditNote,
            title = stringResource(R.string.lyrico_edit),
            // Not installed: shown greyed out, so the feature can be found.
            subtitle = if (actions.onEditInLyrico == null) stringResource(R.string.lyrico_not_installed) else null,
            enabled = enabled && actions.onEditInLyrico != null,
            palette = palette,
            isTile = inOneRow,
            modifier = modifier,
        ) { actions.onEditInLyrico?.invoke(song) }
    }
    val panel = Modifier
        .fillMaxWidth()
        .padding(top = 4.dp, bottom = 12.dp)
    if (inOneRow) {
        Row(panel.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            comments(Modifier.weight(1f).fillMaxHeight())
            match(Modifier.weight(1f).fillMaxHeight())
            lyrico(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(panel, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            comments(Modifier.fillMaxWidth())
            match(Modifier.fillMaxWidth())
            lyrico(Modifier.fillMaxWidth())
        }
    }
}

/** As a tile it is narrow and just as low, with its title alone under the icon. */
@Composable
private fun MoreItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean,
    palette: PlayerPalette,
    isTile: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val content = palette.title.copy(alpha = if (enabled) 1f else 0.4f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = palette.title.copy(alpha = 0.08f),
        contentColor = content,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        if (isTile) {
            Column(
                Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Text(
                    // Why it can't be used, if there is a reason.
                    subtitle?.takeIf { !enabled } ?: title,
                    style = MaterialTheme.typography.labelMedium,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            return@Surface
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = content)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = content)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = content.alpha * 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
