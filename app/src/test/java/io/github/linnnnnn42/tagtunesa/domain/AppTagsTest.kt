package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppTagsTest {
    private val untagged = AppTag.Untagged.id
    private val all = AppTag.AllSongs.id
    private val hidden = AppTag.HiddenFromTagi.id

    // Songs 1..6. Rock (10) with its sub-tag Punk (11); Jazz (20). Songs 5 and 6 carry no tag.
    private val songs = listOf(1L, 2L, 3L, 4L, 5L, 6L)
    private val rock = 10L
    private val punk = 11L
    private val jazz = 20L
    private val byTag = mapOf(rock to setOf(1L), punk to setOf(2L), jazz to setOf(3L, 4L))
    private val graph = TagGraph(listOf(rock, punk, jazz), listOf(TagEdge(rock, punk)))

    private fun apply(vararg states: Pair<Long, TagFilterState>) =
        TagFilter.apply(songs, { it }, byTag, states.toMap(), graph)

    @Test
    fun `including Untagged gives the songs without tags`() {
        assertEquals(listOf(5L, 6L), apply(untagged to TagFilterState.Include))
    }

    @Test
    fun `including All songs and excluding a tag gives everything but its songs, descendants too`() {
        assertEquals(listOf(3L, 4L, 5L, 6L), apply(all to TagFilterState.Include, rock to TagFilterState.Exclude))
    }

    @Test
    fun `excluding Untagged leaves a tag's songs as they were`() {
        assertEquals(listOf(3L, 4L), apply(untagged to TagFilterState.Exclude, jazz to TagFilterState.Include))
    }

    @Test
    fun `excluding Untagged alone gives nothing, like any exclude-only filter`() {
        assertEquals(emptyList<Long>(), apply(untagged to TagFilterState.Exclude))
    }

    @Test
    fun `including All songs alone gives the whole library`() {
        assertEquals(songs, apply(all to TagFilterState.Include))
    }

    @Test
    fun `All songs without Untagged gives the tagged songs`() {
        assertEquals(listOf(1L, 2L, 3L, 4L), apply(all to TagFilterState.Include, untagged to TagFilterState.Exclude))
        assertEquals(listOf(1L, 2L, 5L, 6L), apply(untagged to TagFilterState.Include, rock to TagFilterState.Include))
    }

    @Test
    fun `membership is worked out from the library and the user's tags`() {
        assertEquals(setOf(5L, 6L), AppTags.songIds(AppTag.Untagged, songs, byTag))
        assertEquals(songs.toSet(), AppTags.songIds(AppTag.AllSongs, songs, byTag))
        // Songs outside the library given don't count, and stray links to an app tag are ignored.
        assertEquals(setOf(5L), AppTags.songIds(AppTag.Untagged, listOf(1L, 5L), byTag + (untagged to setOf(5L))))
        // A map with the descendants' songs folded in gives the same answer.
        assertEquals(setOf(5L, 6L), AppTags.songIds(AppTag.Untagged, songs, graph.songIdsByTag(byTag)))
    }

    @Test
    fun `asking song by song gives the same members`() {
        val tagsBySong = HashMap<Long, MutableSet<Long>>()
        byTag.forEach { (tagId, ids) -> ids.forEach { tagsBySong.getOrPut(it) { HashSet() } += tagId } }
        // A stray link to an app tag doesn't make a song tagged.
        tagsBySong[6L] = mutableSetOf(untagged)
        AppTag.entries.forEach { tag ->
            assertEquals(
                AppTags.songIds(tag, songs, byTag + (untagged to setOf(6L))),
                songs.filterTo(LinkedHashSet()) { AppTags.contains(tag, tagsBySong[it].orEmpty()) },
            )
        }
    }

    @Test
    fun `taps go through the meaningful states only`() {
        assertEquals(TagFilterState.Include, AppTags.nextState(all, TagFilterState.Neutral))
        assertEquals(TagFilterState.Neutral, AppTags.nextState(all, TagFilterState.Include))
        assertEquals(TagFilterState.Include, AppTags.nextState(untagged, TagFilterState.Neutral))
        assertEquals(TagFilterState.Exclude, AppTags.nextState(untagged, TagFilterState.Include))
        assertEquals(TagFilterState.Neutral, AppTags.nextState(untagged, TagFilterState.Exclude))
        // A state it can't have (an old or odd rule) goes back to the start of the cycle.
        assertEquals(TagFilterState.Neutral, AppTags.nextState(all, TagFilterState.Exclude))
        // User tags keep their four states.
        assertEquals(TagFilterState.Require, AppTags.nextState(rock, TagFilterState.Include))
    }

    @Test
    fun `the tag that hides songs filters like a user's, and leaves songs untagged`() {
        // Song 1 has a tag of the user's too, song 5 only this one, song 9 isn't in the library.
        val links = byTag + (hidden to setOf(1L, 5L, 9L))
        fun apply(vararg states: Pair<Long, TagFilterState>) = TagFilter.apply(songs, { it }, links, states.toMap(), graph)

        assertEquals(setOf(1L, 5L), AppTags.songIds(AppTag.HiddenFromTagi, songs, links))
        assertEquals(setOf(5L, 6L), AppTags.songIds(AppTag.Untagged, songs, links))
        assertEquals(listOf(true, false), listOf(setOf(hidden), setOf(rock)).map { AppTags.contains(AppTag.HiddenFromTagi, it) })
        assertEquals(listOf(true, false), listOf(setOf(hidden), setOf(hidden, rock)).map { AppTags.contains(AppTag.Untagged, it) })

        assertEquals(listOf(1L, 5L), apply(hidden to TagFilterState.Include))
        assertEquals(listOf(1L), apply(rock to TagFilterState.Include, hidden to TagFilterState.Require))
        assertEquals(listOf(2L), apply(rock to TagFilterState.Include, hidden to TagFilterState.Exclude))
        assertEquals(listOf(6L), apply(untagged to TagFilterState.Include, hidden to TagFilterState.Exclude))
    }

    @Test
    fun `it goes through all four states`() {
        assertEquals(TagFilterState.Require, AppTags.nextState(hidden, TagFilterState.Include))
        assertEquals(TagFilterState.Exclude, AppTags.nextState(hidden, TagFilterState.Require))
        assertEquals(TagFilterState.Require, AppTags.longPressState(hidden, TagFilterState.Neutral))
    }

    @Test
    fun `a long press never requires a tag whose songs are worked out`() {
        assertEquals(TagFilterState.Require, AppTags.longPressState(rock, TagFilterState.Neutral))
        assertEquals(TagFilterState.Neutral, AppTags.longPressState(rock, TagFilterState.Exclude))
        assertEquals(TagFilterState.Include, AppTags.longPressState(untagged, TagFilterState.Neutral))
        assertEquals(TagFilterState.Neutral, AppTags.longPressState(untagged, TagFilterState.Exclude))
    }

    @Test
    fun `app tags are known by their fixed ids`() {
        assertEquals(AppTag.Untagged, AppTag.of(-1))
        assertEquals(AppTag.AllSongs, AppTag.of(-2))
        assertNull(AppTag.of(rock))
        assertEquals(AppTag.entries.size, AppTag.entries.map { it.id }.distinct().size)
    }

    @Test
    fun `their stored names can't be taken by a user tag`() {
        AppTag.entries.forEach { tag ->
            assertEquals(TagNameError.ContainsEmoji, TagNameValidator.validate(AppTag.storedName(tag), emptyList()))
        }
    }
}
