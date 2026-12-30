package io.github.linnnnnn42.tagtunesa.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.linnnnnn42.tagtunesa.data.SavedSession
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RepeatMode(val media3: Int) {
    Off(Player.REPEAT_MODE_OFF),
    All(Player.REPEAT_MODE_ALL),
    One(Player.REPEAT_MODE_ONE);

    fun next(): RepeatMode = when (this) {
        Off -> All
        All -> One
        One -> Off
    }

    companion object {
        fun fromMedia3(mode: Int) = entries.firstOrNull { it.media3 == mode } ?: Off
    }
}

data class PlaybackState(
    val connected: Boolean = false,
    val currentSongId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val shuffle: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queue: List<Long> = emptyList(),
    /** Indices into [queue] in the order they play: shuffled while [shuffle] is on. */
    val playOrder: List<Int> = emptyList(),
    /** Index into [queue] of the current song, or -1. */
    val currentIndex: Int = -1,
)

/**
 * UI-side handle to the [PlaybackService] through a Media3 [MediaController].
 * Exposes the player as a [StateFlow] and persists the queue so it can be restored on next launch.
 */
class PlayerController(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    /** What artists are shown as now. */
    private val shownArtists: () -> ShownArtists = { ShownArtists.Plain },
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** Titles of songs that failed to play and were skipped. */
    private val _skipped = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val skipped: SharedFlow<String> = _skipped.asSharedFlow()

    private val failures = FailureStreak()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var connectJob: Job? = null
    private var progressJob: Job? = null
    /** Latest library snapshot, used to rebuild the saved queue. */
    private var library: Map<Long, Song>? = null

    /** Deleted songs to take out of the queue, once the player is connected if it isn't. */
    private val deleted = mutableSetOf<Long>()

    /** Old id -> new id of songs the queue has to follow, once the player is connected if it isn't. */
    private var renumbered = emptyMap<Long, Long>()

    /** The library whose metadata the queue has yet to get, once the player is connected if it isn't. */
    private var changedLibrary: Map<Long, Song>? = null

    /** Whether the saved session has been considered for the current controller connection. */
    private var restoreDone = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                )
            ) {
                persistSession()
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) updateProgressTicker()
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = controller ?: return
            Log.w(TAG, "Playback error", error)
            player.currentMediaItem?.mediaMetadata?.title?.toString()?.let { _skipped.tryEmit(it) }
            if (failures.goOnAfterFailure(player.mediaItemCount) && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
    }

    /** Binds to the playback service. Call from `onStart`. */
    fun connect() {
        if (controller != null || connectJob?.isActive == true) return
        connectJob = scope.launch {
            try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val c = MediaController.Builder(context, token).buildAsync().await()
                controller = c
                c.addListener(listener)
                restoreDone = false
                followRenumbered(c)
                dropDeleted(c)
                followMetadata(c)
                publish()
                updateProgressTicker()
                // The service may have been destroyed while the app was in the background.
                library?.let { restoreNow(c, it) }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to connect to the playback service", t)
            }
        }
    }

    /** Unbinds from the playback service. Call from `onStop`; playback continues in the background. */
    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        progressJob?.cancel()
        controller?.let {
            persistSession()
            it.removeListener(listener)
            it.release()
        }
        controller = null
        _state.value = _state.value.copy(connected = false)
    }

    /**
     * Restores the last queue (paused) when the player is idle. [songsById] is the current library;
     * songs that disappeared are dropped from the queue. Safe to call repeatedly.
     */
    fun restoreSessionIfIdle(songsById: Map<Long, Song>) {
        library = songsById
        controller?.let { restoreNow(it, songsById) }
    }

    private fun restoreNow(c: MediaController, songsById: Map<Long, Song>) {
        if (restoreDone) return
        restoreDone = true
        if (c.mediaItemCount > 0) return
        scope.launch {
            val saved = settings.loadSession() ?: return@launch
            if (controller !== c || c.mediaItemCount > 0) return@launch
            val currentId = saved.queue.getOrNull(saved.index)
            val songs = saved.queue.mapNotNull { songsById[it] }
            if (songs.isEmpty()) return@launch
            val index = songs.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            val position = if (songs.getOrNull(index)?.id == currentId) saved.positionMs else 0L
            c.repeatMode = RepeatMode.fromMedia3(saved.repeatMode).media3
            c.shuffleModeEnabled = saved.shuffle
            c.setMediaItems(songs.map { it.toMediaItem(shownArtists()) }, index, position)
            c.prepare()
        }
    }

    /** Replaces the queue with [songs] and starts playing [startIndex]. */
    fun playQueue(songs: List<Song>, startIndex: Int) {
        val c = controller ?: return
        if (songs.isEmpty() || startIndex !in songs.indices) return
        val ids = songs.map { it.id }
        val tappedId = ids[startIndex]
        if (_state.value.queue == ids && _state.value.currentSongId == tappedId) {
            // Tapping the song that is already loaded in the same list just resumes it.
            if (!c.isPlaying) togglePlayPause()
            return
        }
        failures.end()
        c.setMediaItems(songs.map { it.toMediaItem(shownArtists()) }, startIndex, 0L)
        c.prepare()
        c.play()
    }

    /**
     * Plays all of [songs]: from the first one, or from a random one while shuffle is on, so that
     * playing the same songs again doesn't always start with the same song.
     */
    fun playAll(songs: List<Song>) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        playQueue(songs, if (c.shuffleModeEnabled) songs.indices.random() else 0)
    }

    /** Takes deleted songs out of the queue (see [removeSongs]), as soon as the player is connected. */
    fun removeDeleted(songIds: Set<Long>) {
        deleted += songIds
        controller?.let { dropDeleted(it) }
    }

    /**
     * Media3 holds back what is done to the queue until a message it posts to the main looper, but not the service's
     * own commands. So this one is sent from a message as well, for a queue set or changed just before to come first.
     * Not by a coroutine: those of the main dispatcher may overtake messages.
     */
    private fun dropDeleted(c: MediaController) {
        if (deleted.isEmpty()) return
        mainHandler.post {
            // Without this controller they wait for the next one.
            if (controller !== c || deleted.isEmpty()) return@post
            val args = Bundle().apply { putLongArray(PlaybackService.KEY_SONG_IDS, deleted.toLongArray()) }
            c.sendCustomCommand(PlaybackService.REMOVE_SONGS, args)
            deleted.clear()
        }
    }

    /**
     * Songs of the library have got other ids ([newIds], old id -> new id): the queue follows (see
     * [renumberSongs]), as soon as the player is connected. The saved one has been seen to.
     */
    fun renumber(newIds: Map<Long, Long>) {
        renumbered = renumbered.then(newIds)
        controller?.let { followRenumbered(it) }
    }

    private fun followRenumbered(c: MediaController) {
        c.renumberSongs(renumbered)
        renumbered = emptyMap()
    }

    /**
     * Keeps the queue in sync with edited metadata (e.g. after a rescan) and with what artists are shown as, without
     * interrupting playback, as soon as the player is connected.
     */
    fun refreshMetadata(songsById: Map<Long, Song>) {
        changedLibrary = songsById
        controller?.let { followMetadata(it) }
    }

    /** From a message, as [dropDeleted]. */
    private fun followMetadata(c: MediaController) {
        if (changedLibrary == null) return
        mainHandler.post {
            // Without this controller it waits for the next one.
            if (controller !== c) return@post
            val songsById = changedLibrary ?: return@post
            changedLibrary = null
            val shown = shownArtists()
            val changed = HashMap<Long, SongMetadata>()
            for (i in 0 until c.mediaItemCount) {
                val item = c.getMediaItemAt(i)
                val song = songsById[item.mediaId.toLongOrNull() ?: continue] ?: continue
                val metadata = SongMetadata(song, shown)
                if (!metadata.isIn(item.mediaMetadata)) changed[song.id] = metadata
            }
            if (changed.isNotEmpty()) c.sendCustomCommand(PlaybackService.UPDATE_SONGS, changed.toBundle())
        }
    }

    fun togglePlayPause() {
        val c = controller ?: return
        failures.end()
        when {
            c.isPlaying -> c.pause()
            c.playbackState == Player.STATE_ENDED -> {
                c.seekTo(0L)
                c.play()
            }

            else -> {
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                c.play()
            }
        }
    }

    fun seekTo(positionMs: Long, thenPlay: Boolean = true) {
        val c = controller ?: return
        c.seekTo(positionMs)
        if (thenPlay && !c.isPlaying) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
        publish()
    }

    /** Plays the song at [index] in the queue; the current song just resumes if paused. */
    fun playAt(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        failures.end()
        if (index != c.currentMediaItemIndex) c.seekToDefaultPosition(index)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    fun next() {
        val c = controller ?: return
        failures.end()
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun previous() {
        val c = controller ?: return
        failures.end()
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem() else c.seekTo(0L)
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = RepeatMode.fromMedia3(c.repeatMode).next().media3
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    private fun publish() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        val duration = c.duration.takeIf { it > 0 } ?: 0L
        _state.value = PlaybackState(
            connected = true,
            currentSongId = c.currentMediaItem?.mediaId?.toLongOrNull(),
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE),
            durationMs = duration,
            repeatMode = RepeatMode.fromMedia3(c.repeatMode),
            shuffle = c.shuffleModeEnabled,
            hasNext = c.hasNextMediaItem(),
            hasPrevious = c.hasPreviousMediaItem(),
            queue = queue,
            playOrder = playOrderOf(c),
            currentIndex = if (queue.isEmpty()) -1 else c.currentMediaItemIndex,
        )
    }

    /** The queue's indices in play order; the timeline carries the shuffle order to the controller. */
    private fun playOrderOf(c: MediaController): List<Int> {
        val timeline = c.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val shuffle = c.shuffleModeEnabled
        val order = ArrayList<Int>(timeline.windowCount)
        var i = timeline.getFirstWindowIndex(shuffle)
        while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
        }
        return order
    }

    private fun updateProgressTicker() {
        val playing = controller?.isPlaying == true
        if (playing && progressJob?.isActive != true) {
            progressJob = scope.launch {
                var ticks = 0
                while (isActive) {
                    publish()
                    // Not at once: a damaged file may play for a moment before it fails.
                    if (ticks == TICKS_TO_COUNT_AS_PLAYING) failures.end()
                    // Save the position every ~10 s so it survives the process being killed.
                    if (++ticks % 50 == 0) persistSession()
                    delay(PROGRESS_INTERVAL_MS)
                }
            }
        } else if (!playing) {
            progressJob?.cancel()
            progressJob = null
        }
    }

    private fun persistSession() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        val session = SavedSession(
            queue = queue,
            index = c.currentMediaItemIndex,
            positionMs = c.currentPosition,
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
        )
        // Don't overwrite the saved session with an empty player before it has been restored.
        if (queue.isEmpty()) return
        scope.launch { withContext(NonCancellable) { settings.saveSession(session) } }
    }

    companion object {
        private const val TAG = "PlayerController"
        private const val PROGRESS_INTERVAL_MS = 200L
        private const val TICKS_TO_COUNT_AS_PLAYING = 5

        /** The song for the player's queue, with its artists as [shown]. */
        fun Song.toMediaItem(shown: ShownArtists = ShownArtists.Plain): MediaItem {
            val mediaUri = uri.toUri()
            return MediaItem.Builder()
                .setMediaId(id.toString())
                .setUri(mediaUri)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(mediaUri).build())
                .setMediaMetadata(
                    SongMetadata(this, shown).putInto(MediaMetadata.Builder())
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build(),
                )
                .build()
        }
    }
}
