package io.github.linnnnnn42.tagtunesa.ui.screens

import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresetRowsTest {
    private fun preset(id: Long, letter: String) = PresetCard(
        id = id, name = "p$id", letter = letter, rule = emptyMap(), ruleTags = emptyList(),
        songs = emptyList(), coverSongId = null, pinned = letter == PresetIndex.PINNED,
    )

    // ☆: 1 | A: 2, 3 | C: 4
    private val rows = PresetRows.of(
        listOf(preset(1, PresetIndex.PINNED), preset(2, "A"), preset(3, "A"), preset(4, "C")),
    )

    @Test
    fun `each letter gets a heading before its presets`() {
        assertEquals(
            listOf("letter:☆", "preset:1", "letter:A", "preset:2", "preset:3", "letter:C", "preset:4"),
            rows.rows.map { it.key },
        )
        assertEquals(2, rows.headerOf("A"))
        assertNull(rows.headerOf("B"))
    }

    @Test
    fun `a preset first under its letter is shown with the heading`() {
        assertEquals(2, rows.rowOf(2))
        assertEquals(4, rows.rowOf(3))
        assertNull(rows.rowOf(99))
    }

    @Test
    fun `the preset in view is the first at or after the top row`() {
        assertEquals(1L, rows.presetAtOrAfter(0))
        assertEquals(2L, rows.presetAtOrAfter(2))
        assertEquals(4L, rows.presetAtOrAfter(5))
        assertNull(rows.presetAtOrAfter(7))
    }
}
