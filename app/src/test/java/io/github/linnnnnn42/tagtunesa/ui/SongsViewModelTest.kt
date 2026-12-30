package io.github.linnnnnn42.tagtunesa.ui

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a search started elsewhere has reached the list, so that its box may open over it. */
class SongsViewModelTest {
    private fun found(vararg ids: Long) = ids.map { Song(id = it, uri = "content://$it", title = "song $it") }

    private fun search(query: String, songs: List<Song>) = SongsViewModel.Search(query, setOf(SearchField.Title), songs)

    @Test
    fun `a search that finds the same songs as the one before is shown too`() = runBlocking {
        val search = MutableStateFlow(search("so", found(1, 2)))
        val shown = MutableStateFlow(search.value.songs)
        search.value = search("song", found(1, 2))
        shown.value = search.value.songs
        assertNotSame("the flow has kept the list it had", search.value.songs, shown.value)
        awaitShown(search, shown) { it.query == "song" }
    }

    @Test
    fun `it is waited for until its songs are there`() = runBlocking {
        val search = MutableStateFlow(search("", found(1, 2, 3)))
        val shown = MutableStateFlow(search.value.songs)
        val waiting = launch { awaitShown(search, shown) { it.query == "song 2" } }
        suspend fun isWaiting(): Boolean {
            repeat(10) { yield() }
            return waiting.isActive
        }
        assertTrue(isWaiting())
        search.value = search("song 2", found(2))
        assertTrue("the list still has the songs before", isWaiting())
        shown.value = search.value.songs
        assertFalse(isWaiting())
    }
}
