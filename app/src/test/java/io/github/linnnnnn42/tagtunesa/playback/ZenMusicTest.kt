package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which preset each block of a session has, as the user changes them. */
class ZenMusicTest {
    private fun preset(id: Long, vararg songs: Long) =
        ZenPlaylist(ZenPreset(id, "P$id"), songs.map { Song(id = it, uri = "content://$it", title = "Song $it") })

    private val a = preset(1, 11, 12)
    private val b = preset(2, 21)
    private val empty = preset(3)
    private val music = ZenMusic(mapOf(10L to a, 20L to b, 30L to empty))

    @Test
    fun onlyThePickedBlockChanges() {
        val changed = music.with(10, b)
        assertEquals(b, changed.of(10))
        assertEquals(b, changed.of(20))
        assertEquals(a, changed.with(20, a).of(20))
        assertEquals(b, changed.with(20, a).of(10))
        // The one it came from is left alone.
        assertEquals(a, music.of(10))
    }

    @Test
    fun noMusicAndAPresetWithoutSongsAreQuiet() {
        val none = music.with(10, ZenPick.None)
        assertNull(none.of(10))
        assertNull(none.presetOf(10))
        val quiet = music.with(10, empty)
        assertNull(quiet.of(10))
        assertEquals(empty.preset, quiet.presetOf(10))
        // A block quiet so far may have a preset.
        assertEquals(a, music.with(40, a).of(40))
    }

    @Test
    fun keepingTheMusicIsNeitherAPresetNorNoMusic() {
        assertFalse(music.keeps(10))
        assertFalse("not in it: no music", music.keeps(40))
        val keeps = music.with(10, ZenPick.Keep)
        assertTrue(keeps.keeps(10))
        assertNull(keeps.of(10))
        assertNull(keeps.presetOf(10))
        assertSame(keeps, keeps.with(10, ZenPick.Keep))
        assertTrue(keeps.without(setOf(11)).renumbered(mapOf(12L to 13L)).keeps(10))
        assertFalse(keeps.with(10, ZenPick.None).keeps(10))
        assertEquals(a, keeps.with(10, a).of(10))
    }

    @Test
    fun whatIsSetAlreadyChangesNothing() {
        assertSame(music, music.with(10, a))
        assertSame(music, music.with(10, preset(1, 12, 11)))
        assertSame(music, music.with(30, empty))
        assertSame(music, music.with(40, ZenPick.None))
        // It has songs by now.
        assertEquals(preset(3, 31), music.with(30, preset(3, 31)).of(30))
    }

    @Test
    fun aPresetKeepsItsSongsForTheSession() {
        // Sorted anew since: a place noted in it must stay the same song.
        val again = music.with(10, ZenPick.None).with(10, preset(1, 12, 11, 13))
        assertEquals(a.songs, again.of(10)?.songs)
    }

    @Test
    fun deletedSongsAreTakenOut() {
        assertEquals(mapOf(1L to setOf(1), 2L to setOf(0)), music.placesOf(setOf(12, 21, 99)))
        val left = music.without(setOf(12, 21))
        assertEquals(preset(1, 11), left.of(10))
        assertNull("none left", left.of(20))
        assertEquals(b.preset, left.presetOf(20))
        // Nor do they come back with the preset, unless it has other songs by now.
        assertEquals(preset(1, 11), left.with(10, ZenPick.None).with(10, preset(1, 11, 12)).of(10))
        assertEquals(preset(2, 22), left.with(20, preset(2, 22)).of(20))
    }
}
