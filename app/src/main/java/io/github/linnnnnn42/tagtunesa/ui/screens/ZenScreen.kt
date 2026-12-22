package io.github.linnnnnn42.tagtunesa.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ZenActions(
    val onBack: () -> Unit,
    val onUpdate: ((ZenConfig) -> ZenConfig) -> Unit,
    val onStart: () -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onSkip: () -> Unit,
    val onEnd: () -> Unit,
    val onStyle: (ZenStyle) -> Unit,
    val onClock: (ZenClockMode) -> Unit,
)

/**
 * Zen mode's page: the setup until a session starts, then the session, calm and plain. Leaving
 * the page leaves the session running; the page shows it again when opened.
 */
@Composable
fun ZenScreen(
    config: ZenConfig?,
    state: ZenState?,
    /** How the running page looks; null until it is loaded. */
    display: ZenDisplay?,
    presets: List<PresetCard>,
    song: Song?,
    isPlaying: Boolean,
    /** The full player shows over the page: what only moves for the eye can rest. */
    covered: Boolean,
    actions: ZenActions,
) {
    BackHandler(onBack = actions.onBack)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = actions.onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                }
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.zen_title), style = MaterialTheme.typography.titleLarge)
            }
            // Keyed on whether a session runs: the session fading out keeps its last state.
            AnimatedContent(
                targetState = state,
                contentKey = { it != null },
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(300)) },
                modifier = Modifier.weight(1f),
                label = "zen page",
            ) { shown ->
                if (shown != null) ZenRunning(shown, display, song, isPlaying, covered, actions) else ZenSetupPage(config, presets, actions)
            }
        }
    }
}

@Composable
private fun ZenSetupPage(config: ZenConfig?, presets: List<PresetCard>, actions: ZenActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { ZenBellPreview(ZenBellPlayer(context), scope) }
    // The session's notification needs the permission on Android 13+; it starts either way.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        actions.onStart()
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (config != null) {
                ZenSetup(
                    config = config,
                    presets = presets,
                    preview = preview,
                    onUpdate = actions.onUpdate,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(top = 4.dp, bottom = 16.dp),
                )
            }
        }
        Button(
            onClick = {
                preview.stop()
                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsPermission) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else actions.onStart()
            },
            enabled = config != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(56.dp),
        ) {
            Icon(Icons.Rounded.SelfImprovement, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.zen_start), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Plays a bell from the setup page, one at a time, to hear it before picking it. */
@Stable
internal class ZenBellPreview(private val player: ZenBellPlayer, private val scope: CoroutineScope) {
    /** The bell ringing now, if any. */
    var ringing by mutableStateOf<ZenBellKind?>(null)
        private set
    private var job: Job? = null

    fun ring(kind: ZenBellKind, bell: ZenBell) {
        job?.cancel()
        ringing = kind
        lateinit var self: Job
        self = scope.launch {
            try {
                player.ring(kind, bell.copy(enabled = true))
            } finally {
                if (job === self) ringing = null
            }
        }
        job = self
    }

    fun stop() {
        job?.cancel()
        job = null
        ringing = null
    }
}
