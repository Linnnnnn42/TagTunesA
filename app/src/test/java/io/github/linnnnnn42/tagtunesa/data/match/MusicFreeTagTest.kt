package io.github.linnnnnn42.tagtunesa.data.match

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * The files are a fifth of a second of silence with the tag as MusicFree has it written, by TagLib: a
 * TXXX frame in ID3, a comment in FLAC and Ogg, an atom of its own ("----") in MP4. They weren't made
 * with the library that reads them here.
 */
class MusicFreeTagTest {
    private fun file(name: String) = File("src/test/resources/musicfree/$name").also { check(it.isFile) }

    private fun parse(item: String, version: String = "1") = MusicFreeTag.parse("""{"v":$version,"item":$item}""", "File title")

    @Test
    fun `the tag is read from every kind of file the library knows`() {
        for (name in listOf("tagged.mp3", "tagged-id3v23.mp3", "tagged.flac", "tagged.ogg", "tagged.m4a", "tagged.wav")) {
            val found = MusicFreeTag.read(file(name), "File title")
            assertNotNull(name, found)
            assertEquals(name, "A音乐", found!!.platform)
            assertEquals(name, "123456789012", found.song.id)
            assertEquals(name, "晴天 🎵", found.song.title)
            assertEquals(name, 200L, found.song.durationMs)
            val raw = JSONObject(found.song.raw)
            assertEquals("the plugin's own fields stay: $name", "AB\"C/D", raw.getString("hash"))
            assertEquals(name, "63888", raw.getJSONObject("extra").getString("copyrightId"))
        }
    }

    @Test
    fun `a file that can't be read has no tag`() {
        // The library has never heard of Opus.
        assertNull(MusicFreeTag.read(file("tagged.opus"), "File title"))
        assertNull(MusicFreeTag.read(File("src/test/resources/musicfree/none.mp3"), "File title"))
    }

    @Test
    fun `what isn't as it should be counts as no tag`() {
        assertNotNull(parse("""{"platform":"A","id":"1","title":"T"}"""))
        assertNull("another version", parse("""{"platform":"A","id":"1","title":"T"}""", version = "2"))
        assertNull("a version in quotes", parse("""{"platform":"A","id":"1","title":"T"}""", version = "\"1\""))
        assertNull("no platform", parse("""{"id":"1","title":"T"}"""))
        assertNull("an empty platform", parse("""{"platform":"  ","id":"1","title":"T"}"""))
        assertNull("no id", parse("""{"platform":"A","title":"T"}"""))
        assertNull("an id that is none", parse("""{"platform":"A","id":{},"title":"T"}"""))
        assertNull("too long", parse("""{"platform":"A","id":"1","title":"T","x":"${"x".repeat(8192)}"}"""))
        assertNull("no item", parse("[]"))
        assertNull(MusicFreeTag.parse("{'v':1}", "T"))
        assertNull(MusicFreeTag.parse("", "T"))
        assertNull("nested too deep", parse("""{"platform":"A","id":"1","x":${"[".repeat(60)}${"]".repeat(60)}}"""))
    }

    @Test
    fun `a number is taken as its text, and a missing title from the file`() {
        assertEquals("42", parse("""{"platform":"A","id":42,"title":"T"}""")!!.song.id)
        val untitled = parse("""{"platform":"A","id":42,"title":{"a":1},"artist":["x"],"duration":"x"}""")!!.song
        assertEquals("File title", untitled.title)
        assertEquals("", untitled.artist)
        assertNull(untitled.durationMs)
    }
}
