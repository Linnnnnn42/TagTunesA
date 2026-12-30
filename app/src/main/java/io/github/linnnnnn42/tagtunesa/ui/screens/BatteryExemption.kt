package io.github.linnnnnn42.tagtunesa.ui.screens

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.linnnnnn42.tagtunesa.R

/**
 * Whether the system leaves the app out of its battery optimization, and the way to change that. Only
 * the system knows and decides: nothing is kept in the app's settings, and it is no switch, as an app
 * can ask to be left out but can't take that back.
 */
@Composable
internal fun BatteryExemptionRow() {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(context.isBatteryExempt()) }
    // The system's dialog and its list both pause the app, so this also sees what was chosen there.
    LifecycleResumeEffect(context) {
        exempt = context.isBatteryExempt()
        onPauseOrDispose { }
    }
    SettingsRow(
        icon = Icons.Rounded.BatteryFull,
        title = stringResource(R.string.settings_battery),
        subtitle = stringResource(if (exempt) R.string.settings_battery_on else R.string.settings_battery_desc),
        modifier = Modifier.clickable { context.openFirst(batteryScreens(context.packageName, exempt)) },
    )
}

private fun Context.isBatteryExempt(): Boolean =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** The system's screens to change it on, the best one first: some systems lack one or the other. */
// BatteryLife: Google Play restricts asking for this. TagTunes isn't on it, is a player that goes on in
// the background, and asks only when this row in the settings is tapped.
@SuppressLint("BatteryLife")
internal fun batteryScreens(packageName: String, exempt: Boolean): List<Intent> {
    val app = Uri.fromParts("package", packageName, null)
    return listOfNotNull(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app).takeUnless { exempt },
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app),
    )
}

/** Opens the first of [screens] that the system has and lets the app open; without any, nothing happens. */
internal fun Context.openFirst(screens: List<Intent>) {
    for (screen in screens) {
        try {
            startActivity(screen)
            return
        } catch (e: ActivityNotFoundException) {
            Log.w("BatteryExemption", "No screen for ${screen.action}", e)
        } catch (e: SecurityException) {
            Log.w("BatteryExemption", "Not allowed to open ${screen.action}", e)
        }
    }
}
