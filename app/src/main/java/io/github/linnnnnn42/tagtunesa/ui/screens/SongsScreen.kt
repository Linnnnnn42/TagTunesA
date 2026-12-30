package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SortOrder
import io.github.linnnnnn42.tagtunesa.ui.SongsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.LocateRequest
import io.github.linnnnnn42.tagtunesa.ui.components.PullDownPanel
import io.github.linnnnnn42.tagtunesa.ui.components.SelectedSongsTags
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionButtons
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionTools
import io.github.linnnnnn42.tagtunesa.ui.components.countText
import io.github.linnnnnn42.tagtunesa.ui.components.rememberPullDownPanelState
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSongSelection
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** A search for [query] in [field] (and the fields already searched), started outside the Songs tab. */
data class SearchRequest(val query: String, val field: SearchField, val nonce: Long = System.nanoTime())

@Composable
fun SongsScreen(
    viewModel: SongsViewModel,
    totalSongs: Int,
    settings: AppSettings,
    scanState: ScanState,
    currentSongId: Long?,
    isPlaying: Boolean,
    bottomInset: Dp,
    onPlay: (List<Song>, Int) -> Unit,
    onEditTags: (Song) -> Unit,
    onSortOrder: (SortOrder) -> Unit,
    onOpenSettings: () -> Unit,
    locate: LocateRequest? = null,
    onLocated: () -> Unit = {},
    /** A search started elsewhere (an artist, words of a lyric): show the box and the songs from the top. */
    searchRequest: SearchRequest? = null,
    onSearchShown: () -> Unit = {},
    /** Each library list in a new shuffled order: the list goes back to the top for it. */
    reshuffled: Flow<List<Song>> = emptyFlow(),
    selectionTools: SongSelectionTools,
) {
    val results by viewModel.results.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val fields by viewModel.searchFields.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val searching = query.isNotBlank()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The search box hides above the list and is pulled down like the Playing tab's filters.
    val panel = rememberPullDownPanelState()
    val panelOpen by remember { derivedStateOf { panel.isOpen } }

    BackHandler(enabled = panelOpen) { panel.close() }
    val selection = rememberSongSelection(selectionTools)
    // Tucking the panel away hides the keyboard; the query keeps filtering the list.
    LaunchedEffect(panelOpen) {
        if (!panelOpen) focusManager.clearFocus()
    }
    LaunchedEffect(searchRequest) {
        val request = searchRequest ?: return@LaunchedEffect
        // Wait for this search's songs to reach the list, so the old list's position doesn't hold.
        viewModel.awaitResults { it.query == request.query && request.field in it.fields }
        withFrameNanos {} // the panel needs to have been measured to open
        listState.scrollToItem(0)
        panel.open()
        onSearchShown()
    }
    LaunchedEffect(reshuffled) {
        reshuffled.collectLatest { library ->
            // Wait for the new order to reach the list: before that, the list would keep its
            // first song in view wherever the shuffle put it.
            viewModel.awaitResults { it.library == library }
            withFrameNanos {}
            listState.scrollToItem(0)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_songs),
            icon = Icons.Rounded.LibraryMusic,
            subtitle = when {
                selection.isOn -> selection.countText()
                searching -> pluralStringResource(R.plurals.search_results_count, results.size, results.size)
                else -> pluralStringResource(R.plurals.songs_count, totalSongs, totalSongs)
            },
            onDoubleTap = { scope.launch { listState.scrollToTop() } },
            progress = (scanState as? ScanState.Scanning)?.takeIf { it.total > 0 }?.let { scan ->
                { scan.done.toFloat() / scan.total }
            },
            actions = {
                if (selection.isOn) {
                    // Pulled down, the search box is there while songs are picked too.
                    SongSelectionButtons(selection, results, selectionTools)
                    return@TabHeader
                }
                if (searching) {
                    IconButton(onClick = { viewModel.setQuery("") }) {
                        Icon(
                            Icons.Rounded.SearchOff,
                            contentDescription = stringResource(R.string.search_reset),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        // Opening from the button means "I want to type": focus the box.
                        if (!panelOpen) focusRequester.requestFocus()
                        panel.toggle()
                    },
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = stringResource(
                            if (panelOpen) R.string.search_close else R.string.search_open,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                // The menu lives in a Box with its anchor: inside the spaced Row its popup node would
                // otherwise count as an extra child and push the buttons to the left.
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.songs_sort_by),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SortMenu(
                        expanded = menuOpen,
                        current = settings.sortOrder,
                        onDismiss = { menuOpen = false },
                        onSortOrder = {
                            menuOpen = false
                            onSortOrder(it)
                        },
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
        )

        PullDownPanel(panel) {
            Column(Modifier.padding(12.dp)) {
                TextField(
                    value = query,
                    onValueChange = viewModel::setQuery,
                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                val options = listOf(
                    SearchField.Title to R.string.search_filter_title,
                    SearchField.Artist to R.string.search_filter_artist,
                    SearchField.Lyrics to R.string.search_filter_lyrics,
                )
                MultiChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    options.forEachIndexed { index, (field, label) ->
                        val checked = field in fields
                        SegmentedButton(
                            checked = checked,
                            // The ViewModel keeps at least one field selected.
                            onCheckedChange = { viewModel.toggleField(field) },
                            shape = SegmentedButtonDefaults.itemShape(index, options.size),
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }

        SongList(
            songs = results,
            currentSongId = currentSongId,
            isPlaying = isPlaying,
            onPlay = { index -> onPlay(results, index) },
            onEditTags = onEditTags,
            state = listState,
            locate = locate,
            onLocated = onLocated,
            selection = selection,
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 16.dp),
            empty = {
                EmptyState(
                    if (scanState is ScanState.Scanning) stringResource(R.string.splash_loading)
                    else stringResource(R.string.general_no_songs_found),
                )
            },
            modifier = Modifier
                .weight(1f)
                .nestedScroll(panel.listConnection),
        )
    }

    SelectedSongsTags(selection, selectionTools)
}

@Composable
private fun SortMenu(
    expanded: Boolean,
    current: SortOrder,
    onDismiss: () -> Unit,
    onSortOrder: (SortOrder) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.songs_sort_by),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        listOf(
            SortOrder.Title to R.string.sort_title,
            SortOrder.Artist to R.string.sort_artist,
            SortOrder.DateAdded to R.string.sort_date_added,
            SortOrder.Duration to R.string.sort_duration,
            SortOrder.PlayCount to R.string.sort_play_count,
            SortOrder.Shuffle to R.string.sort_shuffle,
        ).forEach { (order, label) ->
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                trailingIcon = if (current == order) {
                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                } else {
                    null
                },
                onClick = { onSortOrder(order) },
            )
        }
    }
}
