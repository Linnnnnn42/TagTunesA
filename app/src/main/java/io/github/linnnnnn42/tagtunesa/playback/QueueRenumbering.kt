package io.github.linnnnnn42.tagtunesa.playback

import androidx.core.net.toUri
import androidx.media3.common.Player

/**
 * Follows songs that MediaStore has given other ids ([newIds], old id -> new id) in the queue, which
 * plays on from where it is. Not to be told twice of the same change, as an id may have become
 * another song's by it.
 */
internal fun Player.renumberSongs(newIds: Map<Long, Long>) {
    for (i in 0 until mediaItemCount) {
        val item = getMediaItemAt(i)
        val newId = newIds[item.mediaId.toLongOrNull() ?: continue] ?: continue
        val uri = renumberedUri(item.requestMetadata.mediaUri?.toString() ?: continue, newId).toUri()
        val position = currentPosition.takeIf { i == currentMediaItemIndex }
        replaceMediaItem(
            i,
            item.buildUpon()
                .setMediaId(newId.toString())
                .setUri(uri)
                .setRequestMetadata(item.requestMetadata.buildUpon().setMediaUri(uri).build())
                .build(),
        )
        // To the player it is another song now, so it has gone on to the next one.
        if (position != null) seekTo(i, position)
    }
}

/** A song's MediaStore [uri], which ends with its id, for [newId]. */
internal fun renumberedUri(uri: String, newId: Long): String = "${uri.substringBeforeLast('/')}/$newId"

/** These changes of ids (old id -> new id) and then [next] as one: 1 -> 5 and then 5 -> 9 is 1 -> 9. */
internal fun Map<Long, Long>.then(next: Map<Long, Long>): Map<Long, Long> =
    next + mapValues { (_, id) -> next[id] ?: id }
