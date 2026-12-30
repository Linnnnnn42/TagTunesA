package io.github.linnnnnn42.tagtunesa.ui

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ArtistOrder
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The list of all artists: its two orders, its search, and how it knows which of them a filter has. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ArtistsViewModelTest {
    private val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
    private val viewModel = ArtistsViewModel(container)

    @After
    fun tearDown() {
        writeSettings { container.settings.setArtistOrder(ArtistOrder.SongCount) }
        viewModel.viewModelScope.cancel()
        container.appScope.cancel()
        container.database.close()
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun look(vararg artists: String) {
        runBlocking {
            container.database.songDao().upsert(
                artists.mapIndexed { i, artist ->
                    Song(id = i + 1L, uri = "content://$i", title = "Song $i", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
                },
            )
        }
        viewModel.viewModelScope.launch { viewModel.rows.collect {} }
        viewModel.viewModelScope.launch { viewModel.storedIds.collect {} }
        waitFor("the artists") { viewModel.rows.value?.list?.isNotEmpty() == true }
    }

    private fun names() = viewModel.rows.value!!.list.map { it.name }

    @Test
    fun `those with the most songs come first, or A to Z with Chinese names by pinyin`() {
        look("罗大佑", "罗大佑", "罗大佑", "Zard", "Zard", "陈奕迅", "Beyond", "1975")
        assertEquals(ArtistOrder.SongCount, viewModel.rows.value!!.order)
        // As many songs: by name.
        assertEquals(listOf("罗大佑", "Zard", "1975", "Beyond", "陈奕迅"), names())

        viewModel.setOrder(ArtistOrder.Name)
        waitFor("the other order") { viewModel.rows.value?.order == ArtistOrder.Name }
        assertEquals(listOf("1975", "Beyond", "陈奕迅", "罗大佑", "Zard"), names())
        assertEquals(listOf("#", "B", "C", "L", "Z"), viewModel.rows.value!!.list.map { it.letter })
    }

    @Test
    fun `a search finds a name however it is written`() {
        look("Lo Ta-You", "ＡＢＣ", "Zard")
        val rows = viewModel.rows.value!!
        assertEquals(listOf("Lo Ta-You"), rows.find("ta you").map { it.name })
        assertEquals(listOf("ＡＢＣ"), rows.find(" abc ").map { it.name })
        assertTrue(rows.find("nobody").isEmpty())
        assertEquals(3, rows.find("  ").size)
    }

    @Test
    fun `an artist with several names is there once, and is found by each of them`() {
        look("罗大佑", "罗大佑", "Lo Ta-You", "罗大佑/Lo Ta-You", "Luo Da You (罗大佑)", "Zard", "Zard", "Beyond")
        viewModel.viewModelScope.launch { viewModel.count.collect {} }
        fun row(name: String) = viewModel.rows.value!!.list.single { it.name == name }
        waitFor("the count") { viewModel.count.value == 5 }
        assertEquals(
            "only what may be the same",
            listOf("Luo Da You (罗大佑)"),
            runBlocking { viewModel.likelySame(row("罗大佑"), viewModel.rows.value!!) }.map { it.name },
        )

        viewModel.putUnder(row("罗大佑"), listOf(row("Lo Ta-You"), row("Luo Da You (罗大佑)")))
        waitFor("all as one") { viewModel.count.value == 3 && names() == listOf("罗大佑", "Zard", "Beyond") }
        val luo = row("罗大佑")
        assertEquals("a song with two of the names counts once", 5, luo.songCount)
        assertEquals(listOf("罗大佑" to 3, "Lo Ta-You" to 2, "Luo Da You (罗大佑)" to 1), luo.names.map { it.name to it.songCount })
        val rows = viewModel.rows.value!!
        assertEquals(listOf(luo), rows.find("ta you"))
        assertEquals("Lo Ta-You", luo.aliasFoundBy("ta you"))
        assertEquals(null, luo.aliasFoundBy("罗大佑"))
        assertTrue(runBlocking { viewModel.likelySame(luo, rows) }.isEmpty())

        viewModel.showAs(luo.aliases.first())
        waitFor("the other name") { names() == listOf("Lo Ta-You", "Zard", "Beyond") }
        assertEquals("L", row("Lo Ta-You").letter)
        assertTrue("whoever had it open finds it again", row("Lo Ta-You").hasKey(luo.key))
        viewModel.takeOut(row("Lo Ta-You").names.single { it.name == "罗大佑" })
        waitFor("two artists") { viewModel.count.value == 4 && row("罗大佑").songCount == 3 }
        assertEquals(listOf("Luo Da You (罗大佑)"), row("Lo Ta-You").aliases.map { it.name })
    }

    @Test
    fun `an artist in the filter is known by its row, and moves on with each tap there`() {
        look("Zard", "Beyond")
        val playing = PlayingViewModel(container, container.library.songs)
        val row = viewModel.rows.value!!.list.first { it.name == "Zard" }
        fun state() = viewModel.storedIds.value[row.key]?.let { playing.states.value[it] } ?: TagFilterState.Neutral
        try {
            listOf(
                false to TagFilterState.Include,
                false to TagFilterState.Require,
                false to TagFilterState.Exclude,
                false to TagFilterState.Neutral,
                true to TagFilterState.Require,
                true to TagFilterState.Neutral,
            ).forEach { (long, expected) ->
                assertTrue(state() != expected)
                playing.moveArtist(row.name, long)
                waitFor("$expected") { state() == expected }
            }
        } finally {
            playing.viewModelScope.cancel()
        }
    }
}
