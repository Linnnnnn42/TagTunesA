package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the app sees of a running Zen session. */
data class ZenState(
    val phase: ZenPhase,
    /** The number of focus phases in all; null for no limit. */
    val rounds: Int?,
    val phaseMs: Long,
    /** The time left as of [atElapsed] (`SystemClock.elapsedRealtime`). */
    val remainingMs: Long,
    val atElapsed: Long,
    val paused: Boolean,
    /**
     * Between two phases (the music fading, the bell ringing): the phase being left shows, at 0,
     * until the next one begins; at the start, the first phase waits, full. The buttons wait.
     */
    val changing: Boolean,
    /** The session is ending: the last bell, then the music fades out. */
    val ending: Boolean,
    /**
     * This phase plays no music of its own: it is off, or its preset is missing or has no songs.
     * (The user may still play something in it.)
     */
    val silent: Boolean,
    /** The time spent in focus in the session so far, as of [atElapsed] (see `ZenSession.focusMs`). */
    val focusMs: Long = 0L,
    /** What comes after [phase]; null when the session ends with it. */
    val next: ZenPhaseKind? = null,
    /** Whether a bell rings when the session is ended early. */
    val endRings: Boolean = true,
) {
    /** The time left at [nowElapsed], counting down while running. */
    fun remainingAt(nowElapsed: Long): Long =
        if (paused || ending || changing) remainingMs
        else (remainingMs - (nowElapsed - atElapsed)).coerceAtLeast(0L)

    /** Whether the focus time grows now: in a focus phase that runs. */
    val focusCounting: Boolean
        get() = phase.kind == ZenPhaseKind.Focus && !paused && !ending && !changing

    /** The time spent in focus at [nowElapsed], growing while a focus phase runs, until it ends. */
    fun focusAt(nowElapsed: Long): Long =
        if (!focusCounting) focusMs
        else focusMs + (nowElapsed - atElapsed).coerceIn(0L, remainingMs)
}

/** A phase block's songs in play order, taken from its preset when the session starts. */
data class ZenPlaylist(val presetId: Long, val songs: List<Song>)

/** The music of a session: the songs of each phase block by its id; none for one that stays quiet. */
data class ZenMusic(private val playlists: Map<Long, ZenPlaylist>) {
    fun of(block: Long): ZenPlaylist? = playlists[block]?.takeIf { it.songs.isNotEmpty() }
}

internal data class ZenRequest(val flow: ZenFlow, val music: ZenMusic)

internal enum class ZenCommand { Pause, Resume, Skip, End }

/**
 * The app's side of Zen mode: starts a session in [ZenService], which runs it in the foreground
 * so it keeps time with the app in the background and the screen off, passes the buttons on to
 * it, and shows its [state] (null while no session runs). One per process.
 */
class ZenHub(context: Context, private val settings: SettingsRepository, private val scope: CoroutineScope) {
    private val context = context.applicationContext
    private val _state = MutableStateFlow<ZenState?>(null)
    val state: StateFlow<ZenState?> = _state.asStateFlow()

    private var pending: ZenRequest? = null
    private var engine: ZenEngine? = null

    /** Starts a session through [flow], unless one is running or there is nothing in it to focus on. */
    fun start(flow: ZenFlow, music: ZenMusic) {
        if (engine != null || !flow.hasFocus) return
        pending = ZenRequest(flow, music)
        ContextCompat.startForegroundService(context, Intent(context, ZenService::class.java))
    }

    fun pause() {
        engine?.send(ZenCommand.Pause)
    }

    fun resume() {
        engine?.send(ZenCommand.Resume)
    }

    fun skip() {
        engine?.send(ZenCommand.Skip)
    }

    fun end() {
        engine?.send(ZenCommand.End)
    }

    internal fun takePending(): ZenRequest? = pending.also { pending = null }

    /**
     * Whether a session was running when the app's process last died, so it never ended (the
     * system stopped it). True once: it is forgotten as it is told. False while one runs here.
     */
    suspend fun takeInterrupted(): Boolean {
        if (engine != null || pending != null) return false
        return settings.takeZenSessionLive()
    }

    internal fun attach(engine: ZenEngine) {
        this.engine = engine
        scope.launch { settings.setZenSessionLive(true) }
    }

    internal fun detach(engine: ZenEngine) {
        if (this.engine !== engine) return
        this.engine = null
        scope.launch { withContext(NonCancellable) { settings.setZenSessionLive(false) } }
        _state.value = null
    }

    internal fun publish(state: ZenState?) {
        _state.value = state
    }

    /** A session has run [ms] more: added to what Zen mode has run in all. */
    internal fun ran(ms: Long) {
        scope.launch { settings.addZenTotal(ms) }
    }
}
