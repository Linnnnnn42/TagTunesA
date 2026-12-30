package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What taps on the chips of the assistant's page make of its scope. */
class AiScopeTest {
    private val rock = 7L
    private val untagged = AppTag.Untagged.id

    @Test
    fun `taps and long presses move a chip on as in the Mix tab`() {
        var scope = AiScope.Untagged
        val states = List(4) { scope.moved(rock, long = false).also { scope = it }.stateOf(rock) }
        assertEquals(listOf(TagFilterState.Include, TagFilterState.Require, TagFilterState.Exclude, TagFilterState.Neutral), states)
        assertEquals("the other chips stay, and nothing is left of this one", AiScope.Untagged, scope)

        assertEquals(TagFilterState.Require, scope.moved(rock, long = true).stateOf(rock))
        assertEquals(AiScope(), scope.moved(untagged, long = true))
        assertEquals("it can't be required", TagFilterState.Exclude, scope.moved(untagged, long = false).stateOf(untagged))
    }

    @Test
    fun `a song picked alone and the chips let go of each other`() {
        val filter = AiScope.Untagged.moved(rock, long = false).movedArtist("Zard", long = false)
        val playing = filter.movedLone(LoneSong.Playing)
        assertEquals(AiScope(lone = LoneSong.Playing), playing)
        assertEquals(AiScope(lone = LoneSong.This), playing.movedLone(LoneSong.This))
        assertEquals("another tap", AiScope(), playing.movedLone(LoneSong.Playing))
        assertEquals(AiScope(mapOf(rock to TagFilterState.Include)), playing.moved(rock, long = false))
        assertEquals(null, playing.movedArtist("Zard", long = false).lone)
    }

    @Test
    fun `without the song it was opened for the default is chosen, and nothing else changes`() {
        assertEquals(AiScope.Untagged, AiScope(lone = LoneSong.This).orDefault(hasThis = false))
        assertEquals(AiScope(lone = LoneSong.This), AiScope(lone = LoneSong.This).orDefault(hasThis = true))
        // What plays may only be known a moment later.
        for (scope in listOf(AiScope(lone = LoneSong.Playing), AiScope(), AiScope.AllSongs)) {
            assertEquals(scope, scope.orDefault(hasThis = false))
        }
    }

    @Test
    fun `an artist is known by name however it is written, and keeps the id`() {
        val scope = AiScope().movedArtist("Zard", long = false).movedArtist("Beyond", long = true)
        assertEquals(TagFilterState.Include, scope.stateOfArtist("ZARD"))
        assertEquals(TagFilterState.Require, scope.stateOfArtist("beyond"))
        assertEquals(TagFilterState.Neutral, scope.stateOfArtist("Queen"))
        assertTrue(scope.states.keys.all(ArtistIds::isArtist))

        // By a chip or in the list, it is the same one; and one that is neutral again doesn't change the others' ids.
        val zard = AiScope.artistId(0)
        val without = scope.moved(zard, long = true)
        assertEquals(TagFilterState.Neutral, without.stateOfArtist("Zard"))
        assertEquals(TagFilterState.Require, without.stateOfArtist("Beyond"))
        assertEquals(scope, without.movedArtist("zard", long = false))
    }

    private fun shown(name: String, vararg others: String) =
        ShownArtists(ArtistNames.Automatic, listOf(StoredArtist(ArtistIds.FIRST, name, listOf(name, *others))))

    private fun chips(scope: AiScope) = scope.artistsById.map { (id, name) -> name to scope.stateOf(id) }

    @Test
    fun `names that are one artist now are one chip, with the state of the one they are under`() {
        val luo = shown("罗大佑", "Lo Ta-You", "Luo Da You")
        val both = AiScope().movedArtist("Lo Ta-You", long = false).movedArtist("Zard", long = false).movedArtist("罗大佑", long = true)
        val now = both.shownAs(luo)
        assertEquals(listOf("罗大佑" to TagFilterState.Require, "Zard" to TagFilterState.Include), chips(now))
        assertEquals("nothing is left of the other one", 2, now.states.size)
        assertEquals(now, now.shownAs(luo))
        assertEquals("as the list has it", TagFilterState.Require, now.stateOfArtist("罗大佑"))
        assertEquals(TagFilterState.Exclude, now.movedArtist("罗大佑", long = false).shownAs(luo).stateOfArtist("罗大佑"))

        // Without the parent, or with it neutral again, the first of the others counts.
        val others = AiScope().movedArtist("Luo Da You", long = false).movedArtist("Lo Ta-You", long = true)
        assertEquals(listOf("罗大佑" to TagFilterState.Include), chips(others.shownAs(luo)))
        val neutral = others.movedArtist("罗大佑", long = true).movedArtist("罗大佑", long = true)
        assertEquals(listOf("罗大佑" to TagFilterState.Include), chips(neutral.shownAs(luo)))
    }

    @Test
    fun `an artist chosen here follows the names it is shown with`() {
        val scope = AiScope().movedArtist("Lo Ta-You", long = false)
        val under = scope.shownAs(shown("罗大佑", "Lo Ta-You"))
        assertEquals(listOf("罗大佑" to TagFilterState.Include), chips(under))
        assertEquals(scope.states, under.states)
        assertEquals(listOf("Lo Ta-You" to TagFilterState.Include), chips(under.shownAs(shown("Lo Ta-You", "罗大佑"))))
        assertEquals("taken out before anything was tapped", scope, scope.shownAs(ShownArtists.Plain))
        // Once tapped it is the artist it was shown as, and there is still one chip.
        val both = scope.movedArtist("罗大佑", long = false).shownAs(shown("罗大佑", "Lo Ta-You")).movedArtist("罗大佑", long = false)
        assertEquals(listOf("罗大佑" to TagFilterState.Require), chips(both.shownAs(ShownArtists.Plain)))
    }
}
