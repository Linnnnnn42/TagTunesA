package io.github.linnnnnn42.tagtunesa.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformPlacesTest {
    private val all = PluginMethod.entries.toSet()

    private fun plugin(
        platform: String,
        methods: Set<PluginMethod> = all,
        isEnabled: Boolean = true,
        types: Set<PlatformType>? = null,
    ) = InstalledPlugin(
        id = "id-$platform", hash = "h", isEnabled = isEnabled,
        info = PluginInfo(platform, "1", null, null, null, methods, types, emptyList(), emptyList(), emptyList()),
    )

    private fun on(platform: String) = SongOnPlatform(platform, PlatformSong("on $platform", "t", "a", "", null, null, null, "{}"))

    private fun PluginsState.places(vararg platforms: String, method: PluginMethod? = null) =
        placesOf(platforms.map(::on), method).map { it.plugin.platform to it.song.id }

    @Test
    fun `the platforms come in the order of the plugins, those that can't be asked left out`() {
        val state = PluginsState(
            listOf(plugin("B"), plugin("off", isEnabled = false), plugin("A"), plugin("no lyrics", methods = setOf(PluginMethod.Search))),
        )
        val matched = arrayOf("A", "gone", "no lyrics", "off", "B")
        assertEquals(listOf("B" to "on B", "A" to "on A", "no lyrics" to "on no lyrics"), state.places(*matched))
        assertEquals(listOf("B" to "on B", "A" to "on A"), state.places(*matched, method = PluginMethod.Lyrics))
        assertEquals(listOf("A" to "on A", "B" to "on B"), state.ordered(listOf("id-A", "id-B")).places("A", "B"))
        assertEquals(emptyList<Any>(), state.places())
    }

    @Test
    fun `another name leads to the plugin the user said, unless there is one of that name`() {
        val state = PluginsState(listOf(plugin("A"), plugin("B"))).withAlias("A音乐", "A").withAlias("Gone", "C")
        assertEquals(listOf("A" to "on A音乐"), state.places("A音乐", "Gone"))
        assertEquals("A音乐", state.placesOf(listOf(on("A音乐"))).single().platform)
        assertEquals("its own platform goes first", listOf("A" to "on A"), state.places("A音乐", "A"))
        assertEquals(listOf("A音乐"), state.aliasesOf("A"))

        val both = state.copy(plugins = state.plugins + plugin("A音乐", isEnabled = false))
        assertEquals("not even when that is off", emptyList<Any>(), both.places("A音乐"))
        assertEquals(emptyList<String>(), both.aliasesOf("A"))
        assertNull(state.copy(aliases = emptyMap()).pluginFor("A音乐"))
        // No chains, and none to itself.
        assertNull(state.withAlias("X", "A音乐").pluginFor("X"))
        assertEquals(state, state.withAlias("A", "A"))
    }

    @Test
    fun `where there is room for one name, it is that of the first plugin`() {
        val state = PluginsState(listOf(plugin("B", isEnabled = false), plugin("A"))).withAlias("A音乐", "A")
        assertEquals("B", state.firstOf(listOf("gone", "A", "B")))
        assertEquals("A音乐", state.firstOf(listOf("gone", "A音乐")))
        assertEquals("its own name goes first", "A", state.firstOf(listOf("A音乐", "A")))
        assertEquals("gone", state.firstOf(listOf("gone")))
        assertNull(state.firstOf(emptyList()))
    }

    @Test
    fun `what pages are called holds for all names of a platform, with or without its plugin`() {
        val (one, other) = listOf("one", "other").map { PageFormat.of("https://a.example/$it/{id}")!! }
        val state = PluginsState(listOf(plugin("A"))).withAlias("A音乐", "A").withPage("A音乐", one).withPage("Gone", other)
        assertEquals(listOf(one, one, other, null), listOf("A", "A音乐", "Gone", "B").map(state::pageOf))
        val without = state.copy(plugins = emptyList())
        assertEquals(listOf(one, one, other, null), listOf("A", "A音乐", "Gone", "B").map(without::pageOf))
        val both = state.copy(plugins = state.plugins + plugin("A音乐"))
        assertEquals("another platform after all", listOf(one, null), listOf("A", "A音乐").map(both::pageOf))

        // Kept before it was known to be the same platform.
        val later = PluginsState(listOf(plugin("A"))).withPage("A音乐", one).withAlias("A音乐", "A")
        assertEquals(listOf(one, one), listOf("A", "A音乐").map(later::pageOf))
        assertEquals("one for all names", mapOf("A" to other), later.withPage("A音乐", other).pages)
        assertEquals(emptyMap<String, PageFormat>(), later.withPage("A", null).pages)

        val many = (1..250).fold(state) { all, i -> all.withPage("P$i", one) }
        assertEquals(200, many.pages.size)
        assertEquals(one, many.pageOf("P250"))
        for (name in listOf(" ", "x".repeat(501))) assertEquals(state, state.withPage(name, one))
    }

    @Test
    fun `the first that can look for songs does`() {
        val state = PluginsState(
            listOf(
                plugin("off", isEnabled = false),
                plugin("lyrics", types = setOf(PlatformType.Lyrics)),
                plugin("none", methods = setOf(PluginMethod.Lyrics)),
                plugin("may", types = null),
                plugin("does", types = setOf(PlatformType.Song)),
            ),
        )
        assertEquals("may", state.finder?.platform)
        assertNull(PluginsState(state.plugins.take(3)).finder)
    }
}
