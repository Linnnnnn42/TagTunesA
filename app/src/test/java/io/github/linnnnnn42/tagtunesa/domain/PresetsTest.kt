package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.PresetTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

class PresetsTest {
    @Test
    fun `preset names are checked like tag names but may hold emoji`() {
        assertEquals(TagNameError.Empty, PresetRules.validateName("  ", emptyList()))
        assertEquals(TagNameError.AlreadyExists, PresetRules.validateName("night drive", listOf("Night Drive")))
        assertNull(PresetRules.validateName("night drive", listOf("Night Drive"), renamingFrom = "Night Drive"))
        assertNull(PresetRules.validateName("夜车 🚗", emptyList()))
        assertEquals(TagNameError.TooLong(PresetRules.NAME_LIMIT), PresetRules.validateName("x".repeat(40), emptyList()))
    }

    @Test
    fun `a split tag hands included and excluded states to its parts, required ones only to a single part`() {
        val rules = listOf(
            PresetTag(1, 9, TagFilterState.Include.code),
            PresetTag(2, 9, TagFilterState.Exclude.code),
            PresetTag(3, 9, TagFilterState.Require.code),
        )
        assertEquals(
            setOf(
                PresetTag(1, 10, TagFilterState.Include.code), PresetTag(1, 11, TagFilterState.Include.code),
                PresetTag(2, 10, TagFilterState.Exclude.code), PresetTag(2, 11, TagFilterState.Exclude.code),
            ),
            PresetRules.splitInto(rules, listOf(10, 11)).toSet(),
        )
        assertTrue(PresetTag(3, 10, TagFilterState.Require.code) in PresetRules.splitInto(rules, listOf(10)))
    }

    @Test
    fun `a letter shows its first preset, else the next one, else the last`() {
        val pages = listOf("#", "A", "A", "D", "Z")
        assertEquals(0, PresetIndex.pageFor("#", pages))
        assertEquals(1, PresetIndex.pageFor("A", pages))
        assertEquals(3, PresetIndex.pageFor("B", pages))
        assertEquals(4, PresetIndex.pageFor("Z", pages))
        assertEquals(0, PresetIndex.pageFor("Q", listOf("A")))
        assertNull(PresetIndex.pageFor("A", emptyList()))
    }

    @Test
    fun `pinned presets come before everything, and the star leads to them`() {
        assertTrue(PresetIndex.rank(PresetIndex.PINNED) < PresetIndex.rank(PresetIndex.OTHER))
        assertTrue(PresetIndex.rank(PresetIndex.OTHER) < PresetIndex.rank("A"))
        assertEquals(PresetIndex.rank(PresetIndex.OTHER), PresetIndex.rank("ア"))
        val pages = listOf(PresetIndex.PINNED, PresetIndex.PINNED, "#", "B")
        assertEquals(0, PresetIndex.pageFor(PresetIndex.PINNED, pages))
        assertEquals(2, PresetIndex.pageFor("#", pages))
        // Without pinned presets the star goes to the first one.
        assertEquals(0, PresetIndex.pageFor(PresetIndex.PINNED, listOf("A", "C")))
    }

    @Test
    fun `covers rest stacked and fly off within the cone, mirrored on the way in`() {
        val seed = 42L
        for (count in 1..5) {
            for (i in 0 until count) {
                val rest = CoverScatter.pose(i, count, 0f, seed)
                assertEquals(0f, rest.x)
                assertEquals(0f, rest.y)
                assertEquals(1f, rest.alpha)

                val gone = CoverScatter.pose(i, count, 1f, seed)
                assertTrue("goes up", gone.y < 0)
                // Angle from straight up, within half the cone either way.
                val angle = Math.toDegrees(atan2(gone.x.toDouble(), -gone.y.toDouble()))
                assertTrue("$angle within the cone", abs(angle) <= CoverScatter.CONE_DEGREES / 2 + 0.01)
                assertEquals(0f, gone.alpha, 0.001f)

                val coming = CoverScatter.pose(i, count, -0.6f, seed)
                val leaving = CoverScatter.pose(i, count, 0.6f, seed)
                assertEquals(leaving.x, coming.x, 0.0001f)
                assertEquals(-leaving.y, coming.y, 0.0001f)
            }
        }
    }

    @Test
    fun `the top cover leaves first and lands last`() {
        val top = CoverScatter.pose(0, 3, 0.2f, 1)
        val bottom = CoverScatter.pose(2, 3, 0.2f, 1)
        assertTrue(abs(top.y) > abs(bottom.y))
        assertEquals(0f, bottom.y, 0.0001f)
    }

    @Test
    fun `covers take different lanes of the cone`() {
        val directions = (0 until 4).map { CoverScatter.directionDegrees(it, 4, 7) }.sorted()
        directions.zipWithNext().forEach { (a, b) -> assertTrue(b - a > 10f) }
    }
}
