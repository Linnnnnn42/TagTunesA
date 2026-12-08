package io.github.linnnnnn42.tagtunesa.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Zen mode's setup is kept as it was left, against the real settings store. */
@RunWith(AndroidJUnit4::class)
class ZenSettingsTest {
    private val repo = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)

    // One test for the store: the settings file is one per process.
    @Test
    fun setupIsKeptAndComesBack() = runBlocking {
        assertEquals(ZenConfig(), repo.zenConfig.first())

        val config = ZenConfig(
            focus = ZenStage(minutes = 25, music = false, presetId = 7L),
            rest = ZenStage(minutes = 3, music = true, presetId = null),
            startBell = ZenBell(enabled = false),
            endBell = ZenBell(enabled = true, soundUri = "content://media/internal/audio/media/12", soundName = "Chime"),
            rounds = null,
        )
        repo.setZenConfig(config)
        assertEquals(config, repo.zenConfig.first())

        // Picking the built-in bell again and a preset for rest; a number of rounds again.
        val next = config.copy(
            rest = config.rest.copy(presetId = 9L),
            endBell = ZenBell(enabled = true),
            rounds = 6,
        )
        repo.setZenConfig(next)
        assertEquals(next, repo.zenConfig.first())

        // Not one of the settings pages' options.
        repo.resetToDefaults()
        assertEquals(next, repo.zenConfig.first())

        // A session cut off with the app is told once; one that ended isn't.
        assertFalse(repo.takeZenSessionLive())
        repo.setZenSessionLive(true)
        assertTrue(repo.takeZenSessionLive())
        assertFalse(repo.takeZenSessionLive())
        repo.setZenSessionLive(true)
        repo.setZenSessionLive(false)
        assertFalse(repo.takeZenSessionLive())
    }
}
