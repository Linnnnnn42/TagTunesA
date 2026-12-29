package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.core.view.WindowInsetsCompat.Type.navigationBars
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenBarsTest {
    /** What the window was told, in order. */
    private val told = mutableListOf<Pair<String, Int>>()
    private val bars = HiddenBars(onHide = { told += "hide" to it }, onShow = { told += "show" to it })
    private val all = statusBars() or navigationBars()

    private fun assertTold(vararg expected: Pair<String, Int>) {
        assertEquals(expected.toList(), told)
        told.clear()
    }

    @Test
    fun `a bar stays hidden while anyone wants it hidden`() {
        bars.ask("zen", statusBars())
        assertTold("hide" to statusBars())
        bars.ask("player", statusBars())
        bars.ask("player", 0)
        assertTold()
        assertEquals(statusBars(), bars.types)
        bars.ask("zen", 0)
        assertTold("show" to statusBars())
        assertEquals(0, bars.types)
    }

    @Test
    fun `turning the player shows and hides the other bars only`() {
        bars.ask("zen", statusBars())
        bars.ask("player", statusBars())
        told.clear()
        bars.ask("player", all)
        assertTold("hide" to navigationBars())
        bars.ask("player", statusBars())
        assertTold("show" to navigationBars())
        // Closed while sideways, over Zen mode's page.
        bars.ask("player", all)
        told.clear()
        bars.ask("player", 0)
        assertTold("show" to navigationBars())
    }

    @Test
    fun `asking again changes nothing`() {
        bars.ask("player", statusBars())
        told.clear()
        bars.ask("player", statusBars())
        bars.ask("other", 0)
        assertTold()
    }
}
