package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Open
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Own
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Placed
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Rejected
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.TakenOff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every rule for whose the tags on a playlist's songs are. The song with the id 1 is "a" on the platform, 2 is "b" and so on. */
class PlaylistPlanTest {
    private fun itemOf(song: Long) = ('a' + (song - 1).toInt()).toString()
    private fun known(vararg songs: Pair<Long, ImportedState>) = songs.map { (id, state) -> KnownItem(itemOf(id), id, state) }

    private fun plan(
        songs: List<Long>,
        known: List<KnownItem> = emptyList(),
        tagged: Set<Long> = emptySet(),
        elsewhere: Set<Long> = emptySet(),
        rejected: Set<String> = emptySet(),
        isOtherTag: Boolean = false,
        missing: List<String> = emptyList(),
        takenOffElsewhere: Set<Long> = emptySet(),
        undecided: Set<Long> = emptySet(),
        restored: Set<Long> = emptySet(),
    ) = PlaylistPlan.of(songs.map(::itemOf) + missing, songs.associateBy(::itemOf), rejected, known, tagged, elsewhere, takenOffElsewhere, undecided, restored, isOtherTag)

    private fun PlaylistPlan.states(added: Set<Long> = add, removed: Set<Long> = remove) =
        known(added, removed).associate { it.itemId to it.state }

    @Test
    fun `a new playlist puts its tag on songs without it, and those with it stay the user's`() {
        val plan = plan(listOf(1, 2), tagged = setOf(2, 3))
        assertEquals(setOf(1L), plan.add)
        assertEquals(setOf(2L), plan.kept)
        assertEquals(emptySet<Long>(), plan.remove)
        assertEquals(mapOf("a" to Placed, "b" to Own), plan.states())
    }

    @Test
    fun `an update adds what is new or found now`() {
        val plan = plan(listOf(1, 2, 3), known(1L to Placed, 3L to Open), tagged = setOf(1), missing = listOf("z"))
        assertEquals(setOf(2L, 3L), plan.add)
        assertEquals(mapOf("a" to Placed, "b" to Placed, "c" to Placed), plan.states())
    }

    @Test
    fun `only the playlist's own tags go with its songs`() {
        val plan = plan(listOf(1), known(1L to Placed, 2L to Placed, 3L to Own, 4L to TakenOff), tagged = setOf(1, 2, 3, 9))
        assertEquals(setOf(2L), plan.remove)
        assertEquals("the user's decision outlives the song's place in the playlist", mapOf("a" to Placed, "d" to TakenOff), plan.states())
    }

    @Test
    fun `without the removal they stay the playlist's, and come up again`() {
        val before = known(1L to Placed, 2L to Placed)
        val left = plan(listOf(1), before, tagged = setOf(1, 2)).known(emptySet(), removed = emptySet())
        assertEquals(before, left)
        assertEquals(setOf(2L), plan(listOf(1), left, tagged = setOf(1, 2)).remove)
        assertEquals("back in the playlist", emptySet<Long>(), plan(listOf(1, 2), left, tagged = setOf(1, 2)).remove)
    }

    @Test
    fun `a song the user took the tag off never gets it again`() {
        for (state in listOf(Placed, Own, TakenOff)) {
            val plan = plan(listOf(1), known(1L to state))
            assertEquals("$state", emptySet<Long>(), plan.add)
            assertEquals(setOf(1L), plan.takenOff)
            assertEquals(mapOf("a" to TakenOff), plan.states())
        }
        // Not when it left and came back either
        val left = plan(emptyList(), known(1L to Placed)).known(emptySet(), emptySet())
        assertEquals(setOf(1L), plan(listOf(1), left).takenOff)
        // Until they put it on themselves; then it is theirs.
        val back = plan(listOf(1), known(1L to TakenOff), tagged = setOf(1))
        assertEquals(setOf(1L), back.kept)
        assertEquals(mapOf("a" to Own), back.states())
    }

    @Test
    fun `where the user wants it again, it is put on as the playlist's`() {
        // 1 was taken off here, 2 through another playlist; 3 has it again by hand, 4 isn't in the playlist, 5 never had it.
        val plan = plan(
            listOf(1, 2, 3, 5, 6), known(1L to TakenOff, 3L to TakenOff, 4L to TakenOff, 6L to TakenOff), tagged = setOf(3),
            takenOffElsewhere = setOf(2), restored = setOf(1, 2, 3, 4),
        )
        assertEquals(setOf(1L, 2L, 5L), plan.add)
        assertEquals("they are still shown as such", setOf(1L, 2L, 6L), plan.takenOff)
        val states = mapOf("a" to Placed, "b" to Placed, "c" to Own, "d" to TakenOff, "e" to Placed, "f" to TakenOff)
        assertEquals(states, plan.states())
        assertEquals("what isn't done isn't forgotten", states - "e" + ("a" to TakenOff) + ("b" to TakenOff), plan.states(added = emptySet()))
    }

    @Test
    fun `taken off holds for a song whose file is back as another`() {
        val before = listOf(KnownItem("a", null, TakenOff), KnownItem("b", null, Placed))
        val plan = plan(listOf(1, 2), before)
        assertEquals(setOf(2L) to setOf(1L), plan.add to plan.takenOff)
        assertEquals(mapOf("a" to TakenOff, "b" to Placed), plan.states())
        assertEquals(setOf(1L, 2L), plan(listOf(1, 2), before, restored = setOf(1)).add)
    }

