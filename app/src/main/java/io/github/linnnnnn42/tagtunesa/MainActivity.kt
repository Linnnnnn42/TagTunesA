package io.github.linnnnnn42.tagtunesa

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.ui.AppRoot
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import io.github.linnnnnn42.tagtunesa.ui.components.LocalTagiStyle
import io.github.linnnnnn42.tagtunesa.data.TagiStyle
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {
    private val container get() = (application as TagTunesApp).container

    /** Emits when the media notification is tapped, to open the full player. */
    private val openPlayerRequests = Channel<Unit>(Channel.CONFLATED)

    /** Emits when Zen mode's notification is tapped, to open the Zen page. */
    private val openZenRequests = Channel<Unit>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system splash hands over at once to the same logo in Compose (StartupSplash).
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val dark = when (settings?.themeMode) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                else -> isSystemInDarkTheme()
            }
            TagTunesTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalTagiStyle provides (settings?.ai?.tagiStyle ?: TagiStyle()),
                ) {
                    AppRoot(container, openPlayerRequests.receiveAsFlow(), openZenRequests.receiveAsFlow())
                }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    override fun onStop() {
        container.player.disconnect()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN_PLAYER -> openPlayerRequests.trySend(Unit)
            ACTION_OPEN_ZEN -> openZenRequests.trySend(Unit)
        }
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "io.github.linnnnnn42.tagtunesa.OPEN_PLAYER"
        const val ACTION_OPEN_ZEN = "io.github.linnnnnn42.tagtunesa.OPEN_ZEN"
    }
}
