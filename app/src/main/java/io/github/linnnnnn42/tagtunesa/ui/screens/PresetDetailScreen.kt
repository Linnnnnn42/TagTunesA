package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.FilterTag
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.PullDownPanel
import io.github.linnnnnn42.tagtunesa.ui.components.SongList
import io.github.linnnnnn42.tagtunesa.ui.components.TriStateTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.rememberPullDownPanelState

/** What can be done to a preset from its page. */
class PresetDetailActions(
    val onBack: () -> Unit,
    val onPlay: (List<Song>, Int) -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    val onEditTags: (Song) -> Unit,
    val onCycle: (FilterTag) -> Unit,
    val onLongPress: (FilterTag) -> Unit,
    val onClearRule: () -> Unit,
    val onPinned: (Boolean) -> Unit,
    val onRename: (name: String, onResult: (PresetResult) -> Unit) -> Unit,
    val onDelete: () -> Unit,
)

/**
 * A preset's page, like a playlist's: its songs, to play from any of them. Its rule is edited in
 * the pull-down panel, with the same tag buttons as the Mix tab; changes apply right away.
 * [tags] are all the tags in tree order; their states here are the preset's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PresetDetailScreen(
    preset: PresetCard,
    tags: List<FilterTag>,
    currentSongId: Long?,
    isPlaying: Boolean,
    bottomInset: Dp,
    editRule: Boolean,
    actions: PresetDetailActions,
) {
    BackHandler(onBack = actions.onBack)
    val listState = rememberLazyListState()
    val panel = rememberPullDownPanelState()
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    // A new preset opens with its tags to pick.
    LaunchedEffect(preset.id, editRule) { if (editRule) panel.open() }
    val ruleTags = remember(tags, preset.rule) {
        tags.map { it.copy(state = preset.rule[it.id] ?: TagFilterState.Neutral) }
    }
    val anyIncluded = preset.rule.values.any { it == TagFilterState.Include || it == TagFilterState.Require }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                IconButton(onClick = actions.onBack) {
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
                        pluralStringResource(R.plurals.tags_song_count, preset.songs.size, preset.songs.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                            leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                deleting = true
                            },
                        )
                    }
                }
            }

            PullDownPanel(panel, maxContentHeight = 240.dp) {
                if (ruleTags.isEmpty()) {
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
                        ruleTags.forEach { tag ->
                            TriStateTagChip(
                                name = tag.name,
                                state = tag.state,
                                isGroup = tag.isGroup,
                                onClick = { actions.onCycle(tag) },
                                onLongClick = { actions.onLongPress(tag) },
                            )
                        }
                    }
                }
            }

            SongList(
                songs = preset.songs,
                currentSongId = currentSongId,
                isPlaying = isPlaying,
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
        AlertDialog(
            onDismissRequest = { clearing = false },
            icon = { Icon(Icons.Rounded.FilterAltOff, contentDescription = null) },
            title = { Text(stringResource(R.string.presets_clear_rule)) },
            text = { Text(stringResource(R.string.presets_clear_rule_message, preset.name)) },
            confirmButton = {
                TextButton(onClick = {
                    clearing = false
                    actions.onClearRule()
                }) { Text(stringResource(R.string.presets_clear_rule_confirm)) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(stringResource(R.string.alert_cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null) },
            title = { Text(stringResource(R.string.presets_delete)) },
            text = { Text(stringResource(R.string.presets_delete_message, preset.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    actions.onDelete()
                }) { Text(stringResource(R.string.alert_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.alert_cancel)) } },
        )
    }
}
