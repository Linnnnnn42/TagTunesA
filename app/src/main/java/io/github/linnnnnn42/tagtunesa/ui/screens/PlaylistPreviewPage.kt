package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.ClipData
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.playlist.ImportState
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistApplied
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistDecisions
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistImports
import io.github.linnnnnn42.tagtunesa.data.playlist.PreviewItem
import io.github.linnnnnn42.tagtunesa.data.playlist.TagChoice
import io.github.linnnnnn42.tagtunesa.data.playlist.lackingLength
import io.github.linnnnnn42.tagtunesa.domain.Finding
import io.github.linnnnnn42.tagtunesa.domain.LibrarySong
import io.github.linnnnnn42.tagtunesa.domain.PlaylistSong
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import io.github.linnnnnn42.tagtunesa.plugins.PluginAnswers
import io.github.linnnnnn42.tagtunesa.ui.components.message
import kotlinx.coroutines.launch

/** The songs of a preview by what is shown of them. */
private class Groups(ready: ImportState.Ready) {
    private val items = ready.preview.items
    private val plan = ready.outcome.plan

    /** For an update only those that are to get the tag; the others are as they were. */
    val sure: List<Pair<String, LibrarySong>> = items.mapNotNull { (song, finding) -> (finding as? Finding.Found)?.let { song.id to it.song } }
        .filter { ready.preview.importId == null || (it.second.id in plan.add && it.second.id !in plan.takenOff) }
    val sureCount = items.count { it.finding is Finding.Found }
    val unsure: List<PreviewItem> = items.filter { (it.finding as? Finding.Unsure)?.isRejected == false }

    /** With those the user wanted none for the last time, who may still think otherwise. */
    val missing: List<PreviewItem> = items.filter {
        it.finding is Finding.Missing || it.finding == Finding.TakenOff || (it.finding as? Finding.Unsure)?.isRejected == true
    }
    val keptCount = plan.kept.count { it > 0 }
}

/**
 * What importing or updating a playlist would change: which songs get the tag and which lose it, those the user
 * has to say something about, and those that the library lacks. Nothing is changed until it is confirmed.
 */
