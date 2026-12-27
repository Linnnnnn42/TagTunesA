package io.github.linnnnnn42.tagtunesa.data.library

import android.util.AtomicFile
import android.util.Log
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
data class MovedSong(val id: Long, val from: String, val oldId: Long? = null)

/**
 * Songs that were to be moved into the folder [target], for the tag called [tagName]. Which of them
 * got there isn't kept: where their files lie now tells, however the move ended.
 */
data class MoveRecord(val tagName: String, val target: String, val songs: List<MovedSong>)

/**
 * Keeps the last move in [file], so that it can be undone after a restart. The file changes in one
 * go: it holds either the record before a change or the one after it.
 */
class MoveJournal(file: File) {
    private val file = AtomicFile(file)
    private val mutex = Mutex()
    private val state = MutableStateFlow<MoveRecord?>(null)
    private var loaded = false

    val changes: Flow<MoveRecord?> = flow {
        record()
        emitAll(state)
    }

    suspend fun record(): MoveRecord? = mutex.withLock {
        if (!loaded) {
            state.value = withContext(Dispatchers.IO) { read() }
            loaded = true
        }
        state.value
    }

    /** Throws when the record can't be written, as nothing may be moved without one. */
    suspend fun set(record: MoveRecord?) = mutex.withLock {
        withContext(Dispatchers.IO) { if (record == null) file.delete() else write(record) }
        state.value = record
        loaded = true
    }

    /**
     * Songs get new ids (old id -> new id). To be written before the database changes: cut short in
     * between, a scan does it again, and finds here that it was done.
     */
    suspend fun renumber(newIds: Map<Long, Long>) {
        val record = record() ?: return
        val songs = record.songs.map { song ->
            val newId = newIds[song.id]
            val isDone = song.oldId != null && newIds[song.oldId] == song.id
            if (newId == null || isDone) song else song.copy(id = newId, oldId = song.id)
        }
        if (songs != record.songs) set(record.copy(songs = songs))
    }

    private fun read(): MoveRecord? = try {
        val json = JSONObject(file.readFully().decodeToString())
        val songs = json.getJSONArray("songs")
        MoveRecord(
            tagName = json.getString("tag"),
            target = json.getString("target"),
            songs = List(songs.length()) { i ->
                val song = songs.getJSONObject(i)
                MovedSong(song.getLong("id"), song.getString("from"), song.optLong("oldId").takeIf { song.has("oldId") })
            },
        )
    } catch (e: IOException) {
        // Usually there is just none.
        if (file.baseFile.exists()) Log.e(TAG, "Can't read the last move", e)
        null
    } catch (e: JSONException) {
        Log.e(TAG, "Can't read the last move", e)
        null
    }

    private fun write(record: MoveRecord) {
        val songs = JSONArray()
        record.songs.forEach { song ->
            val json = JSONObject().put("id", song.id).put("from", song.from)
            song.oldId?.let { json.put("oldId", it) }
            songs.put(json)
        }
        val json = JSONObject().put("tag", record.tagName).put("target", record.target).put("songs", songs)
        val out = file.startWrite()
        try {
            out.write(json.toString().encodeToByteArray())
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
        file.finishWrite(out)
    }

    private companion object {
        const val TAG = "MoveJournal"
    }
}
