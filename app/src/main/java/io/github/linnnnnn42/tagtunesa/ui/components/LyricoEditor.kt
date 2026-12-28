package io.github.linnnnnn42.tagtunesa.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.linnnnnn42.tagtunesa.data.db.Song

/**
 * Lyrico's external edit screen, which edits a song's tags, lyrics and cover and writes them to
 * the file itself. See https://replica0110.github.io/Lyrico/guide/external-edit.html
 */
object Lyrico {
    const val ACTION_EDIT_TAG = "com.lonx.lyrico.action.EDIT_TAG"

    /** Release and debug builds; also declared in the manifest's `<queries>`. */
    val PACKAGES = listOf("com.lonx.lyrico", "com.lonx.lyrico.debug")

    fun installedPackage(context: Context): String? = PACKAGES.firstOrNull { pkg ->
        try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun editIntent(pkg: String, audio: Uri, write: Boolean): Intent = Intent(ACTION_EDIT_TAG).apply {
        setPackage(pkg)
        setDataAndType(audio, "audio/*")
        clipData = ClipData.newRawUri("audio", audio)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (write) addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
}

enum class LyricoError { NotInstalled, WriteDenied, Failed }

@Stable
class LyricoEditor internal constructor(
    /** Whether Lyrico is installed; checked again whenever the app comes back to the front. */
    val available: Boolean,
    private val onEdit: (Song) -> Unit,
) {
    /** Not [available], it only says so. */
    fun edit(song: Song) = onEdit(song)
}

/**
 * Opens songs in Lyrico. Lyrico needs write access to the file, which this app can only pass on
 * once it has it: from Android 11 the system is asked first (a one-tap dialog per song).
 * [onEdited] gets the song id after Lyrico saved, so the song can be read again.
 */
@Composable
fun rememberLyricoEditor(onEdited: (songId: Long) -> Unit, onError: (LyricoError) -> Unit): LyricoEditor {
    val context = LocalContext.current
    val currentOnEdited by rememberUpdatedState(onEdited)
    val currentOnError by rememberUpdatedState(onError)
    var pkg by remember { mutableStateOf(Lyrico.installedPackage(context)) }
    LifecycleResumeEffect(Unit) {
        pkg = Lyrico.installedPackage(context)
        onPauseOrDispose { }
    }
    // The song being edited; saved in case the app is recreated while Lyrico is open.
    var pendingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }

    val editLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingId
        pendingId = null
        pendingUri = null
        if (result.resultCode == Activity.RESULT_OK && id != null) currentOnEdited(id)
    }

    fun launch(uri: Uri, write: Boolean) {
        val target = pkg ?: Lyrico.installedPackage(context)
        if (target == null) {
            currentOnError(LyricoError.NotInstalled)
            return
        }
        try {
            editLauncher.launch(Lyrico.editIntent(target, uri, write))
        } catch (_: ActivityNotFoundException) {
            currentOnError(LyricoError.NotInstalled)
        } catch (e: SecurityException) {
            if (write) {
                // Couldn't pass write access on; let Lyrico try with read access only.
                Log.w("LyricoEditor", "Can't grant write access to $uri", e)
                launch(uri, write = false)
            } else {
                Log.e("LyricoEditor", "Can't open $uri in Lyrico", e)
                currentOnError(LyricoError.Failed)
            }
        }
    }

    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val uri = pendingUri?.toUri()
        when {
            uri == null -> Unit
            result.resultCode == Activity.RESULT_OK -> launch(uri, write = true)
            else -> {
                pendingId = null
                pendingUri = null
                currentOnError(LyricoError.WriteDenied)
            }
        }
    }

    return LyricoEditor(available = pkg != null) edit@{ song ->
        if (pkg == null) {
            // Before the system asks to allow writing to the file for nothing.
            currentOnError(LyricoError.NotInstalled)
            return@edit
        }
        val uri = song.uri.toUri()
        pendingId = song.id
        pendingUri = song.uri
        val canWrite = context.checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        if (canWrite || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            launch(uri, write = true)
        } else {
            try {
                val request = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                writeLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } catch (e: Exception) {
                Log.w("LyricoEditor", "Write request for $uri failed", e)
                launch(uri, write = false)
            }
        }
    }
}
