package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.DisplayCutout
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.playback.ZenPreset
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.HiddenBars
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenControls
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenShown
import io.github.linnnnnn42.tagtunesa.ui.screens.rememberZenShown
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Zen mode in the full player, in a real (Robolectric) window: the ring, its panel, and the system's bars. */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as CommentsPageTest has.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.playerzen"])
class PlayerZenTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val comments = CommentsViewModel(FakePlatforms(db).source, emptyFlow(), SavedStateHandle())
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).also {
        // As the app's own activity: no bar with a title, which would take its height from the player.
        it.get().setTheme(android.R.style.Theme_Material_Light_NoActionBar)
    }.setup().get()

    private var session by mutableStateOf<ZenState?>(null)
    private var keepScreenOn by mutableStateOf(false)
    private var ringStyle by mutableStateOf(ZenRingStyle())
    private var isVisible by mutableStateOf(true)
    private var isTurned by mutableStateOf(false)
    private val done = mutableListOf<String>()
    private val picks = mutableListOf<Pair<ZenPhase, ZenMusicChoice>>()
    private val presets = listOf(3L to "Piano", 4L to "Rain").map { (id, name) ->
        PresetCard(id, name, letter = "P", rule = emptyMap(), ruleTags = emptyList(), songs = emptyList(), coverSongId = null, pinned = false)
    }

    private lateinit var shown: ZenShown

    private val focus = ZenPhase(ZenPhaseKind.Focus, 2, index = 0)
    private val rest = ZenPhase(ZenPhaseKind.Rest, 2, index = 1)

    private fun session(phase: ZenPhase = focus, left: Long = 10 * MINUTE, paused: Boolean = false) = ZenState(
        phase = phase,
        rounds = 4,
        phaseMs = 25 * MINUTE,
        remainingMs = left,
        atElapsed = SystemClock.elapsedRealtime(),
        paused = paused,
        changing = false,
        ending = false,
        silent = false,
    )

    @After
    fun tearDown() {
        comments.viewModelScope.cancel()
        db.close()
    }

    private fun show() {
        activity.enableEdgeToEdge()
        activity.setContent {
            val configuration = Configuration(LocalConfiguration.current)
            if (isTurned) configuration.orientation = Configuration.ORIENTATION_LANDSCAPE
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                TagTunesTheme(darkTheme = false) {
                    FullPlayer(
                        visible = isVisible,
                        song = Song(id = 1, uri = "content://1", title = "A song"),
                        playback = PlaybackState(),
                        lyrics = Lyrics.None,
                        lyricsStyle = LyricsStyle(),
                        palette = PlayerPalette(Color.DarkGray, Color.White, Color.LightGray),
                        tagSections = emptyList(),
                        attachedTagIds = emptySet(),
                        inheritedTagIds = emptySet(),
                        queue = PlayQueue(),
                        comments = comments,
                        actions = FullPlayerActions(
                            onDismiss = {
                                done += "closed"
                                isVisible = false
                            },
                            onPlayPause = {}, onPrevious = {}, onNext = {}, onSeek = {}, onCycleRepeat = {}, onToggleShuffle = {},
                            onToggleTag = {}, onCreateTag = { _, _, _ -> },
                        ),
                        zen = PlayerZen(
                            state = session,
                            keepScreenOn = keepScreenOn,
                            presets = presets,
                            controls = ZenControls(
                                onPause = { done += "pause" },
                                onResume = { done += "resume" },
                                onSkip = { done += "skip" },
                                onEnd = { done += "end" },
                                onMusic = { phase, choice -> picks += phase to choice },
                                onKeepScreenOn = { keepScreenOn = it },
                            ),
                            ring = ringStyle,
                        ),
                    )
                }
            }
        }
        pass(1_000)
    }

    // ---- Tools ---------------------------------------------------------------------------------

    private fun pass(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        windows().forEach { composeIn(it)?.measureAndLayoutForTest() }
    }

    /** The app's window and those over it, the one in front last; no popups, such as the tip on the panel's handle. */
    private fun windows(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null)) as List<*>
        return views.filterIsInstance<View>().filter { it.javaClass.simpleName == "DecorView" }
    }

    private fun composeIn(view: View): ViewRootForTest? = view as? ViewRootForTest
        ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { composeIn(g.getChildAt(it)) } }

    private fun nodes(window: View = windows().last()): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return composeIn(window)?.let { all(it.semanticsOwner.unmergedRootSemanticsNode) }.orEmpty()
    }

    private fun SemanticsNode.says(text: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true

    /** In the window in front. */
    private fun shows(text: String) = nodes().any { it.says(text) }

    private fun press(text: String) {
        val button = generateSequence(checkNotNull(nodes().firstOrNull { it.says(text) }) { "No \"$text\"" }) { it.parent }
            .first { SemanticsActions.OnClick in it.config }
        button.config[SemanticsActions.OnClick].action!!()
        pass(1_000)
    }

    private fun ring() = nodes(windows().first())
        .firstOrNull { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show the controls" }

    private fun ringText() = ring()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.single()

    /** Sent to the window in front, as the system does. */
    private fun back() {
        val window = windows().last()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            window.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK))
        }
        pass(1_000)
    }

    private fun tap(x: Float, y: Float, dy: Float = 0f) {
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int, part: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y + dy * part, 0)
            activity.dispatchTouchEvent(event)
            event.recycle()
            pass(16)
        }
        touch(MotionEvent.ACTION_DOWN, 0f)
        if (dy != 0f) for (i in 1..30) touch(MotionEvent.ACTION_MOVE, (i / 15f).coerceAtMost(1f))
        touch(MotionEvent.ACTION_UP, 1f)
        pass(1_000)
    }

    private fun dp(dp: Int) = dp * activity.resources.displayMetrics.density

    // ---- Checks --------------------------------------------------------------------------------

    // One test for them all: Compose's main dispatcher keeps to the first test's frame clock.
    @Test
    fun zenInThePlayer() {
        show()
        theRingIsThereWhileASessionRuns()
        theRingTakesTapsOnly()
        backClosesThePanelFirst()
        thePanelStaysOpenAsThePhoneIsTurned()
        theMusicIsPickedFromThePanel()
        thePanelGoesWithTheSession()
        theScreenIsKeptOn()
        theBarsStayHidden()
        nothingMovesWithTheStatusBar()
        theRingGoesAroundTheCamera()
        aLargerRingStaysInTheMiddleSideways()
        theProgressOfTheRing()
    }

    private fun theRingIsThereWhileASessionRuns() {
        assertNull(ring())
        session = session()
        pass(500)
        assertEquals("Zen mode, Focus · round 2 of 4, 10 minutes left", ringText())
        session = session(paused = true)
        pass(100)
        assertEquals("Zen mode, Focus · round 2 of 4, Paused · 10 minutes left", ringText())
        session = session().copy(changing = true, remainingMs = 0)
        pass(2_000)
        assertEquals("Zen mode, Focus · round 2 of 4", ringText())
        session = session(rest, left = 25 * MINUTE)
        pass(500)
        assertEquals("Zen mode, Break · round 2 of 4, 25 minutes left", ringText())
        session = session(rest).copy(ending = true)
        pass(100)
        assertEquals("Zen mode, Break · round 2 of 4, Ending…", ringText())
        session = null
        pass(1_000)
        assertNull(ring())
    }

    private fun theRingTakesTapsOnly() {
        session = session()
        pass(500)
        val bounds = ring()!!.boundsInRoot
        val width = activity.window.decorView.width
        assertEquals(dp(48), bounds.width, 1f)
        assertEquals("in the top bar's middle", dp(16), bounds.center.y, 1f)
        assertEquals("the ring ends where the page does", width - dp(24) - dp(9), bounds.center.x, 1f)
        tap(bounds.center.x, bounds.center.y)
        assertEquals("the panel", 2, windows().size)
        back()
        assertEquals(1, windows().size)
        // A drag from it is for the player, up for the comments and down to close it.
        tap(bounds.center.x, bounds.center.y, dy = dp(500))
        assertEquals(1, windows().size)
        assertEquals(listOf("closed"), done)
        done.clear()
        isVisible = true
        pass(1_000)
    }

    private fun openPanel() {
        press(ringText()!!)
        assertTrue(shows("Pause the timer"))
    }

    private fun backClosesThePanelFirst() {
        session = session()
        press("Show comments")
        assertTrue(shows("Comments"))
        openPanel()
        press("End")
        assertTrue(shows("End Zen mode?"))
        back()
        assertFalse(shows("End Zen mode?"))
        assertTrue("the panel is still there", shows("Pause the timer"))
        back()
        assertEquals(1, windows().size)
        assertTrue("and the comments", shows("Comments"))
        back()
        assertFalse(shows("Comments"))
        assertEquals("nothing else has happened", emptyList<String>(), done)
    }

    private fun thePanelStaysOpenAsThePhoneIsTurned() {
        openPanel()
        fun place(text: String) = nodes().first { it.says(text) }.boundsInRoot
        assertTrue("one under the other", place("Keep the screen on").bottom <= place("Pause the timer").top)
        isTurned = true
        pass(1_000)
        assertTrue("side by side", place("Pause the timer").right < place("Keep the screen on").left)
        // Below the handle, on a phone that is 366 dp high on its side; here the columns are narrower still.
        val height = place("End").bottom - nodes().first { it.says("Focus · round 2 of 4") }.boundsInRoot.top
        assertTrue("all in sight: $height", height + dp(48 + 16 + 12) < dp(366))
        press("End")
        isTurned = false
        pass(1_000)
        assertTrue(shows("End Zen mode?"))
        press("Cancel")
        assertTrue(shows("Pause the timer"))
        assertEquals(emptyList<String>(), done)
        back()
    }

    /** The rows of the open menu: a popup, not one of the [windows]. */
    private fun menuItems(): List<SemanticsNode> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null)) as List<*>
        return views.filterIsInstance<View>().filter { it !in windows() }.flatMap(::nodes)
            .filter { node -> SemanticsActions.OnClick in node.config && node.children.any { SemanticsProperties.Text in it.config } }
    }

    private fun theMusicIsPickedFromThePanel() {
        val name = ZenPreset(4, "Rain")
        val choices = listOf(
            "Keep the current music" to ZenMusicChoice.Keep,
            "No music" to ZenMusicChoice.None,
            "Rain" to ZenMusicChoice.Preset(4),
        )
        val states = listOf(session().copy(keeps = true), session().copy(silent = true), session().copy(preset = name))
        openPanel()
        for (turned in listOf(false, true)) {
            isTurned = turned
            for ((now, state) in choices.map { it.first } zip states) {
                session = state
                pass(500)
                assertEquals("turned: $turned", listOf(now), choices.map { it.first }.filter(::shows))
                for ((other, choice) in choices) {
                    press("Music")
                    val items = menuItems()
                    fun SemanticsNode.name() = children.first { SemanticsProperties.Text in it.config }.config[SemanticsProperties.Text].single().text
                    assertEquals(listOf("Keep the current music", "No music", "Piano", "Rain"), items.map { it.name() })
                    assertEquals(listOf(now), items.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }.map { it.name() })
                    items.single { it.name() == other }.config[SemanticsActions.OnClick].action!!()
                    pass(500)
                    assertEquals(listOf(focus to choice), picks)
                    picks.clear()
                }
            }
        }
        isTurned = false
        session = session()
        pass(1_000)
        back()
        assertEquals(1, windows().size)
    }

    private fun thePanelGoesWithTheSession() {
        openPanel()
        press("End")
        press("End")
        assertEquals(listOf("end"), done)
        done.clear()
        session = session().copy(ending = true)
        pass(500)
        assertTrue("until it is over", shows("Ending…"))
        session = null
        pass(1_000)
        assertEquals(1, windows().size)
        session = session()
        pass(1_000)
        assertEquals("it doesn't come back with the next one", 1, windows().size)
        openPanel()
        // As when another page is opened from a notification.
        isVisible = false
        pass(1_000)
        assertEquals(1, windows().size)
        isVisible = true
        pass(1_000)
        assertEquals(1, windows().size)
    }

    private fun theScreenIsKeptOn() {
        fun kept() = (composeIn(windows().first()) as View).keepScreenOn
        assertFalse(kept())
        openPanel()
        press("Keep the screen on")
        assertTrue("also under the panel", keepScreenOn && kept())
        back()
        assertTrue(kept())
        isTurned = true
        pass(100)
        assertTrue(kept())
        isTurned = false
        session = session(paused = true)
        pass(100)
        assertFalse("paused", kept())
        session = null
        pass(100)
        assertFalse("over", kept())
        session = session()
        pass(100)
        assertTrue(kept())
        isVisible = false
        pass(100)
        assertFalse("closed", kept())
        isVisible = true
        pass(1_000)
        keepScreenOn = false
        pass(100)
        assertFalse(kept())
    }

    private fun theBarsStayHidden() {
        val bars = HiddenBars.of(activity.window)
        fun barsInFront(): HiddenBars {
            var view: View? = composeIn(windows().last()) as View
            while (view != null && view !is androidx.compose.ui.window.DialogWindowProvider) view = view.parent as? View
            return HiddenBars.of((view as androidx.compose.ui.window.DialogWindowProvider).window)
        }
        fun inFront(): Int = barsInFront().types
        assertEquals(statusBars(), bars.types)
        openPanel()
        assertEquals("in the panel's window", statusBars(), inFront())
        isTurned = true
        pass(500)
        assertEquals(systemBars(), bars.types)
        assertEquals(systemBars(), inFront())
        press("End")
        assertEquals("in the dialog's", systemBars(), inFront())
        back()
        isTurned = false
        pass(500)
        assertEquals(statusBars(), inFront())
        val panel = barsInFront()
        back()
        assertEquals("the panel is gone", 1, windows().size)
        assertEquals("its window doesn't show them on its way out", statusBars(), panel.types)
        assertEquals(statusBars(), bars.types)
        isVisible = false
        pass(1_000)
        assertEquals(0, bars.types)
        isVisible = true
        pass(1_000)
        assertEquals(statusBars(), bars.types)
    }

    private fun nothingMovesWithTheStatusBar() {
        val root = (composeIn(windows().first()) as View).parent as View
        fun setBar(isShown: Boolean) {
            val bar = Insets.of(0, 90, 0, 0)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(statusBars(), if (isShown) bar else Insets.NONE)
                .setInsetsIgnoringVisibility(statusBars(), bar)
                .setVisible(statusBars(), isShown)
                .build()
            ViewCompat.setOnApplyWindowInsetsListener(root) { _, _ -> insets }
            ViewCompat.dispatchApplyWindowInsets(root, insets)
            pass(100)
        }
        fun places() = nodes().map { it.config.getOrNull(SemanticsProperties.ContentDescription) to it.boundsInRoot }
        setBar(true)
        val shown = places()
        assertEquals(90 + dp(16), ring()!!.boundsInRoot.center.y, 1f)
        setBar(false)
        assertEquals(shown, places())
        // Pulling it in leaves the player alone; from below it the player follows.
        val x = activity.window.decorView.width / 2f
        tap(x, 40f, dy = dp(500))
        assertEquals(emptyList<String>(), done)
        tap(x, 140f, dy = dp(500))
        assertEquals(listOf("closed"), done)
        done.clear()
    }

    /** With the insets [nothingMovesWithTheStatusBar] has left: 90 pixels at the top. */
    private fun theRingGoesAroundTheCamera() {
        session = session()
        isVisible = true
        ringStyle = ZenRingStyle(ZenRingPlace.Camera)
        pass(1_000)
        fun center() = ring()!!.let { it.positionInRoot + Offset(it.size.width / 2f, it.size.height / 2f) }
        assertEquals("without a hole it stays in the corner", 90 + dp(16), center().y, 1f)

        val hole = Rect(500, 0, 560, 90)
        shadowOf(activity.window.decorView.display).setDisplayCutout(DisplayCutout(Insets.of(0, 90, 0, 0).toPlatformInsets(), null, hole, null, null))
        ringStyle = ZenRingStyle()
        pass(100)
        assertEquals("nor does a hole change the usual one", 90 + dp(16), center().y, 1f)
        ringStyle = ZenRingStyle(ZenRingPlace.Camera)
        pass(500)
        assertEquals(530f, center().x, 1f)
        assertEquals(45f, center().y, 1f)
        assertEquals("48 dp", dp(48), ring()!!.size.width.toFloat(), 1f)
        val lines = listOf("Queue", "Player", "Tags").map { name ->
            nodes().first { it.config.getOrNull(SemanticsActions.OnClick)?.label == name }.boundsInRoot
        }
        assertTrue("nothing of the page lines is under it", lines.all { it.top >= ring()!!.boundsInRoot.bottom })

        tap(530f, 45f)
        assertEquals("the panel", 2, windows().size)
        back()
        // A tap on a line right under it is the line's.
        tap(lines[2].center.x, lines[2].top + 2)
        assertEquals("no panel", 1, windows().size)
        assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.StateDescription) == "Tags" })
        back()

        // It stays with the hole as the player goes.
        isVisible = false
        pass(100)
        assertTrue("on its way", nodes().first { it.says("A song") }.positionInRoot.y > dp(100))
        assertEquals(45f, center().y, 1.5f)
        // A tap at the hole then doesn't open the panel, neither now nor the next time.
        tap(530f, 45f)
        isVisible = true
        pass(1_000)
        assertEquals("no panel", 1, windows().size)

        // The ring's middle is that of its square, which has the ripple, also where what can be touched is cut.
        ringStyle = ZenRingStyle(ZenRingPlace.Camera, right = 4f, down = 3f)
        pass(100)
        assertEquals(530f + dp(4), center().x, 1f)
        assertEquals("cut by the screen's edge and by the strip", 90f, ring()!!.size.height.toFloat(), 1f)
        tap(center().x, 45f)
        assertEquals("the panel", 2, windows().size)
        back()
        ringStyle = ZenRingStyle()
    }

    private fun aLargerRingStaysInTheMiddleSideways() {
        isTurned = true
        pass(500)
        fun box() = ring()!!.let { Rect(it.positionInRoot.x.toInt(), it.positionInRoot.y.toInt(), 0, 0) to it.size }
        val (usual, size) = box()
        ringStyle = ZenRingStyle(cornerSize = 12f)
        pass(100)
        assertEquals("a smaller one is where it was", usual, box().first)
        ringStyle = ZenRingStyle(cornerSize = 28f)
        pass(100)
        // What can be touched goes out to the corner with the ring.
        assertEquals(usual.left + dp(5), box().first.left.toFloat(), 1f)
        assertEquals(usual.top - dp(5), box().first.top.toFloat(), 1f)
        assertEquals(size, box().second)
        ringStyle = ZenRingStyle()
        isTurned = false
        pass(500)
    }

    /** What the ring shows in the next [ms], each time it is drawn anew: its progress, and whether it empties. */
    private fun progressFor(ms: Long): List<Pair<Float, Boolean>> = List((ms / 16).toInt()) {
        pass(16)
        shown.progress.value to shown.isClearing.value
    }.fold(emptyList()) { all, now -> if (all.lastOrNull() == now) all else all + now }

    private fun theProgressOfTheRing() {
        session = session()
        activity.setContent {
            val state = session ?: return@setContent
            shown = rememberZenShown(state, units = 2, running = true, mostTickMs = Long.MAX_VALUE)
        }
        pass(100)
        assertEquals(0.6f, shown.progress.value, 0.001f)
        // The waiting between two looks at the clock goes by real time here; how long it is, ZenStylesTest checks.
        assertTrue("it isn't drawn at every frame", progressFor(2_000).size <= 2)

        val left = 9 * MINUTE
        session = session(left = left, paused = true)
        assertTrue("it stands still", progressFor(10_000).size == 1)
        session = session(left = left)
        pass(100)

        // Skipped with a bell: it fills up, empties, and waits.
        session = session(left = 0).copy(changing = true)
        val change = progressFor(2_000)
        val filling = change.takeWhile { !it.second }.map { it.first }
        val clearing = change.drop(filling.size).map { it.first }
        assertEquals("no way back while it fills", filling.sorted(), filling)
        assertEquals(1f, filling.last(), 0.05f)
        assertEquals(clearing.sortedDescending(), clearing)
        assertEquals(0f, clearing.last(), 0f)
        session = session(rest, left = 25 * MINUTE)
        val next = progressFor(1_000)
        assertTrue("$next", next.all { it.first < 0.01f && !it.second })

        // With nothing to wait for, the next phase is there at once.
        session = session(focus.copy(index = 2), left = 25 * MINUTE)
        val silent = progressFor(2_000)
        val full = silent.indexOfFirst { it.second }
        assertTrue("it fills up first: $silent", full > 10 && silent[full - 1].first > 0.95f)
        assertEquals(0f, silent.last().first, 0.01f)
        assertFalse(silent.last().second)

        session = session(focus.copy(index = 2)).copy(ending = true)
        val end = progressFor(2_000).map { it.first }
        assertEquals("it fills up", end.sorted(), end)
        assertEquals(1f, end.last(), 0f)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
