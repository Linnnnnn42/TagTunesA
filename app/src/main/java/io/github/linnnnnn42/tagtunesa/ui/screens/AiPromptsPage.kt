package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptFile
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptSet
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptTemplates
import io.github.linnnnnn42.tagtunesa.data.ai.FixedPromptKind
import io.github.linnnnnn42.tagtunesa.data.ai.PromptFileProblem
import io.github.linnnnnn42.tagtunesa.data.ai.PromptFileResult
import io.github.linnnnnn42.tagtunesa.data.ai.PromptPart
import io.github.linnnnnn42.tagtunesa.data.ai.PromptPlaceholder
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

val AiPromptId.title: Int
    get() = when (this) {
        AiPromptId.SongTags -> R.string.ai_task_songs
        AiPromptId.TagSweep -> R.string.ai_task_sweep
        AiPromptId.LibraryEdit -> R.string.ai_task_library
        AiPromptId.Mix -> R.string.ai_task_mix
    }

private val AiPromptId.description: Int
    get() = when (this) {
        AiPromptId.SongTags -> R.string.ai_prompt_songs_desc
        AiPromptId.TagSweep -> R.string.ai_task_sweep_desc
        AiPromptId.LibraryEdit -> R.string.ai_task_library_desc
        AiPromptId.Mix -> R.string.ai_task_mix_desc
    }

private val AiPromptId.icon: ImageVector
    get() = when (this) {
        AiPromptId.SongTags -> Icons.Rounded.Sell
        AiPromptId.TagSweep -> Icons.Rounded.Category
        AiPromptId.LibraryEdit -> Icons.Rounded.AccountTree
        AiPromptId.Mix -> Icons.AutoMirrored.Rounded.QueueMusic
    }

private val FixedPromptKind.label: Int
    get() = when (this) {
        FixedPromptKind.TagList -> R.string.ai_prompt_fixed_tag_list
        FixedPromptKind.Targets -> R.string.ai_prompt_fixed_targets
        FixedPromptKind.Operations -> R.string.ai_prompt_fixed_operations
        FixedPromptKind.Combinations -> R.string.ai_prompt_fixed_combinations
        FixedPromptKind.CompleteSet -> R.string.ai_prompt_fixed_complete_set
        FixedPromptKind.Revisions -> R.string.ai_prompt_fixed_revisions
        FixedPromptKind.ReplyFormat -> R.string.ai_prompt_fixed_reply_format
    }

private val PromptPlaceholder.label: Int
    get() = when (this) {
        PromptPlaceholder.Language -> R.string.ai_prompt_placeholder_language
        PromptPlaceholder.NameLimit -> R.string.ai_prompt_placeholder_name_limit
        PromptPlaceholder.MixCount -> R.string.ai_prompt_placeholder_mix_count
    }

private fun partLabel(key: String): Int =
    if (key == AiPromptTemplates.ROLE) R.string.ai_prompt_part_role else R.string.ai_prompt_part_rules

/** The subtitle of the entry to the prompts on the AI settings page. */
@Composable
fun aiPromptsSummary(prompts: AiPromptSet): String {
    val custom = AiPromptId.entries.count(prompts::isCustom)
    return if (custom == 0) {
        stringResource(R.string.ai_prompts_entry_desc)
    } else {
        pluralStringResource(R.plurals.ai_prompts_custom_count, custom, custom)
    }
}

/** What reading a prompts file the user picked gave. */
private sealed interface PromptImport {
    data class Read(val result: PromptFileResult) : PromptImport
    data object TooLarge : PromptImport
    data object Unreadable : PromptImport
}

private fun readPromptFile(context: Context, uri: Uri): PromptImport = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var tooLarge = false
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > AiPromptFile.MAX_BYTES) {
                tooLarge = true
                break
            }
        }
        if (tooLarge) PromptImport.TooLarge else PromptImport.Read(AiPromptFile.read(out.toString(Charsets.UTF_8.name())))
    } ?: PromptImport.Unreadable
} catch (_: IOException) {
    PromptImport.Unreadable
} catch (_: SecurityException) {
    PromptImport.Unreadable
}

