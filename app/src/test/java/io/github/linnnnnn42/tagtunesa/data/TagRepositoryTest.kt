package io.github.linnnnnn42.tagtunesa.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Bulk tag changes (the tag panel's folder action) and the filter it opens, against a real database. */
@RunWith(AndroidJUnit4::class)
class TagRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TagRepository
    private val dao get() = db.tagDao()

    private var night = 0L
    private var rain = 0L
    private var group = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TagRepository(db)
        db.songDao().upsert((1L..5L).map { Song(id = it, uri = "content://$it", title = "song $it") })
        night = dao.insertTag(Tag(name = "night"))
        // A sub-tag of night: its songs carry night too.
        rain = dao.insertTag(Tag(name = "rain"))
        dao.insertTagEdge(TagParent(night, rain))
        group = dao.insertTag(Tag(name = "mood", isGroup = true))
        dao.insertLink(SongTag(1, night))
        dao.insertLink(SongTag(2, rain))
    }

    @After
    fun tearDown() = db.close()

    private suspend fun songsOf(tagId: Long) = dao.getSongIdsOfTag(tagId).toSet()

    @Test
    fun `adding reports only the songs that changed, and undoing takes exactly those off`() = runBlocking {
        // 1 has it already, 9 doesn't exist.
        val added = repo.setTagOnSongs(night, listOf(1L, 2L, 3L, 9L), attached = true)
        assertEquals(setOf(2L, 3L), added)
        assertEquals(setOf(1L, 2L, 3L), songsOf(night))

        repo.setTagOnSongs(night, added, attached = false)
        assertEquals(setOf(1L), songsOf(night))
        // The sub-tag's link is untouched.
        assertEquals(setOf(2L), songsOf(rain))
    }

    @Test
    fun `removing takes off direct links only, and undoing puts them back`() = runBlocking {
        dao.insertLink(SongTag(3, night))
        // 2 carries night only through rain; 4 not at all.
        val removed = repo.setTagOnSongs(night, listOf(1L, 2L, 3L, 4L), attached = false)
        assertEquals(setOf(1L, 3L), removed)
        assertEquals(emptySet<Long>(), songsOf(night))
        assertEquals(setOf(2L), songsOf(rain))

        assertEquals(setOf(1L, 3L), repo.setTagOnSongs(night, removed, attached = true))
        assertEquals(setOf(1L, 3L), songsOf(night))
    }

    @Test
    fun `a group is never attached`() = runBlocking {
        assertEquals(emptySet<Long>(), repo.setTagOnSongs(group, listOf(1L, 2L), attached = true))
        assertEquals(emptySet<Long>(), songsOf(group))
    }

    @Test
    fun `soloing a tag clears the others and can be undone`() = runBlocking {
        repo.setFilterState(rain, TagFilterState.Exclude)
        repo.setFilterState(group, TagFilterState.Require)

        val previous = repo.soloFilter(night)
        assertEquals(mapOf(rain to TagFilterState.Exclude, group to TagFilterState.Require), previous)
        assertEquals(
            mapOf(night to TagFilterState.Include.code, rain to 0, group to 0),
            dao.getAllTags().associate { it.id to it.filterState },
        )

        repo.restoreFilterStates(previous)
        assertEquals(
            mapOf(night to 0, rain to TagFilterState.Exclude.code, group to TagFilterState.Require.code),
            dao.getAllTags().associate { it.id to it.filterState },
        )
    }

    @Test
    fun `applying a combination sets exactly its tags and can be undone`() = runBlocking {
        repo.setFilterState(night, TagFilterState.Include)
        repo.setFilterState(group, TagFilterState.Exclude)

        // A tag deleted meanwhile (99) is skipped.
        val combination = mapOf(rain to TagFilterState.Require, group to TagFilterState.Include, 99L to TagFilterState.Exclude)
        val previous = repo.setFilter(combination)
        assertEquals(mapOf(night to TagFilterState.Include, group to TagFilterState.Exclude), previous)
        assertEquals(
            mapOf(night to 0, rain to TagFilterState.Require.code, group to TagFilterState.Include.code),
            dao.getAllTags().associate { it.id to it.filterState },
        )

        repo.restoreFilterStates(previous)
        assertEquals(
            mapOf(night to TagFilterState.Include.code, rain to 0, group to TagFilterState.Exclude.code),
            dao.getAllTags().associate { it.id to it.filterState },
        )
    }
}
