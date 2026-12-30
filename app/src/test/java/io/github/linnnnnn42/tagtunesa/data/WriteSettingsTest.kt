package io.github.linnnnnn42.tagtunesa.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WriteSettingsTest {
    @Test
    fun aWriteTheMainThreadAskedForBeforeIsLetThrough() {
        val settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val first = scope.launch { settings.setArtistOrder(ArtistOrder.Name) }
        writeSettings { settings.setArtistOrder(ArtistOrder.SongCount) }
        assertTrue(first.isCompleted)
        scope.cancel()
    }
}
