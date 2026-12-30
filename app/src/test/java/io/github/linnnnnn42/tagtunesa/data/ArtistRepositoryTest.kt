package io.github.linnnnnn42.tagtunesa.data

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ArtistSplit
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.PlayingViewModel
import io.github.linnnnnn42.tagtunesa.ui.PresetsViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Artists in the filter and in a preset's rule, from the database up to what the tabs show. */
@RunWith(AndroidJUnit4::class)
class ArtistRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var container = AppContainer(app)
    private var playing = PlayingViewModel(container, container.library.songs)
    private var presets = PresetsViewModel(container, container.library.songs)

    @After
    fun tearDown() {
        writeSettings { container.settings.updateArtistNames { ArtistNames.Automatic } }
        close()
    }

    private fun close() {
        playing.viewModelScope.cancel()
        presets.viewModelScope.cancel()
        container.appScope.cancel()
        container.database.close()
    }

    /** As when the app is opened again. */
    private fun reopen() {
        close()
        container = AppContainer(app)
        playing = PlayingViewModel(container, container.library.songs)
        presets = PresetsViewModel(container, container.library.songs)
    }

    /** Lets what runs in the background come to [done]. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun waitForList(vararg ids: Long) =
        waitFor("${ids.toList()}, not ${playing.playlist.value.map { it.id }}") { playing.playlist.value.map { it.id }.toSet() == ids.toSet() }

    private fun addSongs(vararg artists: String) = runBlocking {
        container.database.songDao().upsert(
            artists.mapIndexed { i, artist ->
                Song(id = i + 1L, uri = "content://$i", title = "Song $i", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
            },
        )
    }

    private fun artist(name: String) = playing.artists.value.firstOrNull { it.name == name }

    @Test
    fun artistsFilterTogetherWithTagsAndComeBackWhenTheAppIsOpened() {
        addSongs("罗大佑", "罗大佑/周华健", "Aimer", "接个吻，开一枪")
        val live = runBlocking {
            container.tags.addTag("Live", songId = 2)
            container.tags.tags.first { it.isNotEmpty() }.single().id
        }
        playing.moveArtist("罗大佑", long = false)
        waitForList(1, 2)
        runBlocking { container.tags.setFilterState(live, TagFilterState.Exclude) }
        waitForList(1)
        assertEquals("no tag of the user's", listOf("Live"), runBlocking { container.tags.tags.first() }.map { it.name })
        assertEquals("not on songs", setOf(live), runBlocking { container.tags.songIdsByAnyTag.first() }.keys)

        waitFor("included") { artist("罗大佑")?.state == TagFilterState.Include }
        // Tapped round: it stays listed, neutral, so that it can be taken back.
        playing.cycle(artist("罗大佑")!!)
        waitFor("required") { artist("罗大佑")?.state == TagFilterState.Require }
        playing.longPress(artist("罗大佑")!!)
        waitFor("neutral") { artist("罗大佑")?.state == TagFilterState.Neutral }
        playing.moveArtist("aimer", long = true)
        waitForList(3)

        reopen()
        waitForList(3)
        // Read apart from the list.
        waitFor("the artist") { playing.artists.value.map { it.name } == listOf("aimer") }
    }

    @Test
    fun oneArtistIsStoredOnceAndOnlyWhenItIsUsed() = runBlocking {
        addSongs("Aimer", "ＡＩＭＥＲ", "Key")
        assertEquals(emptyList<Any>(), container.artists.stored.first())
        val id = container.artists.idOf("Aimer")
        assertEquals(id, container.artists.idOf("ａｉｍｅｒ"))
        assertEquals(ArtistIds.FIRST, id)
        assertEquals(mapOf(id to setOf(1L, 2L)), container.artists.songIdsByArtist.first())
        val nobody = container.artists.idOf("Nobody")
        assertEquals(setOf(id, nobody), container.artists.stored.first().map { it.id }.toSet())
        assertEquals(emptySet<Long>(), container.artists.songIdsByArtist.first { nobody in it }[nobody])
        // It is no tag that songs could carry.
        container.tags.setTagOnSong(3, id, attached = true)
        assertNull(container.tags.songIdsByAnyTag.first()[id])
    }

    @Test
    fun aPresetKeepsAnArtistWhoseSongsAreGoneOrWhoIsSplitOtherwise() {
        addSongs("罗大佑", "接个吻，开一枪", "Aimer")
        val id = runBlocking { container.artists.idOf("开一枪") }
        presets.create("Kiss", mapOf(id to TagFilterState.Include)) {}
        fun card() = presets.presets.value.singleOrNull()
        waitFor("its song") { card()?.songs?.map { it.id } == listOf(2L) }

        val text = "接个吻，开一枪"
        writeSettings { container.settings.updateArtistNames { ArtistNames(listOf(ArtistSplit(text, listOf(text)))) } }
        waitFor("no song") { card()?.songs?.isEmpty() == true }
        assertEquals(listOf("开一枪"), card()!!.ruleTags.map { it.name })
        reopen()
        waitFor("still there") { presets.loaded.value != null && card()?.ruleTags?.map { it.name } == listOf("开一枪") }
        writeSettings { container.settings.updateArtistNames { ArtistNames.Automatic } }
        waitFor("the song is back") { card()?.songs?.map { it.id } == listOf(2L) }

        presets.cycle(card()!!.id, card()!!.ruleTags.single().copy(state = TagFilterState.Exclude))
        waitFor("taken out") { card()?.rule?.isEmpty() == true }
        // In use by nothing now, it goes the next time the app is opened.
        reopen()
        waitFor("gone") { presets.loaded.value != null }
        assertEquals(emptyList<Any>(), runBlocking { container.artists.stored.first() })
        assertEquals(AppTag.entries.size, runBlocking { container.tags.appTagStates.first() }.size)
    }
}
