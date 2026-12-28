package io.github.linnnnnn42.tagtunesa.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.PluginFailure
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager
import io.github.linnnnnn42.tagtunesa.plugins.PluginOffer
import io.github.linnnnnn42.tagtunesa.plugins.PluginProblem
import io.github.linnnnnn42.tagtunesa.plugins.PluginResult
import io.github.linnnnnn42.tagtunesa.plugins.PluginWork
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog

/** What the work on the plugins asks of the user, and how it went. For all of the plugins' pages. */
@Composable
internal fun PluginDialogs(plugins: PluginManager) {
    val context = LocalContext.current
    when (val work = plugins.work.collectAsStateWithLifecycle().value) {
        is PluginWork.ConfirmPlugin -> ConfirmPluginDialog(work, onConfirm = plugins::confirm, onDismiss = plugins::dismiss)
        is PluginWork.ConfirmSource -> AlertDialog(
            onDismissRequest = plugins::dismiss,
            icon = { Icon(Icons.Rounded.RssFeed, contentDescription = null) },
            title = { Text(stringResource(R.string.plugins_source_found_title)) },
            text = { Text(pluralStringResource(R.plurals.plugins_source_found_text, work.count, work.count)) },
            confirmButton = { TextButton(onClick = plugins::confirm) { Text(stringResource(R.string.plugins_source_found_confirm)) } },
            dismissButton = { TextButton(onClick = plugins::dismiss) { Text(stringResource(R.string.alert_cancel)) } },
        )
        is PluginWork.ChooseOffers -> OffersDialog(work, onInstall = plugins::install, onDismiss = plugins::dismiss)
        is PluginWork.Done -> when (val result = work.result) {
            is PluginResult.Added, is PluginResult.SourceAdded -> {
                val text = when (result) {
                    is PluginResult.Added ->
                        stringResource(if (result.isReplaced) R.string.plugins_replaced else R.string.plugins_added, result.platform)
                    else -> stringResource(R.string.plugins_source_added)
                }
                LaunchedEffect(work) {
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                    plugins.dismiss()
                }
            }
            is PluginResult.Failed -> ResultDialog(
                title = stringResource(R.string.plugins_failed_title),
                isGood = false,
                lines = listOf(failureText(result.problem)),
                onDismiss = plugins::dismiss,
            )
            is PluginResult.Summary -> ResultDialog(
                title = stringResource(if (result.problems.isEmpty()) R.string.plugins_summary_title else R.string.plugins_summary_problems_title),
                isGood = result.problems.isEmpty(),
                lines = summaryLines(result),
                onDismiss = plugins::dismiss,
            )
        }
        PluginWork.Idle, is PluginWork.Running -> Unit
    }
}

