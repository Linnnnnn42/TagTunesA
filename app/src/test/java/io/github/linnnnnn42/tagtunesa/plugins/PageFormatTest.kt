package io.github.linnnnnn42.tagtunesa.plugins

import io.github.linnnnnn42.tagtunesa.plugins.PageFormat.Search
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PageFormatTest {
    private fun song(id: String, vararg fields: Pair<String, Any>) = PlatformSong(
        id, "Rain 2024", "Singer", "Weather", null, null, null,
        JSONObject(mapOf("id" to id, "title" to "Rain 2024", *fields)).toString(),
    )

    private val rain = song("186001")
    private val sea = song("77")

    private fun format(pasted: String, song: PlatformSong = rain): PageFormat? = (PageFormat.search(pasted, song) as? Search.Found)?.format
    private fun link(pasted: String, song: PlatformSong = rain): String? = format(pasted, song)?.link

    @Test
    fun `the id is found in the path, the parameters or the fragment, and only what it needs is kept`() {
        for ((pasted, link) in mapOf(
            "https://a.example/song/186001" to "https://a.example/song/{id}",
            "http://a.example:8080/song/186001/" to "http://a.example:8080/song/{id}/",
            "https://a.example/song/186001.html?from=me#comments" to "https://a.example/song/{id}.html",
            "https://a.example/song?userid=42&id=186001&share=xyz" to "https://a.example/song?id={id}",
            "https://a.example/?186001" to "https://a.example/?{id}",
            "https://a.example/?token=1#/song?id=186001&uid=9" to "https://a.example/#/song?id={id}",
            "https://a.example/#/song/186001?uid=9" to "https://a.example/#/song/{id}",
            "https://a.example/song/#hash=186001&album_id=5" to "https://a.example/song/#hash={id}",
            "https://a.example/play?id=186001&uid=9#/song?uid=9" to "https://a.example/play?id={id}#/song",
            "https://a.example/song/186001?id=186001" to "https://a.example/song/{id}?id={id}",
        )) {
            assertEquals(pasted, link, link(pasted))
        }
        assertEquals("https://a.example/song/77", format("https://a.example/song/186001")!!.addressOf(sea))
    }

    @Test
    fun `a part of something else and a short id are not it`() {
        for (pasted in listOf(
            "https://a.example/song/1860012", "https://a.example/song/x186001", "https://a.example/rain-186001",
            "https://186001.example/song", "https://a.example/song?id186001=1", "https://a.example/s/AbCd",
        )) {
            assertEquals(pasted, Search.NoId, PageFormat.search(pasted, rain))
        }
        assertEquals(Search.NoId, PageFormat.search("https://a.example/page/77", sea))
    }

    @Test
    fun `another field may be the id, but not what is about something else`() {
        val song = song("186001", "songmid" to "003aBc", "num" to 5_550_001, "albumId" to 990_001, "songName" to "Rainy", "page" to "//a.example", "x" to "Singer")
        val byText = format("https://a.example/detail/003aBc?num=1", song)!!
        assertEquals("songmid", byText.field)
        assertEquals("num", format("https://a.example/detail/5550001", song)!!.field)
        assertEquals("the id goes first", "id", format("https://a.example/003aBc/186001", song)!!.field)
        assertEquals("then the longest", "num", format("https://a.example/003aBc/5550001", song)!!.field)
        for (other in listOf("990001", "Rainy", "Singer")) assertNull(other, link("https://a.example/$other", song))
        // The file has the same id as the song here, but not everywhere.
        assertEquals("songmid", format("https://a.example/0a0a", song("186001", "file" to "0a0a", "songmid" to "0a0a"))!!.field)

        assertEquals("https://a.example/detail/9z", byText.addressOf(song("1", "songmid" to "9z")))
        for (lacking in listOf(song("186001"), song("1", "songmid" to ""), song("1", "songmid" to 0), song("1", "songmid" to ".."), song("1", "songmid" to 1.5))) {
            assertNull(byText.addressOf(lacking))
        }
        assertNull(byText.addressOf(song.copy(raw = "no object")))
    }

    @Test
    fun `another song's link or a short one is not taken for this one's by a word in it`() {
        val song = song("186001", "type" to "song", "kind" to "track", "quality" to "320k", "code" to "x-1234")
        for (pasted in listOf(
            "https://a.example/song/999999", "https://a.example/song/AbCd", "https://a.example/track/999999", "https://a.example/320k/999999",
        )) {
            assertEquals(pasted, Search.NoId, PageFormat.search(pasted, song))
        }
        assertEquals(
            PageFormat.of("https://a.example/song/{id}"),
            format("https://b.example/x-1234 https://a.example/song/186001", song),
        )
    }

    @Test
    fun `the link is taken out of what is around it`() {
        assertEquals("https://a.example/song/{id}", link("分享 Singer 的《Rain 2024》:https://a.example/song/186001。（来自某应用）"))
        assertEquals("https://a.example/song/{id}", link("Listen (https://a.example/song/186001)."))
        assertEquals("https://b.example/{id}", link("get the app: https://a.example/app\nhttps://b.example/186001 now"))
        assertEquals("HTTPS://A.example/{id}", link("HTTPS://A.example/186001"))
        for (none in listOf("", "186001", "a.example/song/186001", "ftp://a.example/186001", "https://", "https://me:pass@a.example/186001")) {
            assertEquals(none, Search.NoLink, PageFormat.search(none, rain))
        }
    }

    @Test
    fun `what is special in an address is encoded, and known when it is`() {
        val odd = song("a/b+雨&c")
        val format = format("https://a.example/song?id=a%2Fb%2B%E9%9B%A8%26c", odd)!!
        assertEquals("https://a.example/song?id={id}", format.link)
        assertEquals("https://a.example/song?id=a%2Fb%2B%E9%9B%A8%26c", format.addressOf(odd))
        assertEquals("https://a.example/song?id=x%20y%23%3F", format.addressOf(song("x y#?")))
        assertEquals("nothing is made of what can't be read", Search.NoId, PageFormat.search("https://a.example/%zz%1", rain))
    }

    @Test
    fun `only a web address with a place for the id is a format`() {
        assertNotNull(PageFormat.of("https://a.example/song_{id}?type=1", "hash"))
        for (link in listOf(
            "https://a.example/song", "{id}", "ftp://a.example/{id}", "javascript:alert({id})", "https://{id}.example/", "https://{id}", "https:///{id}",
            "https://me@a.example/{id}", "https://a.example\\@b.example/{id}", "https://a.example/{id}/{x}", "https://a.example/{id} x",
            "https://a.example/{id}\n", "https://a.example/雨/{id}", "https://a.example/{id}" + "x".repeat(1_000),
        )) {
            assertNull(link, PageFormat.of(link))
        }
        for (field in listOf("", " ", "title", "albumId", "x".repeat(101))) assertNull(field, PageFormat.of("https://a.example/{id}", field))
    }
}
