package io.github.linnnnnn42.tagtunesa.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenChange
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenSession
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
 * Between phases the music fades out, the bells there ring, then the next phase's music starts. Each
 * preset's place is remembered for the session, so coming back to it goes on from there, in the
 * same shuffled order while shuffle is on (see [ZenPlaces]). At the end the last bell rings over
 * the music turned down, then the music fades out and stops.
 */
internal class ZenEngine(
    context: Context,
    private val request: ZenRequest,
    private val bells: ZenBellPlayer,
    private val onState: (ZenState?) -> Unit,
    /** The session has run this much more, in milliseconds (see [ZenTally]). */
    onRan: (Long) -> Unit,
) {
    private val context = context.applicationContext
    private val flow = request.flow
    private val session = ZenSession(flow)
    private val tally = ZenTally(onRan)
    private val commands = Channel<ZenCommand>(Channel.UNLIMITED)
    private var controller: MediaController? = null

    /** Where each preset was left, for the next phase that plays it. */
    private val places = ZenPlaces()

    /** The songs the current phase put in the player, if any. */
    private var playlist: ZenPlaylist? = null
    private var changing = false
    private var published: ZenState? = null
    private var ending = false

    /** Whether the music was playing when the timer was paused, to go on with it. */
    private var musicWasPlaying = false

    /**
     * End was asked for. It takes effect at once: a change of phase under way stops before the
     * next phase's music (and before any bell of it that hasn't rung yet).
     */
    private var endRequested = false

    /**
     * The phase being left, shown until the next one begins (its music starts, or its bell has
     * rung when it has none), so the whole page changes phase at one moment.
     */
    private var leaving: ZenPhase? = null

    /** An end bell has rung in a change of phase cut short by End, so the end doesn't ring another. */
    private var endBellRung = false

    fun send(command: ZenCommand) {
        if (command == ZenCommand.End && !endRequested) {
            endRequested = true
            // Shown at once, while a change of phase under way winds down.
            ending = true
            publish()
        }
        commands.trySend(command)
    }

    /** Runs the session to its end in [scope]; [onState] gets null at the end. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        try {
            controller = connect().also { prepareForNotification(it) }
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
                    // A change cut short is still leaving its phase: its own end bell is the next one.
                    ZenCommand.End -> session.end(now(), leaving)
                }
                tally.note(session.totalMs(now()), all = step != null || session.paused)
                // A preset that ran out starts over only if its phase goes on: music about to fade
                // out isn't restarted, and the place just noted (played through) still holds.
                if (step != null) perform(step) else keepMusicGoing()
            }
        } catch (t: Exception) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.e(TAG, "Zen mode stopped", t)
        } finally {
            // Stopped in the middle, by an error or with its service: what ran until now counts.
            tally.note(session.totalMs(now()), all = true)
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
        // The hint lets it plan the player's shuffle order (see PlaybackService).
        val hints = Bundle().apply { putBoolean(PlaybackService.HINT_ZEN, true) }
        return MediaController.Builder(context, token).setConnectionHints(hints).buildAsync().await()
    }

    /**
     * Gets the player ready, paused, so that its notification (and with it its foreground service,
     * see [PlaybackService.onUpdateNotification]) is there from the start, while the app is still
     * on screen: an empty player gets the songs of the first phase with music. Otherwise a session
     * that starts quiet would start its first music from the background, which Android 12+ may not
     * let the player's service do in the foreground.
     */
    private fun prepareForNotification(c: MediaController) {
        if (c.mediaItemCount == 0) {
            val list = flow.blocks.firstNotNullOfOrNull { block ->
                (block as? ZenPhaseBlock)?.let { request.music.of(it.id) }
            } ?: return
            c.setMediaItems(list.songs.map { it.toMediaItem() }, 0, 0L)
        }
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    private suspend fun perform(change: ZenChange) {
        val c = checkNotNull(controller)
        changing = true
        ending = endRequested || change.to == null
        val next = change.to
        if (next != null) {
            // The session has already entered the next phase; until it begins (after the fade and
            // the bells) the page shows the phase being left, and the next one's clock waits.
            // Set before the first publish, so no state of the change shows the next phase early.
            leaving = change.from
            session.pause(now())
        }
        publish()
        rememberPlace()
        if (next == null) {
            // The last bells over the music turned down, then the music fades out and stops.
            if (c.isAudible()) fadeTo(c, minOf(c.volume, DUCK_VOLUME), DUCK_MS)
            if (!endBellRung) change.bells.forEach { bells.ring(it.kind, it.bell) }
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
            // End stops the change here: its own bell and fade follow (see the branch above).
            var endBell = false
            for (bell in change.bells) {
                if (endRequested) break
                bells.ring(bell.kind, bell.bell)
                if (bell.kind == ZenBellKind.End) endBell = true
            }
            if (!endRequested) {
                begin()
                startMusic(c, next)
            }
            // Also when End came while the music was coming in: the bell has just rung.
            if (endRequested) endBellRung = endBell
        }
        musicWasPlaying = false
        changing = false
    }

    /** The next phase begins: shown from now on, its clock running. */
    private fun begin() {
        leaving = null
        session.resume(now())
        publish()
    }

    private suspend fun startMusic(c: MediaController, phase: ZenPhase) {
        val list = request.music.of(phase.block)
        playlist = list
        if (list == null) return
        val start = places.startOf(list.presetId, list.songs.size, c.shuffleModeEnabled)
        // Planned first: the player takes the order when the songs are set.
        start.order?.let { planShuffleOrder(c, it) }
        // End came while it was being planned: no music after all.
        if (endRequested) return
        c.volume = 0f
        c.setMediaItems(list.songs.map { it.toMediaItem() }, start.index, start.positionMs)
        c.prepare()
        c.play()
        publish()
        fadeTo(c, 1f, FADE_IN_MS, stopOnEnd = true)
    }

    /**
     * Has the player shuffle the songs it is given next in [order]. When it can't, it shuffles
     * them anew, after the song they start from.
     */
    private suspend fun planShuffleOrder(c: MediaController, order: List<Int>) {
        val command = PlaybackService.PLAN_SHUFFLE_ORDER
        if (!c.isSessionCommandAvailable(command)) return
        val args = Bundle().apply { putIntArray(PlaybackService.KEY_ORDER, order.toIntArray()) }
        val result = withTimeoutOrNull(PLAN_TIMEOUT_MS) { c.sendCustomCommand(command, args).await() }
        if (result?.resultCode != SessionResult.RESULT_SUCCESS) Log.w(TAG, "Shuffle order not planned: ${result?.resultCode}")
    }

    /** Notes where the phase's preset is, while the player still holds its songs. */
    private fun rememberPlace() {
        val list = playlist ?: return
        val c = controller ?: return
        if (!c.holds(list)) return
        if (c.playbackState == Player.STATE_ENDED) {
            places.playedThrough(list.presetId)
        } else {
            val order = if (c.shuffleModeEnabled) c.shuffledOrder() else null
            places.leftAt(list.presetId, c.currentMediaItemIndex, c.currentPosition, order)
        }
    }

    /**
     * A preset that runs out before its phase does starts over (the player's repeat mode aside):
     * from its first song, or with shuffle on from a random one, shuffled anew.
     */
    private fun keepMusicGoing() {
        val list = playlist ?: return
        val c = controller ?: return
        if (session.paused || changing || c.playbackState != Player.STATE_ENDED || !c.holds(list)) return
        if (c.shuffleModeEnabled) {
            val start = places.afresh(list.songs.size, shuffle = true, after = c.currentMediaItemIndex)
            c.setMediaItems(list.songs.map { it.toMediaItem() }, start.index, start.positionMs)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        } else {
            c.seekTo(0, 0L)
        }
        c.play()
    }

    /** The order the player goes through its songs in with shuffle on; null if it can't tell. */
    private fun MediaController.shuffledOrder(): List<Int>? {
        val timeline = currentTimeline
        val count = timeline.windowCount
        if (count == 0) return null
        val order = ArrayList<Int>(count)
        var i = timeline.getFirstWindowIndex(/* shuffleModeEnabled = */ true)
        while (i != C.INDEX_UNSET && order.size < count) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, /* shuffleModeEnabled = */ true)
        }
        return order.takeIf { it.size == count }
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

    /** Moves the volume to [target] over [durationMs], evenly to the ear; [stopOnEnd]: unless End comes. */
    private suspend fun fadeTo(c: MediaController, target: Float, durationMs: Long, stopOnEnd: Boolean = false) {
        val from = sqrt(c.volume.coerceIn(0f, 1f))
        val to = sqrt(target)
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            if (stopOnEnd && endRequested) return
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
        val left = leaving
        val phase = left ?: session.phase ?: return
        val now = now()
        val state = ZenState(
            phase = phase,
            rounds = session.rounds,
            phaseMs = session.lengthOf(phase),
            // The phase being left is over; the next one waits, full, for its turn.
            remainingMs = if (left != null) 0L else session.remainingMs(now),
            atElapsed = now,
            // Its clock held between phases isn't a pause.
            paused = session.paused && !changing,
            changing = changing,
            ending = ending,
            silent = request.music.of(phase.block) == null,
            focusMs = session.focusMs(now),
            // The phase being left leads to the one the session has entered.
            next = (if (left != null) session.phase else session.next)?.kind,
            endRings = session.endRings,
        )
        val last = published
        val same = last != null &&
            last.copy(remainingMs = state.remainingMs, focusMs = state.focusMs, atElapsed = now) == state &&
            abs(last.remainingAt(now) - state.remainingMs) < CLOCK_DRIFT_MS &&
            abs(last.focusAt(now) - state.focusMs) < CLOCK_DRIFT_MS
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

        /** How long planning the shuffle order may take before the songs are set without it. */
        const val PLAN_TIMEOUT_MS = 2_000L

        /** How far the app's countdown may drift from the session's clock before it is told again. */
        const val CLOCK_DRIFT_MS = 500L
    }
}
