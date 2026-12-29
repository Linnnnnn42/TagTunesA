package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.ui.components.KeepBarsHidden

/** What can be done with the web page of a matched song. */
internal enum class PageAction(val icon: ImageVector, @param:StringRes val label: Int, @param:StringRes val confirmLabel: Int) {
    Open(Icons.Rounded.OpenInBrowser, R.string.match_page_open, R.string.match_page_open_confirm),
    Share(Icons.Rounded.Share, R.string.match_page_share, R.string.match_page_share_confirm),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageButtons(onAction: (PageAction) -> Unit) {
    Row {
        PageAction.entries.forEach { action ->
            val label = stringResource(action.label)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                IconButton(onClick = { onAction(action) }) {
                    Icon(action.icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** [start] and [end] at the two ends of a line, or of two if one is too short for both. */
@Composable
internal fun AtBothEnds(start: @Composable () -> Unit, end: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(contents = listOf({ Row { start() } }, { Row { end() } }), modifier = modifier.fillMaxWidth()) { (first, second), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val left = first.single().measure(loose)
        val right = second.single().measure(loose)
        val isOneLine = left.width + right.width <= constraints.maxWidth
        val height = if (isOneLine) maxOf(left.height, right.height) else left.height + right.height
        layout(constraints.maxWidth, height) {
            left.placeRelative(0, if (isOneLine) (height - left.height) / 2 else 0)
            right.placeRelative(constraints.maxWidth - right.width, if (isOneLine) (height - right.height) / 2 else left.height)
        }
    }
}

/** Opens the page at [link] in the browser, or hands it to an app of the user's choice with what the [song] is called. */
internal fun Context.goToPage(action: PageAction, link: String, song: String) {
    val intent = when (action) {
        PageAction.Open -> Intent(Intent.ACTION_VIEW, link.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        PageAction.Share ->
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$song\n$link".trim()), null)
    }
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.match_page_no_app, Toast.LENGTH_LONG).show()
    } catch (e: SecurityException) {
        // An app that says it opens such links, but doesn't let others start it.
        Log.w("SongPageActions", "The page can't be opened", e)
        Toast.makeText(this, R.string.match_page_no_app, Toast.LENGTH_LONG).show()
    }
}

/**
 * Asks for the link to a song on [platform], from which the app learns those of the others there. [onConfirm] gets
 * what was pasted, and gives what is wrong with it or null, when it closes the dialog. All of it scrolls: turned
 * sideways, there is hardly any room over the keyboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageLinkDialog(platform: String, action: PageAction, onConfirm: (String) -> Int?, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val confirm = { error = onConfirm(text) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        KeepBarsHidden()
        Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            ) {
                Icon(Icons.Rounded.AddLink, contentDescription = null, tint = AlertDialogDefaults.iconContentColor)
                Text(
                    stringResource(R.string.match_page_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.match_page_text, platform),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        // More than any text for sharing a song has.
                        text = it.take(MAX_PASTED)
                        error = null
                    },
                    label = { Text(stringResource(R.string.match_page_link)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(stringResource(it)) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) }
                    TextButton(onClick = confirm) { Text(stringResource(action.confirmLabel)) }
                }
            }
        }
    }
}

private const val MAX_PASTED = 10_000
