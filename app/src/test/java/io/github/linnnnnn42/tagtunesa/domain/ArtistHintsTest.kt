package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistHintsTest {
    /** The groups by the first name of each artist. */
    private fun groups(vararg artists: List<String>): Set<Set<String>> {
        val found = ArtistHints.groups(artists.toList())
        // In any other order they are the same.
        val names = found.map { group -> group.map { artists[it].first() }.toSet() }.toSet()
        val turned = artists.reversed()
        assertEquals(names, ArtistHints.groups(turned).map { group -> group.map { turned[it].first() }.toSet() }.toSet())
        assertEquals("nobody is in two", found.sumOf { it.size }, found.flatten().toSet().size)
        return names
    }

    private fun groupsOf(vararg names: String) = groups(*names.map { listOf(it) }.toTypedArray())

    @Test
    fun `a name with another in brackets goes with both`() {
        assertEquals(
            setOf(setOf("初音ミク", "初音未来", "初音未来 (初音ミク)"), setOf("罗大佑", "罗大佑（Lo Ta-You）")),
            groupsOf("初音ミク", "初音未来", "初音未来 (初音ミク)", "罗大佑", "罗大佑（Lo Ta-You）", "Lo Ta-You Band", "B"),
        )
        assertEquals("written in other ways", setOf(setOf("ＬＯ ta-you", "罗大佑[Lo Ta-You]")), groupsOf("ＬＯ ta-you", "罗大佑[Lo Ta-You]"))
        assertEquals("both ways round", setOf(setOf("A", "B", "A (B)", "B (A)")), groupsOf("A", "B", "A (B)", "B (A)"))
        assertEquals(emptySet<Any>(), groupsOf("A", "B", "C (D)", "()", "(A)", "A ()", ""))
    }

    @Test
    fun `a label behind several names joins nobody`() {
        assertEquals(
            setOf(setOf("上松範康", "上松範康(Elements Garden)")),
            groupsOf("上松範康(Elements Garden)", "藤田淳平（Elements Garden）", "Elements Garden", "上松範康"),
        )
        // Nor does what is only one of several behind a name.
        assertEquals(setOf(setOf("Ann", "Ann (X)", "Ann (Y)")), groupsOf("Ann", "Ann (X)", "Ann (Y)", "X", "Y"))
        assertEquals(setOf(setOf("Ann", "Ann (X)", "Ann (X) (Y)")), groupsOf("Ann", "Ann (X)", "Ann (X) (Y)", "X", "Y"))
        // Behind one artist by two of their names, it is no label.
        assertEquals(
            setOf(setOf("Ann", "X", "Ann (X)", "Anna (X)")),
            groups(listOf("Ann", "Anna"), listOf("X"), listOf("Ann (X)"), listOf("Anna (X)")),
        )
    }

    @Test
    fun `names in a chain don't make one artist of its ends`() {
        assertEquals(setOf(setOf("A", "A (B)"), setOf("B", "B (C)", "C")), groupsOf("A", "A (B)", "B", "B (C)", "C"))
        assertEquals(
            setOf(setOf("A", "A (B)"), setOf("B", "B (C)"), setOf("C", "C (D)", "D")),
            groupsOf("A", "A (B)", "B", "B (C)", "C", "C (D)", "D"),
        )
        // Not through an artist's other names either.
        assertEquals(
            setOf(setOf("A", "A (B)"), setOf("B", "Bee (C)", "C")),
            groups(listOf("A"), listOf("A (B)"), listOf("B", "Bee"), listOf("Bee (C)"), listOf("C")),
        )
        // Nor through those of the one who has the name with the brackets.
        assertEquals(
            setOf(setOf("Miku", "初音未来", "初音ミク"), setOf("Someone", "Someone (Miku)")),
            groups(listOf("Miku", "初音未来 (初音ミク)"), listOf("初音未来"), listOf("初音ミク"), listOf("Someone"), listOf("Someone (Miku)")),
        )
    }

    @Test
    fun `names that are together already are no group`() {
        assertEquals(emptySet<Any>(), groups(listOf("A", "B", "A (B)"), listOf("C")))
        assertEquals("one is left", setOf(setOf("A", "B")), groups(listOf("A", "A (B)"), listOf("B"), listOf("C")))
        assertEquals(setOf(setOf("A", "A (B)")), groups(listOf("A", "B"), listOf("A (B)"), listOf("C")))
    }

    @Test
    fun `ignored artists stay hidden until another one is with them`() {
        fun keys(vararg artists: List<String>) = artists.map { names -> names.map(TitleText::key).toSet() }
        val mark = NotSameArtists(setOf("初音ミク", "初音未来 (初音ミク)", "ＡＢＣ"))
        assertTrue(mark.covers(keys(listOf("初音ミク"), listOf("初音未来（初音ミク）"), listOf("abc"))))
        assertTrue("fewer of them", mark.covers(keys(listOf("初音ミク"), listOf("abc"))))
        assertTrue("one has another name now", mark.covers(keys(listOf("初音ミク", "Miku"), listOf("abc"))))
        val withNew = keys(listOf("初音ミク"), listOf("abc"), listOf("初音未来"))
        assertFalse(mark.covers(withNew))

        val larger = NotSameArtists(mark.names + "初音未来")
        val other = NotSameArtists(setOf("A", "B"))
        assertEquals(setOf(other, larger), NotSameArtists.add(setOf(mark, other), larger))
        assertEquals("said already", setOf(larger, other), NotSameArtists.add(setOf(larger, other), mark))
        assertEquals(setOf(other), NotSameArtists.remove(setOf(larger, other), withNew))
    }
}
