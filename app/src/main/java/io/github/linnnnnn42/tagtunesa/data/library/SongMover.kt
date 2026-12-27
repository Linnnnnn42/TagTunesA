package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlace
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving

/** The songs' files and MediaStore's rows of them, as [SongMover] needs them. */
interface SongFiles {
    /** MediaStore's rows of [ids], null when it doesn't answer. */
    fun find(ids: Collection<Long>): List<AudioFile>?

    /** MediaStore's rows of every song, null when it doesn't answer. */
    fun findAll(): List<AudioFile>?

    fun exists(path: String): Boolean

    /**
     * Moves a song's file into [folder] as [name], or as a numbered name when that is taken. Throws
     * when it can't, and only looking at the file and its row tells what came of it.
     */
    fun move(file: AudioFile, folder: String, name: String)
}

/** What became of the songs that were to be moved, or put back with [undo]. */
data class MoveOutcome(val moved: Int, val failed: List<String>, val target: String, val undo: Boolean)

/** Songs MediaStore doesn't list any more, though their files are there. */
data class Vanished(
    /** Old id -> new id of those it lists again under another id; their data has moved along. */
    val renumbered: Map<Long, Long>,
    /** Those it doesn't list at all, or not yet. */
    val held: Set<Long>,
)

/**
 * Moves songs' files into a folder and back, and keeps what the app knows of them.
 *
 * A song's tags and plays hang on MediaStore's id of it. Moving a file changes its row in place, so
 * the id should stay, but nothing promises it. So each song is looked at after its move, and one
 * with a new id has its row in the database replaced, tags and plays handed over in the same
 * transaction. Where that can't be told yet, a library scan does it later ([followVanished]).
 *
 * The record in [journal] is written before the first file moves. It says where the songs came
 * from; where they are now is always looked up. So a move or an undo that is cut short, by the app
 * being closed say, needs no repair: some songs are at one place, some at the other, and what is in
 * the target can still be put back.
 *
 * Not to be run while the library is being scanned: `LibraryRepository` sees to that.
 */
