package io.github.linnnnnn42.tagtunesa.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.lang.reflect.Proxy
import java.time.Duration

/**
 * The music of a running session, changed for the current phase and kept from phase to phase, with a
 * player that only keeps its state.
 */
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

    /** Whether the player began to play by being made ready, as it does when it still means to play. */
    private var startedItself = false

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
            "prepare" -> {
                if (playbackState == Player.STATE_IDLE && playing && items.isNotEmpty()) startedItself = true
                playbackState = if (items.isEmpty()) Player.STATE_ENDED else Player.STATE_READY
            }
            "setMediaItems" -> {
                @Suppress("UNCHECKED_CAST")
                items = args[0] as List<MediaItem>
                index = args[1] as Int
                position = args[2] as Long
                if (playbackState != Player.STATE_IDLE && playing && items.isNotEmpty()) startedItself = true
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

    /** The volume of the music as each bell began to ring; 0 when nothing played. */
    private val bells = ArrayList<Float>()
    private lateinit var scope: CoroutineScope

    /**
     * A focus and a break of a minute each, twice: [focus] and [rest] play in them. With [bells], one
     * of [BELL_MS] rings before each focus, and two before each break.
     */
    private fun start(focus: ZenPick = a, rest: ZenPick = r, bells: Boolean = false, wait: Long = 3_000) {
        val flow = ZenFlow(
            listOfNotNull(
                ZenBellBlock(3, ZenBellKind.Start).takeIf { bells },
                ZenPhaseBlock(1, ZenPhaseKind.Focus, ZenStage(1)),
                ZenBellBlock(4, ZenBellKind.End).takeIf { bells },
                ZenBellBlock(5, ZenBellKind.End).takeIf { bells },
                ZenPhaseBlock(2, ZenPhaseKind.Rest, ZenStage(1)),
            ),
            repeats = 2,
        )
        val music = ZenMusic(mapOf(1L to focus, 2L to rest))
        val ring: suspend (ZenBellKind, Any) -> Unit = { _, _ ->
            this.bells += if (playing) volume else 0f
            delay(BELL_MS)
        }
        engine = ZenEngine(context, ZenRequest(flow, music), ring, { state = it }, {}, { player })
        scope = CoroutineScope(Job() + Handler(Looper.getMainLooper()).asCoroutineDispatcher().immediate)
        engine.start(scope)
        // The music has come in.
        pass(wait)
    }

    private fun pick(pick: ZenPick) = engine.send(ZenCommand.Music(state!!.phase, pick))

    /** What the user plays by themselves: not the session's. */
    private val own = preset(9)

    private fun userPlays(list: ZenPlaylist = own, at: Int = 1, from: Long = 30_000) {
        items = list.songs.map { MediaItem.Builder().setMediaId("${it.id}").build() }
        index = at
        position = from
        playbackState = Player.STATE_READY
        playing = true
    }

    /** The user's music goes on where it was, as if there were no session. */
    private fun assertUntouched(at: Int = 1, from: Long = 30_000) {
        assertPlays(own)
        assertEquals(at to from, index to position)
        assertEquals("nothing set or started", 0 to 0, timesSet to timesPlayed)
    }

    private fun skip(wait: Long = 12_000) {
        engine.send(ZenCommand.Skip)
        pass(wait)
    }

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
        pick(ZenPick.None)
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
        pick(ZenPick.None)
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
        start(focus = ZenPick.None, rest = ZenPick.None)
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

    // ---- Keeping what plays --------------------------------------------------------------------

    @Test
    fun keepingLeavesTheUsersMusicAlone() {
        userPlays()
        start(ZenPick.Keep, ZenPick.Keep, wait = 1)
        assertUntouched()
        assertFalse(state!!.changing)
        assertTrue(state!!.keeps)
        assertFalse(state!!.silent)
        assertNull(state!!.preset)
        // Without a bell its volume doesn't move, not for a moment.
        engine.send(ZenCommand.Skip)
        for (i in 1..60) {
            pass(50)
            assertUntouched()
        }
        // The same when the time runs out.
        pass(60_000)
        assertEquals(2, state!!.phase.index)
        assertUntouched()
    }

    @Test
    fun nothingStartsByItself() {
        start(ZenPick.Keep, ZenPick.Keep, bells = true, wait = 12_000)
        skip()
        assertStill()
        assertFalse(heard)
        assertEquals(0, timesPlayed)
        // Music that is paused stays so, and the user may start it at any time.
        userPlays()
        playing = false
        skip()
        assertStill()
        playing = true
        pass(5_000)
        assertUntouched()
        assertEquals(listOf(0f, 0f, 0f, 0f), bells)
    }

    @Test
    fun theBellsRingOverItTurnedDown() {
        userPlays()
        start(ZenPick.Keep, ZenPick.Keep, bells = true, wait = DUCK_MS + BELL_MS / 2)
        assertEquals(DUCKED, volume, 0.001f)
        pass(BELL_MS / 2 + 2_000)
        assertUntouched()
        // Down for as long as both ring.
        engine.send(ZenCommand.Skip)
        pass(DUCK_MS + BELL_MS + BELL_MS / 2)
        assertEquals(DUCKED, volume, 0.001f)
        assertTrue(state!!.changing)
        pass(BELL_MS / 2 + 2_000)
        assertUntouched()
        bells.forEach { assertEquals(DUCKED, it, 0.001f) }
        assertEquals(3, bells.size)
    }

    @Test
    fun aPresetGoesOnThroughAPhaseThatKeepsItAndIsLeftWhereItGot() {
        start(a, ZenPick.Keep)
        index = 1
        position = 42_000
        val set = timesSet
        skip()
        assertPlays(a)
        assertEquals("not set anew", set, timesSet)
        assertEquals(1 to 42_000L, index to position)
        assertNull(state!!.preset)
        // It gets on in the break, and its next phase goes on from there.
        index = 2
        position = 5_000
        skip()
        assertPlays(a)
        assertEquals(2 to 5_000L, index to position)
        assertEquals(set + 1, timesSet)
    }

    @Test
    fun aPresetsPlaceHoldsWhenTheUserPlaysSomethingElseInThePhaseAfter() {
        start(a, ZenPick.Keep)
        skip()
        index = 2
        position = 5_000
        pass(1_500)
        userPlays()
        pass(1_500)
        assertPlays(own)
        // The preset takes the place of the user's music.
        skip()
        assertPlays(a)
        assertEquals(2 to 5_000L, index to position)
    }

    @Test
    fun keptMusicFadesOutForAPresetAndForNoMusic() {
        for (next in listOf(r, ZenPick.None)) {
            userPlays()
            start(ZenPick.Keep, next)
            assertPlays(own)
            engine.send(ZenCommand.Skip)
            pass(1_000)
            assertHolds(own)
            assertTrue(volume in 0.01f..0.9f)
            pass(5_000)
            if (next is ZenPlaylist) assertPlays(next) else assertStill()
            // None of it comes back by itself.
            val plays = playing
            skip()
            assertEquals(plays, playing)
            engine.send(ZenCommand.End)
            pass(5_000)
        }
    }

    @Test
    fun keptMusicThatRunsOutIsThePlayersToRepeat() {
        start(a, ZenPick.Keep)
        val before = timesPlayed
        // In its own phase it starts over, also when that ends right then.
        playbackState = Player.STATE_ENDED
        skip()
        assertEquals(Player.STATE_READY, playbackState)
        assertEquals(before + 1, timesPlayed)
        playbackState = Player.STATE_ENDED
        pass(5_000)
        assertEquals(before + 1, timesPlayed)
        assertEquals(Player.STATE_ENDED, playbackState)
        // Played through: from its first song the next time.
        index = 2
        skip()
        assertPlays(a)
        assertEquals(0, index)
    }

    @Test
    fun pausingPausesKeptMusicAndResumingGoesOnWithIt() {
        userPlays()
        start(ZenPick.Keep, ZenPick.Keep)
        engine.send(ZenCommand.Pause)
        pass(1_000)
        assertStill()
        engine.send(ZenCommand.Resume)
        pass(100)
        assertPlays(own)
        assertEquals(1 to 30_000L, index to position)
        // Paused by the user before: it isn't started.
        playing = false
        engine.send(ZenCommand.Pause)
        engine.send(ZenCommand.Resume)
        pass(1_000)
        assertStill()
    }

    @Test
    fun skippingWhilePausedGoesOnWithKeptMusic() {
        for (withBells in listOf(false, true)) {
            userPlays()
            start(ZenPick.Keep, ZenPick.Keep, bells = withBells, wait = 12_000)
            engine.send(ZenCommand.Pause)
            pass(1_000)
            assertStill()
            skip()
            assertPlays(own)
            assertFalse(state!!.paused)
            // Unless it wasn't playing.
            playing = false
            engine.send(ZenCommand.Pause)
            skip()
            assertStill()
            engine.send(ZenCommand.End)
            pass(20_000)
        }
    }

    @Test
    fun theSessionEndsWithTheMusicFadedOutWhateverTheLastPhasePlays() {
        for (early in listOf(false, true)) {
            userPlays()
            start(ZenPick.Keep, ZenPick.Keep, bells = true, wait = 12_000)
            skip()
            skip()
            assertPlays(own)
            bells.clear()
            if (early) engine.send(ZenCommand.End) else pass(state!!.remainingAt(android.os.SystemClock.elapsedRealtime()))
            pass(DUCK_MS + BELL_MS / 2)
            assertTrue(state!!.ending)
            assertEquals(DUCKED, volume, 0.001f)
            assertTrue(playing)
            pass(2 * BELL_MS + 3_000)
            assertNull(state)
            assertStill()
            assertHolds(own)
            assertEquals(DUCKED, bells.first(), 0.001f)
        }
    }

    @Test
    fun theVolumeIsBackWhateverComesBetween() {
        // At moments before, during and after the bells, and while the music comes back.
        for (at in listOf(300L, 1_000L, 5_000L, 7_500L, 8_000L)) {
            val meanwhile = mapOf<String, () -> Unit>(
                "paused" to { engine.send(ZenCommand.Pause) },
                "skipped" to { engine.send(ZenCommand.Skip) },
                "ended" to { engine.send(ZenCommand.End) },
                "other music" to { pick(b) },
                "no music" to { pick(ZenPick.None) },
                "stopped by the user" to { playing = false },
                "another song of the user's" to { userPlays(c) },
                "the service destroyed" to { scope.cancel() },
            )
            for ((what, happen) in meanwhile) {
                userPlays()
                volume = 1f
                start(ZenPick.Keep, ZenPick.Keep, bells = true, wait = 12_000)
                engine.send(ZenCommand.Skip)
                pass(at)
                happen()
                pass(25_000)
                assertEquals("$what at $at", 1f, volume, 0f)
                when (what) {
                    "skipped" -> assertPlays(own)
                    "another song of the user's" -> assertPlays(c)
                    "paused", "ended", "stopped by the user" -> assertFalse("$what at $at", playing)
                }
                if (state != null) scope.cancel()
                pass(100)
            }
        }
    }

    @Test
    fun endingDuringTheBellsRingsNoOther() {
        userPlays()
        start(ZenPick.Keep, ZenPick.Keep, bells = true, wait = 12_000)
        bells.clear()
        engine.send(ZenCommand.Skip)
        pass(DUCK_MS + BELL_MS / 2)
        engine.send(ZenCommand.End)
        pass(10_000)
        assertNull(state)
        assertStill()
        assertEquals(1, bells.size)
    }

    @Test
    fun keepingCanBePickedAndLeftInARunningPhase() {
        start()
        val set = timesSet
        pick(ZenPick.Keep)
        pass(3_000)
        assertPlays(a)
        assertTrue(state!!.keeps)
        assertNull(state!!.preset)
        // Its preset again: it plays already.
        pick(a)
        pass(3_000)
        assertPlays(a)
        assertEquals(set, timesSet)
        assertEquals(a.preset, state!!.preset)
        // From the user's own music, as from any other.
        pick(ZenPick.Keep)
        userPlays()
        pass(1_500)
        assertPlays(own)
        pick(b)
        pass(5_000)
        assertPlays(b)
        pick(ZenPick.Keep)
        pick(ZenPick.None)
        pass(5_000)
        assertStill()
        assertTrue(state!!.silent)
        // Nothing plays, so nothing starts.
        pick(ZenPick.Keep)
        pass(5_000)
        assertStill()
        assertFalse(state!!.silent)
    }

    @Test
    fun keepingPickedWhileTheMusicChangesOverGoesOnWithWhatPlays() {
        // The old music still fades; the new one comes in.
        for ((at, plays) in listOf(500L to a, 2_500L to b)) for (other in listOf(b, ZenPick.None)) {
            if (other == ZenPick.None && plays == b) continue
            start()
            pick(other)
            pass(at)
            pick(ZenPick.Keep)
            pass(3_000)
            assertPlays(plays)
            scope.cancel()
            pass(100)
        }
    }

    @Test
    fun keepingPickedWhilePausedLeavesItPausedAndResumable() {
        start()
        engine.send(ZenCommand.Pause)
        pick(ZenPick.Keep)
        pass(3_000)
        assertStill()
        assertHolds(a)
        engine.send(ZenCommand.Resume)
        pass(100)
        assertPlays(a)
        assertTrue(state!!.keeps)
    }

    /** What was picked and unpicked during the pause doesn't count: only whether music played before it. */
    @Test
    fun keepingPickedAgainDuringAPauseGoesOnOnlyIfMusicPlayedBefore() {
        for (plays in listOf(true, false)) for (between in listOf(listOf(ZenPick.None), listOf(b), listOf(b, ZenPick.None), listOf(ZenPick.None, b))) {
            userPlays()
            playing = plays
            start(ZenPick.Keep, ZenPick.Keep)
            engine.send(ZenCommand.Pause)
            pass(1_000)
            between.forEach(::pick)
            pass(1_000)
            pick(ZenPick.Keep)
            pass(1_000)
            assertStill()
            assertEquals(plays, state!!.resumes)
            engine.send(ZenCommand.Resume)
            pass(3_000)
            // What is in the player by now: the preset, if it was put there.
            assertHolds(if (b in between) b else own)
            assertEquals("$plays, $between", plays, playing)
            assertEquals(1f, volume, 0f)
            assertFalse(state!!.resumes)
            scope.cancel()
            pass(100)
        }
    }

    @Test
    fun keepingPickedInAPauseThatCutAChangeShort() {
        // The music still faded out for the pick, or the pick came in.
        for (at in listOf(500L, 2_500L)) for (picked in listOf(b, ZenPick.None)) {
            if (at > 2_000 && picked == ZenPick.None) continue
            start()
            pick(picked)
            pass(at)
            engine.send(ZenCommand.Pause)
            pick(ZenPick.Keep)
            pass(1_000)
            assertStill()
            engine.send(ZenCommand.Resume)
            pass(3_000)
            assertPlays(if (picked == b) b else a)
            scope.cancel()
            pass(100)
        }
    }

    @Test
    fun aPresetsPlaceIsStillNotedAfterNoMusicWasPickedByMistake() {
        start()
        engine.send(ZenCommand.Pause)
        pick(ZenPick.None)
        pick(ZenPick.Keep)
        engine.send(ZenCommand.Resume)
        pass(500)
        assertPlays(a)
        index = 2
        position = 8_000
        skip()
        assertPlays(r)
        engine.send(ZenCommand.Skip)
        pass(100)
        pass(5_000)
        pick(a)
        pass(5_000)
        assertPlays(a)
        assertEquals(2 to 8_000L, index to position)
    }

    /** As after an error: the player stopped, but still means to play once it is made ready. */
    @Test
    fun aPlayerThatFailedOrWasEmptiedDoesNotStartByItself() {
        for (emptied in listOf(false, true)) for (next in listOf(ZenPick.Keep, r)) {
            userPlays()
            if (emptied) items = emptyList()
            playbackState = if (emptied) Player.STATE_ENDED else Player.STATE_IDLE
            start(ZenPick.Keep, next)
            assertFalse(startedItself)
            assertEquals(0, timesPlayed)
            // A player left without songs has nothing to play, whatever it means to do.
            if (items.isNotEmpty()) assertStill()
            scope.cancel()
            pass(100)
        }
    }

    @Test
    fun aPauseTellsWhetherMusicGoesOnWithTheSession() {
        userPlays()
        start(ZenPick.Keep, ZenPick.Keep)
        assertFalse(state!!.resumes)
        engine.send(ZenCommand.Pause)
        pass(100)
        assertTrue(state!!.resumes)
        engine.send(ZenCommand.Resume)
        pass(100)
        assertFalse(state!!.resumes)
        playing = false
        engine.send(ZenCommand.Pause)
        pass(100)
        assertFalse(state!!.resumes)
    }

    @Test
    fun musicPickedJustBeforeThePhaseEndsIsWhatTheNextOneKeeps() {
        for (at in listOf(100L, 1_000L, 2_500L)) {
            start(a, ZenPick.Keep)
            pick(b)
            pass(at)
            skip()
            assertPlays(b)
            scope.cancel()
            pass(100)
            start(a, ZenPick.Keep)
            pick(ZenPick.None)
            pass(at)
            skip()
            assertStill()
            scope.cancel()
            pass(100)
        }
    }

    private companion object {
        const val BELL_MS = 3_000L
        const val DUCK_MS = 600L
        const val DUCKED = 0.25f
    }
}
