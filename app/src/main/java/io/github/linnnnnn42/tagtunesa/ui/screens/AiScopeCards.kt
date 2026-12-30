package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiScope
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.CheckState
import io.github.linnnnnn42.tagtunesa.domain.LoneSong
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.ui.AiAsked
import io.github.linnnnnn42.tagtunesa.ui.AiNothingToAsk
import io.github.linnnnnn42.tagtunesa.ui.FilterTag
import io.github.linnnnnn42.tagtunesa.ui.appFilterTags
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.FilterArtists
import io.github.linnnnnn42.tagtunesa.ui.components.GroupChecks
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagFilterChips
import io.github.linnnnnn42.tagtunesa.ui.components.tagChipSections
import io.github.linnnnnn42.tagtunesa.ui.components.tagStateStyle

/** Keeps the scope through a rotation and when the app is closed in the background. */
internal val AiScopeSaver = listSaver<AiScope, Any>(
    save = { scope ->
        listOf(
            scope.states.keys.toLongArray(),
            scope.states.values.map { it.code }.toIntArray(),
            ArrayList(scope.artists),
            scope.lone?.name.orEmpty(),
        )
    },
    restore = { (ids, codes, artists, lone) ->
        AiScope(
            states = (ids as LongArray).toList().zip((codes as IntArray).map(TagFilterState::fromCode)).toMap(),
            artists = (artists as List<*>).filterIsInstance<String>(),
            lone = LoneSong.entries.firstOrNull { it.name == lone },
        )
    },
)

/** Saves the tags that are checked. */
internal val CheckedTagsSaver = Saver<Set<Long>, LongArray>(save = { it.toLongArray() }, restore = { it.toSet() })

/**
 * Chooses the songs Tagi looks at, with the filter chips of the Mix tab, or one of the two songs alone.
 * [onScope] gets what to do to the scope there is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongScopeCard(
    scope: AiScope,
    onScope: ((AiScope) -> AiScope) -> Unit,
    filterArtists: FilterArtists,
    onPickArtists: () -> Unit,
    tags: List<TagWithCount>,
    graph: TagGraph,
    initialSong: Song?,
    currentSong: Song?,
    /** Null until it is worked out. */
    asked: AiAsked?,
) {
    val appTags = remember(scope) {
        // Those hidden from Tagi are skipped anyway.
        appFilterTags { scope.stateOf(it.id) }.filter { it.app != AppTag.HiddenFromTagi }
    }
    val artists = remember(scope) {
        scope.artists.mapIndexed { i, name -> AiScope.artistId(i).let { FilterTag(it, name, scope.stateOf(it)) } }
    }
    // In tree order, as on the Mix tab.
    val ordered = remember(tags, graph) {
        val byId = tags.associateBy { it.id }
        graph.preorder().mapNotNull(byId::get) + tags.filter { it.id !in graph }
    }
    val userTags = remember(ordered, scope) { ordered.map { FilterTag(it.id, it.name, scope.stateOf(it.id), it.isGroup) } }
    val loneSongs = buildList {
        if (initialSong != null) add(LoneSong.This to stringResource(R.string.ai_scope_single, initialSong.title))
        if (currentSong != null && (currentSong.id != initialSong?.id || scope.lone == LoneSong.Playing)) {
            add(LoneSong.Playing to stringResource(R.string.ai_scope_playing, currentSong.title))
        }
    }

    TitledCard(title = stringResource(R.string.ai_scope)) {
        if (loneSongs.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                loneSongs.forEach { (song, label) ->
                    LoneSongChip(label, selected = scope.lone == song) {
                        filterArtists.clear()
                        onScope { it.movedLone(song) }
                    }
                }
            }
        }
        TagFilterChips(
            appTags = appTags,
            artists = artists,
            filterArtists = filterArtists,
            tags = userTags,
            onPickArtists = onPickArtists,
            onCycle = { tag -> onScope { it.moved(tag.id, long = false) } },
            onLongPress = { tag -> onScope { it.moved(tag.id, long = true) } },
        )
        // There from the start, so that nothing below moves once the songs are counted.
        CardNote(asked?.let { pluralStringResource(R.plurals.ai_scope_count, it.songs.size, it.songs.size) }.orEmpty())
        if (asked != null && asked.hidden > 0) {
            CardNote(pluralStringResource(R.plurals.ai_hidden_will_skip, asked.hidden, asked.hidden))
        }
    }
}

/** Picks a song alone. It looks like the chips of the filter, but is only on or off. */
@Composable
private fun LoneSongChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (container, content, stateIcon) = tagStateStyle(if (selected) TagFilterState.Include else TagFilterState.Neutral)
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (selected) content else colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Icon(stateIcon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** Chooses whether Tagi may put any tag on the songs or only the [checked] ones, which are picked here. */
@Composable
internal fun TagChoiceCard(
    tags: List<TagWithCount>,
    graph: TagGraph,
    onlyChecked: Boolean,
    onOnlyChecked: (Boolean) -> Unit,
    checked: Set<Long>,
    onChecked: (Set<Long>) -> Unit,
    asked: AiAsked?,
) {
    TitledCard(title = stringResource(R.string.ai_tags_to_put)) {
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            listOf(false to R.string.ai_tags_all, true to R.string.ai_tags_checked).forEachIndexed { index, (option, label) ->
                SegmentedButton(
                    selected = onlyChecked == option,
                    onClick = { onOnlyChecked(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        if (onlyChecked) {
            CheckedTagChips(tags, graph, checked, onChecked)
            if (asked != null && asked.toCheck > 0 && checked.isNotEmpty()) {
                CardNote(pluralStringResource(R.plurals.ai_find_candidates, asked.toCheck, asked.toCheck))
            }
        }
    }
}

/** The tags as chips under their groups, as in the player. A tap checks a tag or a whole group (see [TagFinding.toggle]). */
@Composable
private fun CheckedTagChips(tags: List<TagWithCount>, graph: TagGraph, checked: Set<Long>, onChecked: (Set<Long>) -> Unit) {
    val groups = remember(tags) { tags.filter { it.isGroup }.mapTo(HashSet()) { it.id } }
    val sections = remember(tags, graph) { tagChipSections(tags, graph) }
    val groupStates = remember(sections, groups, graph, checked) {
        sections.mapNotNull { it.groupId }.associateWith { TagFinding.state(checked, it, graph, groups::contains) }
    }
    val toggle = { id: Long -> onChecked(TagFinding.toggle(checked, id, graph, groups::contains)) }

    if (groupStates.isNotEmpty()) CardNote(stringResource(R.string.ai_tags_group_hint))
    SectionedTagChips(
        sections = sections,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        centered = true,
        groupChecks = GroupChecks(stateOf = { groupStates[it] ?: CheckState.Off }, onToggle = toggle),
    ) { tag ->
        AttachTagChip(name = tag.name, attached = tag.id in checked, onClick = { toggle(tag.id) })
    }
}

@Composable
private fun CardNote(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
)

/** Why Tagi can't start, and what to do about it. */
@Composable
internal fun AiNothingToAsk.text(): String = stringResource(
    when (this) {
        AiNothingToAsk.NothingChosen -> R.string.ai_nothing_chosen
        AiNothingToAsk.NoSongs -> R.string.ai_nothing_songs
        AiNothingToAsk.NoTags -> R.string.ai_nothing_tags
        AiNothingToAsk.AllTagged -> R.string.ai_nothing_all_tagged
        AiNothingToAsk.AllHidden -> R.string.ai_nothing_all_hidden
    },
)
