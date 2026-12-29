package io.github.linnnnnn42.tagtunesa.playback

import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.TagTunesApp
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** What Zen mode counts on in the app's real player. */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceZenTest {
    private val zen = ApplicationProvider.getApplicationContext<TagTunesApp>().container.zen

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(done: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time" }
            // Time passes for the player too, which tries again after a while.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(5)
        }
    }

    private val state = ZenState(
        phase = ZenPhase(ZenPhaseKind.Focus, 1), rounds = 1, phaseMs = 60_000, remainingMs = 60_000, atElapsed = 0,
        paused = false, changing = true, ending = false, silent = false, keeps = true,
    )

    @Test
    fun theVolumeComesBackWithTheEndOfASessionAndAFailedPlayerStillMeansToPlay() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        val info = MediaSession.ControllerInfo.createTestOnlyControllerInfo("test", 0, 0, 0, 0, true, Bundle.EMPTY, true)
        val player = checkNotNull(service.get().onGetSession(info)).player
        idle()
        zen.publish(state)
        idle()
        player.volume = 0.25f
        zen.publish(state.copy(changing = false))
        idle()
        assertEquals("not while it runs", 0.25f, player.volume, 0f)
        // Gone without a word from the session's own controller.
        zen.publish(null)
        idle()
        assertEquals(1f, player.volume, 0f)

        // Why a session pauses a player that has stopped before it makes it ready.
        player.setMediaItem(MediaItem.fromUri("content://nowhere/1"))
        player.prepare()
        player.play()
        waitFor { player.playerError != null }
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertTrue(player.playWhenReady)
        service.destroy()
    }
}
