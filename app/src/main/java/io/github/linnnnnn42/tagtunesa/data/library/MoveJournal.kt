package io.github.linnnnnn42.tagtunesa.data.library

import android.util.AtomicFile
import android.util.Log
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * A song of a move and the file path it had before. When MediaStore gave it another id on the way,
 * [id] is the new one and [oldId] the one before.
 */
data class MovedSong(val id: Long, val from: String, val oldId: Long? = null) {
    /** The song after songs got new ids (old id -> new id), unless that is written down here already. */
    fun renumbered(newIds: Map<Long, Long>): MovedSong {
        val newId = newIds[id] ?: return this
        val isDone = oldId != null && newIds[oldId] == id
        return if (isDone) this else copy(id = newId, oldId = id)
    }
}

/**
 * Songs that were to be moved into the folder [target], for the tag called [tagName]. Which of them
 * got there isn't kept: where their files lie now tells, however the move ended.
 */
data class MoveRecord(val tagName: String, val target: String, val songs: List<MovedSong>) {
    /** Whether [song], now at [path], can be put back: it is in the target, or home under another name than before. */
    fun isOpen(song: MovedSong, path: String): Boolean =
        FolderMoving.folderOf(path).equals(target, ignoreCase = true) || FolderMoving.isMisnamed(song.from, path)
}

/** A song of an earlier move to [target] that MediaStore has lost sight of. */
data class LostSong(val song: MovedSong, val target: String)

/** What is written down of the moves. */
data class MoveLog(
    /** The move that can be undone. */
    val last: MoveRecord? = null,
    /** The move before [last], as long as it isn't sure that any song of that one has moved. */
    val before: MoveRecord? = null,
    /**
     * Not to be put back any more, but not to be taken for deleted either, until MediaStore lists
     * them again or their files are gone.
     */
    val lost: List<LostSong> = emptyList(),
) {
    /** Every song written down, with the folder it was to be moved to. */
    fun places(): List<LostSong> =
        listOfNotNull(last, before).flatMap { move -> move.songs.map { LostSong(it, move.target) } } + lost

    fun renumbered(newIds: Map<Long, Long>): MoveLog {
        fun MoveRecord.renumbered() = copy(songs = songs.map { it.renumbered(newIds) })
        return MoveLog(last?.renumbered(), before?.renumbered(), lost.map { it.copy(song = it.song.renumbered(newIds)) })
    }
}

/**
 * Keeps the [MoveLog] in [file], so that the last move can be undone after a restart. The file
 * changes in one go: it holds either what was there before a change or what is there after it.
 */
class MoveJournal(file: File) {
    private val file = AtomicFile(file)
    private val mutex = Mutex()
    private val state = MutableStateFlow(MoveLog())
    private var loaded = false

    val changes: Flow<MoveLog> = flow {
        log()
        emitAll(state)
    }

    suspend fun log(): MoveLog = mutex.withLock {
        if (!loaded) {
            state.value = withContext(Dispatchers.IO) { read() }
            loaded = true
        }
        state.value
    }

    /** Throws when it can't be written, as nothing may be moved without. */
    suspend fun set(log: MoveLog) = mutex.withLock {
        withContext(Dispatchers.IO) { if (log == MoveLog()) file.delete() else write(log) }
        state.value = log
        loaded = true
    }

    /**
     * Songs get new ids (old id -> new id). To be written before the database changes: cut short in
     * between, a scan does it again, and finds here that it was done.
     */
    suspend fun renumber(newIds: Map<Long, Long>) {
        val log = log()
        val renumbered = log.renumbered(newIds)
        if (renumbered != log) set(renumbered)
    }

    private fun read(): MoveLog = try {
        val json = JSONObject(file.readFully().decodeToString())
        MoveLog(
            last = json.optJSONObject("last")?.toRecord(),
            before = json.optJSONObject("before")?.toRecord(),
            lost = json.getJSONArray("lost").map { LostSong(it.toSong(), it.getString("target")) },
        )
    } catch (e: IOException) {
        // Usually there is just none.
        if (file.baseFile.exists()) Log.e(TAG, "Can't read the last move", e)
        MoveLog()
    } catch (e: JSONException) {
        Log.e(TAG, "Can't read the last move", e)
        MoveLog()
    }

    private fun write(log: MoveLog) {
        val json = JSONObject()
            .putOpt("last", log.last?.toJson())
            .putOpt("before", log.before?.toJson())
            .put("lost", JSONArray(log.lost.map { it.song.toJson().put("target", it.target) }))
        val out = file.startWrite()
        try {
            out.write(json.toString().encodeToByteArray())
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
        file.finishWrite(out)
    }

    private fun MoveRecord.toJson() =
        JSONObject().put("tag", tagName).put("target", target).put("songs", JSONArray(songs.map { it.toJson() }))

    private fun JSONObject.toRecord() =
        MoveRecord(getString("tag"), getString("target"), getJSONArray("songs").map { it.toSong() })

    private fun MovedSong.toJson() = JSONObject().put("id", id).put("from", from).putOpt("oldId", oldId)

    private fun JSONObject.toSong() =
        MovedSong(getLong("id"), getString("from"), if (has("oldId")) getLong("oldId") else null)

    private fun <T> JSONArray.map(transform: (JSONObject) -> T): List<T> = List(length()) { transform(getJSONObject(it)) }

    private companion object {
        const val TAG = "MoveJournal"
    }
}
