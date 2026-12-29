package io.github.linnnnnn42.tagtunesa.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenLoop
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.choice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Zen mode's flow as it is kept, and what is read of a setup from before flows or of a damaged value. */
class ZenFlowStoreTest {
    private fun kept(flow: ZenFlow) = mutablePreferencesOf().apply { setZenFlow(flow) }.zenFlow()

    private fun read(text: String) = mutablePreferencesOf(stringPreferencesKey("zen_flow") to text).zenFlow()

    private val flow = ZenFlow(
        listOf(
            ZenBellBlock(1, ZenBellKind.Start, ZenBell(enabled = false)),
            ZenLoop(
                2,
                listOf(
                    ZenPhaseBlock(3, ZenPhaseKind.Focus, ZenStage(25, music = false, presetId = 7L)),
                    ZenBellBlock(4, ZenBellKind.End, ZenBell(soundUri = "content://media/12", soundName = "Chime \"a\"")),
                    ZenPhaseBlock(5, ZenPhaseKind.Rest, ZenStage(5, presetId = Long.MAX_VALUE)),
                ),
                times = 4,
            ),
            ZenPhaseBlock(6, ZenPhaseKind.Rest, ZenStage(30)),
        ),
        repeats = null,
    )

    @Test
    fun aFlowComesBackAsItWas() {
        assertEquals(flow, kept(flow))
        assertEquals(flow.copy(repeats = 12), kept(flow.copy(repeats = 12)))
        assertEquals(ZenFlow(), kept(ZenFlow()))
        // Emptied is a way to leave it too.
        assertEquals(ZenFlow(emptyList(), 3), kept(ZenFlow(emptyList(), 3)))
    }

    @Test
    fun blocksKeepTheirIdsWhereverTheyMove() {
        val moved = ZenFlow(flow.items.reversed(), 1)
        assertEquals(listOf(6L, 3L, 4L, 5L, 1L), kept(moved).blocks.map { it.id })
        assertEquals(moved, kept(moved))
    }

