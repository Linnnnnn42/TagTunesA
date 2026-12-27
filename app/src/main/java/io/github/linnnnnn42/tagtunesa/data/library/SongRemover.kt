package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Songs the system was asked to move to the trash, and who takes over their tags and plays. [asked]
 * are those of the latest request; the others are left from earlier ones, as it couldn't be told
 * what became of them.
 */
data class RemovalPlan(
    val removals: List<SongRemoval>,
    val createdAt: Long,
    val asked: Set<Long> = removals.mapTo(HashSet()) { it.songId },
) {
    /** The plan after songs got new ids. */
    fun renumbered(renumbering: Renumbering): RemovalPlan = copy(
        removals = removals.mapNotNull { removal ->
            renumbering.newId(removal.songId)?.let { SongRemoval(it, removal.keepers.mapNotNull(renumbering::newId)) }
        },
        asked = asked.mapNotNullTo(HashSet(), renumbering::newId),
    )

    /** What is left of the plan with the [removals] that [stay], or null when none do. */
    fun only(stay: (SongRemoval) -> Boolean): RemovalPlan? {
        val left = removals.filter(stay)
        val ids = left.mapTo(HashSet()) { it.songId }
        return RemovalPlan(left, createdAt, asked intersect ids).takeIf { left.isNotEmpty() }
    }
}

/** Keeps the [RemovalPlan] across restarts. */
interface RemovalJournal {
    suspend fun removalPlan(): RemovalPlan?
    suspend fun setRemovalPlan(plan: RemovalPlan?)

    /** The renumbering that was begun and not ended. */
    suspend fun renumbering(): Renumbering?

    /** The database is about to give songs new ids. */
    suspend fun beginRenumbering(renumbering: Renumbering)

    /**
     * The database has the new ids ([done]), or never got them. In one step, whatever is stored
     * about the songs outside the database follows if it has, and the renumbering is forgotten.
     */
    suspend fun endRenumbering(done: Boolean)
}

/** What became of the songs that were to go to the trash: [failed] of those just asked for are left. */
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
 *
 * Not to be run at the same time as a library scan: `LibraryRepository` sees to that, and calls
 * [settle] before anything else here.
 */