@Composable
internal fun PlaylistPreviewPage(imports: PlaylistImports, tags: List<TagWithCount>, onDone: () -> Unit) {
    val state = imports.state.collectAsStateWithLifecycle().value
    // The last one stays while the page leaves.
    var shown by remember { mutableStateOf(state as? ImportState.Ready) }
    LaunchedEffect(state) { if (state is ImportState.Ready) shown = state else onDone() }
    LaunchedEffect(imports) { imports.refresh() }
    val ready = state as? ImportState.Ready ?: shown ?: return
    val groups = remember(ready.preview, ready.outcome) { Groups(ready) }
    val isUpdate = ready.preview.importId != null

    var isChoosingTag by rememberSaveable { mutableStateOf(false) }
    var openItem by rememberSaveable { mutableStateOf<String?>(null) }
    var isSureOpen by rememberSaveable { mutableStateOf(isUpdate) }
    var isRemovedOpen by rememberSaveable { mutableStateOf(true) }
    var isUnsureOpen by rememberSaveable { mutableStateOf(true) }
    var isTakenOffOpen by rememberSaveable { mutableStateOf(false) }
    var isMissingOpen by rememberSaveable { mutableStateOf(false) }

    if (isChoosingTag) {
        TagDialog(
            tags = tags,
            chosen = ready.decisions.tag,
            onChoose = {
                imports.setTag(it)
                isChoosingTag = false
            },
            onDismiss = { isChoosingTag = false },
        )
    }
    ready.preview.items.find { it.song.id == openItem }?.let { item ->
        CandidatesSheet(item, ready.decisions, imports, onClose = { openItem = null })
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "summary") {
                Note(
                    pluralStringResource(
                        R.plurals.playlist_counts, ready.preview.items.size, ready.preview.platform, ready.preview.items.size,
                        groups.sureCount, groups.unsure.size, groups.missing.size,
                    ),
                )
            }
            item(key = "tag") {
                // An update keeps its tag, if it still has one.
                val isFixed = isUpdate && ready.preview.tag != null && ready.decisions.tag == ready.preview.tag
                Column(Modifier.padding(top = 4.dp)) {
                    SettingsSection(title = null) { TagRow(ready.decisions.tag, isFixed, ready.lostTag, onClick = { isChoosingTag = true }) }
                }
            }
            if (ready.outcome.looksCutShort) item(key = "cut short") { CutShort(ready, Modifier.animateItem()) }
            if (groups.keptCount > 0) {
                // Why songs that are in the playlist don't change
                item(key = "kept") {
                    Note(pluralStringResource(R.plurals.playlist_kept, groups.keptCount, groups.keptCount), Modifier.padding(top = 8.dp))
                }
            }
            if (groups.unsure.isNotEmpty()) {
                item(key = "unsure") {
                    GroupHeading(stringResource(R.string.match_unsure), groups.unsure.size, isUnsureOpen, { isUnsureOpen = it }, Modifier.animateItem()) {
                        Note(stringResource(R.string.playlist_unsure_desc))
                        LackingLength(ready.lackingLength().size, imports::pickAllLackingLength)
                    }
                }
                if (isUnsureOpen) {
                    items(groups.unsure, key = { "unsure ${it.song.id}" }, contentType = { "unsure" }) { item ->
                        UnsureRow(item, ready.decisions, imports, onOpen = { openItem = item.song.id }, Modifier.animateItem())
                    }
                }
            }
            if (groups.sure.isNotEmpty()) {
                item(key = "sure") {
                    val title = stringResource(if (isUpdate) R.string.playlist_new else R.string.match_certain)
                    GroupHeading(title, groups.sure.size, isSureOpen, { isSureOpen = it }, Modifier.animateItem())
                }
                if (isSureOpen) {
                    items(groups.sure, key = { "sure ${it.first}" }, contentType = { "song" }) { SongRow(it.second, Modifier.animateItem()) }
                }
            }
            if (ready.outcome.removed.isNotEmpty()) {
                item(key = "removed") {
                    GroupHeading(
                        stringResource(R.string.playlist_removed), ready.outcome.removed.size, isRemovedOpen, { isRemovedOpen = it }, Modifier.animateItem(),
                    ) { RemovesSwitch(ready.outcome.removes, imports::setRemoves) }
                }
                if (isRemovedOpen) {
                    items(ready.outcome.removed, key = { "removed ${it.id}" }, contentType = { "song" }) { SongRow(it, Modifier.animateItem()) }
                }
            }
            val takenOff = ready.outcome.takenOff
            if (takenOff.isNotEmpty()) {
                item(key = "taken off") {
                    GroupHeading(stringResource(R.string.playlist_taken_off), takenOff.size, isTakenOffOpen, { isTakenOffOpen = it }, Modifier.animateItem())
                }
                if (isTakenOffOpen) {
                    items(takenOff, key = { "taken off ${it.id}" }, contentType = { "taken off" }) { song ->
                        TakenOffRow(song, isRestored = song.id in ready.decisions.restored, onRestore = { imports.setRestored(song.id, it) }, Modifier.animateItem())
                    }
                }
            }
            if (groups.missing.isNotEmpty()) {
                item(key = "missing") {
                    GroupHeading(stringResource(R.string.playlist_missing), groups.missing.size, isMissingOpen, { isMissingOpen = it }, Modifier.animateItem()) {
                        CopyButton(groups.missing.filter { it.song.id !in ready.decisions.picks }.map { it.song })
                    }
                }
                if (isMissingOpen) {
                    items(groups.missing, key = { "missing ${it.song.id}" }, contentType = { "missing" }) { item ->
                        if (item.finding is Finding.Unsure) {
                            UnsureRow(item, ready.decisions, imports, onOpen = { openItem = item.song.id }, Modifier.animateItem())
                        } else {
                            PlaylistRow(item.song, Modifier.animateItem())
                        }
                    }
                }
            }
        }
        ConfirmBar(ready, isUpdate, onChooseTag = { isChoosingTag = true }, onConfirm = imports::apply)
    }
}

@Composable
private fun TagRow(tag: TagChoice?, isFixed: Boolean, lost: PlaylistApplied.TagGone?, onClick: () -> Unit) {
    SettingsRow(
        icon = Icons.AutoMirrored.Rounded.Label,
        title = when (tag) {
            is TagChoice.Existing -> tag.name
            is TagChoice.New -> tag.name
            null -> stringResource(R.string.playlist_tag_choose)
        },
        subtitle = when {
            lost != null -> stringResource(if (lost.isGroup) R.string.playlist_tag_grouped else R.string.playlist_tag_gone)
            tag is TagChoice.New -> stringResource(R.string.playlist_tag_new)
            tag == null -> stringResource(R.string.playlist_tag_desc)
            else -> null
        },
        modifier = if (isFixed) Modifier else Modifier.clickable(onClick = onClick),
        trailing = if (isFixed || tag == null) {
            null
        } else {
            { Text(stringResource(R.string.match_scope_change), color = MaterialTheme.colorScheme.primary) }
        },
    )
}

