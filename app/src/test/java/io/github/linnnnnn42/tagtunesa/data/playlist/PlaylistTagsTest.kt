package io.github.linnnnnn42.tagtunesa.data.playlist

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.ImportedSong
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.library.handOver
import io.github.linnnnnn42.tagtunesa.domain.AiTagRef
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Open
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Own
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Placed
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.TakenOff
import io.github.linnnnnn42.tagtunesa.domain.LibraryStep
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What is known of imported playlists keeps up with changes to their tags and songs, against a real database. */
@RunWith(AndroidJUnit4::class)
class PlaylistTagsTest {
    private lateinit var db: AppDatabase
    private lateinit var tags: TagRepository
    private val dao get() = db.playlistDao()

    private var pop = 0L
    private var rock = 0L
    private var playlist = 0L

    /** Of songs 1 to 5, the playlist put pop on 1 and 2, the user on 3, and took it off 4. */
    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.AppTagRows)
            .build()
        tags = TagRepository(db)
        db.songDao().upsert((1L..6L).map { Song(id = it, uri = "content://$it", title = "song $it") })
        pop = db.tagDao().insertTag(Tag(name = "pop"))
        rock = db.tagDao().insertTag(Tag(name = "rock"))
        playlist = playlist("one", pop, 1L to Placed, 2L to Placed, 3L to Own, 4L to Placed)
        put(pop, 1, 2, 3)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun playlist(link: String, tagId: Long, vararg songs: Pair<Long, ImportedState>): Long {
        val id = dao.insert(ImportedPlaylist(link = link, platform = "P", tagId = tagId, tagName = "t", songCount = songs.size, createdAt = 1))
        dao.insertSongs(songs.map { (songId, state) -> ImportedSong(id, "i$songId", songId, state.code) })
        return id
    }

    private suspend fun put(tagId: Long, vararg songs: Long) = songs.forEach { db.tagDao().insertLink(SongTag(it, tagId)) }

    private suspend fun states(id: Long = playlist) =
        dao.getSongs(id).associate { it.songId to ImportedState.of(it.state) }

    private suspend fun lines() = dao.observe().first().map { "${it.tagName}:${it.tagId}:${it.foundCount}" }

    private suspend fun apply(vararg steps: LibraryStep) = tags.applyLibraryEdits(steps.toList())

    private fun merge(from: Long, into: Long) = LibraryStep.Merge(
        sources = listOf(AiTagRef.Existing(from, "")), sourceNames = listOf(""), into = AiTagRef.Existing(into, ""), intoName = "",
        createsInto = false, newIsGroup = false, newParents = emptyList(), songCount = 0,
    )

    private val asSetUp = mapOf<Long?, ImportedState>(1L to Placed, 2L to Placed, 3L to Own, 4L to TakenOff)

    @Test
    fun `a deleted tag leaves the playlist, and undo brings all back`() = runBlocking {
        val deleted = tags.deleteTags(listOf(pop))
        assertEquals(listOf("t:null:4"), lines())
        // Only what the user had taken off themselves counts as that.
        assertEquals(asSetUp, states())
        dao.noticeTakenOff()
        assertEquals(asSetUp, states())
        tags.restoreTags(deleted)
        assertEquals(listOf("pop:$pop:4"), lines())
        dao.noticeTakenOff()
        assertEquals(asSetUp, states())
    }

    @Test
    fun `a tag made a group and back is put on again, but not where it was taken off`() = runBlocking {
        tags.setGroup(pop, true)
        assertEquals(listOf("t:null:4"), lines())
        tags.setGroup(pop, false)
        assertEquals(mapOf<Long?, ImportedState>(1L to Open, 2L to Open, 3L to Open, 4L to TakenOff), states())
        // Once more changes nothing.
        put(rock, 1)
        tags.setGroup(rock, false)
        assertEquals(listOf(1L), db.tagDao().getSongIdsOfTag(rock))
    }

    @Test
    fun `playlists follow a tag that is merged, and the user's own stays theirs`() = runBlocking {
        put(rock, 2, 5, 6)
        val other = playlist("two", rock, 5L to Placed, 6L to Placed)
        put(pop, 6)
        val snapshot = apply(merge(pop, rock))
        assertEquals(setOf("rock:$rock:4", "rock:$rock:2"), lines().toSet())
        // 2 had rock by hand, 6 had pop by hand.
        assertEquals(asSetUp + (2L to Own), states())
        assertEquals(mapOf<Long?, ImportedState>(5L to Placed, 6L to Own), states(other))

        tags.restoreLibrary(snapshot)
        assertEquals(setOf("pop:$pop:4", "rock:$rock:2"), lines().toSet())
        assertEquals(asSetUp, states())
        assertEquals(mapOf<Long?, ImportedState>(5L to Placed, 6L to Placed), states(other))
    }

    @Test
    fun `undoing a change of tags doesn't make the songs imported since taken off`() = runBlocking {
        val snapshot = apply(LibraryStep.Rename(AiTagRef.Existing(rock, "rock"), "rock", "metal"))
        put(pop, 5)
        dao.insertSongs(listOf(ImportedSong(playlist, "i5", 5, Placed.code)))
        tags.restoreLibrary(snapshot)
        assertEquals(asSetUp + (5L to Open), states())
    }

    @Test
    fun `a song's successor takes its places in playlists`() = runBlocking {
        db.handOver(1, 5)
        db.songDao().deleteByIds(listOf(1))
        dao.noticeTakenOff()
        assertEquals(asSetUp - 1L + (5L to Placed), states())
        assertEquals(listOf(2L, 3L, 5L), db.tagDao().getSongIdsOfTag(pop).sorted())
    }

    @Test
    fun `of two songs that become one, the user's own tag counts, and taking it off too`() = runBlocking {
        // 5 has the tag by hand, 1 from the playlist.
        put(pop, 5)
        db.handOver(1, 5)
        assertEquals(Own, states()[5L])
        // 4 was taken off; it stays that, though the song has the tag by the other.
        db.handOver(4, 6)
        assertEquals(TakenOff, states()[6L])
        // The other way round: the one that stays is the playlist's.
        put(pop, 1)
        db.handOver(1, 2)
        assertEquals(Own, states()[2L])
    }

    @Test
    fun `a song that is gone leaves the user's decision`() = runBlocking {
        dao.noticeTakenOff()
        db.songDao().deleteByIds(listOf(4))
        val left = dao.getSongs(playlist).single { it.itemId == "i4" }
        assertNull(left.songId)
        assertEquals(TakenOff.code, left.state)
        dao.noticeTakenOff()
        assertEquals(TakenOff.code, dao.getSongs(playlist).single { it.itemId == "i4" }.state)
    }

    @Test
    fun `taking a playlist off the list leaves the tags`() = runBlocking {
        dao.delete(playlist)
        assertEquals(emptyList<ImportedSong>(), dao.getSongs(playlist))
        assertEquals(listOf(1L, 2L, 3L), db.tagDao().getSongIdsOfTag(pop).sorted())
    }
}
