package io.github.linnnnnn42.tagtunesa.ui.components

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.Song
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

/** Swiping songs and tags by finger, in a real (Robolectric) window. Its sandbox is its own, see `ZenSetupTest`. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.songswipe"])
class SongSwipeTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val dp get() = activity.resources.displayMetrics.density
    private val opened = mutableListOf<Long>()
    private val played = mutableListOf<Int>()
    private val vibrations = mutableListOf<HapticFeedbackType>()
    private var tagRevealed by mutableStateOf(false)
    private var renamed = 0

    private fun show() {
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                vibrations += hapticFeedbackType
            }
        }
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    Column {
                        SwipeRevealItem(
                            revealed = tagRevealed,
                            onRevealedChange = { tagRevealed = it },
                            actions = { TextButton(onClick = { renamed++ }) { Text("Rename") } },
                        ) {
                            Text("Tag", Modifier.fillMaxWidth().height(56.dp))
                        }
                        SongList(
                            songs = (1L..40L).map { Song(id = it, uri = "content://$it", title = "Song $it.") },
                            currentSongId = null,
                            isPlaying = false,
                            onPlay = { played += it },
                            onEditTags = { opened += it.id },
                        )
                    }
                }
            }
        }
        pass(500)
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

    private fun find(text: String) =
        nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }

    private fun left(text: String) = find(text).boundsInRoot.left

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        root().dispatchTouchEvent(event)
        event.recycle()
    }

    /** Takes the row of [text] to each of [stops], in dp from where the finger went down, and lets go: by [end]. */
    private fun swipe(text: String, vararg stops: Int, steps: Int = 10, end: Int = MotionEvent.ACTION_UP, held: () -> Unit = {}) {
        opened.clear()
        played.clear()
        vibrations.clear()
        val from = 300 * dp
        val y = find(text).boundsInRoot.center.y
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, from, y, down)
        var at = 0f
        for (stop in stops) {
            val start = at
            for (i in 1..steps) {
                pass(16)
                at = start + (stop - start) * i / steps
                touch(MotionEvent.ACTION_MOVE, from + at * dp, y, down)
            }
        }
        pass(16)
        held()
        touch(end, from + at * dp, y, down)
        pass(800)
    }

    // One test for them all: Compose's dispatcher keeps to the frame clock of the first.
    @Test
    fun rowsAreSwiped() {
        show()
        val rest = left("Song 1.")
        fun check(what: String, isOpened: Boolean, isTold: Boolean) {
            assertEquals(what, if (isOpened) listOf(1L) else emptyList(), opened)
            assertEquals(what, if (isTold) listOf(HapticFeedbackType.GestureThresholdActivate) else emptyList(), vibrations)
            assertEquals("$what: it isn't a tap", emptyList<Int>(), played)
            assertEquals("$what: the row is back", rest, left("Song 1."), 0.5f)
        }

        swipe("Song 1.", -120) {
            assertEquals("not before it is let go", emptyList<Long>(), opened)
            assertTrue("it has gone along", left("Song 1.") < rest - 72 * dp)
        }
        check("far enough", isOpened = true, isTold = true)
        swipe("Song 1.", -280) { assertTrue("held back", left("Song 1.") > rest - 140 * dp) }
        check("much farther", isOpened = true, isTold = true)

        swipe("Song 1.", -60)
        check("not far enough", isOpened = false, isTold = false)
        swipe("Song 1.", -60, steps = 1)
        check("a flick", isOpened = false, isTold = false)
        swipe("Song 1.", -120, -50)
        check("pulled back", isOpened = false, isTold = true)
        swipe("Song 1.", -120, -50, -120, -50, -120)
        check("to and fro", isOpened = true, isTold = true)
        swipe("Song 1.", -120, end = MotionEvent.ACTION_CANCEL)
        check("taken away", isOpened = false, isTold = true)
        swipe("Song 1.", 120)
        check("the other way", isOpened = false, isTold = false)

        // Nothing is left to press behind the row, and screen readers open the panel by the row's own action.
        val row = generateSequence(find("Song 1.")) { it.parent }.first { it.config.getOrNull(SemanticsActions.OnClick) != null }
        assertFalse(nodes().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("More actions") == true })
        row.config[SemanticsActions.CustomActions].single { it.label == "More actions" }.action()
        assertEquals(listOf(1L), opened)
        row.config[SemanticsActions.OnLongClick].action!!()
        assertEquals(listOf(1L, 1L), opened)
        row.config[SemanticsActions.OnClick].action!!()
        assertEquals(listOf(0), played)

        // A tag's row stays open, with its buttons to press.
        swipe("Tag", -120)
        assertTrue(tagRevealed)
        assertEquals(0, renamed)
        val button = find("Rename").boundsInRoot.center
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, button.x, button.y, down)
        pass(50)
        touch(MotionEvent.ACTION_UP, button.x, button.y, down)
        pass(300)
        assertEquals(1, renamed)
        swipe("Tag", 120)
        assertFalse(tagRevealed)
    }
}
