package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagFilterTest {
    private val songs = (1L..6L).toList()
    private val byTag = mapOf(
        10L to setOf(1L, 2L, 3L), // rock
        20L to setOf(3L, 4L), // live
        30L to setOf(5L), // chill
    )

    private fun apply(vararg states: Pair<Long, TagFilterState>) =
        TagFilter.apply(songs, { it }, byTag, states.toMap())

    @Test
    fun `no included tag gives an empty playlist`() {
        assertEquals(emptyList<Long>(), apply())
        assertEquals(emptyList<Long>(), apply(20L to TagFilterState.Exclude))
    }

    @Test
    fun `included tags are unioned and excluded tags win`() {
        assertEquals(listOf(1L, 2L, 3L), apply(10L to TagFilterState.Include))
        assertEquals(listOf(1L, 2L, 3L, 5L), apply(10L to TagFilterState.Include, 30L to TagFilterState.Include))
        assertEquals(
            listOf(1L, 2L),
            apply(10L to TagFilterState.Include, 20L to TagFilterState.Exclude, 30L to TagFilterState.Neutral),
        )
    }

    @Test
    fun `required tags narrow the list down`() {
        // (rock or chill) and live
        assertEquals(listOf(3L), apply(10L to TagFilterState.Include, 30L to TagFilterState.Include, 20L to TagFilterState.Require))
        // Without included tags, required tags filter the whole library.
        assertEquals(listOf(3L, 4L), apply(20L to TagFilterState.Require))
        assertEquals(listOf(3L), apply(20L to TagFilterState.Require, 10L to TagFilterState.Require))
        assertEquals(listOf(4L), apply(20L to TagFilterState.Require, 10L to TagFilterState.Exclude))
        assertEquals(emptyList<Long>(), apply(20L to TagFilterState.Require, 30L to TagFilterState.Require))
    }

    @Test
    fun `state cycles neutral include require exclude`() {
        assertEquals(TagFilterState.Include, TagFilterState.Neutral.next())
        assertEquals(TagFilterState.Require, TagFilterState.Include.next())
        assertEquals(TagFilterState.Exclude, TagFilterState.Require.next())
        assertEquals(TagFilterState.Neutral, TagFilterState.Exclude.next())
        assertEquals(TagFilterState.Require, TagFilterState.fromCode(3))
        assertEquals(TagFilterState.Neutral, TagFilterState.fromCode(99))
    }

    @Test
    fun `nested tags count the songs of their descendants`() {
        // 40 Chinese -> 50 Cantonese, 60 Mandarin
        val nested = mapOf(40L to setOf(1L), 50L to setOf(2L, 3L), 60L to setOf(4L))
        val graph = TagGraph(listOf(40L, 50L, 60L), listOf(TagEdge(40, 50), TagEdge(40, 60)))
        fun apply(vararg states: Pair<Long, TagFilterState>) =
            TagFilter.apply(songs, { it }, nested, states.toMap(), graph)

        assertEquals(listOf(1L, 2L, 3L, 4L), apply(40L to TagFilterState.Include))
        assertEquals(listOf(1L, 4L), apply(40L to TagFilterState.Include, 50L to TagFilterState.Exclude))
        // Excluding a parent excludes its children's songs too.
        assertEquals(emptyList<Long>(), apply(50L to TagFilterState.Include, 40L to TagFilterState.Exclude))
    }
}

class TagNameValidatorTest {
    @Test
    fun `validation rules`() {
        val existing = listOf("Rock", "流行")
        assertEquals(TagNameError.Empty, TagNameValidator.validate("   ", existing))
        assertEquals(TagNameError.ContainsEmoji, TagNameValidator.validate("party 🎉", existing))
        assertEquals(TagNameError.ContainsEmoji, TagNameValidator.validate("love ❤️", existing))
        assertEquals(TagNameError.AlreadyExists, TagNameValidator.validate(" rock ", existing))
        assertEquals(TagNameError.TooLong(25), TagNameValidator.validate("a".repeat(25), existing))
        assertNull(TagNameValidator.validate("a".repeat(24), existing))
        assertNull(TagNameValidator.validate("日系、轻音乐（夜）", existing))
        // Renaming a tag to a different letter case of its own name is fine.
        assertNull(TagNameValidator.validate("ROCK", existing, renamingFrom = "Rock"))
        assertEquals(TagNameError.AlreadyExists, TagNameValidator.validate("流行", existing, renamingFrom = "Rock"))
    }
}

class SongSearchTest {
    private fun song(id: Long, title: String, artist: String? = null, lyrics: String? = null, added: Long = 0, duration: Long = 0) =
        Song(id = id, uri = "", title = title, artist = artist, lyricsSearchText = lyrics, dateAdded = added, durationMs = duration)

