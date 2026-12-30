package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the user says of how a name is split, mostly on tags of a real library. */
class ArtistNamesTest {
    private val auto = ArtistNames.Automatic

    /** With [text] split into the [artists], as a user does it: by its separators. */
    private fun ArtistNames.said(text: String, vararg artists: String): ArtistNames {
        val line = read(text)
        val all = (0 until (1 shl line.cuts.size)).map { bits -> line.cuts.indices.map { bits shr it and 1 == 1 } }
        val names = all.map { with(text, it) }.first { it.split(text) == artists.toList() }
        return names
    }

    private fun one(name: String) = auto.said(name, name)
    private fun ArtistNames.assertSplit(text: String, vararg artists: String) = assertEquals(text, artists.toList(), split(text))

    @Test
    fun `names that are one`() {
        auto.assertSplit("VISUAL ARTS / Key", "VISUAL ARTS", "Key")
        one("VISUAL ARTS / Key").assertSplit("VISUAL ARTS / Key", "VISUAL ARTS / Key")
        auto.assertSplit("接个吻，开一枪", "接个吻", "开一枪")
        one("接个吻，开一枪").assertSplit("接个吻，开一枪", "接个吻，开一枪")
        for (name in listOf("Simon & Garfunkel", "Smith & Thell", "Selena Gomez & The Scene", "Cookie & Choco", "G&G")) {
            auto.assertSplit(name, name)
            val names = one(name)
            names.assertSplit(name, name)
            assertEquals("the user's word that it is right", listOf(ArtistSplit(name, listOf(name))), names.splits)
        }
    }

    @Test
    fun `names that are several`() {
        for ((text, artists) in mapOf(
            "Lo Ta-You & Ram Chiang" to listOf("Lo Ta-You", "Ram Chiang"),
            "György Széll, The Cleveland Orchestra" to listOf("György Széll", "The Cleveland Orchestra"),
            "Audinity, The Sofia Session Orchestra" to listOf("Audinity", "The Sofia Session Orchestra"),
        )) {
            auto.assertSplit(text, text)
            auto.said(text, *artists.toTypedArray()).assertSplit(text, *artists.toTypedArray())
        }
        val long = "Tangerine Dream, Woody Jackson, The Alchemist, Oh No, DJ Shadow"
        auto.assertSplit(long, "Tangerine Dream", "Woody Jackson, The Alchemist", "Oh No", "DJ Shadow")
        val names = auto.said(long, "Tangerine Dream", "Woody Jackson", "The Alchemist", "Oh No", "DJ Shadow")
        assertEquals(listOf(ArtistSplit("Woody Jackson, The Alchemist", listOf("Woody Jackson", "The Alchemist"))), names.splits)
    }

    @Test
    fun `mixed ones are kept by the name in doubt`() {
        fun assertKept(text: String, before: List<String>, after: List<String>, name: String, vararg artists: String) {
            auto.assertSplit(text, *before.toTypedArray())
            val names = auto.said(text, *after.toTypedArray())
            names.assertSplit(text, *after.toTypedArray())
            assertEquals(listOf(ArtistSplit(name, artists.toList())), names.splits)
        }
        assertKept(
            "William Black&Rico & Miella", listOf("William Black", "Rico & Miella"), listOf("William Black", "Rico", "Miella"),
            "Rico & Miella", "Rico", "Miella",
        )
        assertKept(
            "Stendahl&Blood Groove & Kikis", listOf("Stendahl", "Blood Groove & Kikis"), listOf("Stendahl", "Blood Groove", "Kikis"),
            "Blood Groove & Kikis", "Blood Groove", "Kikis",
        )
        assertKept("Gson & Abley&Amasi", listOf("Gson & Abley", "Amasi"), listOf("Gson", "Abley", "Amasi"), "Gson & Abley", "Gson", "Abley")
        assertKept("M&K&齐奕同", listOf("M&K", "齐奕同"), listOf("M", "K", "齐奕同"), "M&K", "M", "K")
        // Nothing to say of what is right without doubt.
        assertEquals(auto, auto.said("Wisp X&DJ OKAWARI", "Wisp X", "DJ OKAWARI"))
        assertKept("Lia&VISUAL ARTS / Key", listOf("Lia", "VISUAL ARTS", "Key"), listOf("Lia", "VISUAL ARTS / Key"), "VISUAL ARTS / Key", "VISUAL ARTS / Key")
    }

