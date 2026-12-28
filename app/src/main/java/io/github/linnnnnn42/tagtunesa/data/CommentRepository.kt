package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import kotlinx.coroutines.flow.Flow

/** The comments the user writes on songs, for themselves only (see [SongComment]). */
class CommentRepository(
    private val db: AppDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.commentDao()

    /** Those on one song, the newest first. */
    fun ofSong(songId: Long): Flow<List<SongComment>> = dao.observe(songId)

    /** False when the song isn't in the library any more. */
    suspend fun add(songId: Long, text: String): Boolean = db.withTransaction {
        if (!db.songDao().exists(songId)) return@withTransaction false
        // The time tells comments apart, see SongComment.
        var time = now()
        while (dao.isTaken(time)) time++
        dao.insert(SongComment(songId = songId, text = text, createdAt = time))
        true
    }

    /** False when the comment is gone. */
    suspend fun edit(id: Long, text: String): Boolean = dao.setText(id, text) > 0

    suspend fun delete(id: Long) = dao.delete(id)

    /**
     * Undoes [delete], leaving out comments whose songs are gone meanwhile, and those a restored backup
     * has brought back already. False when a song was gone.
     */
    suspend fun restore(comments: List<SongComment>): Boolean = db.withTransaction {
        val (here, gone) = comments.partition { db.songDao().exists(it.songId) }
        here.filterNot { dao.isTaken(it.createdAt) }.forEach { dao.insert(it) }
        gone.isEmpty()
    }
}
