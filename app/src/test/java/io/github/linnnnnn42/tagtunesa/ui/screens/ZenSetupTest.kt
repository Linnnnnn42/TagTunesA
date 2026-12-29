package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenLoop
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Arranging a flow on the setup page by finger and by screen reader, in a real (Robolectric) window.
 *
 * Compose's main dispatcher keeps to the frame clock of the first test that used it, [ZenScreenTest]
 * maybe. Instrumenting a package of its own, whatever it is, gives this class a sandbox of its own,
 * and so a dispatcher.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.zensetup"])
class ZenSetupTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private var flow by mutableStateOf(ZenFlow())
    private var totalMs by mutableStateOf(0L)
    private var presets by mutableStateOf(emptyList<PresetCard>())

    // ---- Tools ---------------------------------------------------------------------------------

    private fun show() {
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ZenScreen(
                    open = true,
                    flow = flow,
                    totalMs = totalMs,
                    state = null,
                    display = ZenDisplay(),
                    presets = presets,
                    song = null,
                    isPlaying = false,
                    covered = false,
                    actions = ZenActions(
                        onClose = {}, onUpdate = { flow = it(flow) }, onStart = {}, onStyle = {}, onClock = {}, onChart = {},
                        controls = ZenControls(
                            onPause = {}, onResume = {}, onSkip = {}, onEnd = {}, onMusic = { _, _ -> }, onKeepScreenOn = {},
                        ),
                    ),
                )
            }
        }
        pass(1_000)
    }

    /** Time passing, a frame at a time. */
    private fun pass(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeRoot().measureAndLayoutForTest()
    }

    private fun root(): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun composeRoot(): ViewRootForTest {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(root())!!
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeRoot().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun SemanticsNode.says(text: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith(text) } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true

    private fun find(text: String): SemanticsNode = checkNotNull(nodes().firstOrNull { it.says(text) }) { "No \"$text\"" }

    private fun shows(text: String) = nodes().any { it.says(text) }

    private fun bounds(text: String): Rect = find(text).boundsInRoot

    /** The row that has [text]: what a tap on it presses. */
    private fun row(text: String): SemanticsNode =
        generateSequence(find(text)) { it.parent }.first { it.config.getOrNull(SemanticsActions.OnClick) != null }

    private fun press(text: String) {
        row(text).config[SemanticsActions.OnClick].action!!()
        pass(600)
    }

    private fun act(text: String, action: String) {
        row(text).config[SemanticsActions.CustomActions].single { it.label == action }.action()
        pass(600)
    }

    private val dp get() = activity.resources.displayMetrics.density

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        root().dispatchTouchEvent(event)
        event.recycle()
    }

    /**
     * Drags the row of [text] by its handle [dy] down (or up), and holds it there for [hold]; [then] sees it
     * held. It is let go, unless the drag ends some other way: by [end].
     */
    private fun drag(text: String, dy: Float, hold: Long = 500, end: Int = MotionEvent.ACTION_UP, then: () -> Unit = {}) {
        val x = root().width - (16 + 24) * dp
        val y = bounds(text).center.y
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, y, down)
        for (i in 1..20) {
            pass(16)
            touch(MotionEvent.ACTION_MOVE, x, y + dy * i / 20, down)
        }
        pass(hold)
        then()
        touch(end, x, y + dy, down)
        pass(800)
    }

    /** The flow in short: "s 50 e 10", loops in brackets; phases are their minutes. */
    private fun text(items: List<Any> = flow.items): String = items.joinToString(" ") { item ->
        when (item) {
            is ZenPhaseBlock -> item.stage.minutes.toString()
            is ZenBellBlock -> if (item.kind == ZenBellKind.Start) "s" else "e"
            is ZenLoop -> "(" + text(item.blocks) + ")"
            else -> error("$item")
        }
    }

    private fun focus(id: Long, minutes: Int) = ZenPhaseBlock(id, ZenPhaseKind.Focus, ZenStage(minutes))
    private fun rest(id: Long, minutes: Int) = ZenPhaseBlock(id, ZenPhaseKind.Rest, ZenStage(minutes))

    private fun set(vararg items: io.github.linnnnnn42.tagtunesa.domain.ZenItem, repeats: Int? = 2) {
        flow = ZenFlow(items.toList(), repeats)
        pass(600)
    }

    // ---- Checks --------------------------------------------------------------------------------

    // One test for them all, for the same reason.
    @Test
    fun aFlowIsArranged() {
        show()
        for (check in listOf(
            ::theTimeInAllTakesNoRoomFromTheFlow,
            ::oneRowOpensAtATime,
            ::blocksAreDraggedIntoOrder,
            ::blocksAreDraggedIntoAndOutOfALoop,
            ::aLoopIsDraggedWhole,
            ::aLongFlowScrollsUnderTheFinger,
            ::aCancelledDragLeavesNothingBehind,
            ::aChangeDuringADragStays,
            ::aDeletionCanBeTakenBack,
            ::blocksAreAddedAtTheEnd,
            ::aNewLoopComesFolded,
            ::startWaitsForAFocus,
            ::aBreakThatNeverComesSaysSo,
            ::screenReadersMoveBlocks,
            ::theMusicIsPickedFromOneMenu,
        )) {
            check()
        }
    }

    private fun theTimeInAllTakesNoRoomFromTheFlow() {
        val flowTop = bounds("50 min").top
        val back = bounds("Back")
        totalMs = 754 * 60_000L
        pass(100)
        assertTrue(shows("12 h 34 min in all"))
        assertTrue(shows("12 hours 34 minutes in all"))
        assertTrue(bounds("12 h 34 min in all").top >= bounds("Zen mode").bottom)
        assertEquals(flowTop, bounds("50 min").top, 0f)
        assertEquals(back, bounds("Back"))
        totalMs = 0L
        pass(100)
        assertFalse(shows("12 h 34 min in all"))
    }

    private fun oneRowOpensAtATime() {
        assertFalse(shows("Music"))
        val folded = bounds("10 min").top
        press("50 min")
        assertTrue(shows("Music"))
        assertTrue(bounds("10 min").top > folded + 100 * dp)
        press("Repeat the whole flow")
        assertFalse(shows("Music"))
        assertTrue(shows("More times"))
        press("Repeat the whole flow")
        assertEquals(folded, bounds("10 min").top, 1f)
    }

    private fun blocksAreDraggedIntoOrder() {
        set(focus(1, 11), focus(2, 12), rest(3, 13))
        val rowHeight = bounds("12 min").top - bounds("11 min").top
        val from = bounds("11 min").top
        val last = bounds("13 min").top
        // The order shows while it is held, and is kept as it is let go.
        drag("11 min", rowHeight * 1.8f) {
            assertEquals("11 12 13", text())
            assertTrue(bounds("12 min").top < bounds("13 min").top)
            assertEquals(from, bounds("12 min").top, 1f)
            // Under the finger, less the way it takes to be a drag.
            assertEquals(from + rowHeight * 1.8f, bounds("11 min").top, 20 * dp)
        }
        assertEquals("12 13 11", text())
        assertEquals(last, bounds("11 min").top, 1f)
        drag("11 min", -rowHeight * 0.8f)
        assertEquals("12 11 13", text())
        // Not far enough: back where it was.
        drag("11 min", rowHeight * 0.3f)
        assertEquals("12 11 13", text())
        assertEquals(from + rowHeight, bounds("11 min").top, 1f)
        // An open one folds as it is dragged.
        press("11 min")
        assertTrue(shows("Music"))
        drag("11 min", -rowHeight * 0.9f)
        assertFalse(shows("Music"))
        assertEquals("11 12 13", text())
    }

    private fun blocksAreDraggedIntoAndOutOfALoop() {
        set(focus(1, 11), ZenLoop(2, listOf(focus(3, 12)), times = 3), rest(4, 13))
        val rowHeight = bounds("12 min").top - bounds("Loop").top
        // Past the loop's head: inside.
        drag("11 min", rowHeight)
        assertEquals("(11 12) 13", text())
        drag("13 min", -rowHeight * 0.7f)
        assertEquals("(11 12 13)", text())
        drag("13 min", rowHeight * 0.4f)
        assertEquals("(11 12) 13", text())
        // Above it: out at the top. The last one out takes the loop with it.
        drag("11 min", -rowHeight)
        assertEquals("11 (12) 13", text())
        drag("12 min", -rowHeight) { assertTrue(shows("Loop")) }
        assertEquals("11 12 13", text())
        assertFalse(shows("Loop"))
    }

    private fun aLoopIsDraggedWhole() {
        set(focus(1, 11), ZenLoop(2, listOf(focus(3, 12), rest(4, 13)), times = 3), ZenLoop(5, listOf(focus(6, 14), rest(7, 15))))
        val rowHeight = bounds("13 min").top - bounds("12 min").top
        val apart = bounds("12 min").top - bounds("× 3").top
        drag("× 3", -rowHeight) { assertEquals(apart, bounds("12 min").top - bounds("× 3").top, 1f) }
        assertEquals("(12 13) 11 (14 15)", text())
        // Never into the other loop, wherever it is let go.
        drag("× 3", rowHeight * 2.2f)
        assertEquals("11 (12 13) (14 15)", text())
        drag("× 3", rowHeight * 3)
        assertEquals("11 (14 15) (12 13)", text())
    }

    private fun aLongFlowScrollsUnderTheFinger() {
        set(*Array(30) { focus(it + 1L, 101 + it) })
        val first = bounds("101 min").center.y
        // Held at the foot of the page, the rest comes up.
        drag("101 min", bounds("Start focusing").top - 40 * dp - first, hold = 3_000)
        assertEquals((102..130).joinToString(" ") + " 101", text())
        // And back to the top.
        drag("101 min", first - bounds("101 min").center.y, hold = 3_000)
        assertEquals((101..130).joinToString(" "), text())
    }

    private fun aCancelledDragLeavesNothingBehind() {
        set(focus(1, 11), focus(2, 12), rest(3, 13))
        val from = bounds("11 min").top
        val rowHeight = bounds("12 min").top - from
        drag("11 min", rowHeight * 1.8f, end = MotionEvent.ACTION_CANCEL) {
            assertEquals(from, bounds("12 min").top, 1f)
        }
        assertEquals("11 12 13", text())
        assertEquals(from, bounds("11 min").top, 1f)
        assertEquals(from + rowHeight, bounds("12 min").top, 1f)
        // And it can be dragged again.
        drag("11 min", rowHeight)
        assertEquals("12 11 13", text())
    }

    private fun aChangeDuringADragStays() {
        set(focus(1, 11), focus(2, 12), rest(3, 13))
        val from = bounds("11 min").top
        val rowHeight = bounds("12 min").top - from
        act("11 min", "Delete")
        // Undone with another finger: it shows at once, and what was dragged is back in its place.
        drag("12 min", rowHeight) {
            press("Undo")
            assertEquals(from, bounds("11 min").top, 1f)
            assertEquals(from + rowHeight, bounds("12 min").top, 1f)
        }
        assertEquals("11 12 13", text())
        // Let go before the change shows.
        drag("11 min", rowHeight) { flow = flow.copy(items = flow.items + focus(4, 14)) }
        assertEquals("11 12 13 14", text())
        assertEquals(from, bounds("11 min").top, 1f)
        // How often it all repeats has no part in the order.
        drag("11 min", rowHeight) { flow = flow.copy(repeats = 5) }
        assertEquals("12 11 13 14", text())
        assertEquals(5, flow.repeats)
    }

    private fun aDeletionCanBeTakenBack() {
        set(focus(1, 11), ZenLoop(2, listOf(rest(3, 12))), focus(4, 13))
        val before = flow
        press("12 min")
        press("Delete")
        assertEquals("11 13", text())
        assertTrue(shows("Deleted: Break"))
        press("Undo")
        assertEquals(before, flow)
        assertFalse(shows("Undo"))
        // Of two in a row, the last.
        act("11 min", "Delete")
        act("13 min", "Delete")
        assertEquals("(12)", text())
        press("Undo")
        assertEquals("(12) 13", text())
        flow = before
        pass(600)
        // The next change keeps it deleted.
        act("Loop", "Delete with its blocks")
        assertTrue(shows("Deleted: Loop"))
        act("13 min", "Move up")
        pass(500)
        assertFalse(shows("Undo"))
        assertEquals("13 11", text())
        set(ZenLoop(2, listOf(rest(3, 12), focus(4, 13))))
        act("Loop", "Remove the loop, keep its blocks")
        assertEquals("12 13", text())
    }

    /** Adds a block by the button's menu. */
    private fun add(name: String) {
        press("Add")
        // The menu is a window of its own.
        val menu = android.view.inspector.WindowInspector.getGlobalWindowViews().last()
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        val item = all(find(menu)!!.semanticsOwner.rootSemanticsNode).last { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
        }
        item.config[SemanticsActions.OnClick].action!!()
        pass(600)
    }

    private fun blocksAreAddedAtTheEnd() {
        set(focus(1, 11))
        add("Bell")
        add("Break")
        add("Bell")
        add("Loop")
        assertEquals("11 e 10 s (50 10)", text())
    }

    private fun aNewLoopComesFolded() {
        for (gone in listOf("Delete with its blocks", "Remove the loop, keep its blocks", "Move up")) {
            // The next loop gets the id that this one leaves free.
            val (loop, block) = if (gone.startsWith("Delete")) 2L to 3L else 3L to 2L
            set(focus(1, 11), ZenLoop(loop, listOf(focus(block, 12))))
            press("Loop")
            assertTrue(shows("More times"))
            act(if (gone == "Move up") "12 min" else "Loop", gone)
            assertFalse(shows("Loop"))
            add("Loop")
            assertEquals(loop, flow.items.last().id)
            assertFalse(gone, shows("More times"))
        }
    }

    private fun startWaitsForAFocus() {
        fun canStart() = row("Start focusing").config.getOrNull(SemanticsProperties.Disabled) == null
        assertTrue(canStart())
        set(rest(1, 11))
        assertFalse(canStart())
        assertTrue(shows("Add a focus block to start"))
        set()
        assertFalse(canStart())
        set(focus(1, 11))
        assertTrue(canStart())
        assertFalse(shows("Add a focus block to start"))
    }

    private fun aBreakThatNeverComesSaysSo() {
        set(focus(1, 11), rest(2, 12), repeats = 1)
        assertTrue(shows("12 min · left out at the end"))
        set(focus(1, 11), rest(2, 12), repeats = 2)
        assertTrue(shows("12 min · keeps the current music"))
    }

    private fun preset(id: Long, name: String, songs: Int) = PresetCard(
        id, name, letter = "P", rule = emptyMap(), ruleTags = emptyList(),
        songs = List(songs) { Song(id = it + 1L, uri = "content://$it", title = "$it") }, coverSongId = null, pinned = false,
    )

    /** The rows of the open menu, a window of its own. */
    private fun menuItems(): List<SemanticsNode> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null)) as List<*>
        val menu = views.filterIsInstance<View>().single { it !== activity.window.decorView }
        fun compose(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { compose(g.getChildAt(it)) } }
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(compose(menu)!!.semanticsOwner.rootSemanticsNode).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
    }

    private fun theMusicIsPickedFromOneMenu() {
        fun SemanticsNode.text() = config[SemanticsProperties.Text].first().text
        presets = listOf(preset(3, "Piano", 2), preset(4, "Empty", 0))
        set(focus(1, 11))
        press("11 min")
        fun choose(name: String, ticked: String) {
            press("Music")
            val items = menuItems()
            assertEquals(listOf("Keep the current music", "No music", "Piano", "Empty"), items.map { it.text() })
            assertEquals(listOf(ticked), items.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }.map { it.text() })
            items.single { it.text() == name }.config[SemanticsActions.OnClick].action!!()
            pass(600)
        }
        fun stage() = (flow.items.single() as ZenPhaseBlock).stage
        assertTrue(shows("11 min · keeps the current music"))
        assertTrue(shows("Goes on with what is playing"))
        choose("Piano", ticked = "Keep the current music")
        assertEquals(ZenStage(11, presetId = 3), stage())
        assertTrue(shows("11 min · Piano"))
        assertTrue(shows("2 songs"))
        choose("Empty", ticked = "Piano")
        assertTrue(shows("This preset has no songs"))
        choose("No music", ticked = "Empty")
        assertEquals(ZenStage(11, music = false), stage())
        assertTrue(shows("11 min · no music"))
        assertFalse(shows("This preset has no songs"))
        choose("Piano", ticked = "No music")
        // Deleted: it keeps what plays, and says so.
        presets = presets.drop(1)
        pass(600)
        assertTrue(shows("11 min · keeps the current music"))
        presets = emptyList()
    }

    private fun screenReadersMoveBlocks() {
        fun place(text: String) = row(text).config.getOrNull(SemanticsProperties.StateDescription)
        set(focus(1, 11), ZenLoop(2, listOf(rest(3, 12))))
        assertEquals("Block 1 of 2", place("11 min"))
        assertEquals("Block 2 of 2, in a loop", place("12 min"))
        act("11 min", "Move down")
        assertEquals("(11 12)", text())
        assertEquals("Block 1 of 2, in a loop", place("11 min"))
        act("11 min", "Move down")
        act("11 min", "Move down")
        assertEquals("(12) 11", text())
        assertEquals(
            listOf("Move up", "Delete"),
            row("11 min").config[SemanticsActions.CustomActions].map { it.label },
        )
        act("11 min", "Delete")
        assertEquals("(12)", text())
    }
}
