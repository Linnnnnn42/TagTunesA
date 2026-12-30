package io.github.linnnnnn42.tagtunesa.ui

import android.os.Bundle
import android.os.Parcel
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The jumps between the app's pages, and what is left of them after the activity was recreated. */
@RunWith(AndroidJUnit4::class)
class AppNavigationTest {
    private val song = Song(id = 1, uri = "content://1", title = "Gymnopédie No. 1", artist = "Erik Satie")

    @Test
    fun startsOnThePresetsWithNothingOpen() {
        val nav = AppNavigation()
        assertEquals(Tab.Presets, nav.tab)
        assertNull(nav.openPresetId)
        assertFalse(nav.tabsCovered)
    }

    @Test
    fun eachPageOverTheTabsCoversThem() {
        assertTrue(AppNavigation(playerOpen = true).tabsCovered)
        assertTrue(AppNavigation(settingsOpen = true).tabsCovered)
        assertTrue(AppNavigation(aiOpen = true).tabsCovered)
        assertTrue(AppNavigation(zenOpen = true).tabsCovered)
        // The preset's page and the artists' belong to their tabs: the mini player stays over them.
        assertFalse(AppNavigation(openPresetId = 7).tabsCovered)
        assertFalse(AppNavigation(artistsOpen = true).tabsCovered)
    }

    @Test
    fun opensAPresetFromAnotherTab() {
        val nav = AppNavigation(tab = Tab.Playing)
        nav.openPreset(7, editRule = true)
        assertEquals(Tab.Presets, nav.tab)
        assertEquals(7L, nav.openPresetId)
        assertTrue(nav.openPresetEdit)
        nav.openPreset(8, editRule = false)
        assertEquals(8L, nav.openPresetId)
        assertFalse(nav.openPresetEdit)
    }

    @Test
    fun tagiForgetsWhatItWasOpenedForBefore() {
        val nav = AppNavigation()
        nav.openAi(song = song)
        assertTrue(nav.aiOpen)
        assertEquals(song, nav.aiSong)
        assertNull(nav.aiTag)
        nav.openAi(tagId = 3)
        assertNull(nav.aiSong)
        assertEquals(3L, nav.aiTag)
        nav.openAi()
        assertNull(nav.aiSong)
        assertNull(nav.aiTag)
    }

    @Test
    fun thePlayerStepsAsideForTheZenNotification() {
        val nav = AppNavigation(playerOpen = true)
        nav.openZenFromNotification()
        assertTrue(nav.zenOpen)
        assertFalse(nav.playerOpen)
    }

    @Test
    fun aSessionInThePlayerLeavesTheAppUnderIt() {
        val nav = AppNavigation(zenOpen = true)
        nav.openPlayerFromZen()
        assertTrue(nav.playerOpen)
        assertTrue("the setup stays until the player covers it", nav.zenOpen)
        nav.playerIsUp()
        assertTrue(nav.playerOpen)
        assertFalse(nav.zenOpen)
        nav.playerOpen = false
        assertFalse(nav.tabsCovered)

        // Closed, or the activity recreated, before it has risen.
        nav.zenOpen = true
        nav.openPlayerFromZen()
        val restored = recreated(nav)
        assertTrue(restored.playerOpen)
        assertFalse(restored.zenOpen)
        nav.playerOpen = false
        assertFalse(nav.tabsCovered)
    }

    @Test
    fun aPlayerOpenedOverZenModeLeavesItWhereItIs() {
        val nav = AppNavigation(zenOpen = true)
        nav.playerOpen = true
        nav.playerIsUp()
        nav.playerOpen = false
        assertTrue(nav.zenOpen)
    }

    @Test
    fun aSearchFromThePlayerShowsInTheSongsTab() {
        val nav = AppNavigation(playerOpen = true)
        nav.showSearch("moon", SearchField.Lyrics)
        assertFalse(nav.playerOpen)
        assertEquals(Tab.Songs, nav.tab)
        assertEquals("moon", nav.searchRequest?.query)
        assertEquals(SearchField.Lyrics, nav.searchRequest?.field)
    }

