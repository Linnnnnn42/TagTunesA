package io.github.linnnnnn42.tagtunesa.data.match

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.MatchCheck
import io.github.linnnnnn42.tagtunesa.data.db.MatchMiss
import io.github.linnnnnn42.tagtunesa.data.db.MatchProposal
import io.github.linnnnnn42.tagtunesa.data.db.MatchProposalLine
import io.github.linnnnnn42.tagtunesa.data.db.PlatformCount
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.SongSought
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.SongFacts
import io.github.linnnnnn42.tagtunesa.plugins.PlatformPlace
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginAnswers
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.plugins.finder
import io.github.linnnnnn42.tagtunesa.plugins.placesOf
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** How sure it is what a song was found to be, and so where it is listed. */
enum class MatchGroup(val code: Int) {
    Certain(0),
    Unsure(1),
    NotFound(2);

    companion object {
        fun of(code: Int): MatchGroup = entries.firstOrNull { it.code == code } ?: Unsure
    }
}

val MatchProposalLine.group: MatchGroup get() = MatchGroup.of(state)

/** The songs found for one, the likeliest first. */
val MatchProposal.songs: List<PlatformSong> get() = PluginAnswers.kept(candidates)

/** Whether something was found, but the user said that it is none of that. */
val MatchProposal.isRejected: Boolean get() = state == MatchGroup.NotFound.code && songs.isNotEmpty()

val SongSought.facts: SongFacts get() = SongFacts(title, artist, album, durationMs)
val PlatformSong.facts: SongFacts get() = SongFacts(title, artist, album, durationMs, alias)

/** The song as the plugin gave it, to be asked about again. */
fun SongMatch.song(): PlatformSong {
    val given = PluginAnswers.kept(raw, title)
    return PlatformSong(
        id = itemId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        coverUrl = given?.coverUrl,
        alias = given?.alias,
        // Whatever became of the object, its id is what matters.
        raw = if (given?.id == itemId) raw else JSONObject().put("id", itemId).put("title", title).put("artist", artist).toString(),
    )
}

/**
 * Which songs of platforms the library's songs are ([SongMatch]), and what is still to be confirmed
 * ([MatchProposal]). All of it is only in the app; the files stay as they are.
 */
