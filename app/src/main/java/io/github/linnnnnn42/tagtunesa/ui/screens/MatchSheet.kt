package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.ui.MatchSearch
import io.github.linnnnnn42.tagtunesa.ui.ShownMatch
import io.github.linnnnnn42.tagtunesa.ui.SongMatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.SongToChoose
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration

/**
 * What the song is on platforms, and what else it could be: the matches it has, and the songs found
 * for words that can be changed. [onOpenPlugins] leads to where a plugin can be added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MatchSheet(open: SongToChoose, viewModel: SongMatchViewModel, onOpenPlugins: () -> Unit) {
    val current by viewModel.current.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = viewModel::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxWidth()) {
            item(key = "song") {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                    Text(
                        open.sought.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Small(
                        listOf(open.sought.artist ?: stringResource(R.string.player_empty_artist), formatDuration(open.sought.durationMs))
                            .joinToString(" · "),
                    )
                }
            }
            val matches = current?.matches.orEmpty()
            if (open.isDirect && matches.isNotEmpty()) {
                item(key = "matched") { Label(stringResource(R.string.match_song_matched)) }
                items(matches, key = { "match ${it.match.platform}" }) { shown ->
                    Matched(shown, viewModel, Modifier.animateItem())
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
                search(open, viewModel, canStop = open.isDirect && matches.isNotEmpty(), onOpenPlugins)
            }
        }
    }
}

private fun LazyListScope.search(open: SongToChoose, viewModel: SongMatchViewModel, canStop: Boolean, onOpenPlugins: () -> Unit) {
    val search = open.search
    if (search == MatchSearch.NoPlugin) {
        item(key = "no plugin") { NoPlugin(onOpenPlugins, Modifier.animateItem()) }
        return
    }
    item(key = "words") {
        Column(Modifier.animateItem()) {
            Words(viewModel, enabled = search != MatchSearch.Running)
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
                    Message(stringResource(R.string.match_search_nothing, search.platform), Modifier.animateItem())
                } else {
                    Label(stringResource(R.string.match_search_found, search.platform))
                }
            }
            items(search.songs, key = { "found ${it.id}" }) { song ->
                Candidate(song, isChosen = song.id == open.chosenId, onChoose = { viewModel.choose(song) }, Modifier.animateItem())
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
private fun Matched(shown: ShownMatch, viewModel: SongMatchViewModel, modifier: Modifier) {
    val match = shown.match
    Column(modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp)) {
        Text(match.platform, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(match.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Small(foundDetails(match.artist, match.album, match.durationMs))
        Row(Modifier.align(Alignment.End)) {
            TextButton(onClick = { viewModel.remove(match.platform) }) { Text(stringResource(R.string.match_remove)) }
            if (shown.canChange) TextButton(onClick = { viewModel.search(match.platform) }) { Text(stringResource(R.string.match_change)) }
        }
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

@Composable
private fun Candidate(song: PlatformSong, isChosen: Boolean, onChoose: () -> Unit, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.match_choose), onClick = onChoose)
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            song.alias?.let { Small(it) }
            Small(foundDetails(song.artist, song.album, song.durationMs))
        }
        if (isChosen) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.match_chosen),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
