package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.github.linnnnnn42.tagtunesa.data.TagiStyle
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.NewLabel
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment

/** Callbacks of the AI part of the settings page. */
class AiSettingsActions(
    val onApiKey: (String) -> Unit,
    val onModel: (AiModel) -> Unit,
    val onSpeed: (AiSpeed) -> Unit,
    val onTagiStyle: (TagiStyle) -> Unit,
    val onAutoSuggest: (Boolean) -> Unit,
    val onAutoSuggestUntaggedOnly: (Boolean) -> Unit,
    val onToggleSongField: (AiField) -> Unit,
    val onToggleLibraryField: (AiField) -> Unit,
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

@Composable
fun AiSettingsSection(ai: AiSettings, actions: AiSettingsActions) {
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

    SettingsSection(stringResource(R.string.settings_ai)) {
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

        SubHeader(stringResource(R.string.settings_ai_speed))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(AiSpeed.Fast, R.string.ai_speed_fast to R.string.ai_speed_fast_desc, Icons.Rounded.Speed),
                Triple(AiSpeed.Balanced, R.string.ai_speed_balanced to R.string.ai_speed_balanced_desc, Icons.Rounded.Balance),
                Triple(AiSpeed.Thorough, R.string.ai_speed_thorough to R.string.ai_speed_thorough_desc, Icons.Rounded.Psychology),
            ).forEach { (speed, text, icon) ->
                SettingsRow(
                    icon = icon,
                    title = stringResource(text.first),
                    subtitle = stringResource(text.second),
                    modifier = Modifier.selectable(
                        selected = ai.speed == speed,
                        role = Role.RadioButton,
                        onClick = { actions.onSpeed(speed) },
                    ),
                    trailing = { RadioButton(selected = ai.speed == speed, onClick = null) },
                )
            }
        }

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
        Note(stringResource(R.string.settings_ai_privacy))

        SubHeader(stringResource(R.string.settings_ai_tagi))
        TagiStylePicker(ai.tagiStyle, actions.onTagiStyle)
    }
}

/** The mascot's looks side by side, each one alive, so the choice is easy to see. */
@Composable
private fun TagiStylePicker(selected: TagiStyle, onSelect: (TagiStyle) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            TagiStyle.Smooth to R.string.tagi_style_smooth,
            TagiStyle.Stepped to R.string.tagi_style_stepped,
            TagiStyle.Kaomoji to R.string.tagi_style_kaomoji,
        ).forEach { (style, label) ->
            val chosen = style == selected
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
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
                    Tagi(TagiMood.Thinking, size = 24.dp, style = style)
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
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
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