    @Test
    fun `a name counts in longer tags too`() {
        val key = one("VISUAL ARTS / Key")
        key.assertSplit("Lia&VISUAL ARTS / Key", "Lia", "VISUAL ARTS / Key")
        key.assertSplit("水月陵&VISUAL ARTS / Key", "水月陵", "VISUAL ARTS / Key")
        key.assertSplit("VISUAL ARTS / Key/Lia, 水月陵", "VISUAL ARTS / Key", "Lia", "水月陵")
        key.assertSplit("Lia (feat. VISUAL ARTS / Key)", "Lia", "VISUAL ARTS / Key")
        key.assertSplit(" visual arts / KEY ", "visual arts / KEY")
        one("接个吻，开一枪").assertSplit("接个吻，开一枪&CLARE", "接个吻，开一枪", "CLARE")
        val two = auto.said("Lo Ta-You & Ram Chiang", "Lo Ta-You", "Ram Chiang")
        two.assertSplit("lo ta-you & ram chiang", "lo ta-you", "ram chiang")
        two.assertSplit("伍佰/Lo Ta-You & Ram Chiang&Sting", "伍佰", "Lo Ta-You", "Ram Chiang", "Sting")
        // What is around it are others, even where the rules alone wouldn't tell; the rest is told as ever.
        two.assertSplit("Lo Ta-You & Ram Chiang & Simon & Garfunkel", "Lo Ta-You", "Ram Chiang", "Simon & Garfunkel")
        one("Simon & Garfunkel").assertSplit("Rihanna, Simon & Garfunkel", "Rihanna", "Simon & Garfunkel")
    }

    @Test
    fun `a name only counts between separators`() {
        val key = one("VISUAL ARTS / Key")
        key.assertSplit("VISUAL ARTS / Keys", "VISUAL ARTS", "Keys")
        key.assertSplit("My VISUAL ARTS / Key", "My VISUAL ARTS", "Key")
        key.assertSplit("VISUAL ARTS / Key Sounds&Lia", "VISUAL ARTS", "Key Sounds", "Lia")
        key.assertSplit("Key", "Key")
        val two = auto.said("Rico & Miella", "Rico", "Miella")
        two.assertSplit("Puerto Rico & Miella", "Puerto Rico & Miella")
        two.assertSplit("Rico & Miellas", "Rico & Miellas")
        // It is found where it does count, too.
        two.assertSplit("Puerto Rico & Miella/Rico & Miella", "Puerto Rico & Miella", "Rico", "Miella")
    }

    @Test
    fun `of names that overlap the longer one counts, then the first`() {
        fun split(name: String, vararg artists: String) = ArtistSplit(name, artists.toList())
        val both = listOf(split("A & B", "A", "B"), split("A & B & C", "A & B & C"))
        for (splits in listOf(both, both.reversed())) {
            val names = ArtistNames(splits)
            names.assertSplit("A & B & C", "A & B & C")
            names.assertSplit("A & B", "A", "B")
            names.assertSplit("A & B/A & B & C", "A", "B", "A & B & C")
        }
        val chain = listOf(split("B & C", "B & C"), split("A & B", "A & B"))
        for (splits in listOf(chain, chain.reversed())) ArtistNames(splits).assertSplit("A & B & C", "A & B", "C")
        // The last word on a name counts, whatever its case.
        ArtistNames(listOf(split("A & B", "A", "B"), split("a & b", "a & b"))).assertSplit("A & B", "A & B")
        // What makes no sense is left out.
        assertEquals(auto, ArtistNames(listOf(split("A & B", "C"), split("A & B"), split("A", "A"), split("A & B", ""))))
    }