    private val songs = listOf(
        song(1, "Best Day Of My Life", "American Authors", "I had a dream so big and loud", added = 3, duration = 200),
        song(2, "外婆桥", "泠鸢yousa", "摇啊摇 摇到外婆桥", added = 1, duration = 100),
        song(3, "Glorious", null, null, added = 2, duration = 300),
    )

    @Test
    fun `search by selected fields`() {
        assertEquals(listOf(1L), SongSearch.filter(songs, "best", setOf(SearchField.Title), ArtistNames.Automatic).map { it.id })
        assertEquals(emptyList<Long>(), SongSearch.filter(songs, "yousa", setOf(SearchField.Title), ArtistNames.Automatic).map { it.id })
        assertEquals(listOf(2L), SongSearch.filter(songs, "YOUSA", setOf(SearchField.Title, SearchField.Artist), ArtistNames.Automatic).map { it.id })
        assertEquals(listOf(2L), SongSearch.filter(songs, "摇到", setOf(SearchField.Lyrics), ArtistNames.Automatic).map { it.id })
        assertEquals(3, SongSearch.filter(songs, "  ", setOf(SearchField.Lyrics), ArtistNames.Automatic).size)
    }

    @Test
    fun `sorting`() {
        assertEquals(listOf(1L, 3L, 2L), SongSearch.sort(songs, SortOrder.DateAdded).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), SongSearch.sort(songs, SortOrder.Duration).map { it.id })
        // Unknown artist last.
        assertEquals(3L, SongSearch.sort(songs, SortOrder.Artist).last().id)
        // Most played first, ties by the last play; never played last.
        val stats = mapOf(
            1L to SongPlayStats(1, playCount = 2, lastPlayedAt = 10),
            3L to SongPlayStats(3, playCount = 2, lastPlayedAt = 20),
        )
        assertEquals(listOf(3L, 1L, 2L), SongSearch.sort(songs, SortOrder.PlayCount, stats).map { it.id })
    }

    private val library = (1L..50L).map { song(it, "Song $it") }

    private fun shuffled(songs: List<Song>, seed: Long) =
        SongSearch.sort(songs, SortOrder.Shuffle, shuffleSeed = seed).map { it.id }

    @Test
    fun `shuffling with the same seed gives the same order`() {
        val order = shuffled(library, seed = 42)
        assertEquals(order, shuffled(library.reversed(), seed = 42))
        assertEquals(library.map { it.id }.toSet(), order.toSet())
        // Not the order the songs came in, nor by title.
        assertFalse(order == library.map { it.id })
        assertFalse(order == SongSearch.sort(library, SortOrder.Title).map { it.id })
    }

    @Test
    fun `shuffling with another seed gives another order`() {
        val orders = (1L..5L).map { shuffled(library, seed = it) }
        assertEquals(orders.size, orders.toSet().size)
    }

    @Test
    fun `a new song leaves the shuffled order of the others alone`() {
        val before = shuffled(library, seed = 7)
        val after = shuffled(library + song(51, "New song"), seed = 7)
        assertTrue(51L in after)
        assertEquals(before, after - 51L)
        // Nor does a changed title or play count.
        val renamed = library.map { if (it.id == 3L) it.copy(title = "Renamed") else it }
        assertEquals(before, shuffled(renamed, seed = 7))
    }
}

class CoverColorPickerTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `luminance formula`() {
        assertEquals(255, CoverColorPicker.luminance(rgb(255, 255, 255)))
        assertEquals(0, CoverColorPicker.luminance(rgb(0, 0, 0)))
        assertEquals(76, CoverColorPicker.luminance(rgb(255, 0, 0)))
    }

    @Test
    fun `dark background gets the lightest colors`() {
        val swatches = CoverSwatches(
            dominant = rgb(20, 20, 40),
            average = rgb(60, 60, 60),
            vibrant = rgb(200, 50, 50),
            darkVibrant = rgb(90, 10, 10),
            lightVibrant = rgb(250, 220, 220),
            darkMuted = rgb(40, 40, 40),
            lightMuted = rgb(230, 230, 230),
            muted = rgb(120, 120, 120),
        )
        val colors = CoverColorPicker.pick(swatches)
        assertEquals(swatches.dominant, colors.background)
        assertEquals(swatches.lightMuted, colors.title)
        assertEquals(swatches.lightVibrant, colors.lyrics)
        assertTrue(colors.byLuminance.zipWithNext().all { (a, b) -> a.luminance >= b.luminance })
    }

    @Test
    fun `unreadable text falls back to black or white`() {
        val grey = rgb(128, 128, 128)
        val colors = CoverColorPicker.pick(CoverSwatches(grey, grey, null, null, null, null, null, null))
        assertFalse(colors.title == grey)
        assertNull(CoverColorPicker.pick(null).background)
    }
}