class MatchRepository(
    private val db: AppDatabase,
    private val plugins: suspend () -> PluginsState,
    private val artistNames: suspend () -> ArtistNames,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.matchDao()

    private val _changes = MutableStateFlow(0)

    /** Goes up when the user has changed something, unlike when a run stores what it finds. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private inline fun <T> byHand(change: () -> T): T = change().also { _changes.update { it + 1 } }

    fun ofSong(songId: Long): Flow<List<SongMatch>> = dao.observe(songId)

    /**
     * The platforms a song is matched on, as their names are stored; empty for none. Cheap enough for a
     * button: it reads nothing else, starts no plugins, and is silent while other songs are matched.
     */
    fun platformsOf(songId: Long): Flow<List<String>> = dao.observePlatformsOf(songId).distinctUntilChanged()

    val matchedIds: Flow<List<Long>> = dao.observeMatchedIds()

    /** The platforms songs are matched on, that with the most songs first, whether or not there is a plugin. */
    val platforms: Flow<List<PlatformCount>> = dao.observePlatforms()

    /** What is left for the user to confirm, or to look for by hand. */
    val proposals: Flow<List<MatchProposalLine>> = dao.observeProposals()

    /** The songs that were looked for on [platform] and aren't there, or not as the user wants them. */
    fun missedIdsOn(platform: String): Flow<List<Long>> = dao.observeMissedIds(platform)

    /**
     * Where a song can be looked up: the platforms it is matched on whose plugin is there, switched on
     * and has the [method], in the order the user gave the plugins. The first is to be asked; when it
     * has nothing, the next. Empty for a song that isn't matched. See [PlatformPlace].
     */
    suspend fun placesOf(songId: Long, method: PluginMethod? = null): List<PlatformPlace> =
        plugins().placesOf(dao.get(songId).map { SongOnPlatform(it.platform, it.song()) }, method)

    // --- What there is to do

    /** The song as it is now, null if it's gone. */
    suspend fun sought(songId: Long): SongSought? = dao.getSought(songId)

    suspend fun isMatched(songId: Long): Boolean = dao.isMatched(songId)

    suspend fun matchedIds(): Set<Long> = dao.getMatchedIds().toHashSet()

    /** The songs with a match on [platform]. */
    suspend fun idsOn(platform: String): Set<Long> = dao.getIdsOnPlatform(platform).toHashSet()

    /** Which files have been read: song -> see [MatchCheck.dateModified]. */
    suspend fun checks(): Map<Long, Long> = dao.getChecks().associate { it.songId to it.dateModified }

    /** The same for one song; null when its file hasn't been read. */
    suspend fun check(songId: Long): Long? = dao.getCheck(songId)

    /**
     * Those of the songs [ids] to search for: without anything to confirm, and not looked for in vain
     * where it would be done now, whatever has become of them on other platforms since. If [isMatchedToo],
     * also those matched, but not there. If they are [retriedOn] a platform, also those looked for in vain.
     */
    suspend fun unsearched(ids: List<Long>, isMatchedToo: Boolean = false, retriedOn: String? = null): List<Long> {
        val platform = retriedOn ?: plugins().finder?.platform
        val matched = when {
            !isMatchedToo -> matchedIds()
            platform != null -> dao.getIdsOnPlatform(platform).toHashSet()
            else -> emptySet()
        }
        val done = dao.getProposals().filter { it.group != MatchGroup.NotFound || platform == null }.mapTo(HashSet()) { it.songId }
        if (platform != null && retriedOn == null) done += dao.getMissedIds(platform)
        return ids.filter { it !in matched && it !in done }
    }

    /** A few songs of a [platform], to try whether a plugin knows them. */
    suspend fun someOn(platform: String, count: Int): List<SongMatch> = dao.getSome(platform, count)

    /**
     * What to search [platform] for to see whether it answers: what gave results there before, or a song matched
     * there. If nothing of that is known, a few songs that other platforms have, of which it may well have one.
     */
    suspend fun wordsToTry(platform: String): List<String> {
        val names = artistNames()
        fun words(match: SongMatch) = SongCandidates.words(match.song().facts, names)
        val known = dao.getWordsWithResults(platform, MatchGroup.NotFound.code) ?: someOn(platform, 1).firstOrNull()?.let(::words)
        if (known != null) return listOf(known)
        val others = dao.getAnyWordsWithResults(MatchGroup.NotFound.code, MAX_TRIES) + dao.getAny(MAX_TRIES).map(::words)
        return others.filter { it.isNotBlank() }.distinct().take(MAX_TRIES)
    }

    // --- Matches

    /**
     * Makes [found] the match of a song on its platform, in place of any other, also one under another
     * name of that platform (see [PluginsState.aliases]). False when the song is gone.
     */
    suspend fun set(songId: Long, found: SongOnPlatform): Boolean {
        val state = plugins()
        val plugin = state.pluginFor(found.platform)
        return byHand {
            db.withTransaction {
                if (!db.songDao().exists(songId) || !put(songId, found)) return@withTransaction false
                dao.get(songId).filter { it.platform != found.platform && plugin != null && state.pluginFor(it.platform)?.id == plugin.id }
                    .forEach { dao.delete(songId, it.platform) }
                forgetSearches(songId)
                true
            }
        }
    }

    /** False, and nothing changed, for what no backup could have, see [MatchLimits]. */
    private suspend fun put(songId: Long, found: SongOnPlatform): Boolean {
        fun name(text: String) = PluginAnswers.line(text, MatchLimits.MAX_NAME).orEmpty()
        val named = with(found.song) { copy(title = name(title), artist = name(artist), album = name(album), durationMs = durationMs?.takeIf { it > 0 }) }
        val song = PluginAnswers.shortened(named, MatchLimits.MAX_RAW)
        if (!with(song) { MatchLimits.areKept(found.platform, id, title, artist, album, durationMs, raw) }) return false
        val others = dao.get(songId).filter { it.platform != found.platform }
        // More than anyone has plugins; nothing would keep files and backups from bringing any number.
        others.take((others.size - MAX_PLATFORMS + 1).coerceAtLeast(0)).forEach { dao.delete(songId, it.platform) }
        dao.upsert(
            SongMatch(
                songId = songId,
                platform = found.platform,
                itemId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                createdAt = now(),
                raw = song.raw,
            ),
        )
        return true
    }

    /** Takes a match away for good: what the file says isn't read again either. */
    suspend fun remove(songId: Long, platform: String) = byHand {
        db.withTransaction {
            if (!db.songDao().exists(songId)) return@withTransaction
            dao.delete(songId, platform)
            dao.upsertCheck(MatchCheck(songId, MatchCheck.NEVER))
        }
    }

    // --- What files say

    /**
     * What the file of [read] was found to say, null for nothing. Only if it's the same song and file
     * still, and has no match by now.
     */
    suspend fun setFromFile(read: SongSought, found: SongOnPlatform?): Boolean = db.withTransaction {
        if (dao.getSought(read.id) != read) return@withTransaction false
        dao.upsertCheck(MatchCheck(read.id, read.dateModified))
        if (found == null || dao.isMatched(read.id)) return@withTransaction false
        put(read.id, found).also { if (it) forgetSearches(read.id) }
    }

    /** For a song that has got its match. If that is taken away, it is looked for as if for the first time. */
    private suspend fun forgetSearches(songId: Long) {
        dao.deleteProposal(songId)
        dao.deleteMisses(songId)
    }

    // --- What is to be confirmed

    suspend fun proposal(songId: Long): MatchProposal? = dao.getProposal(songId)

    /**
     * Keeps what searching [platform] for [words] has [found] for the user to confirm. Not if [sought] is
     * another song by now (ids change), or has got something to confirm or a match meanwhile; if
     * [isMatchedToo], only a match there counts.
     */
    suspend fun propose(
        sought: SongSought,
        platform: String,
        words: String,
        found: List<Pair<PlatformSong, Likeness>>,
        isMatchedToo: Boolean = false,
    ): Boolean = db.withTransaction {
        if (dao.getSought(sought.id)?.facts != sought.facts) return@withTransaction false
        if (if (isMatchedToo) dao.isMatchedOn(sought.id, platform) else dao.isMatched(sought.id)) return@withTransaction false
        val before = dao.getProposal(sought.id)
        if (before != null && before.state != MatchGroup.NotFound.code) return@withTransaction false
        val likely = found.filter { it.second != Likeness.Other }
        val group = when (likely.firstOrNull()?.second) {
            null -> MatchGroup.NotFound
            Likeness.Certain -> MatchGroup.Certain
            else -> MatchGroup.Unsure
        }
        // Of those that are certain there is nothing to choose from.
        val songs = likely.take(if (group == MatchGroup.Certain) 1 else MAX_CANDIDATES).map { it.first }
        if (group == MatchGroup.NotFound) dao.upsertMiss(miss(sought, platform))
        dao.upsertProposal(proposal(sought, platform, words, group, songs, songs.firstOrNull(), group == MatchGroup.Certain))
        true
    }

    /**
     * The user chose [song] among [songs], found with [words]. It is ticked then, and becomes a match
     * with the others that are. False when the song is gone.
     */
    suspend fun choose(songId: Long, platform: String, words: String, songs: List<PlatformSong>, song: PlatformSong): Boolean = byHand {
        db.withTransaction {
            val sought = dao.getSought(songId) ?: return@withTransaction false
            val before = dao.getProposal(songId)
            val isSame = before != null && before.platform == platform && before.itemId == song.id
            val group = if (isSame && before.state == MatchGroup.Certain.code) MatchGroup.Certain else MatchGroup.Unsure
            val kept = (listOf(song) + songs.filter { it.id != song.id }).take(MAX_CANDIDATES).sortedBy { songs.indexOf(it) }
            dao.upsertProposal(proposal(sought, platform, words, group, kept, song, isTicked = true))
            true
        }
    }

    /**
     * None of [songs], which [platform] has for [words], is the song. What another platform has for it stays
     * to be confirmed.
     */
    suspend fun reject(songId: Long, platform: String, words: String, songs: List<PlatformSong>) = byHand {
        db.withTransaction {
            val sought = dao.getSought(songId) ?: return@withTransaction
            val before = dao.getProposal(songId) ?: return@withTransaction
            dao.upsertMiss(miss(sought, platform))
            if (before.platform != platform && before.state != MatchGroup.NotFound.code) return@withTransaction
            dao.upsertProposal(proposal(sought, platform, words, MatchGroup.NotFound, songs.take(MAX_CANDIDATES), null, isTicked = false))
        }
    }

    private fun miss(sought: SongSought, platform: String) =
        MatchMiss(sought.id, platform, sought.title, sought.artist, sought.album, sought.durationMs)

    /** Ticks what is to be confirmed, or not, of each song (by its id) if it's still the one with the id it was [shown] with. */
    suspend fun setTicked(shown: Map<Long, String>, isTicked: Boolean) = byHand {
        db.withTransaction {
            shown.keys.chunked(500).forEach { ids ->
                dao.setTicked(dao.getProposedItems(ids).filter { shown[it.songId] == it.itemId }.map { it.songId }, isTicked)
            }
        }
    }

    /**
     * Puts the candidates of what is unsure in the order [SongCandidates.rank] has now, and shows the first. What is
     * ticked stays, and so does what the user chose. It can be cut short at any time and done again.
     */
    suspend fun reorderUnsure() {
        val names = artistNames()
        val seen = HashSet<Long>()
        while (true) {
            // Again at the end: songs may have got new ids meanwhile.
            val ids = dao.getUntickedIds(MatchGroup.Unsure.code).filter(seen::add)
            if (ids.isEmpty()) return
            // A few at a time, so that nothing else waits for long, and lists aren't read again for each.
            ids.chunked(20).forEach { part -> db.withTransaction { part.forEach { reorder(it, names) } } }
        }
    }

    private suspend fun reorder(songId: Long, artistNames: ArtistNames) {
        val before = dao.getProposal(songId)?.takeIf { it.state == MatchGroup.Unsure.code && !it.isTicked } ?: return
        val sought = dao.getSought(songId) ?: return
        val songs = before.songs
        // Another than the first was chosen by the user, and unticked again.
        if (songs.firstOrNull()?.id != before.itemId) return
        val ranked = SongCandidates.rank(sought.facts, songs, artistNames, PlatformSong::facts).map { it.first }
        if (ranked == songs) return
        dao.upsertProposal(proposal(sought, before.platform, before.words, MatchGroup.Unsure, ranked, ranked.first(), isTicked = false))
    }

    /**
     * Stores what the user confirmed: of each song (by its id) the one with the id it was [shown] with.
     * What has changed since stays to be confirmed, or is looked for again if it is the song that has. Gives how
     * many were stored.
     */
    suspend fun confirm(shown: Map<Long, String>): Int {
        var count = 0
        // In parts, as there may be thousands, with much text each.
        shown.entries.chunked(100).forEach { part ->
            db.withTransaction {
                part.forEach { (songId, itemId) ->
                    val proposal = dao.getProposal(songId)?.takeIf { it.itemId == itemId && it.isTicked } ?: return@forEach
                    val song = proposal.songs.find { it.id == itemId } ?: return@forEach
                    if (!dao.isMatchedOn(songId, proposal.platform) && put(songId, SongOnPlatform(proposal.platform, song))) count++
                    forgetSearches(songId)
                }
            }
        }
        byHand {}
        return count
    }

    private fun proposal(
        sought: SongSought,
        platform: String,
        words: String,
        group: MatchGroup,
        songs: List<PlatformSong>,
        shown: PlatformSong?,
        isTicked: Boolean,
    ) = MatchProposal(
        songId = sought.id,
        platform = platform,
        state = group.code,
        isTicked = isTicked,
        words = words,
        itemId = shown?.id.orEmpty(),
        title = shown?.title.orEmpty(),
        artist = shown?.artist.orEmpty(),
        album = shown?.album.orEmpty(),
        alias = shown?.alias.orEmpty(),
        durationMs = shown?.durationMs,
        candidates = JSONArray(songs.map { JSONObject(PluginAnswers.shortened(it, MatchLimits.MAX_RAW).raw) }).toString(),
        forTitle = sought.title,
        forArtist = sought.artist,
        forAlbum = sought.album,
        forDurationMs = sought.durationMs,
    )

    companion object {
        /** Kept for one song. */
        const val MAX_PLATFORMS = 20
        const val MAX_CANDIDATES = 5
        private const val MAX_TRIES = 3
    }
}
