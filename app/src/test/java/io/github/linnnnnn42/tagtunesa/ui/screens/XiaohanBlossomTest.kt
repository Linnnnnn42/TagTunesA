package io.github.linnnnnn42.tagtunesa.ui.screens

import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the hand-set blossoms add up to a winter chart: every petal there, once, in its order. */
class XiaohanBlossomTest {
    @Test
    fun nineBlossomsOfNinePetalsWithFiveOrSixOuterOnesByTurns() {
        assertEquals(Xiaohan.UNITS, blossomSpecs.sumOf { it.outer.size + it.inner.size })
        blossomSpecs.forEachIndexed { i, spec ->
            assertEquals("blossom $i", Xiaohan.PER_GROUP, spec.outer.size + spec.inner.size)
            assertEquals("blossom $i", if (i % 2 == 0) 5 else 6, spec.outer.size)
        }
    }

    @Test
    fun petalsAreColouredClockwiseFromTheTop() {
        for ((i, spec) in blossomSpecs.withIndex()) {
            for (whorl in listOf(spec.outer, spec.inner)) {
                val angles = whorl.map { it.angle }
                assertEquals("blossom $i", angles.sorted(), angles)
                assertTrue("blossom $i", angles.last() - angles.first() < 360f)
            }
            assertTrue("blossom $i", spec.outer.first().angle in -30f..30f)
        }
    }

    @Test
    fun everyPetalIsStackedOnceTheInnerOnesOnTop() {
        for ((i, spec) in blossomSpecs.withIndex()) {
            assertEquals("blossom $i", (0 until Xiaohan.PER_GROUP).toList(), spec.stack.sorted())
            assertTrue("blossom $i", spec.stack.take(spec.outer.size).all { it < spec.outer.size })
        }
    }

    @Test
    fun noTwoPetalsOfABlossomShareOutlineAndCurl() {
        for ((i, spec) in blossomSpecs.withIndex()) {
            val looks = (spec.outer + spec.inner).map { it.lobe to it.curl }
            assertEquals("blossom $i", looks.size, looks.toSet().size)
        }
    }
}
