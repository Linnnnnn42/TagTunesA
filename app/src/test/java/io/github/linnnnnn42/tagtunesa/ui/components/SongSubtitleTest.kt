package io.github.linnnnnn42.tagtunesa.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SongSubtitleTest {
    private fun subtitle(artist: String?, album: String?) = songSubtitle(artist, album, unknownArtist = "Unknown artist")

    @Test
    fun `artist and album are joined by a middle dot`() {
        assertEquals("Jay Chou · Fantasy", subtitle("Jay Chou", "Fantasy"))
    }

    @Test
    fun `without an album the artist stands alone`() {
        assertEquals("Jay Chou", subtitle("Jay Chou", null))
        assertEquals("Jay Chou", subtitle("Jay Chou", " "))
    }

    @Test
    fun `a missing artist is named as unknown`() {
        assertEquals("Unknown artist · Fantasy", subtitle(null, "Fantasy"))
        assertEquals("Unknown artist", subtitle(null, null))
    }
}
