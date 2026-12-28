package io.github.linnnnnn42.tagtunesa.ui.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.CoverColorPicker
import io.github.linnnnnn42.tagtunesa.domain.CoverSeeds
import io.github.linnnnnn42.tagtunesa.domain.CoverSwatches
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.domain.PlayerColors
import io.github.linnnnnn42.tagtunesa.domain.ThemeSeed
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    private val container: AppContainer,
    songsById: StateFlow<Map<Long, Song>>,
) : ViewModel() {
    private val player = container.player

    val playback: StateFlow<PlaybackState> = player.state

    val skipped: SharedFlow<String> = player.skipped

    val currentSong: StateFlow<Song?> =
        combine(player.state.map { it.currentSongId }.distinctUntilChanged(), songsById) { id, byId ->
            id?.let { byId[it] }
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val lyrics: StateFlow<Lyrics> = currentSong
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> id?.let { container.database.songDao().observeLyrics(it) } ?: flowOf(null) }
        .distinctUntilChanged()
        .map { LrcParser.parse(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Lyrics.None)

    private val colorCache = LruCache<String, PlayerColors>(64)

    val colors: StateFlow<PlayerColors> = currentSong
        .map { it?.coverPath }
        .distinctUntilChanged()
        .mapLatest { path -> path?.let { colorsFor(it) } ?: PlayerColors() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerColors())

    /**
     * The colors of the song to theme the app with ([PlayerColors.accentSeed] and
     * [PlayerColors.coverSeed]). With nothing playing it keeps the last song's.
     */
    val themeColors: StateFlow<PlayerColors> = combine(currentSong.map { it != null }, colors) { playing, c -> playing to c }
        .filter { (playing, _) -> playing }
        .map { (_, colors) -> colors }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerColors())

    val currentTagIds: StateFlow<Set<Long>> = currentSong
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> id?.let { container.tags.tagIdsOfSong(it) } ?: flowOf(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** The play queue in play order, for the player's queue page. */
    val queue: StateFlow<PlayQueue> =
        combine(
            player.state.map { Triple(it.queue, it.playOrder, it.currentIndex) }.distinctUntilChanged(),
            songsById,
        ) { (ids, order, current), byId -> PlayQueue.of(ids, order, current, byId) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, PlayQueue())

    fun playQueue(songs: List<Song>, index: Int) = player.playQueue(songs, index)
    fun playAll(songs: List<Song>) = player.playAll(songs)
    fun playAt(index: Int) = player.playAt(index)
    fun togglePlayPause() = player.togglePlayPause()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun next() = player.next()
    fun previous() = player.previous()
    fun cycleRepeatMode() = player.cycleRepeatMode()
    fun toggleShuffle() = player.toggleShuffle()

    fun toggleTagOnCurrentSong(tagId: Long) {
        val song = currentSong.value ?: return
        val attached = tagId !in currentTagIds.value
        viewModelScope.launch { container.tags.setTagOnSong(song.id, tagId, attached) }
    }

    private suspend fun colorsFor(path: String): PlayerColors {
        colorCache.get(path)?.let { return it }
        val colors = withContext(Dispatchers.Default) {
            val swatches = runCatching { extractSwatches(path) }.getOrNull()
            val player = CoverColorPicker.pick(swatches)
            player.copy(
                accentSeed = ThemeSeed.fromPlayer(player),
                coverSeed = swatches?.coverSeed,
                coverTint = swatches?.coverTint,
            )
        }
        colorCache.put(path, colors)
        return colors
    }

    private fun extractSwatches(path: String): CoverSwatches? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 160) sample *= 2
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val palette = Palette.from(bitmap).maximumColorCount(24).generate()
        val average = bitmap.scale(1, 1).let { pixel ->
            pixel[0, 0].also { if (pixel !== bitmap) pixel.recycle() }
        }
        val seeds = coverSeedsOf(bitmap)
        bitmap.recycle()
        return CoverSwatches(
            dominant = palette.dominantSwatch?.rgb,
            average = average,
            vibrant = palette.vibrantSwatch?.rgb,
            darkVibrant = palette.darkVibrantSwatch?.rgb,
            lightVibrant = palette.lightVibrantSwatch?.rgb,
            darkMuted = palette.darkMutedSwatch?.rgb,
            lightMuted = palette.lightMutedSwatch?.rgb,
            muted = palette.mutedSwatch?.rgb,
            coverSeed = seeds.vivid,
            coverTint = seeds.tint,
        )
    }

    /**
     * Material's pick of a theme color from [bitmap]: vivid, common colors win and near-greys are
     * left out. Null when nothing qualifies.
     */
    private fun coverSeedsOf(bitmap: Bitmap): CoverSeeds {
        val small = bitmap.scale(SEED_SIZE, SEED_SIZE)
        val pixels = IntArray(SEED_SIZE * SEED_SIZE)
        small.getPixels(pixels, 0, SEED_SIZE, 0, 0, SEED_SIZE, SEED_SIZE)
        if (small !== bitmap) small.recycle()
        return ThemeSeed.seeds(pixels)
    }

    private companion object {
        const val SEED_SIZE = 112
    }
}
