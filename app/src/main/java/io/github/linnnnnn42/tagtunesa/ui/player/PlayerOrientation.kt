package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/** How long to wait for the screen to turn upright before going on anyway. */
private const val TURN_TIMEOUT_MS = 1_500L

/**
 * Gets the screen upright before what would show the app under the player, such as closing it:
 * only the player turns sideways, so the rest of the app is never seen sideways.
 */
internal class Upright {
    internal var landscape = false
    internal var pending by mutableStateOf<(() -> Unit)?>(null)

    /** Runs [action] once the screen is upright: at once when it is, else after it has turned. */
    fun then(action: () -> Unit) {
        if (landscape) pending = action else action()
    }
}

/**
 * Lets the screen turn with the phone while the player is [open] (the user's rotation lock still
 * holds), and keeps the rest of the app upright. Sideways, the system bars are hidden for the room
 * (a swipe from the edge shows them for a moment).
 */
@Composable
internal fun rememberPlayerOrientation(open: Boolean): Upright {
    val activity = LocalActivity.current
    val view = LocalView.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val upright = remember { Upright() }
    val mayTurn = open && upright.pending == null
    SideEffect {
        upright.landscape = landscape
        val wanted = if (mayTurn) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        if (activity != null && activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
    }
    // Runs the waiting action once the screen is upright; screens that don't turn (split screen,
    // some large screens) get it after a moment all the same.
    LaunchedEffect(upright.pending, landscape) {
        val action = upright.pending ?: return@LaunchedEffect
        if (landscape) delay(TURN_TIMEOUT_MS)
        upright.pending = null
        action()
    }
    val immersive = open && landscape
    DisposableEffect(immersive) {
        val window = activity?.window
        if (!immersive || window == null) return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
    return upright
}
