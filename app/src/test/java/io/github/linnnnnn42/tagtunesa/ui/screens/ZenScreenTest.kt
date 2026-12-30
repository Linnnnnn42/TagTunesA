package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.playback.ZenPreset
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.AppNavigation
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.HiddenBars
import io.github.linnnnnn42.tagtunesa.ui.components.RisingSheet
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import kotlin.math.abs
import kotlin.math.roundToInt

/** Zen mode's pages coming and going, by finger and by the session, in a real (Robolectric) window. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
// The winter charts are painted to bitmaps, as on a phone.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZenScreenTest {
    // Frames come as the clock is moved on; otherwise Tagi's endless motion would never let the looper idle.
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    private val activity = controller.get()

    private val nav = AppNavigation()
    private var open by nav::zenOpen
    private var state by mutableStateOf<ZenState?>(null)
    private var display by mutableStateOf(ZenDisplay())
    private var covered by nav::playerOpen

    /** The full player is there too, as an empty sheet, when it is open. */
    private var hasPlayer by mutableStateOf(false)
    private var pageUnder by mutableStateOf(false)
    private var fontScale by mutableStateOf(1f)
    private var presets by mutableStateOf(emptyList<PresetCard>())
    private var hasSong by mutableStateOf(true)
    private var isPlaying by mutableStateOf(true)
    private var backsUnder = 0
    private val picks = mutableListOf<Pair<Int, ZenMusicChoice>>()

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
                // A page under Zen mode, as in AppRoot, that may join after it.
                CompositionLocalProvider(
                    LocalNavigationEventDispatcherOwner provides rememberNavigationEventDispatcherOwner(enabled = !open),
                ) {
                    if (pageUnder) BackHandler { backsUnder++ }
                }
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { Zen() }
                if (hasPlayer) {
                    RisingSheet(visible = covered, onDismiss = { covered = false }, onUp = nav::playerIsUp) { Text("The player") }
                }
            }
        }
        pass(100)
    }

    @Composable
    private fun Zen() {
        ZenScreen(
            open = open,
            flow = ZenFlow(),
            totalMs = 0L,
            state = state,
            display = display,
            presets = presets,
            song = song.takeIf { hasSong },
            isPlaying = isPlaying,
            covered = covered,
            leaving = nav.zenLeaving,
            actions = ZenActions(
                onClose = { open = false },
                onUpdate = {},
                onStart = {},
                onStyle = { display = display.copy(style = it) },
                onClock = { display = display.copy(clock = it) },
                onChart = { display = display.copy(chart = it) },
                controls = ZenControls(
                    onPause = {},
                    onResume = {},
                    onSkip = {},
                    onEnd = {},
                    onMusic = { phase, choice -> picks += phase.index to choice },
                    onKeepScreenOn = { display = display.copy(keepScreenOn = it) },
                ),
            ),
        )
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

    private fun composeRoot(): ViewRootForTest = composeIn(root())!!

    private fun composeIn(view: View): ViewRootForTest? = view as? ViewRootForTest
        ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { composeIn(g.getChildAt(it)) } }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeRoot().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun SemanticsNode.says(text: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true

    private fun shows(text: String) = nodes().any { it.says(text) }

    private fun sessionShown() = nodes().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Zen mode" }

    private val setupShown get() = shows("Start focusing")

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        // Not through the window: the default theme has an action bar over the page.
        root().dispatchTouchEvent(event)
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

    private fun back() {
        activity.onBackPressedDispatcher.onBackPressed()
        pass(500)
    }

    private fun openSession(state: ZenState = session()) {
        this.state = state
        open = true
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
            ::thePlayerRisesOverTheSetupAndTheAppIsUnderIt,
            ::thePlayerClosedOnItsWayUpGoesBackToTheAppToo,
            ::backReachesZenBeforeAPageUnderItThatJoinedLater,
            ::swipingUpOpensThePanelAndDownFoldsItFirst,
            ::nothingInThePanelMovesWhenTheSessionIsPausedOrEnds,
            ::nothingInThePanelMovesWhateverThePhasePlays,
            ::aSongIsNamedOnlyWhenItPlaysWhereThePhaseHasNone,
            ::aPresetIsPickedFromThePanelAndBackClosesTheChoiceFirst,
            ::thePresetCantBeChangedWhileThePhasesChangeOrTheSessionEnds,
            ::aPullFromTheStatusBarsPlaceLeavesThePageAlone,
            ::theScreenIsKeptOnOnlyWhileARunningSessionShows,
            ::theWallFillsUpSmoothlyWhenTheSessionIsEnded,
            ::theWallFillsUpBeforeThePageOfASessionGoneAtOnceFades,
            ::endingDuringAChangeOfPhaseGoesOnFromWhatIsShown,
            ::theWallJumpsToFullUnderThePlayer,
            ::aSilentChangeOfPhaseFillsAndClearsTheWallBeforeTheNextShows,
            ::aPhaseThatRanOutInSilenceOnlyClears,
            ::skippingPausingAndEndingDuringASilentChange,
            ::aSilentChangeOutOfSightIsNotShownLater,
            ::theWinterChartsFollowTheSessionLikeTheWall,
            ::theWinterChartIsSwipedToAfterTheWallAndSwipesLeaveItsPicture,
            ::aTapOnTheWinterChartShowsTheOtherPicture,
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
        pass(500)
        assertTrue(open)
        assertTrue(sessionShown())
        drag(width / 2, height / 2, 0f, height * 0.4f)
        pass(500)
        assertFalse(open)
        assertFalse(sessionShown())
        assertFalse(setupShown)
        // Back closes it the same way.
        openSession()
        back()
        assertFalse(open)
        assertFalse(sessionShown())
        assertFalse(setupShown)
        // Ending while closed brings nothing up.
        state = null
        pass(500)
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

    /** Starts a session that shows in the player; the session itself is there a moment later. */
    private fun startInThePlayer() {
        state = null
        hasPlayer = true
        open = true
        pass(1_000)
        assertTrue(setupShown)
        nav.openPlayerFromZen()
        pass(100)
        assertTrue(shows("The player"))
        state = session()
    }

    private fun thePlayerRisesOverTheSetupAndTheAppIsUnderIt() {
        startInThePlayer()
        var frames = 0
        while (open) {
            assertTrue("the player is up by now", ++frames < 60)
            assertTrue(setupShown)
            pass(16)
            assertFalse(sessionShown())
            assertEquals("the status bar is the player's", 0, HiddenBars.of(activity.window).types)
        }
        pass(32)
        // Nothing of Zen mode is left under it, so that is what a pull shows.
        assertTrue(shows("The player"))
        assertFalse(setupShown)
        assertFalse(sessionShown())
        drag(width / 2, height / 2, 0f, height * 0.4f)
        repeat(30) {
            pass(16)
            assertFalse(setupShown)
            assertFalse(sessionShown())
        }
        assertFalse(covered)
        assertFalse(shows("The player"))
        // Zen mode opened again has the session's page, which closes back to the app.
        open = true
        pass(1_000)
        assertTrue(sessionShown())
        assertFalse(setupShown)
        open = false
        pass(1_000)
        assertFalse(sessionShown())
        hasPlayer = false
    }

    private fun thePlayerClosedOnItsWayUpGoesBackToTheAppToo() {
        startInThePlayer()
        pass(50)
        covered = false
        pass(1_000)
        assertFalse(open)
        assertFalse(setupShown)
        assertFalse(sessionShown())
        // Unless it is Zen mode's notification that it makes room for.
        startInThePlayer()
        pass(50)
        nav.openZenFromNotification()
        pass(1_000)
        assertFalse(covered)
        assertTrue(sessionShown())
        assertFalse(setupShown)
        hasPlayer = false
    }

    private fun backReachesZenBeforeAPageUnderItThatJoinedLater() {
        pageUnder = true
        pass(100)
        openSession()
        back()
        assertFalse(open)
        assertEquals(0, backsUnder)
        // The setup too; then the page has its turn.
        state = null
        open = true
        pass(1_000)
        back()
        assertFalse(open)
        assertEquals(0, backsUnder)
        back()
        assertEquals(1, backsUnder)
        pageUnder = false
    }

    private fun swipingUpOpensThePanelAndDownFoldsItFirst() {
        openSession()
        drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
        pass(500)
        assertTrue(shows("Pause the timer"))
        // Even a long, fast pull only folds it.
        drag(width / 2, height * 0.3f, 0f, height * 0.4f, ms = 100, hold = 0)
        pass(500)
        assertTrue(open)
        assertFalse(shows("Pause the timer"))
        assertTrue(sessionShown())
        // So does Back.
        drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
        pass(500)
        assertTrue(shows("Pause the timer"))
        back()
        assertTrue(open)
        assertFalse(shows("Pause the timer"))
        drag(width / 2, height * 0.3f, 0f, height * 0.4f, ms = 100, hold = 0)
        pass(500)
        assertFalse(open)
    }

    private fun nothingInThePanelMovesWhenTheSessionIsPausedOrEnds() {
        val clock = Regex("\\d+:\\d\\d")
        // Where the phase, the time, the song and the switch under them are; the wall has no text of its own.
        fun places() = nodes().mapNotNull { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: return@mapNotNull null
            when {
                clock.matches(text) -> "time" to node.boundsInRoot
                text.startsWith("Focus") || text.startsWith(song.title) || text == "Keep the screen on" -> text to node.boundsInRoot
                else -> null
            }
        }
        for (scale in listOf(1f, 2f)) {
            fontScale = scale
            display = ZenDisplay(style = ZenStyle.Wall)
            openSession()
            drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
            pass(500)
            val running = places()
            assertEquals("$running", 4, running.size)
            assertFalse(shows("Paused"))
            // At every frame of the words' fade too.
            for (next in listOf(session(paused = true), session(), session().copy(ending = true))) {
                state = next
                repeat(20) {
                    pass(16)
                    assertEquals(running, places())
                }
                assertEquals(next.paused, shows("Paused"))
                assertEquals(next.ending, shows("Ending…"))
                // Heard with the time, and not once more.
                assertFalse(shows("Time left"))
            }
            open = false
            state = null
            pass(1_000)
        }
        fontScale = 1f
    }

    private fun preset(id: Long, name: String, songs: List<Song> = listOf(song)) =
        PresetCard(id, name, letter = "P", rule = emptyMap(), ruleTags = emptyList(), songs, coverSongId = null, pinned = false)

    private fun openPanel(state: ZenState = session()) {
        openSession(state)
        drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
        pass(500)
    }

    /** The panel's row with the phase's preset. */
    private fun musicRow() = nodes().single { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Change this phase's music" }

    private fun openMenu() {
        assertTrue(musicRow().config[SemanticsActions.OnClick].action!!())
        pass(500)
    }

    /** The menu of presets, a window of its own; null while it is closed. */
    private fun menu(): View? {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null)) as List<*>
        return views.filterIsInstance<View>().singleOrNull { it !== activity.window.decorView }
    }

    private fun menuItems(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeIn(menu()!!)!!.semanticsOwner.rootSemanticsNode).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
    }

    private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }

    private fun nothingInThePanelMovesWhateverThePhasePlays() {
        presets = listOf(preset(1, "Piano"), preset(2, "Rainy evenings with a very long name that doesn't fit on one line"), preset(3, "空的", emptyList()))
        for (scale in listOf(1f, 2f)) {
            fontScale = scale
            display = ZenDisplay(style = ZenStyle.Wall)
            openPanel(session().copy(preset = ZenPreset(1, "Piano")))
            fun places() = listOf("Keep the screen on", "Pause the timer", "Time left").map { text ->
                nodes().first { it.says(text) || it.config.getOrNull(SemanticsProperties.StateDescription) == text }.boundsInRoot
            } + musicRow().boundsInRoot
            val before = places()
            for (preset in presets.map { ZenPreset(it.id, it.name) } + null) {
                val quiet = preset == null || preset.id == 3L
                for (busy in listOf(false, true)) {
                    state = session().copy(preset = preset, silent = quiet, changing = busy)
                    repeat(5) {
                        pass(16)
                        assertEquals("$preset", before, places())
                    }
                }
                assertTrue(shows(preset?.name ?: "No music"))
                assertEquals(preset?.id == 3L, shows(" · 0 songs"))
            }
            state = session().copy(keeps = true)
            pass(100)
            assertEquals(before, places())
            assertTrue(shows("Keep the current music"))
            assertFalse(shows("No music"))
            // Not a quiet phase, though nothing plays.
            hasSong = false
            pass(100)
            assertEquals(before, places())
            assertTrue(shows("Nothing is playing"))
            assertFalse(shows("No music in this phase"))
            hasSong = true
            open = false
            state = null
            pass(1_000)
        }
        fontScale = 1f
        presets = emptyList()
    }

    private fun aSongIsNamedOnlyWhenItPlaysWhereThePhaseHasNone() {
        val nothing = "Nothing is playing"
        // How long the name holds goes by real time here.
        fun passHold() {
            Thread.sleep(800)
            pass(100)
        }
        fun named() = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith(song.title) } == true
        }
        // The queue of the last time is there, and nobody has started it.
        isPlaying = false
        openPanel(session().copy(keeps = true))
        assertTrue(shows(nothing))
        assertFalse(named())
        isPlaying = true
        pass(50)
        assertTrue(named())
        assertFalse(shows(nothing))
        // To another song, as the player loads it.
        isPlaying = false
        repeat(3) {
            pass(16)
            assertTrue(named() && !shows(nothing))
        }
        isPlaying = true
        passHold()
        assertTrue(named())
        // Paused with the session, and going on with it.
        state = session(paused = true).copy(keeps = true, resumes = true)
        isPlaying = false
        passHold()
        assertTrue(named())
        state = session().copy(keeps = true)
        repeat(3) {
            pass(16)
            assertTrue(named())
        }
        // Paused by the user.
        passHold()
        assertTrue(shows(nothing))
        assertFalse(named())
        state = session(paused = true).copy(keeps = true)
        passHold()
        assertFalse("a pause names nothing that didn't play", named())
        // A phase with a preset names its song also when the user has paused it.
        state = session().copy(preset = ZenPreset(1, "Piano"))
        pass(100)
        assertTrue(named())
        isPlaying = true
        pass(100)
    }

    private fun aPresetIsPickedFromThePanelAndBackClosesTheChoiceFirst() {
        presets = List(60) { preset(it + 1L, "Preset ${it + 1}") }
        // Called something else when the session started.
        openPanel(session().copy(preset = ZenPreset(2, "Old name")))
        assertTrue(shows("Preset 2"))
        openMenu()
        val items = menuItems()
        assertEquals(62, items.size)
        assertTrue(items[0].text()!!.startsWith("Keep the current music, "))
        assertEquals("No music, Just the timer", items[1].text())
        assertEquals(listOf("Preset 2, 1 song"), items.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }.map { it.text() })
        // It fits on the screen, and scrolls.
        assertTrue(menu()!!.height <= height)
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            menu()!!.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
        }
        pass(500)
        assertNull(menu())
        assertTrue(shows("Pause the timer"))
        assertTrue(picks.isEmpty())
        val names = listOf("Preset 60", "No music", "Keep the current music")
        for (name in names) {
            openMenu()
            menuItems().first { it.text()?.substringBefore(",") == name }
                .config[SemanticsActions.OnClick].action!!()
            pass(500)
            assertNull(menu())
        }
        assertEquals(listOf(ZenMusicChoice.Preset(60), ZenMusicChoice.None, ZenMusicChoice.Keep).map { 0 to it }, picks)
        picks.clear()
        back()
        assertFalse(shows("Pause the timer"))
        assertTrue(open)
        presets = emptyList()
    }

    private fun thePresetCantBeChangedWhileThePhasesChangeOrTheSessionEnds() {
        presets = listOf(preset(1, "Piano"))
        openPanel()
        for (busy in listOf(session().copy(changing = true), session().copy(ending = true))) {
            state = session()
            pass(100)
            openMenu()
            assertNotNull(menu())
            // Open as the phase runs out.
            state = busy
            pass(500)
            assertNull(menu())
            assertTrue(musicRow().config.contains(SemanticsProperties.Disabled))
        }
        // Straight on to the next phase: the menu was for the one before.
        state = session()
        pass(100)
        assertNull(menu())
        openMenu()
        state = session().copy(phase = rest.copy(index = 1))
        pass(500)
        assertNull(menu())
        presets = emptyList()
    }

    private fun aPullFromTheStatusBarsPlaceLeavesThePageAlone() {
        val bar = Insets.of(0, 90, 0, 0)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), bar)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), bar)
            .build()
        openSession()
        ViewCompat.setOnApplyWindowInsetsListener(root()) { _, _ -> insets }
        ViewCompat.dispatchApplyWindowInsets(root(), insets)
        pass(100)
        drag(width / 2, 40f, 0f, height * 0.5f)
        pass(500)
        assertTrue(open)
        // From just below it the page follows again.
        drag(width / 2, 140f, 0f, height * 0.5f)
        pass(500)
        assertFalse(open)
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
        pass(500)
        assertFalse(kept())
    }

    /** How full the wall is, in percent; null when it isn't there. */
    private fun wall(): Int? = nodes().firstNotNullOfOrNull { node ->
        node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let { (it.current * 100).roundToInt() }
    }

    /** The wall at each frame of the next [ms]. */
    private fun wallFor(ms: Long): List<Int?> = List((ms / 16).toInt()) {
        pass(16)
        wall()
    }

    /** Opens a session on the wall, 56% through its phase. */
    private fun openWall(paused: Boolean = false) {
        display = ZenDisplay(style = ZenStyle.Wall)
        openSession(session(paused))
        assertEquals(56, wall())
    }

    /** That [walls] fill up from [from] without a jump, and stay full. */
    private fun assertFills(from: Int, walls: List<Int?>) {
        val shown = walls.map { checkNotNull(it) }
        // A wall that was clearing may clear for one frame more (at most 12% of it) before it turns.
        assertTrue("$from, then $shown", abs(shown.first() - from) <= 12)
        assertTrue("$from, then $shown", shown.zipWithNext().all { (a, b) -> b >= a && b - a <= 8 })
        assertEquals(100, shown.last())
    }

    private fun theWallFillsUpSmoothlyWhenTheSessionIsEnded() {
        for (paused in listOf(false, true)) {
            openWall(paused)
            // As the engine tells it: ending, then with nothing left of the phase.
            state = state!!.copy(ending = true)
            pass(16)
            state = state!!.copy(remainingMs = 0, paused = false, changing = true)
            assertFills(56, wallFor(1_000))
            // Full already, it goes at once.
            state = null
            pass(400)
            assertFalse(sessionShown())
            assertTrue(setupShown)
        }
    }

    private fun theWallFillsUpBeforeThePageOfASessionGoneAtOnceFades() {
        for (paused in listOf(false, true)) {
            openWall(paused)
            // No bell, no music: gone before the app hears that it is ending.
            state = null
            assertFills(56, wallFor(900))
            assertTrue(sessionShown())
            pass(400)
            assertFalse(sessionShown())
            assertTrue(setupShown)
        }
        // The digits have nothing to fill: their page goes at once.
        display = ZenDisplay()
        openSession()
        state = null
        pass(400)
        assertFalse(sessionShown())
    }

    private fun endingDuringAChangeOfPhaseGoesOnFromWhatIsShown() {
        // Skipped, then ended while the wall is filling (at 200 ms) or clearing (at 1 s).
        for (at in listOf(200L, 1_000L)) {
            openWall()
            state = state!!.copy(remainingMs = 0, changing = true)
            pass(at)
            val shown = checkNotNull(wall())
            assertTrue("$shown", shown in 10..95)
            state = state!!.copy(ending = true)
            assertFills(shown, wallFor(1_000))
            state = null
            pass(400)
            assertFalse(sessionShown())
        }
    }

    private fun theWallJumpsToFullUnderThePlayer() {
        openWall()
        covered = true
        pass(100)
        state = null
        pass(400)
        assertFalse(sessionShown())
        assertTrue(setupShown)
    }

    /** The phase the wall is in, as screen readers hear it. */
    private fun wallPhase(): String? = nodes()
        .firstOrNull { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }
        ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.single()?.substringBefore(" of")

    /** The session goes to [phase], a minute long, at once: no bell, no music to fade. */
    private fun goTo(phase: ZenPhase) {
        state = session(left = 60_000L).copy(phase = phase, phaseMs = 60_000L)
    }

    private val rest = ZenPhase(ZenPhaseKind.Rest, 2)

    private fun aSilentChangeOfPhaseFillsAndClearsTheWallBeforeTheNextShows() {
        openWall()
        goTo(rest)
        val frames = List(120) {
            pass(16)
            wallPhase() to checkNotNull(wall())
        }
        val (left, next) = frames.partition { it.first == "Focus · round 2" }
        // One moment of change, after about 1.2 s.
        assertEquals(frames, left + next)
        assertTrue("${left.size}", left.size in 74..80)
        assertTrue(next.all { it.first == "Break · round 2" })
        val walls = left.map { it.second }
        val top = walls.indexOf(100)
        assertFills(56, walls.take(top + 1))
        assertTrue("$walls", walls.drop(top).zipWithNext().all { (a, b) -> b <= a && a - b <= 12 })
        assertTrue("$walls", walls.last() <= 1)
        // The next phase, a little way in by now, is caught up with from empty.
        val rises = next.map { it.second }
        assertTrue("$rises", rises.first() == 0 && rises.zipWithNext().all { (a, b) -> b - a in 0..1 })
        assertEquals(3, rises.last())
    }

    private fun aPhaseThatRanOutInSilenceOnlyClears() {
        display = ZenDisplay(style = ZenStyle.Wall)
        openSession(session(left = 1_500))
        pass(600)
        assertEquals("Focus · round 2", wallPhase())
        goTo(rest)
        // About half way through clearing.
        pass(240)
        assertEquals("Focus · round 2", wallPhase())
        assertTrue("${wall()}", checkNotNull(wall()) in 20..80)
        pass(260)
        assertEquals("Break · round 2", wallPhase())
    }

    private fun skippingPausingAndEndingDuringASilentChange() {
        openWall()
        goTo(rest)
        pass(300)
        // Skipped again: straight to the phase the session is in by the end.
        goTo(ZenPhase(ZenPhaseKind.Focus, 3))
        pass(300)
        assertEquals("Focus · round 2", wallPhase())
        pass(700)
        assertEquals("Focus · round 3", wallPhase())
        // Paused: the change goes on, then the wall stands still.
        goTo(rest.copy(round = 3))
        pass(300)
        state = state!!.copy(paused = true, remainingMs = 45_000)
        pass(300)
        assertEquals("Focus · round 3", wallPhase())
        pass(1_200)
        assertEquals("Break · round 3", wallPhase())
        assertEquals(25, wall())
        // Ended: the phase left fills up, and stays full.
        goTo(ZenPhase(ZenPhaseKind.Focus, 4))
        pass(1_000)
        val shown = checkNotNull(wall())
        state = null
        assertFills(shown, wallFor(900))
        assertEquals("Break · round 3", wallPhase())
        pass(400)
        assertFalse(sessionShown())
    }

    private fun aSilentChangeOutOfSightIsNotShownLater() {
        // Covered during it, then away during it.
        openWall()
        goTo(rest)
        pass(300)
        covered = true
        pass(32)
        assertEquals("Break · round 2", wallPhase())
        assertEquals(0, wall())
        covered = false
        pass(100)
        assertEquals("Break · round 2", wallPhase())
        goTo(ZenPhase(ZenPhaseKind.Focus, 3))
        pass(300)
        assertEquals("Break · round 2", wallPhase())
        controller.pause().stop()
        controller.restart().resume()
        pass(32)
        assertEquals("Focus · round 3", wallPhase())
        // One that came while it was away.
        controller.pause().stop()
        goTo(rest.copy(round = 3))
        controller.restart().resume()
        pass(32)
        assertEquals("Break · round 3", wallPhase())
    }

    private fun theWinterChartsFollowTheSessionLikeTheWall() {
        for (chart in XiaohanChart.entries) {
            display = ZenDisplay(style = ZenStyle.WinterChart, chart = chart)
            openSession()
            assertEquals(56, wall())
            assertTrue(chartShown(chart))
            goTo(rest)
            val left = List(120) {
                pass(16)
                wallPhase() to checkNotNull(wall())
            }.takeWhile { it.first == "Focus · round 2" }.map { it.second }
            assertFills(56, left.take(left.indexOf(100) + 1))
            assertTrue("$left", left.last() <= 1)
            assertEquals("Break · round 2", wallPhase())
            // Ended: it fills up, and the page goes.
            val shown = checkNotNull(wall())
            state = null
            assertFills(shown, wallFor(900))
            pass(400)
            assertFalse(sessionShown())
            open = false
            pass(1_000)
        }
    }

    /** Whether the winter chart shows [chart], as screen readers hear it. */
    private fun chartShown(chart: XiaohanChart): Boolean {
        val name = if (chart == XiaohanChart.Plum) "plum winter chart" else "calligraphy winter chart"
        return shows("Focus · round 2 of 4, $name, this phase so far")
    }

    private fun tap(x: Float, y: Float, hold: Long = 50) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, y, down)
        pass(hold)
        touch(MotionEvent.ACTION_UP, x, y, down)
        pass(32)
    }

    private fun theWinterChartIsSwipedToAfterTheWallAndSwipesLeaveItsPicture() {
        openWall()
        drag(width * 0.8f, height / 2, -width * 0.7f, 0f)
        pass(1_000)
        assertEquals(ZenStyle.WinterChart, display.style)
        assertEquals(56, wall())
        // On past the last page, a little and back, slowly down, and up for the panel.
        drag(width * 0.8f, height / 2, -width * 0.7f, 0f)
        drag(width / 2, height / 2, width * 0.1f, 0f)
        drag(width / 2, height / 2, 0f, height * 0.05f)
        pass(1_000)
        drag(width / 2, height * 0.7f, 0f, -height * 0.2f)
        pass(500)
        assertTrue(shows("Pause the timer"))
        // Beside the open panel a tap isn't for the picture; nor is a finger resting on it.
        tap(width / 2, height * 0.3f)
        assertEquals(XiaohanChart.Plum, display.chart)
        back()
        tap(width / 2, height * 0.3f, hold = 1_000)
        assertEquals(ZenStyle.WinterChart, display.style)
        assertEquals(XiaohanChart.Plum, display.chart)
        assertTrue(chartShown(XiaohanChart.Plum))
    }

    /** Waits for the charts, which are painted on threads of their own, until [chart] shows. */
    private fun awaitChart(chart: XiaohanChart) {
        val end = System.nanoTime() + 20_000_000_000
        while (!chartShown(chart) && System.nanoTime() < end) {
            Thread.sleep(10)
            pass(16)
        }
        assertTrue("$chart", chartShown(chart))
    }

    private fun aTapOnTheWinterChartShowsTheOtherPicture() {
        display = ZenDisplay(style = ZenStyle.WinterChart)
        openSession()
        assertTrue(chartShown(XiaohanChart.Plum))
        // Also once the page lines have faded.
        pass(5_000)
        tap(width * 0.3f, height * 0.4f)
        assertEquals(XiaohanChart.Characters, display.chart)
        awaitChart(XiaohanChart.Characters)
        pass(200)
        // Again while it spreads: it turns round.
        tap(width * 0.6f, height * 0.6f)
        assertEquals(XiaohanChart.Plum, display.chart)
        awaitChart(XiaohanChart.Plum)
        pass(1_000)
        // Without a touch.
        val switch = nodes().firstNotNullOf { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.takeIf { it.label == "show the calligraphy winter chart" }
        }
        assertTrue(switch.action!!())
        pass(32)
        awaitChart(XiaohanChart.Characters)
        pass(1_000)
        // It is there again next time.
        back()
        openSession()
        assertTrue(chartShown(XiaohanChart.Characters))
        assertEquals(ZenStyle.WinterChart, display.style)
    }
}
