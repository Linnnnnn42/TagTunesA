package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Insets
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.DisplayCutout
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import io.github.linnnnnn42.tagtunesa.ui.components.HiddenBars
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

/** The page of the player's Zen ring, in a real (Robolectric) window. */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as CommentsPageTest has.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.zenringpage"])
class ZenRingPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private var style by mutableStateOf(ZenRingStyle(ZenRingPlace.Camera))
    private var isOpen by mutableStateOf(true)
    private val kept = mutableListOf<ZenRingStyle>()

    private fun show() {
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                Box {
                    Column { ZenRingPage({ style }, onChange = { style = it }, onChanged = { kept += style }) }
                    ZenRingPreview(isOpen) { style }
                }
            }
        }
        pass()
    }

    private fun pass() = repeat(40) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeIn(activity.window.decorView)?.measureAndLayoutForTest()
    }

    private fun composeIn(view: View): ViewRootForTest? = view as? ViewRootForTest
        ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { composeIn(g.getChildAt(it)) } }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeIn(activity.window.decorView)!!.semanticsOwner.rootSemanticsNode)
    }

    private fun row(text: String) =
        nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }

    private fun slider(label: String) =
        nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() == label }

    private fun says(label: String) = slider(label)!!.config[SemanticsProperties.StateDescription]

    private fun set(label: String, value: Float) {
        slider(label)!!.config[SemanticsActions.SetProgress].action!!(value)
        pass()
    }

    private fun press(text: String) {
        row(text)!!.config[SemanticsActions.OnClick].action!!()
        pass()
    }

    private fun isDimmed(text: String) = SemanticsProperties.Disabled in row(text)!!.config

    private fun touch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, SystemClock.uptimeMillis(), action, x, y, 0)
        activity.dispatchTouchEvent(event)
        event.recycle()
        pass()
    }

    private fun aFingerThatHardlyMovesTakesNoStep() {
        val label = "Left and right"
        set(label, 0f)
        val bounds = slider(label)!!.boundsInRoot
        val y = bounds.center.y
        // A tap a pixel beside the thumb.
        touch(MotionEvent.ACTION_DOWN, bounds.center.x + 1, y)
        touch(MotionEvent.ACTION_UP, bounds.center.x + 1, y)
        assertEquals("0 dp", says(label))
        // A drag goes with the finger, to the nearest step and no further as it lifts.
        val dp = activity.resources.displayMetrics.density
        touch(MotionEvent.ACTION_DOWN, bounds.center.x, y)
        for (i in 1..6) touch(MotionEvent.ACTION_MOVE, bounds.center.x + i * 10 * dp, y)
        val there = style.right
        assertTrue("it has moved: $there", there > 1f)
        touch(MotionEvent.ACTION_MOVE, bounds.center.x + 60 * dp + 1, y)
        touch(MotionEvent.ACTION_UP, bounds.center.x + 60 * dp + 1, y)
        assertEquals("a pixel is no step", there, style.right, 0.26f)
        assertEquals(style, kept.last())
    }

    @Test
    fun restoringTheCornerLeavesTheCamera() {
        val style = ZenRingStyle(ZenRingPlace.Camera, stroke = 3f, cornerSize = 24f, growth = 1f, right = 2f, down = -1f)
        assertEquals(style.copy(stroke = 2f, cornerSize = 18f), style.defaultInCorner())
        assertTrue(style.defaultInCorner().isDefaultInCorner)
        assertFalse(ZenRingStyle(stroke = 3f).isDefaultInCorner)
        assertFalse(ZenRingStyle(cornerSize = 24f).isDefaultInCorner)
    }

    @Test
    fun whereASliderGoes() {
        val limits = -1.1f..1.1f
        fun to(raw: Float, now: Float, byFinger: Boolean = false) = slidTo(raw, now, 0.25f, limits, byFinger)
        assertEquals("one step on", 0.25f, to(0.1f, now = 0f), 0f)
        assertEquals("one step back", -0.25f, to(-0.01f, now = 0f), 0f)
        assertEquals("no step for a finger", 0f, to(0.1f, now = 0f, byFinger = true), 0f)
        assertEquals("further as far as it goes", 0.75f, to(0.8f, now = 0f), 0f)
        assertEquals("it stays", 0.5f, to(0.5f, now = 0.5f), 0f)
        assertEquals("to the end of the room", 1.1f, to(1.05f, now = 1f), 0f)
        assertEquals("not beyond", 1.1f, to(1.2f, now = 1.1f), 0f)
        assertEquals("back from the end", 1f, to(1.09f, now = 1.1f), 0f)
        assertEquals("never the wrong way, from between two steps", 0.25f, to(0.11f, now = 0.1f), 0f)
        assertEquals("nor back", 0f, to(0.19f, now = 0.2f), 0f)
    }

    // One test for them all: Compose's main dispatcher keeps to the first test's frame clock.
    @Test
    fun theRingIsAdjusted() {
        show()
        // Without a hole there is nothing to choose, and what was chosen on another phone is the corner here.
        assertEquals(null, row("Around the camera"))
        assertEquals("18 dp", says("Size"))
        assertEquals(null, slider("Left and right"))

        shadowOf(activity.window.decorView.display)
            .setDisplayCutout(DisplayCutout(Insets.of(0, 90, 0, 0), null, Rect(500, 0, 560, 90), null, null))
        activity.window.decorView.viewTreeObserver.dispatchOnGlobalLayout()
        pass()
        assertTrue(row("Around the camera")!!.config[SemanticsProperties.Selected])
        assertEquals("0 dp", says("Left and right"))
        val size = says("Size")

        set("Left and right", -3.1f)
        assertEquals("-3 dp", says("Left and right"))
        assertEquals("in steps", style.copy(right = -3f), kept.last())
        set("Up and down", 500f)
        assertTrue("within the strip: ${style.down}", style.down > 0f && style.down < 10f)
        set("Size", 30f)
        assertEquals("30 dp", says("Size"))
        set("Thickness", 3f)
        assertEquals("the hole stays as clear of it", "32 dp", says("Size"))

        // As a screen reader does: a twentieth of the way is less than half a step here, and still goes on by one.
        press("Align automatically again")
        set("Thickness", 4f)
        for (part in listOf(0.05f, 0.05f, -0.05f)) {
            val before = style.down
            set("Up and down", before + part)
            assertEquals(before + if (part > 0) 0.25f else -0.25f, style.down, 0.001f)
        }
        aFingerThatHardlyMovesTakesNoStep()

        press("Align automatically again")
        set("Thickness", 3f)
        assertEquals(ZenRingStyle(ZenRingPlace.Camera, stroke = 3f), kept.last())
        assertEquals("0 dp", says("Left and right"))
        set("Thickness", 2f)
        assertEquals(size, says("Size"))

        press("Top right corner")
        assertEquals(ZenRingPlace.Corner, kept.last().place)
        assertEquals(null, slider("Left and right"))
        set("Size", 22.3f)
        assertEquals("22.5 dp", says("Size"))
        set("Thickness", 3f)
        val restore = "Restore the default size and thickness"
        assertFalse(isDimmed(restore))
        press(restore)
        assertEquals("kept", ZenRingStyle(), kept.last())
        assertEquals("18 dp", says("Size"))
        assertEquals("2 dp", says("Thickness"))
        assertTrue("nothing left to restore", isDimmed(restore))

        // The status bar is out of the ring's way only while the page is open.
        assertEquals(statusBars(), HiddenBars.of(activity.window).types)
        isOpen = false
        pass()
        assertEquals(0, HiddenBars.of(activity.window).types)
        assertFalse(kept.isEmpty())
    }
}
