package io.github.linnnnnn42.tagtunesa.data.library

import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.Preset
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Moving songs and undoing it, against a real database and a made-up MediaStore. */
@RunWith(AndroidJUnit4::class)
class SongMoverTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val voice = "/storage/emulated/0/Music/Voice"
    private val byHand = "/storage/emulated/0/AMusicF/qq-Inst"
    private val target = "/storage/emulated/0/Music/纯音乐"
    private lateinit var db: AppDatabase
    private lateinit var journal: MoveJournal
    private lateinit var mover: SongMover
    private val files = FakeFiles()
    private val renumbered = mutableMapOf<Long, Long>()
    private var preset = 0L

    private val removals = object : RemovalJournal {
        override suspend fun removalPlan(): RemovalPlan? = null
        override suspend fun setRemovalPlan(plan: RemovalPlan?) = Unit
        override suspend fun renumberSongs(newIds: Map<Long, Long>) = Unit
    }

    /** The app was closed, a crash in the middle of a move. */
    private class Killed : Error()

    private inner class FakeFiles : SongFiles {
        val rows = LinkedHashMap<Long, AudioFile>()

        /** The files there are; one without a row is one MediaStore doesn't list. */
        val paths = HashSet<String>()
        val broken = HashSet<Long>()

        /** Ids that change as the file moves, to these; null when the row goes missing. */
        val newIds = HashMap<Long, Long?>()
        var moves = 0
        var killAfter = Int.MAX_VALUE

        fun add(id: Long, path: String, size: Long = id * 100) {
            rows[id] = AudioFile(
                id, "content://media/$id".toUri(), path, path.substringAfterLast('/'), "/Music/" in path,
                null, null, null, null, 0, 7, 0, size,
            )
            paths += path
        }

        override fun find(ids: Collection<Long>) = ids.mapNotNull { rows[it] }
        override fun findAll() = rows.values.toList()
        override fun exists(path: String) = path in paths

        override fun move(file: AudioFile, folder: String, name: String) {
            if (moves >= killAfter) throw Killed()
            moves++
            if (file.id in broken) error("can't")
            val to = FolderMoving.numbered(name).map { "$folder/$it" }.first { it !in paths }
            paths -= file.path
            paths += to
            rows -= file.id
            val id = if (file.id in newIds) newIds[file.id] else file.id
            if (id != null) add(id, to, file.size)
        }
    }

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.AppTagRows)
            .build()
        files.add(1, "$voice/a.mp3")
        files.add(2, "$voice/b.mp3")
        files.add(3, "$byHand/c.mp3")
        files.add(4, "$target/there.mp3")
        db.songDao().upsert(
            files.rows.values.map {
                Song(it.id, it.uri.toString(), it.path, it.filename, it.inMusicDir, "song ${it.id}", size = it.size, dateModified = 7, lyrics = "la")
            },
        )
        db.tagDao().insertTags(listOf(Tag(id = 10, name = "纯音乐"), Tag(id = 11, name = "x")))
        listOf(1L to 10L, 1L to 11L, 2L to 10L, 3L to 10L).forEach { (s, t) -> db.tagDao().insertLink(SongTag(s, t)) }
        listOf(1L, 1L, 2L).forEach { db.playDao().insert(PlayRecord(songId = it, startedAt = 5, counted = true)) }
        preset = db.presetDao().insertPreset(Preset(name = "p", coverSongId = 1))
        restart()
    }

    @After
    fun tearDown() = db.close()

    /** As after a restart: nothing is left but the database and the journal's file. */
    private fun restart() {
        journal = MoveJournal(folder.root.resolve("last_move.json"))
        val remover = SongRemover(db, removals, journal)
        mover = SongMover(db, journal, files) {
            remover.renumber(it)
            it.forEach { (id, file) -> renumbered[id] = file.id }
        }
    }

    private suspend fun songs(vararg ids: Long) = ids.map { checkNotNull(db.songDao().get(it)) }
    private suspend fun move(vararg ids: Long, to: String = target) = mover.move("纯音乐", to, songs(*ids))
    private suspend fun places() = db.songDao().getStamps().associate { it.id to it.path }
    private suspend fun tags(id: Long) = db.tagDao().getTagIdsOfSong(id).toSet()
    private suspend fun plays() = db.playDao().observeStats().first().associate { it.songId to it.playCount }

    @Test
    fun `moved songs keep what the app knows of them, and go back after a restart`() = runBlocking {
        val before = songs(1, 2, 3, 4)
        val done = mutableListOf<Int>()
        val outcome = mover.move("纯音乐", target, songs(1, 2, 3)) { done += it }
        assertEquals(MoveOutcome(3, emptyList(), target, undo = false), outcome)
        assertEquals(listOf(1, 2, 3), done)
        assertEquals(mapOf(1L to "$target/a.mp3", 2L to "$target/b.mp3", 3L to "$target/c.mp3", 4L to "$target/there.mp3"), places())
        assertEquals(setOf(10L, 11L), tags(1))
        assertEquals(mapOf(1L to 2, 2L to 1), plays())
        // Only the place has changed, so a scan finds nothing to read again.
        assertEquals(before[0].copy(path = "$target/a.mp3"), songs(1).single())

        restart()
        assertEquals(3, mover.undoable()?.size)
        assertEquals(MoveOutcome(3, emptyList(), target, undo = true), mover.undo())
        assertEquals(before, songs(1, 2, 3, 4))
        assertNull(journal.record())
        assertNull(mover.undo())
    }

    @Test
    fun `a taken name gets a number, and the old name again when undone`() = runBlocking {
        files.add(5, "$target/a.mp3", size = 1)
        move(1)
        assertEquals("$target/a (1).mp3", places()[1L])
        assertEquals("$target/a.mp3", files.rows[5]?.path)
        mover.undo()
        assertEquals("$voice/a.mp3", places()[1L])
    }

    @Test
    fun `a song that can't be moved stays and is told, the others move`() = runBlocking {
        files.broken += 2
        assertEquals(MoveOutcome(2, listOf("song 2"), target, undo = false), move(1, 2, 3))
        assertEquals("$voice/b.mp3", places()[2L])
        // Putting back fails for one: it can be tried again, the other is back for good.
        files.broken += 3
        assertEquals(MoveOutcome(1, listOf("song 3"), target, undo = true), mover.undo())
        files.broken -= 3
        restart()
        assertEquals(MoveOutcome(1, emptyList(), target, undo = true), mover.undo())
        assertEquals("$byHand/c.mp3", places()[3L])
    }

    @Test
    fun `a new move replaces the last one, unless nothing moved`() = runBlocking {
        move(1)
        files.broken += 2
        move(2)
        assertEquals(listOf(1L), mover.undoable()?.map { it.id })
        move(3, to = "$voice 2")
        assertEquals(listOf(3L), mover.undoable()?.map { it.id })
        mover.undo()
        assertEquals("$target/a.mp3", places()[1L])
    }

    @Test
    fun `songs already there aren't part of the move`() = runBlocking {
        assertEquals(1, move(1, 4).moved)
        mover.undo()
        assertEquals("$target/there.mp3", places()[4L])
    }

    @Test
    fun `a move cut short can be undone`() = runBlocking {
        files.killAfter = 2
        val killed = runCatching { move(1, 2, 3) }.exceptionOrNull()
        assertTrue(killed is Killed)
        restart()
        assertEquals(setOf(1L, 2L), mover.undoable()?.mapTo(HashSet()) { it.id })
        // So can an undo.
        files.killAfter = 3
        runCatching { mover.undo() }
        restart()
        files.killAfter = Int.MAX_VALUE
        assertEquals(1, mover.undo()?.moved)
        assertEquals(listOf("$voice/a.mp3", "$voice/b.mp3", "$byHand/c.mp3"), files.find(listOf(1, 2, 3)).map { it.path })
    }

    @Test
    fun `a song that left the target is let be`() = runBlocking {
        move(1, 2)
        files.rows -= 1
        files.add(1, "$voice/elsewhere/a.mp3")
        assertEquals(1, mover.undo()?.moved)
        assertEquals("$voice/elsewhere/a.mp3", files.rows[1]?.path)
        assertNull(journal.record())
    }

    private suspend fun assertHandedOver(id: Long, path: String) {
        assertNull(db.songDao().get(1))
        assertEquals("content://media/$id", songs(id).single().uri)
        assertEquals("la", songs(id).single().lyrics)
        assertEquals(path, places()[id])
        assertEquals(setOf(10L, 11L), tags(id))
        assertEquals(mapOf(id to 2, 2L to 1), plays())
        assertEquals(id, db.presetDao().getPreset(preset)?.coverSongId)
        assertEquals(id, renumbered[1])
    }

    @Test
    fun `a song with a new id keeps its tags, plays and preset cover`() = runBlocking {
        files.newIds[1] = 91
        assertEquals(2, move(1, 2).moved)
        assertHandedOver(91, "$target/a.mp3")
        restart()
        // And again on its way back.
        files.newIds[91] = 92
        assertEquals(2, mover.undo()?.moved)
        assertEquals("$voice/a.mp3", places()[92L])
        assertEquals(setOf(10L, 11L), tags(92))
    }

    @Test
    fun `a song MediaStore loses is kept until it is listed again`() = runBlocking {
        files.newIds[1] = null
        assertEquals(listOf("song 1"), move(1, 2).failed)
        restart()
        assertEquals(Vanished(emptyMap(), setOf(1)), mover.followVanished(setOf(1), files.findAll()))
        // Even when the others are put back in the meantime.
        assertEquals(1, mover.undo()?.moved)
        restart()
        assertEquals(setOf(1L), mover.followVanished(setOf(1), files.findAll()).held)
        assertEquals(setOf(10L, 11L), tags(1))
        files.add(91, "$target/a.mp3", size = 100)
        assertEquals(Vanished(mapOf(1L to 91L), emptySet()), mover.followVanished(setOf(1), files.findAll()))
        assertHandedOver(91, "$target/a.mp3")
        assertEquals(listOf(91L), mover.undoable()?.map { it.id })
    }

    @Test
    fun `a handover cut short is finished by the next scan`() = runBlocking {
        move(1, 2)
        // The journal knows the new id, the database doesn't.
        files.rows -= 1
        files.add(91, "$target/a.mp3", size = 100)
        journal.set(journal.record()!!.let { r -> r.copy(songs = r.songs.map { if (it.id == 1L) it.copy(id = 91, oldId = 1) else it }) })
        restart()
        assertEquals(mapOf(1L to 91L), mover.followVanished(setOf(1), files.findAll()).renumbered)
        assertHandedOver(91, "$target/a.mp3")
    }

    @Test
    fun `a deleted song is gone, and no other one gets its tags`() = runBlocking {
        // Another song of the same name and size.
        files.add(5, "$target/a.mp3", size = 100)
        db.songDao().upsert(listOf(Song(5, "content://5", "$target/a.mp3", "a.mp3", true, "song 5", size = 100)))
        move(1)
        files.rows -= 1
        files.paths -= "$target/a (1).mp3"
        assertEquals(Vanished(emptyMap(), emptySet()), mover.followVanished(setOf(1, 2), files.findAll()))
        assertEquals(emptySet<Long>(), tags(5))
    }

    @Test
    fun `a song isn't moved to where MediaStore has a row without a file`() = runBlocking {
        files.add(5, "$target/a.mp3")
        files.paths -= "$target/a.mp3"
        assertEquals(listOf("song 1"), move(1).failed)
        // Nor is one whose own file is gone.
        files.paths -= "$voice/b.mp3"
        assertEquals(listOf("song 2"), move(2).failed)
        assertEquals(0, files.moves)
        assertNull(journal.record())
    }
}
