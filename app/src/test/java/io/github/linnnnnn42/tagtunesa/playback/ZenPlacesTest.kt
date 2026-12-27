package io.github.linnnnnn42.tagtunesa.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ZenPlacesTest {
    private val preset = 7L

    @Test
    fun firstTimeStartsAtTheFirstSongWithoutShuffle() {
        assertEquals(ZenStart(0, 0L), ZenPlaces(Random(1)).startOf(preset, 20, shuffle = false))
    }

    @Test
    fun firstTimeStartsAtARandomSongWithShuffle() {
        val places = ZenPlaces(Random(1))
        val starts = (1..100).map { places.startOf(preset, 20, shuffle = true) }
        assertTrue(starts.all { it.positionMs == 0L && it.order == null && it.index in 0 until 20 })
        assertTrue(starts.map { it.index }.toSet().size > 10)
    }

    @Test
    fun againResumesWhereItWasLeft() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 5, 61_000L, order = null)
        assertEquals(ZenStart(5, 61_000L), places.startOf(preset, 20, shuffle = false))
    }

    @Test
    fun againWithShuffleGoesOnInTheSameOrder() {
        val places = ZenPlaces(Random(1))
        val order = listOf(3, 0, 4, 1, 2)
        places.leftAt(preset, 4, 12_000L, order)
        assertEquals(ZenStart(4, 12_000L, order), places.startOf(preset, 5, shuffle = true))
    }

    @Test
    fun orderIsLeftOutWhenShuffleIsTurnedOff() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 4, 12_000L, listOf(3, 0, 4, 1, 2))
        assertEquals(ZenStart(4, 12_000L), places.startOf(preset, 5, shuffle = false))
    }

    @Test
    fun shuffleTurnedOnSinceResumesTheSongAndShufflesTheRestAnew() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 4, 12_000L, order = null)
        assertEquals(ZenStart(4, 12_000L), places.startOf(preset, 5, shuffle = true))
    }

    @Test
    fun anOrderThatDoesNotFitIsNotUsed() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 1, 0L, listOf(1, 0, 2))
        assertNull(places.startOf(preset, 4, shuffle = true).order)
        // The song it was left at isn't in the order.
        places.leftAt(preset, 3, 0L, listOf(1, 0, 2))
        assertEquals(ZenStart(3, 0L), places.startOf(preset, 4, shuffle = true))
    }

    @Test
    fun aPlaceOutsideThePresetStartsAfresh() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 30, 5_000L, order = null)
        assertEquals(ZenStart(0, 0L), places.startOf(preset, 20, shuffle = false))
    }

    @Test
    fun playedThroughStartsAfresh() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 5, 61_000L, listOf(5, 0, 1, 2, 3, 4))
        places.playedThrough(preset)
        assertEquals(ZenStart(0, 0L), places.startOf(preset, 6, shuffle = false))
        places.leftAt(preset, 5, 61_000L, listOf(5, 0, 1, 2, 3, 4))
        places.playedThrough(preset)
        val start = places.startOf(preset, 6, shuffle = true)
        assertEquals(0L, start.positionMs)
        assertNull(start.order)
    }

    @Test
    fun removedSongsLeaveThePlaceAtTheSameSong() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 3, 9_000L, listOf(4, 3, 0, 2, 1))
        places.songsRemoved(preset, setOf(0, 4))
        assertEquals(ZenStart(2, 9_000L, listOf(2, 1, 0)), places.startOf(preset, 3, shuffle = true))
        places.songsRemoved(8L, setOf(0))
    }

    @Test
    fun aRemovedSongGivesWayToTheNext() {
        val places = ZenPlaces(Random(1))
        // In the shuffled order: 0 goes too, then comes 2.
        places.leftAt(preset, 3, 9_000L, listOf(4, 3, 0, 2, 1))
        places.songsRemoved(preset, setOf(0, 3))
        assertEquals(ZenStart(1, 0L, listOf(2, 1, 0)), places.startOf(preset, 3, shuffle = true))

        places.leftAt(preset, 1, 9_000L, order = null)
        places.songsRemoved(preset, setOf(1, 2))
        assertEquals(ZenStart(1, 0L), places.startOf(preset, 3, shuffle = false))

        // The last ones: played through.
        places.leftAt(preset, 1, 9_000L, listOf(2, 0, 1))
        places.songsRemoved(preset, setOf(1))
        assertNull(places.startOf(preset, 2, shuffle = true).order)
        places.leftAt(preset, 1, 9_000L, order = null)
        places.songsRemoved(preset, setOf(1, 2))
        assertEquals(ZenStart(0, 0L), places.startOf(preset, 1, shuffle = false))
    }

    @Test
    fun presetsArePlacedApart() {
        val places = ZenPlaces(Random(1))
        places.leftAt(preset, 5, 61_000L, order = null)
        assertEquals(ZenStart(0, 0L), places.startOf(8L, 20, shuffle = false))
        assertEquals(ZenStart(5, 61_000L), places.startOf(preset, 20, shuffle = false))
    }

    @Test
    fun aNewSessionStartsFresh() {
        ZenPlaces(Random(1)).leftAt(preset, 5, 61_000L, order = null)
        assertEquals(ZenStart(0, 0L), ZenPlaces(Random(1)).startOf(preset, 20, shuffle = false))
    }

    @Test
    fun afreshIsTheFirstSongOrARandomOne() {
        val places = ZenPlaces(Random(2))
        assertEquals(ZenStart(0, 0L), places.afresh(20, shuffle = false))
        assertTrue((1..100).map { places.afresh(20, shuffle = true).index }.toSet().size > 10)
        assertEquals(ZenStart(0, 0L), places.afresh(0, shuffle = true))
    }

    @Test
    fun afreshWithShuffleSkipsTheSongThatJustEnded() {
        val places = ZenPlaces(Random(3))
        val starts = (1..300).map { places.afresh(5, shuffle = true, after = 2).index }.toSet()
        assertEquals(setOf(0, 1, 3, 4), starts)
        assertEquals(ZenStart(0, 0L), places.afresh(1, shuffle = true, after = 0))
        assertEquals(ZenStart(0, 0L), places.afresh(5, shuffle = false, after = 0))
    }
}
