package io.github.linnnnnn42.tagtunesa.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

@RunWith(AndroidJUnit4::class)
class BackupFileTest {
    private val full = BackupData(
        createdAt = 1_766_800_000_000,
        songs = listOf(
            SongTraits(1, "/storage/emulated/0/Music/雨 \"1\".mp3", 5_242_880, "雨 \"1\"\n", "A", 215_000, "Weather (Live)"),
            SongTraits(2, "/storage/1234-ABCD/Music/Sea.flac", 7, "Sea", null, 0),
        ),
        tags = listOf(
            BackupTag("Mood", isGroup = true, createdAt = 5, parents = emptyList(), songs = emptyList()),
            BackupTag("Calm", isGroup = false, createdAt = 6, parents = listOf("Mood"), songs = listOf(1, 2)),
        ),
        // With one of a later version, which is kept apart from those known here.
        appTags = listOf(BackupAppTag("hidden_from_tagi", listOf(2)), BackupAppTag("later", listOf(1))),
        presets = listOf(
            BackupPreset(
                "Evening", createdAt = 7, pinned = true, cover = 1,
                rule = listOf(BackupRule("Calm", null, TagFilterState.Require), BackupRule(null, "untagged", TagFilterState.Exclude)),
            ),
            BackupPreset("Empty", createdAt = 8, pinned = false, cover = null, rule = emptyList()),
        ),
        plays = listOf(BackupPlay(1, 100, 30_000, 215_000, true), BackupPlay(1, 200, 5_000, 215_000, false), BackupPlay(2, 150, 9, 0, true)),
        matches = listOf(
            BackupMatch(1, "雨 Music", "a:1", "雨", "A", "Weather", 215_000, 500, PackedText.of("""{"id":"a:1","x":{"y":"\"\u2028 雨🎵"}}""")),
            BackupMatch(2, "Somewhere", "7", "Sea", "", "", null, 600, PackedText.of("""{"id":7}""")),
        ),
        playlists = listOf(
            BackupPlaylist(
                "雨 https://a.example/list?id=1", "Somewhere", "Calm", 30, 700,
                listOf(
                    BackupPlaylistSong("7", 2, ImportedState.Placed), BackupPlaylistSong("8", 1, ImportedState.Own),
                    BackupPlaylistSong("9", null, ImportedState.TakenOff), BackupPlaylistSong("10", null, ImportedState.Rejected),
                    BackupPlaylistSong("11", 1, ImportedState.Open),
                ),
            ),
            BackupPlaylist("https://a.example/2", "雨", "Gone", 0, 800, emptyList()),
        ),
        settings = JSONObject("""{"a":true,"b":[1,"x",null],"c":{"d":2}}"""),
        plugins = BackupPlugins(
            listOf(
                BackupPlugin("Somewhere", "1.0.0", isEnabled = true, links = listOf("https://a.example/x.js"), code = "'use strict';\n\"\\\u2028\""),
                BackupPlugin("雨", "2", isEnabled = false, links = emptyList(), code = "x"),
            ),
            listOf(BackupPluginSource("Mine", "https://a.example/list.json")),
            aliases = mapOf("雨 Music" to "雨"),
            pages = mapOf("雨" to PageFormat.of("https://a.example/#/song?id={id}", "songmid")!!),
        ),
    )

    private fun text(data: BackupData) = ByteArrayOutputStream().also { BackupFile.write(data, it) }.toString("UTF-8")
    private fun read(text: String) = BackupFile.read(text.toByteArray().inputStream())

