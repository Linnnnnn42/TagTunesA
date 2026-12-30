package io.github.linnnnnn42.tagtunesa.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.domain.AiTagRef
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.LibraryStep
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
            .addCallback(AppDatabase.AppTagRows)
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
    fun `tags on several songs change together, and undoing gives each song its own back`() = runBlocking {
        val hidden = AppTag.HiddenFromTagi.id
        listOf(SongTag(3, night), SongTag(1, hidden), SongTag(4, hidden)).forEach { dao.insertLink(it) }
        suspend fun all() = listOf(night, rain, hidden, group).associateWith { songsOf(it) }
        val before = all()
        val picked = setOf(1L, 2L, 3L, 9L)
        assertEquals(mapOf(night to 2, rain to 1, hidden to 1), repo.tagCountsOf(picked).first())

        val change = repo.changeTagsOnSongs(picked, mapOf(night to false, rain to true, hidden to true, group to true, 99L to true))
        assertEquals(mapOf(night to emptySet(), rain to setOf(1L, 2L, 3L), hidden to setOf(1L, 2L, 3L, 4L), group to emptySet()), all())
        assertEquals(mapOf(rain to 3, hidden to 3), repo.tagCountsOf(picked).first())
        assertEquals(3, change.songCount)

        // What the user does in between to other songs stays.
        repo.setTagOnSong(5, rain, attached = true)
        repo.undoTagChange(change)
        assertEquals(before + (rain to setOf(2L, 5L)), all())
    }

    @Test
    fun `undoing leaves out tags and songs that are gone or can't be tagged any more`() = runBlocking {
        val change = repo.changeTagsOnSongs(setOf(1L, 2L), mapOf(night to false, rain to false))
        db.songDao().deleteByIds(listOf(1))
        repo.setGroup(rain, true)
        repo.undoTagChange(change)
        assertEquals(emptySet<Long>(), songsOf(night) + songsOf(rain))
        assertEquals(0, repo.changeTagsOnSongs(setOf(2L, 3L), mapOf(night to false)).songCount)
    }

    @Test
    fun `a whole library is tagged at once, and its readers hear of it once`() = runBlocking {
        val ids = (1L..3_000L).toSet()
        db.songDao().upsert(ids.map { Song(id = it, uri = "content://$it", title = "song $it") })
        val heard = Channel<Map<Long, Int>>(Channel.UNLIMITED)
        val reader = launch { repo.tagCountsOf(ids).collect(heard::send) }
        assertEquals(mapOf(night to 1, rain to 1), heard.receive())
        val change = repo.changeTagsOnSongs(ids, mapOf(night to true, rain to true))
        assertEquals(mapOf(night to 3_000, rain to 3_000), heard.receive())
        repo.undoTagChange(change)
        assertEquals(mapOf(night to 1, rain to 1), heard.receive())
        reader.cancel()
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

    @Test
    fun `the app's own tags take part in the filter and come back on undo`() = runBlocking {
        repo.setFilterState(AppTag.Untagged.id, TagFilterState.Exclude)
        val previous = repo.setFilter(mapOf(AppTag.AllSongs.id to TagFilterState.Include, night to TagFilterState.Exclude))
        assertEquals(mapOf(AppTag.Untagged.id to TagFilterState.Exclude), previous)
        // One read gives both kinds of rows, in the same state of the table.
        val table = repo.tagTable.first()
        assertEquals(TagFilterState.Include, table.appStates[AppTag.AllSongs])
        assertEquals(TagFilterState.Exclude.code, table.tags.single { it.id == night }.filterState)
        assertEquals(listOf(night, rain, group), table.tags.map { it.id })
        assertEquals(
            mapOf(
                AppTag.AllSongs to TagFilterState.Include,
                AppTag.Untagged to TagFilterState.Neutral,
                AppTag.HiddenFromTagi to TagFilterState.Neutral,
            ),
            repo.appTagStates.first(),
        )

        repo.restoreFilterStates(previous)
        assertEquals(
            mapOf(
                AppTag.AllSongs to TagFilterState.Neutral,
                AppTag.Untagged to TagFilterState.Exclude,
                AppTag.HiddenFromTagi to TagFilterState.Neutral,
            ),
            repo.appTagStates.first(),
        )
        repo.resetFilterStates()
        assertEquals(TagFilterState.Neutral, repo.appTagStates.first()[AppTag.Untagged])
    }

    @Test
    fun `the app's own tags are never listed, edited or put on songs`() = runBlocking {
        val untagged = AppTag.Untagged.id
        assertEquals(listOf("night", "rain", "mood"), repo.tags.first().map { it.name })
        assertEquals(listOf(night, rain, group), dao.getAllTags().map { it.id })
        assertEquals(listOf(night, rain, group), repo.graph.first().tagIds)

        // A user tag may have the same name as one shown for the app's own.
        assertEquals(TagResult.Ok, repo.addTag("Untagged"))
        assertEquals(TagResult.Ok, repo.renameTag(untagged, "mine"))
        repo.setTagOnSong(1, untagged, attached = true)
        assertEquals(emptySet<Long>(), repo.setTagOnSongs(untagged, listOf(1L, 2L), attached = true))
        repo.replaceSongTags(mapOf(3L to setOf(untagged, night)))
        assertEquals(LinkResult.WouldCycle, repo.setTagParent(night, untagged, linked = true))
        assertEquals(emptyList<Any>(), repo.deleteTags(listOf(untagged)))

        assertEquals(emptyList<Long>(), dao.getSongIdsOfTag(untagged))
        assertEquals(setOf(night), tagsOf(3))
        assertEquals(emptyList<TagParent>(), dao.getTagEdges().filter { untagged in listOf(it.parentId, it.childId) })
        assertEquals(AppTag.entries.map { it.id }.toSet(), repo.appTagStates.first().keys.map { it.id }.toSet())
    }

    @Test
    fun `the tag that hides songs goes on songs and off them, one by one and many at once`() = runBlocking {
        repo.setTagOnSong(1, hidden, attached = true)
        assertEquals(setOf(night, hidden), repo.tagIdsOfSong(1).first())
        assertEquals(setOf(2L, 3L), repo.setTagOnSongs(hidden, listOf(1L, 2L, 3L, 9L), attached = true))
        assertEquals(setOf(1L, 2L, 3L), repo.hiddenSongIds.first())
        assertEquals((1L..5L).associateWith { it <= 3 }, repo.hiddenBySong())

        repo.setTagOnSong(3, hidden, attached = false)
        assertEquals(setOf(1L), repo.setTagOnSongs(hidden, listOf(1L, 4L), attached = false))
        assertEquals(setOf(2L), repo.hiddenSongIds.first())
        assertEquals(setOf(1L), songsOf(night))
    }

    @Test
    fun `it is none of the user's tags, and can't be made one`() = runBlocking {
        repo.setTagOnSongs(hidden, listOf(1L, 3L), attached = true)
        // Only what filters and works with a single tag sees it.
        assertEquals(mapOf(night to setOf(1L), rain to setOf(2L)), repo.songIdsByTag.first())
        assertEquals(mapOf(night to setOf(1L), rain to setOf(2L), hidden to setOf(1L, 3L)), repo.songIdsByAnyTag.first())
        assertEquals(listOf(night, rain, group), repo.tags.first().map { it.id })

        assertEquals(TagResult.Ok, repo.renameTag(hidden, "mine"))
        assertEquals(emptyList<Any>(), repo.deleteTags(listOf(hidden)))
        repo.setGroup(hidden, true)
        assertEquals(LinkResult.WouldCycle, repo.setTagParent(night, hidden, linked = true))
        assertEquals(LinkResult.WouldCycle, repo.setTagParent(hidden, night, linked = true))
        assertEquals("nor by its name", TagResult.Ok, repo.addTag("Hidden from Tagi", songId = 4))
        assertEquals(setOf(1L, 3L), repo.hiddenSongIds.first())
        val row = dao.observeTagRows().first().single { it.id == hidden }
        assertEquals(AppTag.storedName(AppTag.HiddenFromTagi), row.name)
        assertEquals(false, row.isGroup)
    }

    @Test
    fun `what Tagi changes, and undoing it, leaves the tag that hides songs as it is`() = runBlocking {
        repo.setTagOnSongs(hidden, listOf(1L, 3L), attached = true)
        // Overwriting a song's tags, or trying to put this one on or merge something into it.
        val previous = repo.replaceSongTags(mapOf(1L to setOf(rain), 2L to setOf(hidden, night)))
        assertEquals(mapOf(1L to setOf(night), 2L to setOf(rain)), previous)
        assertEquals(setOf(rain, hidden), repo.tagIdsOfSong(1).first())
        assertEquals(setOf(night), repo.tagIdsOfSong(2).first())
        assertEquals(emptyMap<Long, Any>(), repo.addTagsReplacingAncestors(mapOf(4L to setOf(hidden))))

        val here = AiTagRef.Existing(hidden, "Hidden from Tagi")
        val snapshot = repo.applyLibraryEdits(
            listOf(
                LibraryStep.Rename(here, "Hidden from Tagi", "x"),
                LibraryStep.Merge(listOf(here), listOf(""), AiTagRef.Existing(night, "night"), "night", false, false, emptyList(), 0),
                LibraryStep.Merge(listOf(AiTagRef.Existing(rain, "rain")), listOf(""), here, "", false, false, emptyList(), 0),
                LibraryStep.Delete(here, "", 0, 0),
                LibraryStep.Delete(AiTagRef.Existing(night, "night"), "night", 1, 0),
            ),
        )
        assertEquals(setOf(1L, 3L), repo.hiddenSongIds.first())
        assertEquals(listOf(rain, group), repo.tags.first().map { it.id })

        // The user changes their mind about two songs before undoing: that stands.
        repo.setTagOnSong(1, hidden, attached = false)
        repo.setTagOnSong(4, hidden, attached = true)
        repo.replaceSongTags(previous)
        repo.restoreLibrary(snapshot)
        assertEquals(setOf(3L, 4L), repo.hiddenSongIds.first())
        assertEquals(setOf(2L), songsOf(night))
    }

    private val hidden = AppTag.HiddenFromTagi.id

    private suspend fun tagsOf(songId: Long) = dao.getTagIdsOfSong(songId).toSet()

    @Test
    fun `adding a child replaces the parent, and two adds undo in either order`() = runBlocking {
        val snow = dao.insertTag(Tag(name = "snow"))
        dao.insertTagEdge(TagParent(night, snow))
        // Song 1 carries night directly; it is found for rain, then for snow.
        val first = repo.addTagsReplacingAncestors(mapOf(1L to setOf(rain)))
        assertEquals(setOf(rain), tagsOf(1))
        val second = repo.addTagsReplacingAncestors(mapOf(1L to setOf(snow)))
        assertEquals(setOf(rain, snow), tagsOf(1))

        repo.undoAddedTags(first)
        assertEquals(setOf(night, snow), tagsOf(1))
        repo.undoAddedTags(second)
        assertEquals(setOf(night), tagsOf(1))

        // The other order.
        val again1 = repo.addTagsReplacingAncestors(mapOf(1L to setOf(rain)))
        val again2 = repo.addTagsReplacingAncestors(mapOf(1L to setOf(snow)))
        repo.undoAddedTags(again2)
        assertEquals(setOf(rain), tagsOf(1))
        repo.undoAddedTags(again1)
        assertEquals(setOf(night), tagsOf(1))
    }

    @Test
    fun `adding skips groups and songs that would not change`() = runBlocking {
        // Song 2 has rain already; a group never goes on a song.
        val changed = repo.addTagsReplacingAncestors(mapOf(2L to setOf(rain), 3L to setOf(group)))
        assertEquals(emptyMap<Long, Any>(), changed)
        assertEquals(setOf(rain), tagsOf(2))
        assertEquals(emptySet<Long>(), tagsOf(3))
    }
}
