package io.github.linnnnnn42.tagtunesa.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.ui.components.LocateRequest
import io.github.linnnnnn42.tagtunesa.ui.screens.SearchRequest

internal enum class Tab(val label: Int, val icon: ImageVector) {
    Presets(R.string.tab_presets, Icons.Rounded.Layers),
    Playing(R.string.tab_playing, Icons.AutoMirrored.Rounded.QueueMusic),
    Tags(R.string.tab_tags, Icons.Rounded.Sell),
    Songs(R.string.tab_songs, Icons.Rounded.LibraryMusic),
}

/**
 * Where the user is in the app: the tab, the pages open over it, and what those were opened for.
 * What the constructor takes is saved with the activity; the rest is meant to be gone after that.
 *
 * The jumps here only change that state. Those that look something up first, or have something to
 * say about it, are in [AppJumps].
 */
@Stable
internal class AppNavigation(
    tab: Tab = Tab.Presets,
    openPresetId: Long? = null,
    openPresetEdit: Boolean = false,
    playerOpen: Boolean = false,
    settingsOpen: Boolean = false,
    aiOpen: Boolean = false,
    zenOpen: Boolean = false,
    artistsOpen: Boolean = false,
) {
    var tab by mutableStateOf(tab)

    /** The preset whose page is open over the Presets tab; [openPresetEdit] opens its tags too. */
    var openPresetId by mutableStateOf(openPresetId)
    var openPresetEdit by mutableStateOf(openPresetEdit)
        private set
    private var playerShown by mutableStateOf(playerOpen)
    var playerOpen: Boolean
        get() = playerShown
        set(value) {
            playerShown = value
            // Closed before it had risen: back to the app all the same.
            if (!value) leaveZen()
        }
    var settingsOpen by mutableStateOf(settingsOpen)
    var aiOpen by mutableStateOf(aiOpen)
    var zenOpen by mutableStateOf(zenOpen)

    /**
     * A session was started that shows in the full player: Zen mode's setup stays as it is while the player
     * rises over it, and then closes out of sight, so that the app is under the player.
     */
    var zenLeaving by mutableStateOf(false)
        private set

    /** The artists' page is open over the Tags tab. */
    var artistsOpen by mutableStateOf(artistsOpen)

    /** Song the AI helper was opened for, from its tag sheet. */
    var aiSong by mutableStateOf<Song?>(null)
        private set

    /** Tag the AI helper was opened for, to find songs for it. */
    var aiTag by mutableStateOf<Long?>(null)
        private set

    /** The settings are to show the plugins page, until they do. */
    var showsPlugins by mutableStateOf(false)

    /** The song whose tags are being edited, in a sheet over everything. */
    var editingSong by mutableStateOf<Song?>(null)

    /** The artist tag whose split into artists is open, in a sheet over everything. */
    var splitArtist by mutableStateOf<String?>(null)

    /** Long press on the floating player: bring the playing song into view in a list. */
    var playingLocate by mutableStateOf<LocateRequest?>(null)
    var songsLocate by mutableStateOf<LocateRequest?>(null)

    /** From the player (a tap on an artist, words picked from the lyrics): the songs found, in the Songs tab. */
    var searchRequest by mutableStateOf<SearchRequest?>(null)

    /** The full player or a full-screen page covers the tabs. */
    val tabsCovered: Boolean get() = playerOpen || settingsOpen || aiOpen || zenOpen

    fun openPreset(id: Long, editRule: Boolean) {
        openPresetId = id
        openPresetEdit = editRule
        tab = Tab.Presets
    }

    /** Opens Tagi: for [song], to find songs for the tag [tagId], or for neither. */
    fun openAi(song: Song? = null, tagId: Long? = null) {
        aiSong = song
        aiTag = tagId
        aiOpen = true
    }

    /** Leaves the player for the plugins page of the settings. */
    fun openPlugins() {
        showsPlugins = true
        settingsOpen = true
        playerOpen = false
    }

    /** The full player is drawn over the Zen page, so it steps aside for the Zen notification. */
    fun openZenFromNotification() {
        zenLeaving = false
        zenOpen = true
        playerOpen = false
    }

    /** From Zen mode's setup to the full player, see [zenLeaving]. */
    fun openPlayerFromZen() {
        zenLeaving = true
        playerOpen = true
    }

    /** The full player has risen and covers everything. */
    fun playerIsUp() = leaveZen()

    private fun leaveZen() {
        if (!zenLeaving) return
        zenLeaving = false
        zenOpen = false
    }

    /** Leaves the player for the Songs tab, with its search panel showing [query] in [field]. */
    fun showSearch(query: String, field: SearchField) {
        searchRequest = SearchRequest(query, field)
        playerOpen = false
        tab = Tab.Songs
    }

    fun locateInSongs(songId: Long) {
        tab = Tab.Songs
        songsLocate = LocateRequest(songId)
    }

    fun locateInPlaying(songId: Long) {
        tab = Tab.Playing
        playingLocate = LocateRequest(songId)
    }

    companion object {
        val Saver: Saver<AppNavigation, Any> = mapSaver(
            save = {
                mapOf(
                    "tab" to it.tab,
                    "openPresetId" to it.openPresetId,
                    "openPresetEdit" to it.openPresetEdit,
                    "playerOpen" to it.playerOpen,
                    "settingsOpen" to it.settingsOpen,
                    "aiOpen" to it.aiOpen,
                    "zenOpen" to (it.zenOpen && !it.zenLeaving),
                    "artistsOpen" to it.artistsOpen,
                )
            },
            restore = {
                AppNavigation(
                    tab = it["tab"] as Tab,
                    openPresetId = it["openPresetId"] as Long?,
                    openPresetEdit = it["openPresetEdit"] as Boolean,
                    playerOpen = it["playerOpen"] as Boolean,
                    settingsOpen = it["settingsOpen"] as Boolean,
                    aiOpen = it["aiOpen"] as Boolean,
                    zenOpen = it["zenOpen"] as Boolean,
                    // Not there when an older version saved it.
                    artistsOpen = it["artistsOpen"] as? Boolean ?: false,
                )
            },
        )
    }
}

@Composable
internal fun rememberAppNavigation(): AppNavigation =
    rememberSaveable(saver = AppNavigation.Saver) { AppNavigation() }