    @Test
    fun `what is written is read back`() {
        val read = (read(text(full)) as BackupReadResult.Read).data
        assertEquals(full.settings.toString(), read.settings.toString())
        assertEquals(full.copy(settings = null), read.copy(settings = null))
        BackupSection.entries.forEach { left ->
            val part = full.copy(
                tags = full.tags.takeIf { left == BackupSection.Tags },
                appTags = full.appTags.takeIf { left == BackupSection.Tags }.orEmpty(),
                presets = full.presets.takeIf { left == BackupSection.Presets },
                plays = full.plays.takeIf { left == BackupSection.Plays },
                matches = full.matches.takeIf { left == BackupSection.Matches },
                playlists = full.playlists.takeIf { left == BackupSection.Playlists },
                settings = full.settings.takeIf { left == BackupSection.Settings },
                plugins = full.plugins.takeIf { left == BackupSection.Plugins },
                artists = listOf(BackupArtist("A", listOf("B"))).takeIf { left == BackupSection.Artists },
            )
            assertEquals(setOf(left), (read(text(part)) as BackupReadResult.Read).data.sections)
        }
    }

    /** An app from before the plugins and matches skips what it doesn't know; here that is done by other names. */
    @Test
    fun `an app that knows no plugins or matches reads the rest, or says that it is too old`() {
        val text = text(full)
        assertEquals(1, JSONObject(text).getInt("version"))
        val older = text.replace("\"plugins\"", "\"unknown\"").replace("\"pluginSources\"", "\"unknown too\"")
            .replace("\"matches\"", "\"and this\"").replace("\"pluginAliases\"", "\"and that\"")
            .replace("\"songPages\"", "\"that too\"").replace("\"playlists\"", "\"these too\"")
        val read = (read(older) as BackupReadResult.Read).data
        assertEquals(full.copy(settings = null, plugins = null, matches = null, playlists = null), read.copy(settings = null))
        val withoutAliases = (read(text.replace("\"pluginAliases\"", "\"unknown\"")) as BackupReadResult.Read).data
        assertEquals("a file from before there were any", full.plugins!!.copy(aliases = emptyMap()), withoutAliases.plugins)
        val withoutPages = full.plugins.copy(pages = emptyMap())
        // Neither a file from before there were any, nor one with some that may not be used is refused.
        for (changed in listOf(text.replace("\"songPages\"", "\"unknown\""), text.replace("https://a.example/#/", "file://a.example/"), text.replace("songmid", "title"))) {
            assertNotEquals(text, changed)
            assertEquals(withoutPages, (read(changed) as BackupReadResult.Read).data.plugins)
        }

        fun version(data: BackupData) = JSONObject(text(data)).getInt("version")
        val matches = BackupData(full.createdAt, songs = full.songs, matches = full.matches)
        assertEquals("one it refuses as newer", 2, version(BackupData(full.createdAt, plugins = full.plugins)))
        assertEquals(2, version(matches))
        assertEquals(2, version(matches.copy(plugins = full.plugins, playlists = full.playlists)))
        assertEquals("with something for it", 1, version(matches.copy(plays = full.plays)))
    }

    /** One from before artists knows only tags in a rule: to it the file would be damaged. */
    @Test
    fun `an app that knows no artists in presets says that it is too old, but only when there are any`() {
        fun withRule(vararg rule: BackupRule) =
            BackupData(full.createdAt, presets = listOf(BackupPreset("Luo", createdAt = 7, pinned = false, cover = null, rule = rule.toList())))
        val artist = BackupRule(null, null, TagFilterState.Include, artist = "罗大佑 \"x\"")
        val data = withRule(artist, BackupRule("Live", null, TagFilterState.Exclude))
        val text = text(data)
        assertEquals(3, JSONObject(text).getInt("version"))
        assertEquals(data, (read(text) as BackupReadResult.Read).data)
        assertEquals(1, JSONObject(text(withRule(BackupRule("Live", null, TagFilterState.Exclude)))).getInt("version"))
        for (broken in listOf(text.replace("罗大佑 \\\"x\\\"", " "), text.replace("\"artist\":", "\"tag\":\"Live\",\"artist\":"), text.replace("\"artist\":", "\"x\":"))) {
            assertNotEquals(text, broken)
            assertEquals(BackupReadResult.Damaged, read(broken))
        }
    }

