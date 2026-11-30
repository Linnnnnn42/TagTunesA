package io.github.linnnnnn42.tagtunesa.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.linnnnnn42.tagtunesa.data.PlayStatsRepository
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.domain.PlayCounting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records how long each song is actually listened to, into the play history.
 *
 * It runs next to the player in [PlaybackService], so background and lock-screen playback is
 * counted too. A listen starts when a song becomes the current item (repeating a song starts a new
 * one) and accumulates playing time only; the record is written once it reaches
 * [PlayCounting.MIN_RECORDED_MS] and then refreshed every few seconds, so little is lost if the
 * process dies.
 *
 * Must be used from the player's (main) thread.
 */
class PlayTracker(
    private val player: Player,
    private val repo: PlayStatsRepository,
    private val scope: CoroutineScope,
) : Player.Listener {
    private class Listen(val songId: Long, val startedAt: Long) {
        var listenedMs = 0L
        var durationMs = 0L
        var playingSince: Long? = null
        var recordId: Long? = null
    }

    private var listen: Listen? = null
    private var ticker: Job? = null
    private val writes = Mutex()

    fun start() {
        player.addListener(this)
        begin(player.currentMediaItem)
        if (player.isPlaying) resume()
    }

    /** Writes the current listen and stops tracking. */
    fun stop() {
        player.removeListener(this)
        finish()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        finish()
        begin(mediaItem)
        if (player.isPlaying) resume()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            resume()
        } else {
            pause()
            flush()
        }
    }

    private fun begin(item: MediaItem?) {
        listen = item?.mediaId?.toLongOrNull()?.let { Listen(it, System.currentTimeMillis()) }
    }

    private fun resume() {
        val current = listen ?: return
        if (current.playingSince == null) current.playingSince = SystemClock.elapsedRealtime()
        if (ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    delay(TICK_MS)
                    pause()
                    resume()
                    flush()
                }
            }
        }
    }

    /** Adds the time played since the last [resume] to the current listen. */
    private fun pause() {
        val current = listen ?: return
        current.playingSince?.let { current.listenedMs += SystemClock.elapsedRealtime() - it }
        current.playingSince = null
        if (!player.isPlaying) {
            ticker?.cancel()
            ticker = null
        }
    }

    private fun finish() {
        pause()
        ticker?.cancel()
        ticker = null
        flush()
        listen = null
    }

    private fun flush() {
        val current = listen ?: return
        val listenedMs = current.listenedMs
        if (listenedMs < PlayCounting.MIN_RECORDED_MS) return
        // During a transition the player already reports the next song; keep the last known duration.
        if (player.currentMediaItem?.mediaId == current.songId.toString()) {
            player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { current.durationMs = it }
        }
        val durationMs = current.durationMs
        val counted = PlayCounting.counts(listenedMs, durationMs)
        scope.launch {
            writes.withLock {
                try {
                    val id = current.recordId
                    if (id == null) {
                        current.recordId = repo.insert(
                            PlayRecord(
                                songId = current.songId,
                                startedAt = current.startedAt,
                                listenedMs = listenedMs,
                                durationMs = durationMs,
                                counted = counted,
                            ),
                        )
                    } else {
                        repo.update(id, listenedMs, durationMs, counted)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // E.g. the song was removed from the library meanwhile; statistics are best effort.
                    Log.w(TAG, "Couldn't record a listen of song ${current.songId}", e)
                }
            }
        }
    }

    private companion object {
        const val TAG = "PlayTracker"
        const val TICK_MS = 5_000L
    }
}
