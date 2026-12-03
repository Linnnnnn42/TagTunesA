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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TagCovers
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.CoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.TagRuleChip

private val RowCoverSize = 52.dp
private const val ROW_COVERS = 3
private const val ROW_RULE_TAGS = 4

/** The rows of the presets list: each letter's heading, then its presets (see [PresetIndex]). */
internal class PresetRows private constructor(val rows: List<Row>) {
    sealed interface Row {
        val key: String

        data class Header(val letter: String) : Row {
            override val key get() = "letter:$letter"
        }

        data class Item(val preset: PresetCard) : Row {
            override val key get() = "preset:${preset.id}"
        }
    }

    private val headers: Map<String, Int> =
        rows.withIndex().filter { it.value is Row.Header }.associate { (it.value as Row.Header).letter to it.index }

    /** The row to scroll to for a preset: its letter's heading when it's the first under it. */
    fun rowOf(presetId: Long?): Int? {
        val index = rows.indexOfFirst { it is Row.Item && it.preset.id == presetId }.takeIf { it >= 0 } ?: return null
        return if (rows.getOrNull(index - 1) is Row.Header) index - 1 else index
    }

    fun headerOf(letter: String): Int? = headers[letter]

    /** The first preset at or after row [index]. */
    fun presetAtOrAfter(index: Int): Long? =
        rows.drop(index).firstNotNullOfOrNull { (it as? Row.Item)?.preset?.id }

    companion object {
        /** [presets] must be sorted by letter, as the view model gives them. */
        fun of(presets: List<PresetCard>): PresetRows = PresetRows(
            buildList {
                var letter: String? = null
                for (preset in presets) {
                    if (preset.letter != letter) {
                        letter = preset.letter
                        add(Row.Header(preset.letter))
                    }
                    add(Row.Item(preset))
                }
            },
        )
    }
}

/** All presets in a list under their letters, the pinned ones first. */
@Composable
internal fun PresetList(
    rows: PresetRows,
    state: LazyListState,
    coverSeed: Long,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onPlay: (List<Song>) -> Unit,
) {
    LazyColumn(state = state, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(rows.rows, key = { _, row -> row.key }, contentType = { _, row -> row::class }) { index, row ->
            when (row) {
                is PresetRows.Row.Header -> LetterHeader(row.letter)
                is PresetRows.Row.Item -> PresetRow(
                    preset = row.preset,
                    coverSeed = coverSeed,
                    // Neighbouring stacks don't all turn their covers at once.
                    phaseMs = (index % 7) * 450L,
                    paused = { state.isScrollInProgress },
                    onOpen = { onOpen(row.preset.id) },
                    onPlay = { onPlay(row.preset.songs) },
                )
            }
        }
    }
}

@Composable
private fun LetterHeader(letter: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        if (letter == PresetIndex.PINNED) {
            Icon(
                Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = if (letter == PresetIndex.PINNED) stringResource(R.string.presets_pinned) else letter,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PresetRow(
    preset: PresetCard,
    coverSeed: Long,
    phaseMs: Long,
    paused: () -> Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    // The preset's own cover in front, as on its card.
    val covers = remember(preset.songs, preset.coverSongId) {
        TagCovers.stack(preset.songs, preset.coverSongId, coverSeed, preset.id, ROW_COVERS).mapNotNull { it.coverPath }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.presets_open), onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(Modifier.width(RowCoverSize + 32.dp), contentAlignment = Alignment.CenterEnd) {
            if (covers.isEmpty()) {
                CoverArt(path = null, decorative = true, modifier = Modifier.size(RowCoverSize))
            } else {
                CoverStack(covers = covers, coverSize = RowCoverSize, phaseMs = phaseMs, paused = paused)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (preset.pinned) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = stringResource(R.string.presets_pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = pluralStringResource(R.plurals.tags_song_count, preset.songs.size, preset.songs.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (preset.ruleTags.isNotEmpty()) {
                // One line of the rule; what doesn't fit is cut off.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clipToBounds(),
                ) {
                    preset.ruleTags.take(ROW_RULE_TAGS).forEach { TagRuleChip(it.name, it.state, it.isGroup) }
                }
            }
        }
        IconButton(onClick = onPlay, enabled = preset.songs.isNotEmpty()) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.presets_play))
        }
    }
}
