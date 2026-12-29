package io.github.linnnnnn42.tagtunesa.ui.screens

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassDisabled
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.backup.BackupData
import io.github.linnnnnn42.tagtunesa.data.backup.BackupReadResult
import io.github.linnnnnn42.tagtunesa.data.backup.BackupResult
import io.github.linnnnnn42.tagtunesa.data.backup.BackupSection
import io.github.linnnnnn42.tagtunesa.data.backup.BackupState
import io.github.linnnnnn42.tagtunesa.data.backup.Backups
import io.github.linnnnnn42.tagtunesa.data.backup.PluginPreview
import io.github.linnnnnn42.tagtunesa.data.backup.RestoreReport
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import java.time.LocalDate

private val BackupSection.title: Int
    get() = when (this) {
        BackupSection.Tags -> R.string.backup_tags
        BackupSection.Presets -> R.string.backup_presets
        BackupSection.Plays -> R.string.backup_plays
        BackupSection.Comments -> R.string.backup_comments
        BackupSection.Matches -> R.string.backup_matches
        BackupSection.Playlists -> R.string.backup_playlists
        BackupSection.Settings -> R.string.backup_settings
        BackupSection.Plugins -> R.string.backup_plugins
    }

private val BackupSection.description: Int
    get() = when (this) {
        BackupSection.Tags -> R.string.backup_tags_desc
        BackupSection.Presets -> R.string.backup_presets_desc
        BackupSection.Plays -> R.string.backup_plays_desc
        BackupSection.Comments -> R.string.backup_comments_desc
        BackupSection.Matches -> R.string.backup_matches_desc
        BackupSection.Playlists -> R.string.backup_playlists_desc
        BackupSection.Settings -> R.string.backup_settings_desc
        BackupSection.Plugins -> R.string.backup_plugins_desc
    }

private val BackupSection.icon: ImageVector
    get() = when (this) {
        BackupSection.Tags -> Icons.Rounded.Sell
        BackupSection.Presets -> Icons.AutoMirrored.Rounded.QueueMusic
        BackupSection.Plays -> Icons.Rounded.History
        BackupSection.Comments -> Icons.AutoMirrored.Rounded.Comment
        BackupSection.Matches -> Icons.Rounded.TravelExplore
        BackupSection.Playlists -> PlaylistsIcon
        BackupSection.Settings -> Icons.Rounded.Tune
        BackupSection.Plugins -> Icons.Rounded.Extension
    }

private fun Set<BackupSection>.with(section: BackupSection, ticked: Boolean): Set<BackupSection> =
    if (ticked) this + section else this - section