    /** One from before artists had several names would skip them, and give a preset the songs of one name alone. */
    @Test
    fun `an app that knows no artists with several names says that it is too old, but only when there are any`() {
        fun version(data: BackupData) = JSONObject(text(data)).getInt("version")
        val luo = BackupArtist("罗大佑", listOf("Lo Ta-You", "Luo \"Da\" You"))
        val data = full.copy(artists = listOf(luo), settings = null)
        assertEquals(4, version(data))
        assertEquals(data, (read(text(data)) as BackupReadResult.Read).data)

        // The section is ticked by default, and most have nobody in it.
        assertEquals(1, version(full.copy(artists = emptyList())))
        assertEquals(2, version(BackupData(full.createdAt, plugins = full.plugins, artists = emptyList())))
        val nobody = BackupData(full.createdAt, artists = emptyList())
        assertEquals("nothing else in it for an older app", 4, version(nobody))
        assertEquals(nobody, (read(text(nobody)) as BackupReadResult.Read).data)
        for (broken in listOf(text(data).replace("\"罗大佑\"", "\" \""), text(data).replace("\"Lo Ta-You\"", "\"\""), text(data).replace("\"Lo Ta-You\"", "{}"))) {
            assertEquals(BackupReadResult.Damaged, read(broken))
        }
    }

    /** As the app wrote them while the user could comment on songs. */
    @Test
    fun `comments in an old file are skipped, whatever is in them`() {
        fun withComments(data: BackupData, comments: String) = text(data).trimEnd().removeSuffix("}") + ",\"comments\":$comments}"
        val one = """[{"song":1,"createdAt":300,"text":"雨 \"\\\n 🎵"}]"""
        for (comments in listOf(one, "[]", """[{"song":99,"createdAt":0,"text":" ","x":[1]}]""", "7")) {
            val read = (read(withComments(full, comments)) as BackupReadResult.Read).data
            assertEquals(comments, full.copy(settings = null), read.copy(settings = null))
        }
        assertEquals("cut short", BackupReadResult.Damaged, read(withComments(full, one).dropLast(2)))

        val alone = withComments(BackupData(full.createdAt, songs = full.songs), one)
        assertEquals("nothing else in it", BackupReadResult.Outdated, read(alone))
    }

    @Test
    fun `a line for each song, tag and preset`() {
        val lines = text(full).lines()
        assertEquals(1, lines.count { "\"title\":\"Sea\"" in it && "\"card\":\"1234-ABCD\"" in it && "\"path\":\"Music/Sea.flac\"" in it })
        assertEquals(1, lines.count { "\"name\":\"Calm\"" in it && "\"songs\":[1,2]" in it })
    }

    @Test
    fun `a file cut short anywhere is damaged or no backup, never half a backup`() {
        val text = text(full).trimEnd()
        for (end in 0 until text.length) {
            val result = read(text.take(end))
            assertTrue("cut at $end: $result", result == BackupReadResult.Damaged || result == BackupReadResult.NotBackup)
        }
        assertEquals(BackupReadResult.Damaged, read(text.dropLast(1)))
        assertEquals(BackupReadResult.Damaged, read("$text x"))
    }

    @Test
    fun `other files are told apart`() {
        listOf("", "hello", "[]", "{}", """{"musicSheets": [{"id": 1}]}""", """{"format":"tagtunes-prompts","version":1}""", "\u0000\u0001").forEach {
            assertEquals(it, BackupReadResult.NotBackup, read(it))
        }
        assertEquals(BackupReadResult.NotBackup, BackupFile.read(byteArrayOf(-1, -40, -1, -32).inputStream()))
        assertEquals(BackupReadResult.Newer, read("""{"format":"tagtunes-backup","version":5,"tags":"something else"}"""))
        assertEquals(BackupReadResult.Newer, read("""{"version":5,"format":"tagtunes-backup"}"""))
        assertEquals("nothing in it", BackupReadResult.Damaged, read("""{"format":"tagtunes-backup","version":1}"""))
    }

    @Test
    fun `what is new in a later version of the same format is skipped`() {
        val text = text(full).replaceFirst("\"songs\":", "\"later\":{\"x\":[1]},\"songs\":").replace("\"group\":", "\"color\":\"red\",\"group\":")
        assertNotEquals(text(full), text)
        assertEquals(full.tags, (read(text) as BackupReadResult.Read).data.tags)
    }

