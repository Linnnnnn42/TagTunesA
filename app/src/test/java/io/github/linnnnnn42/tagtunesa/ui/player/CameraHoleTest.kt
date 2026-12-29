package io.github.linnnnnn42.tagtunesa.ui.player

import android.view.Surface.ROTATION_0
import android.view.Surface.ROTATION_180
import android.view.Surface.ROTATION_270
import android.view.Surface.ROTATION_90
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the ring around the camera goes, from what the system tells of the screen. */
class CameraHoleTest {
    private val rotations = listOf(ROTATION_0, ROTATION_90, ROTATION_180, ROTATION_270)
    private val around = ZenRingStyle(ZenRingPlace.Camera)

    private fun circle(x: Float, y: Float, radius: Float) = Rect(Offset(x, y), radius)

    /** A phone whose cutout reaches [deep] pixels down from its top, turned by [rotation]. */
    private fun phone(
        outline: List<Rect>,
        bounds: List<Rect>,
        deep: Float,
        screen: Size = Size(1080f, 2340f),
        rotation: Int = ROTATION_0,
    ) = ScreenCutout(
        screen = screen.turned(rotation),
        rotation = rotation,
        outline = outline.map { it.turned(rotation, screen) },
        bounds = bounds.map { it.turned(rotation, screen) },
        insets = when (rotation) {
            ROTATION_90 -> Rect(deep, 0f, 0f, 0f)
            ROTATION_180 -> Rect(0f, 0f, 0f, deep)
            ROTATION_270 -> Rect(0f, 0f, deep, 0f)
            else -> Rect(0f, deep, 0f, 0f)
        },
    )

    /** The user's: the outline is right, the bounding rectangle lies 10 dp beside the hole. */
    private fun meizu(rotation: Int = ROTATION_0, outline: List<Rect> = listOf(circle(540f, 46f, 28f))) =
        phone(outline, listOf(Rect(540f, 0f, 600f, 92f)), deep = 92f, rotation = rotation)

    private val meizuDensity = 472 / 160f

    private fun assertInside(ring: RingShape, area: Rect) {
        val box = ring.bounds
        assertTrue(
            "$box in $area",
            box.left >= area.left - 0.01f && box.top >= area.top - 0.01f && box.right <= area.right + 0.01f && box.bottom <= area.bottom + 0.01f,
        )
    }

    private fun assertNear(expected: Offset, actual: Offset, within: Float = 0.01f) {
        assertEquals("x", expected.x, actual.x, within)
        assertEquals("y", expected.y, actual.y, within)
    }

    @Test
    fun theOutlineCountsNotTheRectangle() {
        val hole = meizu().cameraHole(meizuDensity)!!
        assertNear(Offset(540f, 46f), hole.center)
        assertEquals(28f, hole.radius, 0.01f)
        assertEquals("the system's strip is enough", Rect(0f, 0f, 1080f, 92f), hole.strip)
        val ring = hole.ring(around, meizuDensity)
        assertNear(Offset(540f, 46f), ring.center)
        assertEquals("in dp", 25f, ring.radius * 2 / meizuDensity, 0.01f)
        assertTrue("clear of the hole", ring.radius - ring.stroke >= hole.radius + meizuDensity)
        assertInside(ring, hole.strip)
    }

    @Test
    fun withoutAnOutlineTheRectangleHasTheHoleInItsMiddle() {
        val hole = meizu(outline = emptyList()).cameraHole(meizuDensity)!!
        assertNear(Offset(570f, 46f), hole.center)
        assertEquals(27.6f, hole.radius, 0.01f)
        // Ten dp to the left, where it really is, are within reach.
        val moved = around.copy(right = -30f / meizuDensity)
        assertNear(Offset(540f, 46f), hole.ring(moved, meizuDensity).center)
    }