/** Saves the app's own data to a file, and puts it back from one. */
@Composable
fun BackupPage(
    state: BackupState,
    /** How many songs of a restored backup weren't found for sure yet, null until that is known. */
    waitingSongs: Int?,
    scanning: Boolean,
    backups: Backups,
) {
    val context = LocalContext.current
    val idle = state == BackupState.Idle
    var sections by rememberSaveable { mutableStateOf(BackupSection.entries.toSet()) }
    var confirmForget by rememberSaveable { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backups.export(uri, sections)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backups.open(uri)
    }

    Text(
        stringResource(R.string.backup_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )

    SettingsSection(stringResource(R.string.backup_export_section)) {
        BackupSection.entries.forEach { section ->
            val ticked = section in sections
            SettingsRow(
                icon = section.icon,
                title = stringResource(section.title),
                subtitle = stringResource(section.description),
                modifier = Modifier.toggleable(value = ticked, enabled = idle, role = Role.Checkbox) {
                    sections = sections.with(section, it)
                },
                trailing = { Checkbox(checked = ticked, onCheckedChange = null, enabled = idle) },
            )
        }
        SettingsRow(
            icon = Icons.Rounded.SaveAlt,
            title = stringResource(R.string.backup_export),
            subtitle = stringResource(if (sections.isEmpty()) R.string.backup_export_none else R.string.backup_export_desc),
            modifier = Modifier.clickable(enabled = idle && sections.isNotEmpty()) {
                exporter.launch("tagtunes-backup-${LocalDate.now()}.json")
            },
        )
        if (state == BackupState.Exporting) Progress(stringResource(R.string.backup_exporting))
        Note(stringResource(R.string.backup_left_out))
    }

    SettingsSection(stringResource(R.string.backup_restore_section)) {
        SettingsRow(
            icon = Icons.Rounded.FileOpen,
            title = stringResource(R.string.backup_open),
            subtitle = stringResource(R.string.backup_open_desc),
            // Of any type: file managers and chat apps don't agree on what a .json file is.
            modifier = Modifier.clickable(enabled = idle) { importer.launch(arrayOf("*/*")) },
        )
        when (state) {
            BackupState.Reading -> Progress(stringResource(R.string.backup_reading))
            BackupState.Restoring ->
                Progress(stringResource(if (scanning) R.string.backup_restoring_after_scan else R.string.backup_restoring))
            else -> Unit
        }
        if (waitingSongs != null && waitingSongs > 0) {
            SettingsRow(
                icon = Icons.Rounded.HourglassTop,
                title = pluralStringResource(R.plurals.backup_still_waiting, waitingSongs, waitingSongs),
                subtitle = pluralStringResource(R.plurals.backup_still_waiting_desc, waitingSongs),
                modifier = Modifier.clickable(enabled = idle && !scanning) { confirmForget = true },
            )
        }
    }

    // A scan may find the last of them while the question is open.
    LaunchedEffect(waitingSongs) {
        if (waitingSongs == 0) confirmForget = false
    }
    if (confirmForget && waitingSongs != null && waitingSongs > 0) {
        ConfirmDialog(
            icon = Icons.Rounded.HourglassDisabled,
            title = pluralStringResource(R.plurals.backup_forget_title, waitingSongs, waitingSongs),
            text = pluralStringResource(R.plurals.backup_forget_text, waitingSongs),
            confirmLabel = stringResource(R.string.backup_forget_confirm),
            onConfirm = backups::forgetWaiting,
            onDismiss = { confirmForget = false },
            destructive = true,
        )
    }

    when (state) {
        is BackupState.Preview -> PreviewDialog(state.data, state.plugins, onRestore = backups::restore, onDismiss = backups::dismiss)
        is BackupState.Done -> {
            if (state.result == BackupResult.Exported) {
                LaunchedEffect(state) {
                    Toast.makeText(context, R.string.backup_exported, Toast.LENGTH_SHORT).show()
                    backups.dismiss()
                }
            } else {
                ResultDialog(state.result, onDismiss = backups::dismiss)
            }
        }
        else -> Unit
    }
}

@Composable
private fun Progress(text: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** When the backup was made and what is in it, to choose what to restore. */
@Composable
private fun PreviewDialog(
    data: BackupData,
    plugins: List<PluginPreview>,
    onRestore: (Set<BackupSection>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var ticked by rememberSaveable(data.createdAt) { mutableStateOf(data.sections) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SettingsBackupRestore, contentDescription = null) },
        title = { Text(stringResource(R.string.backup_preview_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val made = DateUtils.formatDateTime(
                    context,
                    data.createdAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
                )
                Text(stringResource(R.string.backup_made, made), Modifier.padding(bottom = 4.dp))
                data.sections.sorted().forEach { section ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = section in ticked, role = Role.Checkbox) { ticked = ticked.with(section, it) }
                            .padding(vertical = 8.dp),
                    ) {
                        Checkbox(checked = section in ticked, onCheckedChange = null)
                        Column {
                            Text(stringResource(section.title), color = MaterialTheme.colorScheme.onSurface)
                            Text(sectionContent(section, data), style = MaterialTheme.typography.bodySmall)
                            if (section == BackupSection.Plugins) {
                                pluginLines(plugins).forEach {
                                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Text(stringResource(R.string.backup_preview_note), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
                // These may be the first plugins here.
                if (BackupSection.Plugins in ticked) {
                    Text(stringResource(R.string.plugins_note), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRestore(ticked) }, enabled = ticked.isNotEmpty()) { Text(stringResource(R.string.backup_restore_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

@Composable
private fun sectionContent(section: BackupSection, data: BackupData): String = when (section) {
    BackupSection.Tags -> stringResource(R.string.backup_content_tags, data.tags.orEmpty().size, data.taggedSongCount)
    BackupSection.Presets -> data.presets.orEmpty().size.let { pluralStringResource(R.plurals.backup_content_presets, it, it) }
    BackupSection.Plays -> data.plays.orEmpty().size.let { pluralStringResource(R.plurals.backup_content_plays, it, it) }
    BackupSection.Comments -> data.comments.orEmpty().size.let { pluralStringResource(R.plurals.backup_content_comments, it, it) }
    BackupSection.Matches -> data.matches.orEmpty().size.let { pluralStringResource(R.plurals.backup_content_matches, it, it) }
    BackupSection.Playlists -> data.playlists.orEmpty().size.let { pluralStringResource(R.plurals.backup_content_playlists, it, it) }
    BackupSection.Settings -> stringResource(R.string.backup_content_settings)
    BackupSection.Plugins ->
        stringResource(R.string.backup_content_plugins, data.plugins?.plugins.orEmpty().size, data.plugins?.sources.orEmpty().size)
}

/** Which plugins are new, replace one that is here, or don't as that is no older. */
@Composable
private fun pluginLines(plugins: List<PluginPreview>): List<String> {
    val (taken, kept) = plugins.partition { it.isTaken }
    val (new, replacing) = taken.partition { it.installed == null }
    return buildList {
        if (new.isNotEmpty()) add(stringResource(R.string.backup_plugins_new, someOf(new.map { "${it.platform} ${it.version}" })))
        if (replacing.isNotEmpty()) {
            val changes = replacing.map { stringResource(R.string.backup_plugins_change, it.platform, it.installed.orEmpty(), it.version) }
            add(stringResource(R.string.backup_plugins_replacing, someOf(changes)))
        }
        if (kept.isNotEmpty()) add(stringResource(R.string.backup_plugins_kept, someOf(kept.map { "${it.platform} ${it.installed}" })))
    }
}

@Composable
private fun ResultDialog(result: BackupResult, onDismiss: () -> Unit) {
    val restored = result as? BackupResult.Restored
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (restored != null) Icons.Rounded.CheckCircle else Icons.Rounded.Error, contentDescription = null) },
        title = {
            Text(
                stringResource(
                    when (result) {
                        is BackupResult.Restored -> R.string.backup_restored
                        BackupResult.Exported, BackupResult.ExportFailed -> R.string.backup_export_failed
                        BackupResult.SongsBusy, BackupResult.RestoreFailed -> R.string.backup_restore_failed
                        BackupResult.Unreadable, is BackupResult.Refused -> R.string.backup_refused
                    },
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (restored != null) {
                    reportLines(restored.report).forEach { Text(it) }
                } else {
                    Text(
                        stringResource(
                            when (result) {
                                is BackupResult.Refused -> when (result.reason) {
                                    BackupReadResult.Newer -> R.string.backup_refused_newer
                                    BackupReadResult.Damaged -> R.string.backup_refused_damaged
                                    else -> R.string.backup_refused_other
                                }
                                BackupResult.Unreadable -> R.string.backup_refused_unreadable
                                BackupResult.SongsBusy -> R.string.backup_songs_busy
                                BackupResult.RestoreFailed -> R.string.backup_restore_failed_desc
                                else -> R.string.backup_export_failed_desc
                            },
                        ),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_close)) } },
    )
}

/** How each section went, and under them what couldn't be done as in the backup. */
@Composable
private fun reportLines(report: RestoreReport): List<String> = buildList {
    report.tags?.let { tags ->
        add(stringResource(R.string.backup_result_tags, tags.added, tags.songs))
        if (tags.groups.isNotEmpty()) add(stringResource(R.string.backup_result_groups, names(tags.groups)))
        if (tags.circles > 0) add(pluralStringResource(R.plurals.backup_result_circles, tags.circles, tags.circles))
    }
    report.presets?.let { presets ->
        add(stringResource(R.string.backup_result_presets, presets.added))
        if (presets.different.isNotEmpty()) add(stringResource(R.string.backup_result_different, names(presets.different)))
        if (presets.incomplete.isNotEmpty()) add(stringResource(R.string.backup_result_incomplete, names(presets.incomplete)))
    }
    report.plays?.let { add(stringResource(R.string.backup_result_plays, it)) }
    report.comments?.let { add(stringResource(R.string.backup_result_comments, it)) }
    report.matches?.let { add(stringResource(R.string.backup_result_matches, it)) }
    report.playlists?.let { add(stringResource(R.string.backup_result_playlists, it)) }
    report.settings?.let { add(stringResource(if (it) R.string.backup_result_settings else R.string.backup_result_settings_failed)) }
    report.plugins?.let { plugins ->
        add(stringResource(R.string.backup_result_plugins, plugins.added.size, plugins.updated.size, plugins.sources))
        if (plugins.failed.isNotEmpty()) add(stringResource(R.string.backup_result_plugins_failed, names(plugins.failed)))
    }
    if (report.waitingSongs > 0) add(pluralStringResource(R.plurals.backup_waiting, report.waitingSongs, report.waitingSongs))
}

/** A few of [all], as there may be dozens. */
@Composable
private fun names(all: List<String>): String = someOf(all.map { stringResource(R.string.backup_name, it) })

@Composable
private fun someOf(all: List<String>): String {
    val shown = all.take(MAX_NAMES).joinToString(stringResource(R.string.list_separator))
    return if (all.size > MAX_NAMES) "$shown…" else shown
}

private const val MAX_NAMES = 8