/** That the plugin may not have given the whole playlist. */
@Composable
private fun CutShort(ready: ImportState.Ready, modifier: Modifier) {
    val now = ready.preview.items.size
    val before = ready.preview.songCountBefore
    Text(
        when {
            ready.preview.isTooLong -> stringResource(R.string.playlist_too_long, PluginAnswers.MAX_ITEMS)
            now < before -> stringResource(R.string.playlist_cut_short, now, before)
            else -> stringResource(R.string.playlist_changed_much)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
    )
}

@Composable
private fun GroupHeading(
    title: String,
    count: Int,
    isOpen: Boolean,
    onOpen: (Boolean) -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit = {},
) {
    Column(modifier.padding(top = 12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = isOpen, role = Role.Button, onValueChange = onOpen)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$title · $count",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = stringResource(if (isOpen) R.string.playlist_fold else R.string.playlist_unfold),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        content()
    }
}

/** Most plugins leave lengths out of playlists; then all that is unsure is right more often than not. */
@Composable
private fun LackingLength(count: Int, onPickAll: () -> Unit) {
    if (count == 0) return
    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            pluralStringResource(R.plurals.playlist_lacking_length, count, count),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onPickAll) { Text(stringResource(R.string.plugins_offers_all)) }
    }
}

@Composable
private fun RemovesSwitch(removes: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = removes, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.playlist_removes), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = removes, onCheckedChange = null)
    }
}

/** Copies the [songs] as text, one in each line. */
@Composable
private fun CopyButton(songs: List<PlaylistSong>) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    TextButton(
        onClick = {
            val text = songs.joinToString("\n") { song -> listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" - ") }
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("songs", text)))
                Toast.makeText(context, resources.getQuantityString(R.plurals.playlist_copied, songs.size, songs.size), Toast.LENGTH_SHORT).show()
            }
        },
        enabled = songs.isNotEmpty(),
        modifier = Modifier.padding(start = 4.dp),
    ) { Text(stringResource(R.string.playlist_copy)) }
}

@Composable
private fun Card(modifier: Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val color = MaterialTheme.colorScheme.surfaceContainer
    val outer = modifier.fillMaxWidth().padding(vertical = 3.dp)
    if (onClick == null) Surface(outer, shape, color, content = content) else Surface(onClick, outer, shape = shape, color = color, content = content)
}

