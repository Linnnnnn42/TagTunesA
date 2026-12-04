package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.ListScrollbar
import io.github.linnnnnn42.tagtunesa.ui.components.PlayingBars

/**
 * The play queue in play order (shuffled while shuffle is on), opened on the current song.
 * Songs already played are dimmed. Tap a song to play it.
 */
@Composable
internal fun QueueList(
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
