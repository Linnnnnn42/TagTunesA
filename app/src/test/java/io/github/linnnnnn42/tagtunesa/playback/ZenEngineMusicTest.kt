package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.lang.reflect.Proxy
import java.time.Duration

/** Changing the current phase's preset in a running session, with a player that only keeps its state. */
@RunWith(AndroidJUnit4::class)
class ZenEngineMusicTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun preset(id: Long) =
        ZenPlaylist(ZenPreset(id, "P$id"), (1..3L).map { Song(id = id * 10 + it, uri = "content://$it", title = "$it") })

    private val a = preset(1)
    private val b = preset(2)
    private val c = preset(3)
    private val r = preset(4)

    private var items = emptyList<MediaItem>()
    private var index = 0
    private var position = 0L
    private var playing = false
    private var volume = 1f
    private var playbackState = Player.STATE_IDLE
    private var timesSet = 0
    private var timesPlayed = 0

    /** Whether anything sounded since this was last set to false. */
    private var heard = false

    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getMediaItemCount" -> items.size
            "getMediaItemAt" -> items[args[0] as Int]
            "replaceMediaItem" -> items = items.toMutableList().also { it[args[0] as Int] = args[1] as MediaItem }
            "getCurrentMediaItem" -> items.getOrNull(index)
            "getCurrentMediaItemIndex" -> index
            "getCurrentPosition" -> position
            "getPlaybackState" -> playbackState
            "getPlayWhenReady" -> playing
            "getShuffleModeEnabled" -> false
            "getVolume" -> volume
            "setVolume" -> volume = args[0] as Float
            "play" -> {
                playing = true
                timesPlayed++
            }
            "seekTo" -> {
                index = args[0] as Int
                position = args[1] as Long
                playbackState = Player.STATE_READY
            }
            "pause" -> playing = false
            "prepare" -> playbackState = if (items.isEmpty()) Player.STATE_ENDED else Player.STATE_READY
            "setMediaItems" -> {
                @Suppress("UNCHECKED_CAST")
                items = args[0] as List<MediaItem>
                index = args[1] as Int
                position = args[2] as Long
                timesSet++
            }
            "release" -> Unit
            else -> error("Not faked: ${method.name}")
        }.let { if (method.returnType == Void.TYPE) null else it }
            .also { if (playing && volume > 0f) heard = true }
    } as Player

    private var state: ZenState? = null
    private lateinit var engine: ZenEngine

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** A focus and a break of a minute each, twice, without bells: [focus] and [rest] play in them. */
    private fun start(focus: ZenPlaylist? = a, rest: ZenPlaylist? = r) {
        val flow = ZenFlow(
            listOf(
                ZenPhaseBlock(1, ZenPhaseKind.Focus, ZenStage(1)),
                ZenPhaseBlock(2, ZenPhaseKind.Rest, ZenStage(1)),
            ),
            repeats = 2,
        )
        val music = ZenMusic(listOfNotNull(focus?.let { 1L to it }, rest?.let { 2L to it }).toMap())
        engine = ZenEngine(context, ZenRequest(flow, music), ZenBellPlayer(context), { state = it }, {}, { player })
        engine.start(CoroutineScope(Job() + Handler(Looper.getMainLooper()).asCoroutineDispatcher().immediate))
        // The music has come in.
        pass(3_000)
    }

    private fun pick(list: ZenPlaylist?) = engine.send(ZenCommand.Music(state!!.phase, list))

    private fun assertPlays(list: ZenPlaylist) {
        assertHolds(list)
        assertTrue(playing)
        assertEquals(1f, volume, 0f)
    }

    private fun assertHolds(list: ZenPlaylist) = assertEquals(list.songs.map { "${it.id}" }, items.map { it.mediaId })

    private fun assertStill() {
        assertFalse(playing)
        assertEquals(1f, volume, 0f)
    }

    @Test
    fun theMusicChangesOverWhileTheClockRuns() {
        start()
        assertPlays(a)
        val left = state!!.remainingAt(android.os.SystemClock.elapsedRealtime())
        pick(b)
        pass(1_000)
        // Named at once, while the old music fades.
        assertEquals(b.preset, state!!.preset)
        assertHolds(a)
        assertTrue(volume in 0.01f..0.9f)
        assertFalse(state!!.changing)
        pass(3_000)
        assertPlays(b)
        assertEquals(left - 4_000, state!!.remainingAt(android.os.SystemClock.elapsedRealtime()))
    }

    @Test
    fun theBlockKeepsItAndOthersDont() {
        start()
        pick(b)
        pass(5_000)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(r)
        assertEquals(r.preset, state!!.preset)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(b)
        assertEquals(b.preset, state!!.preset)
    }

    @Test
    fun aPresetGoesOnWhereItWasLeft() {
        start()
        index = 2
        position = 42_000
        pick(b)
        pass(5_000)
        assertEquals(0, index)
        pick(a)
        pass(5_000)
        assertPlays(a)
        assertEquals(2, index)
        assertEquals(42_000, position)
    }

    @Test
    fun pickedWhilePausedItWaitsForTheSession() {
        start()
        engine.send(ZenCommand.Pause)
        pass(100)
        heard = false
        pick(c)
        pick(b)
        pass(5_000)
        assertHolds(b)
        assertStill()
        assertFalse(heard)
        engine.send(ZenCommand.Resume)
        pass(100)
        assertPlays(b)
        // No music, the same way.
        engine.send(ZenCommand.Pause)
        pick(null)
        engine.send(ZenCommand.Resume)
        pass(5_000)
        assertStill()
        assertTrue(state!!.silent)
    }

    @Test
    fun pausingDuringTheChangeSetsItQuietly() {
        // While the old music fades, and while the new comes in.
        for (at in listOf(1_000L, 2_500L)) {
            start()
            index = 1
            position = 7_000
            pick(b)
            pass(at)
            engine.send(ZenCommand.Pause)
            // Tapped twice.
            engine.send(ZenCommand.Pause)
            pass(100)
            heard = false
            pass(5_000)
            assertHolds(b)
            assertStill()
            assertFalse(heard)
            assertTrue(state!!.paused)
            engine.send(ZenCommand.Resume)
            pass(100)
            assertPlays(b)
            pick(a)
            pass(5_000)
            assertPlays(a)
            assertEquals(1, index)
            assertEquals(7_000, position)
            engine.send(ZenCommand.End)
            pass(5_000)
        }
    }

    @Test
    fun skippingOrRunningOutDuringTheChangeWins() {
        for (at in listOf(1_000L, 2_500L)) for (skip in listOf(true, false)) {
            start()
            if (!skip) pass(state!!.remainingAt(android.os.SystemClock.elapsedRealtime()) - at)
            index = 2
            position = 9_000
            pick(b)
            pass(at)
            if (skip) engine.send(ZenCommand.Skip)
            pass(6_000)
            assertEquals(ZenPhaseKind.Rest, state!!.phase.kind)
            assertPlays(r)
            engine.send(ZenCommand.Skip)
            pass(5_000)
            assertPlays(b)
            assertEquals(0, index)
            pick(a)
            pass(5_000)
            assertEquals(2, index)
            assertEquals(9_000, position)
            engine.send(ZenCommand.End)
            pass(5_000)
        }
    }

    @Test
    fun endingDuringTheChangeWins() {
        for (at in listOf(0L, 1_000L, 2_500L)) {
            start()
            pick(b)
            pass(at)
            engine.send(ZenCommand.End)
            assertTrue(state!!.ending)
            // Too late.
            pick(c)
            pass(5_000)
            assertNull(state)
            assertStill()
            assertFalse(items.any { it.mediaId == "${c.songs[0].id}" })
        }
    }

    @Test
    fun theLastOfSeveralPicksCounts() {
        start()
        val before = timesSet
        pick(b)
        pass(500)
        pick(c)
        pass(500)
        pick(b)
        pass(5_000)
        assertPlays(b)
        assertEquals(before + 1, timesSet)
        // Back to the one still fading out: it comes up again, without a break.
        pick(c)
        pass(500)
        pick(b)
        pass(5_000)
        assertPlays(b)
        assertEquals(before + 1, timesSet)
        pick(c)
        pick(null)
        pass(5_000)
        assertStill()
        assertTrue(state!!.silent)
    }

    @Test
    fun aPickForAPhaseThatIsOverIsLeftAlone() {
        start()
        val focus = state!!.phase
        engine.send(ZenCommand.Skip)
        pass(500)
        assertTrue(state!!.changing)
        engine.send(ZenCommand.Music(focus, b))
        pass(6_000)
        assertPlays(r)
        engine.send(ZenCommand.Skip)
        pass(6_000)
        assertPlays(a)
    }

    @Test
    fun aQuietPhaseCanBeGivenAPreset() {
        start(focus = null, rest = null)
        assertTrue(state!!.silent)
        assertNull(state!!.preset)
        assertStill()
        pick(b)
        pass(2_000)
        assertPlays(b)
        assertFalse(state!!.silent)
    }

    /** Songs are deleted, and the app takes them out of the player's queue. */
    private fun delete(vararg ids: Long) {
        engine.removeDeleted(ids.toSet())
        val current = items.getOrNull(index)
        items = items.filterNot { it.mediaId.toLong() in ids }
        index = items.indexOf(current).coerceAtLeast(0)
        if (items.isEmpty()) playbackState = Player.STATE_ENDED
    }

    private fun assertPlays(vararg ids: Long) {
        assertEquals(ids.map { "$it" }, items.map { it.mediaId })
        assertTrue(playing)
        assertEquals(1f, volume, 0f)
    }

    @Test
    fun deletedSongsStayAway() {
        start()
        index = 2
        position = 42_000
        delete(11, 42)
        pass(2_000)
        assertPlays(12, 13)
        // Noted at the same song, and a later phase leaves out the song it has lost.
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(41, 43)
        // Deleted while its preset waits for its next turn.
        engine.removeDeleted(setOf(12))
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(13)
        assertEquals(0, index)
        assertEquals(42_000, position)
        // Picked from a list that still has them.
        pick(b)
        engine.removeDeleted(setOf(21))
        pass(5_000)
        assertPlays(22, 23)
    }

    @Test
    fun songsKeepTheirPlacesUnderNewIds() {
        start()
        index = 1
        position = 42_000
        // One takes over the other's id; and once more, for one of them.
        assertTrue(engine.renumber(mapOf(11L to 12L, 12L to 13L, 13L to 90L, 41L to 91L)))
        engine.renumber(mapOf(90L to 92L))
        assertPlays(12, 13, 92)
        assertEquals("content://13", items[1].localConfiguration?.uri.toString().replace("///", "//"))
        assertEquals(1 to 42_000L, index to position)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(91, 42, 43)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(12, 13, 92)
        assertEquals("noted, as the player was known to hold the preset", 1 to 42_000L, index to position)
        // Picked just before the ids of its songs change.
        pick(b)
        engine.renumber(mapOf(21L to 93L))
        pass(5_000)
        assertPlays(93, 22, 23)
    }

    @Test
    fun aPresetStillStartsOverWithoutADeletedSong() {
        start()
        delete(12)
        val before = timesPlayed
        playbackState = Player.STATE_ENDED
        pass(1_500)
        assertTrue(timesPlayed > before)
    }

    @Test
    fun aPresetWithNoneLeftIsQuiet() {
        start()
        delete(11, 12, 13)
        pass(1_500)
        assertTrue(state!!.silent)
        assertEquals(a.preset, state!!.preset)
        engine.send(ZenCommand.Pause)
        engine.send(ZenCommand.Resume)
        pass(1_500)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertPlays(r)
        engine.send(ZenCommand.Skip)
        pass(5_000)
        assertStill()
        assertTrue(state!!.silent)
    }

    @Test
    fun musicTheUserPausedStartsWithANewPresetOnly() {
        start()
        playing = false
        pick(a)
        pass(5_000)
        assertFalse(playing)
        pick(b)
        pass(5_000)
        assertPlays(b)
    }
}
