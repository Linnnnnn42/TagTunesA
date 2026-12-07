package io.github.linnnnnn42.tagtunesa.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenSession
import io.github.linnnnnn42.tagtunesa.domain.ZenStep
import io.github.linnnnnn42.tagtunesa.playback.PlayerController.Companion.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Runs one Zen session ([ZenSession] keeps the time) and plays its music and bells. It drives the
 * player through a [MediaController] of its own, so the music is the app's usual playback: the
 * user may change songs, and the player's notification, mini player and lock screen follow.
 *
 * Between phases the music fades out, the bell rings, then the next phase's music starts. Each
 * preset's place is remembered for the session, so coming back to it goes on from there. At the
 * end the last bell rings over the music turned down, then the music fades out and stops.
 */
internal class ZenEngine(
    context: Context,
    private val request: ZenRequest,
    private val bells: ZenBellPlayer,
    private val onState: (ZenState?) -> Unit,
) {
    private val context = context.applicationContext
    private val config = request.config
    private val session = ZenSession.of(config)
    private val commands = Channel<ZenCommand>(Channel.UNLIMITED)
    private var controller: MediaController? = null

    /** Where each preset was left (preset id -> place), for the next phase that plays it. */
    private val places = HashMap<Long, Place>()

    /** The songs the current phase put in the player, if any. */
    private var playlist: ZenPlaylist? = null
    private var changing = false
    private var published: ZenState? = null
    private var ending = false

    /** Whether the music was playing when the timer was paused, to go on with it. */
    private var musicWasPlaying = false

    private data class Place(val index: Int, val positionMs: Long)

    fun send(command: ZenCommand) {
        commands.trySend(command)
    }

    /** Runs the session to its end in [scope]; [onState] gets null at the end. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        try {
            controller = connect()
            perform(session.start(now()))
            while (!session.finished) {
                publish()
                val command = if (session.paused) {
                    commands.receive()
                } else {
                    val wait = session.remainingMs(now()).coerceIn(1L, TICK_MS)
                    withTimeoutOrNull(wait) { commands.receive() }
                }
                rememberPlace()
                keepMusicGoing()
                val step = when (command) {
                    null -> session.tick(now())
                    ZenCommand.Pause -> {
                        pauseMusic()
                        session.pause(now())
                        null
                    }
                    ZenCommand.Resume -> {
                        session.resume(now())
                        resumeMusic()
                        null
                    }
                    ZenCommand.Skip -> session.skip(now())
                    ZenCommand.End -> session.end()
                }
                if (step != null) perform(step)
            }
        } catch (t: Exception) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.e(TAG, "Zen mode stopped", t)
        } finally {
            withContext(NonCancellable) {
                controller?.let { c ->
                    if (c.volume != 1f) c.volume = 1f
                    c.release()
                }
                controller = null
                onState(null)
            }
        }
    }

    private suspend fun connect(): MediaController {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        return MediaController.Builder(context, token).buildAsync().await()
    }

    private suspend fun perform(step: ZenStep) {
        val c = checkNotNull(controller)
        changing = true
        ending = step.to == null
        publish()
        rememberPlace()
        val bell = config.bell(step.bell)
        val next = step.to
        if (next == null) {
            // The last bell over the music turned down, then the music fades out and stops.
            if (c.isAudible()) fadeTo(c, DUCK_VOLUME, DUCK_MS)
            bells.ring(step.bell, bell)
            if (c.isAudible()) fadeTo(c, 0f, FADE_OUT_MS)
            c.pause()
            c.volume = 1f
            playlist = null
        } else {
            // Whatever plays, the previous phase's music or what played before Zen mode, fades out.
            if (c.isAudible()) fadeTo(c, 0f, FADE_OUT_MS)
            c.pause()
            c.volume = 1f
            playlist = null
            publish()
            bells.ring(step.bell, bell)
            startMusic(c, next)
        }
        musicWasPlaying = false
        changing = false
    }

    private suspend fun startMusic(c: MediaController, phase: ZenPhase) {
        val list = request.music.of(phase.kind)?.takeIf { config.stage(phase.kind).music && it.songs.isNotEmpty() }
        playlist = list
        if (list == null) return
        val place = places[list.presetId]?.takeIf { it.index in list.songs.indices } ?: Place(0, 0L)
        c.volume = 0f
        c.setMediaItems(list.songs.map { it.toMediaItem() }, place.index, place.positionMs)
        c.prepare()
        c.play()
        publish()
        fadeTo(c, 1f, FADE_IN_MS)
    }

    /** Notes where the phase's preset is, while the player still holds its songs. */
    private fun rememberPlace() {
        val list = playlist ?: return
        val c = controller ?: return
        if (!c.holds(list)) return
        places[list.presetId] = if (c.playbackState == Player.STATE_ENDED) {
            Place(0, 0L)
        } else {
            Place(c.currentMediaItemIndex, c.currentPosition)
        }
    }

    /** A preset that runs out before its phase does starts over (the player's repeat mode aside). */
    private fun keepMusicGoing() {
        val list = playlist ?: return
        val c = controller ?: return
        if (session.paused || changing || c.playbackState != Player.STATE_ENDED || !c.holds(list)) return
        c.seekTo(0, 0L)
        c.play()
    }

    private fun MediaController.holds(list: ZenPlaylist): Boolean =
        mediaItemCount == list.songs.size &&
            list.songs.getOrNull(currentMediaItemIndex)?.id?.toString() == currentMediaItem?.mediaId

    private fun pauseMusic() {
        val c = controller ?: return
        musicWasPlaying = c.playWhenReady
        if (musicWasPlaying) c.pause()
    }

    private fun resumeMusic() {
        val c = controller ?: return
        if (musicWasPlaying && !c.playWhenReady) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
        musicWasPlaying = false
    }

    private fun MediaController.isAudible(): Boolean =
        playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

    /** Moves the volume to [target] over [durationMs], evenly to the ear. */
    private suspend fun fadeTo(c: MediaController, target: Float, durationMs: Long) {
        val from = sqrt(c.volume.coerceIn(0f, 1f))
        val to = sqrt(target)
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val level = from + (to - from) * i / steps
            c.volume = level * level
            delay(FADE_STEP_MS)
        }
    }

    /**
     * Tells the app the state when it changed: the time left counts down by itself between
     * changes (see [ZenState.remainingAt]).
     */
    private fun publish() {
        val phase = session.phase ?: return
        val now = now()
        val state = ZenState(
            phase = phase,
            rounds = session.rounds,
            phaseMs = session.phaseMs,
            remainingMs = session.remainingMs(now),
            atElapsed = now,
            paused = session.paused,
            changing = changing,
            ending = ending,
            silent = playlist == null,
        )
        val last = published
        val same = last != null &&
            last.copy(remainingMs = state.remainingMs, atElapsed = now) == state &&
            abs(last.remainingAt(now) - state.remainingMs) < CLOCK_DRIFT_MS
        if (same) return
        published = state
        onState(state)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val TAG = "ZenEngine"

        /** How often the session looks at the clock and the player while running. */
        const val TICK_MS = 1_000L
        const val FADE_OUT_MS = 2_000L
        const val FADE_IN_MS = 1_500L
        const val FADE_STEP_MS = 50L
        const val DUCK_MS = 600L
        const val DUCK_VOLUME = 0.25f

        /** How far the app's countdown may drift from the session's clock before it is told again. */
        const val CLOCK_DRIFT_MS = 500L
    }
}
