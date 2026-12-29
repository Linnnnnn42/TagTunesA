package io.github.linnnnnn42.tagtunesa.data.playlist

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.domain.Finding
import io.github.linnnnnn42.tagtunesa.domain.PlaylistSong
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PluginAnswers
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.playlistReaders
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import io.github.linnnnnn42.tagtunesa.plugins.supports
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface ImportState {
    /** [end] is how the last one went, until the user has seen it. */
    data class Idle(val end: ImportEnd? = null) : ImportState

    /** [platform] is the one that is asked now, null once there is an answer, which is being compared. */
    data class Reading(val importId: Long?, val platform: String?) : ImportState

    /** For the user to look at, decide on and confirm. */
    data class Ready(
        val preview: PlaylistPreview,
        val decisions: PlaylistDecisions,
        val outcome: PlaylistOutcome,
        val isSaving: Boolean = false,
        /** What became of the tag since it was chosen, if songs can't carry it any more. */
        val lostTag: PlaylistApplied.TagGone? = null,
    ) : ImportState
}

sealed interface ImportEnd {
    data class Applied(val result: PlaylistApplied.Done) : ImportEnd

    /** No plugin that is on can read playlists. */
    data object NoPlugin : ImportEnd

    /** The import's own [platform] has no plugin that can be asked, for the reason [kind]. */
    data class PlatformGone(val platform: String, val kind: PluginException.Kind) : ImportEnd

    /** A mere number may be a playlist on any of several platforms. */
    data object PlatformNeeded : ImportEnd

    /** None of those asked could read it. */
    data class Unread(val failures: List<ReadFailure>) : ImportEnd

    /** A mistake in the app or no room on the phone, most likely. Nothing was changed. */
    data object Unforeseen : ImportEnd
}

/** Why a plugin didn't read a playlist: [kind], with what the plugin [said], or null if it had no songs in it. */
data class ReadFailure(val platform: String, val kind: PluginException.Kind?, val said: String? = null)

/**
 * The import or update of a playlist under way, from the link to what the user confirms. One per process, so
 * that it goes on when the page is left. Until the confirmation nothing is changed, so nothing is lost with
 * the process either. To be used on the main thread, which [scope] runs on too.
 *
 * What was pasted is never logged, nor what plugins say about it.
 */