class SongRemover(
    private val db: AppDatabase,
    private val journal: RemovalJournal,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Call before asking the system to delete the files. What is open of earlier requests stays. */
    suspend fun begin(removals: List<SongRemoval>) {
        val going = removals.associateBy { it.songId }
        val open = openPlan()?.removals.orEmpty().filter { it.songId !in going }.map { old ->
            // A song that was to take over may go itself now: then whoever takes over from it does.
            val next = old.keepers.flatMap { going[it]?.keepers.orEmpty() }
            old.copy(keepers = (old.keepers + next).distinct() - old.songId)
        }
        journal.setRemovalPlan(RemovalPlan(open + removals, now(), asked = going.keys))
    }

    /** The system wasn't asked after all: nothing of the latest request holds. */
    suspend fun cancel() {
        val plan = journal.removalPlan() ?: return
        journal.setRemovalPlan(plan.only { it.songId !in plan.asked })
    }

    /**
     * The system's dialog is closed, with a yes ([agreed]) or any other answer. Neither tells what
     * became of the files: some may not have been moved, and a dialog that was cut short may have
     * moved some. So [lookFor] tells where the files of some songs are, or null when it can't now.
     *
     * The plan stays for songs whose files are left, in case they go a little later, unless the
     * answer was no and all of them are there.
     */
    suspend fun finish(agreed: Boolean = true, lookFor: suspend (Set<Long>) -> Map<Long, FileState>?): RemovalOutcome? {
        val plan = journal.removalPlan() ?: return RemovalOutcome(emptySet(), 0)
        val ids = plan.removals.mapTo(LinkedHashSet()) { it.songId }
        val files = lookFor(ids + plan.removals.flatMap { it.keepers }) ?: return null
        val gone = ids.filterTo(LinkedHashSet()) { files[it] == FileState.Gone }
        val turnedDown = !agreed && plan.asked.all { files[it] == FileState.There }
        removeRows(gone, plan) { files[it] == FileState.There }
        journal.setRemovalPlan(plan.only { it.songId !in gone && !(turnedDown && it.songId in plan.asked) })
        return RemovalOutcome(gone, failed = if (turnedDown) 0 else (plan.asked - gone).size)
    }

    /** The files of [ids] are gone, for whatever reason. */
    suspend fun removeGone(ids: Set<Long>) = removeRows(ids, openPlan())

    private suspend fun openPlan(): RemovalPlan? =
        journal.removalPlan()?.takeIf { now() - it.createdAt in 0..PLAN_LIFETIME_MS }

    /**
     * Gives songs new ids, and all that is known of them along: those in [files], by their old ids,
     * the ids MediaStore lists their files under, and those in [parked] the ones given there. A song
     * that has one of the new ids so far must get another one itself, or this fails.
     */
    suspend fun renumber(files: Map<Long, AudioFile>, parked: Map<Long, Long> = emptyMap()) {
        val newIds = files.mapValues { it.value.id } + parked
        val witness = newIds.keys.firstOrNull() ?: return
        val filesByNewId = files.values.associateBy { it.id }
        // Not to be left half done while the app goes on.
        withContext(NonCancellable) {
            journal.beginRenumbering(Renumbering(newIds, witness, db.songDao().getPath(witness).orEmpty()))
            db.withTransaction {
                // Songs may take over each other's ids, in a circle even: those in the way step aside first.
                val given = newIds.values.toHashSet()
                var free = minOf(0L, db.songDao().getStamps().minOfOrNull { it.id } ?: 0L, given.min())
                val aside = newIds.keys.filter { it in given }.associateWith { --free }
                moveRows(aside) { song, id -> song.copy(id = id) }
                moveRows(newIds.mapKeys { (id, _) -> aside[id] ?: id }) { song, id -> song.under(id, filesByNewId[id]) }
            }
            journal.endRenumbering(done = true)
        }
    }

    /** Sees to a renumbering that was cut short, before anything else goes by what is stored. */
    suspend fun settle() {
        val open = journal.renumbering() ?: return
        withContext(NonCancellable) {
            journal.endRenumbering(done = db.songDao().getPath(open.witness) != open.witnessPath)
        }
    }

    /** This song with the id [id], as MediaStore lists its [file], if it does. */
    private fun Song.under(id: Long, file: AudioFile?): Song = if (file == null) {
        // Its uri has to change too: the old one may be another file's by now.
        copy(id = id, uri = "${uri.substringBeforeLast('/')}/$id")
    } else {
        copy(
            id = id,
            uri = file.uri.toString(),
            path = file.path,
            filename = file.filename,
            inMusicDir = file.inMusicDir,
            albumId = file.albumId,
        )
    }

    /** Moves the rows of songs to other ids (old id -> new id) that no row has, with all that belongs to them. */
    private suspend fun moveRows(newIds: Map<Long, Long>, change: (Song, Long) -> Song) {
        // In small parts, as the rows hold the lyrics.
        newIds.keys.chunked(100).forEach { ids ->
            val songs = db.songDao().getAll(ids)
            db.songDao().insert(songs.map { change(it, newIds.getValue(it.id)) })
            songs.forEach { song ->
                val newId = newIds.getValue(song.id)
                handOver(song.id, newId)
                db.aiSuggestionDao().move(song.id, newId)
            }
            db.songDao().deleteByIds(ids)
        }
    }

    private suspend fun handOver(fromSongId: Long, toSongId: Long) {
        db.tagDao().copyLinks(fromSongId, toSongId)
        db.playDao().moveRecords(fromSongId, toSongId)
        db.presetDao().moveCovers(fromSongId, toSongId)
    }

    /** [hasFile]: whether a song that may take over is known to have its file; those come first. */
    private suspend fun removeRows(ids: Set<Long>, plan: RemovalPlan?, hasFile: (Long) -> Boolean = { true }) {
        if (ids.isEmpty()) return
        db.withTransaction {
            plan?.removals?.filter { it.songId in ids }?.forEach { removal ->
                val keepers = removal.keepers.filter { it !in ids && db.songDao().exists(it) }
                val keeper = keepers.firstOrNull(hasFile) ?: keepers.firstOrNull()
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