    @Test
    fun locatesASongInEitherListAgainAndAgain() {
        val nav = AppNavigation()
        nav.locateInPlaying(1)
        assertEquals(Tab.Playing, nav.tab)
        assertEquals(1L, nav.playingLocate?.songId)
        assertNull(nav.songsLocate)
        nav.locateInSongs(1)
        assertEquals(Tab.Songs, nav.tab)
        val first = nav.songsLocate
        assertEquals(1L, first?.songId)
        // The same song once more is a new request.
        nav.locateInSongs(1)
        assertNotEquals(first, nav.songsLocate)
    }

    @Test
    fun theTabAndThePagesSurviveARecreatedActivity() {
        val restored = recreated(
            AppNavigation(
                tab = Tab.Tags,
                openPresetId = 7,
                openPresetEdit = true,
                playerOpen = true,
                settingsOpen = true,
                aiOpen = true,
                zenOpen = true,
                artistsOpen = true,
            ),
        )
        assertEquals(Tab.Tags, restored.tab)
        assertEquals(7L, restored.openPresetId)
        assertTrue(restored.openPresetEdit)
        assertTrue(restored.playerOpen)
        assertTrue(restored.settingsOpen)
        assertTrue(restored.aiOpen)
        assertTrue(restored.zenOpen)
        assertTrue(restored.artistsOpen)
    }

    @Test
    fun eachPageIsRestoredAsItself() {
        assertNull(recreated(AppNavigation()).openPresetId)
        val pages = listOf(AppNavigation::playerOpen, AppNavigation::settingsOpen, AppNavigation::aiOpen, AppNavigation::zenOpen, AppNavigation::artistsOpen)
        pages.forEach { open ->
            val restored = recreated(AppNavigation().also { open.set(it, true) })
            pages.forEach { assertEquals("${it.name} after ${open.name}", it == open, it.get(restored)) }
        }
    }

    @Test
    fun whatAPageWasOpenedForDoesNot() {
        val nav = AppNavigation()
        nav.openAi(song = song, tagId = 3)
        nav.editingSong = song
        nav.locateInPlaying(1)
        nav.locateInSongs(1)
        nav.showSearch("moon", SearchField.Title)
        val restored = recreated(nav)
        assertTrue(restored.aiOpen)
        assertNull(restored.aiSong)
        assertNull(restored.aiTag)
        assertNull(restored.editingSong)
        assertNull(restored.playingLocate)
        assertNull(restored.songsLocate)
        assertNull(restored.searchRequest)
    }

    @Test
    fun whatAnOlderVersionSavedIsRestored() {
        val saved = with(AppNavigation.Saver) { SaverScope { true }.save(AppNavigation(tab = Tab.Tags, artistsOpen = true)) } as List<*>
        // Keys and values by turns.
        val older = saved.chunked(2).filter { it[0] != "artistsOpen" }.flatten()
        assertEquals(saved.size - 2, older.size)
        val restored = AppNavigation.Saver.restore(older)!!
        assertEquals(Tab.Tags, restored.tab)
        assertFalse(restored.artistsOpen)
    }

    /** [nav] saved and restored through a parcel, as when the system ends the app's process. */
    private fun recreated(nav: AppNavigation): AppNavigation {
        val saved = with(AppNavigation.Saver) { SaverScope { true }.save(nav) } as ArrayList<*>
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(Bundle().apply { putSerializable("nav", saved) })
            parcel.setDataPosition(0)
            @Suppress("DEPRECATION")
            val read = parcel.readBundle(javaClass.classLoader)!!.getSerializable("nav")!!
            return AppNavigation.Saver.restore(read)!!
        } finally {
            parcel.recycle()
        }
    }
}
