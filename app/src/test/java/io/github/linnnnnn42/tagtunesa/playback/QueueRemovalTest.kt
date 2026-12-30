package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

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
                player.removeSongs(setOf(1, 2, 3))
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
            player.removeSongs(setOf(1, 5))
            assertEquals(listOf(2L, 3L, 4L), ids())
            assertEquals(2L, current())
        }
    }

    @Test
    fun onlyRepeatingAllWrapsRound() {
        queue(1, 2, 3, at = 2, repeat = Player.REPEAT_MODE_ALL)
        player.removeSongs(setOf(1, 3))
        assertEquals(listOf(2L), ids())
        assertEquals(2L, current())

        // Nothing comes after the last one.
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE)) {
            queue(1, 2, 3, at = 2, repeat = repeat)
            player.prepare()
            player.removeSongs(setOf(3))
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
        player.removeSongs((1L..100L).toSet() + (400L..600L) + 1_000L)
        assertEquals((101L..399L) + (601L..999L), ids())
        assertEquals(601L, current())
        assertTrue("changed $changes times", changes <= 3)
    }

    @Test
    fun otherSongsLeaveTheCurrentOneAlone() {
        queue(1, 2, 3, 2, at = 2)
        player.removeSongs(setOf(2, 9))
        assertEquals(listOf(1L, 3L), ids())
        assertEquals(3L, current())
        assertEquals(5_000L, player.currentPosition)

        player.removeSongs(setOf(1, 3))
        assertEquals(0, player.mediaItemCount)
        assertFalse(player.isPlaying)
    }
}
