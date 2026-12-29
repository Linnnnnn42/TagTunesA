package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.RestoredSong
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.SongMatcher
import io.github.linnnnnn42.tagtunesa.domain.SongTraits

/**
 * The songs of a restored backup that weren't on the phone then. Each is a row with a negative id
 * (see `Song`) that holds its tags, plays, comments, matches and preset covers until its file turns up.
 */
class WaitingSongs(private val db: AppDatabase) {
    private var settledBefore = false

    /**
     * For a library scan, once its songs are in the database: hands over what waits for those found
     * now. Songs that are another one of a backup already are left out, so that of two copies in the
     * backup the one still missing doesn't land on them too. Where it can't tell which song it is,
     * everything goes on waiting but the tag "Hidden from Tagi", see [tagAllThatMayBeHidden].
     *
     * Only the first time, right after the app has started, are songs with nothing left deleted: later
     * the user may just have deleted their last tag, and undoing that needs them.
     */
    suspend fun settle() {
        val dao = db.backupDao()
        val first = !settledBefore
        settledBefore = true
        if (!dao.hasWaiting()) return
        db.withTransaction {
            val (waiting, library) = dao.getTraits().partition { it.id < 0 }
            val restored = dao.getRestored().toHashSet()
            val found = SongMatcher.match(waiting, library.filter { it.id !in restored })
            if (found.isNotEmpty()) {
                found.forEach { (from, to) -> db.handOver(from, to) }
                found.keys.chunked(500).forEach { db.songDao().deleteByIds(it) }
                // The marks only matter as long as others wait.
                if (found.size == waiting.size) dao.clearRestored() else dao.markRestored(found.values.map(::RestoredSong))
                Log.i(TAG, "${found.size} of ${waiting.size} songs a backup was restored for are here now")
            }
            db.tagAllThatMayBeHidden()
            if (first) db.forgetWaitingIfEmpty()
        }
    }

    /**
     * The user doesn't want to wait for any of them any longer. What is kept for them is deleted, and
     * the library stays as it is. Not to be run during a scan, which hands over only at its end what
     * waits for the songs it finds. One that was cut short may have left songs that are hidden from
     * Tagi only because they may be one of the waiting: they get the tag itself.
     */
    suspend fun forget() = db.withTransaction {
        db.tagAllThatMayBeHidden()
        db.forgetWaiting()
    }

    private companion object {
        const val TAG = "WaitingSongs"
    }
}

/** Deletes the songs that wait, with all that is kept for them. To be called in a transaction. */
private suspend fun AppDatabase.forgetWaiting() {
    keepPlaylistDecisions(backupDao().getWaitingWithSomething())
    presetDao().clearWaitingCovers()
    backupDao().deleteWaiting()
    // The marks only matter as long as songs wait.
    backupDao().clearRestored()
}

/**
 * Deletes the songs that wait once none of them has anything left to hand over. Until then those
 * with nothing stay too, as they still tell others from them: of two alike, the one with tags would
 * else be taken for a song that may as well be the other. Gives the songs that have something. To be
 * called in a transaction, when all that was found has got what is its own.
 */
internal suspend fun AppDatabase.forgetWaitingIfEmpty(): Set<Long> {
    val left = backupDao().getWaitingWithSomething().toSet()
    if (left.isEmpty()) forgetWaiting()
    return left
}

/**
 * Which songs of the library, going by the [traits] of all songs, each of the [waiting] ones may be;
 * those that none fits are left out. Songs that are another one of a backup already are none.
 */
internal suspend fun AppDatabase.mayBeWaiting(waiting: Set<Long>, traits: List<SongTraits>): Map<Long, Set<Long>> {
    if (waiting.isEmpty()) return emptyMap()
    val restored = backupDao().getRestored().toHashSet()
    return SongMatcher.mayBe(traits.filter { it.id in waiting }, traits.filter { it.id > 0 && it.id !in restored })
}

/**
 * For the songs that still wait once those found have got what is theirs: where one has the tag
 * "Hidden from Tagi" and can't be told from others like it, all of the library that may be it get the
 * tag, and it goes from the one that waits. Too many hidden does no harm, unlike other tags on the
 * wrong song. And as they really carry it, the user sees why they are hidden and can take it off,
 * for good. Gives the songs that didn't have the tag yet. To be called in a transaction.
 */
internal suspend fun AppDatabase.tagAllThatMayBeHidden(): Set<Long> {
    val tag = AppTag.HiddenFromTagi.id
    val waiting = tagDao().getSongIdsOfTag(tag).filterTo(HashSet()) { it < 0 }
    if (waiting.isEmpty()) return emptySet()
    val found = mayBeWaiting(waiting, backupDao().getTraits())
    val links = found.values.flatMapTo(HashSet()) { it }.map { SongTag(it, tag) }
    val rows = links.chunked(1000).flatMap { backupDao().insertLinks(it) }
    found.keys.forEach { tagDao().deleteLink(it, tag) }
    return links.zip(rows).filter { it.second != -1L }.mapTo(HashSet()) { it.first.songId }
}
