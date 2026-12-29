package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.Orientation.Horizontal
import androidx.compose.foundation.gestures.Orientation.Vertical
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which page a drag ends on, and that it only ever goes one way. */
class PlayerPagerTest {
    private val clock = BroadcastFrameClock()
    private var now = 0L
    private val pager = pager()

    private fun pager(start: PlayerPage = PlayerPage.Main) =
        PlayerPager(CoroutineScope(Dispatchers.Unconfined + clock), start).apply { size = IntSize(1000, 2000) }

    private fun frames(count: Int) = repeat(count) {
        now += 16_000_000
        clock.sendFrame(now)
    }

    /** Drags by [by] pixels, a few at a time, and lets go. */
    private fun PlayerPager.swipe(by: Float, along: Orientation, velocity: Float = 0f) {
        start()
        repeat(10) { drag(by / 10, along) }
        release(velocity, along)
    }

    private fun PlayerPager.settled(): PlayerPage {
        frames(120)
        assertEquals("at rest", 0f, value % 1f, 0f)
        return current
    }

    @Test
    fun `a drag ends on the nearer page, or on the one it was flung to`() {
        pager.swipe(-400f, Horizontal)
        assertEquals(PlayerPage.Main, pager.settled())
        pager.swipe(-600f, Horizontal)
        assertEquals(PlayerPage.Tags, pager.settled())
        pager.swipe(100f, Horizontal, velocity = 900f)
        assertEquals(PlayerPage.Main, pager.settled())
        pager.swipe(100f, Horizontal, velocity = 900f)
        assertEquals(PlayerPage.Queue, pager.settled())
        pager.swipe(-3000f, Horizontal)
        assertEquals("not past the main page", PlayerPage.Main, pager.settled())

        pager.swipe(-400f, Vertical)
        assertEquals(PlayerPage.Main, pager.settled())
        assertFalse(pager.areCommentsShown)
        pager.swipe(-100f, Vertical, velocity = -900f)
        assertEquals(PlayerPage.Comments, pager.settled())
        pager.swipe(100f, Vertical)
        assertEquals(PlayerPage.Comments, pager.settled())
        pager.swipe(600f, Vertical)
        assertEquals(PlayerPage.Main, pager.settled())
        pager.swipe(600f, Vertical)
        assertEquals("nothing is above", PlayerPage.Main, pager.settled())
    }

    @Test
    fun `the comments are at rest once they are in and let go`() {
        pager.start()
        pager.drag(-3000f, Vertical)
        assertEquals(1f, pager.up, 0f)
        assertFalse("still held", pager.areCommentsAtRest)
        pager.release(0f, Vertical)
        frames(2)
        assertTrue(pager.areCommentsAtRest)
        pager.start()
        pager.release(0f, Horizontal)
        assertTrue("nor does a drag sideways change that", pager.areCommentsAtRest)
        pager.swipe(600f, Vertical)
        assertFalse(pager.areCommentsAtRest)
        pager.settled()
        pager.swipe(-100f, Vertical, velocity = -900f)
        assertFalse("on the way", pager.areCommentsAtRest)
        pager.settled()
        assertTrue(pager.areCommentsAtRest)

        // A drag that never ends, as when what it was on is gone.
        pager.start()
        pager.goTo(PlayerPage.Main)
        pager.settled()
        pager.goTo(PlayerPage.Comments)
        pager.settled()
        assertTrue(pager.areCommentsAtRest)
    }

    @Test
    fun `it follows the finger, sideways or up`() {
        pager.start()
        pager.drag(-250f, Horizontal)
        assertEquals(0.25f, pager.sideways, 0.001f)
        assertEquals(0f, pager.up, 0f)
        pager.drag(500f, Horizontal)
        assertEquals("the same drag may go the other way", -0.25f, pager.sideways, 0.001f)
        pager.release(0f, Horizontal)
        pager.settled()

        pager.start()
        pager.drag(-250f, Vertical)
        assertEquals("half the height is a page", 0.25f, pager.up, 0.001f)
        assertEquals(0f, pager.sideways, 0f)
        assertTrue(pager.areCommentsShown)
        pager.drag(900f, Vertical)
        assertEquals(0f, pager.up, 0f)
        assertTrue("held, they may come back", pager.areCommentsShown)
        pager.release(0f, Vertical)
        assertEquals(PlayerPage.Main, pager.settled())
        assertFalse(pager.areCommentsShown)
    }

    @Test
    fun `there is no way from one of the other pages to the next`() {
        for ((page, other) in listOf(PlayerPage.Comments to Horizontal, PlayerPage.Tags to Vertical, PlayerPage.Queue to Vertical)) {
            val pager = pager(page)
            pager.swipe(-800f, other, velocity = -2000f)
            assertEquals(page, pager.settled())
            pager.swipe(800f, other, velocity = 2000f)
            assertEquals(page, pager.settled())
        }
    }

    @Test
    fun `a drag another way first finishes the way back`() {
        pager.goTo(PlayerPage.Comments)
        assertEquals(PlayerPage.Comments, pager.settled())
        pager.goTo(PlayerPage.Main)
        while (pager.up > 0.3f) frames(1)
        val left = pager.up
        pager.start()
        pager.drag(-100f, Horizontal)
        assertEquals("never on two pages", left - 0.1f, pager.up, 0.001f)
        assertEquals(0f, pager.sideways, 0f)
        repeat(8) { pager.drag(-100f, Horizontal) }
        assertFalse(pager.areCommentsShown)
        assertTrue(pager.sideways > 0.5f)
        pager.release(0f, Horizontal)
        assertEquals(PlayerPage.Tags, pager.settled())

        // By a tap, too, it goes by way of the main page.
        pager.goTo(PlayerPage.Comments)
        frames(2)
        assertFalse(pager.areCommentsShown)
        assertEquals(PlayerPage.Comments, pager.settled())
    }
}