    @Test
    fun `taken off is kept for a song whose file is gone`() {
        val gone = KnownItem("a", null, TakenOff)
        assertEquals(listOf(gone), plan(emptyList(), listOf(gone), missing = listOf("a")).known(emptySet(), emptySet()))
        assertEquals(listOf(gone), plan(emptyList(), listOf(gone)).known(emptySet(), emptySet()))
    }

    @Test
    fun `a song wanted for none is remembered`() {
        val plan = plan(emptyList(), rejected = setOf("a"), missing = listOf("a", "b"))
        assertEquals(listOf(KnownItem("a", null, Rejected)), plan.known(emptySet(), emptySet()))
        assertEquals(mapOf("a" to Rejected), plan(emptyList(), listOf(KnownItem("a", null, Rejected))).states())
    }

    @Test
    fun `two playlists with one tag`() {
        // Both have the song: the first to lose it leaves the tag, the second takes it off.
        val first = plan(listOf(1), tagged = setOf(1), elsewhere = setOf(1))
        assertEquals(mapOf("a" to Placed), first.states())
        assertEquals(emptySet<Long>(), plan(emptyList(), known(1L to Placed), tagged = setOf(1), elsewhere = setOf(1)).remove)
        assertEquals(emptyMap<String, ImportedState>(), plan(emptyList(), known(1L to Placed), tagged = setOf(1), elsewhere = setOf(1)).states())
        assertEquals(setOf(1L), plan(emptyList(), known(1L to Placed), tagged = setOf(1)).remove)
    }

    @Test
    fun `what the user took off a song of another playlist with the tag holds here too`() {
        val plan = plan(listOf(1, 2, 3), known(2L to Open), tagged = setOf(3), takenOffElsewhere = setOf(1, 2, 3))
        assertEquals(emptySet<Long>(), plan.add)
        assertEquals(setOf(1L, 2L), plan.takenOff)
        assertEquals("put on again since", setOf(3L), plan.kept)
        assertEquals(mapOf("a" to TakenOff, "b" to TakenOff, "c" to Own), plan.states())
    }

    @Test
    fun `a song that may be in the playlist under another id hasn't left it`() {
        val before = known(1L to Placed, 2L to Placed, 3L to Own)
        val plan = plan(emptyList(), before, tagged = setOf(1, 2, 3), missing = listOf("z"), undecided = setOf(1, 3))
        assertEquals(setOf(2L), plan.remove)
        assertEquals("so it is known the next time", known(1L to Placed, 3L to Own), plan.known(emptySet(), setOf(2)))
    }

    @Test
    fun `one song that is two in the playlist goes with the last of them`() {
        val both = listOf(KnownItem("a", 1, Placed), KnownItem("b", 1, Placed))
        fun plan(vararg present: String) = PlaylistPlan.of(present.toList(), present.associateWith { 1L }, emptySet(), both, setOf(1), emptySet())
        assertEquals(emptySet<Long>(), plan("b").remove)
        assertEquals(listOf(KnownItem("b", 1, Placed)), plan("b").known(emptySet(), emptySet()))
        assertEquals(setOf(1L), plan().remove)
    }

    @Test
    fun `another tag starts anew, but for what was taken off`() {
        val plan = plan(listOf(1, 2, 3, 4), known(1L to Placed, 2L to Own, 3L to TakenOff, 5L to Placed), tagged = setOf(4), isOtherTag = true)
        assertEquals(setOf(1L, 2L), plan.add)
        assertEquals(setOf(3L), plan.takenOff)
        assertEquals(emptySet<Long>(), plan.remove)
        assertEquals(mapOf("a" to Placed, "b" to Placed, "c" to TakenOff, "d" to Own), plan.states())
    }

    @Test
    fun `what wasn't added in the end comes up again`() {
        val plan = plan(listOf(1, 2))
        assertEquals(mapOf("a" to Placed), plan.states(added = setOf(1)))
    }

    @Test
    fun `a playlist that shrank a lot looks cut short`() {
        assertTrue(PlaylistPlan.looksCutShort(before = 100, now = 30, removed = 0, had = 0))
        assertFalse(PlaylistPlan.looksCutShort(before = 100, now = 80, removed = 10, had = 60))
        assertTrue("as many, but others", PlaylistPlan.looksCutShort(before = 100, now = 100, removed = 13, had = 60))
        assertFalse("a short one", PlaylistPlan.looksCutShort(before = 4, now = 2, removed = 2, had = 4))
        assertTrue(PlaylistPlan.looksCutShort(before = 4, now = 1, removed = 0, had = 1))
        assertTrue("a part of a long one", PlaylistPlan.looksCutShort(before = 1000, now = 850, removed = 150, had = 1000))
        assertTrue(PlaylistPlan.looksCutShort(before = 1000, now = 1000, removed = 21, had = 1000))
        assertFalse(PlaylistPlan.looksCutShort(before = 1000, now = 980, removed = 20, had = 1000))
        assertFalse(PlaylistPlan.looksCutShort(before = 10, now = 20, removed = 0, had = 10))
    }
}