@Composable
private fun problemText(problem: PromptFileProblem): String = when (problem) {
    PromptFileProblem.NotJson -> stringResource(R.string.ai_prompts_import_not_json)
    PromptFileProblem.NotPromptFile -> stringResource(R.string.ai_prompts_import_not_prompts)
    is PromptFileProblem.NewerVersion -> stringResource(R.string.ai_prompts_import_newer, problem.version)
    PromptFileProblem.Empty -> stringResource(R.string.ai_prompts_import_empty)
    is PromptFileProblem.UnknownPrompt -> stringResource(R.string.ai_prompts_import_unknown_prompt, problem.key)
    is PromptFileProblem.BadPrompt -> stringResource(R.string.ai_prompts_import_bad_prompt, stringResource(problem.prompt.title))
    is PromptFileProblem.BadPart -> stringResource(R.string.ai_prompts_import_bad_part, stringResource(problem.prompt.title), problem.key)
    is PromptFileProblem.TooLong -> stringResource(
        R.string.ai_prompts_import_too_long,
        stringResource(problem.prompt.title),
        problem.key,
        AiPromptSet.MAX_PART_LENGTH,
    )
}

/** The prompts Tagi is given, each opening its editor, with import, export and a reset of all. */
@Composable
fun AiPromptsPage(prompts: AiPromptSet, actions: AiSettingsActions, onOpen: (AiPromptId) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(prompts)
    var confirmRestoreAll by rememberSaveable { mutableStateOf(false) }
    // The file being imported. Only its address is saved, so the dialogs come back after a rotation
    // without the texts (up to a few hundred KB) going into the saved state: the file is read again.
    var importUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val imported by produceState<PromptImport?>(null, importUri) {
        value = null
        value = importUri?.let { uri -> withContext(Dispatchers.IO) { readPromptFile(context, uri) } }
    }
    val importing = ((imported as? PromptImport.Read)?.result as? PromptFileResult.Read)?.prompts?.takeIf { importUri != null }
    val importProblem = imported?.takeIf { importUri != null && importing == null }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val set = current
        val text = AiPromptFile.export(set)
        val count = AiPromptId.entries.count(set::isCustom)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            val message = if (saved) {
                resources.getQuantityString(R.plurals.ai_prompts_exported, count, count)
            } else {
                resources.getString(R.string.ai_prompts_export_failed)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importUri = uri
    }

    SettingsSection(stringResource(R.string.ai_prompts)) {
        AiPromptId.entries.forEach { id ->
            SettingsRow(
                icon = id.icon,
                title = stringResource(id.title),
                subtitle = stringResource(id.description),
                modifier = Modifier.clickable { onOpen(id) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (prompts.isCustom(id)) {
                            Text(
                                stringResource(R.string.ai_prompt_custom),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
        SettingsRow(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.ai_prompts_restore_all),
            subtitle = if (prompts.anyCustom) null else stringResource(R.string.ai_prompts_restore_all_none),
            modifier = Modifier.clickable(enabled = prompts.anyCustom) { confirmRestoreAll = true },
        )
        Note(stringResource(R.string.ai_prompts_note))
    }

    SettingsSection(stringResource(R.string.ai_prompts_files)) {
        SettingsRow(
            icon = Icons.Rounded.SaveAlt,
            title = stringResource(R.string.ai_prompts_export),
            subtitle = stringResource(if (prompts.anyCustom) R.string.ai_prompts_export_desc else R.string.ai_prompts_export_none),
            modifier = Modifier.clickable(enabled = prompts.anyCustom) { exporter.launch("tagtunes-prompts.json") },
        )
        SettingsRow(
            icon = Icons.Rounded.FileOpen,
            title = stringResource(R.string.ai_prompts_import),
            subtitle = stringResource(R.string.ai_prompts_import_desc),
            // Some file managers don't know .json and call it a binary file.
            modifier = Modifier.clickable {
                importer.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            },
        )
    }

    if (confirmRestoreAll) {
        ConfirmDialog(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.ai_prompts_restore_all_title),
            text = stringResource(R.string.ai_prompts_restore_all_text),
            confirmLabel = stringResource(R.string.ai_prompts_restore),
            onConfirm = actions.onRestoreAllPrompts,
            onDismiss = { confirmRestoreAll = false },
            destructive = true,
        )
    }

    importing?.let { read ->
        val lines = read.keys.map { id ->
            val name = stringResource(id.title)
            "• " + if (prompts.isCustom(id)) stringResource(R.string.ai_prompts_import_line_custom, name) else name
        }
        ConfirmDialog(
            icon = Icons.Rounded.UploadFile,
            title = stringResource(R.string.ai_prompts_import_title),
            text = stringResource(R.string.ai_prompts_import_text, lines.joinToString("\n")),
            confirmLabel = stringResource(R.string.ai_prompts_import),
            onConfirm = {
                actions.onImportPrompts(read)
                Toast.makeText(
                    context,
                    resources.getQuantityString(R.plurals.ai_prompts_imported, read.size, read.size),
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onDismiss = { importUri = null },
        )
    }

    importProblem?.let { problem ->
        AlertDialog(
            onDismissRequest = { importUri = null },
            title = { Text(stringResource(R.string.ai_prompts_import_error_title)) },
            text = {
                Text(
                    when (problem) {
                        PromptImport.TooLarge -> stringResource(R.string.ai_prompts_import_too_large)
                        PromptImport.Unreadable -> stringResource(R.string.ai_prompts_import_unreadable)
                        is PromptImport.Read ->
                            (problem.result as? PromptFileResult.Rejected)?.let { problemText(it.problem) }.orEmpty()
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { importUri = null }) { Text(stringResource(R.string.alert_close)) }
            },
        )
    }
}

/**
 * Marks the placeholders' [tokens] in a text, for a text field showing it. The text itself is
 * left as it is, so the cursor moves through the tokens as through any text.
 */
private class TokenHighlight(private val tokens: List<String>, private val style: SpanStyle) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(highlight(text.text, tokens, style, text), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean = other is TokenHighlight && other.tokens == tokens && other.style == style

    override fun hashCode(): Int = tokens.hashCode() * 31 + style.hashCode()
}

private fun highlight(text: String, tokens: List<String>, style: SpanStyle, base: AnnotatedString? = null): AnnotatedString =
    buildAnnotatedString {
        if (base != null) append(base) else append(text)
        tokens.forEach { token ->
            var at = text.indexOf(token)
            while (at >= 0) {
                addStyle(style, at, at + token.length)
                at = text.indexOf(token, at + token.length)
            }
        }
    }

/** [label], then [token] marked as in the text fields. */
private fun withToken(label: String, token: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(label)
    append(" ")
    withStyle(style) { append(token) }
}

@Composable
private fun tokenStyle() = SpanStyle(
    color = MaterialTheme.colorScheme.onTertiaryContainer,
    background = MaterialTheme.colorScheme.tertiaryContainer,
    fontWeight = FontWeight.Medium,
)

/**
 * One prompt, editable where the user may change it: each editable part is a text field, and the
 * fixed parts are chips in their place that show their text when tapped. Changes are kept only
 * when saved; [onDirtyChange] says whether there are unsaved ones, for leaving the page. The Mix
 * prompt's page also has the number of combinations to ask for, [mixCount].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiPromptEditor(
    id: AiPromptId,
    prompts: AiPromptSet,
    mixCount: Int,
    actions: AiSettingsActions,
    onDirtyChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val template = AiPromptTemplates.of(id)
    // The cursor starts at the end, where a placeholder goes when no field has been tapped yet.
    val drafts: Map<String, MutableState<TextFieldValue>> = template.editable.associate { part ->
        part.key to rememberSaveable(id, part.key, stateSaver = TextFieldValue.Saver) {
            mutableStateOf(atEnd(prompts.text(id, part.key)))
        }
    }
    var focusedKey by rememberSaveable(id) { mutableStateOf(template.editable.last().key) }
    var shownFixed by rememberSaveable(id) { mutableStateOf<FixedPromptKind?>(null) }
    var showFactory by rememberSaveable(id) { mutableStateOf(false) }
    var confirmRestore by rememberSaveable(id) { mutableStateOf(false) }

    // The texts just saved or restored, until the stored prompts catch up with them: compared with
    // the old ones, the drafts would look unsaved for a moment.
    var baseline by remember(id) { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(prompts) { baseline = null }
    val dirty = template.editable.any {
        AiPromptSet.normalize(drafts.getValue(it.key).value.text) != (baseline?.get(it.key) ?: prompts.text(id, it.key))
    }
    LaunchedEffect(dirty) { onDirtyChange(dirty) }
    DisposableEffect(Unit) { onDispose { onDirtyChange(false) } }

    val tokens = template.placeholders.map { it.token }
    val style = tokenStyle()
    val transformation = remember(tokens, style) { TokenHighlight(tokens, style) }

    if (id == AiPromptId.Mix) {
        // A setting of its own, not part of the prompt (nor of the prompt files): it also decides
        // how many combinations the app keeps from the answer.
        SettingsSection(stringResource(R.string.ai_mix_count_section)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                // Named and marked like its placeholder below, which these buttons fill in.
                Text(
                    withToken(stringResource(PromptPlaceholder.MixCount.label), PromptPlaceholder.MixCount.token, style),
                    style = MaterialTheme.typography.bodyLarge,
                )
                SingleChoiceSegmentedButtonRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    MixSuggestions.COUNTS.forEachIndexed { i, count ->
                        SegmentedButton(
                            selected = count == mixCount,
                            onClick = { actions.onMixCount(count) },
                            shape = SegmentedButtonDefaults.itemShape(i, MixSuggestions.COUNTS.size),
                            label = { Text(count.toString()) },
                        )
                    }
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (prompts.isCustom(id)) R.string.ai_prompt_custom else R.string.ai_prompt_factory),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp),
        )

        // Fixed parts next to each other share a row.
        val groups = mutableListOf<MutableList<PromptPart>>()
        template.parts.forEach { part ->
            val last = groups.lastOrNull()
            if (part is PromptPart.Fixed && last != null && last.first() is PromptPart.Fixed) last += part else groups += mutableListOf(part)
        }
        groups.forEach { group ->
            when (val first = group.first()) {
                is PromptPart.Editable -> {
                    var draft by drafts.getValue(first.key)
                    val length = draft.text.length
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = limited(it) },
                        label = { Text(stringResource(partLabel(first.key))) },
                        supportingText = if (length >= AiPromptSet.MAX_PART_LENGTH * 9 / 10) {
                            { Text(stringResource(R.string.ai_prompt_length, length, AiPromptSet.MAX_PART_LENGTH)) }
                        } else {
                            null
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        visualTransformation = transformation,
                        minLines = if (first.key == AiPromptTemplates.ROLE) 2 else 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (it.isFocused) focusedKey = first.key },
                    )
                }
                is PromptPart.Fixed -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { part ->
                        val kind = (part as PromptPart.Fixed).kind
                        AssistChip(
                            onClick = { shownFixed = kind },
                            label = { Text(stringResource(kind.label)) },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
            }
        }

        if (id == AiPromptId.LibraryEdit) EditorNote(stringResource(R.string.ai_prompt_library_rules_note))
        if (template.placeholders.isEmpty()) {
            EditorNote(stringResource(R.string.ai_prompt_no_placeholders))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EditorNote(stringResource(R.string.ai_prompt_placeholders))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    template.placeholders.forEach { placeholder ->
                        SuggestionChip(
                            onClick = {
                                val state = drafts.getValue(focusedKey)
                                val value = state.value
                                val text = value.text.replaceRange(value.selection.min, value.selection.max, placeholder.token)
                                if (text.length <= AiPromptSet.MAX_PART_LENGTH) {
                                    state.value = TextFieldValue(text, TextRange(value.selection.min + placeholder.token.length))
                                }
                            },
                            label = { Text(withToken(stringResource(placeholder.label), placeholder.token, style)) },
                            icon = { Icon(Icons.Rounded.DataObject, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { confirmRestore = true }, enabled = prompts.isCustom(id) || dirty) {
                Text(stringResource(R.string.ai_prompt_restore))
            }
            TextButton(onClick = { showFactory = true }) { Text(stringResource(R.string.ai_prompt_view_factory)) }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = dirty,
                onClick = {
                    val texts = drafts.mapValues { it.value.value.text }
                    actions.onSavePrompt(id, texts)
                    baseline = texts.mapValues { AiPromptSet.normalize(it.value) }
                    Toast.makeText(context, R.string.ai_prompt_saved, Toast.LENGTH_SHORT).show()
                },
            ) { Text(stringResource(R.string.alert_save)) }
        }
    }

    shownFixed?.let { kind ->
        val part = template.parts.first { it is PromptPart.Fixed && it.kind == kind } as PromptPart.Fixed
        PromptTextDialog(
            title = stringResource(kind.label),
            note = stringResource(R.string.ai_prompt_fixed_note),
            text = highlight(part.text, tokens, style),
            onDismiss = { shownFixed = null },
        )
    }
    if (showFactory) {
        PromptTextDialog(
            title = stringResource(R.string.ai_prompt_factory_title),
            note = null,
            text = highlight(template.assemble(), tokens, style),
            onDismiss = { showFactory = false },
        )
    }
    if (confirmRestore) {
        ConfirmDialog(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.ai_prompt_restore_title),
            text = stringResource(R.string.ai_prompt_restore_text),
            confirmLabel = stringResource(R.string.ai_prompts_restore),
            onConfirm = {
                actions.onRestorePrompt(id)
                template.editable.forEach { drafts.getValue(it.key).value = atEnd(it.factory) }
                baseline = template.editable.associate { it.key to it.factory }
            },
            onDismiss = { confirmRestore = false },
            destructive = true,
        )
    }
}

private fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))

/** [value] cut to the length a part may have: typing or pasting past it stops there. */
private fun limited(value: TextFieldValue): TextFieldValue {
    val max = AiPromptSet.MAX_PART_LENGTH
    if (value.text.length <= max) return value
    return TextFieldValue(
        value.text.take(max),
        TextRange(value.selection.start.coerceAtMost(max), value.selection.end.coerceAtMost(max)),
    )
}

@Composable
private fun EditorNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Read-only prompt text, selectable for copying. */
@Composable
private fun PromptTextDialog(title: String, note: String?, text: AnnotatedString, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_close)) } },
    )
}