    @Test
    fun withoutIdsOfTheirOwnBlocksAreNumberedInOrder() {
        fun read(bell: String, loop: String, focus: String) = read(
            """{"version":1,"repeats":0,"items":[{"type":"end_bell","on":true$bell},""" +
                """{"type":"loop","times":3$loop,"blocks":[{"type":"focus","minutes":25,"music":true$focus}]}]}""",
        )
        fun flow(bell: Long, loop: Long, focus: Long) = ZenFlow(
            listOf(
                ZenBellBlock(bell, ZenBellKind.End),
                ZenLoop(loop, listOf(ZenPhaseBlock(focus, ZenPhaseKind.Focus, ZenStage(25))), times = 3),
            ),
            repeats = null,
        )
        assertEquals(flow(7, 3, 5), read(""","id":7""", ""","id":3""", ""","id":5"""))
        // None at all.
        assertEquals(flow(1, 2, 3), read("", "", ""))
        // Some, the same twice, or not a number: the flow itself is still good.
        assertEquals(flow(1, 2, 3), read(""","id":7""", "", ""","id":5"""))
        assertEquals(flow(1, 2, 3), read(""","id":7""", ""","id":3""", ""","id":7"""))
        assertEquals(flow(1, 2, 3), read(""","id":7""", ""","id":"x"""", ""","id":5"""))
    }

    @Test
    fun withNothingKeptItIsTheDefault() {
        assertEquals(ZenFlow(), mutablePreferencesOf().zenFlow())
    }

    private fun before(vararg more: Preferences.Pair<*>) = mutablePreferencesOf(
        intPreferencesKey("zen_focus_minutes") to 45,
        booleanPreferencesKey("zen_focus_music") to true,
        longPreferencesKey("zen_focus_preset") to 3L,
        intPreferencesKey("zen_rest_minutes") to 15,
        booleanPreferencesKey("zen_rest_music") to false,
        longPreferencesKey("zen_rest_preset") to 4L,
        booleanPreferencesKey("zen_start_bell_on") to false,
        booleanPreferencesKey("zen_end_bell_on") to true,
        stringPreferencesKey("zen_end_bell_uri") to "content://media/9",
        stringPreferencesKey("zen_end_bell_name") to "Bowl",
        intPreferencesKey("zen_rounds") to 6,
        *more,
    )

    private val beforeAsFlow = ZenFlow.classic(
        startBell = ZenBell(enabled = false),
        focus = ZenStage(45, music = true, presetId = 3L),
        endBell = ZenBell(soundUri = "content://media/9", soundName = "Bowl"),
        rest = ZenStage(15, music = false, presetId = 4L),
        repeats = 6,
    )

    @Test
    fun aSetupFromBeforeFlowsComesOver() {
        assertEquals(beforeAsFlow, before().zenFlow())
        assertNull(before(intPreferencesKey("zen_rounds") to 0).zenFlow().repeats)
        // Only what was changed was kept at first.
        assertEquals(
            ZenFlow.classic(focus = ZenStage(30)),
            mutablePreferencesOf(intPreferencesKey("zen_focus_minutes") to 30).zenFlow(),
        )
    }

    /** Settings kept before a phase could keep what plays: music without a preset was quiet then. */
    @Test
    fun aPhaseWithoutAPresetKeepsWhatPlaysAndTheOthersStayAsTheyWere() {
        val kept = read(
            """{"version":1,"repeats":4,"items":[{"type":"focus","minutes":50,"music":true},""" +
                """{"type":"break","minutes":10,"music":true,"preset":3},{"type":"focus","minutes":5,"music":false},""" +
                """{"type":"break","minutes":5,"music":false,"preset":3}]}""",
        )
        val choices = listOf(ZenMusicChoice.Keep, ZenMusicChoice.Preset(3), ZenMusicChoice.None, ZenMusicChoice.None)
        assertEquals(choices, kept.blocks.map { (it as ZenPhaseBlock).stage.choice(listOf(3L)) })
        val classic = mutablePreferencesOf(booleanPreferencesKey("zen_rest_music") to false).zenFlow()
        assertEquals(
            listOf(ZenMusicChoice.Keep, ZenMusicChoice.None),
            classic.blocks.filterIsInstance<ZenPhaseBlock>().map { it.stage.choice(emptyList()) },
        )
    }

    @Test
    fun aKeptFlowGoesBeforeTheOldSetupWhichStays() {
        val prefs = before()
        prefs.setZenFlow(flow)
        assertEquals(flow, prefs.zenFlow())
        prefs.remove(stringPreferencesKey("zen_flow"))
        assertEquals(beforeAsFlow, prefs.zenFlow())
    }

    @Test
    fun whatCannotBeReadIsTheDefault() {
        val good = ZenFlowCodec.encode(flow)
        val damaged = listOf(
            "", "x", "[]", "{}", good.dropLast(5),
            good.replace("\"version\":1", "\"version\":2"),
            """{"version":1,"repeats":2}""",
            """{"version":1,"repeats":2,"items":[{"type":"nap","minutes":5,"music":true}]}""",
            """{"version":1,"repeats":2,"items":[{"type":"focus","minutes":"long","music":true}]}""",
            """{"version":1,"repeats":2,"items":[{"type":"loop","times":2,"blocks":[]}]}""",
            """{"version":1,"repeats":2,"items":[{"type":"loop","times":2,"blocks":[{"type":"loop","times":2,"blocks":[]}]}]}""",
            """{"version":1,"repeats":2,"items":[null]}""",
            """{"version":1,"repeats":2,"items":[${List(31) { """{"type":"start_bell","on":true}""" }.joinToString(",")}]}""",
        )
        for (text in damaged) assertEquals(text, ZenFlow(), read(text))
        // It is the default even over an old setup.
        assertEquals(ZenFlow(), before(stringPreferencesKey("zen_flow") to "x").zenFlow())
    }

    @Test
    fun numbersOutOfRangeAreBroughtBackIn() {
        val read = read(
            """{"version":1,"repeats":99,"items":[{"type":"loop","times":1,"blocks":[{"type":"focus","minutes":0,"music":true}]}]}""",
        )
        assertEquals(ZenFlow(listOf(ZenLoop(1, listOf(ZenPhaseBlock(2, ZenPhaseKind.Focus, ZenStage(1))), times = 2)), 12), read)
    }
}
