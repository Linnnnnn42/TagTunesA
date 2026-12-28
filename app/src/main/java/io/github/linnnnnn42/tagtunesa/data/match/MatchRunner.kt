package io.github.linnnnnn42.tagtunesa.data.match

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.db.MatchCheck
import io.github.linnnnnn42.tagtunesa.data.db.SongSought
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.SongFacts
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Which songs are to be matched. */
sealed interface MatchScope {
    /** Those of the library without a match. */
    data object All : MatchScope

    /** Those of them with the tag [id], or one under it. */
    data class Tagged(val id: Long) : MatchScope

    /** Those with a match on a [platform] there is no plugin for, to find them on another as well. */
    data class OnPlatform(val platform: String) : MatchScope

    /** Those of [ids] that weren't found, to try them once more, on [platform]. Until then they stay as they are. */
    data class Again(val ids: Set<Long>, val platform: String) : MatchScope

    /** Whether songs that are matched, but elsewhere, are looked for too. */
    val hasMatched: Boolean get() = this is OnPlatform || this is Again

    /** The only platform to search on, or null for the user's first. */
    val searchedOn: String? get() = (this as? Again)?.platform
}

/** One of the songs to go through, as far as is needed for all of them. */
data class SongToMatch(val id: Long, val dateModified: Long)

enum class MatchPhase { Files, Searching }

sealed interface MatchRun {
    data object Idle : MatchRun

    /** [done] of [total] songs in this [phase]; [platform] is null for the user's first. */
    data class Running(val phase: MatchPhase, val done: Int, val total: Int, val platform: String? = null) : MatchRun

    /** How it went, until the next run or the user has seen it. */
    data class Ended(
        val end: MatchEnd,
        /** Songs matched by what their files say. */
        val fromFiles: Int = 0,
        val searched: Int = 0,
        /** Songs whose search failed; they are looked for next time. */
        val failed: Int = 0,
        /** What went wrong last. */
        val error: PluginException.Kind? = null,
        /** Of songs that weren't found before, and still count as that if nothing was found now. */
        val isRetry: Boolean = false,
    ) : MatchRun
}

enum class MatchEnd {
    /** All songs were gone through. */
    Done,

    /** The user stopped it. */
    Stopped,

    /** No plugin can look for songs. */
    NoPlugin,

    /** The plugin can't be used, or several searches in a row failed. */
    PluginFailed,

    /** Nothing at all was found for [MatchRunner.MAX_EMPTY] songs in a row, nor for one the platform has or may have. */
    OnlyEmpty,

    /** A mistake in the app or no room on the phone, most likely. */
    Unforeseen,
}

/**
 * Goes through many songs to find out what they are on a platform: first by what MusicFree wrote into
 * their files, then by searching with the first plugin. Everything is kept at once, so that it can be
 * stopped, or the app ended, at any time, and goes on from there the next time. One per process, so that
 * it goes on when the page is left. To be used on the main thread, which [scope] runs on too.
 *
 * A platform is asked by two at a time and with pauses, and once per song. What fails isn't tried again
 * in the same run, and after a few failures in a row it ends.
 *
 * Some platforms give nothing but empty answers once they have been asked too often. So after many of them in
 * a row the platform is asked for something it is known to have, or that others have. If it has that, the songs really aren't there;
 * if not, or if nothing is known, the run ends without keeping them as not found. The songs are searched for in
 * no particular [order], so that the next run doesn't come upon the same ones first and end there again.
 */