    @Test
    fun `any way to split a tag can be set, and changed again`() {
        val tags = listOf(
            "William Black&Rico & Miella", "Lia / VISUAL ARTS / Key", "A (feat. B & C) / D", "A/B/C, D", "Rihanna, Drake & Calvin Harris",
            "接个吻，开一枪&CLARE", "A,, B, /", " / A & 周 & B", "AC/DC/Queen",
        )
        val before = listOf(auto, one("VISUAL ARTS / Key"), one("Rico & Miella"), ArtistNames(listOf(ArtistSplit("A & 周", listOf("A & 周")))))
        for (text in tags) {
            val count = auto.read(text).cuts.size
            val ways = (0 until (1 shl count)).map { bits -> List(count) { bits shr it and 1 == 1 } }
            for (start in before) for (first in ways) {
                val once = start.with(text, first)
                assertEquals("$text $first", first, once.read(text).cuts)
                for (second in ways) assertEquals("$text $first $second", second, once.with(text, second).read(text).cuts)
                assertEquals("$text back", auto.read(text), once.without(text).read(text))
            }
        }
    }

    @Test
    fun `a name is the same in the tags it was said of, whichever came first`() {
        val key = ArtistSplit("VISUAL ARTS / Key", listOf("VISUAL ARTS / Key"))
        val lia = auto.said("Lia / VISUAL ARTS / Key", "Lia", "VISUAL ARTS / Key")
        assertEquals("nothing to say of what is next to it", listOf(key), lia.splits)
        assertFalse(lia.isDoubtful("Lia / VISUAL ARTS / Key"))
        assertEquals(auto, lia.without("VISUAL ARTS / Key"))
        val two = lia.said("VISUAL ARTS / Key", "VISUAL ARTS", "Key")
        two.assertSplit("Lia / VISUAL ARTS / Key", "Lia", "VISUAL ARTS", "Key")
        assertEquals(listOf(key), two.said("VISUAL ARTS / Key", "VISUAL ARTS / Key").splits)

        for ((long, name) in listOf(
            "Rihanna / Drake / M&K" to "M&K", "Rihanna / Simon & Garfunkel" to "Simon & Garfunkel", "Rihanna, Simon & Garfunkel" to "Simon & Garfunkel",
        )) {
            val (first, last) = name.split("&").map { it.trim() }
            val others = long.removeSuffix(name).trim(' ', '/', ',').split(" / ").toTypedArray()
            // The long one first, then the short one, and the other way round.
            for (start in listOf(auto.said(long, *others, name), one(name).said(long, *others, name))) {
                start.assertSplit(long, *others, name)
                assertFalse(start.isDoubtful(long))
                val split = start.said(name, first, last)
                split.assertSplit(long, *others, first, last)
                split.assertSplit(name, first, last)
                split.said(name, name).assertSplit(long, *others, name)
                val back = split.without(name)
                assertEquals(auto.split(name), back.split(name))
                assertEquals("$long back", others.toList() + name, back.said(name, name).split(long))
            }
        }
    }

