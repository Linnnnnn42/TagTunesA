package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval

/** Songs the system was asked to move to the trash, and who takes over their tags and plays. */
data class RemovalPlan(val removals: List<SongRemoval>, val createdAt: Long) {
    /** The plan after songs got new ids (old id -> new id). */
    fun renumbered(newIds: Map<Long, Long>): RemovalPlan = copy(
        removals = removals.map { removal ->
            SongRemoval(newIds[removal.songId] ?: removal.songId, removal.keepers.map { newIds[it] ?: it })
        },
    )
}

/** Keeps the [RemovalPlan] across restarts. */
interface RemovalJournal {
    suspend fun removalPlan(): RemovalPlan?
    suspend fun setRemovalPlan(plan: RemovalPlan?)

    /** Songs got new ids (old id -> new id): whatever is stored about them outside the database follows. */
    suspend fun renumberSongs(newIds: Map<Long, Long>)
}

/** What became of the songs that were to go to the trash. */
data class RemovalOutcome(val removed: Set<Long>, val failed: Int)

/**
 * Takes songs whose files are gone out of the database. A song's row takes its tags and plays with
 * it (they cascade), so those of a deleted duplicate are handed to a copy that stays, in the same
 * transaction. The same goes for a song that comes back under another id ([renumber]).
 *
 * Which copy that is gets written down ([begin]) before the system is asked to delete the files.
 * From then on it doesn't matter who notices first that a file is gone, the answer to that request
 * ([finish]) or a library scan ([removeGone]), even after a restart: both go by the plan. And as
 * nothing is handed over before a file is gone, a request that is turned down changes nothing.
 */
class SongRemover(
    private val db: AppDatabase,
    private val journal: RemovalJournal,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Call before asking the system to delete the files. */
    suspend fun begin(removals: List<SongRemoval>) = journal.setRemovalPlan(RemovalPlan(removals, now()))

    /** The system wasn't asked after all, or the user said no. */
    suspend fun cancel() = journal.setRemovalPlan(null)

    /**
     * The files were deleted, as far as the system says; it doesn't tell if some couldn't be.
     * [stillThere] gives those of some songs whose files are left, or null when that can't be told
     * now. The plan stays for any that are left, in case their files go a little later.
     */
    suspend fun finish(stillThere: suspend (Set<Long>) -> Set<Long>?): RemovalOutcome? {
        val plan = journal.removalPlan() ?: return RemovalOutcome(emptySet(), 0)
        val ids = plan.removals.mapTo(LinkedHashSet()) { it.songId }
        val left = stillThere(ids) ?: return null
        val gone = ids - left
        removeRows(gone, plan)
        journal.setRemovalPlan(plan.copy(removals = plan.removals.filter { it.songId in left }).takeIf { left.isNotEmpty() })
        return RemovalOutcome(gone, left.size)
    }

    /** The files of [ids] are gone, for whatever reason. */
    suspend fun removeGone(ids: Set<Long>) {
        val plan = journal.removalPlan()?.takeIf { now() - it.createdAt in 0..PLAN_LIFETIME_MS }
        removeRows(ids, plan)
    }

    /**
     * MediaStore lists the files of songs under new ids: hands all that is known of each song (by
     * its old id in [files]) to the row of the new one, and drops the old row.
     */
    suspend fun renumber(files: Map<Long, AudioFile>) {
        if (files.isEmpty()) return
        // First, as only the old rows tell a scan which songs got new ids: cut short, it starts over.
        journal.renumberSongs(files.mapValues { it.value.id })
        db.withTransaction {
            // In small parts, as the rows hold the lyrics.
            files.keys.chunked(100).forEach { ids ->
                val songs = db.songDao().getAll(ids)
                val rows = songs.map { song ->
                    val file = files.getValue(song.id)
                    song.copy(
                        id = file.id,
                        uri = file.uri.toString(),
                        path = file.path,
                        filename = file.filename,
                        inMusicDir = file.inMusicDir,
                        albumId = file.albumId,
                    )
                }
                db.songDao().upsert(rows.filterNot { db.songDao().exists(it.id) }.distinctBy { it.id })
                songs.forEach { song ->
                    val newId = files.getValue(song.id).id
                    handOver(song.id, newId)
                    db.aiSuggestionDao().move(song.id, newId)
                }
                db.songDao().deleteByIds(ids)
            }
        }
    }

    private suspend fun handOver(fromSongId: Long, toSongId: Long) {
        db.tagDao().copyLinks(fromSongId, toSongId)
        db.playDao().moveRecords(fromSongId, toSongId)
        db.presetDao().moveCovers(fromSongId, toSongId)
    }

    private suspend fun removeRows(ids: Set<Long>, plan: RemovalPlan?) {
        if (ids.isEmpty()) return
        db.withTransaction {
            plan?.removals?.filter { it.songId in ids }?.forEach { removal ->
                val keeper = removal.keepers.firstOrNull { it !in ids && db.songDao().exists(it) }
                if (keeper == null) {
                    Log.w(TAG, "No copy of song ${removal.songId} is left to take over its tags")
                    return@forEach
                }
                handOver(removal.songId, keeper)
            }
            ids.chunked(500).forEach { db.songDao().deleteByIds(it) }
        }
    }

    private companion object {
        const val TAG = "SongRemover"

        /**
         * A plan whose answer never came (the app was closed meanwhile) isn't taken for the reason
         * a file is gone much later.
         */
        const val PLAN_LIFETIME_MS = 24 * 60 * 60_000L
    }
}
