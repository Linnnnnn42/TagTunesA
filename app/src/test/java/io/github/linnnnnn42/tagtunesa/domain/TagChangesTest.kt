package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TagChangesTest {
    /** What a tag looks like at first, and after each of three taps. */
    private fun taps(count: Int): List<TagShare> {
        val share = TagShare.of(count, total = 3)
        return generateSequence(listOf<Boolean?>(null)) { listOf(TagChanges.next(share, it.single())) }
            .take(4).map { TagChanges.shown(share, it.single()) }.toList()
    }

    @Test
    fun `a tap puts a tag on all, another takes it off all, and it comes back to how it was`() {
        assertEquals(listOf(TagShare.Some, TagShare.All, TagShare.None, TagShare.Some), taps(count = 1))
        assertEquals("on none", listOf(TagShare.None, TagShare.All, TagShare.None, TagShare.All), taps(count = 0))
        assertEquals("on all", listOf(TagShare.All, TagShare.None, TagShare.All, TagShare.None), taps(count = 3))
    }

    @Test
    fun `a change that has come to mean nothing goes back to none`() {
        assertEquals(null, TagChanges.next(TagShare.All, true))
        assertEquals(null, TagChanges.next(TagShare.None, false))
    }
}
