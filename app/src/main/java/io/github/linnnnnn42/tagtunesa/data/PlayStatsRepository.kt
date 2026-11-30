package io.github.linnnnnn42.tagtunesa.data

import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Listening history, the base for play counts and later recommendations. */
class PlayStatsRepository(db: AppDatabase) {
    private val dao = db.playDao()

    /** songId -> play statistics, for songs played at least once. */
    val stats: Flow<Map<Long, SongPlayStats>> = dao.observeStats()
        .map { list -> list.associateBy { it.songId } }
        // Records are updated every few seconds while playing; only counted plays matter here.
        .distinctUntilChanged()

    suspend fun insert(record: PlayRecord): Long = dao.insert(record)

    suspend fun update(id: Long, listenedMs: Long, durationMs: Long, counted: Boolean) =
        dao.update(id, listenedMs, durationMs, counted)
}
