package io.github.linnnnnn42.tagtunesa.plugins

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPlugin
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPluginSource
import io.github.linnnnnn42.tagtunesa.data.backup.BackupPlugins
import io.github.linnnnnn42.tagtunesa.data.backup.PluginBackup
import io.github.linnnnnn42.tagtunesa.data.backup.PluginPreview
import io.github.linnnnnn42.tagtunesa.data.backup.RestoredPlugins
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * The user's plugins: adding, updating and deleting them, their sources, and loading one to ask it
 * something ([open]). One per process, so that what is under way is brought to its end when the
 * page or the app's screen is gone; only one thing is at a time ([work]). To be used on the main
 * thread, which [scope] runs on too, but for the suspending functions.
 *
 * Nothing here is done by itself: the app looks for plugins or newer versions only when it's told to.
 */
class PluginManager(
    private val scope: CoroutineScope,
    private val library: PluginLibrary,
    private val engine: PluginEngine,
    private val network: PluginNetwork,
    private val store: PluginStore,
    private val httpsOnly: () -> Boolean,
) : PluginBackup {
    /** Null until it has been read. */
    val state: StateFlow<PluginsState?> = library.state

    private val _work = MutableStateFlow<PluginWork>(PluginWork.Idle)
    val work: StateFlow<PluginWork> = _work.asStateFlow()
    private var job: Job? = null

    private val _errors = MutableStateFlow<Map<String, PluginException.Kind>>(emptyMap())

    /** Why plugins (by their ids) couldn't be loaded when that was last tried. */
    val errors: StateFlow<Map<String, PluginException.Kind>> = _errors.asStateFlow()

    /** A plugin whose code was run once to see what it is, but that isn't added. */
    private class Candidate(val code: String, val hash: String, val info: PluginInfo)

    private class ProblemException(val failure: PluginFailure, val status: Int? = null, cause: Throwable? = null) :
        Exception(failure.name, cause)

    /** What [PluginWork.ConfirmPlugin] is about. */
    private var candidate: Candidate? = null

    init {
        change {
            withContext(Dispatchers.IO) {
                // Asked for first, so that a plugin added just now isn't among them.
                val kept = store.ids()
                val state = library.current()
                // The app may have ended while a plugin was deleted.
                if (!library.wasDamaged) kept.filter { state.plugin(it) == null }.forEach(store::remove)
                val missing = state.plugins.filter { it.isEnabled && !library.hasCode(it) }
                _errors.update { it + missing.associate { plugin -> plugin.id to PluginException.Kind.Missing } }
            }
        }
    }

    /**
     * The plugin [id], loaded and ready to be asked. Throws a [PluginException], which [errors] has
     * then too, unless the plugin is switched off or not there.
     */
    suspend fun open(id: String): MusicPlugin {
        val plugin = library.current().plugin(id) ?: throw PluginException(PluginException.Kind.NotLoaded, "No such plugin")
        if (!plugin.isEnabled) throw PluginException(PluginException.Kind.Off)
        try {
            val code = try {
                library.code(plugin)
            } catch (e: IOException) {
                throw PluginException(PluginException.Kind.Missing, "Its file is gone", e)
            }
            // Only what its page shows: another one for the platform may have had others.
            val variables = plugin.info.variables.mapTo(HashSet()) { it.key }.let { keys -> plugin.variables.filterKeys { it in keys } }
            return MusicPlugin.load(engine, PluginScript(id, code, variables)).also { _errors.update { it - id } }
        } catch (e: PluginException) {
            Log.w(TAG, "${plugin.platform} can't be loaded", e)
            if (e.kind != PluginException.Kind.Unloaded) _errors.update { it + (id to e.kind) }
            throw e
        }
    }

    /** What there is now, read first if it hasn't been. */
    suspend fun current(): PluginsState = library.current()

    // --- Order and names

    /** Puts the plugins into the order of [ids]. */
    fun setOrder(ids: List<String>) = change { library.edit { it.ordered(ids) } }

    /** The songs of the platform [name] are looked up with the plugin of [platform] from now on. */
    fun addAlias(name: String, platform: String) = change { library.edit { it.withAlias(name, platform) } }

    fun removeAlias(name: String) = change { library.edit { it.copy(aliases = it.aliases - name) } }

    /** The pages of the songs of [platform], by any of its names, are called like [page] from now on; null forgets it. */
    fun setPage(platform: String, page: PageFormat?) = change { library.edit { it.withPage(platform, page) } }

    // --- Adding by hand

    /** Gets what is at [link], a plugin or a list of some, for the user to confirm. */
    fun addFromLink(link: String) = run(PluginTask.Adding, link.trim()) {
        val url = PluginLists.addressOf(link) ?: throw ProblemException(PluginFailure.BadLink)
        val file = download(url)
        val listed = PluginLists.parse(file.text, file.url) ?: return@run confirm(inspect(file.text), url)
        if (library.current().sources.any { it.url == url }) throw ProblemException(PluginFailure.KnownSource)
        PluginWork.ConfirmSource(nameOf(url), url, listed.size)
    }

    /** Reads the file [name] that [open] gives, for the user to confirm. */
    fun addFromFile(name: String, open: () -> InputStream?) = run(PluginTask.Adding, name) {
        val bytes = withContext(Dispatchers.IO) {
            try {
                (open() ?: throw IOException("No stream")).use { readUpTo(it, MAX_CODE) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Apps that provide files throw all kinds of things.
                throw ProblemException(PluginFailure.Unreadable, cause = e)
            }
        } ?: throw ProblemException(PluginFailure.TooLarge)
        confirm(inspect(bytes.toString(Charsets.UTF_8)), link = null)
    }

    private suspend fun confirm(new: Candidate, link: String?): PluginWork {
        candidate = new
        return PluginWork.ConfirmPlugin(new.info, link, library.current().ofPlatform(new.info.platform))
    }

    /** The user said yes to a [PluginWork.ConfirmPlugin] or a [PluginWork.ConfirmSource]. */
    fun confirm() {
        when (val asked = _work.value) {
            is PluginWork.ConfirmPlugin -> {
                val new = candidate ?: return
                candidate = null
                run(PluginTask.Adding, new.info.platform, after = asked) {
                    var isReplaced = false
                    library.put(new.code) { state ->
                        val old = state.ofPlatform(new.info.platform)
                        isReplaced = old != null
                        old?.let { replaced(it, new, asked.link) } ?: installed(new, asked.link)
                    }?.let { restarted(it.id) }
                    PluginWork.Done(PluginResult.Added(new.info.platform, isReplaced))
                }
            }

            is PluginWork.ConfirmSource -> run(PluginTask.Adding, asked.name, after = asked) {
                library.edit { it.withSource(PluginSource(asked.name, asked.url)) }
                PluginWork.Done(PluginResult.SourceAdded(asked.name))
            }

            else -> Unit
        }
    }

    // --- Sources

    enum class SourceProblem { BadLink, Known }

    /** Why the address [typed] can't be that of a source, [edited] being the one that is changed. */
    fun sourceProblem(typed: String, edited: String? = null): SourceProblem? {
        val url = PluginLists.addressOf(typed) ?: return SourceProblem.BadLink
        return SourceProblem.Known.takeIf { url != edited && state.value?.sources.orEmpty().any { it.url == url } }
    }

    /** Adds a source, or changes the one at the address [edited]. Without a name it gets its host's. */
    fun saveSource(name: String, typed: String, edited: String? = null) = change {
        val url = PluginLists.addressOf(typed) ?: return@change
        val source = PluginSource(name.trim().ifEmpty { nameOf(url) }, url)
        library.edit { state ->
            when {
                edited == null -> state.withSource(source)
                url != edited && state.sources.any { it.url == url } -> state
                else -> state.copy(sources = state.sources.map { if (it.url == edited) source else it })
            }
        }
    }

    /** Its plugins stay. */
    fun deleteSource(url: String) = change {
        library.edit { state -> state.copy(sources = state.sources.filter { it.url != url }) }
    }

    private fun PluginsState.withSource(source: PluginSource): PluginsState =
        if (sources.any { it.url == source.url }) this else copy(sources = sources + source)

    /** Reads all sources, and has the user choose from what is new in them. */
    fun sync() = run(PluginTask.Syncing) {
        val problems = ArrayList<PluginProblem>()
        val lists = readSources(problems) { done, total -> progress(PluginTask.Syncing, done, total) }
        val offers = PluginLists.offers(lists, library.current())
        if (offers.isEmpty()) {
            PluginWork.Done(PluginResult.Summary(upToDate = library.current().plugins.size, problems = problems))
        } else {
            PluginWork.ChooseOffers(UUID.randomUUID().toString(), offers, problems)
        }
    }

    private suspend fun readSources(
        problems: MutableList<PluginProblem>,
        progress: (done: Int, total: Int) -> Unit,
    ): List<Pair<PluginSource, List<ListedPlugin>>> {
        val sources = library.current().sources
        return sources.mapIndexedNotNull { index, source ->
            progress(index, sources.size)
            attempt(source.name, problems) {
                val file = download(source.url)
                source to (PluginLists.parse(file.text, file.url) ?: throw ProblemException(notA(file.text, PluginFailure.NotList)))
            }
        }
    }

    /**
     * Adds and updates the [chosen] of what a sync found, by their addresses. New ones that weren't
     * chosen won't be ticked next time.
     */
    fun install(chosen: Set<String>) {
        val asked = _work.value as? PluginWork.ChooseOffers ?: return
        run(PluginTask.Installing, after = asked) {
            val (wanted, left) = asked.offers.partition { it.listed.url in chosen }
            library.edit { state ->
                val names = { offers: List<PluginOffer> -> offers.flatMap { listOf(it.listed.name, it.listed.url) } }
                state.leavingOut(names(left.filter { it.installed == null })).let { it.copy(leftOut = it.leftOut - names(wanted).toSet()) }
            }
            var summary = PluginResult.Summary(problems = asked.problems)
            val problems = ArrayList(asked.problems)
            wanted.forEachIndexed { index, offer ->
                progress(PluginTask.Installing, index, wanted.size)
                attempt(offer.listed.name, problems) { summary = install(offer, summary) }
            }
            PluginWork.Done(summary.copy(problems = problems))
        }
    }

    private suspend fun install(offer: PluginOffer, summary: PluginResult.Summary): PluginResult.Summary {
        val url = offer.listed.url
        val new = inspect(download(url).text)
        val platform = new.info.platform
        val wanted = offer.installed
        if (wanted != null) {
            val isUpdated = wanted.platform == platform && (update(wanted.id, new, url, offer.isReplacing) ?: return summary)
            // Even if it was updated: the list may promise more than there is.
            settle(wanted.id, listOf(offer.listed))
            return when {
                wanted.platform != platform -> throw ProblemException(PluginFailure.OtherPlatform)
                isUpdated -> summary.copy(updated = summary.updated + platform)
                else -> summary.copy(upToDate = summary.upToDate + 1)
            }
        }
        val added = library.put(new.code) { state ->
            if (state.ofPlatform(platform) == null) installed(new, url).settling(listOf(offer.listed)) else null
        }
        if (added != null) return summary.copy(added = summary.added + platform)
        // The list calls it something else. Whether to replace the other one is for the user to say.
        library.current().ofPlatform(platform)?.let { settle(it.id, listOf(offer.listed)) }
        return summary.copy(kept = summary.kept + platform)
    }

    /** Remembers that what is [listed] was looked at for the plugin [id], see [InstalledPlugin.settled]. */
    private suspend fun settle(id: String, listed: List<ListedPlugin>) {
        if (listed.isNotEmpty()) library.edit { state -> state.changed(id) { it.settling(listed) } }
    }

    // --- Updating

    /** Looks for newer versions of all plugins, or of the one with [id], and puts them in their place. */
    fun update(id: String? = null) = run(PluginTask.Updating) {
        val ids = id?.let(::listOf) ?: library.current().plugins.map { it.id }
        // A source that fails matters to a sync; here it is one of several places to look at.
        val lists = readSources(ArrayList()) { _, _ -> }.flatMap { it.second }
        var summary = PluginResult.Summary()
        val problems = ArrayList<PluginProblem>()
        ids.forEachIndexed { index, one ->
            progress(PluginTask.Updating, index, ids.size)
            val plugin = library.current().plugin(one) ?: return@forEachIndexed
            attempt(plugin.platform, problems) {
                val isUpdated = update(plugin, lists)
                summary = when {
                    // For all of them it's nothing that went wrong.
                    isUpdated == null && id == null -> summary.copy(withoutLink = summary.withoutLink + plugin.platform)
                    isUpdated == null -> throw ProblemException(PluginFailure.NoLink)
                    isUpdated -> summary.copy(updated = summary.updated + plugin.platform)
                    else -> summary.copy(upToDate = summary.upToDate + 1)
                }
            }
        }
        PluginWork.Done(summary.copy(problems = problems))
    }

    /**
     * Takes the newest version there is at the few addresses the plugin came from or names, those
     * that [lists] promise the most for first; false if it has that already, and null if it has no
     * address. What lists have elsewhere under its name is for a sync, where the user is asked.
     */
    private suspend fun update(plugin: InstalledPlugin, lists: List<ListedPlugin>): Boolean? {
        val listed = lists.filter { PluginLists.isUpdate(it, plugin) }
            .sortedWith { a, b -> PluginVersions.compare(b.version, a.version) }
            .distinctBy { it.url }
        val urls = (listed.map { it.url } + plugin.updateLinks).distinct()
        if (urls.isEmpty()) return null
        var newest: Pair<Candidate, String>? = null
        val read = HashSet<String>()
        var isReached = false
        var problem: ProblemException? = null
        for (url in urls) {
            try {
                val code = download(url).text
                if (PluginLibrary.hashOf(code) == plugin.hash && library.hasCode(plugin)) {
                    read += url
                    isReached = true
                    continue
                }
                val new = inspect(code)
                read += url
                if (new.info.platform != plugin.platform) throw ProblemException(PluginFailure.OtherPlatform)
                isReached = true
                val best = newest?.first?.info?.version
                val isBetter = if (best != null) PluginVersions.isNewer(new.info.version, best) else isFor(plugin, new.info.version)
                if (isBetter) newest = new to url
            } catch (e: ProblemException) {
                if (problem == null) problem = e
            }
        }
        val isUpdated = newest?.let { (new, url) -> update(plugin.id, new, url) } == true
        // What couldn't be read may well have what is promised next time.
        settle(plugin.id, listed.filter { it.url in read })
        if (!isUpdated && !isReached) throw problem ?: ProblemException(PluginFailure.NoConnection)
        return isUpdated
    }

    /** Whether [version] is to take the place of [plugin]: if it's newer, or puts back a file that is gone. */
    private fun isFor(plugin: InstalledPlugin, version: String): Boolean =
        PluginVersions.isNewer(version, plugin.info.version) ||
            (!library.hasCode(plugin) && !PluginVersions.isNewer(plugin.info.version, version))

    /**
     * Puts [new] from [link] in the place of the plugin [id] if that is due ([isFor]); null if that is
     * gone. If it's another one that [isReplacing] it, the plugin comes from there only from now on.
     */
    private suspend fun update(id: String, new: Candidate, link: String, isReplacing: Boolean = false): Boolean? {
        var isThere = false
        val updated = library.put(new.code) { state ->
            val old = state.plugin(id) ?: return@put null
            isThere = true
            when {
                !isFor(old, new.info.version) -> null
                isReplacing -> replaced(old, new, link)
                else -> old.copy(info = new.info, hash = new.hash, links = (listOf(link) + old.links).distinct().take(MAX_LINKS))
            }
        }
        if (updated != null) restarted(id)
        return if (isThere) updated != null else null
    }

    // --- One plugin

    fun setEnabled(id: String, isEnabled: Boolean) = change {
        library.edit { state -> state.changed(id) { it.copy(isEnabled = isEnabled) } }
        restarted(id)
        if (isEnabled) check(id)
    }

    /** Fills in [key] for the plugin; an empty [value] takes it out. */
    fun setVariable(id: String, key: String, value: String) = change {
        library.edit { state ->
            state.changed(id) { it.copy(variables = if (value.isEmpty()) it.variables - key else it.variables + (key to value)) }
        }
        restarted(id)
        if (library.current().plugin(id)?.isEnabled == true) check(id)
    }

    /** Deletes the plugin and all that was kept for it. */
    fun delete(id: String) = change {
        library.remove(id) ?: return@change
        restarted(id)
        withContext(Dispatchers.IO) { store.remove(id) }
        network.forget(id)
    }

    /** The hosts the plugin contacted and when it last did, the latest first. */
    suspend fun hosts(id: String): List<Pair<String, Long>> = withContext(Dispatchers.IO) { store.hosts(id) }

    fun acceptNote() = change { library.edit { it.copy(isNoteRead = true) } }

    /** Loads the plugin to see whether it still does. */
    private suspend fun check(id: String) {
        try {
            open(id)
        } catch (_: PluginException) {
            // It's among the errors.
        }
    }

    /** What is loaded of the plugin isn't what it is any more. */
    private fun restarted(id: String) {
        engine.unload(id)
        _errors.update { it - id }
    }

    // --- Backup

    override suspend fun collect(): BackupPlugins {
        val state = library.current()
        return BackupPlugins(
            plugins = state.plugins.mapNotNull { plugin ->
                val code = try {
                    library.code(plugin)
                } catch (e: IOException) {
                    Log.w(TAG, "The file of ${plugin.platform} is gone", e)
                    return@mapNotNull null
                }
                BackupPlugin(plugin.platform, plugin.info.version, plugin.isEnabled, plugin.links, code)
            },
            sources = state.sources.map { BackupPluginSource(it.name, it.url) },
            aliases = state.aliases,
            pages = state.pages,
        )
    }

    /** The plugins of a [backup], whoever wrote it, with names fit to be shown; at most one per platform. */
    private fun pluginsOf(backup: BackupPlugins): List<BackupPlugin> = backup.plugins.map {
        it.copy(platform = PluginAnswers.line(it.platform, MAX_SHOWN) ?: "?", version = PluginAnswers.line(it.version, MAX_SHOWN).orEmpty())
    }.distinctBy { it.platform }

    override suspend fun preview(backup: BackupPlugins): List<PluginPreview> {
        val state = library.current()
        return pluginsOf(backup).take(MAX_RESTORED).map { plugin ->
            val old = state.ofPlatform(plugin.platform)
            PluginPreview(plugin.platform, plugin.version, old?.info?.version, isTaken = old == null || isFor(old, plugin.version))
        }
    }

    /**
     * Adds what isn't here, behind the plugins that are, in the backup's order; a plugin that is here gets
     * the backup's version only if that's newer.
     */
    override suspend fun restore(backup: BackupPlugins): RestoredPlugins {
        val added = ArrayList<String>()
        val updated = ArrayList<String>()
        val plugins = pluginsOf(backup)
        val failed = plugins.drop(MAX_RESTORED).mapTo(ArrayList()) { it.platform }
        for (plugin in plugins.take(MAX_RESTORED)) {
            try {
                val new = inspect(plugin.code)
                // Otherwise the user was shown something else.
                if (new.info.platform != plugin.platform) throw ProblemException(PluginFailure.OtherPlatform)
                val links = plugin.links.mapNotNull(PluginLists::addressOf).distinct().take(MAX_LINKS)
                var wasThere = false
                val put = library.put(new.code) { state ->
                    val old = state.ofPlatform(new.info.platform)
                    wasThere = old != null
                    when {
                        old == null -> installed(new, null).copy(isEnabled = plugin.isEnabled, links = links)
                        isFor(old, new.info.version) && isFor(old, plugin.version) -> {
                            val other = replaced(old, new, null).copy(links = links)
                            // From an address in common it's the same plugin, which keeps where else it came from.
                            if (other.updateLinks.none { it in old.updateLinks }) other
                            else other.copy(links = (links + old.links).distinct().take(MAX_LINKS), settled = old.settled)
                        }
                        else -> null
                    }
                } ?: continue
                if (wasThere) restarted(put.id)
                (if (wasThere) updated else added) += put.platform
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${plugin.platform} can't be restored", e)
                failed += plugin.platform
            }
        }
        val all = backup.sources.mapNotNull { source ->
            PluginLists.addressOf(source.url)?.let { PluginSource(PluginAnswers.line(source.name, MAX_SHOWN) ?: nameOf(it), it) }
        }.distinctBy { it.url }
        val sources = all.take(MAX_RESTORED)
        failed += all.drop(MAX_RESTORED).map { it.name }
        // Names are compared as they are, so one that isn't fit to be shown is none.
        val aliases = backup.aliases.filter { (name, platform) -> listOf(name, platform).all { it == PluginAnswers.line(it, MAX_SHOWN) } }
        val before = library.current().sources.size
        val after = try {
            library.edit { state ->
                val named = aliases.filterKeys { it !in state.aliases }.entries.take(MAX_RESTORED)
                    .fold(state) { all, (name, platform) -> all.withAlias(name, platform) }
                val paged = backup.pages.entries.take(MAX_RESTORED)
                    .fold(named) { all, (platform, page) -> if (all.pageOf(platform) == null) all.withPage(platform, page) else all }
                sources.fold(paged) { all, source -> all.withSource(source) }
                    // The preview of the backup shows the note.
                    .copy(isNoteRead = state.isNoteRead || backup.plugins.isNotEmpty() || sources.isNotEmpty())
            }.sources.size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The rest of the backup has been restored by now, so this must not look like nothing was.
            Log.e(TAG, "The sources can't be saved", e)
            failed += sources.map { it.name }
            before
        }
        return RestoredPlugins(added, updated, failed, after - before)
    }

    // --- What all of it is made of

    private fun installed(new: Candidate, link: String?) =
        InstalledPlugin(id = newId(), info = new.info, hash = new.hash, links = listOfNotNull(link))

    /**
     * [new] in the place of [old], which may be someone else's. Neither where the old one came from
     * nor what was found about its versions goes for the new one.
     */
    private fun replaced(old: InstalledPlugin, new: Candidate, link: String?) =
        old.copy(info = new.info, hash = new.hash, links = listOfNotNull(link), settled = emptyMap())

    private fun newId() = "p" + UUID.randomUUID().toString().replace("-", "").take(16)

    /** Runs [code] once, under an id of its own, to see what it is. Nothing of that is kept. */
    private suspend fun inspect(code: String): Candidate {
        if (code.length > MAX_CODE) throw ProblemException(PluginFailure.TooLarge)
        notA(code, PluginFailure.NotPlugin).let { if (it == PluginFailure.WebPage) throw ProblemException(it) }
        val id = newId()
        try {
            return Candidate(code, PluginLibrary.hashOf(code), MusicPlugin.load(engine, PluginScript(id, code)).info)
        } catch (e: PluginException) {
            throw ProblemException(
                when (e.kind) {
                    PluginException.Kind.TimedOut, PluginException.Kind.OutOfMemory, PluginException.Kind.Crashed,
                    PluginException.Kind.Unloaded -> PluginFailure.EngineFailed
                    else -> PluginFailure.NotPlugin
                },
                cause = e,
            )
        } finally {
            engine.unload(id)
            store.remove(id)
            network.forget(id)
        }
    }

    private fun notA(text: String, failure: PluginFailure): PluginFailure =
        if (text.trimStart { it.isWhitespace() || it == '\uFEFF' }.startsWith('<')) PluginFailure.WebPage else failure

    private suspend fun download(url: String): PluginNetwork.Download = try {
        network.download(url)
    } catch (e: PluginNetwork.DownloadException) {
        val isHttp = url.toHttpUrlOrNull()?.isHttps == false
        val failure = when (e.code) {
            "HTTP" -> PluginFailure.ServerError
            "ERR_FORBIDDEN_ADDRESS" -> PluginFailure.LocalAddress
            "ERR_BAD_RESPONSE" -> PluginFailure.TooLarge
            "ERR_INVALID_URL" -> PluginFailure.BadLink
            "ENOTFOUND" -> PluginFailure.NoConnection
            "ECONNABORTED" -> if (isHttp && httpsOnly()) PluginFailure.NeedsHttp else PluginFailure.TimedOut
            else -> if (isHttp && httpsOnly()) PluginFailure.NeedsHttp else PluginFailure.NoConnection
        }
        throw ProblemException(failure, e.status, e)
    }

    private fun nameOf(url: String): String = url.toHttpUrlOrNull()?.host ?: url

    /** What [block] gives; if it can't, that goes to [problems], and the others go on. */
    private suspend fun <T> attempt(name: String, problems: MutableList<PluginProblem>, block: suspend () -> T): T? = try {
        block()
    } catch (e: ProblemException) {
        Log.w(TAG, "$name: ${e.failure}", e)
        problems += PluginProblem(name, e.failure, e.status)
        null
    } catch (e: IOException) {
        Log.e(TAG, "$name can't be saved", e)
        problems += PluginProblem(name, PluginFailure.NotSaved)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "$name failed", e)
        problems += PluginProblem(name, PluginFailure.Unforeseen)
        null
    }

    /** Begins [block] unless something is under way or asked; [after] is the question it follows from. */
    private fun run(task: PluginTask, name: String = "", after: PluginWork = PluginWork.Idle, block: suspend () -> PluginWork) {
        if (_work.value != after) return
        _work.value = PluginWork.Running(task)
        job = scope.launch {
            val problems = ArrayList<PluginProblem>()
            val next = withContext(Dispatchers.Default) { attempt(name, problems, block) }
            _work.value = next ?: PluginWork.Done(PluginResult.Failed(problems.single()))
        }
    }

    private fun progress(task: PluginTask, done: Int, total: Int) {
        _work.update { if (it is PluginWork.Running) PluginWork.Running(task, done, total) else it }
    }

    /** Stops what is under way. What has been added or updated by then stays so. */
    fun cancel() {
        if (_work.value !is PluginWork.Running) return
        job?.cancel()
        _work.value = PluginWork.Idle
    }

    /** The user said no, or has seen how it went. */
    fun dismiss() {
        if (_work.value is PluginWork.Running) return
        candidate = null
        _work.value = PluginWork.Idle
    }

    /** A small change, which needn't wait for what is under way. */
    private fun change(block: suspend () -> Unit) {
        scope.launch {
            val problems = ArrayList<PluginProblem>()
            attempt("A change", problems, block)
            problems.firstOrNull()?.let { _work.compareAndSet(PluginWork.Idle, PluginWork.Done(PluginResult.Failed(it))) }
        }
    }

    private companion object {
        const val TAG = "PluginManager"

        /** In characters or bytes; plugins mostly have a few ten thousand. */
        const val MAX_CODE = 2 shl 20
        const val MAX_LINKS = 5

        /** Plugins taken from one backup, and sources. */
        const val MAX_RESTORED = 100

        /** Of the names in a backup, in characters: as many as a list's names may have. */
        const val MAX_SHOWN = 200

        /** All of [stream], or null if that's more than [max] bytes. */
        fun readUpTo(stream: InputStream, max: Int): ByteArray? {
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) return bytes.toByteArray()
                if (bytes.size() + count > max) return null
                bytes.write(buffer, 0, count)
            }
        }
    }
}
