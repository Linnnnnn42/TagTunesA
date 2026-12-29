package io.github.linnnnnn42.tagtunesa.ui

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.playback.ZenPick
import io.github.linnnnnn42.tagtunesa.playback.ZenPlaylist
import io.github.linnnnnn42.tagtunesa.playback.ZenPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The music a session starts with, from the setup and the presets there are. */
class ZenFlowMusicTest {
    private fun preset(id: Long, songs: List<Song>) =
        PresetCard(id, "P$id", letter = "P", rule = emptyMap(), ruleTags = emptyList(), songs, coverSongId = null, pinned = false)

    private val song = Song(id = 1, uri = "content://1", title = "Song")

    @Test
    fun eachPhaseGetsWhatWasChosenForIt() {
        val stages = listOf(
            ZenStage(5),
            ZenStage(5, presetId = 3),
            ZenStage(5, presetId = 4),
            ZenStage(5, presetId = 99),
            ZenStage(5, music = false),
            ZenStage(5, music = false, presetId = 3),
        )
        val flow = ZenFlow(stages.mapIndexed { i, stage -> ZenPhaseBlock(i + 1L, ZenPhaseKind.Focus, stage) })
        val music = flow.music(listOf(preset(3, listOf(song)), preset(4, emptyList())))
        assertEquals("not chosen, or deleted since", listOf(1L, 4L), (1..6L).filter { music.keeps(it) })
        assertEquals(listOf(2L), (1..6L).filter { music.of(it) != null })
        assertEquals(listOf(song), music.of(2)?.songs)
        // A preset without songs is a quiet phase, not one that keeps what plays.
        assertEquals(4L, music.presetOf(3)?.id)
        assertNull(music.presetOf(5))
        assertFalse(music.keeps(5))
        assertTrue(music.keeps(1))
    }

    @Test
    fun aFlowWaitsForThePresetsOnlyWhenItHasSome() {
        fun flow(stage: ZenStage) = ZenFlow(listOf(ZenPhaseBlock(1, ZenPhaseKind.Focus, stage)))
        assertTrue(ZenFlow().isReady(null))
        assertTrue(flow(ZenStage(5, music = false, presetId = 3)).isReady(null))
        assertFalse(flow(ZenStage(5, presetId = 3)).isReady(null))
        assertTrue("read, and deleted", flow(ZenStage(5, presetId = 3)).isReady(emptyList()))
    }

    @Test
    fun aRunningPhaseIsGivenWhatWasPicked() {
        val presets = listOf(preset(3, listOf(song)))
        assertEquals(ZenPick.Keep, ZenMusicChoice.Keep.pick(presets))
        assertEquals(ZenPick.None, ZenMusicChoice.None.pick(presets))
        assertEquals(ZenPlaylist(ZenPreset(3, "P3"), listOf(song)), ZenMusicChoice.Preset(3).pick(presets))
        assertNull("deleted while the menu was open", ZenMusicChoice.Preset(4).pick(presets))
    }
}