    @Test
    fun theRingStaysAroundTheHoleHoweverTheScreenIsTurned() {
        val upright = meizu().cameraHole(meizuDensity)!!
        val style = around.copy(right = 2f, down = -1f, growth = 1f)
        val expected = Offset(540f + 2f * meizuDensity, 46f - meizuDensity)
        val places = rotations.map { rotation ->
            val cutout = meizu(rotation)
            val hole = cutout.cameraHole(meizuDensity)!!
            assertNear(upright.center, hole.center)
            assertEquals(upright.radius, hole.radius, 0.01f)
            assertEquals(upright.strip, hole.strip)
            val camera = CameraOnScreen(hole, rotation, window = Offset.Zero)
            val ring = camera.ring(style, meizuDensity)
            assertEquals("in dp", 26f, ring.radius * 2 / meizuDensity, 0.01f)
            assertInside(ring, Rect(Offset.Zero, cutout.screen))
            assertTrue("it is under the finger", camera.touch(style, meizuDensity).contains(ring.center))
            // The sliders go by the screen as it is, and what they give is the same place again.
            val offset = camera.offset(style, meizuDensity)
            assertNear(ring.center, Offset(540f, 46f).turned(rotation, Size(1080f, 2340f)) + offset * meizuDensity)
            assertEquals(style, camera.moved(style, offset))
            ring.center
        }
        assertNear(expected, places[0])
        assertNear("the left side, moved up", Offset(expected.y, 1080f - expected.x), places[1])
        assertNear("the bottom", Offset(1080f - expected.x, 2340f - expected.y), places[2])
        assertNear("the right side, moved down", Offset(2340f - expected.y, expected.x), places[3])
    }

    private fun assertNear(what: String, expected: Offset, actual: Offset) {
        assertEquals("$what: x", expected.x, actual.x, 0.01f)
        assertEquals("$what: y", expected.y, actual.y, 0.01f)
    }

    @Test
    fun itIsPlacedInTheWindow() {
        val camera = CameraOnScreen(meizu().cameraHole(meizuDensity)!!, ROTATION_0, window = Offset(100f, 10f))
        assertNear(Offset(440f, 36f), camera.ring(around, meizuDensity).center)
        assertNear(Offset(440f, 36f), camera.touch(around, meizuDensity).center)
    }

    @Test
    fun whatCanBeTouchedKeepsToTheStrip() {
        val hole = meizu().cameraHole(meizuDensity)!!
        val touch = hole.touch(hole.ring(around, meizuDensity), meizuDensity)
        assertEquals("48 dp wide", 48f * meizuDensity, touch.width, 0.01f)
        assertEquals("not over the page lines", 92f, touch.bottom, 0.01f)
        assertEquals(0f, touch.top, 0.01f)
    }

    @Test
    fun valuesOutOfRangeAreLimited() {
        val hole = meizu().cameraHole(meizuDensity)!!
        val wild = listOf(-1e9f, -40f, -3f, 0f, 3f, 40f, 1e9f, Float.NaN, Float.POSITIVE_INFINITY)
        for (right in wild) for (down in wild) for (growth in wild) for (stroke in wild) {
            val ring = hole.ring(around.copy(right = right, down = down, growth = growth, stroke = stroke), meizuDensity)
            assertInside(ring, hole.strip)
            assertTrue("seen around the hole", ring.radius >= hole.radius + 0.99f * meizuDensity)
            assertTrue(ring.stroke / meizuDensity in 0.99f..4.01f)
            assertTrue("near the hole", (ring.center - hole.center).getDistance() <= 17f * meizuDensity)
        }
        // The largest one leaves no way up or down, only sideways.
        val offsets = hole.offsets(hole.sizes(meizuDensity).endInclusive, meizuDensity)
        assertEquals(0f, offsets.top, 0.01f)
        assertEquals(0f, offsets.bottom, 0.01f)
        assertEquals(-12f, offsets.left, 0.01f)
        assertEquals(12f, offsets.right, 0.01f)
        assertEquals(12f, around.copy(cornerSize = -5f).cornerSizeInRange, 0f)
        assertEquals(28f, around.copy(cornerSize = 500f).cornerSizeInRange, 0f)
    }

    @Test
    fun theSmallestRingCanBeSeenWhereTheHoleIsKnown() {
        val known = meizu().cameraHole(meizuDensity)!!.sizes(meizuDensity)
        assertEquals("19 dp and 2", 21f, known.start, 0.01f)
        assertEquals(92f / meizuDensity, known.endInclusive, 0.01f)
        assertEquals("only a guess", 12f, meizu(outline = emptyList()).cameraHole(meizuDensity)!!.sizes(meizuDensity).start, 0f)
        // Never above the upper end, should the strip have become as narrow as the hole.
        val narrow = meizu().cameraHole(meizuDensity)!!.copy(strip = Rect(0f, 18f, 1080f, 74f)).sizes(meizuDensity)
        assertEquals(narrow.endInclusive, narrow.start, 0f)
    }

    @Test
    fun anotherDensityKeepsTheRingAroundTheHole() {
        for (dpi in listOf(360, 420, 472, 540, 640)) {
            val density = dpi / 160f
            val hole = meizu().cameraHole(density) ?: continue
            val ring = hole.ring(around, density)
            assertInside(ring, hole.strip)
            assertTrue("$dpi", ring.radius - ring.stroke >= hole.radius)
            assertInside(hole.ring(around.copy(right = 11f, down = 3f, growth = 6f), density), hole.strip)
        }
        assertNotNull(meizu().cameraHole(420 / 160f))
    }