    @Test
    fun `a file that doesn't hold together is damaged`() {
        fun damaged(from: String, to: String) {
            val text = text(full)
            assertTrue(from, from in text)
            assertEquals("$from -> $to", BackupReadResult.Damaged, read(text.replace(from, to)))
        }
        damaged("\"songs\":[1,2]", "\"songs\":[1,3]")
        damaged("\"hidden_from_tagi\",\"songs\":[2]", "\"hidden_from_tagi\",\"songs\":[3]")
        damaged("\"appTag\":\"later\",", "")
        damaged("\"parents\":[\"Mood\"]", "\"parents\":[\"Gone\"]")
        damaged("\"id\":2", "\"id\":1")
        damaged("\"cover\":1", "\"cover\":9")
        damaged("\"require\"", "\"maybe\"")
        damaged("\"name\":\"Calm\"", "\"name\":\" \"")
        damaged("\"name\":\"Calm\"", "\"name\":\"\u200Duntagged\"")
        damaged("\"name\":\"Calm\"", "\"name\":\"\u200Dartist/-1000\"")
        damaged("[150,9,0,1]", "[150,9]")
        damaged("[150,9,0,1]", "[150,-9,0,1]")
        damaged("[150,9,0,1]", "[150,\"x\",0,1]")
        damaged("\"size\":7", "\"size\":{}")
        damaged("\"song\":2,\"platform\"", "\"song\":3,\"platform\"")
        damaged("\"song\":2,\"platform\"", "\"platform\"")
        damaged("\"platform\":\"Somewhere\",\"id\"", "\"platform\":\" \",\"id\"")
        damaged("\"id\":\"7\"", "\"id\":\"\"")
        damaged("\"title\":\"雨\"", "\"title\":\"${"a".repeat(501)}\"")
        damaged("\"duration\":215000,\"createdAt\"", "\"duration\":-1,\"createdAt\"")
        damaged("\"createdAt\":600", "\"createdAt\":0")
        damaged("\"{\\\"id\\\":7}\"", "\"[7]\"")
        damaged("\"{\\\"id\\\":7}\"", "\"{\\\"id\\\":\"")
        damaged("\"{\\\"id\\\":7}\"", "\"{\\\"id\\\":\\\"${"a".repeat(8192)}\\\"}\"")
        damaged("\"name\":\"雨 Music\"", "\"name\":\"\"")
        damaged("[\"7\",2,\"placed\"]", "[\"7\",3,\"placed\"]")
        damaged("[\"7\",2,\"placed\"]", "[\"8\",2,\"placed\"]")
        damaged("[\"7\",2,\"placed\"]", "[\"7\",2]")
        damaged("https://a.example/2", "雨 https://a.example/list?id=1")
        damaged("https://a.example/2", "a".repeat(2_001))
        damaged("\"songCount\":30", "\"songCount\":-1")
        val later = read(text(full).replace("[\"7\",2,\"placed\"]", "[\"7\",2,\"something later\"]")) as BackupReadResult.Read
        assertEquals(full.playlists!![0].songs.drop(1), later.data.playlists!![0].songs)
    }

    @Test
    fun `numbers that are none, or too large for one, are damage among the settings too`() {
        fun settings(value: String) = read("""{"format":"tagtunes-backup","version":1,"settings":{"a":$value,"b":[$value]}}""")
        assertTrue(settings("1.5e3") is BackupReadResult.Read)
        listOf("NaN", "-Infinity", "1e999", "-1e999").forEach { assertEquals(it, BackupReadResult.Damaged, settings(it)) }
        assertEquals(BackupReadResult.Damaged, read("""{"format":"tagtunes-backup","version":1,"settings":{"b":[1e999]}}"""))
    }

    @Test(expected = IOException::class)
    fun `a file that can't be read says so`() {
        BackupFile.read(object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        })
    }
}
