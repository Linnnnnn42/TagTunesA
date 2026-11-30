package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.animate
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.PlayingViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.TriStateTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
) {
    val tags by viewModel.filterTags.collectAsStateWithLifecycle()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val anyActive = tags.any { it.state != TagFilterState.Neutral }
    val anyIncluded = tags.any { it.state == TagFilterState.Include }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val panel = remember(scope) { PullDownPanelState(scope) }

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

        // The visible part of the panel grows from its bottom edge, as if pulled out from
        // under the header.
        Box(
            Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val height = panel.reveal.roundToInt().coerceIn(0, placeable.height)
                    layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
                },
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .onSizeChanged { panel.updateFullHeight(it.height) } // margins included
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .heightIn(max = 240.dp)
                        .nestedScroll(panel.panelConnection)
                        .verticalScroll(rememberScrollState()),
                ) {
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
                                    onClick = { viewModel.cycle(tag) },
                                )
                            }
                        }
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
}

/** How far the filter panel is pulled out, driven by drags on the list and on the panel itself. */
@Stable
private class PullDownPanelState(private val scope: CoroutineScope) {
    /** Visible height of the panel in px; 0 when hidden. */
    var reveal by mutableFloatStateOf(0f)
        private set

    /** Height of the whole panel in px. */
    private var fullHeight by mutableIntStateOf(0)

    private var settleJob: Job? = null

    val isOpen: Boolean get() = reveal > 0f

    fun updateFullHeight(height: Int) {
        if (height == fullHeight) return
        // A fully open panel stays fully open when its content grows or shrinks.
        val wasFull = fullHeight > 0 && reveal >= fullHeight
        fullHeight = height
        reveal = if (wasFull) height.toFloat() else reveal.coerceAtMost(height.toFloat())
    }

    fun toggle() = animateTo(open = reveal < fullHeight / 2f)

    /** Moves the panel edge by [dy] px and returns how much of it was used. */
    private fun dragBy(dy: Float): Float {
        settleJob?.cancel()
        val old = reveal
        reveal = (reveal + dy).coerceIn(0f, fullHeight.toFloat())
        return reveal - old
    }

    private fun animateTo(open: Boolean) {
        settleJob?.cancel()
        val target = if (open) fullHeight.toFloat() else 0f
        settleJob = scope.launch { animate(reveal, target) { value, _ -> reveal = value } }
    }

    /** After a drag, snaps a half-open panel open or shut, following a fast enough fling. */
    private fun settle(velocity: Velocity): Velocity {
        if (reveal <= 0f || reveal >= fullHeight) return Velocity.Zero
        animateTo(
            open = when {
                velocity.y > 1000f -> true
                velocity.y < -1000f -> false
                else -> reveal > fullHeight / 2f
            },
        )
        return velocity
    }

    /** On the list: pulling down at its top reveals the panel; scrolling up first hides it. */
    val listConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f && reveal > 0f) Offset(0f, dragBy(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f && source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity = settle(available)
    }

    /** On the panel: once its own tags can't scroll any further, a drag moves the panel. */
    val panelConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity = settle(available)
    }
}
