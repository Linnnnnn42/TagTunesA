package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidPath
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Checks the hand-set blossoms add up to a winter chart: every petal there and seen, in its order. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanBlossomTest {
    private val blossoms = blossomSpecs.mapIndexed { i, spec -> Blossom(Offset(200f, 200f), 100f, spec, i) }

    @Test
    fun nineBlossomsOfNinePetalsWithFiveOrSixOuterOnesByTurns() {
        assertEquals(Xiaohan.UNITS, blossomSpecs.sumOf { it.outer.size + it.inner.size })
        blossomSpecs.forEachIndexed { i, spec ->
            assertEquals("blossom $i", Xiaohan.PER_GROUP, spec.outer.size + spec.inner.size)
            assertEquals("blossom $i", if (i % 2 == 0) 5 else 6, spec.outer.size)
        }
    }

    @Test
    fun everyPetalIsColouredOnceTheOuterOnesFirst() {
        blossoms.forEachIndexed { i, blossom ->
            assertEquals("blossom $i", (0 until Xiaohan.PER_GROUP).toList(), blossom.order.sorted())
            assertEquals("blossom $i", blossom.order.map { blossom.petals[it].inner }.sorted(), blossom.order.map { blossom.petals[it].inner })
        }
    }

    @Test
    fun everyPetalIsStackedOnceAndCanBeSeen() {
        blossoms.forEachIndexed { i, blossom ->
            assertEquals("blossom $i", (0 until Xiaohan.PER_GROUP).toList(), blossom.stack.sorted())
            // Paints each petal's number over the ones under it, then counts what's left of each.
            val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { isAntiAlias = false }
            for (k in blossom.stack) {
                paint.color = 0xFF000000.toInt() or (k + 1)
                canvas.drawPath(blossom.petals[k].outline.asAndroidPath(), paint)
            }
            val pixels = IntArray(400 * 400).also { bitmap.getPixels(it, 0, 400, 0, 0, 400, 400) }
            val seen = pixels.toList().filter { it != 0 }.groupingBy { (it and 0xFF) - 1 }.eachCount()
            for (k in blossom.petals.indices) {
                assertTrue("petal $k of blossom $i is hidden: ${seen[k]}", (seen[k] ?: 0) >= LEAST_SEEN)
            }
        }
    }

    @Test
    fun noTwoPetalsOfABlossomShareOutlineAndCurl() {
        for ((i, spec) in blossomSpecs.withIndex()) {
            val looks = (spec.outer + spec.inner).map { it.lobe to it.curl }
            assertEquals("blossom $i", looks.size, looks.toSet().size)
        }
    }

    private companion object {
        /** The least of a petal that must show, for a blossom 100 in radius: a patch about 22 across. */
        const val LEAST_SEEN = 500
    }
}
