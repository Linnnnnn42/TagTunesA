package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderMovingTest {
    private val internal = "/storage/emulated/0"
    private val card = "/storage/1234-ABCD"

    @Test
    fun `a tag's name becomes one a folder can have`() {
        assertEquals("纯音乐", FolderMoving.folderName("纯音乐"))
        assertEquals("AC_DC", FolderMoving.folderName("AC/DC"))
        assertEquals("what_", FolderMoving.folderName(" what? "))
        // A dot in front would hide the folder and its songs; some storage drops one at the end.
        assertEquals("hidden", FolderMoving.folderName("..hidden. "))
        assertEquals("", FolderMoving.folderName(" .. "))
        assertEquals("a_b", FolderMoving.folderName("a\nb"))
        val long = FolderMoving.folderName("歌".repeat(200))
        assertEquals("歌".repeat(85), long)
    }

    @Test
    fun `a folder that is there already is taken, whatever its capitals`() {
        val existing = FolderMoving.targets(internal, listOf("$internal/Music/Voice/a.mp3"))
        assertEquals("$internal/Music/Voice", FolderMoving.target(internal, "voice", existing))
        assertEquals("$internal/Music/Inst", FolderMoving.target(internal, "Inst", existing))
        assertNull(FolderMoving.target(internal, " . ", existing))
    }

    @Test
    fun `only folders inside Music are offered`() {
        val paths = listOf(
            "$internal/Music/Voice/a.mp3", "$internal/Music/Voice/live/b.mp3", "$internal/Music/c.mp3",
            "$internal/AMusicF/qq-Inst/d.mp3", "$internal/MusicOld/e.mp3", "$card/Music/Card/f.mp3",
        )
        assertEquals(
            listOf(MoveTarget("$internal/Music/Voice", 2), MoveTarget("$internal/Music/Voice/live", 1)),
            FolderMoving.targets(internal, paths),
        )
        assertEquals(listOf(MoveTarget("$card/Music/Card", 1)), FolderMoving.targets(card, paths))
    }

    @Test
    fun `songs move on the volume most of them lie on`() {
        assertEquals(internal, FolderMoving.volumeFor(emptyList()))
        assertEquals(internal, FolderMoving.volumeFor(listOf("$card/Music/a.mp3", "$internal/Music/b.mp3")))
        assertEquals(card, FolderMoving.volumeFor(listOf("$card/a.mp3", "$card/b.mp3", "$internal/c.mp3")))
    }

    @Test
    fun `songs in the target or on another volume stay, the others are counted by folder`() {
        val target = "$internal/Music/纯音乐"
        val songs = listOf(
            SongLocation(1, "$internal/Music/Voice/a.mp3"),
            SongLocation(2, "$internal/Music/Voice/b.mp3"),
            SongLocation(3, "$internal/AMusicF/qq-Inst/c.mp3"),
            SongLocation(4, "$target/d.mp3"),
            SongLocation(5, "$target/sub/e.mp3"),
            // Only looks like the target.
            SongLocation(6, "$internal/Music/纯音乐2/f.mp3"),
            SongLocation(7, "$card/Music/g.mp3"),
            SongLocation(8, ""),
        )
        assertEquals(
            MovePreview(
                sources = listOf(
                    MoveSource("$internal/AMusicF/qq-Inst", setOf(3)),
                    MoveSource("$internal/Music/Voice", setOf(1, 2)),
                    MoveSource("$internal/Music/纯音乐2", setOf(6)),
                ),
                already = 2,
                elsewhere = 2,
            ),
            FolderMoving.preview(songs, target),
        )
    }

    @Test
    fun `where songs can be put back`() {
        assertTrue(FolderMoving.canReturnTo("$internal/Music/Voice", renames = false))
        assertTrue(FolderMoving.canReturnTo("$internal/Music", renames = false))
        assertTrue(FolderMoving.canReturnTo("$internal/AMusicF/qq-Inst", renames = true))
        assertTrue(FolderMoving.canReturnTo("$internal/Download", renames = true))
        assertFalse(FolderMoving.canReturnTo("$internal/AMusicF/qq-Inst", renames = false))
        assertFalse(FolderMoving.canReturnTo(internal, renames = true))
        assertFalse(FolderMoving.canReturnTo("$internal/Movies", renames = true))
        assertFalse(FolderMoving.isAudioFolder("$internal/AMusicF"))
        assertTrue(FolderMoving.isAudioFolder("$card/Music/x"))
    }

    @Test
    fun `a taken name gets a number`() {
        assertEquals(listOf("a.b.mp3", "a.b (1).mp3", "a.b (2).mp3"), FolderMoving.numbered("a.b.mp3").take(3).toList())
        assertEquals(listOf("a", "a (1)"), FolderMoving.numbered("a").take(2).toList())
        assertTrue(FolderMoving.mayBecome("a.mp3", "a (2).mp3"))
        assertFalse(FolderMoving.mayBecome("a.mp3", "ab.mp3"))
    }

    @Test
    fun `a name may get the extension of what is in the file`() {
        assertTrue(FolderMoving.mayBecome("a.mp3", "a.mp3.flac"))
        assertTrue(FolderMoving.mayBecome("a.mp3", "a.mp3 (1).flac"))
        assertFalse(FolderMoving.mayBecome("a.mp3", "a.flac"))
        assertFalse(FolderMoving.isNamed("a.mp3", "a.mp3.flac"))
        assertTrue(FolderMoving.isMisnamed("$internal/x/a.mp3", "$internal/x/a.mp3.flac"))
        assertFalse(FolderMoving.isMisnamed("$internal/x/a.mp3", "$internal/x/a (1).mp3"))
        assertFalse(FolderMoving.isMisnamed("$internal/x/a.mp3", "$internal/y/a.mp3.flac"))
    }

    private data class S(val path: String, val inMusic: Boolean = "/Music/" in path)

    private fun scope(target: String, folders: Set<String>?, vararg songs: S, all: Boolean = false) =
        LibraryFolders.scopeWith(target, songs.toList(), all, folders, { it.path }, { it.inMusic })

    @Test
    fun `the target joins the library where it isn't in it`() {
        val target = "$internal/Music/纯音乐"
        val voice = S("$internal/Music/Voice/a.mp3")
        val other = S("$internal/AMusicF/b.mp3")
        assertEquals(setOf("$internal/AMusicF", target), scope(target, setOf("$internal/AMusicF"), voice, other))
        assertNull(scope(target, setOf("$internal/Music"), voice, other))
        assertNull(scope(target, setOf("$internal/AMusicF"), voice, other, all = true))
        // Nothing chosen: every Music folder is in it.
        assertNull(scope(target, null, voice, other))
        // The chosen folder holds nothing, so the defaults show.
        assertNull(scope(target, setOf("$internal/gone"), voice, other))
    }

    @Test
    fun `the first song in Music doesn't hide those outside it`() {
        val target = "$internal/Music/纯音乐"
        val songs = arrayOf(S("$internal/AMusicF/a.mp3"), S("$card/b.mp3"))
        val scope = scope(target, null, *songs)
        assertEquals(setOf(internal, card), scope)
        val after = listOf(S("$target/a.mp3"), S("$card/b.mp3"))
        assertEquals(after, LibraryFolders.inLibrary(after, false, scope, { it.path }, { it.inMusic }))
        assertEquals(setOf(card, target), scope(target, null, S("$card/b.mp3")))
    }
}
