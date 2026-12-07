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
    fun lineSwitchesAreOnByDefault() {
        val defaults = AppSettings()
        assertTrue(defaults.lineLyricsWordByWord)
        assertTrue(defaults.miniLyricsWordByWord)
        assertTrue(defaults.lyricsWordByWord)
    }

    // One test for the store: the settings file is one per process.
    @Test
    fun lineSwitchesAreKeptApartAndReset() = runBlocking {
        repo.resetToDefaults()
        assertEquals(AppSettings().copy(ai = repo.current().ai), repo.current())

        repo.setLineLyricsWordByWord(false)
        repo.current().let {
            assertFalse(it.lineLyricsWordByWord)
            assertTrue(it.miniLyricsWordByWord)
            assertTrue(it.lyricsWordByWord)
        }

        repo.setMiniLyricsWordByWord(false)
        repo.setLyricsWordByWord(false)
        repo.current().let {
            assertFalse(it.lineLyricsWordByWord)
            assertFalse(it.miniLyricsWordByWord)
            assertFalse(it.lyricsWordByWord)
        }

        repo.setLineLyricsWordByWord(true)
        repo.current().let {
            assertTrue(it.lineLyricsWordByWord)
            assertFalse(it.miniLyricsWordByWord)
        }

        repo.resetToDefaults()
        repo.current().let {
            assertTrue(it.lineLyricsWordByWord)
            assertTrue(it.miniLyricsWordByWord)
            assertTrue(it.lyricsWordByWord)
        }
    }
}
