package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/**
 * A flat chevron drawn like the drag handle at the top: points up while the "more" panel is
 * folded away and bends down once it is shown.
 */
@Composable
internal fun MoreChevron(open: Boolean, palette: PlayerPalette, enabled: Boolean, onClick: () -> Unit) {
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
internal fun MorePanel(song: Song, palette: PlayerPalette, onEditInLyrico: ((Song) -> Unit)?, enabled: Boolean) {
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
