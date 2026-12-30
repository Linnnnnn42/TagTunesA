package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.NewLabel
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.LibraryStep
import io.github.linnnnnn42.tagtunesa.domain.LibraryTree
import io.github.linnnnnn42.tagtunesa.domain.PlanIssue
import io.github.linnnnnn42.tagtunesa.domain.TreeTag
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.text.style.TextOverflow
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PlannedEdit
import io.github.linnnnnn42.tagtunesa.ui.AiEditState
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.TagiStatus
import io.github.linnnnnn42.tagtunesa.ui.components.TagiOrIcon
import io.github.linnnnnn42.tagtunesa.ui.components.LocalTagiElsewhere
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSpinnerVerb
import io.github.linnnnnn42.tagtunesa.ui.components.shownArtist
import java.util.Locale

/**
 * Tidying up the tag library: the user says what they want in their own words (or picks a
 * quick request), the AI proposes changes (create, rename, delete, merge, move), the user ticks
 * the ones to keep, can ask for a revision, and applies them all at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryPane(
    viewModel: AiViewModel,
    enabled: Boolean,
    offerTagAll: Boolean,
    onTagAll: () -> Unit,
) {
    val state by viewModel.edit.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val songsById = remember(songs) { songs.associateBy { it.id } }
    var request by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable { mutableStateOf("") }
    val language = LocalConfiguration.current.locales[0].getDisplayLanguage(Locale.ENGLISH)

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (offerTagAll) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.ai_next_tag_songs), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(onClick = onTagAll, enabled = enabled) {
                                Text(stringResource(R.string.ai_next_tag_songs_button))
                            }
                        }
                    }
                }
            }
            when (val s = state) {
                is AiEditState.Done -> {
                    item {
                        // While a revision runs or failed, Tagi is down there with it.
                        val elsewhere = LocalTagiElsewhere.current || s.revising || s.error != null
                        CompositionLocalProvider(LocalTagiElsewhere provides elsewhere) {
                            TagiStatus(
                                if (s.edits.isEmpty()) TagiMood.Puzzled else TagiMood.Happy,
                                if (s.edits.isEmpty()) {
                                    stringResource(R.string.ai_edit_none)
                                } else {
                                    pluralStringResource(R.plurals.ai_edit_count, s.edits.size, s.edits.size)
                                },
                                Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    if (s.fixed > 0) {
                        item { Hint(pluralStringResource(R.plurals.ai_edit_fixed, s.fixed, s.fixed)) }
                    }
                    if (s.edits.isNotEmpty()) item(key = "tree") { TreePreview(s.preview) }
                    if (s.issues.isNotEmpty()) item(key = "issues") { IssuesCard(s.issues) }
                    items(s.edits, key = { it.opIndex }) { edit ->
                        EditRow(
                            edit = edit,
                            checked = edit.opIndex !in s.unticked,
                            skipped = edit.opIndex in s.skipped,
                            enabled = !s.revising,
                            onToggle = { viewModel.toggleEdit(edit.opIndex) },
                            songsById = songsById,
                            onSplitSong = { part, song, included -> viewModel.setSplitSong(edit.opIndex, part, song, included) },
                            onSplitKeep = { viewModel.setSplitKeep(edit.opIndex, it) },
                        )
                    }
                    item {
                        // Ask for a revision in plain words.
                        OutlinedTextField(
                            value = feedback,
                            onValueChange = { feedback = it },
                            label = { Text(stringResource(R.string.ai_edit_revise_label)) },
                            placeholder = { Text(stringResource(R.string.ai_edit_revise_placeholder)) },
                            enabled = enabled && !s.revising,
                            trailingIcon = {
                                if (s.revising) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                } else {
                                    IconButton(
                                        onClick = {
                                            viewModel.reviseEdits(feedback, language)
                                            feedback = ""
                                        },
                                        enabled = enabled && feedback.isNotBlank(),
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.ai_edit_revise_send))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (s.revising) {
                        item {
                            TagiStatus(
                                TagiMood.Thinking,
                                if (s.checking) stringResource(R.string.ai_edit_checking) else rememberSpinnerVerb(),
                                Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    s.error?.let {
                        item {
                            if (s.revising) {
                                ErrorLine(it)
                            } else {
                                TagiStatus(TagiMood.Oops, aiErrorMessage(it), Modifier.padding(horizontal = 8.dp))
                            }
                        }
                    }
                }

                is AiEditState.Running -> item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TagiOrIcon(TagiMood.Thinking, size = 56.dp, modifier = Modifier.padding(bottom = 8.dp))
                        Text(
                            rememberSpinnerVerb(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(if (s.checking) R.string.ai_edit_checking else R.string.ai_plan_running),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    item {
                        OutlinedTextField(
                            value = request,
                            onValueChange = { request = it },
                            label = { Text(stringResource(R.string.ai_edit_request_label)) },
                            placeholder = { Text(stringResource(R.string.ai_edit_request_placeholder)) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        // Quick requests fill in the text, which can still be edited.
                        val presets = buildList {
                            if (viewModel.hasFewTags()) add(R.string.ai_preset_setup)
                            add(R.string.ai_preset_extend)
                            add(R.string.ai_preset_merge)
                            add(R.string.ai_preset_tree)
                            add(R.string.ai_preset_unused)
                            add(R.string.ai_preset_split)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { preset ->
                                val text = stringResource(preset)
                                SuggestionChip(onClick = { request = text }, label = { Text(text) })
                            }
                        }
                    }
                    item {
                        val settings by viewModel.settings.collectAsStateWithLifecycle()
                        val disclosure by viewModel.disclosure.collectAsStateWithLifecycle()
                        val skipped = remember(songs, disclosure, settings) {
                            viewModel.countSkippedForLibrary(songs, disclosure, settings)
                        }
                        val sent = songs.size - skipped
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Hint(pluralStringResource(R.plurals.ai_plan_sends, sent, sent))
                            if (skipped > 0) Hint(pluralStringResource(R.plurals.ai_hidden_will_skip, skipped, skipped))
                        }
                    }
                    (state as? AiEditState.Failed)?.let {
                        item { TagiStatus(TagiMood.Oops, aiErrorMessage(it.error), Modifier.padding(horizontal = 8.dp)) }
                    }
                }
            }
        }

        BottomBar {
            when (val s = state) {
                is AiEditState.Done -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = viewModel::cancelEdits, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.ai_new_run))
                    }
                    Button(
                        onClick = viewModel::applyEdits,
                        enabled = s.applicable > 0 && !s.revising,
                        modifier = Modifier.weight(1.4f),
                    ) { Text(pluralStringResource(R.plurals.ai_apply_edits, s.applicable, s.applicable)) }
                }

                is AiEditState.Running -> OutlinedButton(onClick = viewModel::cancelEdits, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_stop))
                }

                else -> Button(
                    onClick = { viewModel.proposeEdits(request, language) },
                    enabled = enabled && songs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ai_start))
                }
            }
        }
    }
}

/** One proposed change: what kind, what it does, and the AI's reason. */
@Composable
private fun EditRow(
    edit: PlannedEdit,
    checked: Boolean,
    skipped: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    songsById: Map<Long, Song>,
    onSplitSong: (part: Int, song: Long, included: Boolean) -> Unit,
    onSplitKeep: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (icon, kind, accent) = when (edit.step) {
        is LibraryStep.Split -> Triple(Icons.Rounded.CallSplit, R.string.ai_kind_split, colors.tertiary)
        is LibraryStep.Create -> Triple(Icons.Rounded.NewLabel, R.string.ai_kind_create, colors.primary)
        is LibraryStep.Rename -> Triple(Icons.Rounded.DriveFileRenameOutline, R.string.ai_kind_rename, colors.secondary)
        is LibraryStep.Merge -> Triple(Icons.Rounded.CallMerge, R.string.ai_kind_merge, colors.tertiary)
        is LibraryStep.Move -> Triple(Icons.AutoMirrored.Rounded.DriveFileMove, R.string.ai_kind_move, colors.secondary)
        is LibraryStep.Delete -> Triple(Icons.Rounded.Delete, R.string.ai_kind_delete, colors.error)
    }
    val (title, details) = describe(edit.step)
    // A skipped edit relies on one the user left out: greyed out, unticked and locked until that
    // one is ticked again (then it comes back as the user had it).
    val active = enabled && !skipped
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked && !skipped, enabled = active, role = Role.Checkbox, onValueChange = { onToggle() })
            .graphicsLayer { alpha = if (skipped) 0.38f else 1f },
    ) {
        Row(Modifier.padding(12.dp)) {
            Checkbox(
                checked = checked && !skipped,
                onCheckedChange = null,
                enabled = active,
                modifier = Modifier.padding(end = 8.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KindBadge(icon, stringResource(kind), accent)
                Text(title, style = MaterialTheme.typography.titleSmall)
                details.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                if (edit.reason.isNotEmpty()) {
                    Text(edit.reason, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (skipped) {
                    Text(stringResource(R.string.ai_edit_skipped), style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                }
                val step = edit.step
                if (step is LibraryStep.Split && checked && active) {
                    SplitEditor(step, songsById, onSplitSong, onSplitKeep)
                }
            }
        }
    }
}

/** Which song goes to which part of a split, and whether the split tag stays as a group. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitEditor(
    step: LibraryStep.Split,
    songsById: Map<Long, Song>,
    onSong: (part: Int, song: Long, included: Boolean) -> Unit,
    onKeep: (Boolean) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column {
        TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(R.string.ai_split_adjust))
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = step.keepAsGroup, role = Role.Switch, onValueChange = onKeep),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.ai_split_keep, step.name),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = step.keepAsGroup, onCheckedChange = null)
                }
                step.songs.forEach { songId ->
                    val song = songsById[songId]
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            song?.let { listOfNotNull(it.title, shownArtist(it)).joinToString(" · ") } ?: "#$songId",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            step.parts.forEachIndexed { i, part ->
                                val selected = songId in part.songs
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSong(i, songId, !selected) },
                                    label = { Text(part.name) },
                                )
                            }
                        }
                        if (step.parts.none { songId in it.songs }) {
                            Text(
                                stringResource(R.string.ai_split_song_unsorted, step.name),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindBadge(icon: ImageVector, label: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

/** A headline and detail lines for [step], in words. */
@Composable
private fun describe(step: LibraryStep): Pair<String, List<String>> {
    val separator = stringResource(R.string.list_separator)
    @Composable
    fun q(name: String) = stringResource(R.string.ai_quoted, name)
    @Composable
    fun list(names: List<String>) = names.map { q(it) }.joinToString(separator)

    return when (step) {
        is LibraryStep.Create -> {
            val title = stringResource(if (step.isGroup) R.string.ai_step_create_group else R.string.ai_step_create, step.tag.name)
            title to buildList {
                if (step.parentNames.isNotEmpty()) add(stringResource(R.string.ai_step_under, list(step.parentNames)))
                if (step.childNames.isNotEmpty()) add(stringResource(R.string.ai_step_holds, list(step.childNames)))
            }
        }

        is LibraryStep.Rename -> stringResource(R.string.ai_step_rename, step.from, step.to) to emptyList()

        is LibraryStep.Delete -> stringResource(R.string.ai_step_delete, step.name) to buildList {
            if (step.songCount > 0) add(pluralStringResource(R.plurals.ai_step_delete_songs, step.songCount, step.songCount))
            if (step.childCount > 0) add(stringResource(R.string.ai_step_delete_children))
        }

        is LibraryStep.Merge -> {
            val title = stringResource(
                if (step.createsInto) R.string.ai_step_merge_new else R.string.ai_step_merge,
                list(step.sourceNames),
                step.intoName,
            )
            title to buildList {
                if (step.songCount > 0) {
                    add(pluralStringResource(R.plurals.ai_step_merge_songs, step.songCount, step.songCount, step.intoName))
                }
            }
        }

        is LibraryStep.Move -> {
            val lines = buildList {
                if (step.addNames.isNotEmpty()) add(stringResource(R.string.ai_step_move_in, step.name, list(step.addNames)))
                if (step.removeNames.isNotEmpty()) add(stringResource(R.string.ai_step_move_out, step.name, list(step.removeNames)))
            }
            lines.first() to lines.drop(1)
        }

        is LibraryStep.Split -> {
            val title = stringResource(R.string.ai_step_split, step.name, list(step.parts.map { it.name }))
            title to buildList {
                step.parts.forEach { add(pluralStringResource(R.plurals.ai_step_split_part, it.songs.size, it.songs.size, it.name)) }
                add(stringResource(if (step.keepAsGroup) R.string.ai_step_split_group else R.string.ai_step_split_delete, step.name))
                val unsorted = step.unsorted.size + step.waiting
                if (unsorted > 0) add(pluralStringResource(R.plurals.ai_step_split_unsorted, unsorted, unsorted, step.name))
            }
        }
    }
}

/** What still looks odd after the ticked edits. */
@Composable
private fun IssuesCard(issues: List<PlanIssue>) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.ai_edit_issues_title), style = MaterialTheme.typography.titleSmall)
            }
            issues.forEach { issue ->
                describe(issue).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** [issue] in words; songs hidden from Tagi are told apart, as asking it again wouldn't help. */
@Composable
private fun describe(issue: PlanIssue): List<String> = when (issue) {
    is PlanIssue.Stranded -> listOf(stringResource(R.string.ai_issue_stranded, issue.tag))
    is PlanIssue.EmptyGroup -> listOf(stringResource(R.string.ai_issue_empty_group, issue.tag))
    is PlanIssue.Redundant -> listOf(stringResource(R.string.ai_issue_redundant, issue.tag, issue.parent, issue.ancestor))
    is PlanIssue.Unsorted -> buildList {
        val count = issue.count + issue.waiting
        if (count > 0) add(pluralStringResource(R.plurals.ai_issue_unsorted, count, count, issue.tag))
        if (issue.hidden > 0) add(pluralStringResource(R.plurals.ai_issue_unsorted_hidden, issue.hidden, issue.hidden, issue.tag))
    }
}

/**
 * The tag tree as it would be after the ticked edits, folded away until asked for. A tag with
 * several parents shows under each. Changes are marked; deleted and merged tags are listed last.
 */
@Composable
private fun TreePreview(tree: LibraryTree) {
    var open by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = open, role = Role.Button, onValueChange = { open = it })
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.ai_tree_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(
                    if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    tree.graph.rows().forEach { row ->
                        val tag = tree.tags[row.tagId] ?: return@forEach
                        TreeRow(tag, row.depth)
                    }
                    val separator = stringResource(R.string.list_separator)
                    if (tree.merged.isNotEmpty()) {
                        GoneLine(stringResource(R.string.ai_tree_merged, tree.merged.joinToString(separator)))
                    }
                    if (tree.deleted.isNotEmpty()) {
                        GoneLine(stringResource(R.string.ai_tree_deleted, tree.deleted.joinToString(separator)))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeRow(tag: TreeTag, depth: Int) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 20).dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (tag.isGroup) Icons.Rounded.Category else Icons.Rounded.Sell,
            contentDescription = null,
            tint = if (tag.isGroup) colors.tertiary else colors.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(tag.name, style = MaterialTheme.typography.bodyMedium)
        if (!tag.isGroup) {
            Text(
                pluralStringResource(R.plurals.ai_tree_songs, tag.songCount, tag.songCount),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (tag.isNew) ChangeMark(stringResource(R.string.ai_kind_create), colors.primary)
        tag.renamedFrom?.let { ChangeMark(stringResource(R.string.ai_tree_renamed, it), colors.secondary) }
        if (tag.moved) ChangeMark(stringResource(R.string.ai_kind_move), colors.secondary)
        if (tag.becameGroup) ChangeMark(stringResource(R.string.ai_tree_became_group), colors.tertiary)
        if (tag.gainedSongs > 0) {
            ChangeMark(pluralStringResource(R.plurals.ai_tree_gained, tag.gainedSongs, tag.gainedSongs), colors.tertiary)
        }
    }
}

@Composable
private fun ChangeMark(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.14f), contentColor = color) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
    }
}

@Composable
private fun GoneLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}
