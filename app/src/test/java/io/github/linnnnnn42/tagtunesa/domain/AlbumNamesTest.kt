package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumNamesTest {
    private val path = "/storage/emulated/0/Music/Voice/memo.mp3"

    @Test
    fun `the folder's name is no album without a tag`() {
        assertNull(AlbumNames.choose(null, "Voice", path))
        assertNull(AlbumNames.choose(null, "Music", "/storage/emulated/0/Music/memo.mp3"))
    }

    @Test
    fun `an album tag counts even when it equals the folder's name`() {
        assertEquals("Voice", AlbumNames.choose("Voice", "Voice", path))
        assertEquals("Tagged", AlbumNames.choose("Tagged", "Voice", path))
    }

    @Test
    fun `another album from MediaStore fills in for a missing tag`() {
        assertEquals("Fantasy", AlbumNames.choose(null, "Fantasy", path))
        // Only the folder the file lies in, not one further up.
        assertEquals("Music", AlbumNames.choose(null, "Music", path))
        assertEquals("Voice", AlbumNames.choose(null, "Voice", path = ""))
    }

    @Test
    fun `blank and unknown albums from MediaStore are left out`() {
        assertNull(AlbumNames.choose(null, null, path))
        assertNull(AlbumNames.choose(null, " ", path))
        assertNull(AlbumNames.choose(null, "<unknown>", path))
    }

    @Test
    fun `only stand-ins are checked again`() {
        assertTrue(AlbumNames.isStandIn("Voice", path))
        assertFalse(AlbumNames.isStandIn("Fantasy", path))
    }
}
