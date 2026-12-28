package io.github.linnnnnn42.tagtunesa.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Versions, addresses, and what a sync offers of the lists it read. */
class PluginListsTest {
    private val source = PluginSource("Mine", "https://a.example/list.json")

    private fun plugin(platform: String, version: String, link: String? = null, settled: Map<String, String> = emptyMap()) = InstalledPlugin(
        id = "id-$platform",
        info = PluginAnswers.info("""{"platform":"$platform","version":"$version"}"""),
        links = listOfNotNull(link),
        hash = "0",
        settled = settled,
    )

    private fun offers(state: PluginsState, vararg listed: ListedPlugin) = PluginLists.offers(listOf(source to listed.toList()), state)

    @Test
    fun versionsAreComparedByTheirNumbers() {
        listOf("0.9" to "0.10", "1.0" to "1.0.1", "v1.2.3" to "1.2.4", "1.0.0-beta.2" to "1.0.0-beta.10", "1.0.0-rc" to "1.0.0", "20261228" to "202612281200",
            "2024-9-1" to "2024-10-1", "2024-09-30" to "2024-10-1", "2024-9-1" to "2024-9-1-2", "1.0-beta9" to "1.0-beta10")
            .forEach { (old, new) ->
                assertTrue("$old < $new", PluginVersions.isNewer(new, old))
                assertFalse("$new < $old", PluginVersions.isNewer(old, new))
            }
        listOf("1.0" to "1.0.0", "1.0.0+a" to "1.0.0+b", "latest" to "1.0", "1.0" to "", "1.0" to null)
            .forEach { (one, other) ->
                assertFalse("$one, $other", PluginVersions.isNewer(one, other) || PluginVersions.isNewer(other, one))
            }
    }

    @Test
    fun listsAreReadAsTheyAreFound() {
        val list = """{"desc": "x", "plugins": [
            {"name": "A", "url": "https://b.example/a.js", "version": "1.0"}, {"name": "Again", "url": "https://b.example/a.js"},
            {"url": "sub/b.js", "version": 2}, {"name": "No address"}, {"name": "Odd", "url": "file:///etc/hosts"}, 7]}"""
        assertEquals(
            listOf(ListedPlugin("A", "https://b.example/a.js", "1.0"), ListedPlugin("b", "https://a.example/sub/b.js", "2")),
            PluginLists.parse(list, source.url),
        )
        assertEquals(emptyList<ListedPlugin>(), PluginLists.parse("""{"plugins": []}""", source.url))
        listOf("", "[]", "{}", """{"plugins": 1}""", "module.exports = {}", "<html></html>").forEach {
            assertNull(it, PluginLists.parse(it, source.url))
        }
    }

    @Test
    fun onlyHttpAndHttpsAreAddresses() {
        assertEquals("https://a.example/x.js", PluginLists.addressOf(" https://A.example/x.js "))
        assertEquals("http://a.example/", PluginLists.addressOf("http://a.example"))
        assertEquals("https://a.example/x.js", PluginLists.addressOf("a.example/x.js"))
        listOf("", "ftp://a.example/", "file:///x.js", "content://x/y", "two words").forEach { assertNull(it, PluginLists.addressOf(it)) }
    }

    @Test
    fun updatesComeFirstAndNewOnesTickedUnlessLeftOut() {
        val state = PluginsState(
            plugins = listOf(
                plugin("Old", "1.0", link = "https://b.example/old.js"), plugin("Same", "1.0"), plugin("Later", "2.0"), plugin("Elsewhere", "1.0"),
            ),
            leftOut = setOf("Left", "https://b.example/deleted.js"),
        )
        val offers = offers(
            state,
            ListedPlugin("New", "https://b.example/new.js", "1.0"),
            ListedPlugin("Left", "https://b.example/left.js", "1.0"),
            ListedPlugin("Deleted", "https://b.example/deleted.js", null),
            ListedPlugin("Elsewhere", "https://b.example/elsewhere.js", "1.1"),
            ListedPlugin("Old", "https://b.example/another.js", "9.0"),
            ListedPlugin("Old", "https://b.example/old.js", "1.1"),
            ListedPlugin("Same", "https://b.example/same.js", "1.0"),
            ListedPlugin("Later", "https://b.example/later.js", "1.9"),
        )
        assertEquals(
            listOf("Old" to true, "Elsewhere" to false, "New" to true, "Left" to false, "Deleted" to false),
            offers.map { it.listed.name to it.isTicked },
        )
        assertEquals(listOf("Old", "Elsewhere", null, null, null), offers.map { it.installed?.platform })
        assertEquals("1.1", offers.first().listed.version)
        assertEquals(listOf("Elsewhere"), offers.filter { it.isReplacing }.map { it.listed.name })
    }

    @Test
    fun aPluginIsKnownByItsAddressWhateverTheListCallsIt() {
        val url = "https://b.example/a.js"
        val state = PluginsState(plugins = listOf(plugin("Platform", "1.0", link = url)))
        assertEquals("Platform", offers(state, ListedPlugin("Fancy name", url, "1.1")).single().installed?.platform)
        assertEquals(emptyList<PluginOffer>(), offers(state, ListedPlugin("Fancy name", url, "1.0")))
    }

    @Test
    fun aVersionThatWasNoneIsNotOfferedAgain() {
        val url = "https://b.example/a.js"
        val state = PluginsState(plugins = listOf(plugin("A", "1.0", settled = mapOf(url to "1.1"))))
        assertEquals(emptyList<PluginOffer>(), offers(state, ListedPlugin("A", url, "1.1")))
        assertEquals(1, offers(state, ListedPlugin("A", url, "1.2")).size)
    }

    @Test
    fun ofSeveralSourcesTheNewestIsOfferedOnce() {
        val other = PluginSource("Other", "https://c.example/list.json")
        val offer = PluginLists.offers(
            listOf(
                source to listOf(ListedPlugin("A", "https://b.example/1.js", "1.0")),
                other to listOf(ListedPlugin("A", "https://b.example/2.js", "1.1"), ListedPlugin("A", "https://b.example/3.js", "1.1")),
            ),
            PluginsState(),
        ).single()
        assertEquals("https://b.example/2.js" to "Other", offer.listed.url to offer.source)
    }
}
