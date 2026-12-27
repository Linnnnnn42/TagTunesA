package io.github.linnnnnn42.tagtunesa.playback

import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Takes the songs [songIds] out of the queue. When the current one is among them, the next one that
 * stays plays on, or waits if playback was paused; without a next one, playback ends as at the end
 * of any queue.
 */
internal fun Player.removeSongs(songIds: Set<Long>) {
    val going = (0 until mediaItemCount).filterTo(LinkedHashSet()) { getMediaItemAt(it).mediaId.toLongOrNull() in songIds }
    if (going.isEmpty()) return
    // Gone to before anything is removed: left to itself, the player looks for the next song by the
    // repeat mode, and repeating one song it finds none.
    if (currentMediaItemIndex in going && playbackState != Player.STATE_ENDED) {
        nextStaying(going)?.let { seekToDefaultPosition(it) }
    }
    // The current song, if it still goes, goes last, so that playback stops once. The others go from
    // the back, which leaves the places of those still to go as they are.
    val current = currentMediaItemIndex
    going.filter { it != current }.asReversed().forEach { removeMediaItem(it) }
    if (current in going) removeMediaItem(current - going.count { it < current })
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
