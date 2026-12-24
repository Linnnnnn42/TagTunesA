package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenSession
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a session adds to the time Zen mode has run in all, noted as [ZenEngine] does. */
class ZenTallyTest {
    private val sec = 1_000L
    private val min = 60_000L

    private val parts = ArrayList<Long>()
    private val tally = ZenTally { parts += it }
    private val session = ZenSession(ZenFlow.classic(focus = ZenStage(10), rest = ZenStage(2), repeats = 2))
    private var now = 5_000_000L

    /** [ms] go by, looked at every second; phases that run out give way to the next. */
    private fun run(ms: Long) {
        val end = now + ms
        while (now < end) {
            now = minOf(now + sec, end)
            val step = session.tick(now)
            note(step != null)
        }
    }

    private fun note(all: Boolean = false) = tally.note(session.totalMs(now), all || session.paused)

    @Test
    fun focusAndBreaksCount() {
        session.start(now)
        run(22 * min)
        assertTrue(session.finished)
        assertEquals(22 * min, parts.sum())
        // Nothing more once it is over: the last bells and the fade.
        run(1 * min)
        note(all = true)
        assertEquals(22 * min, parts.sum())
    }

    @Test
    fun itIsSavedAboutOnceAMinuteAndNothingTwice() {
        session.start(now)
        run(3 * min + 30 * sec)
        assertEquals(listOf(min, min, min), parts)
        note(all = true)
        note(all = true)
        assertEquals(listOf(min, min, min, 30 * sec), parts)
    }

    @Test
    fun pausesDontCount() {
        session.start(now)
        run(90 * sec)
        session.pause(now)
        note()
        assertEquals(90 * sec, parts.sum())
        run(30 * min)
        assertEquals(90 * sec, parts.sum())
        session.resume(now)
        run(45 * sec)
        session.end(now)
        note(all = true)
        assertEquals(135 * sec, parts.sum())
    }

    @Test
    fun theTimeBetweenPhasesDoesntCount() {
        session.start(now)
        // Held, as the engine does while the music fades and the bells ring.
        session.pause(now)
        run(5 * sec)
        session.resume(now)
        run(20 * sec)
        session.skip(now)
        session.pause(now)
        note(all = true)
        run(5 * sec)
        // Ended before the next phase began.
        session.end(now)
        note(all = true)
        assertEquals(20 * sec, parts.sum())
    }

    @Test
    fun phasesSkippedAndSessionsEndedCountAsFarAsTheyRan() {
        session.start(now)
        run(40 * sec)
        session.skip(now)
        note(all = true)
        // A break, also cut short: less than a minute each, yet they add up.
        run(30 * sec)
        session.skip(now)
        note(all = true)
        run(2 * min + 5 * sec)
        session.end(now)
        note(all = true)
        assertEquals(3 * min + 15 * sec, parts.sum())
    }

    @Test
    fun aPhaseLookedAtLateCountsNoMoreThanItsLength() {
        session.start(now)
        now += 10 * min + 3 * sec
        session.tick(now)
        note(all = true)
        assertEquals(10 * min, parts.sum())
    }
}
