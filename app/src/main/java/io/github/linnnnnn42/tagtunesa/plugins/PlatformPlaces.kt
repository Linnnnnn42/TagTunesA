package io.github.linnnnnn42.tagtunesa.plugins

/**
 * Where a song can be looked up: [plugin] is to be opened by its id and asked about [song]. That is
 * from the platform its match names, [platform], which is another than the plugin's when the user has
 * said that the two are the same (see [PluginsState.aliases]).
 */
data class PlatformPlace(val plugin: InstalledPlugin, val platform: String, val song: PlatformSong)

/**
 * The plugin that knows the songs of [platform]: the one of that name, or else the one the user
 * said it is, which is never guessed. Also one that is switched off.
 */
fun PluginsState.pluginFor(platform: String): InstalledPlugin? = ofPlatform(platform) ?: aliases[platform]?.let(::ofPlatform)

/** Whether it can be asked now. */
fun InstalledPlugin.supports(method: PluginMethod): Boolean = isEnabled && method in info.methods

/** Whether it can look for songs; one that doesn't say what it can look for may. */
val InstalledPlugin.findsSongs: Boolean
    get() = supports(PluginMethod.Search) && info.searchTypes?.contains(PlatformType.Song) != false

/** The plugins that can read playlists, in the user's order. */
val PluginsState.playlistReaders: List<InstalledPlugin> get() = plugins.filter { it.supports(PluginMethod.ImportPlaylist) }

/** The plugins that can look for songs, in the user's order. */
val PluginsState.finders: List<InstalledPlugin> get() = plugins.filter { it.findsSongs }

/** The plugin that looks for songs unless another is asked for: the first that can. */
val PluginsState.finder: InstalledPlugin? get() = plugins.firstOrNull { it.findsSongs }

/**
 * The places to look up a song that is [matched] on some platforms, in the user's order of the plugins,
 * leaving out those whose plugin isn't there, is off or lacks the [method] (null: whatever it has).
 * Each plugin comes once, with the song of its own platform before that of another name for it.
 */
fun PluginsState.placesOf(matched: List<SongOnPlatform>, method: PluginMethod? = null): List<PlatformPlace> =
    plugins.filter { if (method == null) it.isEnabled else it.supports(method) }.mapNotNull { plugin ->
        val on = matched.filter { pluginFor(it.platform)?.id == plugin.id }
        val first = on.find { it.platform == plugin.platform } ?: on.minByOrNull { it.platform } ?: return@mapNotNull null
        PlatformPlace(plugin, first.platform, first.song)
    }

/**
 * Of the [platforms] a song is matched on, the one to name where there is room for one: whose plugin
 * comes first in the user's order, on or off. Those without a plugin come last.
 */
fun PluginsState.firstOf(platforms: List<String>): String? = platforms.minWithOrNull(
    compareBy({ platform -> pluginFor(platform)?.let(plugins::indexOf) ?: Int.MAX_VALUE }, { pluginFor(it)?.platform != it }),
)
