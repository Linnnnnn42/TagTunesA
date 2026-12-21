package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.linnnnnn42.tagtunesa.R

private const val REPO_URL = "https://github.com/Linnnnnn42/TagTunesA"
private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
private const val COPYRIGHT = "Copyright (C) 2025-2026 Linnnnnn42"

/** An open source library the app is built on. */
private class Library(val name: String, val license: String, val url: String)

// Kept in step with the Acknowledgements in the READMEs.
private val libraries = listOf(
    Library("Media3", "Apache-2.0", "https://developer.android.com/media/media3"),
    Library("jaudiotagger", "LGPL-2.1-or-later", "https://bitbucket.org/ijabz/jaudiotagger"),
    Library("Coil", "Apache-2.0", "https://coil-kt.github.io/coil/"),
    Library("Jetpack Compose, Room, DataStore, Palette & AndroidX", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
    Library("MaterialKolor Material Color Utilities", "MIT", "https://github.com/jordond/materialkolor"),
    Library("kotlinx.coroutines", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    Library("Noto Sans CJK (subset as TagiFace)", "OFL-1.1", "https://github.com/notofonts/noto-cjk"),
    Library("Source Han Serif (subset as TagiXiaohan)", "OFL-1.1", "https://github.com/adobe-fonts/source-han-serif"),
)

private fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}

/**
 * The "About" section of the settings: the app and its version, where its source is, its
 * license (GPL notices, as the GPL asks of an interactive program) and the libraries it uses.
 */
@Composable
internal fun AboutSection(onReset: () -> Unit) {
    val context = LocalContext.current
    var showLicense by remember { mutableStateOf(false) }
    var showLibraries by remember { mutableStateOf(false) }

    SettingsSection(stringResource(R.string.settings_about)) {
        val version = remember {
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
                .getOrNull().orEmpty()
        }
        SettingsRow(
            icon = Icons.Rounded.Info,
            title = stringResource(R.string.app_name),
            subtitle = stringResource(R.string.settings_version, version),
        )
        SettingsRow(
            icon = Icons.Rounded.Code,
            title = stringResource(R.string.about_source_code),
            subtitle = REPO_URL.removePrefix("https://"),
            modifier = Modifier.clickable { context.openUrl(REPO_URL) },
        )
        SettingsRow(
            icon = Icons.Rounded.Gavel,
            title = stringResource(R.string.about_license),
            subtitle = stringResource(R.string.about_license_desc),
            modifier = Modifier.clickable { showLicense = true },
        )
        SettingsRow(
            icon = Icons.AutoMirrored.Rounded.LibraryBooks,
            title = stringResource(R.string.about_libraries),
            subtitle = stringResource(R.string.about_libraries_desc),
            modifier = Modifier.clickable { showLibraries = true },
        )
        SettingsRow(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.settings_reset),
            subtitle = stringResource(R.string.settings_reset_desc),
            modifier = Modifier.clickable(onClick = onReset),
        )
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            icon = { Icon(Icons.Rounded.Gavel, contentDescription = null) },
            title = { Text(stringResource(R.string.about_license)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(COPYRIGHT, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.about_license_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { context.openUrl(LICENSE_URL) }) {
                    Text(stringResource(R.string.about_license_full_text))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLicense = false }) { Text(stringResource(R.string.alert_close)) }
            },
        )
    }

    if (showLibraries) {
        AlertDialog(
            onDismissRequest = { showLibraries = false },
            icon = { Icon(Icons.AutoMirrored.Rounded.LibraryBooks, contentDescription = null) },
            title = { Text(stringResource(R.string.about_libraries)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    libraries.forEach { library ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { context.openUrl(library.url) }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(library.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                library.license,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLibraries = false }) { Text(stringResource(R.string.alert_close)) }
            },
        )
    }
}
