package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlace
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders

/** MediaStore's rows of the songs' files, and what moves them, as [SongMover] needs them. */
interface SongFiles {
    /** MediaStore's rows of [ids], null when it doesn't answer. */
    fun find(ids: Collection<Long>): List<AudioFile>?

    /** MediaStore's rows of every song, null when it doesn't answer. */
    fun findAll(): List<AudioFile>?

    /**
     * Moves a song's file into [folder] as [name], or as a numbered name when that is taken. Throws
     * when it can't, and only looking at the file and its row tells what came of it.
     */
    fun move(file: AudioFile, folder: String, name: String)

    /** Renames a song's file in its folder, like [move]. */
    fun rename(file: AudioFile, name: String)
}

/**
 * What became of the songs that were to be moved, or put back with [undo]: how many got there, and
 * the titles of those that didn't.
 */
data class MoveOutcome(
    val moved: Int,
    val failed: List<String>,
    val target: String,
    val undo: Boolean,
    /** The titles of those that got there, but under another file name than they had. */
    val misnamed: List<String> = emptyList(),
)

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
 * the id should stay, but nothing promises it. So each song is looked at after its move, and all
 * that is known of one with a new id goes over to that ([renumber]). Where that can't be told yet,
 * a library scan does it later ([follow]).
 *
 * The move is written into [journal] before the first file moves. It says where the songs came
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
    private val storage: StorageCheck,
    /** Hands all that is known of songs to their files' new ids: old id -> the file (see [SongRemover.renumber]). */
    private val renumber: suspend (Map<Long, AudioFile>) -> Unit,
) {
    /**
     * Moves [songs] into [target]. [onProgress] gets how many are done. A song whose file can't be
     * moved stays where it is and doesn't keep the others from moving.
     */
    suspend fun move(tagName: String, target: String, songs: List<Song>, onProgress: (Int) -> Unit = {}): MoveOutcome {
        val rows = rowsOf(songs.map { it.id })
        val here = songs.filter { song -> rows[song.id]?.let { !it.liesIn(target) } == true }
        val unknown = songs.filter { it.id !in rows }
        if (here.isEmpty()) return MoveOutcome(0, unknown.map { it.title }, target, undo = false)

        begin(MoveRecord(tagName, target, here.map { MovedSong(it.id, rows.getValue(it.id).path) }))
        val (failed, misnamed) = run(here.map { rows.getValue(it.id) }, onProgress) { target to it.filename }
        if (failed.size < here.size) journal.set(journal.log().copy(before = null)) else settle()
        return MoveOutcome(
            moved = here.size - failed.size,
            failed = (unknown + here.filter { it.id in failed }).map { it.title },
            target = target,
            undo = false,
            misnamed = here.filter { it.id in misnamed }.map { it.title },
        )
    }

    /** Writes down [next], which is about to move. */
    private suspend fun begin(next: MoveRecord) {
        val log = settle()
        val last = log.last
        if (last == null) {
            journal.set(log.copy(last = next))
            return
        }
        val rows = rowsOf(last.songs.map { it.id })
        val unlisted = last.songs.filter { it.id !in rows && db.songDao().exists(it.id) }
        val known = last.songs.associateBy { it.id }
        val goesOn = last.tagName == next.tagName && last.target.equals(next.target, ignoreCase = true) &&
            next.songs.any { it.id in known }
        journal.set(
            if (goesOn) {
                // The same move once more for songs it left behind, as it was cut short or they
                // failed: undoing it also puts back those that got there before.
                // One that was put back under another name still has its old one to go back to.
                val going = next.songs.map { song ->
                    known[song.id]?.takeIf { FolderMoving.isMisnamed(it.from, song.from) } ?: song
                }
                val ids = going.mapTo(HashSet()) { it.id }
                val open = last.songs.filter { song -> song.id !in ids && rows[song.id]?.let { last.isOpen(song, it.path) } == true }
                log.copy(last = next.copy(songs = open + unlisted + going))
            } else {
                log.copy(last = next, before = last, lost = log.lost + unlisted.map { LostSong(it, last.target) })
            },
        )
    }

    /**
     * Drops the last move when surely none of its songs has moved, so that the one before it is the
     * last again: at its end, or later when it was cut short. MediaStore moves a file first and
     * changes its row after that, so both have to be where they were. Gives what is written down now.
     */
    private suspend fun settle(): MoveLog {
        val log = journal.log()
        val last = log.last ?: return log
        val rows = files.find(last.songs.map { it.id }) ?: return log
        val untouched = rows.size == last.songs.size && rows.none { it.liesIn(last.target) } &&
            last.songs.all { storage.fileAt(it.from) == FileState.There }
        if (!untouched) return log
        return log.copy(last = log.before, before = null).also { journal.set(it) }
    }

    /** The songs of the last move that can be put back now, null when MediaStore doesn't answer. */
    suspend fun undoable(): List<AudioFile>? {
        val record = settle().last ?: return emptyList()
        return files.find(record.songs.map { it.id })?.associateBy { it.id }?.let { openRows(record, it) }
    }

    private fun openRows(record: MoveRecord, rows: Map<Long, AudioFile>): List<AudioFile> =
        record.songs.mapNotNull { song -> rows[song.id]?.takeIf { record.isOpen(song, it.path) } }

    /**
     * Puts the songs of the last move back to where they came from, under their names from then.
     * Songs that have left the target in the meantime are let be. Those that can't be put back, also
     * because their card is out, or not under their names, stay written down to be tried again.
     */
    suspend fun undo(onProgress: (Int) -> Unit = {}): MoveOutcome? {
        val record = settle().last ?: return null
        val rows = rowsOf(record.songs.map { it.id })
        val there = openRows(record, rows)
        val unlisted = record.songs.filter { it.id !in rows }.mapNotNull { moved -> db.songDao().get(moved.id)?.let { moved to it } }
        val listed = if (unlisted.isEmpty()) emptySet() else pathsOf(files.findAll().orEmpty())
        val isOut = !isMounted(record.target)
        val (stuck, lost) = unlisted.partition { (moved, song) ->
            isOut || hasUnlisted(listOf(record.target), namesOf(song, listOf(moved)), listed)
        }

        val from = record.songs.associate { it.id to it.from }
        // Before they are moved, as some may get new ids.
        val titles = there.associate { it.id to (db.songDao().get(it.id)?.title ?: it.filename) }
        val (failed, misnamed) = run(there, onProgress) {
            val path = from.getValue(it.id)
            FolderMoving.folderOf(path) to path.substringAfterLast('/')
        }

        val left = failed + misnamed + stuck.map { (moved, _) -> moved.id }
        val log = journal.log()
        // Some may have got new ids on the way, but they are still in the same order.
        val songs = log.last?.songs.orEmpty().filterIndexed { index, _ -> record.songs[index].id in left }
        journal.set(
            MoveLog(
                last = record.copy(songs = songs).takeIf { songs.isNotEmpty() },
                lost = log.lost + lost.map { (moved, _) -> LostSong(moved, record.target) },
            ),
        )
        return MoveOutcome(
            moved = there.size - failed.size,
            failed = failed.map(titles::getValue) + stuck.map { (_, song) -> song.title },
            target = record.target,
            undo = true,
            misnamed = misnamed.map(titles::getValue),
        )
    }

    /** The ids of songs that didn't get to their folder, and of those that did, but under another name. */
    private data class RunResult(val failed: Set<Long>, val misnamed: Set<Long>)

    /** Moves [rows] one by one, each to a folder and the name it should have there. */
    private suspend fun run(rows: List<AudioFile>, onProgress: (Int) -> Unit, to: (AudioFile) -> Pair<String, String>): RunResult {
        val failed = LinkedHashSet<Long>()
        val misnamed = LinkedHashSet<Long>()
        val moved = ArrayList<AudioFile>()
        val folders = rows.mapTo(HashSet()) { to(it).first.lowercase() }
        // Rows MediaStore still has for files that are gone. A song moved to such a path would end
        // up as the row's file, under another id that is in the library already. And a song that is
        // gone itself would count as moved, as MediaStore changes its row all the same.
        val stale = files.findAll().orEmpty()
            .filter { FolderMoving.folderOf(it.path).lowercase() in folders && storage.fileAt(it.path) != FileState.There }
            .mapTo(HashSet()) { it.path.lowercase() }
        try {
            rows.forEachIndexed { index, row ->
                val (folder, name) = to(row)
                val path = FolderMoving.numbered(name).map { "$folder/$it" }.firstOrNull { storage.fileAt(it) == FileState.Gone }
                val canMove = path != null && path.lowercase() !in stale && storage.fileAt(row.path) == FileState.There
                val now = if (canMove) moveOne(row, folder, name) else null
                if (now == null) failed += row.id else moved += now
                if (now != null && !FolderMoving.isNamed(name, now.filename)) misnamed += row.id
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
        return RunResult(failed, misnamed)
    }

    /** The song's row in [folder] after its move, or null when it didn't get there. */
    private suspend fun moveOne(row: AudioFile, folder: String, name: String): AudioFile? {
        // One that is there already only needs its name back.
        if (!row.liesIn(folder)) attempt(row) { files.move(row, folder, name) }
        // Whatever was said about it: what counts is where the song is.
        val now = rowNow(row)?.takeIf { it.liesIn(folder) } ?: return null
        if (FolderMoving.isNamed(name, now.filename)) return now
        attempt(now) { files.rename(now, name) }
        return rowNow(now) ?: now
    }

    private inline fun attempt(row: AudioFile, change: () -> Unit) {
        try {
            change()
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't move or rename ${row.path}", e)
        }
    }

    /** MediaStore's row of a song now, even if it has another id than [row]. */
    private suspend fun rowNow(row: AudioFile): AudioFile? {
        val now = files.find(listOf(row.id)) ?: return null
        now.singleOrNull()?.let { return it }
        val newId = followVanished(setOf(row.id), files.findAll() ?: return null).renumbered[row.id] ?: return null
        return files.find(listOf(newId))?.singleOrNull()
    }

    /**
     * For a library scan: looks after songs that were moved among [gone], which aren't where the
     * library has them; [listed] are all MediaStore has. What it has under a new id takes over the
     * song's data. A song whose file is there but isn't listed is held, to be kept until it is.
     */
    suspend fun follow(gone: Set<Long>, listed: List<AudioFile>): Vanished {
        val vanished = followVanished(gone, listed)
        val log = if (journal.log().before != null) settle() else journal.log()
        val ids = listed.mapTo(HashSet()) { it.id }
        val lost = log.lost.filter { (song, _) ->
            song.id !in ids && (song.id !in gone || song.id in vanished.held) && db.songDao().exists(song.id)
        }
        if (lost != log.lost) journal.set(log.copy(lost = lost))
        return vanished
    }

    private suspend fun followVanished(gone: Set<Long>, listed: List<AudioFile>): Vanished {
        val moves = journal.log().places()
        val byId = moves.groupBy { it.song.id }
        val byOldId = moves.groupBy { it.song.oldId }
        val listedById = listed.associateBy { it.id }
        val listedPaths by lazy { pathsOf(listed) }
        val found = LinkedHashMap<Long, AudioFile>()
        val held = HashSet<Long>()
        for (id in gone) {
            val places = byId[id].orEmpty() + byOldId[id].orEmpty()
            if (places.isEmpty()) continue
            val song = db.songDao().get(id) ?: continue
            val folders = places.flatMap { listOf(it.target, FolderMoving.folderOf(it.song.from)) }.distinct()
            val names = namesOf(song, places.map { it.song })
            // In both cases, one already in the library is another song: every scan goes through here first.
            // Known from before, but the database didn't get to it.
            val known = byOldId[id]?.firstNotNullOfOrNull { listedById[it.song.id] }?.takeUnless { db.songDao().exists(it.id) }
            val new = known ?: listed.firstOrNull { file ->
                file.size == song.size && found.values.none { it.id == file.id } &&
                    folders.any { file.liesIn(it) } &&
                    names.any { FolderMoving.mayBecome(it, file.filename) } && !db.songDao().exists(file.id)
            }
            if (new != null) {
                Log.w(TAG, "Song $id has become ${new.id} by its move")
                found[id] = new
            } else if (hasUnlisted(folders, names, listedPaths + song.path.lowercase())) {
                // (Not at the path the library has: a scan has looked there, and has its reasons.)
                Log.w(TAG, "MediaStore doesn't list ${song.path} after its move, but the file is there")
                held += id
            }
        }
        renumber(found)
        return Vanished(found.mapValues { it.value.id }, held)
    }

    /** The names a song may have been moved under. */
    private fun namesOf(song: Song, moved: List<MovedSong>): List<String> =
        (moved.map { it.from.substringAfterLast('/') } + song.filename).distinct()

    /**
     * Whether a file that may have been moved as one of [names] lies in [folders], other than those
     * at [listed]. Every number is looked at, as the files with lower ones may have gone since.
     */
    private fun hasUnlisted(folders: List<String>, names: List<String>, listed: Set<String>): Boolean =
        folders.any { folder ->
            names.flatMap(FolderMoving::possibleNames).any { name ->
                FolderMoving.numbered(name).map { "$folder/$it" }
                    .any { it.lowercase() !in listed && storage.fileAt(it) != FileState.Gone }
            }
        }

    private fun pathsOf(rows: List<AudioFile>): Set<String> = rows.mapTo(HashSet()) { it.path.lowercase() }

    private fun rowsOf(ids: List<Long>): Map<Long, AudioFile> =
        checkNotNull(files.find(ids)) { "MediaStore doesn't answer" }.associateBy { it.id }

    private fun isMounted(folder: String): Boolean = LibraryFolders.volumeOf("$folder/")?.let(storage::isMounted) ?: true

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
