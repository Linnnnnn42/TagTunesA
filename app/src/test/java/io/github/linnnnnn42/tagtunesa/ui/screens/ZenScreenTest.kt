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
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ZenConfig
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Zen mode's pages coming and going, by finger and by the session, in a real (Robolectric) window. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ZenScreenTest {
    // Frames come as the clock is moved on; otherwise Tagi's endless motion would never let the looper idle.
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    private var open by mutableStateOf(false)
    private var state by mutableStateOf<ZenState?>(null)
    private var display by mutableStateOf(ZenDisplay())
    private var covered by mutableStateOf(false)
    private lateinit var bars: WindowInsetsCompat

    private val song = Song(id = 1, uri = "content://1", title = "Gymnopédie No. 1", artist = "Erik Satie")

    private fun session(paused: Boolean = false, left: Long = 11 * 60_000L) = ZenState(
        phase = ZenPhase(ZenPhaseKind.Focus, 2),
        rounds = 4,
        phaseMs = 25 * 60_000L,
        remainingMs = left,
        atElapsed = SystemClock.elapsedRealtime(),
        paused = paused,
        changing = false,
        ending = false,
        silent = false,
        focusMs = 39 * 60_000L,
    )

    @Before
    fun show() {
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ZenScreen(
                    open = open,
                    config = ZenConfig(),
                    state = state,
                    display = display,
                    presets = emptyList(),
                    song = song,
                    isPlaying = true,
                    covered = covered,
                    actions = ZenActions(
                        onClose = { open = false },
                        onUpdate = {},
                        onStart = {},
                        onPause = {},
                        onResume = {},
                        onSkip = {},
                        onEnd = {},
                        onStyle = { display = display.copy(style = it) },
                        onClock = { display = display.copy(clock = it) },
                        onKeepScreenOn = { display = display.copy(keepScreenOn = it) },
                    ),
                )
            }
        }
        pass(100)
        bars = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 90, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 90, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 60))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 60))
            .build()
        ViewCompat.setOnApplyWindowInsetsListener(root()) { _, _ -> bars }
    }

    // ---- Tools ---------------------------------------------------------------------------------

    /** Time passing, a frame at a time. */
    private fun pass(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        // Nothing is drawn here, and Compose lays out before it draws.
        composeRoot().measureAndLayoutForTest()
    }

    private fun root(): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    /** Time passing for coroutines' delays too: they wait in real time, whatever the looper's clock says. */
    private fun rest(ms: Long) {
        Thread.sleep(ms)
        pass(ms)
    }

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
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true

    private fun shows(text: String) = nodes().any { it.says(text) }

    private fun top(text: String) = nodes().first { it.says(text) }.positionInRoot.y

    private fun sessionShown() = nodes().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Zen mode" }

    private val setupShown get() = shows("Start focusing")

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        activity.window.decorView.dispatchTouchEvent(event)
        event.recycle()
    }

    /** A finger moved by ([dx], [dy]) in [ms], held at the end for [hold] (so that it isn't a fling). */
    private fun drag(x: Float, y: Float, dx: Float, dy: Float, ms: Long = 300, hold: Long = 200) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, y, down)
        val steps = (ms / 16).toInt().coerceAtLeast(2)
        for (i in 1..steps) {
            pass(16)
            touch(MotionEvent.ACTION_MOVE, x + dx * i / steps, y + dy * i / steps, down)
        }
        if (hold > 0) {
            pass(hold)
            touch(MotionEvent.ACTION_MOVE, x + dx, y + dy, down)
        }
        touch(MotionEvent.ACTION_UP, x + dx, y + dy, down)
    }

    private fun tap(x: Float, y: Float) = drag(x, y, 0f, 0f, ms = 32, hold = 0)

    private fun click(text: String) {
        var node: SemanticsNode? = nodes().first { it.says(text) }
        while (node != null && node.config.getOrNull(SemanticsActions.OnClick) == null) node = node.parent
        node!!.config[SemanticsActions.OnClick].action!!.invoke()
        pass(600)
    }

    private fun openSession(state: ZenState = session()) {
        this.state = state
        open = true
        pass(100)
        // Compose listens for the insets only once something on screen uses them.
        ViewCompat.dispatchApplyWindowInsets(root(), bars)
        pass(1_000)
    }

    private val width get() = root().width.toFloat()
    private val height get() = root().height.toFloat()

    // ---- Checks --------------------------------------------------------------------------------

    // One test for them all: Compose's main dispatcher keeps to the first test's frame clock.
    @Test
    fun pagesComeAndGo() {
        for (check in listOf(
            ::aSessionRisesOverTheAppAndClosesBackToIt,
            ::theSetupGivesWayToTheSessionStartedFromItAndComesBackWhenItEnds,
            ::swipingUpOpensThePanelAndDownFoldsItFirst,
            ::theHiddenChevronOnlyComesBackOnATapButThePauseIconOpensThePanel,
            ::swipingSidewaysChangesTheStyleAndATapOnTheDigitsTheClock,
            ::theTimeStandsStillWhileCovered,
            ::theScreenIsKeptOnOnlyWhileARunningSessionShows,
        )) {
            open = false
            covered = false
            display = ZenDisplay()
            pass(1_000)
            state = null
            check()
        }
    }

    private fun aSessionRisesOverTheAppAndClosesBackToIt() {
        openSession()
        assertTrue(sessionShown())
        assertFalse(setupShown)
        // A short pull settles back; a long one closes the page, and not onto the setup.
        drag(width / 2, height / 2, 0f, height * 0.1f)
        pass(800)
        assertTrue(open)
        assertTrue(sessionShown())
        drag(width / 2, height / 2, 0f, height * 0.4f)
        pass(800)
        assertFalse(open)
        assertFalse(sessionShown())
        assertFalse(setupShown)
        // Ending while closed brings nothing up.
        state = null
        pass(800)
        assertFalse(setupShown)
        assertFalse(sessionShown())
    }

    private fun theSetupGivesWayToTheSessionStartedFromItAndComesBackWhenItEnds() {
        open = true
        pass(1_000)
        assertTrue(setupShown)
        state = session()
        pass(100)
        assertTrue(setupShown)
        assertTrue(sessionShown())
        pass(1_000)
        assertFalse(setupShown)
        assertTrue(sessionShown())
        state = null
        pass(50)
        assertTrue(setupShown)
        pass(1_000)
        assertTrue(setupShown)
        assertFalse(sessionShown())
        assertTrue(open)
    }

    private fun swipingUpOpensThePanelAndDownFoldsItFirst() {
        openSession()
        drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
        pass(800)
        assertTrue(shows("Pause the timer"))
        // Even a long, fast pull only folds it.
        drag(width / 2, height * 0.3f, 0f, height * 0.4f, ms = 100, hold = 0)
        pass(800)
        assertTrue(open)
        assertFalse(shows("Pause the timer"))
        assertTrue(sessionShown())
        drag(width / 2, height * 0.3f, 0f, height * 0.4f, ms = 100, hold = 0)
        pass(800)
        assertFalse(open)
    }

    private fun theHiddenChevronOnlyComesBackOnATapButThePauseIconOpensThePanel() {
        openSession()
        val x = width / 2
        val y = nodes().first { it.says("Show the controls") }.boundsInRoot.center.y
        assertEquals(height - 60 - 42, y, 2f)
        rest(3_200)
        pass(800)
        tap(x, y)
        pass(400)
        assertFalse(shows("Pause the timer"))
        tap(x, y)
        pass(600)
        assertTrue(shows("Pause the timer"))
        click("Hide the controls")
        assertFalse(shows("Pause the timer"))
        state = session(paused = true)
        rest(3_200)
        pass(800)
        tap(x, y)
        pass(600)
        assertTrue(shows("Resume the timer"))
    }

    private fun swipingSidewaysChangesTheStyleAndATapOnTheDigitsTheClock() {
        openSession()
        drag(width * 0.8f, height / 2, -width * 0.6f, 0f)
        pass(1_000)
        assertEquals(ZenStyle.Wall, display.style)
        assertTrue(open)
        drag(width * 0.2f, height / 2, width * 0.6f, 0f)
        pass(1_000)
        assertEquals(ZenStyle.Digits, display.style)
        val clock = display.clock
        tap(width / 2, height * 0.42f)
        pass(400)
        assertFalse(clock == display.clock)
    }

    private fun theTimeStandsStillWhileCovered() {
        openSession(session(left = 11 * 60_000L))
        covered = true
        pass(100)
        val shown = nodes().mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }.first { ":" in it }
        rest(1_500)
        assertTrue(shows(shown))
        covered = false
        pass(100)
        assertFalse(shows(shown))
    }

    private fun theScreenIsKeptOnOnlyWhileARunningSessionShows() {
        fun kept() = (composeRoot() as View).keepScreenOn
        openSession()
        assertFalse(kept())
        display = display.copy(keepScreenOn = true)
        pass(100)
        assertTrue(kept())
        covered = true
        pass(100)
        assertFalse(kept())
        covered = false
        state = session(paused = true)
        pass(100)
        assertFalse(kept())
        state = session()
        pass(100)
        assertTrue(kept())
        open = false
        pass(800)
        assertFalse(kept())
    }
}
