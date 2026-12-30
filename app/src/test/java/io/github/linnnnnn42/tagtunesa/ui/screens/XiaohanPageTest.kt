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
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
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
import java.util.Collections

/**
 * The winter charts drawn by their page in a real (Robolectric) window, with a blossom or character
 * partly coloured: that one is recorded into a layer from within the page's drawing, which the
 * painters' own tests never go through.
 */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as ZenSetupTest has: Compose's main dispatcher keeps to the frame clock of the first class to use it.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.xiaohanpage"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private var pictures by mutableStateOf(XiaohanPictures(emptyMap(), coming = true))
    private var chart by mutableStateOf(XiaohanChart.Plum)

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
        /** Synchronized, as groups are painted side by side on several threads. */
        val painted: MutableList<Pair<Int, Float>> = Collections.synchronizedList(mutableListOf())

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

    // One test for all: Compose's main dispatcher keeps to the first test's frame clock.
    @Test
    fun theChartsAreDrawnByTheirPage() {
        val density = activity.resources.displayMetrics.density
        val size = Size(411 * density, 891 * density)
        val spec = XiaohanPageSpec(size, Rect(0f, 72 * density, size.width, size.height - 56 * density), density, dark = false)
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                val silk = remember { plumGround(dark = false, density) }
                val paper = remember { textGround(dark = false, density, spec.safe) }
                val groundOf = { of: XiaohanChart -> if (of == XiaohanChart.Plum) silk else paper }
                // A page of its own for each round of checks: a page never goes back within a phase.
                key(pictures) {
                    ZenChartPage(state, covered = false, chart, pictures, groundOf, { chart = it }, Modifier.fillMaxSize())
                }
            }
        }
        val painters = mapOf(
            XiaohanChart.Plum to Watched(PlumPainter(spec)),
            XiaohanChart.Characters to Watched(TextPainter(spec, XiaohanGlyphs())),
        )
        val painted = painters.mapValues { (_, painter) -> runBlocking { XiaohanPicture.paint(spec) { painter } } }
        aPartlyColouredChartIsDrawn(painters, painted, density)
        oneChartSpreadsOverTheOther(painters, painted)
    }

    private fun aPartlyColouredChartIsDrawn(
        painters: Map<XiaohanChart, Watched>, painted: Map<XiaohanChart, XiaohanPicture>, density: Float,
    ) {
        for ((name, watched) in painters) {
            state = session(0f)
            chart = name
            pictures = XiaohanPictures(painted, coming = true)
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

    private fun oneChartSpreadsOverTheOther(painters: Map<XiaohanChart, Watched>, painted: Map<XiaohanChart, XiaohanPicture>) {
        val (plum, characters) = XiaohanChart.entries.map { painters.getValue(it).painted }
        /** The charts that draw their coloured part now; a step on, or they would have it from before. */
        fun drawn(units: Float): List<XiaohanChart> {
            state = session(units)
            drawPage()
            return painters.keys.filter { painters.getValue(it).painted.isNotEmpty() }.also { plum.clear(); characters.clear() }
        }
        state = session(0f)
        chart = XiaohanChart.Plum
        // The other one isn't painted yet.
        pictures = XiaohanPictures(painted - XiaohanChart.Characters, coming = true)
        assertEquals(listOf(XiaohanChart.Plum), drawn(4.1f))
        chart = XiaohanChart.Characters
        repeat(20) { drawPage() }
        assertEquals("waiting", listOf(XiaohanChart.Plum), drawn(4.2f))

        // Both there: only the one that shows is drawn, but for the time one spreads over it.
        chart = XiaohanChart.Plum
        pictures = XiaohanPictures(painted, coming = true)
        assertEquals(listOf(XiaohanChart.Plum), drawn(4.3f))
        chart = XiaohanChart.Characters
        val end = System.nanoTime() + 20_000_000_000
        var units = 4.4f
        // Its way over the page is worked out on another thread.
        while (drawn(units) != XiaohanChart.entries && System.nanoTime() < end) {
            Thread.sleep(5)
            units += 0.01f
        }
        assertEquals("spreading", XiaohanChart.entries.toList(), drawn(units + 0.1f))
        repeat(15) { drawPage() }
        assertEquals("spread", listOf(XiaohanChart.Characters), drawn(units + 0.2f))
    }
}
