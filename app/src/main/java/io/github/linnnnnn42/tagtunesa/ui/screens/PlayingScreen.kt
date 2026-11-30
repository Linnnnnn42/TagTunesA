package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.PlayingViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.launch
import io.github.linnnnnn42.tagtunesa.ui.components.TriStateTagChip

/**
 * "Playing" tab: the playlist built from the tag filter tray at the bottom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayingScreen(
    viewModel: PlayingViewModel,
    currentSongId: Long?,
    isPlaying: Boolean,
    bottomInset: Dp,
    onPlay: (List<Song>, Int) -> Unit,
    onEditTags: (Song) -> Unit,
) {
    val tags by viewModel.filterTags.collectAsStateWithLifecycle()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val anyActive = tags.any { it.state != TagFilterState.Neutral }
    val anyIncluded = tags.any { it.state == TagFilterState.Include }
    var trayHeightPx by remember { mutableIntStateOf(0) }
    val trayHeight = with(LocalDensity.current) { trayHeightPx.toDp() }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_playing),
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            subtitle = pluralStringResource(R.plurals.playing_song_count, playlist.size, playlist.size),
            onDoubleTap = { scope.launch { listState.scrollToTop() } },
            actions = {
                if (anyActive) {
                    IconButton(onClick = viewModel::resetFilters) {
                        Icon(
                            Icons.Rounded.FilterAltOff,
                            contentDescription = stringResource(R.string.playing_clear_filters),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
        )
        Box(Modifier.weight(1f)) {
            SongList(
                songs = playlist,
                currentSongId = currentSongId,
                isPlaying = isPlaying,
                onPlay = { index -> onPlay(playlist, index) },
                onEditTags = onEditTags,
                state = listState,
                contentPadding = PaddingValues(top = 8.dp, bottom = trayHeight + bottomInset + 16.dp),
                empty = {
                    EmptyState(
                        text = stringResource(
                            if (anyIncluded) R.string.general_no_songs_found else R.string.playing_hint,
                        ),
                        icon = if (anyIncluded) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.Sell,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Tag filter tray, floating just above the mini player.
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = bottomInset + 8.dp)
                    .fillMaxWidth()
                    .onSizeChanged { trayHeightPx = it.height },
            ) {
                if (tags.isEmpty()) {
                    Text(
                        text = stringResource(R.string.songs_edit_tags_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .heightIn(max = 168.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { tag ->
                            TriStateTagChip(
                                name = tag.name,
                                state = tag.state,
                                onClick = { viewModel.cycle(tag) },
                            )
                        }
                    }
                }
            }
        }
    }
}
