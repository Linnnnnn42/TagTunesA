package io.github.linnnnnn42.tagtunesa.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPhone
import io.github.linnnnnn42.tagtunesa.data.backup.SettingsBackup
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The player's Zen ring, against the real settings store. */
@RunWith(AndroidJUnit4::class)
class ZenRingSettingsTest {
    private val repo = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)

    private val phone = object : BackupPhone {
        override val internalRoot = "/storage/emulated/0"
        override fun cards() = emptySet<String>()
        override fun hasSound(uri: String, name: String?) = false
    }

    // One test for the store: the settings file is one per process.
    @Test
    fun theRingIsKeptAndResetButNotBackedUp() = runBlocking {
        repo.resetToDefaults()
        assertEquals("as it was before it could be changed", ZenRingStyle(ZenRingPlace.Corner, stroke = 2f, cornerSize = 18f), repo.current().zenRing)

        val style = ZenRingStyle(ZenRingPlace.Camera, stroke = 2.5f, cornerSize = 20f, growth = 1.5f, right = -0.25f, down = 0.75f)
        repo.setZenRing(style)
        assertEquals(style, repo.current().zenRing)

        val backup = SettingsBackup(repo, phone)
        val json = backup.collect(emptyMap())
        assertTrue("another phone has its camera elsewhere", json.keys().asSequence().none { it.startsWith("zen_ring") })
        json.put("zen_ring_place", "Corner")
        backup.restore(json, emptyMap())
        assertEquals("nor does a backup change it", style, repo.current().zenRing)

        repo.resetToDefaults()
        assertEquals(ZenRingStyle(), repo.current().zenRing)
    }
}
