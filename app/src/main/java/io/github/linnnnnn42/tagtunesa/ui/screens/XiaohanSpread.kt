package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The way of a chart spreading over a page of [size] from [origin], like ink into rice paper: round,
 * but sooner along some fibres than along others, so its soft edge runs unevenly.
 */
internal class InkSpread(private val size: Size, private val origin: Offset, private val density: Float) {
    /** How far the ink has to go to be all over the page. */
    private val reach: Float
    private val map: SoakMap
    private val mapSize: IntSize

    init {
        val cell = CELL * density
        val width = ceil(size.width / cell).toInt()
        val height = ceil(size.height / cell).toInt()
        val way = FloatArray(width * height) { i ->
            val x = (i % width + 0.5f) * CELL
            val y = (i / width + 0.5f) * CELL
            val far = hypot(x - origin.x / density, y - origin.y / density)
            // It begins as a round spot; its edge gets uneven on the way.
            val uneven = 34f * noise(x / 95f, y / 95f, 1) + 18f * noise(x / 34f, y / 34f, 2) + 6f * noise(x / 11f, y / 11f, 3)
            (far + uneven * min(far / 90f, 1f)).coerceAtLeast(0f) * density
        }
        reach = way.max()
        map = SoakMap(way, width, reach)
        mapSize = IntSize((width * cell).roundToInt(), (height * cell).roundToInt())
    }

    /** Draws [content], the page spreading, as far as it has got at [progress], from 0 (nothing) to 1 (all of it). */
    fun DrawScope.drawSpread(progress: Float, content: () -> Unit) {
        val feather = FEATHER * this@InkSpread.density
        val front = progress * (reach + feather)
        if (front <= 0f) return
        // Only as much of the page as the ink may have got to.
        val most = front + UNEVEN * this@InkSpread.density
        val area = Rect(origin, most).intersect(Rect(Offset.Zero, size))
        if (area.isEmpty) return
        clipRect(area.left, area.top, area.right, area.bottom) {
            drawIntoCanvas { it.saveLayer(area, Paint()) }
            content()
            drawImage(map.image, dstOffset = IntOffset.Zero, dstSize = mapSize, colorFilter = map.filter(front, feather), blendMode = BlendMode.DstIn)
            drawIntoCanvas { it.restore() }
        }
    }

    /** Smooth noise from -1 to 1 over cells of 1. */
    private fun noise(x: Float, y: Float, seed: Int): Float {
        val i = floor(x).toInt()
        val j = floor(y).toInt()
        fun ease(t: Float) = t * t * (3 - 2 * t)
        val u = ease(x - i)
        val v = ease(y - j)
        fun at(dx: Int, dy: Int) = fixedNoise(i + dx + seed * 57, j + dy + seed * 131) * 2 - 1
        val top = at(0, 0) + (at(1, 0) - at(0, 0)) * u
        val bottom = at(0, 1) + (at(1, 1) - at(0, 1)) * u
        return top + (bottom - top) * v
    }

    private companion object {
        /** In dp: the size of the map's pixels, how wide the soft edge is, and how far ahead some of it may be. */
        const val CELL = 3f
        const val FEATHER = 34f
        const val UNEVEN = 58f
    }
}
