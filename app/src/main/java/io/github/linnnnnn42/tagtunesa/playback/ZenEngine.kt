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
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenChange
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenSession
import io.github.linnnnnn42.tagtunesa.playback.PlayerController.Companion.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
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
 *
 * A phase that keeps the music ([ZenPick.Keep]) leaves alone whatever plays as it begins, the user's
 * own or the preset of the phase before: the bells ring over it turned down, and without bells
 * nothing happens to it. When nothing plays, nothing starts.
 *
 * The user may give the current phase other music ([ZenCommand.Music]): the music changes over
 * while the clock runs on ([swap]), and gives way to whatever else happens meanwhile.
 */
internal class ZenEngine(
    context: Context,
    private val request: ZenRequest,
    /** Rings a bell; returns once it has died away (see [ZenBellPlayer]). */
    private val ring: suspend (ZenBellKind, ZenBell) -> Unit,
    private val onState: (ZenState?) -> Unit,
    /** The session has run this much more, in milliseconds (see [ZenTally]). */
    onRan: (Long) -> Unit,
    /** Connects to the app's player; tests bring one of their own. */
    private val connect: suspend (Context) -> Player = ::connectToPlayer,
    /** What artists are shown as now. */
    private val shownArtists: () -> ShownArtists = { ShownArtists.Plain },
) {
    private val context = context.applicationContext
    private val flow = request.flow
    private val session = ZenSession(flow)
    private val tally = ZenTally(onRan)
    private val commands = Channel<ZenCommand>(Channel.UNLIMITED)
    private var controller: Player? = null

    /** What each phase block plays, with the changes the user has made in this session. */
    private var music = request.music

    /** Where each preset was left, for the next phase that plays it. */
    private val places = ZenPlaces()

    /**
     * The songs the session last put in the player, if any: the current phase's own, or those of one
     * before it when it keeps them. The user may have put others in the player since (see [holds]).
     */
    private var playlist: ZenPlaylist? = null

    /** Songs deleted while the session runs. */
    private val deleted = HashSet<Long>()

    /** The changes of songs' ids (old id -> new id) while the session runs, in turn. */
    private val renumberings = ArrayList<Map<Long, Long>>()
    private var changing = false
    private var published: ZenState? = null
    private var ending = false

    /** Whether the music was playing when the timer was paused, to go on with it. */
    private var musicWasPlaying = false

    /** The same at the moment of the pause, whatever was picked since: for keeping the music picked after it. */
    private var wasPlayingAtPause = false

    /** The music changing over to the preset picked for the current phase, while the session runs. */
    private var swap: Job? = null

    /** A preset (or no music) was picked for the current phase, and what plays isn't it yet. */
    private var swapPending = false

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
        commands.trySend(if (command is ZenCommand.Music) command.copy(renumberings = renumberings.size) else command)
    }

    /**
     * Songs were deleted, and are taken out of the player's queue by the app: takes them out of what
     * the phases play and of the places noted, at once, so that no phase brings them back and the
     * player is still known to hold its phase's preset.
     */
    fun removeDeleted(songIds: Set<Long>) {
        deleted += songIds
        music.placesOf(songIds).forEach { (presetId, removed) -> places.songsRemoved(presetId, removed) }
        music = music.without(songIds)
        playlist = playlist?.without(songIds)?.takeIf { it.songs.isNotEmpty() }
        publish()
    }

    /**
     * Songs got new ids ([newIds], old id -> new id): changes them in what the phases play, and in
     * the player's queue at the same moment, so that it is still known to hold its phase's preset.
     * False without a player: its queue is up to the caller then.
     */
    fun renumber(newIds: Map<Long, Long>): Boolean {
        renumberings += newIds
        deleted -= newIds.values.toSet()
        music = music.renumbered(newIds)
        playlist = playlist?.renumbered(newIds)
        val c = controller ?: return false
        c.renumberSongs(newIds)
        return true
    }

    /** This list, taken after the first [known] of the [renumberings], with the ids of now. */
    private fun ZenPlaylist.followed(known: Int): ZenPlaylist =
        renumberings.drop(known).fold(this) { list, newIds -> list.renumbered(newIds) }

    /** Runs the session to its end in [scope]; [onState] gets null at the end. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        try {
            controller = connect(context).also { prepareForNotification(it) }
            // Music changing over runs beside the loop; should it fail, the session stops as if the
            // loop had.
            coroutineScope { run(this) }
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

    /** The session from its start to its end; music changing over runs in [scope]. */
    private suspend fun run(scope: CoroutineScope) {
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
                    pause()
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
                is ZenCommand.Music -> {
                    changeMusic(command, scope)
                    null
                }
            }
            tally.note(session.totalMs(now()), all = step != null || session.paused)
            // A preset that ran out starts over only if its phase goes on: music about to fade
            // out isn't restarted, and the place just noted (played through) still holds.
            if (step != null) perform(step) else keepMusicGoing()
        }
    }

    /**
     * Gets the player ready, paused, so that its notification (and with it its foreground service,
     * see [PlaybackService.onUpdateNotification]) is there from the start, while the app is still
     * on screen: an empty player gets the songs of the first phase with music. Otherwise a session
     * that starts quiet would start its first music from the background, which Android 12+ may not
     * let the player's service do in the foreground.
     *
     * A player that stopped on an error, or whose queue was emptied, may still mean to play and would
     * start on its own as it is made ready: it is paused first.
     */
    private fun prepareForNotification(c: Player) {
        if (c.mediaItemCount == 0) {
            val list = flow.blocks.firstNotNullOfOrNull { block ->
                (block as? ZenPhaseBlock)?.let { music.of(it.id) }
            } ?: return
            c.pause()
            c.setMediaItems(list.songs.map { it.toMediaItem(shownArtists()) }, 0, 0L)
        }
        if (c.playbackState == Player.STATE_IDLE) {
            c.pause()
            c.prepare()
        }
    }

    private suspend fun perform(change: ZenChange) {
        val c = checkNotNull(controller)
        // Music still changing over gives way: what plays of it fades out like any other.
        stopSwap()
        val unfinished = swapPending
        swapPending = false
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
            if (!endBellRung) change.bells.forEach { ring(it.kind, it.bell) }
            if (c.isAudible()) fadeTo(c, 0f, FADE_OUT_MS)
            c.pause()
            c.volume = 1f
            playlist = null
        } else if (music.keeps(next.block)) {
            goOn(c, change, unfinished)
        } else {
            // Whatever plays, the previous phase's music or what played before Zen mode, fades out.
            if (c.isAudible()) fadeTo(c, 0f, FADE_OUT_MS)
            c.pause()
            c.volume = 1f
            playlist = null
            publish()
            ringBetween(change) { startMusic(c, next) }
        }
        musicWasPlaying = false
        changing = false
    }

    /**
     * Rings the bells of [change], then the next phase begins, its music with it ([comeIn]). End
     * stops this where it is: its own bell and fade follow (see [perform]).
     */
    private suspend fun ringBetween(change: ZenChange, comeIn: suspend () -> Unit) {
        var endBell = false
        for (bell in change.bells) {
            if (endRequested) break
            ring(bell.kind, bell.bell)
            if (bell.kind == ZenBellKind.End) endBell = true
        }
        if (!endRequested) {
            begin()
            comeIn()
        }
        // Also when End came while the music was coming in: the bell has just rung.
        if (endRequested) endBellRung = endBell
    }

    /**
     * Into a phase that keeps the music: it goes on, turned down only while bells ring. What goes on
     * is the music of the phase being left as it should be, also when it was still changing over to
     * it ([unfinished]), had just run out, or was paused with the session and the phase then skipped.
     */
    private suspend fun goOn(c: Player, change: ZenChange, unfinished: Boolean) {
        val from = change.from
        if (from != null) {
            if (unfinished) swapMusic(from) else if (hasRunOut(c, from)) startOver(c)
        }
        if (change.bells.isNotEmpty() && c.isAudible()) fadeTo(c, minOf(c.volume, DUCK_VOLUME), DUCK_MS)
        ringBetween(change) { bringBack(c, start = musicWasPlaying) }
    }

    /** The music back at its full volume, wherever it was; with [start], music that is paused starts again. */
    private suspend fun bringBack(c: Player, start: Boolean) {
        if (start && !c.playWhenReady && c.mediaItemCount > 0) {
            c.volume = 0f
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
        if (!c.isAudible()) c.volume = 1f
        else if (c.volume != 1f) fadeTo(c, 1f, FADE_IN_MS, stopOnEnd = true)
    }

    /** The next phase begins: shown from now on, its clock running. */
    private fun begin() {
        leaving = null
        session.resume(now())
        publish()
    }

    private suspend fun startMusic(c: Player, phase: ZenPhase) {
        val list = music.of(phase.block) ?: return
        load(c, list)
        // End came while it was being loaded: no music after all.
        if (endRequested) return
        c.volume = 0f
        c.play()
        swapPending = false
        publish()
        fadeTo(c, 1f, FADE_IN_MS, stopOnEnd = true)
    }

    /**
     * Puts the songs of [list] in the player, paused, where the session left them. Not cut short
     * half way: a shuffle order planned for them must not be left for other songs.
     */
    private suspend fun load(c: Player, list: ZenPlaylist) = withContext(NonCancellable) {
        val known = renumberings.size
        var start = places.startOf(list.preset.id, list.songs.size, c.shuffleModeEnabled)
        // Planned first: the player takes the order when the songs are set.
        start.order?.let { planShuffleOrder(c, it) }
        // Some may have got new ids or been deleted meanwhile; the player drops the plan then, as it doesn't fit.
        val left = list.followed(known).without(deleted)
        if (left.songs.size != list.songs.size) start = places.startOf(left.preset.id, left.songs.size, c.shuffleModeEnabled)
        c.setMediaItems(left.songs.map { it.toMediaItem(shownArtists()) }, start.index, start.positionMs)
        c.prepare()
        playlist = left.takeIf { it.songs.isNotEmpty() }
    }

    /**
     * The user picked other music for the current phase, which its block keeps for the rest of the
     * session. While the session runs, the music changes over beside it; while it is paused, the
     * new preset is set without a sound, to start as it is resumed. Keeping the music changes nothing
     * of what plays; while paused, what is in the player goes on as it is resumed if music played
     * before. Nothing happens when the phase has it already, or is over.
     *
     * Music may start here in a session quiet until now, even with a player that has held no songs
     * so far (see [prepareForNotification]). It may: it is picked on the app's own page, so the app
     * is on screen, and a paused player is made ready at once too rather than when it is resumed.
     */
    private suspend fun changeMusic(command: ZenCommand.Music, scope: CoroutineScope) {
        val phase = session.phase
        if (phase == null || phase != command.phase || endRequested) return
        val pick = when (val pick = command.pick) {
            is ZenPlaylist -> pick.followed(command.renumberings).without(deleted)
            ZenPick.Keep, ZenPick.None -> pick
        }
        val changed = music.with(phase.block, pick)
        if (changed === music) return
        val before = music.of(phase.block)?.preset
        music = changed
        stopSwap()
        // A preset picked just before may be in the player by now, only not started yet: it is what goes on.
        val waiting = isWaiting(before)
        val keeps = music.keeps(phase.block)
        swapPending = !keeps
        publish()
        when {
            session.paused -> if (keeps) musicWasPlaying = wasPlayingAtPause else setQuietly()
            // It may have been fading out for other music.
            keeps -> swap = scope.launch { controller?.let { bringBack(it, start = waiting) } }
            else -> swap = scope.launch { swapMusic(phase) }
        }
    }

    /** Whether the music changes over to [preset] and it is in the player already, only not started yet. */
    private fun isWaiting(preset: ZenPreset?): Boolean = swapPending && preset != null && playlist?.preset == preset

    /** What plays fades out, then the music picked for [phase] comes in, if any. */
    private suspend fun swapMusic(phase: ZenPhase) {
        val c = controller ?: return
        val held = playlist
        if (held != null && held == music.of(phase.block) && c.holds(held) && c.isAudible()) {
            // It plays already, or hadn't faded out before it was picked again: it goes on where it is.
            swapPending = false
            bringBack(c, start = false)
            return
        }
        // Part of the way down already when another preset was picked just before.
        if (c.isAudible()) fadeTo(c, 0f, (FADE_OUT_MS * sqrt(c.volume.coerceIn(0f, 1f))).toLong())
        letGo(c)
        startMusic(c, phase)
        swapPending = false
    }

    /** Sets the music picked for the current phase in the paused player, to start as the session is resumed. */
    private suspend fun setQuietly() {
        val c = controller ?: return
        val list = session.phase?.let { music.of(it.block) }
        if (list != null && (playlist != list || !c.holds(list))) {
            letGo(c)
            load(c, list)
        } else {
            // Without music too: its songs stay in the player, for keeping them to be picked after all.
            c.pause()
            c.volume = 1f
            rememberPlace()
        }
        musicWasPlaying = list != null
        swapPending = false
    }

    /** Stops the music and notes where its preset is left, for other music to take its place. */
    private fun letGo(c: Player) {
        c.pause()
        c.volume = 1f
        rememberPlace()
        playlist = null
    }

    /** Stops music changing over where it is; whoever calls it sees to the volume and what plays. */
    private suspend fun stopSwap() {
        swap?.cancelAndJoin()
        swap = null
    }

    /**
     * Has the player shuffle the songs it is given next in [order]. When it can't, it shuffles
     * them anew, after the song they start from.
     */
    private suspend fun planShuffleOrder(c: Player, order: List<Int>) {
        val command = PlaybackService.PLAN_SHUFFLE_ORDER
        if (c !is MediaController || !c.isSessionCommandAvailable(command)) return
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
            places.playedThrough(list.preset.id)
        } else {
            val order = if (c.shuffleModeEnabled) c.shuffledOrder() else null
            places.leftAt(list.preset.id, c.currentMediaItemIndex, c.currentPosition, order)
        }
    }

    /**
     * A preset that runs out before its phase does starts over (the player's repeat mode aside). In a
     * phase that only keeps it, it ends as the player's repeat mode has it.
     */
    private fun keepMusicGoing() {
        val c = controller ?: return
        val phase = session.phase ?: return
        if (session.paused || changing || swapPending) return
        if (hasRunOut(c, phase)) startOver(c)
    }

    /** Whether the preset that [phase] itself plays is in the player, played through. */
    private fun hasRunOut(c: Player, phase: ZenPhase): Boolean {
        val list = playlist ?: return false
        return c.playbackState == Player.STATE_ENDED && list.preset == music.of(phase.block)?.preset && c.holds(list)
    }

    /** Plays the preset in the player again from its first song, or with shuffle on from a random one, shuffled anew. */
    private fun startOver(c: Player) {
        val list = playlist ?: return
        if (c.shuffleModeEnabled) {
            val start = places.afresh(list.songs.size, shuffle = true, after = c.currentMediaItemIndex)
            c.setMediaItems(list.songs.map { it.toMediaItem(shownArtists()) }, start.index, start.positionMs)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        } else {
            c.seekTo(0, 0L)
        }
        c.play()
    }

    /** The order the player goes through its songs in with shuffle on; null if it can't tell. */
    private fun Player.shuffledOrder(): List<Int>? {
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

    private fun Player.holds(list: ZenPlaylist): Boolean =
        mediaItemCount == list.songs.size &&
            list.songs.getOrNull(currentMediaItemIndex)?.id?.toString() == currentMediaItem?.mediaId

    /** Pauses the session, and its music with it. Music still changing over is set, without a sound. */
    private suspend fun pause() {
        if (session.paused) return
        stopSwap()
        session.pause(now())
        wasPlayingAtPause = controller?.playWhenReady == true || isWaiting(session.phase?.let { music.of(it.block) }?.preset)
        if (swapPending) {
            controller?.pause()
            publish()
            setQuietly()
        } else {
            pauseMusic()
            // It may have been coming in.
            controller?.let { if (it.volume != 1f) it.volume = 1f }
        }
    }

    private fun pauseMusic() {
        val c = controller ?: return
        musicWasPlaying = c.playWhenReady
        if (musicWasPlaying) c.pause()
    }

    private fun resumeMusic() {
        val c = controller ?: return
        // All its songs may have been deleted during the pause.
        if (musicWasPlaying && !c.playWhenReady && c.mediaItemCount > 0) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
        musicWasPlaying = false
    }

    private fun Player.isAudible(): Boolean =
        playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

    /** Moves the volume to [target] over [durationMs], evenly to the ear; [stopOnEnd]: unless End comes. */
    private suspend fun fadeTo(c: Player, target: Float, durationMs: Long, stopOnEnd: Boolean = false) {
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
            silent = music.of(phase.block) == null && !music.keeps(phase.block),
            preset = music.presetOf(phase.block),
            keeps = music.keeps(phase.block),
            resumes = musicWasPlaying,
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

        suspend fun connectToPlayer(context: Context): Player {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            // The hint lets it plan the player's shuffle order (see PlaybackService).
            val hints = Bundle().apply { putBoolean(PlaybackService.HINT_ZEN, true) }
            return MediaController.Builder(context, token).setConnectionHints(hints).buildAsync().await()
        }
    }
}
