package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.playback.PlayerController.Companion.toMediaItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A real player's queue after songs got new ids; it needn't play for that. */
@RunWith(AndroidJUnit4::class)
class QueueRenumberingTest {
    private val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()

    @After
    fun tearDown() = player.release()

    private fun uri(id: Long) = "content://media/external/audio/media/$id"

    @Test
    fun theQueueFollowsAndTheCurrentSongStays() {
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE)) {
            player.repeatMode = repeat
            player.playWhenReady = true
            player.setMediaItems((1L..4L).map { Song(it, uri(it), title = "song $it").toMediaItem() }, 1, 5_000)
            // Ids are swapped around, and each song still follows its own.
            player.renumberSongs(mapOf(1L to 2L, 2L to 3L, 3L to 9L))
            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            assertEquals(listOf("2", "3", "9", "4"), items.map { it.mediaId })
            assertEquals(listOf(2L, 3L, 9L, 4L).map(::uri), items.map { it.localConfiguration?.uri.toString() })
            assertEquals("song 2", player.currentMediaItem?.mediaMetadata?.title)
            assertEquals(5_000L, player.currentPosition)
            assertTrue(player.playWhenReady)
        }
    }

    @Test
    fun changesInTurnAreFollowedOnce() {
        val both = mapOf(1L to 91L, 2L to 5L).then(mapOf(91L to 92L, 5L to 1L, 3L to 2L))
        assertEquals(mapOf(1L to 92L, 2L to 1L, 3L to 2L), both.filterKeys { it <= 3 })
    }
}
