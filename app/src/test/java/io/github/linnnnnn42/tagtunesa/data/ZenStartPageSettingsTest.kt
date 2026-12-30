package io.github.linnnnnn42.tagtunesa.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPhone
import io.github.linnnnnn42.tagtunesa.data.backup.SettingsBackup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** What opens as a Zen session is started, against the real settings store. */
@RunWith(AndroidJUnit4::class)
class ZenStartPageSettingsTest {
    private val repo = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)

    private val phone = object : BackupPhone {
        override val internalRoot = "/storage/emulated/0"
        override fun cards() = emptySet<String>()
        override fun hasSound(uri: String, name: String?) = false
    }

    private suspend fun page() = repo.current().zenStartPage

    // One test for the store: the settings file is one per process.
    @Test
    fun theChoiceIsKeptResetAndBackedUp() = runBlocking {
        repo.resetToDefaults()
        assertEquals("as it was before there was a choice", ZenStartPage.Zen, page())

        repo.setZenStartPage(ZenStartPage.Player)
        assertEquals(ZenStartPage.Player, page())
        val backup = SettingsBackup(repo, phone)
        val json = backup.collect(emptyMap())

        repo.resetToDefaults()
        assertEquals(ZenStartPage.Zen, page())
        backup.restore(json, emptyMap())
        assertEquals(ZenStartPage.Player, page())

        // One from before the choice, or with one this version doesn't know, leaves it as it is.
        json.remove("zen_start_page")
        backup.restore(json, emptyMap())
        assertEquals(ZenStartPage.Player, page())
        json.put("zen_start_page", "Somewhere")
        backup.restore(json, emptyMap())
        assertEquals(ZenStartPage.Player, page())
        repo.resetToDefaults()
    }
}
