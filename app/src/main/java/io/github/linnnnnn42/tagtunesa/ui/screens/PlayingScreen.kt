package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import io.github.linnnnnn42.tagtunesa.ui.components.LocateRequest
import io.github.linnnnnn42.tagtunesa.ui.components.PullDownPanel
import io.github.linnnnnn42.tagtunesa.ui.components.rememberPullDownPanelState
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.TriStateTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.launch

/**
 * "Playing" tab: the playlist built from the tag filter. The filter panel hides above the list
 * and is pulled down like a drawer: drag the list down at its top (or tap the filter button) to
 * reveal it, drag it back up or scroll the list to tuck it away.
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
    locate: LocateRequest? = null,
    onLocated: () -> Unit = {},
    /** The preset whose rule is exactly the current filter, if any. */
    presetName: String? = null,
    onSavePreset: ((name: String, onResult: (PresetResult) -> Unit) -> Unit)? = null,
    /** Tagi's suggested combinations, shown over the tab; closed through its argument. */
    suggestSheet: (@Composable (onDismiss: () -> Unit) -> Unit)? = null,
) {
    val tags by viewModel.filterTags.collectAsStateWithLifecycle()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val anyActive = tags.any { it.state != TagFilterState.Neutral }
    // Included or required tags build a playlist (an empty one means nothing matched).
    val anyIncluded = tags.any { it.state == TagFilterState.Include || it.state == TagFilterState.Require }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val panel = rememberPullDownPanelState()
    var savingPreset by rememberSaveable { mutableStateOf(false) }
    var suggesting by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_playing),
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            subtitle = pluralStringResource(R.plurals.playing_song_count, playlist.size, playlist.size).let { count ->
                if (presetName != null) stringResource(R.string.playing_preset_subtitle, presetName, count) else count
            },
            onDoubleTap = { scope.launch { listState.scrollToTop() } },
            actions = {
                if (suggestSheet != null) {
                    IconButton(onClick = { suggesting = true }) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = stringResource(R.string.mix_suggest_title),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (anyActive && presetName == null && onSavePreset != null) {
                    IconButton(onClick = { savingPreset = true }) {
                        Icon(
                            Icons.Rounded.BookmarkAdd,
                            contentDescription = stringResource(R.string.playing_save_preset),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (anyActive) {
                    IconButton(onClick = viewModel::resetFilters) {
                        Icon(
                            Icons.Rounded.FilterAltOff,
                            contentDescription = stringResource(R.string.playing_clear_filters),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = panel::toggle) {
                    Icon(
                        Icons.Rounded.FilterList,
                        contentDescription = stringResource(
                            if (panel.isOpen) R.string.playing_hide_filters else R.string.playing_show_filters,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
        )

        PullDownPanel(panel, maxContentHeight = 240.dp) {
            if (tags.isEmpty()) {
                Text(
                    text = stringResource(R.string.songs_edit_tags_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                )
            } else {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tags.forEach { tag ->
                        TriStateTagChip(
                            name = tag.name,
                            state = tag.state,
                            isGroup = tag.isGroup,
                            onClick = { viewModel.cycle(tag) },
                            onLongClick = { viewModel.longPress(tag) },
                        )
                    }
                }
            }
        }

        SongList(
            songs = playlist,
            currentSongId = currentSongId,
            isPlaying = isPlaying,
            onPlay = { index -> onPlay(playlist, index) },
            onEditTags = onEditTags,
            state = listState,
            locate = locate,
            onLocated = onLocated,
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 16.dp),
            empty = {
                EmptyState(
                    text = stringResource(
                        if (anyIncluded) R.string.general_no_songs_found else R.string.playing_hint,
                    ),
                    icon = if (anyIncluded) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.Sell,
                )
            },
            modifier = Modifier
                .weight(1f)
                .nestedScroll(panel.listConnection),
        )
    }

    if (suggesting && suggestSheet != null) suggestSheet { suggesting = false }

    if (savingPreset && onSavePreset != null) {
        PresetNameDialog(
            title = stringResource(R.string.playing_save_preset),
            confirmLabel = stringResource(R.string.alert_save),
            initial = "",
            onConfirm = onSavePreset,
            onDismiss = { savingPreset = false },
        )
    }
}
