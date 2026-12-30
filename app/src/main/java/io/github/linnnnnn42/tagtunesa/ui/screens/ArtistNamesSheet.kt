package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.ui.ArtistNameRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistRows
import io.github.linnnnnn42.tagtunesa.ui.components.ArtistIcon
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.SegmentGap
import io.github.linnnnnn42.tagtunesa.ui.components.segmentShape

/**
 * The names of [artist], as [TagHierarchySheet] has the place of a tag: which of them is shown, and taking the others
 * out. New ones are added in a sheet of their own ([AddArtistNamesSheet]), which [onAdd] opens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistNamesSheet(
    artist: ArtistRow,
    onShowAs: (ArtistNameRow) -> Unit,
    onTakeOut: (ArtistNameRow) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                // Starts above what is in the containers.
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ArtistIcon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(artist.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.artist_aliases),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (artist.names.isNotEmpty()) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
                    artist.names.forEachIndexed { i, name ->
                        NameSegment(
                            name = name,
                            isShown = i == 0,
                            isLast = i == artist.names.lastIndex,
                            onShow = { onShowAs(name) },
                            onTakeOut = { onTakeOut(name) },
                        )
                    }
                }
            }
            Text(
                stringResource(if (artist.names.isEmpty()) R.string.artist_aliases_none else R.string.artist_aliases_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            FilledTonalButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.artist_aliases_add))
            }
        }
    }
}

/** One name of an artist, chosen as the one that is shown or to be. That one is first, and can't be taken out. */
@Composable
private fun NameSegment(name: ArtistNameRow, isShown: Boolean, isLast: Boolean, onShow: () -> Unit, onTakeOut: () -> Unit) {
    Surface(shape = segmentShape(isFirst = isShown, isLast = isLast), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isShown, role = Role.RadioButton, onClick = onShow)
                .padding(start = 16.dp, end = 4.dp),
        ) {
            // The row carries the choice.
            RadioButton(selected = isShown, onClick = null)
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp),
            ) {
                Text(name.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.songs_count, name.songCount, name.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isShown) {
                IconButton(onClick = onTakeOut) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.artist_aliases_take_out, name.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Picks artists of [rows] to put under [artist]. Those that [likely] finds are suggested at the top, but it is always
 * the user who ticks them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddArtistNamesSheet(
    artist: ArtistRow,
    rows: ArtistRows,
    likely: suspend (ArtistRow, ArtistRows) -> List<ArtistRow>,
    onAdd: (List<ArtistRow>) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var ticked by rememberSaveable(stateSaver = ArtistKeysSaver) { mutableStateOf(emptySet<String>()) }
    var suggested by remember { mutableStateOf(emptyList<ArtistRow>()) }
    LaunchedEffect(artist, rows) { suggested = likely(artist, rows) }
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(query, suggested) { listState.scrollToItem(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                // The same height whatever is found.
                .fillMaxHeight()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(Modifier.padding(horizontal = 28.dp)) {
                Text(
                    stringResource(R.string.artist_aliases_of, artist.name),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.artist_aliases_add_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ArtistSearchField(query, onChange = { query = it }, onSearch = { focus.clearFocus() })

            val others = remember(rows, artist) { ArtistRows(rows.order, rows.list.filter { it.key != artist.key }) }
            val found = remember(others, query) { others.find(query) }
            val hints = if (query.isBlank()) suggested else emptyList()
            val rest = remember(found, hints) {
                val keys = hints.mapTo(HashSet()) { it.key }
                if (keys.isEmpty()) found else found.filter { it.key !in keys }
            }
            val onTick = { row: ArtistRow, isTicked: Boolean -> ticked = if (isTicked) ticked + row.key else ticked - row.key }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            ) {
                if (found.isEmpty()) {
                    item(key = "nothing") {
                        if (query.isBlank()) {
                            EmptyState(stringResource(R.string.artists_none), icon = ArtistIcon)
                        } else {
                            EmptyState(stringResource(R.string.artist_names_not_found), icon = Icons.Rounded.SearchOff)
                        }
                    }
                }
                if (hints.isNotEmpty()) {
                    item(key = "likely") { ListHeading(stringResource(R.string.artist_aliases_likely)) }
                    candidates(hints, query, ticked, onTick)
                    if (rest.isNotEmpty()) item(key = "others") { ListHeading(stringResource(R.string.artist_aliases_others)) }
                }
                candidates(rest, query, ticked, onTick)
            }
            val picked = remember(others, ticked) { others.list.filter { it.key in ticked } }
            Button(
                onClick = { onAdd(picked) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 16.dp),
            ) {
                Text(
                    if (picked.isEmpty()) {
                        stringResource(R.string.artist_aliases_add_confirm)
                    } else {
                        pluralStringResource(R.plurals.artist_aliases_add_count, picked.size, picked.size)
                    },
                )
            }
        }
    }
}

@Composable
private fun ListHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 12.dp, top = 12.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

private fun LazyListScope.candidates(rows: List<ArtistRow>, query: String, ticked: Set<String>, onTick: (ArtistRow, Boolean) -> Unit) {
    itemsIndexed(rows, key = { _, row -> "a ${row.key}" }, contentType = { _, _ -> "artist" }) { i, row ->
        val isTicked = row.key in ticked
        Surface(
            shape = segmentShape(isFirst = i == 0, isLast = i == rows.lastIndex),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (i == rows.lastIndex) 0.dp else SegmentGap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .toggleable(value = isTicked, role = Role.Checkbox) { onTick(row, it) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // The row carries the toggle.
                Checkbox(checked = isTicked, onCheckedChange = null)
                Column {
                    Text(row.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val foundBy = remember(row, query) { row.aliasFoundBy(query) }
                    Text(
                        listOfNotNull(foundBy, artistDetails(row)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** How many songs an artist has, and how many other names. */
@Composable
internal fun artistDetails(artist: ArtistRow): String = listOfNotNull(
    pluralStringResource(R.plurals.songs_count, artist.songCount, artist.songCount),
    artist.aliases.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.artist_aliases_count, it, it) },
).joinToString(" · ")
