package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NewLabel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.AiModel
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.AiSpeed
import io.github.linnnnnn42.tagtunesa.data.AiTask
import io.github.linnnnnn42.tagtunesa.data.TagiMotion
import io.github.linnnnnn42.tagtunesa.data.TagiShape
import io.github.linnnnnn42.tagtunesa.data.TagiStyle
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood

/** Callbacks of the AI settings page. */
class AiSettingsActions(
    val onApiKey: (String) -> Unit,
    val onModel: (AiModel) -> Unit,
    val onSpeed: (AiTask, AiSpeed) -> Unit,
    val onTagiStyle: (TagiStyle) -> Unit,
    val onAutoSuggest: (Boolean) -> Unit,
    val onAutoSuggestUntaggedOnly: (Boolean) -> Unit,
    val onToggleSongField: (AiField) -> Unit,
    val onToggleLibraryField: (AiField) -> Unit,
    /** For songs hidden from Tagi; none may be selected. */
    val onToggleHiddenField: (AiField) -> Unit,
    /** Sets a prompt's editable parts (part key -> text). */
    val onSavePrompt: (AiPromptId, Map<String, String>) -> Unit,
    val onRestorePrompt: (AiPromptId) -> Unit,
    val onRestoreAllPrompts: () -> Unit,
    /** Replaces the prompts read from a file. */
    val onImportPrompts: (Map<AiPromptId, Map<String, String>>) -> Unit,
    /** How many combinations a Mix suggestion asks for. */
    val onMixCount: (Int) -> Unit,
)

val AiField.label: Int
    get() = when (this) {
        AiField.Title -> R.string.ai_field_title
        AiField.Artist -> R.string.ai_field_artist
        AiField.Album -> R.string.ai_field_album
        AiField.Lyrics -> R.string.ai_field_lyrics
        AiField.Cover -> R.string.ai_field_cover
        AiField.Tags -> R.string.ai_field_tags
    }

val AiSpeed.label: Int
    get() = when (this) {
        AiSpeed.Fast -> R.string.ai_speed_fast
        AiSpeed.Balanced -> R.string.ai_speed_balanced
        AiSpeed.Thorough -> R.string.ai_speed_thorough
    }

private val AiTask.texts: Pair<Int, Int>
    get() = when (this) {
        AiTask.Playing -> R.string.ai_task_playing to R.string.ai_task_playing_desc
        AiTask.Songs -> R.string.ai_task_songs to R.string.ai_task_songs_desc
        AiTask.Library -> R.string.ai_task_library to R.string.ai_task_library_desc
        AiTask.TagSweep -> R.string.ai_task_sweep to R.string.ai_task_sweep_desc
        AiTask.Mix -> R.string.ai_task_mix to R.string.ai_task_mix_desc
    }