    @Test
    fun `what only confirms the rules never counts against another name`() {
        val confirmed = auto.said("Rihanna / Drake / Sting", "Rihanna", "Drake", "Sting")
        assertEquals(listOf(ArtistSplit("Rihanna / Drake / Sting", listOf("Rihanna", "Drake", "Sting"))), confirmed.splits)
        assertFalse(confirmed.isDoubtful("Rihanna / Drake / Sting"))
        for (name in listOf("Rihanna / Drake", "Drake / Sting")) {
            val names = confirmed.said(name, name)
            assertEquals(2, names.split("Rihanna / Drake / Sting").size)
            assertTrue(name in names.split("Rihanna / Drake / Sting"))
            assertEquals(listOf("Rihanna", "Drake", "Sting"), names.without(name).split("Rihanna / Drake / Sting"))
        }
        // Not even next to it.
        confirmed.assertSplit("Rihanna / Drake / Sting & The Police", "Rihanna", "Drake", "Sting & The Police")
        // The app joined them, so there is nothing to confirm.
        assertEquals(auto, auto.with("Rihanna / Drake", listOf(true), joined = true))
        assertEquals(
            listOf(ArtistSplit("VISUAL ARTS / Key", listOf("VISUAL ARTS / Key"))),
            auto.with("Rihanna / Drake / VISUAL ARTS / Key", listOf(true, true, false), joined = true).splits,
        )
    }

    @Test
    fun `a longer name that is one stays so`() {
        val names = auto.said("A & B & C", "A & B & C").said("A & B", "A", "B")
        names.assertSplit("A & B & C", "A & B & C")
        names.without("A & B").assertSplit("A & B & C", "A & B & C")
        // Where the shorter one stands by itself in it, that part changes.
        val several = auto.said("A & B & C", "A", "B & C").said("B & C", "B", "C")
        several.assertSplit("A & B & C", "A", "B", "C")
        several.without("B & C").assertSplit("A & B & C", "A", "B & C")
    }

    @Test
    fun `artists are told by their place, not by their letters`() {
        val names = ArtistNames(listOf(ArtistSplit("Rihanna featuring F featuring F", listOf("Rihanna", "F featuring F"))))
        assertEquals(listOf(true, false), names.read("Rihanna featuring F featuring F").cuts)
        auto.said("Lia) & (Key)", "Lia", "(Key)").assertSplit("Lia) & (Key)", "Lia", "(Key)")
        // Two for a name that is found as the same: the last one counts.
        val same = ArtistNames(listOf(ArtistSplit("İ & B", listOf("İ", "B")), ArtistSplit("i & b", listOf("i & b"))))
        assertEquals(1, same.splits.size)
        same.assertSplit("İ & B", "İ & B")
    }

    @Test
    fun `separators next to each other are one`() {
        for (text in listOf("A,, The B", "A/, The B")) auto.assertSplit(text, "A", "The B")
    }

    @Test
    fun `back to automatic`() {
        val names = one("VISUAL ARTS / Key").said("Lo Ta-You & Ram Chiang", "Lo Ta-You", "Ram Chiang")
        assertEquals(2, names.splits.size)
        val left = names.without("Lia&VISUAL ARTS / Key")
        left.assertSplit("VISUAL ARTS / Key", "VISUAL ARTS", "Key")
        left.assertSplit("Lo Ta-You & Ram Chiang", "Lo Ta-You", "Ram Chiang")
        assertEquals(auto, left.without("Lo Ta-You & Ram Chiang"))
        assertEquals(left, left.without("Rihanna"))
        // Said to be as the rules have it without doubt, nothing is kept either.
        assertEquals(auto, one("接个吻，开一枪").said("接个吻，开一枪", "接个吻", "开一枪"))
    }

    @Test
    fun `a tag is shown by its parts and separators`() {
        val line = auto.read("Drake (feat. Rihanna, 伍佰 & China Blue) / M&K")
        assertEquals(listOf("Drake", "Rihanna", "伍佰", "China Blue", "M", "K"), line.parts)
        assertEquals(listOf("feat.", ",", "&", "/", "&"), line.separators)
        assertEquals(listOf(true, true, true, true, false), line.cuts)
        assertEquals(ArtistLine(listOf("Taylor Swift"), emptyList(), emptyList()), auto.read("Taylor Swift"))
        assertEquals(listOf("&TEAM"), auto.read("&TEAM").parts)
    }

    private fun song(id: Long, artist: String?, artists: String? = null, title: String = "t") =
        Song(id = id, uri = "", title = title, artist = artist, artists = artists, durationMs = 200_000)

