package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.TagChanges
import io.github.linnnnnn42.tagtunesa.domain.TagShare

/** Tag id -> whether it is to be put on all songs or taken off them. */
private val ChangesSaver = listSaver<Map<Long, Boolean>, Any>(
    save = { changes -> changes.flatMap { listOf(it.key, it.value) } },
    restore = { saved -> saved.chunked(2).associate { (id, change) -> id as Long to change as Boolean } },
)

/**
 * The tags of [songCount] songs at once: each shows whether all, some or none of them have it, by [counts] (null until
 * they are known). A tap on one puts it on all, another takes it off all, see [TagChanges]; nothing changes before
 * [onApply], which gets the tags to put on all songs (true) and to take off them (false).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectedSongsTagsSheet(
    songCount: Int,
    counts: Map<Long, Int>?,
    /** The plain tags to pick from, sectioned by group (see [tagChipSections]). */
    sections: List<TagChipSection>,
    /** Makes a tag, which isn't put on any song yet; [onResult] gets its id too when that worked. */
    onCreateTag: (name: String, onResult: (TagResult, Long?) -> Unit) -> Unit,
    onApply: (Map<Long, Boolean>) -> Unit,
    onDismiss: () -> Unit,
) {
    var changes by rememberSaveable(stateSaver = ChangesSaver) { mutableStateOf(emptyMap()) }
    var isCreating by rememberSaveable { mutableStateOf(false) }

    fun shareOf(tagId: Long) = TagShare.of(counts?.get(tagId) ?: 0, songCount)

    @Composable
    fun Chip(tagId: Long, name: String, icon: ImageVector? = null) {
        val share = shareOf(tagId)
        val shown = TagChanges.shown(share, changes[tagId])
        AttachTagChip(
            name = name,
            attached = shown == TagShare.All,
            partly = if (shown == TagShare.Some) {
                val count = counts?.get(tagId) ?: 0
                pluralStringResource(R.plurals.folder_tag_count, count, count, songCount)
            } else {
                null
            },
            icon = icon,
            enabled = counts != null,
            onClick = {
                val next = TagChanges.next(share, changes[tagId])
                changes = if (next == null) changes - tagId else changes + (tagId to next)
            },
        )
    }

    if (isCreating) {
        // Group tags can't be put on songs, so the dialog only makes plain tags here.
        NewTagDialog(
            allowGroup = false,
            note = stringResource(R.string.songs_tags_new_note),
            onCreate = { name, _, onResult ->
                onCreateTag(name) { result, tagId ->
                    if (tagId != null) changes = changes + (tagId to true)
                    onResult(result)
                }
            },
            onDismiss = { isCreating = false },
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            // Starts above what is in the containers.
            Column(Modifier.padding(start = 28.dp, end = 28.dp, bottom = 12.dp)) {
                Text(
                    pluralStringResource(R.plurals.songs_tags_title, songCount, songCount),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    stringResource(R.string.songs_tags_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionedTagChips(
                sections = sections,
                // Takes what the rest leaves, so that many tags scroll rather than push the button out. The space
                // around them scrolls along, so that they are only cut off by the container's edge.
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                leading = { Chip(AppTag.HiddenFromTagi.id, AppTag.HiddenFromTagi.label(), AppTag.HiddenFromTagi.icon) },
                trailing = { NewTagChip(onClick = { isCreating = true }) },
            ) { tag -> Chip(tag.id, tag.name) }
            // Those that change nothing are left out: what the songs have may have changed since.
            val left = changes.filter { (tagId, change) -> TagChanges.shown(shareOf(tagId), change) != shareOf(tagId) }
            Button(
                onClick = { onApply(left) },
                enabled = counts != null && left.isNotEmpty(),
                modifier = Modifier
                    .padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 16.dp)
                    .fillMaxWidth(),
            ) {
                Text(stringResource(R.string.songs_tags_apply))
            }
        }
    }
}
