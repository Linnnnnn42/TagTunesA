package io.github.linnnnnn42.tagtunesa.data

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class NotSameArtistsCodecTest {
    private fun mark(vararg names: String) = NotSameArtists(names.toSet())

    @Test
    fun `whatever the user said is kept, however much it is`() {
        val large = NotSameArtists((1..3_000).mapTo(HashSet()) { "Artist $it" } + "x".repeat(5_000))
        val many = (1..2_000).mapTo(HashSet()) { mark("A $it", "A $it (B)") } + large
        assertEquals(many, NotSameArtistsCodec.decode(NotSameArtistsCodec.encode(many).toString()))
        assertEquals(emptySet<Any>(), NotSameArtistsCodec.decode(null))
        assertEquals(emptySet<Any>(), NotSameArtistsCodec.decode("""{"a":1}"""))
    }

    @Test
    fun `a backup brings no more than is quick to go through`() {
        val usual = (1..500).map { mark("Artist $it", "Artist $it (Another name)", "Another name $it") }
        assertEquals(usual, NotSameArtistsCodec.fromBackup(NotSameArtistsCodec.encode(usual)))

        // All alike but for one name, so that each has to be compared with each by many names.
        val same = List(400) { "N$it" }
        val crafted = JSONArray(List(20_000) { JSONArray(same + "Other $it") })
        val some = NotSameArtistsCodec.fromBackup(crafted)
        assertTrue("${some.size}", some.size in 10..100)
        assertEquals(1_000, NotSameArtistsCodec.fromBackup(JSONArray(List(20_000) { JSONArray(listOf("A$it", "B$it")) })).size)
        val long = JSONArray(listOf(JSONArray(listOf("A", "B")), JSONArray(listOf("C", "x".repeat(1_000_000))), JSONArray(listOf("D", "E"))))
        assertEquals(listOf(mark("A", "B")), NotSameArtistsCodec.fromBackup(long))
    }

    @Test
    fun `several are added as one after the other`() {
        val here = listOf(mark("A", "B"), mark("C", "D", "E"), mark("F", "G"))
        val more = listOf(mark("a", "b"), mark("C", "D"), mark("F", "G", "H"), mark("I", "J"), mark("I", "J", "K"))
        val together = NotSameArtists.addAll(here, more)
        assertEquals(setOf(mark("A", "B"), mark("C", "D", "E"), mark("F", "G", "H"), mark("I", "J", "K")), together)
        assertEquals(together, more.fold(here.toSet(), NotSameArtists::add))
    }
}