@Composable
private fun SongRow(song: LibrarySong, modifier: Modifier) {
    Card(modifier) { LibraryVersion(song, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
}

@Composable
private fun PlaylistRow(song: PlaylistSong, modifier: Modifier) {
    Card(modifier) { PlaylistVersion(song, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
}

@Composable
private fun LibraryVersion(song: LibrarySong, modifier: Modifier = Modifier, comparedMs: Long? = null) {
    ComparedSong(
        title = song.title,
        artist = song.artist ?: stringResource(R.string.player_empty_artist),
        album = song.album,
        durationMs = song.durationMs,
        modifier = modifier,
        comparedMs = comparedMs,
    )
}

@Composable
private fun PlaylistVersion(song: PlaylistSong, modifier: Modifier = Modifier) {
    ComparedSong(song.title, song.artist, song.album, song.durationMs, modifier, alias = song.alias)
}

/** A song of the playlist, and under it the one of the library it may be, which the tick says it is. */
@Composable
private fun UnsureRow(item: PreviewItem, decisions: PlaylistDecisions, imports: PlaylistImports, onOpen: () -> Unit, modifier: Modifier) {
    val finding = item.finding as? Finding.Unsure ?: return
    val id = item.song.id
    val picked = decisions.picks[id]
    val offered = finding.candidates.find { it.id == picked } ?: finding.candidates.firstOrNull() ?: return
    Card(modifier, onClick = onOpen) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PlaylistVersion(item.song)
                Row(Modifier.padding(top = 6.dp)) {
                    Icon(
                        Icons.Rounded.LibraryMusic,
                        contentDescription = stringResource(R.string.playlist_in_library),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp).size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (id in decisions.rejected) {
                        Text(
                            stringResource(R.string.match_none_of_them),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LibraryVersion(offered, comparedMs = item.song.durationMs)
                    }
                }
            }
            val label = stringResource(R.string.playlist_tick, item.song.title)
            Checkbox(
                checked = picked != null,
                onCheckedChange = { if (it) imports.pick(id, offered.id) else imports.clearPick(id) },
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

/** A song the user took the tag off, which the tick puts it on again. */
@Composable
private fun TakenOffRow(song: LibrarySong, isRestored: Boolean, onRestore: (Boolean) -> Unit, modifier: Modifier) {
    Card(modifier) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            LibraryVersion(song, Modifier.weight(1f))
            val label = stringResource(R.string.playlist_restore, song.title)
            Checkbox(checked = isRestored, onCheckedChange = onRestore, modifier = Modifier.semantics { contentDescription = label })
        }
    }
}

/** Which of the library's songs one of the playlist is, or none. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidatesSheet(item: PreviewItem, decisions: PlaylistDecisions, imports: PlaylistImports, onClose: () -> Unit) {
    val finding = item.finding as? Finding.Unsure ?: return
    val id = item.song.id
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp), modifier = Modifier.fillMaxWidth()) {
            item(key = "song") {
                ComparedSong(
                    title = item.song.title,
                    artist = item.song.artist,
                    album = item.song.album,
                    durationMs = item.song.durationMs,
                    modifier = Modifier.padding(bottom = 8.dp),
                    alias = item.song.alias,
                    titleStyle = MaterialTheme.typography.titleLarge,
                    titleLines = 2,
                    isHeading = true,
                )
            }
            item(key = "label") {
                Text(
                    stringResource(R.string.playlist_which),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            items(finding.candidates, key = { it.id }) { song ->
                PickRow(
                    isPicked = decisions.picks[id] == song.id,
                    onPick = {
                        imports.pick(id, song.id)
                        onClose()
                    },
                ) { LibraryVersion(song, comparedMs = item.song.durationMs) }
            }
            item(key = "none") {
                Choice(stringResource(R.string.match_none_of_them), details = null, isChosen = id in decisions.rejected) {
                    imports.reject(id)
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun PickRow(isPicked: Boolean, onPick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = onPick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = isPicked, onClick = null)
        Spacer(Modifier.width(12.dp))
        content()
    }
}

/** The tag for the playlist: a new one by its name, or one of the [tags]. A group isn't put on songs. */
@Composable
private fun TagDialog(tags: List<TagWithCount>, chosen: TagChoice?, onChoose: (TagChoice) -> Unit, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    var name by rememberSaveable { mutableStateOf((chosen as? TagChoice.New)?.name.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val typed = name.trim()
    val offered = remember(tags, typed) { tags.filter { !it.isGroup && it.name.contains(typed, ignoreCase = true) } }
    val confirm = {
        val same = tags.find { it.name.equals(typed, ignoreCase = true) }
        val problem = if (same == null) TagNameValidator.validate(typed, emptyList()) else null
        when {
            same?.isGroup == true -> error = resources.getString(R.string.playlist_tag_is_group)
            same != null -> onChoose(TagChoice.Existing(same.id, same.name))
            problem != null -> error = problem.message(resources)
            else -> onChoose(TagChoice.New(typed))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null) },
        title = { Text(stringResource(R.string.playlist_tag_choose)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    placeholder = { Text(stringResource(R.string.playlist_tag_placeholder)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 280.dp)) {
                    items(offered, key = { it.id }) { tag ->
                        Choice(
                            tag.name,
                            pluralStringResource(R.plurals.songs_count, tag.songCount, tag.songCount),
                            isChosen = (chosen as? TagChoice.Existing)?.id == tag.id,
                        ) { onChoose(TagChoice.Existing(tag.id, tag.name)) }
                    }
                }
            }
        },
        confirmButton = {
            val isKnown = tags.any { it.name.equals(typed, ignoreCase = true) }
            TextButton(onClick = confirm, enabled = typed.isNotEmpty()) {
                Text(stringResource(if (isKnown) R.string.playlist_tag_use else R.string.tags_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

@Composable
private fun ConfirmBar(ready: ImportState.Ready, isUpdate: Boolean, onChooseTag: () -> Unit, onConfirm: () -> Unit) {
    val outcome = ready.outcome
    val hasTag = ready.decisions.tag != null
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val lines = listOfNotNull(
                    outcome.addCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.playlist_will_add, it, it) },
                    outcome.removeCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.playlist_will_remove, it, it) },
                ).ifEmpty { listOf(stringResource(R.string.playlist_will_nothing)) }
                lines.forEach { Text(it, style = MaterialTheme.typography.titleSmall) }
            }
            Button(onClick = if (hasTag) onConfirm else onChooseTag, enabled = !ready.isSaving) {
                if (hasTag) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                val isNothing = isUpdate && outcome.addCount == 0 && outcome.removeCount == 0
                Text(
                    stringResource(
                        when {
                            !hasTag -> R.string.playlist_tag_choose
                            isNothing -> R.string.playlist_finish
                            else -> R.string.playlist_confirm
                        },
                    ),
                )
            }
        }
    }
}