class SongMover(
    private val db: AppDatabase,
    private val journal: MoveJournal,
    private val files: SongFiles,
    /** Hands all that is known of songs to their files' new ids: old id -> the file (see [SongRemover.renumber]). */
    private val renumber: suspend (Map<Long, AudioFile>) -> Unit,
) {
    /**
     * Moves [songs] into [target]. [onProgress] gets how many are done. A song whose file can't be
     * moved stays where it is and doesn't keep the others from moving.
     */
    suspend fun move(tagName: String, target: String, songs: List<Song>, onProgress: (Int) -> Unit = {}): MoveOutcome {
        val rows = checkNotNull(files.find(songs.map { it.id })) { "MediaStore doesn't answer" }.associateBy { it.id }
        val before = journal.record()
        val here = songs.filter { song -> rows[song.id]?.let { !it.liesIn(target) } == true }
        val unknown = songs.filter { it.id !in rows }
        if (here.isEmpty()) return MoveOutcome(0, unknown.map { it.title }, target, undo = false)

        journal.set(MoveRecord(tagName, target, here.map { MovedSong(it.id, rows.getValue(it.id).path) }))
        val failed = run(here.map { rows.getValue(it.id) }, onProgress) { target to it.filename }
        if (failed.size == here.size) {
            // When surely nothing has moved, the move before is still the last one.
            val left = files.find(failed)
            if (left?.size == failed.size && left.none { it.liesIn(target) }) journal.set(before)
        }
        val titles = (unknown + here.filter { it.id in failed }).map { it.title }
        return MoveOutcome(here.size - failed.size, titles, target, undo = false)
    }

    /** The songs of the last move that are still in its target, null when MediaStore doesn't answer. */
    suspend fun undoable(): List<AudioFile>? {
        val record = journal.record() ?: return emptyList()
        return files.find(record.songs.map { it.id })?.filter { it.liesIn(record.target) }
    }

    /**
     * Puts the songs of the last move back to where they came from, under their names from then.
     * Songs that have left the target in the meantime are let be. Those that can't be put back can
     * be tried again.
     */
    suspend fun undo(onProgress: (Int) -> Unit = {}): MoveOutcome? {
        val record = journal.record() ?: return null
        val rows = checkNotNull(undoable()) { "MediaStore doesn't answer" }
        val from = record.songs.associate { it.id to it.from }
        val failed = run(rows, onProgress) {
            val path = from.getValue(it.id)
            FolderMoving.folderOf(path) to path.substringAfterLast('/')
        }
        if (failed.isEmpty()) journal.set(heldOf(record))
        val titles = rows.filter { it.id in failed }.map { db.songDao().get(it.id)?.title ?: it.filename }
        return MoveOutcome(rows.size - failed.size, titles, record.target, undo = true)
    }

    /** What is left of [record] for the songs MediaStore has lost sight of (see [followVanished]), or null. */
    private suspend fun heldOf(record: MoveRecord): MoveRecord? {
        val ids = record.songs.mapTo(HashSet()) { it.id }
        val gone = ids - files.find(ids).orEmpty().mapTo(HashSet()) { it.id }
        if (gone.isEmpty()) return null
        val held = followVanished(gone, files.findAll().orEmpty()).held
        return record.copy(songs = record.songs.filter { it.id in held }).takeIf { held.isNotEmpty() }
    }

    /** Moves [rows] one by one; the ids of those that didn't get to their folder. */
    private suspend fun run(rows: List<AudioFile>, onProgress: (Int) -> Unit, to: (AudioFile) -> Pair<String, String>): Set<Long> {
        val failed = LinkedHashSet<Long>()
        val moved = ArrayList<AudioFile>()
        val folders = rows.mapTo(HashSet()) { to(it).first.lowercase() }
        // Rows MediaStore still has for files that are gone. A song moved to such a path would end
        // up as the row's file, under another id that is in the library already. And a song that is
        // gone itself would count as moved, as MediaStore changes its row all the same.
        val stale = files.findAll().orEmpty()
            .filter { FolderMoving.folderOf(it.path).lowercase() in folders && !files.exists(it.path) }
            .mapTo(HashSet()) { it.path.lowercase() }
        try {
            rows.forEachIndexed { index, row ->
                val (folder, name) = to(row)
                val path = FolderMoving.numbered(name).map { "$folder/$it" }.firstOrNull { !files.exists(it) }
                val canMove = path != null && path.lowercase() !in stale && files.exists(row.path)
                val now = if (canMove) moveOne(row, folder, name) else null
                if (now == null) failed += row.id else moved += now
                // In batches, as every change of the table reloads the song lists.
                if (moved.size >= BATCH) {
                    setPlaces(moved)
                    moved.clear()
                }
                onProgress(index + 1)
            }
        } finally {
            setPlaces(moved)
        }
        return failed
    }

    /** The song's row in [folder] after its move, or null when it didn't get there. */
    private suspend fun moveOne(row: AudioFile, folder: String, name: String): AudioFile? {
        try {
            files.move(row, folder, name)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't move ${row.path} to $folder", e)
        }
        // Whatever was said about it: what counts is where the song is.
        val now = files.find(listOf(row.id)) ?: return null
        now.singleOrNull()?.let { return it.takeIf { it.liesIn(folder) } }
        val newId = followVanished(setOf(row.id), files.findAll() ?: return null).renumbered[row.id] ?: return null
        return files.find(listOf(newId))?.singleOrNull()?.takeIf { it.liesIn(folder) }
    }

    /**
     * Looks after songs of the last move among [gone], which MediaStore doesn't list any more:
     * [listed] are the ones it does. What it lists under a new id takes over the song's data; a
     * song whose file is there but isn't listed is held, to be kept until it is.
     */
    suspend fun followVanished(gone: Set<Long>, listed: List<AudioFile>): Vanished {
        val record = journal.record()?.takeIf { it.songs.any { song -> song.id in gone || song.oldId in gone } }
            ?: return Vanished(emptyMap(), emptySet())
        val found = LinkedHashMap<Long, AudioFile>()
        val held = HashSet<Long>()
        val listedById = listed.associateBy { it.id }
        for (id in gone) {
            val moved = record.songs.firstOrNull { it.id == id || it.oldId == id } ?: continue
            val song = db.songDao().get(id) ?: continue
            val folders = listOf(record.target, FolderMoving.folderOf(moved.from))
            val names = listOf(song.filename, moved.from.substringAfterLast('/'))
            val new = if (moved.oldId == id) {
                // Known from before, but the database didn't get to it.
                listedById[moved.id]
            } else {
                // One already in the library is another song: every scan goes through here first.
                listed.firstOrNull { file ->
                    file.size == song.size && found.values.none { it.id == file.id } &&
                        folders.any { file.liesIn(it) } &&
                        names.any { FolderMoving.mayBecome(it, file.filename) } && !db.songDao().exists(file.id)
                }
            }
            if (new != null) {
                Log.w(TAG, "Song $id has become ${new.id} by its move")
                found[id] = new
            } else if (isUnlisted(folders, names, listed)) {
                Log.w(TAG, "MediaStore doesn't list ${song.path} after its move, but the file is there")
                held += id
            }
        }
        renumber(found)
        return Vanished(found.mapValues { it.value.id }, held)
    }

    /** Whether a file that may be the song's lies in [folders] without a row of its own. */
    private fun isUnlisted(folders: List<String>, names: List<String>, listed: List<AudioFile>): Boolean {
        val paths = listed.mapTo(HashSet()) { it.path.lowercase() }
        return folders.any { folder ->
            names.any { name ->
                FolderMoving.numbered(name).map { "$folder/$it" }.takeWhile { files.exists(it) }.any { it.lowercase() !in paths }
            }
        }
    }

    private suspend fun setPlaces(rows: List<AudioFile>) {
        if (rows.isNotEmpty()) db.songDao().setPlaces(rows.map { SongPlace(it.id, it.path, it.filename, it.inMusicDir) })
    }

    /** Whether the file lies in [folder] itself; capitals don't tell folders apart on Android. */
    private fun AudioFile.liesIn(folder: String) = FolderMoving.folderOf(path).equals(folder, ignoreCase = true)

    private companion object {
        const val TAG = "SongMover"
        const val BATCH = 50
    }
}
