package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * The songs picked in a page's list, to tag or delete them together. They stay picked when the list shows others,
 * after another search, say, and count as long as they are in the library (see [keepOnly]).
 *
 * To let songs be picked on a page: [rememberSongSelection], the same selection for its [SongList], the
 * [SongSelectionButtons] in place of its header's own while [isOn], and [SelectedSongsTags].
 */
@Stable
class SongSelection private constructor(isOn: Boolean, isTagging: Boolean, picked: Map<Long, Int>) {
    constructor() : this(isOn = false, isTagging = false, picked = emptyMap())

    /** Songs are being picked: a tap picks or unpicks one instead of playing it. */
    var isOn by mutableStateOf(isOn)
        private set

    /** The sheet with the tags of the picked songs is open. */
    var isTagging by mutableStateOf(isTagging)

    /** Each song's id with its [mark]. */
    private var picked by mutableStateOf(picked)

    val count: Int get() = picked.size

    /** Of all that are picked, in the list or not. */
    val ids: Set<Long> get() = picked.keys

    fun isPicked(songId: Long): Boolean = songId in picked

    /** Starts anew with [song] picked. */
    fun start(song: Song) {
        picked = mapOf(song.id to song.mark)
        isOn = true
    }

    fun toggle(song: Song) {
        picked = if (song.id in picked) picked - song.id else picked + (song.id to song.mark)
    }

    /** Whether all of the songs [shown] are picked. */
    fun hasAll(shown: List<Song>): Boolean =
        shown.isNotEmpty() && picked.size >= shown.size && shown.all { it.id in picked }

    /** Picks the songs [shown] as well, or unpicks them when they all are. */
    fun toggleAll(shown: List<Song>) {
        picked = if (hasAll(shown)) {
            HashMap(picked).apply { shown.forEach { remove(it.id) } }
        } else {
            HashMap(picked).apply { shown.forEach { put(it.id, it.mark) } }
        }
    }

    /** The picked ones among the songs of the [library], which may be newer than what [keepOnly] has seen. */
    fun songs(library: List<Song>): List<Song> = library.filter { picked[it.id] == it.mark }

    /** Lets go of songs that aren't in the [library] any more. Without any left of those picked, it is over. */
    fun keepOnly(library: List<Song>) {
        if (!isOn) return
        val left = HashMap<Long, Int>()
        library.forEach { song -> if (picked[song.id] == song.mark) left[song.id] = song.mark }
        when {
            library.isEmpty() || left.isEmpty() && picked.isNotEmpty() -> leave()
            left.size < picked.size -> picked = left
        }
    }

    fun leave() {
        isOn = false
        isTagging = false
        picked = emptyMap()
    }

    companion object {
        /**
         * Tells a song from another that gets its id, as may happen when MediaStore makes its index anew: by its
         * file, whatever the capitals. So a song that is moved is let go of too.
         */
        private val Song.mark: Int get() = path.lowercase().hashCode()

        // As arrays, since a whole library may be picked.
        val Saver: Saver<SongSelection, Any> = listSaver(
            save = { listOf(it.isOn, it.isTagging, it.picked.keys.toLongArray(), it.picked.values.toIntArray()) },
            restore = {
                val marks = it[3] as IntArray
                SongSelection(it[0] as Boolean, it[1] as Boolean, (it[2] as LongArray).withIndex().associate { (i, id) -> id to marks[i] })
            },
        )
    }
}

/** What can be done with songs picked in a list, the same on every page. */
@Stable
class SongSelectionTools(
    /** All the library's songs, null until they are read. */
    val library: StateFlow<List<Song>?>,
    /** Has the system ask whether to move songs to its trash; null where it can't. */
    val onDelete: ((List<Song>) -> Unit)?,
    /** Deleting has to wait. */
    val isDeleteBusy: StateFlow<Boolean>,
    /** The sheet to change the tags of the songs; [onDone] once they are changed. */
    val tagsSheet: @Composable (songIds: Set<Long>, onDone: () -> Unit, onDismiss: () -> Unit) -> Unit,
)

/**
 * The selection of a page, which lasts as long as what the page remembers: through a change to another tab, but not
 * once the page is closed. Back leaves it, before anything whose handler was set up earlier.
 */
@Composable
fun rememberSongSelection(tools: SongSelectionTools): SongSelection {
    val selection = rememberSaveable(saver = SongSelection.Saver) { SongSelection() }
    LaunchedEffect(selection, tools) { tools.library.filterNotNull().collect(selection::keepOnly) }
    BackHandler(enabled = selection.isOn) { selection.leave() }
    return selection
}

/** "3 selected", for a page's header. */
@Composable
fun SongSelection.countText(): String = pluralStringResource(R.plurals.songs_selected_count, count, count)

/** The buttons of a page's header while songs are picked; [shown] are those in its list. */
@Composable
fun SongSelectionButtons(selection: SongSelection, shown: List<Song>, tools: SongSelectionTools) {
    val primary = MaterialTheme.colorScheme.primary
    val hasAll by remember(selection, shown) { derivedStateOf { selection.hasAll(shown) } }
    val isAny by remember(selection) { derivedStateOf { selection.count > 0 } }
    val isDeleteBusy by tools.isDeleteBusy.collectAsStateWithLifecycle()
    IconButton(onClick = { selection.toggleAll(shown) }) {
        Icon(
            if (hasAll) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
            contentDescription = stringResource(if (hasAll) R.string.tags_deselect_all else R.string.tags_select_all),
            tint = primary,
        )
    }
    IconButton(onClick = { selection.isTagging = true }, enabled = isAny) {
        Icon(
            Icons.Rounded.Sell,
            contentDescription = stringResource(R.string.songs_edit_tags),
            tint = if (isAny) primary else LocalContentColor.current,
        )
    }
    tools.onDelete?.let { onDelete ->
        val canDelete = isAny && !isDeleteBusy
        // The songs stay picked until they are gone, so a no changes nothing, and what couldn't go is still picked.
        IconButton(onClick = { onDelete(selection.songs(tools.library.value.orEmpty())) }, enabled = canDelete) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.duplicates_trash),
                tint = if (canDelete) MaterialTheme.colorScheme.error else LocalContentColor.current,
            )
        }
    }
    IconButton(onClick = selection::leave) {
        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.tags_select_done), tint = primary)
    }
}

/** The sheet with the tags of the picked songs, while it is open. */
@Composable
fun SelectedSongsTags(selection: SongSelection, tools: SongSelectionTools) {
    if (!selection.isTagging) return
    tools.tagsSheet(selection.ids, selection::leave) { selection.isTagging = false }
}