    @Test
    fun `only doubtful tags are listed, until the user has said something`() {
        val doubtful = listOf(
            "Simon & Garfunkel", "Smith & Thell", "Selena Gomez & The Scene", "Cookie & Choco", "G&G", "VISUAL ARTS / Key",
            "Lo Ta-You & Ram Chiang", "György Széll, The Cleveland Orchestra", "Audinity, The Sofia Session Orchestra",
            "Tangerine Dream, Woody Jackson, The Alchemist, Oh No, DJ Shadow",
            "William Black&Rico & Miella", "Stendahl&Blood Groove & Kikis", "Gson & Abley&Amasi", "M&K&齐奕同", "Lia&VISUAL ARTS / Key", "AC/DC",
        )
        val sure = listOf(
            "Wisp X&DJ OKAWARI", "接个吻，开一枪", "周杰伦/费玉清", "周杰伦 / Lia", "Rihanna/Drake", "伍佰 & China Blue", "Rihanna, Drake", "Rihanna feat. Drake",
            "Taylor Swift", "&TEAM", "10,000 Maniacs",
        )
        val songs = (doubtful + sure).mapIndexed { i, artist -> song(i.toLong(), artist) } + song(100, null) +
            song(101, "Rihanna", artists = "Rihanna / Drake") + song(102, "G&G")
        val tags = ArtistTags.of(songs)
        val overview = tags.overview(auto)
        assertEquals(doubtful.toSet(), overview.doubtful.mapTo(HashSet()) { it.text })
        assertEquals(ArtistTag("G&G", listOf("G&G"), 2), overview.doubtful.first())
        assertEquals(emptyList<ArtistTag>(), overview.said)

        val names = one("VISUAL ARTS / Key").said("G&G", "G&G").said("Not here & Nor there", "Not here", "Nor there")
        val after = tags.overview(names)
        assertEquals(doubtful.toSet() - setOf("G&G", "VISUAL ARTS / Key", "Lia&VISUAL ARTS / Key"), after.doubtful.mapTo(HashSet()) { it.text })
        assertEquals(
            listOf(
                ArtistTag("G&G", listOf("G&G"), 2),
                ArtistTag("VISUAL ARTS / Key", listOf("VISUAL ARTS / Key"), 2),
                ArtistTag("Not here & Nor there", listOf("Not here", "Nor there"), 0),
            ),
            after.said,
        )
        assertEquals(listOf(ArtistTag("接个吻，开一枪", listOf("接个吻", "开一枪"), 1)), tags.find("开一枪", names))
        assertEquals(setOf("VISUAL ARTS / Key", "Lia&VISUAL ARTS / Key"), tags.find("visual", names).mapTo(HashSet()) { it.text })
        assertTrue(names.isDoubtful("Rico & Miella/G&G"))
        assertFalse(auto.isDoubtful("Rihanna / Drake", joined = true))
    }

