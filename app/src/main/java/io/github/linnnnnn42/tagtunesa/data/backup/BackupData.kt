package io.github.linnnnnn42.tagtunesa.data.backup

import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import org.json.JSONObject

/** The parts of a backup, each of which can be left out of the file or of what is restored. */
enum class BackupSection { Tags, Artists, Presets, Plays, Matches, Playlists, Settings, Plugins }

/**
 * What a backup holds. It is about no phone in particular: songs go by numbers of the backup's own,
 * tags, artists and presets by their names. A section that is null isn't in it.
 */
data class BackupData(
    /** When it was made (epoch ms). */
    val createdAt: Long,
    /**
     * All songs of the library, their ids being the backup's own. Also those no section has anything
     * for: whoever restores it has to tell them from their copies that have. Empty when nothing in
     * it is about songs.
     */
    val songs: List<SongTraits> = emptyList(),
    val tags: List<BackupTag>? = null,
    /** The songs of the app's own tags that songs can be given; goes with [tags]. */
    val appTags: List<BackupAppTag> = emptyList(),
    val presets: List<BackupPreset>? = null,
    val plays: List<BackupPlay>? = null,
    val matches: List<BackupMatch>? = null,
    val playlists: List<BackupPlaylist>? = null,
    /** See [SettingsBackup]. */
    val settings: JSONObject? = null,
    val plugins: BackupPlugins? = null,
    /** The artists with several names. */
    val artists: List<BackupArtist>? = null,
) {
    val sections: Set<BackupSection>
        get() = setOfNotNull(
            BackupSection.Tags.takeIf { tags != null },
            BackupSection.Artists.takeIf { artists != null },
            BackupSection.Presets.takeIf { presets != null },
            BackupSection.Plays.takeIf { plays != null },
            BackupSection.Matches.takeIf { matches != null },
            BackupSection.Playlists.takeIf { playlists != null },
            BackupSection.Settings.takeIf { settings != null },
            BackupSection.Plugins.takeIf { plugins != null },
        )

    val taggedSongCount: Int
        get() = tags.orEmpty().flatMapTo(HashSet()) { it.songs }.apply { appTags.forEach { addAll(it.songs) } }.size
}

data class BackupTag(
    val name: String,
    val isGroup: Boolean,
    val createdAt: Long,
    /** The names of the tags right above it. */
    val parents: List<String>,
    /** The songs carrying it directly. */
    val songs: List<Long>,
)

/**
 * The songs with one of the app's own tags. It goes by its [appKey]: its name depends on the
 * language, and a tag of the user's may have the same.
 */
data class BackupAppTag(val appKey: String, val songs: List<Long>) {
    /** Null for one this version of the app doesn't know, or that songs can't be given. */
    val appTag: AppTag? get() = AppTag.entries.firstOrNull { it.key == appKey && it.onSongs }
}

/** An artist by the [name] that is shown, with the other [names] that are under it. */
data class BackupArtist(val name: String, val names: List<String>)

data class BackupPreset(
    val name: String,
    val createdAt: Long,
    val pinned: Boolean,
    /** The song whose cover was picked for it. */
    val cover: Long?,
    val rule: List<BackupRule>,
)

/** One part of a preset's rule: a tag of the user's by its [name], one of the app's own by its [appKey], or an [artist] by a name songs have it by. */
data class BackupRule(val name: String?, val appKey: String?, val state: TagFilterState, val artist: String? = null) {
    val appTag: AppTag? get() = AppTag.entries.firstOrNull { it.key == appKey }
}

/** One listen, see `PlayRecord`. */
data class BackupPlay(
    val song: Long,
    val startedAt: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val counted: Boolean,
)

/** Which song of a [platform] one is, see `SongMatch`. */
data class BackupMatch(
    val song: Long,
    val platform: String,
    val itemId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long?,
    val createdAt: Long,
    /** Up to 8192 characters each, and there may be one for every song and platform. */
    val raw: PackedText,
)

/** A playlist of a [platform] whose songs got the tag called [tag], see `ImportedPlaylist`. */
data class BackupPlaylist(
    val link: String,
    val platform: String,
    val tag: String,
    val songCount: Int,
    val createdAt: Long,
    val songs: List<BackupPlaylistSong>,
)

/** One song of it by its id on the platform. Only what the user said of it goes without a [song]. */
data class BackupPlaylistSong(val itemId: String, val song: Long?, val state: ImportedState)

/**
 * The plugins in the user's order and where they come from, but neither what was filled in for them nor
 * their own data. [aliases] are other names of platforms, with the names of the plugins that know them, and
 * [pages] is what the web pages of platforms' songs are called.
 */
data class BackupPlugins(
    val plugins: List<BackupPlugin>,
    val sources: List<BackupPluginSource>,
    val aliases: Map<String, String> = emptyMap(),
    val pages: Map<String, PageFormat> = emptyMap(),
)

data class BackupPlugin(
    /** What the user is shown before restoring. The [code] says both itself, and has to agree. */
    val platform: String,
    val version: String,
    val isEnabled: Boolean,
    /** Where it came from; none for a file. */
    val links: List<String>,
    val code: String,
)

data class BackupPluginSource(val name: String, val url: String)

/** What restoring does with one plugin of a backup. */
data class PluginPreview(
    val platform: String,
    val version: String,
    /** The version that is here, or null if there is none. */
    val installed: String?,
    /** Whether the one of the backup is taken: it's new, or newer than what is here. */
    val isTaken: Boolean,
)

/** Whoever has the plugins. */
interface PluginBackup {
    suspend fun collect(): BackupPlugins

    /** What [restore] would do with the plugins, as far as the file says what they are. */
    suspend fun preview(backup: BackupPlugins): List<PluginPreview>

    /** Adds what is missing, and takes a plugin that is there from the backup only if it's newer there. */
    suspend fun restore(backup: BackupPlugins): RestoredPlugins
}
