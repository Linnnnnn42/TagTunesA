package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which songs count as copies of each other, mostly by songs of a real library. */
class DuplicatesTest {
    private fun song(
        id: Long,
        title: String,
        seconds: Double,
        album: String? = null,
        artist: String? = "平生不晚",
        artists: String? = null,
    ) = Song(
        id = id,
        uri = "content://$id",
        title = title,
        artist = artist,
        artists = artists,
        album = album,
        durationMs = (seconds * 1000).toLong(),
    )

    private fun find(vararg songs: Song): Set<Pair<DuplicateKind, Set<Long>>> =
        Duplicates.find(songs.toList(), ArtistNames.Automatic).mapTo(HashSet()) { it.kind to it.ids }

    private fun certain(vararg ids: Long) = DuplicateKind.Certain to ids.toSet()
    private fun versions(vararg ids: Long) = DuplicateKind.Versions to ids.toSet()

    @Test
    fun `the same recording on two albums is certain`() {
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "下等马", 186.9, album = "闪耀"), song(2, "下等马", 186.9, album = "下等马")),
        )
    }

    @Test
    fun `a version in brackets is another version`() {
        assertEquals(setOf(versions(1, 2)), find(song(1, "天空没有极限", 279.0), song(2, "天空没有极限 (粤)", 279.0)))
        assertEquals(setOf(versions(1, 2)), find(song(1, "离人赋", 236.0), song(2, "离人赋(DJx0.9降调版)", 235.0)))
        assertEquals(setOf(versions(1, 2)), find(song(1, "Hello", 200.0), song(2, "Hello [Some Words]", 200.0)))
    }

    @Test
    fun `a version without brackets is another version`() {
        assertEquals(setOf(versions(1, 2)), find(song(1, "离人赋", 236.0), song(2, "离人赋 DJ版", 235.0)))
        assertEquals(setOf(versions(1, 2)), find(song(1, "Hello", 200.0), song(2, "Hello - Live at Home", 201.0)))
        assertEquals(setOf(versions(1, 2)), find(song(1, "Hello", 200.0), song(2, "Hello Instrumental", 200.0)))
    }

    @Test
    fun `an album can tell versions apart`() {
        assertEquals(
            setOf(versions(1, 2)),
            find(song(1, "晚风心里吹", 187.3, album = "晚风心里吹(DJ版)"), song(2, "晚风心里吹", 186.7, album = "晚风心里吹")),
        )
        // A version this app has no word for.
        assertEquals(
            setOf(versions(1, 2)),
            find(song(1, "晚风心里吹", 187.0, album = "晚风心里吹(烟嗓版)"), song(2, "晚风心里吹", 187.0, album = "晚风心里吹")),
        )
        // The edition of an album says nothing about its songs, nor does a word within a word.
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "晚风", 187.0, album = "晚风 (豪华版)"), song(2, "晚风", 187.0, album = "Alive Oliver")),
        )
        // Both are the same version, wherever that stands.
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "晚风 (Live)", 187.0, album = "晚风"), song(2, "晚风（LIVE）", 187.0, album = "2020 演唱会 Live")),
        )
    }

    @Test
    fun `a group of versions holds the certain one`() {
        assertEquals(
            setOf(certain(2, 3), versions(1, 2, 3)),
            find(
                song(1, "晚风心里吹", 187.3, album = "晚风心里吹(DJ版)"),
                song(2, "晚风心里吹", 186.7, album = "晚风心里吹"),
                song(3, "晚风心里吹", 186.7, album = "合集"),
            ),
        )
    }

    @Test
    fun `songs of different lengths stay apart`() {
        assertEquals(emptySet<Any>(), find(song(1, "传说", 248.0), song(2, "传说", 192.0)))
        assertEquals(
            setOf(certain(1, 3), certain(2, 4)),
            find(song(1, "传说", 248.0), song(2, "传说", 192.0), song(3, "传说", 248.0), song(4, "传说", 192.0)),
        )
        // Small gaps don't add up: 1 and 3 are 3 s apart.
        assertEquals(setOf(certain(1, 2)), find(song(1, "传说", 190.0), song(2, "传说", 191.5), song(3, "传说", 193.0)))
        assertEquals(setOf(certain(1, 2)), find(song(1, "传说", 190.0), song(2, "传说", 192.0)))
        assertEquals("unknown lengths", emptySet<Any>(), find(song(1, "传说", 0.0), song(2, "传说", 0.0)))
    }

    @Test
    fun `one artist in common is enough, but there must be one`() {
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "屋顶", 319.0, artist = "周杰伦"), song(2, "屋顶", 319.0, artist = "周杰伦/温岚", artists = "周杰伦 / 温岚")),
        )
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "屋顶", 319.0, artist = "周杰伦"), song(2, "屋顶", 319.0, artist = "周杰伦, 温岚")),
        )
        assertEquals(emptySet<Any>(), find(song(1, "屋顶", 319.0, artist = "周杰伦"), song(2, "屋顶", 319.0, artist = "温岚")))
        assertEquals(emptySet<Any>(), find(song(1, "屋顶", 319.0, artist = null), song(2, "屋顶", 319.0, artist = null)))
        for (unknown in listOf("<unknown>", "Unknown Artist", "未知艺术家", " ")) {
            assertEquals(unknown, emptySet<Any>(), find(song(1, "屋顶", 319.0, artist = unknown), song(2, "屋顶", 319.0, artist = unknown)))
        }
    }

    @Test
    fun `an artist is the same however its ampersand is written`() {
        fun areCopies(a: String, b: String) = find(song(1, "t", 200.0, artist = a), song(2, "t", 200.0, artist = b)).isNotEmpty()
        assertTrue(areCopies("Rihanna&Calvin Harris", "Rihanna/Calvin Harris"))
        assertTrue(areCopies("Rihanna&Calvin Harris", "Calvin Harris"))
        for (other in listOf("Simon&Garfunkel", "Simon/Garfunkel", "simon ＆ garfunkel", "Simon&Garfunkel&Sting")) {
            assertTrue(other, areCopies("Simon & Garfunkel", other))
            assertTrue(other, areCopies(other, "Simon & Garfunkel"))
        }
        assertTrue(areCopies("Gson & Abley&Amasi", "Gson & Abley & Amasi"))
        assertFalse(areCopies("Simon & Garfunkel", "Simon"))
        assertFalse(areCopies("Simon & Garfunkel", "Simon/Sting"))
    }

    @Test
    fun `case, width, spaces and punctuation don't matter`() {
        assertEquals(
            setOf(certain(1, 2)),
            find(song(1, "Ｈｅｌｌｏ，World！", 200.0, artist = "ABC"), song(2, "hello world", 200.0, artist = "abc")),
        )
        assertEquals(setOf(certain(1, 2)), find(song(1, "A x", 200.0), song(2, "A (X)", 200.0)))
        assertEquals("C and C# are two keys", emptySet<Any>(), find(song(1, "Prelude in C", 200.0), song(2, "Prelude in C#", 200.0)))
        assertEquals("nothing but punctuation", emptySet<Any>(), find(song(1, "???", 200.0), song(2, "...", 200.0)))
    }

    @Test
    fun `a title keeps what it is made of`() {
        assertEquals("离人赋", SongVersions.baseTitle("离人赋(DJx0.9降调版)"))
        assertEquals("离人赋", SongVersions.baseTitle("【平生不晚】离人赋 (DJ[抖音]版)"))
        assertEquals("live", SongVersions.baseTitle("Live"))
        assertEquals("粤语版", SongVersions.baseTitle("（粤语版）"))
        assertEquals("liveforever", SongVersions.baseTitle("Live Forever"))
        assertEquals("abtitle", SongVersions.baseTitle("A - B Title - Live"))
        assertEquals("1+1", SongVersions.baseTitle("1+1"))
        assertEquals("晚风心里吹", SongVersions.baseTitle("晚风心里吹 DJ 0.9x 降调版"))
        assertEquals("晚风心里吹", SongVersions.baseTitle("晚风心里吹 粤语 DJ版本"))
        assertEquals("hello", SongVersions.baseTitle("Hello Live Acoustic Version"))
        assertEquals("hello", SongVersions.baseTitle("Hello Karaoke Versions"))
        assertEquals("hellolivefromhere", SongVersions.baseTitle("Hello Live from here Remix"))
        assertEquals("djgotus", SongVersions.baseTitle("DJ Got Us"))
    }

    @Test
    fun `a title full of version words is quick`() {
        val started = System.nanoTime()
        assertEquals("djsong", SongVersions.baseTitle("DJ Song " + "dj ".repeat(200)))
        assertEquals("a" + "dj".repeat(200) + "song", SongVersions.baseTitle("A " + "dj ".repeat(200) + "Song"))
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000)
    }

    @Test
    fun `an album of versions tells its songs apart`() {
        val words = listOf(
            "Instrumentals", "Instrumental", "Remixes", "Re-mixes", "Remix", "Mixes", "Demos", "Covers", "Acoustics",
            "Karaoke Versions", "Acapella", "Acappella", "A Cappella", "Acapellas", "Off-Vocal", "Off Vocals", "Off Vocal",
            "Backing Tracks", "卡拉OK",
        )
        for (word in words) {
            val pair = arrayOf(song(1, "Song", 200.0, album = "Album"), song(2, "Song", 200.0, album = "Album ($word)"))
            assertEquals(word, setOf(versions(1, 2)), find(*pair))
            assertEquals("$word, without brackets", "song", SongVersions.baseTitle("Song $word"))
        }
        // Words that only hold one of them, or that say something else.
        for (word in listOf("Discovers", "Discover", "Remixer", "Remixers", "Mixer", "Demosthenes", "Democracy", "Covered", "Instant", "デート・ア・ライブ", "Concert")) {
            val pair = arrayOf(song(1, "Song", 200.0, album = "Album"), song(2, "Song", 200.0, album = "Album $word"))
            assertEquals(word, setOf(certain(1, 2)), find(*pair))
        }
    }

    @Test
    fun `a big library is quick`() {
        val songs = (1L..5_000L).map { song(it, "歌曲 ${it / 2}", 200.0, album = "专辑 (典藏版)") } +
            (5_001L..5_500L).map { song(it, "Intro", 10.0 + it % 200, artist = "artist ${it % 50}") }
        val started = System.nanoTime()
        assertTrue(Duplicates.find(songs, ArtistNames.Automatic).size >= 2_499)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 5_000)
    }

    // --- Choosing

    private fun file(id: Long, name: String, kbps: Long, tags: Int = 0, plays: Int = 0, added: Long = 1) = SongCopy(
        Song(id = id, uri = "", title = "t", filename = name, durationMs = 200_000, size = kbps * 200_000 / 8, dateAdded = added),
        tags,
        plays,
    )

    private fun recommend(vararg copies: SongCopy) = DuplicateRanking.recommend(copies.toList())

    @Test
    fun `better quality first, then tags, then plays`() {
        val mp3 = file(1, "a.mp3", 320, tags = 5, plays = 90)
        val flac = file(2, "a.FLAC", 900)
        assertEquals(Recommendation(2, listOf(KeepReason.Lossless)), recommend(mp3, flac))
        assertEquals(Recommendation(1, listOf(KeepReason.Bitrate)), recommend(mp3, file(3, "a.mp3", 128, tags = 9)))
        // A bigger cover isn't a better bitrate.
        assertEquals(Recommendation(1, listOf(KeepReason.Tags)), recommend(mp3, file(3, "a.mp3", 340, tags = 4)))
        assertEquals(Recommendation(1, listOf(KeepReason.Plays)), recommend(mp3, file(3, "a.mp3", 320, tags = 5)))
        assertEquals(Recommendation(3, listOf(KeepReason.Oldest)), recommend(file(3, "a.mp3", 320), file(1, "a.mp3", 320, added = 2)))
        assertEquals(Recommendation(1, emptyList()), recommend(file(3, "a.mp3", 320), file(1, "a.mp3", 320)))
        assertEquals(
            Recommendation(4, listOf(KeepReason.Lossless, KeepReason.Tags)),
            recommend(mp3, flac, file(4, "a.wav", 930, tags = 1)),
        )
        // M4A holds either.
        assertTrue(DuplicateRanking.isLossless(file(1, "a.m4a", 850).song))
        assertFalse(DuplicateRanking.isLossless(file(1, "a.m4a", 256).song))
        assertEquals(listOf(2L, 1L, 3L), DuplicateRanking.ranked(listOf(file(3, "a.mp3", 128), mp3, flac)).map { it.song.id })
    }

    private fun rated(kind: DuplicateKind, vararg copies: SongCopy) =
        RatedGroup(DuplicateGroup(kind, copies.map { it.song }), copies.toList(), DuplicateRanking.recommend(copies.toList()))

    private val one = file(1, "a.mp3", 320)
    private val two = file(2, "a.flac", 900)
    private val three = file(3, "a.mp3", 128)
    private val dj = file(4, "a.flac", 1000)
    private val groups = listOf(
        rated(DuplicateKind.Certain, one, two, three),
        rated(DuplicateKind.Versions, one, two, three, dj),
    )

    @Test
    fun `at least one song of each group stays`() {
        assertTrue(DuplicateTicks.canTick(1, setOf(3), groups))
        assertFalse("the last of its certain group", DuplicateTicks.canTick(1, setOf(2, 3), groups))
        assertTrue(DuplicateTicks.canTick(4, setOf(2, 3), groups))
        assertFalse("in no group", DuplicateTicks.canTick(9, emptySet(), groups))

        assertEquals(setOf(1L, 3L), DuplicateTicks.extras(emptySet(), groups))
        assertEquals("the recommended one isn't left ticked", setOf(1L, 3L, 4L), DuplicateTicks.extras(setOf(2, 4), groups))

        // The library changed: 9 is gone, and so is what kept a group from being ticked whole.
        assertEquals(setOf(1L, 3L), DuplicateTicks.valid(setOf(1, 2, 3, 9), groups))
    }

    @Test
    fun `tags go to the certain group first, to the best that stays`() {
        val removals = DuplicateTicks.removals(setOf(2, 4), groups).associate { it.songId to it.keepers }
        assertEquals(listOf(1L, 3L), removals[2])
        assertEquals(listOf(1L, 3L), removals[4])
        assertEquals(listOf(2L, 3L, 4L), DuplicateTicks.removals(setOf(1), groups).single().keepers)
        // Even when asked for everything, someone is left to take over.
        val all = DuplicateTicks.removals(setOf(1, 2, 3, 4), groups)
        assertTrue(all.all { it.keepers.isNotEmpty() && it.keepers.none { id -> all.any { other -> other.songId == id } } })
    }

    @Test
    fun `not a duplicate, until another copy comes`() {
        fun group(kind: DuplicateKind, vararg ids: Long) = DuplicateGroup(kind, ids.map { song(it, "t", 1.0) })
        val pair = group(DuplicateKind.Certain, 1, 2)
        val more = group(DuplicateKind.Certain, 1, 2, 3)
        val others = group(DuplicateKind.Versions, 1, 2, 4)
        fun hidden(marks: Set<NotDuplicates>, group: DuplicateGroup) = marks.any { it.covers(group) }

        var marks = NotDuplicates.add(emptySet(), pair)
        assertTrue(hidden(marks, pair))
        assertFalse("a new copy", hidden(marks, more))
        assertFalse(hidden(marks, others))

        marks = NotDuplicates.add(NotDuplicates.add(marks, others), more)
        assertEquals("the bigger group takes the smaller one's place", 2, marks.size)
        assertTrue("a copy left", hidden(marks, pair))
        assertEquals(marks, marks.mapNotNull { NotDuplicates.decode(it.encode()) }.toSet())

        marks = NotDuplicates.remove(marks, pair)
        assertFalse(hidden(marks, pair) || hidden(marks, more))
        assertTrue("only its own kind comes back", hidden(marks, others))
        assertEquals(null, NotDuplicates.decode("nonsense"))
        assertEquals(null, NotDuplicates.decode("certain:"))
    }
}
