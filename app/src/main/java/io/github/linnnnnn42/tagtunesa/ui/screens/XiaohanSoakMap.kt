package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

/*
 * What soaks through the winter charts, colour along a stroke or one chart into the other, has a front
 * that moves over a fixed map: how far each point lies on the way. A colour matrix makes the picture
 * for any place of the front of it, on every Android version and at little cost.
 */

/**
 * A small image of how far each point lies on the way of something soaking on: [values], from 0 to
 * [most], in rows of [width]. Drawn with [filter], stretched over what it is a map of, it shows how far
 * that has got.
 */
internal class SoakMap(values: FloatArray, width: Int, private val most: Float) {
    val image: ImageBitmap

    init {
        val pixels = IntArray(values.size) { i ->
            // Red fills up first, then green, then blue: their sum has three times the steps of one, so
            // no bands show, and stays right when pixels are blended in scaling.
            val value = (values[i] / most * LEVELS).roundToInt()
            val red = value.coerceIn(0, 255)
            val green = (value - 255).coerceIn(0, 255)
            val blue = (value - 510).coerceIn(0, 255)
            0xFF shl 24 or (red shl 16) or (green shl 8) or blue
        }
        image = Bitmap.createBitmap(pixels, width, values.size / width, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** Makes the image [color] where the [front] has gone by, fading out to nothing over the last [feather] before it. */
    fun filter(front: Float, feather: Float, color: Color = Color.Black): ColorFilter {
        val fade = -255f / feather * most / LEVELS
        return ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, color.red * 255,
                    0f, 0f, 0f, 0f, color.green * 255,
                    0f, 0f, 0f, 0f, color.blue * 255,
                    fade, fade, fade, 0f, 255f / feather * front,
                ),
            ),
        )
    }

    private companion object {
        /** The steps of the image's values. */
        const val LEVELS = 765f
    }
}
