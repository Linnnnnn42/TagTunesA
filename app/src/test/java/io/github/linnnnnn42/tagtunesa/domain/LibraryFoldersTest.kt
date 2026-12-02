package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders.Check
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFoldersTest {
    private val internal = "/storage/emulated/0"
    private val card = "/storage/1234-ABCD"
    private val paths = listOf(
        "$internal/Music/华语/a.mp3",
        "$internal/Music/华语/b.flac",
        "$internal/Music/c.mp3",
        "$internal/Download/d.mp3",
        "$card/Music/e.mp3",
        "/data/odd/f.mp3",
    )

    @Test
    fun `the volume is the storage root, internal or not`() {
        assertEquals(internal, LibraryFolders.volumeOf("$internal/Music/a.mp3"))
        assertEquals(card, LibraryFolders.volumeOf("$card/a.mp3"))
        assertNull(LibraryFolders.volumeOf("/data/odd/f.mp3"))
        assertTrue(LibraryFolders.isInternal(internal))
        assertFalse(LibraryFolders.isInternal(card))
    }

    @Test
    fun `the tree counts songs per folder, internal storage first, folders by name`() {
        val tree = LibraryFolders.tree(paths)
        assertEquals(
            listOf(
                internal to 4, "$internal/Download" to 1, "$internal/Music" to 3, "$internal/Music/华语" to 2,
                card to 1, "$card/Music" to 1,
            ),
            tree.map { it.path to it.songCount },
        )
        assertEquals(listOf(0, 1, 1, 2, 0, 1), tree.map { it.depth })
        assertEquals("$internal/Music", tree.single { it.name == "华语" }.parent)
    }

    @Test
    fun `a folder that is only a way through shares a row with its single subfolder`() {
        val tree = LibraryFolders.tree(
            listOf(
                "$internal/Labs/lab01/Dia/out/x/a.mp3",
                "$internal/Labs/lab01/Dia/out/y/b.mp3",
                "$internal/Labs/lab01/Dia/out/y/c.mp3",
                "$internal/Music/华语/d.mp3",
                "$internal/Music/e.mp3",
            ),
        )
        assertEquals(
            listOf(
                Triple(internal, "0", 0),
                Triple("$internal/Labs", "Labs/lab01/Dia/out", 1),
                Triple("$internal/Labs/lab01/Dia/out/x", "x", 2),
                Triple("$internal/Labs/lab01/Dia/out/y", "y", 2),
                // Music has songs of its own, so it keeps its own row.
                Triple("$internal/Music", "Music", 1),
                Triple("$internal/Music/华语", "华语", 2),
            ),
            tree.map { Triple(it.path, it.name, it.depth) },
        )
        assertEquals(3, tree[1].songCount)
        assertEquals("$internal/Labs", tree[2].parent)
        // A Music folder that is only a way through is still chosen by default.
        val onlyWayThrough = LibraryFolders.tree(listOf("$internal/Music/华语/d.mp3"))
        assertEquals("Music/华语", onlyWayThrough[1].name)
        assertEquals(setOf("$internal/Music"), LibraryFolders.defaults(onlyWayThrough))
    }

    @Test
    fun `without songs in any Music folder, every volume by default, and every song`() {
        val tree = LibraryFolders.tree(listOf("$internal/Download/a.mp3", "$card/Songs/b.mp3"))
        assertEquals(setOf(internal, card), LibraryFolders.defaults(tree))

        data class S(val name: String, val inMusic: Boolean)
        val none = listOf(S("a", false), S("b", false))
        assertEquals(none, LibraryFolders.defaultSongs(none) { it.inMusic })
        val some = none + S("c", true)
        assertEquals(listOf(S("c", true)), LibraryFolders.defaultSongs(some) { it.inMusic })
    }

    @Test
    fun `by default the Music folder of every volume`() {
        assertEquals(setOf("$internal/Music", "$card/Music"), LibraryFolders.defaults(LibraryFolders.tree(paths)))
    }

    @Test
    fun `a folder includes its subfolders, not a sibling sharing its name's start`() {
        val chosen = setOf("$internal/Music")
        assertTrue(LibraryFolders.contains(chosen, "$internal/Music/华语/a.mp3"))
        assertFalse(LibraryFolders.contains(chosen, "$internal/Musicals/a.mp3"))
        assertFalse(LibraryFolders.contains(chosen, "$card/Music/e.mp3"))
    }

    @Test
    fun `checkboxes show chosen, inherited and partly chosen folders`() {
        val chosen = setOf("$internal/Music/华语")
        assertEquals(Check.On, LibraryFolders.check(chosen, "$internal/Music/华语"))
        assertEquals(Check.Partial, LibraryFolders.check(chosen, "$internal/Music"))
        assertEquals(Check.Partial, LibraryFolders.check(chosen, internal))
        assertEquals(Check.Off, LibraryFolders.check(chosen, "$internal/Download"))
        assertEquals(Check.Inherited, LibraryFolders.check(setOf(internal), "$internal/Music"))
    }

    @Test
    fun `choosing a folder replaces the ones below it, and the last one can't be dropped`() {
        val tree = LibraryFolders.tree(paths)
        val sub = "$internal/Music/华语"
        val download = "$internal/Download"
        assertEquals(setOf("$internal/Music"), LibraryFolders.toggle(setOf(sub), "$internal/Music", tree))
        assertEquals(setOf(sub, download), LibraryFolders.toggle(setOf(sub), download, tree))
        assertEquals(setOf(download), LibraryFolders.toggle(setOf(sub, download), sub, tree))
        assertEquals(setOf(sub), LibraryFolders.toggle(setOf(sub), sub, tree))
        assertFalse(LibraryFolders.canToggle(setOf(sub), sub, tree))
    }

    @Test
    fun `dropping a folder included through a parent keeps everything else under that parent`() {
        val tree = LibraryFolders.tree(paths)
        // The whole internal storage, then Download dropped: Music stays.
        assertEquals(setOf("$internal/Music"), LibraryFolders.toggle(setOf(internal), "$internal/Download", tree))
        // Music has songs of its own, which can't be kept without 华语 below it: unchanged.
        assertEquals(setOf(internal), LibraryFolders.toggle(setOf(internal), "$internal/Music/华语", tree))
        // Two levels down through folders without songs of their own: everything beside each step.
        val deep = LibraryFolders.tree(
            listOf("$internal/A/x/1.mp3", "$internal/A/y/2.mp3", "$internal/B/3.mp3"),
        )
        assertEquals(
            setOf("$internal/A/y", "$internal/B"),
            LibraryFolders.toggle(setOf(internal), "$internal/A/x", deep),
        )
        // Other chosen folders are kept.
        assertEquals(
            setOf("$internal/Music", "$card/Music"),
            LibraryFolders.toggle(setOf(internal, "$card/Music"), "$internal/Download", tree),
        )
        // Nothing would be left: unchanged.
        val single = LibraryFolders.tree(listOf("$internal/Music/a.mp3", "$internal/Music/b.mp3"))
        assertEquals(setOf(internal), LibraryFolders.toggle(setOf(internal), "$internal/Music", single))
    }
}