class MatchRunner(
    private val scope: CoroutineScope,
    private val matches: MatchRepository,
    /** The songs in question, whether or not they are matched. */
    private val songsOf: suspend (MatchScope) -> List<SongToMatch>,
    private val search: () -> SongSearch,
    private val read: (File, String) -> SongOnPlatform? = MusicFreeTag::read,
    private val order: (List<Long>) -> List<Long> = { it.shuffled() },
    private val pauseMs: Long = 400,
) {
    private val _state = MutableStateFlow<MatchRun>(MatchRun.Idle)
    val state: StateFlow<MatchRun> = _state.asStateFlow()

    private var job: Job? = null

    /** Ends a run, with the plugin's error if it was one. */
    private class EndException(val end: MatchEnd, val error: PluginException.Kind? = null) : Exception(end.name)

    private class Unanswered(val sought: SongSought, val platform: String, val words: String)

    /** What several searches at the same time have in common. */
    private class Streaks {
        val failed = AtomicInteger()
        val mutex = Mutex()

        /** The songs nothing was found for since the last answer that had something. */
        val empty = ArrayList<Unanswered>()

        /** What the last answer that had something was for: the platform and the words. */
        var answered: Pair<String, String>? = null
    }

    private class Counts(private val isRetry: Boolean) {
        val fromFiles = AtomicInteger()
        val searched = AtomicInteger()
        val failed = AtomicInteger()

        @Volatile
        var error: PluginException.Kind? = null

        fun ended(end: MatchEnd, error: PluginException.Kind? = this.error) =
            MatchRun.Ended(end, fromFiles.get(), searched.get(), failed.get(), error, isRetry)
    }

    fun start(what: MatchScope) {
        if (_state.value is MatchRun.Running) return
        _state.value = MatchRun.Running(MatchPhase.Files, 0, 0, what.searchedOn)
        val counts = Counts(isRetry = what is MatchScope.Again)
        job = scope.launch {
            _state.value = try {
                withContext(Dispatchers.IO) { run(what, counts) }
                counts.ended(MatchEnd.Done)
            } catch (e: CancellationException) {
                // By stop(), after which nothing is running any more, or with the app's scope.
                _state.value = counts.ended(MatchEnd.Stopped)
                throw e
            } catch (e: EndException) {
                counts.ended(e.end, e.error)
            } catch (e: Exception) {
                Log.e(TAG, "Matching ended", e)
                counts.ended(MatchEnd.Unforeseen)
            }
        }
    }

    /** The state is [MatchRun.Ended] once nothing of it is going on any more. */
    fun stop() {
        job?.cancel()
    }

    /** The user has seen how it went. */
    fun dismiss() {
        _state.update { if (it is MatchRun.Ended) MatchRun.Idle else it }
    }

    private suspend fun run(what: MatchScope, counts: Counts) {
        val seen = HashSet<Long>()
        while (true) {
            // Again at the end: songs may have got new ids meanwhile, or new ones come.
            val songs = songsOf(what).filter { seen.add(it.id) }
            if (songs.isEmpty()) return
            if (what !is MatchScope.OnPlatform) readFiles(songs, what, counts)
            searchFor(songs, what, counts)
        }
    }

    private suspend fun readFiles(songs: List<SongToMatch>, what: MatchScope, counts: Counts) {
        val matched = matches.matchedIds()
        val checks = matches.checks()
        val unread = songs.filter { song ->
            val check = checks[song.id]
            song.id !in matched && check != MatchCheck.NEVER && check != song.dateModified
        }
        // One after another: a file's tags may have a picture of many megabytes.
        unread.forEachIndexed { index, song ->
            progress(what, MatchPhase.Files, index, unread.size)
            currentCoroutineContext().ensureActive()
            val sought = matches.sought(song.id) ?: return@forEachIndexed
            val file = File(sought.path)
            // On a card that is out, say: next time.
            if (!file.canRead()) return@forEachIndexed
            if (matches.setFromFile(sought, read(file, sought.title))) counts.fromFiles.incrementAndGet()
        }
    }

    private suspend fun searchFor(songs: List<SongToMatch>, what: MatchScope, counts: Counts) {
        val search = search()
        val left = order(matches.unsearched(songs.map { it.id }, what.hasMatched, retriedOn = what.searchedOn))
        if (left.isEmpty()) return
        progress(what, MatchPhase.Searching, 0, left.size)
        val next = AtomicInteger()
        val done = AtomicInteger()
        val streaks = Streaks()
        coroutineScope {
            repeat(WORKERS) { worker ->
                launch {
                    delay(worker * pauseMs / WORKERS)
                    while (true) {
                        val id = left.getOrNull(next.getAndIncrement()) ?: break
                        searchFor(id, search, what, counts, streaks)
                        progress(what, MatchPhase.Searching, done.incrementAndGet(), left.size)
                        delay(pauseMs)
                    }
                }
            }
        }
        // Too few to say that anything is wrong. There are more if the platform couldn't be checked.
        if (streaks.empty.size < MAX_EMPTY) keepNotFound(streaks.empty, what.hasMatched, counts)
    }

    private suspend fun keepNotFound(songs: List<Unanswered>, isMatchedToo: Boolean, counts: Counts) = songs.forEach {
        matches.propose(it.sought, it.platform, it.words, emptyList(), isMatchedToo)
        counts.searched.incrementAndGet()
    }

    private suspend fun searchFor(id: Long, search: SongSearch, what: MatchScope, counts: Counts, streaks: Streaks) {
        // As it is now: its tags or id may have changed since the run began.
        val sought = matches.sought(id) ?: return
        val words = SongCandidates.words(sought.facts)
        if (words.isEmpty()) return
        try {
            val found = search.find(words, sought.facts, what.searchedOn, isOnly = what.searchedOn != null)
            streaks.mutex.withLock {
                // Whatever another platform left open says nothing about this one; it is looked for next time.
                streaks.empty.removeAll { it.platform != found.platform }
                if (found.songs.isEmpty()) {
                    streaks.empty += Unanswered(sought, found.platform, words)
                } else {
                    streaks.answered = found.platform to words
                }
                if (found.songs.isNotEmpty() || (streaks.empty.size >= MAX_EMPTY && hasWhatIsKnown(found.platform, search, streaks))) {
                    keepNotFound(streaks.empty, what.hasMatched, counts)
                    streaks.empty.clear()
                }
                // Not before the platform has been checked, or a check that fails each time would never count.
                streaks.failed.set(0)
            }
            if (found.songs.isEmpty()) return
            matches.propose(sought, found.platform, words, found.songs, what.hasMatched)
            counts.searched.incrementAndGet()
        } catch (_: NoFinderException) {
            throw EndException(MatchEnd.NoPlugin)
        } catch (e: PluginException) {
            Log.w(TAG, "A search failed", e)
            counts.failed.incrementAndGet()
            counts.error = e.kind
            if (e.kind in HOPELESS || streaks.failed.incrementAndGet() >= MAX_FAILURES) throw EndException(MatchEnd.PluginFailed, e.kind)
        }
    }

    /**
     * Whether [platform] finds what it has found before, a song that is matched there, or at least one that others
     * have. Ends the run if it doesn't, or if there is nothing to ask for. Fails as any search does; the streak stays open then, and the
     * next empty answer leads here again. The other search waits meanwhile, so there are no more at once.
     */
    private suspend fun hasWhatIsKnown(platform: String, search: SongSearch, streaks: Streaks): Boolean {
        val known = streaks.answered?.takeIf { it.first == platform }?.second
        for (words in if (known != null) listOf(known) else matches.wordsToTry(platform)) {
            delay(pauseMs)
            val found = search.find(words, SongFacts(words, null, null, null), platform)
            // The plugin was changed at this moment: that says nothing about the platform.
            if (found.platform != platform) return false
            if (found.songs.isNotEmpty()) return true
        }
        throw EndException(MatchEnd.OnlyEmpty)
    }

    private fun progress(what: MatchScope, phase: MatchPhase, done: Int, total: Int) {
        // Two count at the same time, and the later one may come first.
        _state.update { now ->
            if (now is MatchRun.Running && now.phase == phase && now.total == total && now.done > done) now
            else MatchRun.Running(phase, done, total, what.searchedOn)
        }
    }

    companion object {
        private const val TAG = "MatchRunner"

        /** The engine takes four calls at once, and others may want to ask something too. */
        private const val WORKERS = 2
        private const val MAX_FAILURES = 5

        /** After so many songs in a row without a single result it is checked whether the platform still answers. */
        const val MAX_EMPTY = 20

        /** Trying the next song wouldn't help. */
        private val HOPELESS = setOf(
            PluginException.Kind.NotLoaded, PluginException.Kind.Off, PluginException.Kind.Missing, PluginException.Kind.Unsupported,
        )
    }
}
