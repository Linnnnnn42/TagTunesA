package io.github.linnnnnn42.tagtunesa.data.library

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.RestoredSong
import io.github.linnnnnn42.tagtunesa.domain.SongMatcher

/**
 * The songs of a restored backup that weren't on the phone then. Each is a row with a negative id
 * (see `Song`) that holds its tags, plays and preset covers until its file turns up.
 */
class WaitingSongs(private val db: AppDatabase) {
    /**
     * For a library scan, once its songs are in the database: hands over what waits for those found
     * now. Songs that have got something from a backup already are left out, so that of two copies in
     * the backup the one still missing doesn't land on them too.
     */
    suspend fun settle() {
        val dao = db.backupDao()
        if (!dao.hasWaiting()) return
        db.withTransaction {
            val (waiting, library) = dao.getTraits().partition { it.id < 0 }
            val restored = dao.getRestored().toHashSet()
            val found = SongMatcher.match(waiting, library.filter { it.id !in restored })
            if (found.isEmpty()) return@withTransaction
            found.forEach { (from, to) -> db.handOver(from, to) }
            found.keys.chunked(500).forEach { db.songDao().deleteByIds(it) }
            // The marks only matter as long as others wait.
            if (found.size == waiting.size) dao.clearRestored() else dao.markRestored(found.values.map(::RestoredSong))
            Log.i(TAG, "${found.size} of ${waiting.size} songs a backup was restored for are here now")
        }
    }

    private companion object {
        const val TAG = "WaitingSongs"
    }
}
