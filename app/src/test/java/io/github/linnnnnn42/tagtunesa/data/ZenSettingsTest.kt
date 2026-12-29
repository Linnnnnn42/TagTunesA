package io.github.linnnnnn42.tagtunesa.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.addLoop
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

    // One test for the store: the settings file is one per process, so other tests may have left something in it.
    @Test
    fun setupIsKeptAndComesBack() = runBlocking {
        repo.setZenFlow(ZenFlow())
        repo.setZenDisplay(ZenDisplay())
        repo.setZenSessionLive(false)
        assertEquals(ZenFlow(), repo.zenFlow.first())

        val flow = ZenFlow.classic(
            startBell = ZenBell(enabled = false),
            focus = ZenStage(minutes = 25, music = false, presetId = 7L),
            repeats = null,
        )
        repo.setZenFlow(flow)
        assertEquals(flow, repo.zenFlow.first())
        val next = flow.addLoop()
        repo.setZenFlow(next)
        assertEquals(next, repo.zenFlow.first())

        // Not one of the settings pages' options.
        repo.resetToDefaults()
        assertEquals(next, repo.zenFlow.first())

        // How the running page looks: digits counting down until changed, then as left, and not
        // reset with the options either.
        assertEquals(ZenDisplay(ZenStyle.Digits, ZenClockMode.Remaining, keepScreenOn = false), repo.zenDisplay.first())
        assertEquals(XiaohanChart.Plum, repo.zenDisplay.first().chart)
        val display = ZenDisplay(ZenStyle.Wall, ZenClockMode.Elapsed, XiaohanChart.Characters, keepScreenOn = true)
        repo.setZenDisplay(display)
        assertEquals(display, repo.zenDisplay.first())
        repo.resetToDefaults()
        assertEquals(display, repo.zenDisplay.first())
        assertEquals(next, repo.zenFlow.first())

        // A session cut off with the app is told once; one that ended isn't.
        assertFalse(repo.takeZenSessionLive())
        repo.setZenSessionLive(true)
        assertTrue(repo.takeZenSessionLive())
        assertFalse(repo.takeZenSessionLive())
        repo.setZenSessionLive(true)
        repo.setZenSessionLive(false)
        assertFalse(repo.takeZenSessionLive())

        // The time in all adds up, also from where an earlier run of the app left it, and isn't reset.
        val total = repo.zenTotalMs.first()
        repo.addZenTotal(40_000L)
        repo.addZenTotal(30_000L)
        assertEquals(total + 70_000L, repo.zenTotalMs.first())
        val later = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        later.addZenTotal(5_000L)
        assertEquals(total + 75_000L, later.zenTotalMs.first())
        later.resetToDefaults()
        assertEquals(total + 75_000L, later.zenTotalMs.first())
    }
}
