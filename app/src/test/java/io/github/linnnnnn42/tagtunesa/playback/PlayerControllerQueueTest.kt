package io.github.linnnnnn42.tagtunesa.playback

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.TagTunesApp
import io.github.linnnnnn42.tagtunesa.data.SavedSession
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.StoredArtist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** The app's handle to the player, bound to the real service: what is done to the queue comes in order. */
@RunWith(AndroidJUnit4::class)
class PlayerControllerQueueTest {
    private val app = ApplicationProvider.getApplicationContext<TagTunesApp>()
    private val service = Robolectric.buildService(PlaybackService::class.java).create()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var shown = ShownArtists.Plain
    private val controller = PlayerController(app, app.container.settings, scope) { shown }

    private val player = service.get().let { service ->
        shadowOf(app as Application).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java),
            service.onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        val info = MediaSession.ControllerInfo.createTestOnlyControllerInfo("test", 0, 0, 0, 0, true, Bundle.EMPTY, true)
        checkNotNull(service.onGetSession(info)).player
    }

    @After
    fun tearDown() {
        // Saves the queue, from the main thread.
        controller.disconnect()
        writeSettings { app.container.settings.saveSession(SavedSession(emptyList(), index = 0, positionMs = 0, repeatMode = 0, shuffle = false)) }
        scope.cancel()
        service.destroy()
    }

    private fun songs(ids: Iterable<Long>) = ids.map { Song(it, "content://media/external/audio/media/$it", title = "song $it") }
    private fun queue() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.toLong() }
    private fun idle(ms: Long = 200) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun connect() {
        controller.connect()
        val end = System.nanoTime() + 20_000_000_000L
        while (!controller.state.value.connected) {
            check(System.nanoTime() < end) { "Not done in time" }
            idle()
            Thread.sleep(5)
        }
        idle()
    }

    @Test
    fun songsAreTakenOutOfAQueueThatWasSetJustBefore() {
        connect()
        controller.playQueue(songs(1L..6L), 0)
        controller.removeDeleted(setOf(2, 4, 9))
        idle()
        assertEquals(listOf(1L, 3L, 5L, 6L), queue())
        assertEquals(listOf(1L, 3L, 5L, 6L), controller.state.value.queue)

        // The new ids first, then the songs that go, by those.
        controller.renumber(mapOf(3L to 30L))
        controller.removeDeleted(setOf(30))
        idle()
        assertEquals(listOf(1L, 5L, 6L), queue())
    }

    @Test
    fun aQueueThatWasSetJustBeforeIsShownWithTheNewNames() {
        connect()
        val songs = (1L..4L).map { Song(it, "content://media/external/audio/media/$it", title = "song $it", artist = if (it == 3L) "B" else "Lo Ta-You/B") }
        controller.playQueue(songs, 1)
        shown = ShownArtists(ArtistNames.Automatic, listOf(StoredArtist(ArtistIds.FIRST, "罗大佑", listOf("罗大佑", "Lo Ta-You"))))
        controller.refreshMetadata(songs.associateBy { it.id })
        idle()
        fun artists() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.artist }
        assertEquals(listOf("罗大佑/B", "罗大佑/B", "B", "罗大佑/B"), artists())
        // Whichever song it is by now: none of them can be read here, and the player goes on to the next one.
        assertEquals(artists()[player.currentMediaItemIndex], player.mediaMetadata.artist)

        // A queue set from now on has them from the start, and back again it is as in the files.
        controller.playQueue(songs.take(2), 0)
        idle()
        assertEquals(listOf("罗大佑/B", "罗大佑/B"), artists())
        shown = ShownArtists.Plain
        controller.refreshMetadata(songs.associateBy { it.id })
        idle()
        assertEquals(listOf("Lo Ta-You/B", "Lo Ta-You/B"), artists())
    }

    @Test
    fun namesThatChangeWhileUnboundAreMadeUpFor() {
        connect()
        val songs = (1L..3L).map { Song(it, "content://media/external/audio/media/$it", title = "song $it", artist = "Lo Ta-You") }
        controller.playQueue(songs, 0)
        idle()
        controller.disconnect()
        idle()
        shown = ShownArtists(ArtistNames.Automatic, listOf(StoredArtist(ArtistIds.FIRST, "罗大佑", listOf("罗大佑", "Lo Ta-You"))))
        controller.refreshMetadata(songs.associateBy { it.id })
        idle()
        fun artists() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.artist }
        assertEquals(List(3) { "Lo Ta-You" }, artists())
        connect()
        assertEquals(List(3) { "罗大佑" }, artists())
    }

    @Test
    fun whatHappensWhileUnboundIsMadeUpForInOrder() {
        connect()
        controller.playQueue(songs(1L..4L), 0)
        idle()
        // Asked for, but not sent yet.
        controller.removeDeleted(setOf(4))
        controller.disconnect()
        idle()
        controller.renumber(mapOf(2L to 20L))
        controller.removeDeleted(setOf(20))
        connect()
        assertEquals(listOf(1L, 3L), queue())
    }
}
