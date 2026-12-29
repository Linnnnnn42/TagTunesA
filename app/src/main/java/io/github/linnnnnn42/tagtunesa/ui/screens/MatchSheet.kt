package io.github.linnnnnn42.tagtunesa.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.match.song
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.ui.MatchSearch
import io.github.linnnnnn42.tagtunesa.ui.ShownMatch
import io.github.linnnnnn42.tagtunesa.ui.SongMatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.SongToChoose

/**
 * What the song is on platforms, and what else it could be: the matches it has, and the songs found
 * for words that can be changed. [onOpenPlugins] leads to where a plugin can be added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MatchSheet(
    open: SongToChoose,
    viewModel: SongMatchViewModel,
    /** Null where the song can't be played from here. */
    listening: MatchListening?,
    onOpenPlugins: () -> Unit,
) {
    val current by viewModel.current.collectAsStateWithLifecycle()
    val finders by viewModel.finders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The song and the platform whose link is asked for, and what to do once it is known. If the app was ended
    // meanwhile, another song may be open by the time this is restored.
    var asked by rememberSaveable { mutableStateOf<Triple<Long, String, PageAction>?>(null) }
    val onPage = { shown: ShownMatch, action: PageAction ->
        val platform = shown.match.platform
        when {
            shown.page != null -> context.goToPage(action, shown.page, nameOf(shown.match))
            shown.isPageKnown -> Toast.makeText(context, context.getString(R.string.match_page_none, platform), Toast.LENGTH_LONG).show()
            else -> asked = Triple(open.sought.id, platform, action)
        }
    }
    ModalBottomSheet(
        onDismissRequest = viewModel::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxWidth()) {
            item(key = "song") {
                Row(Modifier.padding(start = if (listening == null) 24.dp else 8.dp, end = 24.dp, bottom = 8.dp)) {
                    if (listening != null) ListenButton(open.sought.id, open.sought.title, listening, Modifier.padding(end = 4.dp))
                    ComparedSong(
                        title = open.sought.title,
                        artist = open.sought.artist ?: stringResource(R.string.player_empty_artist),
                        album = open.sought.album,
                        durationMs = open.sought.durationMs,
                        titleStyle = MaterialTheme.typography.titleLarge,
                        titleLines = 2,
                        isHeading = true,
                    )
                }
            }
            val matches = current?.matches.orEmpty()
            if (open.isDirect && matches.isNotEmpty()) {
                item(key = "matched") { Label(stringResource(R.string.match_song_matched)) }
                items(matches, key = { "match ${it.match.platform}" }) { shown ->
                    Matched(shown, open.sought.durationMs, viewModel, onPage = { onPage(shown, it) }, Modifier.animateItem())
                }
            }
            if (open.search == MatchSearch.None) {
                val more = current?.more
                when {
                    // Just taken away, or only on platforms that come later.
                    more != null -> item(key = "more") {
                        TextButton(onClick = { viewModel.search(more) }, modifier = Modifier.animateItem().padding(horizontal = 12.dp)) {
                            Text(stringResource(R.string.match_song_find, more))
                        }
                    }
                    current != null && matches.isEmpty() -> item(key = "no plugin") { NoPlugin(onOpenPlugins, Modifier.animateItem()) }
                }
            } else {
                search(open, finders, viewModel, canStop = open.isDirect && matches.isNotEmpty(), onOpenPlugins)
            }
        }
    }
    asked?.takeIf { (songId) -> songId == open.sought.id }?.let { (_, platform, action) ->
        val match = current?.matches?.find { it.match.platform == platform }?.match ?: return@let
        PageLinkDialog(
            platform = platform,
            song = nameOf(match),
            action = action,
            onConfirm = { pasted ->
                when (val found = viewModel.learnPage(match, pasted)) {
                    is PageFormat.Search.Found -> {
                        asked = null
                        found.format.addressOf(match.song())?.let { context.goToPage(action, it, nameOf(match)) }
                        null
                    }
                    PageFormat.Search.NoLink -> R.string.match_page_no_link
                    PageFormat.Search.NoId -> R.string.match_page_no_id
                }
            },
            onDismiss = { asked = null },
        )
    }
}

private fun nameOf(match: SongMatch): String = listOf(match.title, match.artist).filter { it.isNotBlank() }.joinToString(" - ")