    @Test
    fun `search, duplicates and matching go by the user's word`() {
        val key = one("VISUAL ARTS / Key")
        val songs = listOf(song(1, "Lia&VISUAL ARTS / Key"), song(2, "Key"))
        fun found(name: String, names: ArtistNames) =
            SongSearch.filter(songs, SongSearch.quoted(name), setOf(SearchField.Artist), ShownArtists(names)).map { it.id }
        assertEquals(listOf(1L, 2L), found("Key", auto))
        assertEquals(listOf(2L), found("Key", key))
        assertEquals(emptyList<Long>(), found("VISUAL ARTS / Key", auto))
        assertEquals(listOf(1L), found("visual arts / key", key))

        fun duplicates(names: ArtistNames, vararg artists: String) =
            Duplicates.find(artists.mapIndexed { i, it -> song(i.toLong(), it) }, ShownArtists(names)).isNotEmpty()
        assertTrue(duplicates(auto, "Lia&VISUAL ARTS / Key", "Key"))
        assertFalse(duplicates(key, "Lia&VISUAL ARTS / Key", "Key"))
        assertTrue(duplicates(key, "Lia&VISUAL ARTS / Key", "VISUAL ARTS / Key"))
        assertTrue("written as several", duplicates(key, "VISUAL ARTS / Key", "Key;VISUAL ARTS"))
        assertFalse(duplicates(auto, "Lo Ta-You & Ram Chiang", "Ram Chiang"))
        assertTrue(duplicates(auto.said("Lo Ta-You & Ram Chiang", "Lo Ta-You", "Ram Chiang"), "Lo Ta-You & Ram Chiang", "Ram Chiang"))

        fun facts(artist: String, title: String = "Song") = SongFacts(title, artist, null, 200_000)
        fun likeness(names: ArtistNames, a: String, b: String) = SongCandidates.rank(facts(a), listOf(facts(b)), names) { it }.single().second
        assertEquals(Likeness.Certain, likeness(auto, "VISUAL ARTS / Key", "Key"))
        assertEquals(Likeness.Possible, likeness(key, "VISUAL ARTS / Key", "Key"))
        assertEquals("written without spaces", Likeness.Certain, likeness(key, "VISUAL ARTS / Key", "VISUAL ARTS/Key"))
        assertEquals("Song 接个吻", SongCandidates.words(facts("接个吻，开一枪"), auto))
        assertEquals("Song 接个吻，开一枪", SongCandidates.words(facts("接个吻，开一枪"), one("接个吻，开一枪")))
        assertEquals(listOf("Lia", "VISUAL ARTS / Key"), key.of(songs[0]))
    }

    @Test
    fun `the artists shown are links to those the song has`() {
        // What is shown has the first value only, or all with something else between them.
        val key = one("VISUAL ARTS / Key")
        fun links(names: ArtistNames, shown: String?) = names.links(song(1, shown, artists = "VISUAL ARTS / Key"))
        assertEquals(listOf("VISUAL ARTS" to 0..10), links(auto, "VISUAL ARTS"))
        assertEquals(listOf("VISUAL ARTS" to 0..10, "Key" to 12..14), links(auto, "VISUAL ARTS;Key"))
        assertEquals(listOf("VISUAL ARTS / Key" to 0..16), links(key, "VISUAL ARTS / Key"))
        assertEquals(listOf("VISUAL ARTS / Key" to 0..10), links(key, "VISUAL ARTS"))
        assertEquals(listOf("VISUAL ARTS / Key" to 0..10, "VISUAL ARTS / Key" to 12..14), links(key, "VISUAL ARTS;Key"))
        assertEquals("none of the song's", listOf("Lia" to 0..2), links(key, "Lia"))
        assertEquals(emptyList<Pair<String, IntRange>>(), links(key, null))
    }

    @Test
    fun `a large library is gone through quickly`() {
        val songs = List(5_000) { i ->
            song(i.toLong(), listOf("Artist $i", "Artist $i&Other ${i % 90}", "歌手$i/歌手${i % 70}", "Band $i & The $i", "A $i, B $i feat. C")[i % 5])
        }
        val names = (0 until 60).fold(auto) { names, i -> names.said("Band ${5 * i + 3} & The ${5 * i + 3}", "Band ${5 * i + 3}", "The ${5 * i + 3}") }
        assertEquals(60, names.splits.size)
        fun ms(work: () -> Unit) = List(5) { System.nanoTime().also { work() }.let { (System.nanoTime() - it) / 1e6 } }.min()
        val plain = ms { songs.forEach { auto.of(it) } }
        val said = ms { songs.forEach { names.of(it) } }
        println("5000 songs: $plain ms by the rules, $said ms with 60 names, ${ms { ArtistTags.of(songs).overview(names) }} ms for the page")
        assertTrue("$said ms", said < 1_000)
    }
}
