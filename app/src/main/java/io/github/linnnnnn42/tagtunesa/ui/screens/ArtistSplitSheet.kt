package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import kotlinx.coroutines.launch

/**
 * The artist tag [text] by its parts: a tap on what stands between two of them joins or splits them. Nothing
 * changes before it is saved, which also is how the user says that it is right as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistSplitSheet(
    text: String,
    names: ArtistNames,
    onSave: (cuts: List<Boolean>) -> Unit,
    onRestoreAutomatic: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        ArtistSplitEditor(text, names) { change ->
            // The names may change while the sheet slides away, which is what its parts are shown by.
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                if (change == null) onRestoreAutomatic() else onSave(change)
                onDismiss()
            }
        }
    }
}

/** [onDone] is given where to split, or null to have it told automatically again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArtistSplitEditor(text: String, names: ArtistNames, onDone: (cuts: List<Boolean>?) -> Unit) {
    val line = remember(text, names) { names.read(text) }
    var cuts by remember(line) { mutableStateOf(line.cuts) }
    val artists = remember(text, names, cuts) { names.split(text, cuts) }
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text(stringResource(R.string.artist_names), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(if (line.separators.isEmpty()) R.string.artist_split_none else R.string.artist_split_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            line.parts.forEachIndexed { i, part ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Text(part, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
                line.separators.getOrNull(i)?.let { separator ->
                    Separator(separator, isCut = cuts[i]) { cuts = cuts.mapIndexed { at, cut -> if (at == i) !cut else cut } }
                }
            }
        }
        if (line.separators.isEmpty()) return@Column
        Text(
            pluralStringResource(R.plurals.artist_split_count, artists.size, artists.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
        )
        artists.forEach { artist ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(artist, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (names.splitsIn(text).isNotEmpty()) {
                TextButton(onClick = { onDone(null) }) { Text(stringResource(R.string.artist_split_automatic)) }
            }
            Button(onClick = { onDone(cuts) }) { Text(stringResource(R.string.alert_save)) }
        }
    }
}

/** What stands between two parts, with whether it joins them or splits them. */
@Composable
private fun Separator(text: String, isCut: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (isCut) R.string.artist_split_cut else R.string.artist_split_joined)
    FilterChip(
        selected = !isCut,
        onClick = onToggle,
        label = { Text(text) },
        leadingIcon = {
            Icon(
                if (isCut) Icons.Rounded.ContentCut else Icons.Rounded.Link,
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        shape = RoundedCornerShape(50),
        modifier = Modifier.semantics { stateDescription = state },
    )
}
