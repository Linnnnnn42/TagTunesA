package io.github.linnnnnn42.tagtunesa.ui

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starting Zen mode right after the app was opened, before the presets and their songs are read. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ZenStartTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val container = AppContainer(app)

    /** Lets what runs in the background come to [done]. */
    private fun waitFor(done: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    @Test
    fun aSessionWaitsForThePresetsItNeeds() {
        val songs = MutableStateFlow<List<Song>?>(null)
        val presets = PresetsViewModel(container, songs)
        presets.create("Piano", mapOf(AppTag.AllSongs.id to TagFilterState.Include)) {}
        waitFor { presets.presets.value.isNotEmpty() }
        assertNull("its songs aren't read yet", presets.loaded.value)
        val id = presets.presets.value.single().id
        val flow = ZenFlow(listOf(ZenPhaseBlock(1, ZenPhaseKind.Focus, ZenStage(5, presetId = id))))
        writeSettings { container.settings.setZenFlow(flow) }
        val zen = ZenViewModel(container)
        waitFor { zen.flow.value == flow }

        zen.start(presets.loaded)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(container.zen.takePending())
        songs.value = listOf(Song(id = 7, uri = "content://7", title = "Song"))
        waitFor { shadowOf(app).peekNextStartedService() != null }
        val music = checkNotNull(container.zen.takePending()).music
        assertEquals(id, music.presetOf(1)?.id)
        assertEquals(listOf(7L), music.of(1)?.songs?.map { it.id })

        // An empty library is read too.
        songs.value = emptyList()
        waitFor { presets.loaded.value?.single()?.songs?.isEmpty() == true }
        zen.start(presets.loaded)
        assertNotNull(container.zen.takePending())
        assertTrue(presets.loaded.value != null)
        presets.viewModelScope.cancel()
        zen.viewModelScope.cancel()
    }
}
