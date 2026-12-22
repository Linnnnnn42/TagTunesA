package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.RenderNode
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The winter charts drawn by their page in a real (Robolectric) window, with a blossom or character
 * partly coloured: that one is recorded into a layer from within the page's drawing, which the
 * painters' own tests never go through.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private var picture by mutableStateOf<XiaohanPicture?>(null)

    /** Paused, so that nothing moves: [units] of the 81 through. */
    private fun session(units: Float) = ZenState(
        phase = ZenPhase(ZenPhaseKind.Focus, 1),
        rounds = 4,
        phaseMs = 81_000L,
        remainingMs = 81_000L - (units * 1_000).toLong(),
        atElapsed = SystemClock.elapsedRealtime(),
        paused = true,
        changing = false,
        ending = false,
        silent = false,
        focusMs = 0L,
    )

    private var state by mutableStateOf(session(0f))

    /** [painter], noting the groups it paints and the density it's given for them. */
    private class Watched(private val painter: XiaohanPainter) : XiaohanPainter by painter {
        val painted = mutableListOf<Pair<Int, Float>>()

        override fun DrawScope.drawGroup(group: Int, state: XiaohanState) {
            with(painter) { drawGroup(group, state) }
            painted += group to density
        }
    }

    private fun drawPage() {
        repeat(4) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }
        val root: View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        assertTrue(root.width > 0 && root.height > 0)
        // As the window does it on a phone: into a render node, whose canvas is hardware accelerated.
        val node = RenderNode("page").apply { setPosition(0, 0, root.width, root.height) }
        root.draw(node.beginRecording())
        node.endRecording()
    }

    @Test
    fun aPartlyColouredChartIsDrawnByItsPage() {
        val density = activity.resources.displayMetrics.density
        val size = Size(411 * density, 891 * density)
        val spec = XiaohanPageSpec(size, Rect(0f, 72 * density, size.width, size.height - 56 * density), density, dark = false)
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                val ground = remember { plumGround(dark = false, density) }
                // A page of its own for each chart: a page never goes back within a phase.
                key(picture) { ZenChartPage(state, covered = false, picture, ground, Modifier.fillMaxSize()) }
            }
        }
        val glyphs = XiaohanGlyphs.load(activity)
        val painters = mapOf("plum" to PlumPainter(spec), "text" to TextPainter(spec, glyphs))
        for ((name, painter) in painters) {
            val watched = Watched(painter)
            state = session(0f)
            picture = runBlocking { XiaohanPicture.paint(spec) { watched } }
            drawPage()
            watched.painted.clear()
            // Petals and strokes half coloured, some of every blossom and character.
            for (unit in 1 until Xiaohan.UNITS step 4) {
                state = session(unit + 0.5f)
                drawPage()
                assertEquals("$name, unit $unit", listOf(unit / Xiaohan.PER_GROUP to density), watched.painted)
                watched.painted.clear()
            }
        }
    }
}
