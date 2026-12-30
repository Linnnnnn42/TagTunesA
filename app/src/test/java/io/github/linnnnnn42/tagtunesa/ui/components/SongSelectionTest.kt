package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.runtime.saveable.SaverScope
import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stays picked as the list and the library change. */
class SongSelectionTest {
    private fun song(id: Long, folder: String = "Album $id") =
        Song(id = id, uri = "content://$id", filename = "01.flac", path = "/Music/$folder/01.flac", title = "song $id")
    private fun songs(ids: Iterable<Long>) = ids.map { song(it) }

    private val library = songs(1L..10L)
    private val selection = SongSelection()

    @Test
    fun `songs of several searches are picked, and all shown are let go of again`() {
        selection.start(library[0])
        assertTrue(selection.isOn)
        val found = songs(4L..6L)
        assertFalse(selection.hasAll(found))
        selection.toggle(found[1])
        selection.toggleAll(found)
        assertTrue(selection.hasAll(found))
        assertEquals(setOf(1L, 4L, 5L, 6L), selection.ids)

        val others = songs(5L..7L)
        assertFalse("one of these isn't", selection.hasAll(others))
        selection.toggleAll(others)
        assertEquals(setOf(1L, 4L, 5L, 6L, 7L), selection.ids)
        selection.toggleAll(others)
        assertEquals(setOf(1L, 4L), selection.ids)
        assertEquals(listOf(4L, 1L), selection.songs(library.asReversed()).map { it.id })

        assertFalse("a search without results", selection.hasAll(emptyList()))
        selection.toggle(library[0])
        selection.toggle(library[3])
        assertTrue("with none picked it goes on", selection.isOn)
        selection.keepOnly(library)
        assertTrue(selection.isOn)
    }

    @Test
    fun `songs that leave the library are let go of, and it is over without any left`() {
        selection.start(library[0])
        selection.toggleAll(songs(1L..4L))
        selection.isTagging = true
        // Another song under a picked id isn't one to delete, even before the selection has heard of it.
        assertEquals(listOf(1L, 4L), selection.songs(listOf(song(1), song(3, "Other"), song(4))).map { it.id })
        // 2 is gone, 3 has become the id of a file of the same name elsewhere, and only the tags of 4 have changed.
        selection.keepOnly(listOf(song(9), song(4).copy(title = "x", size = 5), song(3, "Other"), song(1, "ALBUM 1")))
        assertEquals(setOf(1L, 4L), selection.ids)
        assertTrue(selection.isOn)

        selection.keepOnly(library.drop(4))
        assertFalse(selection.isOn)
        assertFalse(selection.isTagging)
        assertEquals(0, selection.count)
        selection.start(library[0])
        assertEquals("nothing of before", setOf(1L), selection.ids)
    }

    @Test
    fun `it is saved with the page`() {
        selection.start(library[2])
        selection.toggle(library[7])
        selection.isTagging = true
        val saved = with(SongSelection.Saver) { SaverScope { true }.save(selection) }!!
        val restored = SongSelection.Saver.restore(saved)!!
        assertTrue(restored.isOn && restored.isTagging)
        restored.keepOnly(library)
        assertEquals(setOf(3L, 8L), restored.ids)
        restored.keepOnly(listOf(song(3), song(8, "Other")))
        assertEquals(setOf(3L), restored.ids)
    }
}
