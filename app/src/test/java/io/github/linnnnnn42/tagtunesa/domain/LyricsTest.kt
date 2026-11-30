package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.library.MetadataReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {

    @Test
    fun `bilingual lines sharing a timestamp are merged`() {
        // Format found in the device's ogg files (Vorbis LYRICS tag).
        val raw = """
            [ti:My Lover Lies Under]
            [ar:Cherry Ghost]
            [00:00.00]My Lover Lies Under - Cherry Ghost
            [00:00.42]Through the shadows of the old high rise
            [00:00.42]穿过老旧的高楼大厦的影子
            [00:06.83]
            [00:07.99]Cross the footnotes of self sacrifice
            [00:07.99]越过自我牺牲的脚注
        """.trimIndent()

        val lyrics = LrcParser.parse(raw) as Lyrics.Synced
        assertEquals(
            listOf(
                LyricLine(0, "My Lover Lies Under - Cherry Ghost"),
                LyricLine(420, "Through the shadows of the old high rise", translations = listOf("穿过老旧的高楼大厦的影子")),
                LyricLine(6830, ""),
                LyricLine(7990, "Cross the footnotes of self sacrifice", translations = listOf("越过自我牺牲的脚注")),
            ),
            lyrics.lines,
        )
        assertEquals("Through the shadows of the old high rise\n穿过老旧的高楼大厦的影子", lyrics.lines[1].displayText)
    }

    @Test
    fun `inline word timing with pronunciation and translation`() {
        val raw = """
            [00:00.163]原[00:00.171]唱[00:00.178]：[00:00.185]Mongol[00:00.193]800[00:00.230]
            [00:00.163]ge n sho u : Mongol 800
            [00:00.435]広[00:01.163]い[00:01.451]宇[00:01.691]宙
            [00:00.435]hi ro i u chu u
            [00:00.435]浩瀚的宇宙
            [00:05.265]あ[00:05.500] [00:05.600]な[00:05.700]
            [00:05.265]Anata
            [00:05.265]a na
        """.trimIndent()
        val lines = (LrcParser.parse(raw) as Lyrics.Synced).lines

        assertEquals("原唱：Mongol800", lines[0].text)
        assertEquals("ge n sho u : Mongol 800", lines[0].pronunciation)
        assertEquals(LyricWord(185, 193, "Mongol"), lines[0].words[3])
        assertEquals(emptyList<String>(), lines[0].translations)

        assertEquals("広い宇宙", lines[1].text)
        assertEquals(listOf(LyricWord(435, 1163, "広"), LyricWord(1163, 1451, "い"), LyricWord(1451, 1691, "宇")), lines[1].words.take(3))
        // The last word has no closing tag: it ends when the next line starts.
        assertEquals(LyricWord(1691, 5265, "宙"), lines[1].words.last())
        assertEquals("hi ro i u chu u", lines[1].pronunciation)
        assertEquals(listOf("浩瀚的宇宙"), lines[1].translations)

        // Order doesn't matter, and a capitalised word missing from the original is a translation.
        assertEquals("あ な", lines[2].text)
        assertEquals("a na", lines[2].pronunciation)
        assertEquals(listOf("Anata"), lines[2].translations)
        assertEquals("広い宇宙\n浩瀚的宇宙", lines[1].displayText)
    }

    @Test
    fun `enhanced lrc word timing and offset`() {
        val raw = "[offset:100]\n[00:01.00]<00:01.00>one <00:01.50>two<00:02.00>\n[00:03.00]next"
        val lines = (LrcParser.parse(raw) as Lyrics.Synced).lines
        assertEquals("one two", lines[0].text)
        assertEquals(listOf(LyricWord(900, 1400, "one "), LyricWord(1400, 1900, "two")), lines[0].words)
        assertEquals(2900, lines[1].timeMs)
    }

    @Test
    fun `pronunciation detection`() {
        assertTrue(LrcParser.isPronunciation("nei5 hou2", "你好"))
        assertTrue(LrcParser.isPronunciation("nǐ hǎo", "你好"))
        assertTrue(LrcParser.isPronunciation("sa rang hae", "사랑해"))
        assertFalse(LrcParser.isPronunciation("I love you", "愛してる"))
        assertFalse(LrcParser.isPronunciation("hello", "hello there"))
        assertFalse(LrcParser.isPronunciation("你好", "你好"))
    }

    @Test
    fun `time tag variants, repeated tags and offset`() {
        val raw = "[offset:+500]\n[00:01:50]colon\n[01:02.3]one digit\n[00:10.123][00:20.000]chorus <00:20.50>word"
        val lines = (LrcParser.parse(raw) as Lyrics.Synced).lines
        assertEquals(
            listOf(
                LyricLine(1000, "colon"),
                LyricLine(9623, "chorus word"),
                LyricLine(19500, "chorus word"),
                LyricLine(61800, "one digit"),
            ),
            lines,
        )
    }

    @Test
    fun `plain lyrics and empty input`() {
        assertEquals(Lyrics.Plain("hello\nworld"), LrcParser.parse("[ar:x]\nhello\nworld\n"))
        assertEquals(Lyrics.None, LrcParser.parse("   "))
        assertEquals(Lyrics.None, LrcParser.parse(null))
    }

    @Test
    fun `current index follows playback position`() {
        val lines = listOf(LyricLine(1000, "a"), LyricLine(2000, "b"), LyricLine(3000, "c"))
        assertEquals(-1, LrcParser.currentIndex(lines, 999))
        assertEquals(0, LrcParser.currentIndex(lines, 1000))
        assertEquals(1, LrcParser.currentIndex(lines, 2999))
        assertEquals(2, LrcParser.currentIndex(lines, 100_000))
        assertEquals(-1, LrcParser.currentIndex(emptyList(), 5))
    }

    @Test
    fun `instrumental detection`() {
        // Format found in the device's flac files.
        val instrumental = LrcParser.parse("[00:00:00]此歌曲为没有填词的纯音乐，请您欣赏")
        assertTrue(LyricsText.isInstrumental(instrumental))
        assertEquals(LyricsText.INSTRUMENTAL, LyricsText.searchText(instrumental))

        val song = LrcParser.parse((1..20).joinToString("\n") { "[00:%02d.00]line $it".format(it) })
        assertFalse(LyricsText.isInstrumental(song))
        assertTrue(LyricsText.searchText(song)!!.startsWith("line 1 line 2"))
        assertEquals(null, LyricsText.searchText(Lyrics.None))
    }

    @Test
    fun `sylt payload round-trips to lrc`() {
        // encoding 3 (UTF-8): text \0 timestamp(4 bytes BE)
        val payload = byteArrayOf(*"Hi".toByteArray(), 0, 0, 0, 0x03, 0xE8.toByte(), *"你好".toByteArray(), 0, 0, 0, 0x07, 0xD0.toByte())
        val entries = MetadataReader.parseSylt(payload, 3)
        assertEquals(listOf(LyricLine(1000, "Hi"), LyricLine(2000, "你好")), entries)
        assertEquals("[00:01.00]Hi\n[00:02.00]你好", LrcParser.toLrc(entries))
    }

    @Test
    fun `text decoding handles utf8 bom and gbk`() {
        assertEquals("歌词", MetadataReader.decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "歌词".toByteArray()))
        assertEquals("歌词", MetadataReader.decodeText("歌词".toByteArray(charset("GBK"))))
    }
}