    @Test
    fun aHoleInACorner() {
        val screen = Size(1080f, 2160f)
        val density = 2.75f
        rotations.forEach { rotation ->
            val cutout = phone(listOf(circle(84f, 83f, 44f)), listOf(Rect(0f, 0f, 136f, 136f)), deep = 136f, screen = screen, rotation = rotation)
            val hole = cutout.cameraHole(density)!!
            assertNear(Offset(84f, 83f), hole.center)
            val ring = hole.ring(around, density)
            assertNear(Offset(84f, 83f), ring.center)
            assertInside(ring, hole.strip)
            // Neither all the way to the left nor to the top does it leave the screen.
            assertInside(hole.ring(around.copy(right = -12f, down = -12f), density), hole.strip)
        }
    }

    @Test
    fun aStripThatEndsWithTheHoleGivesALittle() {
        val density = 2.625f
        // Its lower edge is that of the hole.
        val cutout = phone(listOf(circle(540f, 66f, 32f)), listOf(Rect(508f, 0f, 572f, 98f)), deep = 98f, screen = Size(1080f, 2400f))
        val hole = cutout.cameraHole(density)!!
        val ring = hole.ring(around, density)
        assertNear(Offset(540f, 66f), ring.center)
        assertInside(ring, hole.strip)
        assertTrue("no more than it needs, and never 4 dp", hole.strip.bottom <= 98f + 4f * density)
        assertEquals(ring.bounds.bottom, hole.strip.bottom, 0.01f)
    }

    @Test
    fun anOutlineDrawnToTheEdge() {
        // A hole of 56 px with a stem up to the screen's edge.
        val hole = phone(listOf(Rect(512f, 0f, 568f, 74f)), emptyList(), deep = 92f).cameraHole(meizuDensity)!!
        assertNear(Offset(540f, 46f), hole.center)
        assertEquals(28f, hole.radius, 0.01f)
    }

    @Test
    fun aNotchHasNoRing() {
        rotations.forEach { rotation ->
            val wide = Rect(300f, 0f, 780f, 90f)
            assertNull("outline", phone(listOf(wide), listOf(wide), deep = 90f, rotation = rotation).cameraHole(3f))
            assertNull("rectangle", phone(emptyList(), listOf(wide), deep = 90f, rotation = rotation).cameraHole(3f))
        }
        val drop = Rect(490f, 0f, 590f, 80f)
        assertNull("a drop", phone(listOf(drop), listOf(drop), deep = 80f).cameraHole(3f))
        // Two cameras side by side, as one shape or as two.
        assertNull(phone(listOf(Rect(480f, 20f, 600f, 76f)), emptyList(), deep = 92f).cameraHole(meizuDensity))
        assertNull(phone(listOf(circle(508f, 46f, 28f), circle(572f, 46f, 28f)), emptyList(), deep = 92f).cameraHole(meizuDensity))
    }

    @Test
    fun aSensorFarFromTheHoleIsLeftOut() {
        val hole = phone(listOf(Rect(100f, 40f, 400f, 50f), circle(540f, 46f, 28f)), emptyList(), deep = 92f).cameraHole(meizuDensity)!!
        assertNear(Offset(540f, 46f), hole.center)
    }

    @Test
    fun noCutoutNoRing() {
        assertNull(phone(emptyList(), emptyList(), deep = 0f).cameraHole(3f))
        assertNull("no strip", phone(listOf(circle(540f, 46f, 28f)), emptyList(), deep = 0f).cameraHole(3f))
    }

    @Test
    fun itFadesAsThePlayerLeaves() {
        assertEquals(1f, cameraRingAlpha(0f, 100f), 0f)
        assertEquals(0.5f, cameraRingAlpha(50f, 100f), 0f)
        assertEquals(0f, cameraRingAlpha(2_000f, 100f), 0f)
    }

    @Test
    fun alignedAgainKeepsTheRest() {
        val style = ZenRingStyle(ZenRingPlace.Camera, stroke = 3f, cornerSize = 20f, growth = 2f, right = 1f, down = -1f)
        assertFalse(style.isAligned)
        assertEquals(ZenRingStyle(ZenRingPlace.Camera, stroke = 3f, cornerSize = 20f), style.aligned())
        assertTrue(style.aligned().isAligned)
    }
}
