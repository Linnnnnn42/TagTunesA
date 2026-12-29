package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Insets
import android.graphics.Rect
import android.os.Looper
import android.view.DisplayCutout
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

        press("Align automatically again")
        assertEquals(ZenRingStyle(ZenRingPlace.Camera, stroke = 3f), kept.last())
        assertEquals("0 dp", says("Left and right"))
        set("Thickness", 2f)
        assertEquals(size, says("Size"))

        press("Top right corner")
        assertEquals(ZenRingPlace.Corner, kept.last().place)
        assertEquals(null, slider("Left and right"))
        set("Size", 22.3f)
        assertEquals("22.5 dp", says("Size"))

        // The status bar is out of the ring's way only while the page is open.
        assertEquals(statusBars(), HiddenBars.of(activity.window).types)
        isOpen = false
        pass()
        assertEquals(0, HiddenBars.of(activity.window).types)
        assertFalse(kept.isEmpty())
    }
}
