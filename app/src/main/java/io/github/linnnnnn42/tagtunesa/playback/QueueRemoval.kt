package io.github.linnnnnn42.tagtunesa.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Takes the songs [songIds] out of the queue. When the current one is among them, the next one that
 * stays plays on, or waits if playback was paused; without a next one, playback ends as at the end
 * of any queue. The others keep their order, the shuffled one too; [shuffleOrder] is the player's, or any made from it.
 *
 * It takes a few steps however many songs go, as with each the player makes a list of the whole queue anew: thousands
 * of songs would hold up the app for seconds.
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
    // The current song isn't touched, or, if it still goes, goes last, so that playback stops once.
    val current = currentMediaItemIndex
    val places = (0 until mediaItemCount).filter { it !in going || it == current }.withIndex().associate { (new, old) -> old to new }
    val order = if (shuffleModeEnabled) shuffledOrder().mapNotNull(places::get) else null
    takeOut(going.filter { it > current })
    takeOut(going.filter { it < current })
    // Songs that were put back have got any place in it.
    if (order != null) setShuffleOrder(shuffleOrder.of(order.toIntArray()))
    if (current in going) removeMediaItem(places.getValue(current))
}

/** Replaces everything from the first to the last of [going] by the songs between them. */
private fun Player.takeOut(going: List<Int>) {
    if (going.isEmpty()) return
    val from = going.first()
    val to = going.last()
    val between = (from..to) - going.toSet()
    replaceMediaItems(from, to + 1, between.map(::getMediaItemAt))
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
