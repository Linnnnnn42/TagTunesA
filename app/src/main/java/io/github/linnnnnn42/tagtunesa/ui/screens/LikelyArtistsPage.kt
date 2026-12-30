package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.ui.ArtistRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.LikelyChoices
import io.github.linnnnnn42.tagtunesa.ui.LikelyGroup
import io.github.linnnnnn42.tagtunesa.ui.components.ArtistIcon
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState

/** The way to [LikelyArtistsPage], above all artists. Without a number when all groups are ignored. */
@Composable
internal fun LikelyArtistsRow(groupCount: Int, onOpen: () -> Unit) {
    val title = stringResource(R.string.artist_aliases_likely)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        ) {
            Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                if (groupCount == 0) title else "$title · " + pluralStringResource(R.plurals.likely_artists_groups, groupCount, groupCount),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

/** What the names in the groups do, and the buttons below them. */
private class LikelyActions(
    val onTick: (ArtistRow, Boolean) -> Unit,
    val onShow: (LikelyGroup, ArtistRow) -> Unit,
    val onMerge: (LikelyGroup) -> Unit,
    val onIgnore: (LikelyGroup) -> Unit,
)

/** All artists that may be the same, group by group, over the artists' page: to be put together or ignored. Those ignored are at the bottom. */
@Composable
internal fun LikelyArtistsPage(viewModel: ArtistsViewModel, bottomInset: Dp, onBack: () -> Unit) {
    val state by viewModel.likely.collectAsStateWithLifecycle()
    val choices by viewModel.likelyChoices.collectAsStateWithLifecycle()
    var ignoredOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val actions = LikelyActions(viewModel::tickLikely, viewModel::showLikely, viewModel::mergeLikely, viewModel::ignoreLikely)

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val likely = state
            ArtistsHeader(
                title = stringResource(R.string.artist_aliases_likely),
                subtitle = likely?.groups?.size?.let { pluralStringResource(R.plurals.likely_artists_groups, it, it) }.orEmpty(),
                listState = listState,
                onBack = onBack,
            )
            if (likely == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomInset + 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "intro") {
                    if (likely.groups.isEmpty()) {
                        EmptyState(stringResource(R.string.likely_artists_none), icon = ArtistIcon)
                    } else {
                        Text(
                            stringResource(R.string.likely_artists_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
                items(likely.groups, key = { "g ${it.key}" }, contentType = { "group" }) { group ->
                    GroupCard(group, choices, actions, Modifier.animateItem())
                }
                if (likely.ignored.isNotEmpty()) {
                    item(key = "ignored") {
                        TextButton(onClick = { ignoredOpen = !ignoredOpen }) {
                            Text(pluralStringResource(R.plurals.likely_artists_ignored, likely.ignored.size, likely.ignored.size))
                            Spacer(Modifier.width(8.dp))
                            Icon(if (ignoredOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                        }
                    }
                    if (ignoredOpen) {
                        // Another key than above: the list would follow a card that moves here while it is the first one in view.
                        items(likely.ignored, key = { "i ${it.key}" }, contentType = { "ignored" }) { group ->
                            IgnoredCard(group, onBringBack = { viewModel.bringBackLikely(group) }, Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCard(group: LikelyGroup, choices: LikelyChoices, actions: LikelyActions, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            val shown = choices.shownOf(group)
            Column(Modifier.selectableGroup()) {
                group.artists.forEach { artist ->
                    ChoosableName(
                        artist = artist,
                        isTicked = choices.isTicked(artist),
                        isShown = artist == shown,
                        onTick = { actions.onTick(artist, it) },
                        onShow = { actions.onShow(group, artist) },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = 12.dp),
            ) {
                TextButton(onClick = { actions.onIgnore(group) }) { Text(stringResource(R.string.likely_artists_ignore)) }
                FilledTonalButton(onClick = { actions.onMerge(group) }, enabled = choices.tickedOf(group).size > 1) {
                    Text(stringResource(R.string.likely_artists_merge))
                }
            }
        }
    }
}

/** A name of a group. The box in front says whether it is one of them, a tap on the name itself that all are shown with it. */
@Composable
private fun ChoosableName(artist: ArtistRow, isTicked: Boolean, isShown: Boolean, onTick: (Boolean) -> Unit, onShow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        val label = stringResource(R.string.likely_artists_tick, artist.name)
        Checkbox(
            checked = isTicked,
            onCheckedChange = onTick,
            modifier = Modifier
                .padding(start = 4.dp)
                .semantics { contentDescription = label },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .selectable(selected = isShown, role = Role.RadioButton, onClick = onShow)
                .padding(start = 4.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        ) {
            NameText(artist, isShown, isFaint = !isTicked, Modifier.weight(1f))
            if (isShown) {
                Spacer(Modifier.width(12.dp))
                Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.likely_artists_shown), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun NameText(artist: ArtistRow, isBold: Boolean, isFaint: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            artist.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isBold) FontWeight.Bold else null,
            color = if (isFaint) colors.onSurfaceVariant else colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(artistDetails(artist), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun IgnoredCard(group: LikelyGroup, onBringBack: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
            group.artists.forEach {
                NameText(it, isBold = false, isFaint = true, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            TextButton(
                onClick = onBringBack,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = 8.dp),
            ) {
                Text(stringResource(R.string.duplicates_restore))
            }
        }
    }
}
