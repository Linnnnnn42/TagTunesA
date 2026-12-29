package io.github.linnnnnn42.tagtunesa.ui.player

import android.graphics.Path
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** The shapes in a cutout's outline, measured by the real graphics library. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CameraOutlineTest {
    @Test
    fun eachShapeHasItsBounds() {
        val path = Path().apply {
            addCircle(540f, 46f, 28f, Path.Direction.CW)
            addRect(100f, 0f, 300f, 60f, Path.Direction.CW)
        }
        val (circle, rect) = path.shapes()
        assertEquals(512f, circle.left, 0.5f)
        assertEquals(18f, circle.top, 0.5f)
        assertEquals(568f, circle.right, 0.5f)
        assertEquals(74f, circle.bottom, 0.5f)
        // Its corners may fall between two points.
        assertEquals(100f, rect.left, 5f)
        assertEquals(0f, rect.top, 5f)
        assertEquals(300f, rect.right, 5f)
        assertEquals(60f, rect.bottom, 5f)
        assertEquals(2, path.shapes().size)
        assertEquals(0, Path().shapes().size)
    }
}
