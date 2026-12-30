package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.playback.PlayerController.Companion.toMediaItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.Random

/** Where a real player goes on when songs are taken out of its queue; it needn't play for that. */
@RunWith(AndroidJUnit4::class)
class QueueRemovalTest {
    private val order = StartFirstShuffleOrder()
    private val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
        .apply { setShuffleOrder(order) }

    @After
    fun tearDown() = player.release()

    private fun queue(vararg ids: Long, at: Int, repeat: Int = Player.REPEAT_MODE_OFF, shuffled: IntArray? = null) {
        player.repeatMode = repeat
        player.shuffleModeEnabled = shuffled != null
        shuffled?.let { assertTrue(order.planNext(it)) }
        player.setMediaItems(ids.map { MediaItem.Builder().setMediaId("$it").setUri("content://$it").build() }, at, 5_000)
    }

    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.toLong() }
    private fun current() = player.currentMediaItem?.mediaId?.toLong()

    @Test
    fun theNextSongThatStaysGoesOn() {
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL)) {
            for (play in listOf(true, false)) {
                player.playWhenReady = play
                queue(1, 2, 3, 4, 5, at = 1, repeat = repeat)
                player.removeSongs(setOf(1, 2, 3), order)
                assertEquals(listOf(4L, 5L), ids())
                assertEquals("repeat mode $repeat", 4L, current())
                assertEquals(0L, player.currentPosition)
                assertEquals(repeat, player.repeatMode)
                assertEquals("paused stays paused", play, player.playWhenReady)
            }
        }
    }

    @Test
    fun withShuffleOnTheNextOneInItsOrder() {
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE)) {
            // Played as 3, 1, 5, 2, 4.
            queue(1, 2, 3, 4, 5, at = 0, repeat = repeat, shuffled = intArrayOf(2, 0, 4, 1, 3))
            player.removeSongs(setOf(1, 5), order)
            assertEquals(listOf(2L, 3L, 4L), ids())
            assertEquals(2L, current())
        }
    }

    @Test
    fun onlyRepeatingAllWrapsRound() {
        queue(1, 2, 3, at = 2, repeat = Player.REPEAT_MODE_ALL)
        player.removeSongs(setOf(1, 3), order)
        assertEquals(listOf(2L), ids())
        assertEquals(2L, current())

        // Nothing comes after the last one.
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE)) {
            queue(1, 2, 3, at = 2, repeat = repeat)
            player.prepare()
            player.removeSongs(setOf(3), order)
            assertEquals(listOf(1L, 2L), ids())
            assertEquals(Player.STATE_ENDED, player.playbackState)
            player.stop()
        }
    }

    @Test
    fun songsSideBySideGoAtOnce() {
        val songs = LongArray(1_000) { it + 1L }
        queue(*songs, at = 499)
        var changes = 0
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                changes++
            }
        })
        // Three runs, the one in the middle around the current song.
        player.removeSongs((1L..100L).toSet() + (400L..600L) + 1_000L, order)
        assertEquals((101L..399L) + (601L..999L), ids())
        assertEquals(601L, current())
        assertTrue("changed $changes times", changes <= 3)
    }

    private fun playOrder(player: Player = this.player): List<Long> {
        val timeline = player.currentTimeline
        return generateSequence(timeline.getFirstWindowIndex(true)) { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
            .takeWhile { it != C.INDEX_UNSET }
            .map { player.getMediaItemAt(it).mediaId.toLong() }
            .toList()
    }

    @Test
    fun songsAllOverALongQueueGoInAFewSteps() {
        val going = (1L..1_000L).filterTo(HashSet()) { it % 5 == 0L }
        for (isShuffled in listOf(false, true)) {
            for (at in listOf(0, 501, 504, 998)) {
                val shuffled = StartFirstShuffleOrder.shuffled(1_000, first = at, Random(7)).takeIf { isShuffled }
                queue(*LongArray(1_000) { it + 1L }, at = at, shuffled = shuffled)
                val order = shuffled?.map { it + 1L } ?: (1L..1_000L).toList()
                val left = order.dropWhile { it != at + 1L }.filter { it !in going }
                val stays = at + 1L !in going
                var changes = 0
                var moves = 0
                val listener = object : Player.Listener {
                    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                        changes++
                        assertEquals("the current song stays", left[0], current())
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        moves++
                    }
                }
                player.addListener(listener)
                player.removeSongs(going, this.order)
                shadowOf(Looper.getMainLooper()).idle()
                player.removeListener(listener)
                assertEquals((1L..1_000L).filter { it !in going }, ids())
                if (isShuffled) assertEquals("the order stays", order.filter { it !in going }, playOrder())
                assertEquals(if (stays) 5_000L else 0L, player.currentPosition)
                assertEquals("only from a song that goes", if (stays) 0 else 1, moves)
                assertTrue("changed $changes times", changes in 1..4)
            }
        }
        // Without a next one it ends, however many others go.
        queue(*LongArray(1_000) { it + 1L }, at = 999)
        player.prepare()
        player.removeSongs(going, order)
        assertEquals((1L..1_000L).filter { it !in going }, ids())
        assertEquals(Player.STATE_ENDED, player.playbackState)
        player.stop()
    }

    @Test
    fun theServiceDoesItForTheAppsController() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        val info = MediaSession.ControllerInfo.createTestOnlyControllerInfo("test", 0, 0, 0, 0, true, Bundle.EMPTY, true)
        val session = checkNotNull(service.get().onGetSession(info))
        val connecting = MediaController.Builder(ApplicationProvider.getApplicationContext(), session.token).buildAsync()
        fun waitFor(done: () -> Boolean) {
            val end = System.nanoTime() + 20_000_000_000L
            while (!done()) {
                check(System.nanoTime() < end) { "Not done in time" }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
                Thread.sleep(5)
            }
        }
        waitFor { connecting.isDone }
        val controller = connecting.get()
        controller.shuffleModeEnabled = true
        controller.setMediaItems((1L..100L).map { Song(it, "content://media/$it", title = "$it").toMediaItem() }, 41, 0)
        waitFor { session.player.mediaItemCount == 100 }
        // Sent before, but to the player: it comes first only if it isn't in the same turn.
        controller.renumberSongs(mapOf(1L to 201L))
        waitFor { session.player.getMediaItemAt(0).mediaId == "201" }
        val order = playOrder(session.player)
        val going = (1L..100L).filterTo(HashSet()) { it % 3 == 0L } + 201L
        controller.sendCustomCommand(
            PlaybackService.REMOVE_SONGS,
            Bundle().apply { putLongArray(PlaybackService.KEY_SONG_IDS, going.toLongArray()) },
        )
        waitFor { controller.mediaItemCount < 100 }
        assertEquals(order.filter { it !in going }, playOrder(controller))
        assertEquals("the one after 42", order[1 + order.drop(1).indexOfFirst { it !in going }], controller.currentMediaItem?.mediaId?.toLong())
        controller.release()
        service.destroy()
    }

    @Test
    fun otherSongsLeaveTheCurrentOneAlone() {
        queue(1, 2, 3, 2, at = 2)
        player.removeSongs(setOf(2, 9), order)
        assertEquals(listOf(1L, 3L), ids())
        assertEquals(3L, current())
        assertEquals(5_000L, player.currentPosition)

        player.removeSongs(setOf(1, 3), order)
        assertEquals(0, player.mediaItemCount)
        assertFalse(player.isPlaying)
    }
}
