package io.github.linnnnnn42.tagtunesa.ui.components

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewLabel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.domain.TagNameError

/**
 * Dialog that creates a tag. With [allowGroup] the user can make it a group tag right away;
 * [note] explains what happens after creation (e.g. that it is added to a song).
 *
 * [onCreate] reports the result through its callback: the dialog closes on success and shows the
 * error otherwise.
 */
@Composable
fun NewTagDialog(
    allowGroup: Boolean,
    onCreate: (name: String, isGroup: Boolean, onResult: (TagResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
) {
    val resources = LocalResources.current
    var name by rememberSaveable { mutableStateOf("") }
    var isGroup by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val submit = {
        onCreate(name, allowGroup && isGroup) { result ->
            val message = result.errorMessage(resources)
            if (message == null) onDismiss() else error = message
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.NewLabel, contentDescription = null) },
        title = { Text(stringResource(R.string.tags_new_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    placeholder = { Text(stringResource(R.string.tags_input_placeholder)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                if (allowGroup) {
                    Row(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .toggleable(value = isGroup, role = Role.Switch, onValueChange = { isGroup = it })
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.tags_group_switch), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.tags_group_switch_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = isGroup, onCheckedChange = null)
                    }
                }
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = submit) { Text(stringResource(R.string.tags_create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** The message to show for a failed tag change, or null when it succeeded. */
fun TagResult.errorMessage(resources: Resources): String? = when (this) {
    TagResult.Ok -> null
    is TagResult.Invalid -> error.message(resources)
    is TagResult.Failed -> resources.getString(R.string.tags_error_fail_add)
}

fun TagNameError.message(resources: Resources): String = when (this) {
    TagNameError.Empty -> resources.getString(R.string.tags_error_empty)
    TagNameError.ContainsEmoji -> resources.getString(R.string.tags_error_emoji)
    TagNameError.AlreadyExists -> resources.getString(R.string.tags_error_exists)
    is TagNameError.TooLong -> resources.getString(R.string.tags_error_too_long, limit)
}
