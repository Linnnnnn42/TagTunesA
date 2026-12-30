package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.FilterTag
import io.github.linnnnnn42.tagtunesa.ui.appFilterTags
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.PullDownPanel
import io.github.linnnnnn42.tagtunesa.ui.components.SelectedSongsTags
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionButtons
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionTools
import io.github.linnnnnn42.tagtunesa.ui.components.TagFilterChips
import io.github.linnnnnn42.tagtunesa.ui.components.countText
import io.github.linnnnnn42.tagtunesa.ui.components.rememberFilterArtists
import io.github.linnnnnn42.tagtunesa.ui.components.rememberPullDownPanelState
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSongSelection
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding

/** What can be done to a preset from its page. */
class PresetDetailActions(
    val onBack: () -> Unit,
    val onPlay: (List<Song>, Int) -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    val onEditTags: (Song) -> Unit,
    val onCycle: (FilterTag) -> Unit,
    val onLongPress: (FilterTag) -> Unit,
    val onMoveArtist: (name: String, long: Boolean) -> Unit,
    val onClearRule: () -> Unit,
    val onPinned: (Boolean) -> Unit,
    val onRename: (name: String, onResult: (PresetResult) -> Unit) -> Unit,
    val onDelete: () -> Unit,
)

/**
 * A preset's page, like a playlist's: its songs, to play from any of them. Its rule is edited in
 * the pull-down panel, with the same tag buttons as the Mix tab; changes apply right away.
 * [tags] are all the user's tags in tree order, shown after the app's own and the [artists] in the
 * rule; their states here are the preset's.
 */
@Composable
fun PresetDetailScreen(
    preset: PresetCard,
    tags: List<FilterTag>,
    artists: List<FilterTag>,
    artistsViewModel: ArtistsViewModel,
    currentSongId: Long?,
    isPlaying: Boolean,
    bottomInset: Dp,
    editRule: Boolean,
    selectionTools: SongSelectionTools,
    actions: PresetDetailActions,
) {
    BackHandler(onBack = actions.onBack)
    val selection = rememberSongSelection(selectionTools)
    val listState = rememberLazyListState()
    val panel = rememberPullDownPanelState()
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    // A new preset opens with its tags to pick.
    LaunchedEffect(preset.id, editRule) { if (editRule) panel.open() }
    val ruleAppTags = remember(preset.rule) { appFilterTags { preset.rule[it.id] } }
    val ruleTags = remember(tags, preset.rule) {
        tags.map { it.copy(state = preset.rule[it.id] ?: TagFilterState.Neutral) }
    }
    val ruleArtists = remember(artists, preset.rule) {
        artists.map { it.copy(state = preset.rule[it.id] ?: TagFilterState.Neutral) }
    }
    val filterArtists = rememberFilterArtists(preset.id)
    var pickingArtists by rememberSaveable { mutableStateOf(false) }
    val anyIncluded = preset.rule.values.any { it == TagFilterState.Include || it == TagFilterState.Require }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .steadyStatusBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                // As the back gesture, which leaves the selection first.
                IconButton(onClick = { if (selection.isOn) selection.leave() else actions.onBack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        preset.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (selection.isOn) {
                            selection.countText()
                        } else {
                            pluralStringResource(R.plurals.tags_song_count, preset.songs.size, preset.songs.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selection.isOn) {
                    // Pulled down, the rule can be changed while songs are picked too.
                    SongSelectionButtons(selection, preset.songs, selectionTools)
                } else {
                    IconButton(onClick = panel::toggle) {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = stringResource(
                                if (panel.isOpen) R.string.presets_hide_rule else R.string.presets_edit_rule,
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.presets_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (preset.pinned) R.string.presets_unpin else R.string.presets_pin)) },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    actions.onPinned(!preset.pinned)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.presets_rename)) },
                                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    renaming = true
                                },
                            )
                            if (preset.rule.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.presets_clear_rule)) },
                                    leadingIcon = { Icon(Icons.Rounded.FilterAltOff, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        clearing = true
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.presets_delete)) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    deleting = true
                                },
                            )
                        }
                    }
                }
            }

            PullDownPanel(panel, maxContentHeight = 240.dp) {
                TagFilterChips(
                    appTags = ruleAppTags,
                    artists = ruleArtists,
                    filterArtists = filterArtists,
                    tags = ruleTags,
                    onPickArtists = { pickingArtists = true },
                    onCycle = actions.onCycle,
                    onLongPress = actions.onLongPress,
                )
            }

            SongList(
                songs = preset.songs,
                currentSongId = currentSongId,
                isPlaying = isPlaying,
                selection = selection,
                onPlay = { index -> actions.onPlay(preset.songs, index) },
                onEditTags = actions.onEditTags,
                state = listState,
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 16.dp),
                header = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Button(onClick = { actions.onPlayAll(preset.songs) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.presets_play))
                        }
                    }
                },
                empty = {
                    EmptyState(
                        text = stringResource(if (anyIncluded) R.string.general_no_songs_found else R.string.presets_hint),
                        icon = Icons.Rounded.Sell,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .nestedScroll(panel.listConnection),
            )
        }
    }

    SelectedSongsTags(selection, selectionTools)

    if (pickingArtists) {
        ArtistPickerSheet(artistsViewModel, preset.rule, onMove = actions.onMoveArtist, onDismiss = { pickingArtists = false })
    }
    if (renaming) {
        PresetNameDialog(
            title = stringResource(R.string.presets_rename_title),
            confirmLabel = stringResource(R.string.alert_save),
            initial = preset.name,
            onConfirm = actions.onRename,
            onDismiss = { renaming = false },
        )
    }
    if (clearing) {
        // The preset stays and its tags can be picked again, so this isn't destructive.
        ConfirmDialog(
            icon = Icons.Rounded.FilterAltOff,
            title = stringResource(R.string.presets_clear_rule),
            text = stringResource(R.string.presets_clear_rule_message, preset.name),
            confirmLabel = stringResource(R.string.presets_clear_rule_confirm),
            onConfirm = {
                filterArtists.clear()
                actions.onClearRule()
            },
            onDismiss = { clearing = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.presets_delete),
            text = stringResource(R.string.presets_delete_message, preset.name),
            confirmLabel = stringResource(R.string.alert_delete),
            onConfirm = actions.onDelete,
            onDismiss = { deleting = false },
            destructive = true,
        )
    }
}
