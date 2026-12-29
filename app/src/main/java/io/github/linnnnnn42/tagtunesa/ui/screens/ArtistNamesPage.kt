package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ArtistTag
import io.github.linnnnnn42.tagtunesa.ui.ArtistNamesViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState

/**
 * How the artist tags of the library are split into artists: those that may be split wrong, those the user
 * has said something of, and any other by searching. A tap opens one, see [ArtistSplitSheet].
 */
@Composable
internal fun ArtistNamesPage(viewModel: ArtistNamesViewModel, onOpen: (String) -> Unit) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    // Here, so that it is gone when the page is opened anew.
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) { viewModel.setQuery(query) }
    val focus = LocalFocusManager.current
    val open = { tag: ArtistTag ->
        focus.clearFocus()
        onOpen(tag.text)
    }
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        SearchField(query, onChange = { query = it }, onSearch = { focus.clearFocus() })
        if (state == null) return@Column
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            val found = state.found
            if (found != null && query.isNotBlank()) {
                if (found.isEmpty()) {
                    item(key = "nothing") { EmptyState(stringResource(R.string.artist_names_not_found), icon = Icons.Rounded.SearchOff) }
                }
                tags("found", found, open)
                return@LazyColumn
            }
            val (doubtful, said) = state.overview
            if (doubtful.isNotEmpty()) {
                item(key = "doubtful") { Heading(stringResource(R.string.artist_names_doubtful), doubtful.size) }
                tags("doubtful", doubtful, open)
            } else {
                item(key = "none") { EmptyState(stringResource(R.string.artist_names_none), icon = Icons.Rounded.Person) }
            }
            if (said.isNotEmpty()) {
                item(key = "said") { Heading(stringResource(R.string.artist_names_said), said.size) }
                tags("said", said, open)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.artist_names_search)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onChange("") }) {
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
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun Heading(title: String, count: Int) {
    Text(
        "$title · $count",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

private fun LazyListScope.tags(list: String, tags: List<ArtistTag>, onOpen: (ArtistTag) -> Unit) {
    items(tags, key = { "$list ${it.text}" }, contentType = { "tag" }) { tag ->
        Surface(
            onClick = { onOpen(tag) },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tag.text, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (tag.artists.size > 1) tag.artists.joinToString("  |  ") else stringResource(R.string.artist_names_one),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    pluralStringResource(R.plurals.songs_count, tag.songCount, tag.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
