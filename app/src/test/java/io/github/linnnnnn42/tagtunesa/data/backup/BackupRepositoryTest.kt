package io.github.linnnnnn42.tagtunesa.data.backup

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.data.PresetRepository
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptTemplates
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.ImportedSong
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.Preset
import io.github.linnnnnn42.tagtunesa.data.db.PresetTag
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.idOf
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistLinks
import io.github.linnnnnn42.tagtunesa.data.playlist.plainLink
import io.github.linnnnnn42.tagtunesa.data.library.WaitingSongs
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.putNamesUnder
import io.github.linnnnnn42.tagtunesa.data.toArtists
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ArtistSplit
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Own
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Placed
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.Rejected
import io.github.linnnnnn42.tagtunesa.domain.ImportedState.TakenOff
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenMusicChoice
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.choice
import io.github.linnnnnn42.tagtunesa.plugins.PluginAnswers
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Backups go through the file each time: from one database ("the old phone") into another. */
@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {
    private class FakePhone : BackupPhone {
        override var internalRoot = "/storage/emulated/0"
        var cards = setOf("1234-ABCD")
        var sounds = mapOf("content://sound/1" to "Bell")
        override fun cards() = cards
        override fun hasSound(uri: String, name: String?) = sounds[uri] == name
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val phone = FakePhone()
    private val settings = SettingsRepository(context)
    private val databases = ArrayList<AppDatabase>()
    private val old = database()
    private val new = database()

    private val data = setOf(BackupSection.Tags, BackupSection.Presets, BackupSection.Plays, BackupSection.Matches)

    private fun database(): AppDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .addCallback(AppDatabase.AppTagRows)
        .build()
        .also { databases += it }

    @After
    fun tearDown() = databases.forEach { it.close() }

    private fun repository(db: AppDatabase) = BackupRepository(db, SettingsBackup(settings, phone), lazyOf(FakePluginBackup()))

    private suspend fun export(db: AppDatabase, sections: Set<BackupSection> = data): String {
        val out = ByteArrayOutputStream()
        BackupFile.write(repository(db).collect(sections), out)
        return out.toString("UTF-8")
    }

    private suspend fun restore(db: AppDatabase, file: String, sections: Set<BackupSection> = data): RestoreReport {
        val read = BackupFile.read(file.toByteArray().inputStream()) as BackupReadResult.Read
        return repository(db).restore(read.data, sections)
    }

    private fun song(id: Long, name: String, folder: String = "Music") = Song(
        id = id, uri = "content://$id", path = "/storage/emulated/0/$folder/$name.mp3", filename = "$name.mp3", title = name, artist = "Artist",
        size = name.hashCode().toLong() and 0xffff, durationMs = 100_000L + (name.hashCode() and 0xffff),
    )

    private suspend fun AppDatabase.tag(name: String, vararg songs: Long, group: Boolean = false, under: Long? = null): Long {
        val id = tagDao().insertTag(Tag(name = name, isGroup = group, createdAt = name.hashCode().toLong() and 0xffff))
        songs.forEach { tagDao().insertLink(SongTag(it, id)) }
        under?.let { tagDao().insertTagEdge(TagParent(it, id)) }
        return id
    }

    private suspend fun AppDatabase.preset(name: String, rule: Map<Long, TagFilterState>, cover: Long? = null, pinned: Boolean = false): Long {
        val id = presetDao().insertPreset(Preset(name = name, createdAt = 1, coverSongId = cover, pinned = pinned))
        rule.forEach { (tag, state) -> presetDao().upsertPresetTag(PresetTag(id, tag, state.code)) }
        return id
    }

    private suspend fun AppDatabase.play(song: Long, at: Long, counted: Boolean = true) =
        playDao().insert(PlayRecord(songId = song, startedAt = at, listenedMs = 60_000, durationMs = 100_000, counted = counted))

    private suspend fun AppDatabase.match(song: Long, platform: String, id: String, at: Long = 1) =
        matchDao().upsert(SongMatch(song, platform, id, "Title $id", "Artist", "", 1000, at, """{"id":"$id"}"""))

    private suspend fun AppDatabase.allMatches() = backupDao().getMatches(backupDao().getMatchedSongIds())

    /** The matches by their songs' titles. */
    private suspend fun AppDatabase.matches(): Set<String> {
        val songs = backupDao().getTraits().associate { it.id to if (it.id < 0) "?" + it.title else it.title }
        return allMatches().mapTo(HashSet()) { "${songs[it.songId]}:${it.platform}:${it.itemId}" }
    }

    /** Everything but the ids, with the songs by their titles; those waiting have a "?". */
    private suspend fun AppDatabase.content(): List<Any> {
        val songs = backupDao().getTraits().associate { it.id to if (it.id < 0) it.title + "?" else it.title }
        val tags = tagDao().getAllTags().associateBy { it.id }
        val names = tags.mapValues { it.value.name } + AppTag.entries.associate { it.id to it.key }
        return listOf(
            tags.values.map { Triple(it.name, it.isGroup, it.createdAt) }.toSet(),
            tagDao().getTagEdges().map { names[it.parentId] to names[it.childId] }.toSet(),
            tagDao().getAllLinks().map { songs[it.songId] to names[it.tagId] }.toSet(),
            backupDao().getPresets().map { listOf(it.name, it.createdAt, it.pinned, it.coverSongId?.let(songs::get)) }.toSet(),
            presetDao().getAllPresetTags().map { row ->
                Triple(presetDao().getPreset(row.presetId)?.name, names[row.tagId], TagFilterState.fromCode(row.state))
            }.toSet(),
            backupDao().getPlays().map { listOf(songs[it.songId], it.startedAt, it.listenedMs, it.durationMs, it.counted) },
            allMatches().map { songs[it.songId] to it.copy(songId = 0) }.toSet(),
        )
    }

    private suspend fun AppDatabase.links() = tagDao().getAllLinks().let { links ->
        val songs = backupDao().getTraits().associate { it.id to it.title }
        val names = tagDao().getAllTags().associate { it.id to it.name }
        links.map { (if (it.songId < 0) "?" else "") + songs[it.songId] + ":" + names[it.tagId] }.toSortedSet().toList()
    }

    /** Songs A to C with some of everything. */
    private suspend fun fillOld() {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C"), song(4, "D")))
        val mood = old.tag("Mood", group = true)
        val calm = old.tag("Calm", 1, 2, under = mood)
        val rain = old.tag("雨", 2, under = calm)
        old.tag("Empty")
        old.preset("Evening", mapOf(calm to TagFilterState.Require, rain to TagFilterState.Exclude), cover = 3, pinned = true)
        old.preset("Rest", mapOf(AppTag.Untagged.id to TagFilterState.Include, AppTag.AllSongs.id to TagFilterState.Include))
        old.preset("Nothing", emptyMap(), cover = 99)
        old.play(1, at = 1000)
        old.play(1, at = 2000, counted = false)
        old.play(3, at = 1500)
        old.match(1, "P", "1")
        old.match(1, "Q", "2")
        old.match(2, "P", "3")
    }

    @Test
    fun `an empty library with the same songs gets the same, and nothing more the second time`() = runBlocking {
        fillOld()
        new.songDao().upsert(listOf(song(11, "D"), song(12, "C"), song(13, "B"), song(14, "A")))
        val file = export(old)
        assertTrue("songs without anything are in it, to tell others from them", "D.mp3" in file)

        val report = restore(new, file)
        assertEquals(RestoredTags(added = 4, songs = 2, circles = 0, groups = emptyList()), report.tags)
        assertEquals(RestoredPresets(added = 3, different = emptyList(), incomplete = emptyList()), report.presets)
        assertEquals(3, report.plays)
        assertEquals(3, report.matches)
        assertEquals(0, report.waitingSongs)
        val expected = old.content()
        assertEquals(expected, new.content())
        assertEquals("its song is gone", null, new.backupDao().getPresets().first { it.name == "Nothing" }.coverSongId)

        val again = restore(new, file)
        assertEquals(RestoredTags(0, 0, 0, emptyList()), again.tags)
        assertEquals(RestoredPresets(0, emptyList(), emptyList()), again.presets)
        assertEquals(0, again.plays)
        assertEquals(0, again.matches)
        assertEquals(new.content(), expected)
        assertEquals("nor on the phone it came from", 0, restore(old, file).tags?.songs)
        assertEquals(expected, old.content())
    }

    @Test
    fun `presets with artists come back by the artists' names`() = runBlocking {
        val live = old.tag("Live")
        val luo = old.artistDao().idOf("罗大佑")
        old.preset("Luo", mapOf(luo to TagFilterState.Include, live to TagFilterState.Exclude))
        old.preset("Both", mapOf(luo to TagFilterState.Require, old.artistDao().idOf("Aimer") to TagFilterState.Include))
        val file = export(old)
        assertFalse("artist/" in file || luo.toString() in file)

        // Here Aimer is stored already, as another number and written otherwise, and nobody is by Luo.
        val aimer = new.artistDao().idOf("ＡＩＭＥＲ")
        suspend fun rule(name: String): Map<String?, TagFilterState> {
            val names = new.tagDao().getAllTags().associate { it.id to it.name } + new.artistDao().getAll().associate { it.id to it.name }
            val preset = new.backupDao().getPresets().first { it.name == name }
            return new.presetDao().getTagsOfPreset(preset.id).associate { names[it.tagId] to TagFilterState.fromCode(it.state) }
        }
        val tagsLeftOut = restore(new, file, setOf(BackupSection.Presets))
        assertEquals(RestoredPresets(added = 1, different = emptyList(), incomplete = listOf("Luo")), tagsLeftOut.presets)
        assertEquals(mapOf("罗大佑" to TagFilterState.Require, "ＡＩＭＥＲ" to TagFilterState.Include), rule("Both"))
        assertEquals(RestoredPresets(added = 1, different = emptyList(), incomplete = emptyList()), restore(new, file).presets)
        assertEquals(mapOf("罗大佑" to TagFilterState.Include, "Live" to TagFilterState.Exclude), rule("Luo"))
        assertEquals("each once", setOf(aimer, aimer - 1), new.artistDao().getAll().map { it.id }.toSet())
        assertEquals("no tags of the user's", listOf("Live"), new.tagDao().getAllNames())
        assertEquals(RestoredPresets(0, emptyList(), emptyList()), restore(new, file).presets)
        assertEquals(RestoredPresets(0, emptyList(), emptyList()), restore(old, file).presets)

        // One that is there with another rule stays, and stores no artist.
        val third = database()
        third.preset("Both", emptyMap())
        assertEquals(listOf("Both"), restore(third, file, setOf(BackupSection.Presets)).presets?.different)
        assertEquals(emptyList<Any>(), third.artistDao().getAll())
    }

    /** Each artist by the shown name, with all the names. */
    private suspend fun AppDatabase.artists(): Map<String, Set<String>> =
        artistDao().getAll().toArtists().associate { it.name to it.names.toSet() }

    private suspend fun AppDatabase.artist(name: String, vararg others: String): Long =
        artistDao().idOf(name).also { putNamesUnder(it, others.toList()) }

    private val withArtists = setOf(BackupSection.Artists, BackupSection.Presets)

    @Test
    fun `the names of an artist come back together, and before the presets`() = runBlocking {
        val luo = old.artist("罗大佑", "Lo Ta-You", "Luo Da You")
        val aimer = old.artistDao().idOf("Aimer")
        old.preset("Luo", mapOf(luo to TagFilterState.Exclude, aimer to TagFilterState.Include))
        val file = export(old, withArtists)
        assertEquals(1, restore(new, file, withArtists).presets?.added)
        assertEquals(mapOf("罗大佑" to setOf("罗大佑", "Lo Ta-You", "Luo Da You"), "Aimer" to setOf("Aimer")), new.artists())
        val again = restore(new, file, withArtists)
        assertEquals(0 to RestoredPresets(0, emptyList(), emptyList()), again.artistNames to again.presets)

        // Left out, or in a file from before, there is nothing about names, and those here stay.
        val third = database()
        assertNull(restore(third, file, setOf(BackupSection.Presets)).artistNames)
        assertEquals(mapOf("罗大佑" to setOf("罗大佑"), "Aimer" to setOf("Aimer")), third.artists())
        assertNull(restore(new, export(third, setOf(BackupSection.Presets)), withArtists).artistNames)
        assertEquals(3, new.artists().getValue("罗大佑").size)
    }

    @Test
    fun `names that are together here stay, and none gets under two artists`() = runBlocking {
        old.artist("罗大佑", "Lo Ta-You", "Luo Da You")
        old.artist("B", "Bee", "Be")
        old.artist("C", "Sea")
        old.artist("D", "Dee")
        val file = export(old, withArtists)

        // One is shown by a name that is another's there, "Bee" is with somebody else, and "C" is an alias itself.
        new.artist("Lo Ta-You", "L. T. Y.")
        new.artist("X", "Bee")
        new.artist("Z", "ｃ")
        val dee = new.artistDao().idOf("Dee")
        new.preset("D", mapOf(dee to TagFilterState.Exclude))
        val names = restore(new, file, withArtists).artistNames
        val expected = mapOf(
            "Lo Ta-You" to setOf("Lo Ta-You", "L. T. Y.", "罗大佑", "Luo Da You"), "B" to setOf("B", "Be"), "X" to setOf("X", "Bee"),
            "Z" to setOf("Z", "ｃ", "Sea"), "D" to setOf("D", "Dee"),
        )
        assertEquals(expected, new.artists())
        assertEquals(5, names)
        val preset = new.backupDao().getPresets().single()
        assertEquals(listOf(new.artistDao().idOf("D")), new.presetDao().getTagsOfPreset(preset.id).map { it.tagId })
        assertEquals(0, restore(new, file, withArtists).artistNames)
        assertEquals(expected, new.artists())
    }

    @Test
    fun `two artists of a preset that are one here become that one, with the state of the shown name`() = runBlocking {
        val both = mapOf(old.artistDao().idOf("Lo Ta-You") to TagFilterState.Exclude, old.artistDao().idOf("罗大佑") to TagFilterState.Require)
        old.preset("Both", both)
        old.preset("Reversed", both.entries.reversed().associate { it.toPair() })
        old.preset("Alias", mapOf(old.artistDao().idOf("Lo Ta-You") to TagFilterState.Exclude))
        val file = export(old, setOf(BackupSection.Presets))
        val luo = new.artist("罗大佑", "Lo Ta-You")
        assertEquals(3, restore(new, file).presets?.added)
        val rules = new.backupDao().getPresets().associate { preset ->
            preset.name to new.presetDao().getTagsOfPreset(preset.id).map { it.tagId to TagFilterState.fromCode(it.state) }
        }
        val require = listOf(luo to TagFilterState.Require)
        assertEquals(mapOf("Both" to require, "Reversed" to require, "Alias" to listOf(luo to TagFilterState.Exclude)), rules)
        assertEquals("the same as here", emptyList<String>(), restore(new, file).presets?.different)
    }

    @Test
    fun `songs that aren't there wait, unseen, and get everything later`() = runBlocking {
        fillOld()
        val file = export(old)
        val report = restore(new, file)
        assertEquals(0, report.tags?.songs)
        assertEquals(3, report.waitingSongs)
        assertEquals(3, new.backupDao().observeWaitingCount().first())
        assertEquals(0, new.songDao().count())
        assertEquals(emptyList<Song>(), new.songDao().observeAll().first())
        assertEquals(emptyList<SongTag>(), new.tagDao().observeLinks().first())
        assertEquals(0, new.tagDao().observeTagRows().first().sumOf { it.songCount })
        assertEquals(emptyList<Any>(), new.playDao().observeStats().first())

        val waiting = new.content()
        assertEquals(3, restore(new, file).waitingSongs)
        assertEquals("the same songs wait", waiting, new.content())
        val third = database()
        restore(third, export(new))
        assertEquals("and are in a backup made now", waiting, third.content())

        new.songDao().upsert(listOf(song(12, "C"), song(13, "B")))
        WaitingSongs(new).settle()
        assertEquals(listOf("?A:Calm", "B:Calm", "B:雨"), new.links())
        assertEquals(12L, new.backupDao().getPresets().first { it.name == "Evening" }.coverSongId)
        assertEquals(listOf(12L, 13L), new.backupDao().getRestored().sorted())

        // Restored once more in between: the one waiting goes to the song that is there now.
        new.songDao().upsert(listOf(song(14, "A")))
        assertEquals(0, restore(new, file).waitingSongs)
        assertEquals(old.links(), new.links())
        assertEquals(3, new.backupDao().getPlays().size)
        assertFalse(new.backupDao().hasWaiting())
        assertEquals(emptyList<Long>(), new.backupDao().getRestored())
    }

    @Test
    fun `an old backup with comments restores all the rest, and no song waits for its comments`() = runBlocking {
        fillOld()
        val file = export(old)
        // D has nothing else.
        val number = Regex(""""id":(\d+),"path":"Music/D.mp3"""").find(file)!!.groupValues[1]
        val comments = ""","comments":[{"song":$number,"createdAt":1100,"text":"mine"},{"song":1,"createdAt":1200,"text":"雨\n🎵"}]}"""
        val withComments = file.trimEnd().removeSuffix("}") + comments
        val report = restore(new, withComments)
        assertEquals(3, report.waitingSongs)
        assertEquals(3, new.backupDao().observeWaitingCount().first())
        assertEquals(listOf("A", "B", "C"), new.backupDao().getTraits().map { it.title }.sorted())

        val third = database()
        assertEquals(report, restore(third, file))
        assertEquals("as from a file without them", third.content(), new.content())
    }

    @Test
    fun `however odd a song of a platform is, a backup with its match can be read`() = runBlocking {
        val long = "\"长\\".repeat(4000)
        val old = database().apply { songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C"))) }
        val matches = MatchRepository(old, plugins = { PluginsState() }, artistNames = { ArtistNames.Automatic })
        val short = PluginAnswers.song(JSONObject("""{"id":1,"title":"A","duration":0.0004}"""))!!
        assertNull(short.durationMs)
        assertTrue(matches.set(1, SongOnPlatform("P", short.copy(durationMs = 0))))
        // Without a title in the file, it is called what the library calls it.
        val untitled = PluginAnswers.songOnPlatform(JSONObject().put("platform", "P").put("id", 2).put("x", "y".repeat(9000)), long)!!
        assertTrue(matches.set(2, untitled))
        assertTrue(matches.set(3, SongOnPlatform("P", untitled.song.copy(title = long, artist = long, album = long))))
        assertFalse("an id can't be cut", matches.set(3, SongOnPlatform("Q", untitled.song.copy(id = "x".repeat(501)))))
        val new = database().apply { songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C"))) }
        assertEquals(3, restore(new, export(old)).matches)
        assertEquals(old.allMatches(), new.allMatches())
    }

    @Test
    fun `matches alone wait for their song, and one that is here stays`() = runBlocking {
        val only = setOf(BackupSection.Matches)
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C")))
        old.match(1, "P", "1")
        old.match(1, "Q", "2")
        old.match(2, "P", "3")
        val file = export(old, only)
        new.songDao().upsert(listOf(song(12, "B")))
        new.match(12, "P", "own")
        assertEquals(RestoreReport(matches = 2, waitingSongs = 1), restore(new, file, only))
        assertEquals(setOf("?A:P:1", "?A:Q:2", "B:P:own"), new.matches())
        assertEquals(1, new.backupDao().observeWaitingCount().first())
        WaitingSongs(new).settle()
        assertEquals("one that waits is none of the library's", listOf(12L), new.matchDao().getMatchedIds())

        new.songDao().upsert(listOf(song(11, "A")))
        new.match(11, "Q", "own")
        WaitingSongs(new).settle()
        assertEquals(setOf("A:P:1", "A:Q:own", "B:P:own"), new.matches())
        assertFalse(new.backupDao().hasWaiting())
        assertEquals(RestoreReport(matches = 0), restore(new, file, only))
    }

    private suspend fun AppDatabase.playlist(link: String, tag: Long?, vararg songs: Pair<Long?, ImportedState>, name: String = "pop") {
        val id = playlistDao().insert(ImportedPlaylist(link = link, platform = "P", tagId = tag, tagName = name, songCount = 9, createdAt = 5))
        playlistDao().insertSongs(songs.mapIndexed { i, (song, state) -> ImportedSong(id, "i$i", song, state.code) })
    }

    /** The songs of a playlist by its ids for them, with their titles. */
    private suspend fun AppDatabase.playlistSongs(link: String): Map<String, String> {
        val songs = backupDao().getTraits().associate { it.id to if (it.id < 0) "?" + it.title else it.title }
        val playlist = playlistDao().getAll().single { it.plainLink == link }
        return playlistDao().getSongs(playlist.id).associate { it.itemId to "${songs[it.songId]}:${ImportedState.of(it.state)}" }
    }

    @Test
    fun `imported playlists come back with their songs, and those that wait get theirs later`() = runBlocking {
        val sections = setOf(BackupSection.Tags, BackupSection.Playlists)
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C"), song(4, "D")))
        val pop = old.tag("pop", 1, 2, 4)
        // The user has taken it off C since, which nothing has noticed yet.
        old.playlist("l1", pop, 1L to Placed, 2L to Own, 3L to Placed, null to Rejected, null to TakenOff, null to Placed, 4L to Placed)
        old.playlist("l2", 99, 1L to Placed, name = "gone")
        val file = export(old, sections)
        new.songDao().upsert(listOf(song(12, "B"), song(13, "C"), song(14, "D")))
        // Here D has the tag from the user.
        new.tag("POP", 14)
        val report = restore(new, file, sections)
        assertEquals(2, report.playlists)
        assertEquals(1, report.waitingSongs)
        val restored = mapOf("i0" to "?A:Placed", "i1" to "B:Own", "i2" to "C:TakenOff", "i3" to "null:Rejected", "i4" to "null:TakenOff", "i6" to "D:Own")
        assertEquals(restored, new.playlistSongs("l1"))
        assertEquals(mapOf("i0" to "?A:Open"), new.playlistSongs("l2"))
        val (first, second) = new.playlistDao().observe().first().sortedBy { it.id }
        assertEquals("POP" to 3, first.tagName to first.foundCount)
        assertNull(second.tagId)
        assertEquals("gone", second.tagName)

        new.songDao().upsert(listOf(song(11, "A")))
        WaitingSongs(new).settle()
        assertEquals(restored + ("i0" to "A:Placed"), new.playlistSongs("l1"))
        assertFalse(new.backupDao().hasWaiting())
        assertEquals("they are here", 0, restore(new, file, sections).playlists)
        assertEquals(restored + ("i0" to "A:Placed"), new.playlistSongs("l1"))
    }

    @Test
    fun `playlists alone wait for their songs and don't take the user's tags for their own`() = runBlocking {
        val only = setOf(BackupSection.Playlists)
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B"), song(3, "C")))
        old.playlist("l", old.tag("pop", 1, 2, 3), 1L to Placed, 2L to Placed, 3L to Placed)
        val file = export(old, only)
        new.songDao().upsert(listOf(song(11, "A"), song(12, "B")))
        val pop = new.tag("pop", 11, 12)
        new.playlist("other", pop, 12L to Placed)
        // The user took this one off here, which restoring doesn't make undone.
        new.playlist("another", pop, 11L to Placed)
        new.tagDao().deleteLink(11, pop)
        assertEquals(RestoreReport(playlists = 1, waitingSongs = 1), restore(new, file, only))
        assertEquals(mapOf("i0" to "A:Open", "i1" to "B:Placed", "i2" to "?C:Open"), new.playlistSongs("l"))
        assertEquals(mapOf("i0" to "A:TakenOff"), new.playlistSongs("another"))
        assertEquals(1, new.backupDao().observeWaitingCount().first())
    }

    @Test
    fun `the same number on two platforms comes back as two playlists, once each`() = runBlocking {
        val dao = old.playlistDao()
        for (platform in listOf("P", "Q")) {
            val link = PlaylistLinks.toStore(dao, "123", platform)
            dao.insert(ImportedPlaylist(link = link, platform = platform, tagId = null, tagName = platform, songCount = 1, createdAt = 5))
        }
        val only = setOf(BackupSection.Playlists)
        val file = export(old, only)

        suspend fun AppDatabase.all() = playlistDao().getAll().map { "${it.platform} ${it.plainLink}" }
        // One of them is here, from before its platform was stored with it.
        new.playlistDao().insert(ImportedPlaylist(link = "123", platform = "Q", tagId = null, tagName = "Q", songCount = 1, createdAt = 5))
        assertEquals(1, restore(new, file, only).playlists)
        assertEquals(listOf("Q 123", "P 123"), new.all())
        assertEquals(0, restore(new, file, only).playlists)

        new.playlistDao().getAll().forEach { new.playlistDao().delete(it.id) }
        assertEquals(2, restore(new, file, only).playlists)
        assertEquals(listOf("P 123", "Q 123"), new.all())
    }

    @Test
    fun `a backup from before there were playlists has none and leaves those here`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A")))
        old.tag("pop", 1)
        val file = export(old)
        assertFalse("playlists" in file)
        new.songDao().upsert(listOf(song(1, "A")))
        val pop = new.tag("pop", 1)
        new.playlist("l", pop, 1L to Placed)
        assertNull(restore(new, file, BackupSection.entries.toSet() - BackupSection.Settings).playlists)
        assertEquals(mapOf("i0" to "A:Placed"), new.playlistSongs("l"))

        // Taken off here, and back from the backup: not the playlist's doing any more.
        new.tagDao().deleteLink(1, pop)
        assertEquals(1, restore(new, file).tags?.songs)
        assertEquals(mapOf("i0" to "A:TakenOff"), new.playlistSongs("l"))
    }

    @Test
    fun `what waits follows its tags`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B")))
        old.tag("Calm", 1, 2)
        old.tag("Rain", 1)
        old.tag("Sea", 2)
        restore(new, export(old))
        val tags = TagRepository(new)
        val ids = new.tagDao().getAllTags().associate { it.name to it.id }
        assertEquals(
            "counted where a tag would come off them",
            mapOf("Calm" to 2, "Rain" to 1, "Sea" to 1).mapKeys { ids.getValue(it.key) },
            tags.waitingIdsByTag.first().mapValues { it.value.size },
        )
        tags.renameTag(ids.getValue("Calm"), "Quiet")
        tags.deleteTags(listOf(ids.getValue("Rain")))
        val deleted = tags.deleteTags(listOf(ids.getValue("Sea")))
        tags.restoreTags(deleted)

        new.songDao().upsert(listOf(song(11, "A"), song(12, "B")))
        WaitingSongs(new).settle()
        assertEquals(listOf("A:Quiet", "B:Quiet", "B:Sea"), new.links())
    }

    @Test
    fun `two copies don't land on one song`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "A", folder = "Copies")))
        old.tag("First", 1)
        old.tag("Second", 2)
        new.songDao().upsert(listOf(song(11, "A")))
        val file = export(old)
        assertEquals(1, restore(new, file).waitingSongs)
        assertEquals(listOf("?A:Second", "A:First"), new.links())
        WaitingSongs(new).settle()
        assertEquals("not at a scan either", listOf("?A:Second", "A:First"), new.links())
        restore(new, file)
        assertEquals("nor restored again", listOf("?A:Second", "A:First"), new.links())

        new.songDao().upsert(listOf(song(12, "A", folder = "Elsewhere")))
        WaitingSongs(new).settle()
        assertEquals(mapOf(11L to 1, 12L to 1), new.tagDao().getAllLinks().groupingBy { it.songId }.eachCount())
        assertFalse(new.backupDao().hasWaiting())
    }

    /** "Song" on an EP, tagged and played, and without its vocals on another, with nothing. */
    private suspend fun fillVersions(): Pair<Song, Song> {
        fun version(id: Long, folder: String, album: String) = Song(
            id = id, uri = "content://$id", path = "/storage/emulated/0/Music/$folder/01.flac", filename = "01.flac",
            title = "Song", artist = "A", album = album, size = 1000 + id, durationMs = 200_000,
        )
        val vocal = version(1, "EP", "EP")
        val instrumental = version(2, "EP2", "EP (Instrumental)")
        old.songDao().upsert(listOf(vocal, instrumental))
        old.tag("Calm", 1)
        old.play(1, 1000)
        return vocal to instrumental
    }

    @Test
    fun `an instrumental that turns up first doesn't take what waits for the song`() = runBlocking {
        val (vocal, instrumental) = fillVersions()
        val file = export(old)
        assertEquals("the one without anything doesn't wait", 1, restore(new, file).waitingSongs)
        new.songDao().upsert(listOf(instrumental.copy(id = 12)))
        WaitingSongs(new).settle()
        assertEquals(listOf("?Song:Calm"), new.links())
        assertEquals(1, restore(new, file).waitingSongs)
        assertEquals("nor when it is restored again", listOf("?Song:Calm"), new.links())

        new.songDao().upsert(listOf(vocal.copy(id = 11)))
        WaitingSongs(new).settle()
        assertEquals(listOf(11L), new.tagDao().getAllLinks().map { it.songId })
        assertEquals(listOf(11L), new.backupDao().getPlays().map { it.songId })
        assertFalse(new.backupDao().hasWaiting())
    }

    @Test
    fun `a song and its instrumental, both there from the start, or only the one without anything`() = runBlocking {
        val (vocal, instrumental) = fillVersions()
        val file = export(old)
        // Elsewhere and in other files, so that only the titles are left to go by.
        fun Song.elsewhere(id: Long) = copy(id = id, path = "/storage/emulated/0/Download/$id.mp3", filename = "$id.mp3", size = id)
        new.songDao().upsert(listOf(instrumental.elsewhere(12), vocal.elsewhere(11)))
        val report = restore(new, file)
        assertEquals(0, report.waitingSongs)
        assertEquals(1, report.tags?.songs)
        assertEquals(listOf(11L), new.tagDao().getAllLinks().map { it.songId })

        val third = database()
        third.songDao().upsert(listOf(instrumental.elsewhere(12)))
        assertEquals(1, restore(third, file).waitingSongs)
        WaitingSongs(third).settle()
        assertEquals(listOf("?Song:Calm"), third.links())
    }

    @Test
    fun `of two copies only the one with tags is waited for`() = runBlocking {
        // No version words tell these apart, but the backup knows of both.
        old.songDao().upsert(listOf(song(1, "A"), song(2, "A", folder = "Copies")))
        old.tag("First", 1)
        new.songDao().upsert(listOf(song(12, "A", folder = "Copies")))
        assertEquals(1, restore(new, export(old)).waitingSongs)
        WaitingSongs(new).settle()
        assertEquals("the copy that is there is the other one", listOf("?A:First"), new.links())
        new.songDao().upsert(listOf(song(11, "A")))
        WaitingSongs(new).settle()
        assertEquals(listOf(11L), new.tagDao().getAllLinks().map { it.songId })
    }

    @Test
    fun `what the user has stays, and only what is missing is added`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B")))
        val a = old.tag("rain", 1)
        val b = old.tag("Sea", 1, under = a)
        old.tag("Mood", 2)
        old.preset("evening", mapOf(a to TagFilterState.Include))
        old.preset("Same", mapOf(b to TagFilterState.Include), pinned = true)
        old.play(1, 1000)

        new.songDao().upsert(listOf(song(11, "A"), song(12, "B")))
        val sea = new.tag("Sea", 12)
        val rain = new.tag("Rain", under = sea)
        new.tag("Mood", group = true)
        new.preset("Evening", mapOf(rain to TagFilterState.Exclude))
        new.preset("Same", mapOf(sea to TagFilterState.Include))
        // The play is on a copy since.
        new.play(12, 1000)

        val report = restore(new, export(old))
        assertEquals(RestoredTags(added = 0, songs = 1, circles = 1, groups = listOf("Mood")), report.tags)
        assertEquals(RestoredPresets(added = 0, different = listOf("evening"), incomplete = emptyList()), report.presets)
        assertEquals(0, report.plays)
        assertEquals(listOf("A:Rain", "A:Sea", "B:Sea"), new.links())
        assertEquals(listOf(TagParent(sea, rain)), new.tagDao().getTagEdges())
        assertEquals(TagFilterState.Exclude.code, new.presetDao().getAllPresetTags().first { it.tagId == rain }.state)
        assertEquals("nothing waits, though B had only a tag that can't be given", 0, report.waitingSongs)
    }

    @Test
    fun `only the sections asked for`() = runBlocking {
        fillOld()
        new.songDao().upsert(listOf(song(11, "A"), song(12, "B"), song(13, "C")))
        val file = export(old)
        val presets = restore(new, file, setOf(BackupSection.Presets))
        assertEquals(RestoredPresets(added = 2, different = emptyList(), incomplete = listOf("Evening")), presets.presets)
        assertEquals(null, presets.tags)
        assertEquals(emptyList<String>(), new.links())
        assertEquals(0, new.backupDao().getPlays().size)
        assertEquals("with its tags it can be had later", 1, restore(new, file).presets?.added)
        assertEquals(setOf(BackupSection.Plays), (BackupFile.read(export(old, setOf(BackupSection.Plays)).toByteArray().inputStream()) as BackupReadResult.Read).data.sections)
    }

    /** The titles of the songs hidden from Tagi; those waiting have a "?". */
    private suspend fun AppDatabase.hidden(): List<String> {
        val songs = backupDao().getTraits().associate { it.id to if (it.id < 0) it.title + "?" else it.title }
        return tagDao().getSongIdsOfTag(AppTag.HiddenFromTagi.id).map(songs::getValue).sorted()
    }

    @Test
    fun `songs hidden from Tagi are hidden again, those that wait included`() = runBlocking {
        fillOld()
        // B has other tags, D nothing else.
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(2L, 4L), attached = true)
        val file = export(old)
        val read = (BackupFile.read(file.toByteArray().inputStream()) as BackupReadResult.Read).data
        assertEquals(3, read.taggedSongCount)
        assertEquals("the tag itself isn't among the user's", 4, read.tags?.size)

        new.songDao().upsert(listOf(song(11, "D"), song(12, "A")))
        val report = restore(new, file)
        assertEquals(RestoredTags(added = 4, songs = 2, circles = 0, groups = emptyList()), report.tags)
        assertEquals(listOf("B?", "D"), new.hidden())
        assertEquals("nothing more the second time", 0, restore(new, file).tags?.songs)

        val third = database()
        restore(third, export(new))
        assertEquals("a backup made now has those waiting too", listOf("B?", "D?"), third.hidden())

        // A scan has brought B, but not handed over yet what waits for it: it is hidden all the same.
        new.songDao().upsert(listOf(song(13, "B"), song(14, "E")))
        val tags = TagRepository(new)
        val hidden = mapOf(11L to true, 12L to false, 13L to true, 14L to false)
        assertEquals(listOf("B?", "D"), new.hidden())
        assertEquals(hidden, tags.hiddenBySong().filterKeys { it > 0 })
        assertEquals(setOf(11L, 13L), tags.hiddenSongIds.first())
        WaitingSongs(new).settle()
        assertEquals(listOf("B", "D"), new.hidden())
        assertEquals(hidden, tags.hiddenBySong().filterKeys { it > 0 })
        assertEquals(setOf(11L, 13L), tags.hiddenSongIds.first())
    }

    /** What Tagi may not see is what carries the tag, once nothing is left to settle. */
    private suspend fun AppDatabase.assertHidden(vararg ids: Long) {
        val tags = TagRepository(this)
        val carrying = tagDao().getSongIdsOfTag(AppTag.HiddenFromTagi.id).filter { it > 0 }.toSet()
        assertEquals("the tag", ids.toSet(), carrying)
        assertEquals("the check", carrying, tags.hiddenBySong().filter { it.key > 0 && it.value }.keys)
        assertEquals("what is shown", carrying, tags.hiddenSongIds.first())
    }

    /** A backup of A and B, both hidden and in "Calm", A played as well. */
    private suspend fun hiddenBackup(): String {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B")))
        old.tag("Calm", 1, 2)
        old.play(1, 1000)
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(1L, 2L), attached = true)
        return export(old)
    }

    // Neither is where the song was, so that they can't be told apart.
    private val copies = listOf(song(11, "A", folder = "X"), song(12, "A", folder = "Y"))

    @Test
    fun `copies that can't be told apart are all hidden by a scan, and the rest goes on waiting`() = runBlocking {
        restore(new, hiddenBackup())
        new.songDao().upsert(copies + song(13, "C"))
        assertEquals("until then by the check alone", setOf(11L, 12L), TagRepository(new).hiddenSongIds.first())
        assertEquals(listOf("A?", "B?"), new.hidden())

        WaitingSongs(new).settle()
        assertEquals("the one nothing fits waits with it", listOf("A", "A", "B?"), new.hidden())
        new.assertHidden(11, 12)
        assertEquals(listOf("?A:Calm", "?B:Calm"), new.links())
        assertTrue(new.backupDao().getPlays().single().songId < 0)

        // What the user takes it off stays without it.
        TagRepository(new).setTagOnSong(11, AppTag.HiddenFromTagi.id, attached = false)
        new.assertHidden(12)
        WaitingSongs(new).settle()
        new.assertHidden(12)

        // With one copy gone the other is known to be the song, and gets the rest.
        new.songDao().deleteByIds(listOf(12L))
        WaitingSongs(new).settle()
        assertEquals(listOf("?B:Calm", "A:Calm"), new.links())
        new.assertHidden()
    }

    @Test
    fun `copies that are there when a backup is restored are all hidden at once`() = runBlocking {
        val file = hiddenBackup()
        new.songDao().upsert(copies + song(13, "C"))
        val report = restore(new, file)
        assertEquals(2, report.tags?.songs)
        assertEquals("their other tags and plays do wait", 2, report.waitingSongs)
        assertEquals(listOf("A", "A", "B?"), new.hidden())
        assertEquals(listOf("?A:Calm", "?B:Calm"), new.links())
        new.assertHidden(11, 12)
        assertEquals("nothing more the second time", 0, restore(new, file).tags?.songs)
        new.assertHidden(11, 12)
    }

    @Test
    fun `a song that was only hidden doesn't wait once its copies are`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A")))
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(1L), attached = true)
        new.songDao().upsert(copies)
        val report = restore(new, export(old))
        assertEquals(2, report.tags?.songs)
        assertEquals(0, report.waitingSongs)
        assertEquals(0, new.backupDao().observeWaitingCount().first())
        new.assertHidden(11, 12)
    }

    @Test
    fun `a song that may be either of two that wait is hidden when one of them is`() = runBlocking {
        old.songDao().upsert(copies)
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(11L), attached = true)
        old.tag("Calm", 12)
        restore(new, export(old))
        new.songDao().upsert(listOf(song(1, "A")))
        WaitingSongs(new).settle()
        new.assertHidden(1)
        assertEquals(listOf("?A:Calm"), new.links())
    }

    @Test
    fun `what waits can be forgotten, and restored again`() = runBlocking {
        fillOld()
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(3L), attached = true)
        val file = export(old)
        new.songDao().upsert(listOf(song(12, "B")))
        restore(new, file)
        new.tag("Mine", 12)
        new.play(12, at = 9000)
        val restored = new.content()
        assertEquals(listOf("?A:Calm", "B:Calm", "B:Mine", "B:雨"), new.links())
        assertEquals(2, new.backupDao().observeWaitingCount().first())

        repository(new).forgetWaiting()
        assertEquals(0, new.backupDao().observeWaitingCount().first())
        assertFalse(new.backupDao().hasWaiting())
        assertEquals(emptyList<Long>(), new.backupDao().getRestored())
        assertEquals(emptyMap<Long, Set<Long>>(), TagRepository(new).waitingIdsByTag.first())
        assertEquals(listOf("B:Calm", "B:Mine", "B:雨"), new.links())
        assertEquals(emptyList<String>(), new.hidden())
        assertEquals(listOf(9000L), new.backupDao().getPlays().map { it.startedAt })
        assertEquals("the tags themselves stay", restored[0], new.content()[0])
        assertEquals(restored[1], new.content()[1])
        assertEquals("and the presets with their rules", restored[4], new.content()[4])
        val presets = new.backupDao().getPresets()
        assertEquals(setOf("Evening", "Rest", "Nothing"), presets.map { it.name }.toSet())
        assertEquals("the cover was C's", listOf(null, null, null), presets.map { it.coverSongId })

        assertEquals(2, restore(new, file).waitingSongs)
        assertEquals("the same as the first time", restored, new.content())

        repository(new).forgetWaiting()
        val left = new.links()
        new.songDao().upsert(listOf(song(11, "A"), song(13, "C")))
        WaitingSongs(new).settle()
        assertEquals("a scan has nothing for them", left, new.links())
        assertEquals(listOf(9000L), new.backupDao().getPlays().map { it.startedAt })
        new.assertHidden()
    }

    @Test
    fun `songs of a scan that was cut short stay hidden when what waits is forgotten`() = runBlocking {
        restore(new, hiddenBackup())
        new.songDao().upsert(listOf(song(11, "A"), song(13, "C")))
        assertEquals(setOf(11L), TagRepository(new).hiddenSongIds.first())
        repository(new).forgetWaiting()
        new.assertHidden(11)
        WaitingSongs(new).settle()
        new.assertHidden(11)
        assertEquals(emptyList<String>(), new.links())
    }

    @Test
    fun `songs with nothing left to hand over go when no other waits`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B")))
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(1L), attached = true)
        old.tag("Calm", 2)
        val file = export(old)

        // A's tag goes to its copies at once, and B still waits.
        new.songDao().upsert(copies)
        assertEquals(1, restore(new, file).waitingSongs)
        assertEquals(1, new.backupDao().observeWaitingCount().first())
        assertEquals(2, new.backupDao().getTraits().count { it.id < 0 })
        WaitingSongs(new).settle()
        assertEquals(2, new.backupDao().getTraits().count { it.id < 0 })
        val tags = TagRepository(new)
        tags.deleteTags(new.tagDao().getAllTagIds())
        assertTrue("not at once", new.backupDao().hasWaiting())
        WaitingSongs(new).settle()
        assertFalse("but when the app starts the next time", new.backupDao().hasWaiting())
        assertEquals(emptyList<Long>(), new.backupDao().getRestored())
        new.assertHidden(11, 12)

        // With B there from the start, nothing waits after restoring.
        val third = database()
        third.songDao().upsert(copies + song(13, "B"))
        assertEquals(0, restore(third, file).waitingSongs)
        assertFalse(third.backupDao().hasWaiting())
        assertEquals(emptyList<Long>(), third.backupDao().getRestored())
        assertEquals(listOf("B:Calm"), third.links())
    }

    @Test
    fun `a deleted tag comes back to the songs that wait after a scan`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A")))
        old.tag("Calm", 1)
        restore(new, export(old))
        val waiting = WaitingSongs(new)
        waiting.settle()
        val tags = TagRepository(new)
        val deleted = tags.deleteTags(new.tagDao().getAllTagIds())
        new.songDao().upsert(listOf(song(12, "B")))
        waiting.settle()
        assertEquals(0, new.backupDao().observeWaitingCount().first())
        tags.restoreTags(deleted)
        assertEquals(listOf("?A:Calm"), new.links())
        new.songDao().upsert(listOf(song(11, "A")))
        waiting.settle()
        assertEquals(listOf("A:Calm"), new.links())
        assertFalse(new.backupDao().hasWaiting())
        assertEquals(emptyList<Long>(), new.backupDao().getRestored())
    }

    @Test
    fun `a deleted preset comes back without the cover of a song that isn't waited for any more`() = runBlocking {
        fillOld()
        restore(new, export(old))
        val presets = PresetRepository(new)
        suspend fun evening() = new.backupDao().getPresets().first { it.name == "Evening" }
        val cover = evening().coverSongId
        assertTrue(cover != null && cover < 0)
        presets.restore(requireNotNull(presets.delete(evening().id)))
        assertEquals("it still waits", cover, evening().coverSongId)

        val deleted = requireNotNull(presets.delete(evening().id))
        repository(new).forgetWaiting()
        presets.restore(deleted)
        assertEquals(null, evening().coverSongId)
        assertEquals(2, presets.presets.first().first { it.name == "Evening" }.rule.size)
    }

    @Test
    fun `a cover the user chose stays, and a preset without one gets that of the backup`() = runBlocking {
        fillOld()
        val file = export(old)
        new.songDao().upsert(listOf(song(11, "A"), song(12, "B"), song(13, "C")))
        restore(new, file)
        val id = new.backupDao().getPresets().first { it.name == "Evening" }.id
        new.presetDao().setCover(id, 11)
        restore(new, file)
        assertEquals(11L, new.presetDao().getPreset(id)?.coverSongId)
        new.presetDao().setCover(id, null)
        restore(new, file)
        assertEquals(13L, new.presetDao().getPreset(id)?.coverSongId)
    }

    @Test
    fun `one of two alike with nothing left still keeps the other's tags off a song that may be either`() = runBlocking {
        old.songDao().upsert(copies)
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(11L), attached = true)
        old.tag("Calm", 12)
        val file = export(old)
        new.songDao().upsert(listOf(song(1, "A")))
        restore(new, file)
        repeat(3) {
            assertEquals(listOf("?A:Calm"), new.links())
            assertEquals("the other one is still there", 2, new.backupDao().getTraits().count { it.id < 0 })
            assertEquals(1, new.backupDao().observeWaitingCount().first())
            new.assertHidden(1)
            WaitingSongs(new).settle()
        }
    }

    @Test
    fun `a tag of the user's with the same name stays one of the user's`() = runBlocking {
        old.songDao().upsert(listOf(song(1, "A"), song(2, "B")))
        old.tag("Hidden from Tagi", 1)
        old.tag("不给 Tagi 看", 1)
        TagRepository(old).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(2L), attached = true)
        new.songDao().upsert(listOf(song(11, "A"), song(12, "B")))
        assertEquals(2, restore(new, export(old)).tags?.added)
        assertEquals(listOf("A:Hidden from Tagi", "A:不给 Tagi 看"), new.links())
        assertEquals(listOf("B"), new.hidden())
    }

    @Test
    fun `a backup from before the tag changes nothing about it, and one without tags has none`() = runBlocking {
        val before = """{"format": "tagtunes-backup", "version": 1, "createdAt": 1766800000000,
            "songs": [{"id": 1, "path": "Music/A.mp3", "size": ${song(1, "A").size}, "title": "A", "artist": "Artist", "duration": ${song(1, "A").durationMs}}],
            "tags": [{"name": "Calm", "createdAt": 1700000000000, "group": false, "parents": [], "songs": [1]}]}"""
        new.songDao().upsert(listOf(song(11, "A")))
        TagRepository(new).setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(11L), attached = true)
        assertEquals(1, restore(new, before).tags?.songs)
        assertEquals(listOf("A:Calm"), new.links())
        assertEquals(listOf("A"), new.hidden())

        val third = database()
        third.songDao().upsert(listOf(song(1, "A")))
        restore(third, export(new), setOf(BackupSection.Presets, BackupSection.Plays))
        assertEquals("not without the tags", emptyList<String>(), third.hidden())
        assertFalse("hidden_from_tagi" in export(new, setOf(BackupSection.Plays)))
    }

    // One test for the store: the settings file is one per process.
    @Test
    fun `settings come back, without the key, fitted to the phone`() = runBlocking {
        val all = setOf(BackupSection.Settings)
        val role = AiPromptTemplates.of(AiPromptId.Mix).editable.first().key
        val evening = old.preset("Evening", emptyMap())
        val gone = 77L
        settings.setAiApiKey("sk-secret-123")
        settings.setThemeMode(ThemeMode.Dark)
        settings.setLibraryScope(LibraryScope.Folders)
        settings.setLibraryFolders(setOf("/storage/emulated/0/Music", "/storage/1234-ABCD/Songs"))
        settings.setAiPrompt(AiPromptId.Mix, mapOf(role to "Mine"))
        settings.addZenTotal(5000)
        val total = settings.zenTotalMs.first()
        val flow = ZenFlow.classic(
            startBell = ZenBell(soundUri = "content://sound/1", soundName = "Bell"),
            focus = ZenStage(minutes = 33, presetId = evening),
            endBell = ZenBell(soundUri = "content://sound/2", soundName = "Other"),
            rest = ZenStage(minutes = 7, presetId = gone),
        )
        settings.setZenFlow(flow)
        val file = export(old, BackupSection.entries.toSet())
        assertFalse("sk-secret" in file)
        assertFalse("api_key" in file.lowercase())

        settings.setAiApiKey("sk-other")
        settings.setThemeMode(ThemeMode.Light)
        settings.setLibraryFolders(emptySet())
        settings.setAiPrompt(AiPromptId.Mix, emptyMap())
        settings.setAiPrompt(AiPromptId.SongTags, mapOf(AiPromptTemplates.of(AiPromptId.SongTags).editable.first().key to "Newer"))
        settings.addZenTotal(1000)
        settings.setZenFlow(ZenFlow())
        phone.internalRoot = "/storage/emulated/10"
        phone.cards = setOf("9999-FFFF")
        repeat(3) { new.preset("Other $it", emptyMap()) }
        val here = new.preset("evening", emptyMap())

        assertEquals(true, restore(new, file, all).settings)
        val now = settings.current()
        assertEquals("sk-other", now.ai.apiKey)
        assertEquals(ThemeMode.Dark, now.themeMode)
        assertEquals(setOf("/storage/emulated/10/Music", "/storage/9999-FFFF/Songs"), now.libraryFolders)
        assertEquals("Mine", now.ai.prompts.text(AiPromptId.Mix, role))
        assertTrue("one that isn't in the backup stays", now.ai.prompts.isCustom(AiPromptId.SongTags))
        assertEquals("the larger", total + 1000, settings.zenTotalMs.first())
        val restored = settings.zenFlow.first()
        assertEquals(
            ZenFlow.classic(
                startBell = ZenBell(soundUri = "content://sound/1", soundName = "Bell"),
                focus = ZenStage(minutes = 33, presetId = here),
                endBell = ZenBell(),
                rest = ZenStage(minutes = 7, presetId = null),
            ),
            restored,
        )
        assertEquals(
            "the preset isn't here: it keeps what plays",
            ZenMusicChoice.Keep,
            restored.blocks.filterIsInstance<ZenPhaseBlock>().last().stage.choice(listOf(here)),
        )

        // Values it doesn't know, or that aren't there, change nothing.
        val odd = """{"format":"tagtunes-backup","version":1,"settings":{"theme_mode":"Sepia","sort_order":3,"library_folders":7,"zen_flow":{"items":4},"ai_prompts":[]}}"""
        assertEquals(true, restore(new, odd, all).settings)
        assertEquals(now, settings.current())
        assertEquals(restored, settings.zenFlow.first())

        restore(new, """{"format":"tagtunes-backup","version":1,"settings":{"zen_total_ms":${total + 9000}}}""", all)
        assertEquals(total + 9000, settings.zenTotalMs.first())

        // Nor do values the app itself never writes.
        val before = settings.current()
        listOf("[]", """["Nope", 3]""").forEach { list ->
            val none = """{"format":"tagtunes-backup","version":1,"settings":{"search_fields":$list,"ai_song_fields":$list,"ai_library_fields":$list}}"""
            assertEquals(true, restore(new, none, all).settings)
        }
        listOf("9223372036854775807", "1e300", "-5", "\"7\"").forEach {
            assertEquals(true, restore(new, """{"format":"tagtunes-backup","version":1,"settings":{"zen_total_ms":$it}}""", all).settings)
        }
        assertEquals(before, settings.current())
        assertEquals(total + 9000, settings.zenTotalMs.first())
        listOf("file:///sdcard/a.mp3", "https://example.com/a.mp3").forEach { address ->
            // Even if it could be played.
            phone.sounds = mapOf(address to "Bell")
            val other = file.replace("content://sound/1", address).replace("content:\\/\\/sound\\/1", address)
            assertFalse("sound/1" in other)
            assertEquals(true, restore(new, other, all).settings)
            assertEquals(ZenBell(), settings.zenFlow.first().blocks.filterIsInstance<ZenBellBlock>().first().bell)
        }

        // What may be sent about songs hidden from Tagi can be nothing, and comes back as that.
        settings.setAiHiddenFields(emptySet())
        val nothing = export(old, all)
        settings.setAiHiddenFields(setOf(AiField.Title, AiField.Tags))
        val some = export(old, all)
        assertEquals(true, restore(new, nothing, all).settings)
        assertEquals(emptySet<AiField>(), settings.current().ai.hiddenFields)
        assertEquals(true, restore(new, some, all).settings)
        assertEquals(setOf(AiField.Title, AiField.Tags), settings.current().ai.hiddenFields)
        listOf("""{}""", """{"ai_hidden_fields":["Nope"]}""", """{"ai_hidden_fields":"Title"}""").forEach {
            assertEquals(true, restore(new, """{"format":"tagtunes-backup","version":1,"settings":$it}""", all).settings)
            assertEquals(setOf(AiField.Title, AiField.Tags), settings.current().ai.hiddenFields)
        }

        // What was said of artist names comes back; what the backup knows nothing of stays.
        fun one(name: String) = ArtistSplit(name, listOf(name))
        val two = ArtistSplit("Lo Ta-You & Ram Chiang", listOf("Lo Ta-You", "Ram Chiang"))
        settings.updateArtistNames { ArtistNames(listOf(one("VISUAL ARTS / Key"), two)) }
        val withNames = export(old, all)
        settings.updateArtistNames { ArtistNames(listOf(ArtistSplit("visual arts / key", listOf("visual arts", "key")), one("G&G"))) }
        val withOthers = settings.artistNames.first()
        listOf(
            """{"theme_mode":"Dark"}""", """{"artist_splits":[]}""", """{"artist_splits":7}""",
            """{"artist_splits":[3,{"name":"A & B"},{"name":"A & B","artists":[1]}]}""",
        ).forEach {
            assertEquals(true, restore(new, """{"format":"tagtunes-backup","version":1,"settings":$it}""", all).settings)
            assertEquals(it, withOthers, settings.artistNames.first())
        }
        assertEquals(true, restore(new, withNames, all).settings)
        assertEquals(setOf(one("VISUAL ARTS / Key"), two, one("G&G")), settings.artistNames.first().splits.toSet())

        // So do the artists that aren't to be suggested as one. Without any, the file is what it was before there were any.
        assertFalse("not_same_artists" in withNames)
        val (luo, ann) = NotSameArtists(setOf("罗大佑", "罗大佑 (Lo Ta-You)")) to NotSameArtists(setOf("Ann", "Ann (Band)"))
        settings.updateNotSameArtists { setOf(luo, ann) }
        val withIgnored = export(old, all)
        assertEquals("older versions read it", 1, JSONObject(withIgnored).getInt("version"))
        val more = NotSameArtists(luo.names + "Lo Ta-You")
        val own = NotSameArtists(setOf("X", "X (Y)"))
        settings.updateNotSameArtists { setOf(more, own) }
        listOf(
            """{"theme_mode":"Dark"}""", """{"not_same_artists":[]}""", """{"not_same_artists":7}""",
            """{"not_same_artists":[3,["A"],["A",1],["A"," "],{"A":"B"}]}""",
        ).forEach {
            assertEquals(true, restore(new, """{"format":"tagtunes-backup","version":1,"settings":$it}""", all).settings)
            assertEquals(it, setOf(more, own), settings.notSameArtists.first())
        }
        assertEquals(true, restore(new, withNames, all).settings)
        assertEquals("a file from before", setOf(more, own), settings.notSameArtists.first())
        assertEquals(true, restore(new, withIgnored, all).settings)
        assertEquals(setOf(more, own, ann), settings.notSameArtists.first())

        settings.resetToDefaults()
        assertEquals("the user's own too", 3, settings.notSameArtists.first().size)
        settings.updateNotSameArtists { emptySet() }
        assertEquals(emptySet<AiField>(), settings.current().ai.hiddenFields)
        assertEquals("the user's own", 3, settings.artistNames.first().splits.size)
        settings.updateArtistNames { ArtistNames.Automatic }
        settings.setAiApiKey("")
        settings.resetAiPrompts(AiPromptId.entries)
    }
}
