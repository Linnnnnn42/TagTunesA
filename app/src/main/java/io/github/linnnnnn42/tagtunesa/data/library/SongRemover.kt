package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import kotlinx.coroutines.delay

/**
 * Songs the system was asked to move to the trash, and who takes over what is known of
 * them. [asked] are those of the latest request; the others are left from earlier ones, as it couldn't be told
 * what became of them.
 */
data class RemovalPlan(
    val removals: List<SongRemoval>,
    val createdAt: Long,
    val asked: Set<Long> = removals.mapTo(HashSet()) { it.songId },
) {
    /** The plan after songs got new ids (old id -> new id). */
    fun renumbered(newIds: Map<Long, Long>): RemovalPlan = copy(
        removals = removals.map { removal ->
            SongRemoval(newIds[removal.songId] ?: removal.songId, removal.keepers.map { newIds[it] ?: it })
        },
        asked = asked.mapTo(HashSet()) { newIds[it] ?: it },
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

    /** Songs got new ids (old id -> new id): whatever is stored about them outside the database follows. */
    suspend fun renumberSongs(newIds: Map<Long, Long>)
}

/**
 * What became of the songs that were to go to the trash. [removed] are all that are gone, those of
 * earlier requests included; of those just asked for, [trashed] are gone and [failed] are left.
 */
data class RemovalOutcome(val removed: Set<Long>, val trashed: Int, val failed: Int)

/** Gives one song the tags, plays, comments, matches, preset covers and places in playlists of another, whose row is to be deleted next. */
internal suspend fun AppDatabase.handOver(fromSongId: Long, toSongId: Long) {
    // While it can still be told whose doing the tags are
    playlistDao().noticeTakenOff(listOf(fromSongId, toSongId))
    playlistDao().yieldToOwn(fromSongId, toSongId)
    playlistDao().yieldToOwn(toSongId, fromSongId)
    playlistDao().move(fromSongId, toSongId)
    tagDao().copyLinks(fromSongId, toSongId)
    playDao().moveRecords(fromSongId, toSongId)
    commentDao().move(fromSongId, toSongId)
    matchDao().move(fromSongId, toSongId)
    presetDao().moveCovers(fromSongId, toSongId)
    backupDao().moveRestored(fromSongId, toSongId)
}

/**
 * For songs whose rows are to be deleted with all that is known of them: what the user decided about their tags
 * is kept with the playlists they are in. To be called in the same transaction.
 */
internal suspend fun AppDatabase.keepPlaylistDecisions(songIds: Collection<Long>) = songIds.chunked(500).forEach {
    playlistDao().noticeTakenOff(it)
    playlistDao().noticePutOnAgain(it)
}

/**
 * Takes songs whose files are gone out of the database. A song's row takes its tags, plays,
 * comments and matches with it (they cascade), so those of a deleted duplicate are handed to a copy that stays,
 * in the same transaction. The same goes for a song that comes back under another id ([renumber]).
 *
 * Which copy that is gets written down ([begin]) before the system is asked to delete the files.
 * From then on it doesn't matter who notices first that a file is gone, the answer to that request
 * ([finish]) or a library scan ([removeGone]), even after a restart: both go by the plan. And as
 * nothing is handed over before a file is gone, a request that is turned down changes nothing.
 *
 * A song the user deletes by itself has no such copy in the plan, and goes with all it has, even if an
 * earlier request named one. What an earlier plan would have given to it goes to that plan's next copy.
 *
 * Not to be run at the same time as a library scan: `LibraryRepository` sees to that.
 */
class SongRemover(
    private val db: AppDatabase,
    private val journal: RemovalJournal,
    /** Knows songs by their ids too. */
    private val moves: MoveJournal? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val waitForSystem: suspend () -> Unit = { delay(1_000) },
) {
    /**
     * Call before asking the system to delete the files. What is open of earlier requests stays,
     * but for songs a scan has seen to since.
     */
    suspend fun begin(removals: List<SongRemoval>) {
        val asked = removals.mapTo(HashSet()) { it.songId }
        val open = openPlan()?.removals.orEmpty().filter { it.songId !in asked }
        val plan = followed(open + removals).filter { it.songId in asked || db.songDao().exists(it.songId) }
        journal.setRemovalPlan(RemovalPlan(plan, now(), asked))
    }

    /**
     * [removals] with more keepers after their own: a song that is to take over may go itself, and
     * then whoever takes over from it does, and so on.
     */
    private fun followed(removals: List<SongRemoval>): List<SongRemoval> {
        val going = removals.associateBy { it.songId }
        return removals.map { removal ->
            val keepers = LinkedHashSet(removal.keepers)
            val ahead = ArrayDeque(removal.keepers)
            while (ahead.isNotEmpty()) going[ahead.removeFirst()]?.keepers?.forEach { if (keepers.add(it)) ahead += it }
            removal.copy(keepers = keepers.toList() - removal.songId)
        }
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
     * answer was no and all of them are there, also after a moment: the system may still have been
     * at work when its dialog was cut short.
     */
    suspend fun finish(agreed: Boolean = true, lookFor: suspend (Set<Long>) -> Map<Long, FileState>?): RemovalOutcome? {
        val plan = journal.removalPlan() ?: return RemovalOutcome(emptySet(), 0, 0)
        val ids = plan.removals.mapTo(LinkedHashSet()) { it.songId }
        val all = ids + plan.removals.flatMap { it.keepers }
        fun Map<Long, FileState>.untouched() = plan.asked.all { this[it] == FileState.There }

        var files = lookFor(all) ?: return null
        if (!agreed && files.untouched()) {
            waitForSystem()
            files = lookFor(all) ?: return null
        }
        val gone = ids.filterTo(LinkedHashSet()) { files[it] == FileState.Gone }
        val turnedDown = !agreed && files.untouched()
        removeRows(gone, plan) { files[it] == FileState.There }
        journal.setRemovalPlan(plan.only { it.songId !in gone && !(turnedDown && it.songId in plan.asked) })
        val trashed = plan.asked.count { it in gone }
        return RemovalOutcome(gone, trashed, failed = if (turnedDown) 0 else plan.asked.size - trashed)
    }

    /** The files of [ids] are gone, for whatever reason. Gives those that were to go to the trash. */
    suspend fun removeGone(ids: Set<Long>): Set<Long> {
        val plan = openPlan()
        removeRows(ids, plan)
        return plan?.removals.orEmpty().mapNotNullTo(HashSet()) { removal -> removal.songId.takeIf { it in ids } }
    }

    private suspend fun openPlan(): RemovalPlan? =
        journal.removalPlan()?.takeIf { now() - it.createdAt in 0..PLAN_LIFETIME_MS }

    /**
     * MediaStore lists the files of songs under new ids: hands all that is known of each song (by
     * its old id in [files]) to the row of the new one, and drops the old row.
     */
    suspend fun renumber(files: Map<Long, AudioFile>) {
        if (files.isEmpty()) return
        // First, as only the old rows tell a scan which songs got new ids: cut short, it starts over.
        val newIds = files.mapValues { it.value.id }
        journal.renumberSongs(newIds)
        moves?.renumber(newIds)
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
                    db.handOver(song.id, newId)
                    db.aiSuggestionDao().move(song.id, newId)
                    db.matchDao().moveProposal(song.id, newId)
                    db.matchDao().moveMisses(song.id, newId)
                    db.matchDao().moveCheck(song.id, newId)
                }
                db.songDao().deleteByIds(ids)
            }
        }
    }

    /** [hasFile]: whether a song that may take over is known to have its file; those come first. */
    private suspend fun removeRows(ids: Set<Long>, plan: RemovalPlan?, hasFile: (Long) -> Boolean = { true }) {
        if (ids.isEmpty()) return
        db.withTransaction {
            db.keepPlaylistDecisions(ids)
            // One without keepers was meant to go with its tags.
            plan?.removals?.filter { it.songId in ids && it.keepers.isNotEmpty() }?.forEach { removal ->
                val keepers = removal.keepers.filter { it !in ids && db.songDao().exists(it) }
                val keeper = keepers.firstOrNull(hasFile) ?: keepers.firstOrNull()
                if (keeper == null) {
                    Log.w(TAG, "No copy of song ${removal.songId} is left to take over its tags")
                    return@forEach
                }
                db.handOver(removal.songId, keeper)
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
