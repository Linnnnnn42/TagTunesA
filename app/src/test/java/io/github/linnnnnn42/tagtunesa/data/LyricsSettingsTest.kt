package io.github.linnnnnn42.tagtunesa.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The word-by-word switches of the single lyric lines, against the real settings store. */
@RunWith(AndroidJUnit4::class)
class LyricsSettingsTest {
    private val repo = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun lineSwitchesAreOffByDefault() {
        val defaults = AppSettings()
        assertFalse(defaults.lineLyricsWordByWord)
        assertFalse(defaults.miniLyricsWordByWord)
        // The scrolling lyrics keep sweeping by default.
        assertTrue(defaults.lyricsWordByWord)
    }

    // One test for the store: the settings file is one per process.
    @Test
    fun lineSwitchesAreKeptApartAndReset() = runBlocking {
        repo.resetToDefaults()
        assertEquals(AppSettings().copy(ai = repo.current().ai), repo.current())

        repo.setLineLyricsWordByWord(true)
        repo.current().let {
            assertTrue(it.lineLyricsWordByWord)
            assertFalse(it.miniLyricsWordByWord)
            assertTrue(it.lyricsWordByWord)
        }

        repo.setMiniLyricsWordByWord(true)
        repo.setLyricsWordByWord(false)
        repo.current().let {
            assertTrue(it.lineLyricsWordByWord)
            assertTrue(it.miniLyricsWordByWord)
            assertFalse(it.lyricsWordByWord)
        }

        repo.setLineLyricsWordByWord(false)
        repo.current().let {
            assertFalse(it.lineLyricsWordByWord)
            assertTrue(it.miniLyricsWordByWord)
        }

        repo.resetToDefaults()
        repo.current().let {
            assertFalse(it.lineLyricsWordByWord)
            assertFalse(it.miniLyricsWordByWord)
            assertTrue(it.lyricsWordByWord)
        }
    }
}
