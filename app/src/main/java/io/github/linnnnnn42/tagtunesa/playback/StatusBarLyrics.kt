package io.github.linnnnnn42.tagtunesa.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.data.db.SongDao
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.ui.player.miniLyricText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Follows the playing song's synced lyrics and keeps [line] at the line being sung, for Flyme's
 * status bar. The line is null when paused, when the song has no synced lyrics, between songs
 * and when the user turned the feature off. [onChange] runs (on the main thread) whenever it
 * changes.
 *
 * Must be used from the player's (main) thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatusBarLyrics(
    private val player: Player,
    private val songs: SongDao,
    private val settings: Flow<AppSettings>,
    private val scope: CoroutineScope,
    private val onChange: () -> Unit,
) : Player.Listener {
    var line: String? = null
        private set

    private val songId = MutableStateFlow<Long?>(null)
    private val playing = MutableStateFlow(false)

    /** Bumped on seeks, so the line is looked up again right away. */
    private val seeks = MutableStateFlow(0)
    private var job: Job? = null

    private class Options(val enabled: Boolean, val mode: MiniLyricsMode)

    fun start() {
        player.addListener(this)
        songId.value = player.currentMediaItem.songId()
        playing.value = player.isActive()
        val lines: Flow<List<LyricLine>> = songId
            .flatMapLatest { id -> id?.let { songs.observeLyrics(it) } ?: flowOf(null) }
            .distinctUntilChanged()
            .map { (LrcParser.parse(it) as? Lyrics.Synced)?.lines.orEmpty() }
            .flowOn(Dispatchers.Default)
        val options = settings.map { Options(it.statusBarLyrics, it.miniLyricsMode) }
            .distinctUntilChanged { a, b -> a.enabled == b.enabled && a.mode == b.mode }
        job = scope.launch {
            combine(lines, options, playing, seeks) { l, o, p, _ -> Triple(l, o, p) }.collectLatest { (lines, options, playing) ->
                if (!options.enabled || !playing || lines.isEmpty()) {
                    set(null)
                    return@collectLatest
                }
                while (true) {
                    val position = player.currentPosition
                    val index = LrcParser.currentIndex(lines, position)
                    set(lines.getOrNull(index)?.let { miniLyricText(it.displayText, options.mode) })
                    // Sleep until the next line, but not too long: the speed may change meanwhile.
                    val next = lines.getOrNull(index + 1)?.timeMs ?: (position + 1_000)
                    val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
                    delay(((next - position) / speed).toLong().coerceIn(30, 1_000))
                }
            }
        }
    }

    fun stop() {
        player.removeListener(this)
        job?.cancel()
        job = null
    }

    private fun set(text: String?) {
        val value = text?.takeIf { it.isNotBlank() }
        if (value == line) return
        line = value
        onChange()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        songId.value = mediaItem.songId()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        playing.value = player.isActive()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        playing.value = player.isActive()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        seeks.value++
    }

    private fun MediaItem?.songId(): Long? = this?.mediaId?.toLongOrNull()

    /** Playing or about to (buffering counts, so the lyric doesn't flicker while it loads). */
    private fun Player.isActive(): Boolean =
        playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED
}
