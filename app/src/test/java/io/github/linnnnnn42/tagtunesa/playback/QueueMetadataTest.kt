package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.StoredArtist
import io.github.linnnnnn42.tagtunesa.playback.PlayerController.Companion.toMediaItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** What a real player makes of songs in its queue that are shown otherwise from now on. */
@RunWith(AndroidJUnit4::class)
class QueueMetadataTest {
    private val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build()
    private val shown =
        ShownArtists(ArtistNames.Automatic, listOf(StoredArtist(ArtistIds.FIRST, "罗大佑", listOf("罗大佑", "Lo Ta-You"))))

    @After
    fun tearDown() = player.release()

    private fun song(id: Long) = Song(
        id, "content://media/external/audio/media/$id",
        title = "song $id",
        artist = if (id % 2 == 0L) "Lo Ta-You/B" else "B",
        album = if (id % 3 == 0L) null else "album",
        coverPath = if (id % 5 == 0L) null else "/covers/$id.jpg",
    )

    @Test
    fun theWholeQueueFollowsAtOnceAndNothingMoves() {
        val songs = (1L..1_000L).map(::song)
        for (at in listOf(0, 501, 999)) {
            player.playWhenReady = true
            player.setMediaItems(songs.map { it.toMediaItem() }, at, 5_000)
            player.prepare()
            shadowOf(Looper.getMainLooper()).idle()
            // None of the songs can be read here, which the player finds out sooner or later: that is no part of this.
            var changes = 0
            var moves = 0
            val listener = object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    // Not what the player finds out about its sources by itself.
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) changes++
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    moves++
                }

                override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                    moves++
                }
            }
            player.addListener(listener)
            // Through a bundle, as the service gets it; the same twice changes nothing more.
            val changed = songs.filter { it.id % 2 == 0L }.associate { it.id to SongMetadata(it, shown) }
            repeat(2) { player.updateMetadata(changed.toBundle().toSongMetadata()) }
            shadowOf(Looper.getMainLooper()).idle()
            player.removeListener(listener)

            assertEquals(1, changes)
            assertEquals("no song is played anew, or counted", 0, moves)
            assertEquals(at, player.currentMediaItemIndex)
            assertEquals(5_000L, player.currentPosition)
            assertEquals(true, player.playWhenReady)
            assertEquals(if (songs[at].id % 2 == 0L) "罗大佑/B" else "B", player.mediaMetadata.artist)
            assertEquals(songs.map { it.toMediaItem(shown) }, (0 until 1_000).map { player.getMediaItemAt(it) })
        }
    }

    @Test
    fun songsThatAreNotInTheQueueChangeNothing() {
        player.setMediaItems(listOf(song(1).toMediaItem()))
        player.updateMetadata(mapOf(2L to SongMetadata(song(2), shown)))
        player.updateMetadata(emptyMap())
        assertEquals(song(1).toMediaItem(), player.getMediaItemAt(0))
    }
}