/** What plugins are, before the first one or the first source is added. */
@Composable
internal fun PluginNoteDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        icon = Icons.Rounded.Extension,
        title = stringResource(R.string.plugins_note_title),
        text = stringResource(R.string.plugins_note),
        confirmLabel = stringResource(R.string.plugins_note_accept),
        onConfirm = onAccept,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ConfirmPluginDialog(work: PluginWork.ConfirmPlugin, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val info = work.info
    val replaced = work.replaced
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Extension, contentDescription = null) },
        title = { Text(stringResource(if (replaced != null) R.string.plugins_replace_title else R.string.plugins_confirm_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column {
                    Text(info.platform, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(versionLine(info.version, info.author))
                }
                Text(
                    work.link ?: stringResource(R.string.plugins_confirm_from_file),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (replaced != null) {
                    Text(stringResource(R.string.plugins_replace_text, info.platform, replaced.info.version, info.version))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(if (replaced != null) R.string.plugins_replace_confirm else R.string.plugins_confirm_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** The plugins a sync found, to tick. Installing none of them counts as leaving them out. */
@Composable
private fun OffersDialog(work: PluginWork.ChooseOffers, onInstall: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val offers = work.offers
    // By their places in the list: dozens of addresses are much to save.
    // With the sync they belong to, as what was saved may be of one before the app was started again.
    var saved by rememberSaveable { mutableStateOf<Pair<String, Set<Int>>?>(null) }
    val ticked = saved?.takeIf { it.first == work.id }?.second
        ?: remember(work.id) { offers.indices.filter { offers[it].isTicked }.toSet() }
    val tick: (Set<Int>) -> Unit = { saved = work.id to it }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Checklist, contentDescription = null) },
        title = { Text(stringResource(R.string.plugins_offers_title)) },
        text = {
            Column {
                if (work.problems.isNotEmpty()) {
                    Text(
                        stringResource(
                            R.string.plugins_offers_problems,
                            work.problems.map { it.name }.joinToString(stringResource(R.string.list_separator)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val isAll = ticked.size == offers.size
                TextButton(onClick = { tick(if (isAll) emptySet() else offers.indices.toSet()) }, Modifier.align(Alignment.End)) {
                    Text(stringResource(if (isAll) R.string.plugins_offers_nothing else R.string.plugins_offers_all))
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    itemsIndexed(offers) { index, offer ->
                        OfferRow(offer, isTicked = index in ticked) { tick(if (it) ticked + index else ticked - index) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onInstall(ticked.mapNotNullTo(HashSet()) { offers.getOrNull(it)?.listed?.url }) }) {
                Text(
                    if (ticked.isEmpty()) {
                        stringResource(R.string.plugins_offers_skip)
                    } else {
                        stringResource(R.string.plugins_offers_confirm, ticked.size)
                    },
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

@Composable
private fun OfferRow(offer: PluginOffer, isTicked: Boolean, onTick: (Boolean) -> Unit) {
    val listed = offer.listed
    val installed = offer.installed
    val version = listed.version
    val what = when {
        installed != null && offer.isReplacing ->
            stringResource(R.string.plugins_offer_replace, installed.platform, installed.info.version, version.orEmpty())
        installed != null -> stringResource(R.string.plugins_offer_update, installed.info.version, version.orEmpty())
        version != null -> stringResource(R.string.plugins_offer_new_version, version)
        else -> stringResource(R.string.plugins_offer_new)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isTicked, role = Role.Checkbox, onValueChange = onTick)
            .padding(vertical = 8.dp),
    ) {
        Checkbox(checked = isTicked, onCheckedChange = null)
        Column {
            Text(
                installed?.platform ?: listed.name,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$what · ${offer.source}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ResultDialog(title: String, isGood: Boolean, lines: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (isGood) Icons.Rounded.CheckCircle else Icons.Rounded.Error, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lines.forEach { Text(it) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_close)) } },
    )
}

@Composable
private fun summaryLines(summary: PluginResult.Summary): List<String> {
    val separator = stringResource(R.string.list_separator)
    return buildList {
        if (summary.added.isNotEmpty()) add(stringResource(R.string.plugins_summary_added, summary.added.joinToString(separator)))
        if (summary.updated.isNotEmpty()) add(stringResource(R.string.plugins_summary_updated, summary.updated.joinToString(separator)))
        if (summary.kept.isNotEmpty()) add(stringResource(R.string.plugins_summary_kept, summary.kept.joinToString(separator)))
        if (isEmpty() && summary.problems.isEmpty()) {
            add(stringResource(R.string.plugins_summary_nothing))
        } else if (summary.upToDate > 0) {
            add(pluralStringResource(R.plurals.plugins_summary_up_to_date, summary.upToDate, summary.upToDate))
        }
        if (summary.withoutLink.isNotEmpty()) {
            add(stringResource(R.string.plugins_summary_without_link, summary.withoutLink.joinToString(separator)))
        }
        summary.problems.forEach { add(stringResource(R.string.plugins_summary_problem, it.name, failureText(it))) }
    }
}

/** What went wrong, and what can be done if there is something. */
@Composable
private fun failureText(problem: PluginProblem): String {
    val status = problem.status ?: 0
    return when (problem.failure) {
        PluginFailure.ServerError ->
            stringResource(if (status == 404 || status == 410) R.string.plugins_failure_not_found else R.string.plugins_failure_server, status)
        PluginFailure.BadLink -> stringResource(R.string.plugins_failure_link)
        PluginFailure.NeedsHttp -> stringResource(R.string.plugins_failure_needs_http)
        PluginFailure.NoConnection -> stringResource(R.string.plugins_failure_connection)
        PluginFailure.TimedOut -> stringResource(R.string.plugins_failure_time)
        PluginFailure.LocalAddress -> stringResource(R.string.plugins_failure_local)
        PluginFailure.TooLarge -> stringResource(R.string.plugins_failure_large)
        PluginFailure.WebPage -> stringResource(R.string.plugins_failure_page)
        PluginFailure.NotPlugin -> stringResource(R.string.plugins_failure_not_plugin)
        PluginFailure.NotList -> stringResource(R.string.plugins_failure_not_list)
        PluginFailure.OtherPlatform -> stringResource(R.string.plugins_failure_other)
        PluginFailure.NoLink -> stringResource(R.string.plugins_failure_no_link)
        PluginFailure.KnownSource -> stringResource(R.string.plugins_failure_known_source)
        PluginFailure.Unreadable -> stringResource(R.string.plugins_failure_unreadable)
        PluginFailure.EngineFailed -> stringResource(R.string.plugins_failure_engine)
        PluginFailure.NotSaved -> stringResource(R.string.plugins_failure_save)
        PluginFailure.Unforeseen -> stringResource(R.string.plugins_failure_unforeseen)
    }
}

/** Shows that something can't be used now. */
internal fun Modifier.dimmedUnless(enabled: Boolean): Modifier = if (enabled) this else alpha(0.5f)