class PlaylistImports(
    private val scope: CoroutineScope,
    private val repository: PlaylistRepository,
    private val plugins: suspend () -> PluginsState,
    private val open: suspend (id: String) -> MusicPlugin,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle())
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private var job: Job? = null

    /** Works out what comes of the last decision. */
    private var counting: Job? = null

    /** Goes up with each decision, so that what comes of an earlier one doesn't show after a later. */
    private var turn = 0

    /** What a plugin gave. */
    private class Read(val songs: List<PlaylistSong>, val isTooLong: Boolean)

    private class EndException(val end: ImportEnd) : Exception()

    /**
     * Reads the playlist that [pasted] leads to: anew, or as an update if it is one of the imported. Only the plugin
     * of [platform] gets it then; without one it is told by the link.
     */
    fun read(pasted: String, platform: String? = null) {
        val link = if (isNumber(pasted)) pasted.filterNot { it.isWhitespace() } else pasted.trim()
        if (link.isEmpty() || link.length > PlaylistLimits.MAX_LINK) return
        run(importId = null) {
            if (platform != null) return@run readWith(platform, link)
            val only = plugins().playlistReaders.singleOrNull()
            if (only != null && siteOf(link) == null) return@run readWith(only.platform, link)
            if (only == null && isNumber(link)) throw EndException(ImportEnd.PlatformNeeded)
            repository.getByLink(link).singleOrNull()?.let { readAgain(it) } ?: readNew(link)
        }
    }

    fun update(importId: Long) = run(importId) {
        readAgain(repository.get(importId) ?: throw EndException(ImportEnd.Unforeseen))
    }

    /** Stops reading, or lets go of what was read. */
    fun cancel() {
        val now = _state.value
        if (now is ImportState.Idle || (now is ImportState.Ready && now.isSaving)) return
        turn++
        job?.cancel()
        counting?.cancel()
        _state.value = ImportState.Idle()
    }

    /** The user has seen how it went. */
    fun dismiss() {
        if (_state.value is ImportState.Idle) _state.value = ImportState.Idle()
    }

    /** What was said of songs without the tag was said of the former one. */
    fun setTag(tag: TagChoice) = decide { it.copy(tag = tag, restored = if (it.tag == null || it.tag == tag) it.restored else emptySet()) }

    /** The unsure song [itemId] is [songId] of the library. */
    fun pick(itemId: String, songId: Long) = decide { it.copy(picks = it.picks + (itemId to songId), rejected = it.rejected - itemId) }

    fun reject(itemId: String) = decide { it.copy(picks = it.picks - itemId, rejected = it.rejected + itemId) }

    /** Leaves [itemId] open again. */
    fun clearPick(itemId: String) = decide { it.copy(picks = it.picks - itemId, rejected = it.rejected - itemId) }

    /** Takes the first of the songs offered wherever nothing but a length is missing, unless the user has decided. */
    fun pickAllLackingLength() {
        val ready = _state.value as? ImportState.Ready ?: return
        val picks = ready.lackingLength().mapNotNull { (song, finding) ->
            (finding as? Finding.Unsure)?.candidates?.firstOrNull()?.let { song.id to it.id }
        }
        decide { it.copy(picks = it.picks + picks) }
    }

    /** Whether [songId], which the user took the tag off, gets it again. */
    fun setRestored(songId: Long, isRestored: Boolean) =
        decide { it.copy(restored = if (isRestored) it.restored + songId else it.restored - songId) }

    fun setRemoves(removes: Boolean) = decide { it.copy(removes = removes) }

    /** The library may have changed while the preview wasn't looked at. */
    fun refresh() = decide { it }

    fun apply() {
        val ready = _state.value as? ImportState.Ready ?: return
        if (ready.isSaving || ready.decisions.tag == null) return
        _state.value = ready.copy(isSaving = true, lostTag = null)
        scope.launch {
            // A song picked a moment ago is among them.
            counting?.join()
            val outcome = (_state.value as? ImportState.Ready ?: return@launch).outcome
            val now = guarded {
                when (val result = repository.apply(ready.preview, ready.decisions, outcome)) {
                    is PlaylistApplied.Done -> ImportState.Idle(ImportEnd.Applied(result))
                    PlaylistApplied.PlaylistGone -> ImportState.Idle(ImportEnd.Unforeseen)
                    is PlaylistApplied.TagGone -> {
                        val decisions = ready.decisions.copy(tag = null)
                        ImportState.Ready(ready.preview, decisions, repository.outcome(ready.preview, decisions), lostTag = result)
                    }
                }
            }
            _state.value = now
        }
    }

    /** Songs of the library have other ids now. */
    fun renumber(newIds: Map<Long, Long>) {
        val ready = _state.value as? ImportState.Ready ?: return
        if (ready.isSaving) return
        _state.value = ready.copy(preview = ready.preview.renumbered(newIds), decisions = ready.decisions.renumbered(newIds))
        refresh()
    }

    private fun decide(change: (PlaylistDecisions) -> PlaylistDecisions) {
        val ready = _state.value as? ImportState.Ready ?: return
        if (ready.isSaving) return
        val decisions = change(ready.decisions)
        val mine = ++turn
        counting?.cancel()
        // What was chosen shows at once, what comes of it a moment later.
        _state.value = ready.copy(decisions = decisions, lostTag = ready.lostTag.takeIf { decisions.tag == null })
        counting = scope.launch {
            val outcome = try {
                repository.outcome(ready.preview, decisions)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Can't tell what would change", e)
                return@launch
            }
            val now = _state.value
            if (mine == turn && now is ImportState.Ready) _state.value = now.copy(outcome = outcome)
        }
    }

    private fun run(importId: Long?, block: suspend () -> PlaylistPreview) {
        if (_state.value !is ImportState.Idle) return
        _state.value = ImportState.Reading(importId, platform = null)
        job = scope.launch {
            _state.value = guarded {
                val preview = block()
                val rejected = preview.items.filter { (it.finding as? Finding.Unsure)?.isRejected == true }.mapTo(HashSet()) { it.song.id }
                val decisions = PlaylistDecisions(preview.tag, rejected = rejected)
                ImportState.Ready(preview, decisions, repository.outcome(preview, decisions))
            }
        }
    }

    private suspend fun guarded(block: suspend () -> ImportState): ImportState = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: EndException) {
        ImportState.Idle(e.end)
    } catch (e: Exception) {
        // The message might have the link in it.
        Log.e(TAG, "Importing a playlist failed: ${e.javaClass.name}")
        ImportState.Idle(ImportEnd.Unforeseen)
    }

    private suspend fun readNew(link: String): PlaylistPreview {
        val state = plugins()
        val able = state.playlistReaders
        if (able.isEmpty()) throw EndException(ImportEnd.NoPlugin)
        val failures = ArrayList<ReadFailure>()
        for (plugin in inOrder(able, link, state)) {
            // It may have been switched off while another was asked.
            if (plugins().plugin(plugin.id)?.supports(PluginMethod.ImportPlaylist) != true) continue
            val songs = ask(plugin, link, importId = null, failures) ?: continue
            return compare(link, plugin.platform, songs, repository.getByLink(link, plugin.platform))
        }
        throw EndException(if (failures.isEmpty()) ImportEnd.NoPlugin else ImportEnd.Unread(failures))
    }

    private suspend fun readAgain(imported: ImportedPlaylist): PlaylistPreview {
        val plugin = readerOf(imported.platform) { throw EndException(ImportEnd.PlatformGone(imported.platform, it)) }
        return readWith(plugin, imported.plainLink, imported)
    }

    /** Reads [link] with the plugin of [platform], which the user chose or is the only one. */
    private suspend fun readWith(platform: String, link: String): PlaylistPreview {
        val plugin = readerOf(platform) { throw EndException(ImportEnd.Unread(listOf(ReadFailure(platform, it)))) }
        return readWith(plugin, link, repository.getByLink(link, plugin.platform))
    }

    private suspend fun readWith(plugin: InstalledPlugin, link: String, imported: ImportedPlaylist?): PlaylistPreview {
        val failures = ArrayList<ReadFailure>()
        val songs = ask(plugin, link, imported?.id, failures) ?: throw EndException(ImportEnd.Unread(failures))
        return compare(link, imported?.platform ?: plugin.platform, songs, imported)
    }

    private suspend inline fun readerOf(platform: String, orElse: (PluginException.Kind) -> Nothing): InstalledPlugin {
        val plugin = plugins().pluginFor(platform) ?: orElse(PluginException.Kind.NotLoaded)
        if (!plugin.isEnabled) orElse(PluginException.Kind.Off)
        if (!plugin.supports(PluginMethod.ImportPlaylist)) orElse(PluginException.Kind.Unsupported)
        return plugin
    }

    private suspend fun compare(link: String, platform: String, read: Read, imported: ImportedPlaylist?): PlaylistPreview {
        _state.value = ImportState.Reading(imported?.id, platform = null)
        return repository.compare(link, platform, read.songs, imported, read.isTooLong)
    }

    /** The songs [plugin] reads at [link]; null if there are none, with the reason in [failures]. */
    private suspend fun ask(plugin: InstalledPlugin, link: String, importId: Long?, failures: MutableList<ReadFailure>): Read? {
        _state.value = ImportState.Reading(importId, plugin.platform)
        val page = try {
            try {
                open(plugin.id).importPlaylist(link)
            } catch (e: PluginException) {
                // It was changed or updated at this very moment; what is there now may well answer.
                if (e.kind != PluginException.Kind.Unloaded) throw e
                open(plugin.id).importPlaylist(link)
            }
        } catch (e: PluginException) {
            Log.w(TAG, "A playlist can't be read: ${e.kind}")
            val said = e.message?.takeIf { e.kind == PluginException.Kind.Failed && it != e.kind.name }
            failures += ReadFailure(plugin.platform, e.kind, said?.let { PluginAnswers.line(it, MAX_SAID) })
            return null
        }
        if (page.items.isEmpty()) {
            failures += ReadFailure(plugin.platform, kind = null)
            return null
        }
        // Without the plugin's own objects, which can be large
        val songs = page.items.distinctBy { it.id }.map { PlaylistSong(it.id, it.title, it.artist, it.album, it.durationMs, it.alias) }
        return Read(songs, isTooLong = !page.isLast)
    }

    /**
     * The plugins to try, so that the user isn't asked whose link it is: first those whose platform is known
     * to have pages at the same host, then in the user's order.
     */
    private suspend fun inOrder(able: List<InstalledPlugin>, link: String, state: PluginsState): List<InstalledPlugin> {
        val site = siteOf(link) ?: return able
        val imported = repository.getAll().filter { siteOf(it.link) == site }.mapNotNullTo(HashSet()) { state.pluginFor(it.platform)?.id }
        return able.sortedByDescending { it.id in imported || state.pageOf(it.platform)?.let { page -> siteOf(page.link) } == site }
    }

    companion object {
        private const val TAG = "PlaylistImports"

        private const val MAX_SAID = 100
        private val ADDRESS = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)

        /** Whether [pasted] is a mere number, which doesn't tell whose it is. */
        fun isNumber(pasted: String): Boolean = pasted.isNotBlank() && pasted.all { it.isDigit() || it.isWhitespace() }

        /** The end of the host's name in the first link of [text]: "y.music.example.com" and "example.com" are one. */
        internal fun siteOf(text: String): String? =
            ADDRESS.find(text)?.value?.replace("{", "")?.replace("}", "")?.toHttpUrlOrNull()?.host?.split('.')?.takeLast(2)?.joinToString(".")
    }
}

/** The unsure songs that only lack a length and that the user hasn't decided on. */
fun ImportState.Ready.lackingLength(): List<PreviewItem> = preview.items.filter {
    (it.finding as? Finding.Unsure)?.onlyLacksLength == true && it.song.id !in decisions.picks && it.song.id !in decisions.rejected
}
