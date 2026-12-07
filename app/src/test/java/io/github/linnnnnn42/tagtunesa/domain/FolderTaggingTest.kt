package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTaggingTest {
    private val music = "/storage/emulated/0/Music"
    private val songs = listOf(
        SongLocation(1, "$music/华语/a.mp3"),
        SongLocation(2, "$music/华语/live/b.mp3"),
        SongLocation(3, "$music/c.mp3"),
        SongLocation(4, "/storage/emulated/0/Download/d.mp3"),
        // A sibling whose name starts like a chosen folder is not inside it.
        SongLocation(5, "$music/华语2/e.mp3"),
        // No path: in no folder.
        SongLocation(6, ""),
    )
    private val tree = LibraryFolders.tree(songs.map { it.path })

    @Test
    fun `a chosen folder brings its subfolders' songs`() {
        assertEquals(setOf(1L, 2L), FolderTagging.songsIn(setOf("$music/华语"), songs))
        assertEquals(setOf(1L, 2L, 3L, 5L), FolderTagging.songsIn(setOf(music), songs))
        assertEquals(setOf(2L, 4L), FolderTagging.songsIn(setOf("$music/华语/live", "/storage/emulated/0/Download"), songs))
        assertEquals(emptySet<Long>(), FolderTagging.songsIn(emptySet(), songs))
    }

    @Test
    fun `each folder counts its tagged songs, subfolders included`() {
        val counts = FolderTagging.counts(tree, songs, carrying = setOf(2L, 3L, 4L))
        assertEquals(FolderTagCount(tagged = 2, total = 4), counts[music])
        assertEquals(FolderTagCount(tagged = 1, total = 2), counts["$music/华语"])
        assertEquals(FolderTagCount(tagged = 1, total = 1), counts["$music/华语/live"])
        assertEquals(FolderTagCount(tagged = 0, total = 1), counts["$music/华语2"])
        assertEquals(FolderTagCount(tagged = 3, total = 5), counts["/storage/emulated/0"])
        // Every row of the tree has a count.
        assertTrue(tree.all { it.path in counts })
    }

    @Test
    fun `a row standing for a chain of folders counts the songs below its bottom`() {
        val chain = listOf(SongLocation(1, "/storage/emulated/0/Labs/lab01/out/a.mp3"))
        val chainTree = LibraryFolders.tree(chain.map { it.path })
        val row = chainTree.single { !it.isVolume }
        assertEquals("Labs/lab01/out", row.name)
        assertEquals(FolderTagCount(1, 1), FolderTagging.counts(chainTree, chain, setOf(1L))[row.path])
        assertEquals(setOf(1L), FolderTagging.songsIn(setOf(row.path), chain))
    }

    @Test
    fun `the plan tells direct from inherited`() {
        // 1 carries the tag directly, 2 only through a sub-tag, 3 both ways, 5 not at all.
        val plan = FolderTagging.plan(
            folders = setOf(music),
            songs = songs,
            direct = setOf(1L, 3L, 4L),
            carrying = setOf(1L, 2L, 3L, 4L),
        )
        assertEquals(4, plan.songCount)
        assertEquals(setOf(2L, 5L), plan.toAdd)
        assertEquals(setOf(1L, 3L), plan.toRemove)
        assertEquals(setOf(2L), plan.inheritedOnly)
    }

    @Test
    fun `the picker may empty its choice, the library scope may not`() {
        val chosen = setOf("$music/华语")
        assertEquals(emptySet<String>(), LibraryFolders.toggle(chosen, "$music/华语", tree, keepOne = false))
        assertEquals(chosen, LibraryFolders.toggle(chosen, "$music/华语", tree))
    }
}