/** The entry on the main settings page that opens [AiSettingsPage]. */
@Composable
fun AiSettingsEntry(ai: AiSettings, onOpen: () -> Unit) {
    SettingsSection(stringResource(R.string.settings_ai)) {
        val model = stringResource(if (ai.model == AiModel.Flash) R.string.ai_model_flash else R.string.ai_model_pro)
        SettingsRow(
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.settings_ai),
            subtitle = if (ai.apiKey.isBlank()) {
                stringResource(R.string.settings_ai_entry_no_key)
            } else {
                stringResource(R.string.settings_ai_entry, model)
            },
            modifier = Modifier.clickable(onClick = onOpen),
            trailing = {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

/** Everything about the AI tag helper, on a page of its own. */
@Composable
fun AiSettingsPage(ai: AiSettings, actions: AiSettingsActions, onOpenPrompts: () -> Unit) {
    var editingKey by rememberSaveable { mutableStateOf(false) }
    if (editingKey) {
        ApiKeyDialog(
            initial = ai.apiKey,
            onSave = {
                actions.onApiKey(it)
                editingKey = false
            },
            onDismiss = { editingKey = false },
        )
    }

    SettingsSection(stringResource(R.string.settings_ai_connection)) {
        SettingsRow(
            icon = Icons.Rounded.Key,
            title = stringResource(R.string.settings_ai_key),
            subtitle = if (ai.apiKey.isBlank()) {
                stringResource(R.string.settings_ai_key_unset)
            } else {
                stringResource(R.string.settings_ai_key_set, ai.apiKey.takeLast(4))
            },
            modifier = Modifier.clickable { editingKey = true },
        )
        SubHeader(stringResource(R.string.settings_ai_model))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(AiModel.Flash, R.string.ai_model_flash, R.string.ai_model_flash_desc),
                Triple(AiModel.Pro, R.string.ai_model_pro, R.string.ai_model_pro_desc),
            ).forEach { (model, title, desc) ->
                SettingsRow(
                    icon = if (model == AiModel.Flash) Icons.Rounded.Bolt else Icons.Rounded.AutoAwesome,
                    title = stringResource(title),
                    subtitle = stringResource(desc),
                    modifier = Modifier.selectable(
                        selected = ai.model == model,
                        role = Role.RadioButton,
                        onClick = { actions.onModel(model) },
                    ),
                    trailing = { RadioButton(selected = ai.model == model, onClick = null) },
                )
            }
        }
    }

    SettingsSection(stringResource(R.string.settings_ai_speed)) {
        AiTask.entries.forEach { task -> TaskSpeed(task, ai.speed(task)) { actions.onSpeed(task, it) } }
        Note(stringResource(R.string.settings_ai_speed_note))
    }

    SettingsSection(stringResource(R.string.settings_ai_playing)) {
        SettingsRow(
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.settings_ai_auto),
            subtitle = stringResource(R.string.settings_ai_auto_desc),
            modifier = Modifier.toggleable(value = ai.autoSuggest, role = Role.Switch, onValueChange = actions.onAutoSuggest),
            trailing = { Switch(checked = ai.autoSuggest, onCheckedChange = null) },
        )
        if (ai.autoSuggest) {
            SettingsRow(
                icon = Icons.Rounded.NewLabel,
                title = stringResource(R.string.settings_ai_auto_untagged),
                subtitle = stringResource(R.string.settings_ai_auto_untagged_desc),
                modifier = Modifier.toggleable(
                    value = ai.autoSuggestUntaggedOnly,
                    role = Role.Switch,
                    onValueChange = actions.onAutoSuggestUntaggedOnly,
                ),
                trailing = { Switch(checked = ai.autoSuggestUntaggedOnly, onCheckedChange = null) },
            )
        }
    }

    SettingsSection(stringResource(R.string.settings_ai_sent)) {
        SubHeader(stringResource(R.string.settings_ai_song_fields))
        FieldChips(
            fields = AiField.entries,
            selected = ai.songFields,
            disabled = if (ai.model.vision) emptySet() else setOf(AiField.Cover),
            onToggle = actions.onToggleSongField,
        )
        if (!ai.model.vision) Note(stringResource(R.string.settings_ai_cover_note))

        SubHeader(stringResource(R.string.settings_ai_library_fields))
        FieldChips(
            fields = AiField.entries - AiField.Cover,
            selected = ai.libraryFields,
            disabled = emptySet(),
            onToggle = actions.onToggleLibraryField,
        )
        Note(stringResource(R.string.settings_ai_library_note))

        // Unlike the two above, this one may be left empty, which it is by default.
        val hiddenDisabled = if (ai.model.vision) emptySet() else setOf(AiField.Cover)
        SubHeader(stringResource(R.string.settings_ai_hidden_fields))
        FieldChips(
            fields = AiField.entries,
            selected = ai.hiddenFields,
            disabled = hiddenDisabled,
            onToggle = actions.onToggleHiddenField,
        )
        Note(
            stringResource(
                if ((ai.hiddenFields - hiddenDisabled).isEmpty()) R.string.settings_ai_hidden_none else R.string.settings_ai_hidden_some,
            ),
        )
        Note(stringResource(R.string.settings_ai_privacy))
    }

    SettingsSection(stringResource(R.string.settings_ai_tagi)) {
        TagiStylePicker(ai.tagiStyle, actions.onTagiStyle)
    }

    SettingsSection(stringResource(R.string.settings_ai_advanced)) {
        SettingsRow(
            icon = Icons.Rounded.EditNote,
            title = stringResource(R.string.ai_prompts),
            subtitle = aiPromptsSummary(ai.prompts),
            modifier = Modifier.clickable(onClick = onOpenPrompts),
            trailing = {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

/** How hard the AI thinks for one kind of work. */
@Composable
private fun TaskSpeed(task: AiTask, speed: AiSpeed, onSpeed: (AiSpeed) -> Unit) {
    val (title, desc) = task.texts
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            AiSpeed.entries.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == speed,
                    onClick = { onSpeed(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, AiSpeed.entries.size),
                    label = { Text(stringResource(option.label)) },
                )
            }
        }
    }
}

/**
 * The mascot's look, as a shape and a motion. Each option shows Tagi alive in that option, with
 * the other half of the current choice, so the difference is easy to see.
 */
@Composable
private fun TagiStylePicker(selected: TagiStyle, onSelect: (TagiStyle) -> Unit) {
    SubHeader(stringResource(R.string.tagi_shape))
    StyleOptions(
        options = listOf(
            selected.copy(shape = TagiShape.Kaomoji) to R.string.tagi_shape_kaomoji,
            selected.copy(shape = TagiShape.Pixel) to R.string.tagi_shape_pixel,
        ),
        selected = selected,
        onSelect = onSelect,
    )
    SubHeader(stringResource(R.string.tagi_motion))
    StyleOptions(
        options = listOf(
            selected.copy(motion = TagiMotion.Smooth) to R.string.tagi_motion_smooth,
            selected.copy(motion = TagiMotion.Stepped) to R.string.tagi_motion_stepped,
        ),
        selected = selected,
        onSelect = onSelect,
    )
}

@Composable
private fun StyleOptions(options: List<Pair<TagiStyle, Int>>, selected: TagiStyle, onSelect: (TagiStyle) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (style, label) ->
            val chosen = style == selected
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                border = if (chosen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier
                    .weight(1f)
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(style) }),
            ) {
                Column(
                    Modifier.padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Tagi(TagiMood.Thinking, size = 28.dp, style = style)
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SubHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldChips(
    fields: List<AiField>,
    selected: Set<AiField>,
    disabled: Set<AiField>,
    onToggle: (AiField) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        fields.forEach { field ->
            val on = field in selected && field !in disabled
            FilterChip(
                selected = on,
                enabled = field !in disabled,
                onClick = { onToggle(field) },
                label = { Text(stringResource(field.label)) },
                leadingIcon = if (on) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun ApiKeyDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    var visible by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_ai_key)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.trim() },
                    singleLine = true,
                    placeholder = { Text("sk-…") },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(
                                    if (visible) R.string.settings_ai_key_hide else R.string.settings_ai_key_show,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.settings_ai_key_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.alert_save)) }
        },
        dismissButton = {
            if (initial.isNotEmpty()) {
                TextButton(onClick = { onSave("") }) { Text(stringResource(R.string.settings_ai_key_remove)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) }
            }
        },
    )
}
