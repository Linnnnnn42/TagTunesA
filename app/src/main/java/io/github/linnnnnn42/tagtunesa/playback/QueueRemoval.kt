package io.github.linnnnnn42.tagtunesa.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** Up to so many places in the queue songs are taken out of one by one. */
private const val MAX_PLACES = 8

/**
 * Takes the songs [songIds] out of the queue. When the current one is among them, the next one that
 * stays plays on, or waits if playback was paused; without a next one, playback ends as at the end
 * of any queue. The others keep their order, the shuffled one too; [shuffleOrder] is the player's, or any made from it.
 */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.removeSongs(songIds: Set<Long>, shuffleOrder: StartFirstShuffleOrder) {
    val going = (0 until mediaItemCount).filterTo(LinkedHashSet()) { getMediaItemAt(it).mediaId.toLongOrNull() in songIds }
    if (going.isEmpty()) return
    // Gone to before anything is removed: left to itself, the player looks for the next song by the
    // repeat mode, and repeating one song it finds none.
    if (currentMediaItemIndex in going && playbackState != Player.STATE_ENDED) {
        nextStaying(going)?.let { seekToDefaultPosition(it) }
    }
    // The current song, if it still goes, goes last, so that playback stops once.
    val current = currentMediaItemIndex
    val others = going - current
    val places = others.count { it - 1 !in others }
    if (places <= MAX_PLACES) removeRuns(others.toList()) else removeScattered(others, shuffleOrder)
    if (current in going) removeMediaItem(current - others.count { it < current })
}

/** Those side by side go at once, from the back, which leaves the places of those still to go as they are. */
private fun Player.removeRuns(indices: List<Int>) {
    var end = indices.lastIndex
    while (end >= 0) {
        var start = end
        while (start > 0 && indices[start - 1] == indices[start] - 1) start--
        removeMediaItems(indices[start], indices[end] + 1)
        end = start - 1
    }
}

/**
 * For songs [going] from many places, not the current one: each removal makes a list of the whole queue anew. So all
 * but the current song and the next one, which may be loaded already, are taken out, and those that stay put back.
 */
@OptIn(UnstableApi::class)
private fun ExoPlayer.removeScattered(going: Set<Int>, shuffleOrder: StartFirstShuffleOrder) {
    val pinned = listOfNotNull(currentMediaItemIndex, nextStaying(going)).distinct().sorted()
    val starts = listOf(0) + pinned.map { it + 1 }
    val ends = pinned + mediaItemCount
    val stretches = starts.zip(ends) { from, to -> (from until to).filter { it !in going }.map(::getMediaItemAt) }
    val order = if (shuffleModeEnabled) shuffledOrder().filter { it !in going } else null
    val places = (0 until mediaItemCount).filter { it !in going }.withIndex().associate { (new, old) -> old to new }

    for (i in starts.indices.reversed()) if (starts[i] < ends[i]) removeMediaItems(starts[i], ends[i])
    // Not between the current song and the next one, even for a moment.
    shuffleOrder.insertingLast {
        var at = 0
        for (songs in stretches) {
            if (songs.isNotEmpty()) addMediaItems(at, songs)
            at += songs.size + 1
        }
    }
    if (order != null) setShuffleOrder(shuffleOrder.of(IntArray(order.size) { places.getValue(order[it]) }))
}

/** The queue's indices as they play with shuffle on. */
private fun Player.shuffledOrder(): List<Int> {
    val timeline = currentTimeline
    return generateSequence(timeline.getFirstWindowIndex(true)) { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
        .takeWhile { it != C.INDEX_UNSET }
        .toList()
}

/** The song to go on with when those at [going] are taken out, by the shuffle order while it is on. */
private fun Player.nextStaying(going: Set<Int>): Int? {
    val timeline = currentTimeline
    val repeat = if (repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    var index = currentMediaItemIndex
    repeat(timeline.windowCount) {
        index = timeline.getNextWindowIndex(index, repeat, shuffleModeEnabled)
        if (index == C.INDEX_UNSET) return null
        if (index !in going) return index
    }
    return null
}
