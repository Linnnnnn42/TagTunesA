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
    /** The preset set for this phase, even one without songs; null for no music. */
    val preset: ZenPreset? = null,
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

/** A preset as a session knows it: [name] is what it was called when the session took it. */
data class ZenPreset(val id: Long, val name: String)

/** A preset's songs in play order, as they were when the session took them. */
data class ZenPlaylist(val preset: ZenPreset, val songs: List<Song>) {
    fun without(songIds: Set<Long>): ZenPlaylist = copy(songs = songs.filterNot { it.id in songIds })

    /** This after songs got new ids (old id -> new id). */
    fun renumbered(newIds: Map<Long, Long>): ZenPlaylist = copy(songs = songs.renumbered(newIds))
}

private fun List<Song>.renumbered(newIds: Map<Long, Long>): List<Song> = map { song ->
    newIds[song.id]?.let { song.copy(id = it, uri = renumberedUri(song.uri, it)) } ?: song
}

/**
 * The music of a session: the preset of each phase block by its id; none for one set to no music.
 * [taken] are the songs of every preset the session has had, by the preset's id: a preset keeps them
 * for the session, so that a place noted in it (see [ZenPlaces]) stays the same song. Only songs
 * that are deleted are taken out ([without]), and the places with them.
 */
data class ZenMusic(
    private val playlists: Map<Long, ZenPlaylist>,
    private val taken: Map<Long, List<Song>> = playlists.values.filter { it.songs.isNotEmpty() }
        .associate { it.preset.id to it.songs },
) {
    /** What [block] plays; null when it stays quiet. */
    fun of(block: Long): ZenPlaylist? = playlists[block]?.takeIf { it.songs.isNotEmpty() }

    /** The preset set for [block], even one without songs. */
    fun presetOf(block: Long): ZenPreset? = playlists[block]?.preset

    /**
     * This with [picked] for [block] (null: no music), every time the session comes to it. The same
     * object when [block] has it already.
     */
    fun with(block: Long, picked: ZenPlaylist?): ZenMusic {
        val before = playlists[block]
        if (picked == null) return if (before == null) this else copy(playlists = playlists - block)
        // Set already; one that had no songs may have some by now.
        if (before?.preset?.id == picked.preset.id && (before.songs.isNotEmpty() || picked.songs.isEmpty())) return this
        if (picked.songs.isEmpty()) return copy(playlists = playlists + (block to picked))
        val songs = taken[picked.preset.id] ?: picked.songs
        return ZenMusic(playlists + (block to picked.copy(songs = songs)), taken + (picked.preset.id to songs))
    }

    /** This without the songs [songIds]; a preset with none left is as one that had none. */
    fun without(songIds: Set<Long>): ZenMusic = ZenMusic(
        playlists.mapValues { it.value.without(songIds) },
        taken.mapValues { (_, songs) -> songs.filterNot { it.id in songIds } }.filterValues { it.isNotEmpty() },
    )

    /** This after songs got new ids (old id -> new id); each stays in its place. */
    fun renumbered(newIds: Map<Long, Long>): ZenMusic =
        ZenMusic(playlists.mapValues { it.value.renumbered(newIds) }, taken.mapValues { it.value.renumbered(newIds) })

    /** Where the songs [songIds] are in the presets that have them, by the preset's id. */
    fun placesOf(songIds: Set<Long>): Map<Long, Set<Int>> =
        taken.mapValues { (_, songs) -> songs.indices.filterTo(HashSet()) { songs[it].id in songIds } }
            .filterValues { it.isNotEmpty() }
}

internal data class ZenRequest(val flow: ZenFlow, val music: ZenMusic)

internal sealed interface ZenCommand {
    data object Pause : ZenCommand
    data object Resume : ZenCommand
    data object Skip : ZenCommand
    data object End : ZenCommand

    /**
     * Play [playlist] in [phase] from now on (null: no music); too late once the session has left
     * it. The changes of ids after the first [renumberings] of the session are news to it.
     */
    data class Music(val phase: ZenPhase, val playlist: ZenPlaylist?, val renumberings: Int = 0) : ZenCommand
}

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

    /**
     * Changes the music of [phase], the one the session is in, to [playlist] (null: none), for as
     * long as the session runs. The flow it was started from stays as it is.
     */
    fun changeMusic(phase: ZenPhase, playlist: ZenPlaylist?) {
        engine?.send(ZenCommand.Music(phase, playlist))
    }

    /** Songs were deleted: the session doesn't play them any more. The player's queue is up to the caller. */
    fun removeDeleted(songIds: Set<Long>) {
        pending = pending?.let { it.copy(music = it.music.without(songIds)) }
        engine?.removeDeleted(songIds)
    }

    /**
     * Songs got new ids ([newIds], old id -> new id): the session follows. True when it has seen to
     * the player's queue as well, which it can with the app in the background too; the caller must
     * not do that again.
     */
    fun renumber(newIds: Map<Long, Long>): Boolean {
        pending = pending?.let { it.copy(music = it.music.renumbered(newIds)) }
        return engine?.renumber(newIds) ?: false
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