private fun LazyListScope.search(
    open: SongToChoose,
    finders: List<String>,
    viewModel: SongMatchViewModel,
    canStop: Boolean,
    onOpenPlugins: () -> Unit,
) {
    val search = open.search
    if (search == MatchSearch.NoPlugin) {
        item(key = "no plugin") { NoPlugin(onOpenPlugins, Modifier.animateItem()) }
        return
    }
    item(key = "words") {
        Column(Modifier.animateItem()) {
            Words(viewModel, enabled = search != MatchSearch.Running)
            if (finders.size > 1) Platforms(finders, open.platform, viewModel)
            if (search == MatchSearch.Running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        }
    }
    when (search) {
        is MatchSearch.Failed -> item(key = "failed") {
            Message(stringResource(R.string.match_search_failed, searchErrorText(search.error)), Modifier.animateItem())
        }
        is MatchSearch.Found -> {
            item(key = "found") {
                if (search.songs.isEmpty()) {
                    val canSwitch = finders.size > 1
                    val text = when {
                        search.isRejected -> if (canSwitch) R.string.match_search_rejected_switch else R.string.match_search_rejected
                        else -> if (canSwitch) R.string.match_search_nothing_switch else R.string.match_search_nothing
                    }
                    Message(stringResource(text, search.platform), Modifier.animateItem())
                } else {
                    Label(stringResource(R.string.match_search_found, search.platform))
                }
            }
            val chosenId = open.chosen?.takeIf { it.platform == search.platform }?.id
            val hasChosen = search.songs.any { it.id == chosenId }
            items(search.songs, key = { "found ${it.id}" }) { song ->
                Candidate(
                    song = song,
                    comparedMs = open.sought.durationMs,
                    isChosen = if (hasChosen) song.id == chosenId else null,
                    onChoose = { viewModel.choose(song) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (!open.isDirect && search.songs.isNotEmpty()) {
                item(key = "none") {
                    TextButton(onClick = viewModel::reject, modifier = Modifier.animateItem().padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.match_none_of_them))
                    }
                }
            }
        }
        else -> Unit
    }
    if (canStop) {
        item(key = "stop") {
            TextButton(onClick = viewModel::stopChoosing, modifier = Modifier.animateItem().padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.match_keep))
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun Message(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 24.dp, vertical = 12.dp),
    )
}

@Composable
private fun NoPlugin(onOpenPlugins: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        Message(stringResource(R.string.match_song_no_plugin), Modifier)
        TextButton(onClick = onOpenPlugins, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.match_open_plugins))
        }
    }
}

/** A match the song has, with the ways to change it. */
@Composable
private fun Matched(
    shown: ShownMatch,
    comparedMs: Long,
    viewModel: SongMatchViewModel,
    onPage: (PageAction) -> Unit,
    modifier: Modifier,
) {
    val match = shown.match
    // The buttons under the texts have some space of their own at both sides.
    Column(modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        Text(
            match.platform,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        ComparedSong(
            title = match.title,
            artist = match.artist,
            album = match.album,
            durationMs = match.durationMs,
            alias = shown.alias,
            comparedMs = comparedMs,
            titleLines = 2,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        AtBothEnds(
            start = { PageButtons(onPage) },
            end = {
                TextButton(onClick = { viewModel.remove(match.platform) }) { Text(stringResource(R.string.match_remove)) }
                if (shown.canChange) TextButton(onClick = { viewModel.search(match.platform) }) { Text(stringResource(R.string.match_change)) }
            },
        )
    }
}

@Composable
private fun Words(viewModel: SongMatchViewModel, enabled: Boolean) {
    val focus = LocalFocusManager.current
    val search = {
        focus.clearFocus()
        viewModel.search()
    }
    OutlinedTextField(
        state = viewModel.words,
        label = { Text(stringResource(R.string.match_words)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { if (enabled) search() },
        trailingIcon = {
            IconButton(onClick = search, enabled = enabled && viewModel.words.text.isNotBlank()) {
                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.match_search))
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

/** The platforms to search on; a tap searches there at once. */
@Composable
private fun Platforms(platforms: List<String>, selected: String?, viewModel: SongMatchViewModel) {
    val focus = LocalFocusManager.current
    // From the one that is searched, should it be out of sight.
    val state = rememberLazyListState(platforms.indexOf(selected).coerceAtLeast(0))
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) {
        items(platforms, key = { it }) { platform ->
            val isSelected = platform == selected
            FilterChip(
                selected = isSelected,
                onClick = {
                    focus.clearFocus()
                    viewModel.search(platform)
                },
                enabled = viewModel.words.text.isNotBlank(),
                label = { Text(platform, maxLines = 1) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                // One of several, not a box to tick.
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
        }
    }
}

/** [isChosen] is null when none of the list is; otherwise all have room for the mark, on the side away from the lengths. */
@Composable
private fun Candidate(song: PlatformSong, comparedMs: Long, isChosen: Boolean?, onChoose: () -> Unit, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.match_choose), onClick = onChoose)
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        if (isChosen != null) {
            Box(Modifier.size(24.dp)) {
                if (isChosen) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.match_chosen),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        ComparedSong(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
            alias = song.alias,
            comparedMs = comparedMs,
            titleLines = 2,
        )
    }
}
