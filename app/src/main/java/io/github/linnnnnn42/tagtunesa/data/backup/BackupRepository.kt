package io.github.linnnnnn42.tagtunesa.data.backup

import android.util.Log
import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.ImportedSong
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.Preset
import io.github.linnnnnn42.tagtunesa.data.db.RestoredSong
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.find
import io.github.linnnnnn42.tagtunesa.data.idOf
import io.github.linnnnnn42.tagtunesa.data.library.WaitingSongs
import io.github.linnnnnn42.tagtunesa.data.library.forgetWaitingIfEmpty
import io.github.linnnnnn42.tagtunesa.data.library.handOver
import io.github.linnnnnn42.tagtunesa.data.library.tagAllThatMayBeHidden
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistLinks
import io.github.linnnnnn42.tagtunesa.data.playlist.plainLink
import io.github.linnnnnn42.tagtunesa.data.putNamesUnder
import io.github.linnnnnn42.tagtunesa.data.toArtists
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.SongMatcher
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import kotlinx.coroutines.CancellationException
import java.util.TreeMap

/** How restoring went, for each section that was; null for the others. */
data class RestoreReport(
    val tags: RestoredTags? = null,
    val presets: RestoredPresets? = null,
    /** How many listens were added. */
    val plays: Int? = null,
    /** How many matches with songs of platforms were added. */
    val matches: Int? = null,
    /** How many imported playlists were added. */
    val playlists: Int? = null,
    /** False when the settings couldn't be written. */
    val settings: Boolean? = null,
    /**
     * How many songs weren't found, or can't be told from others like them. They get what the backup
     * has for them once a scan can tell. Those that only had the tag "Hidden from Tagi" don't count
     * when it went to all that are alike.
     */
    val waitingSongs: Int = 0,
    val plugins: RestoredPlugins? = null,
    /** How many names were put under an artist. */
    val artistNames: Int? = null,
)

data class RestoredPlugins(
    /** The names of their platforms. */
    val added: List<String> = emptyList(),
    val updated: List<String> = emptyList(),
    /** Those that couldn't be loaded or saved. */
    val failed: List<String> = emptyList(),
    val sources: Int = 0,
)

data class RestoredTags(
    val added: Int,
    /** How many songs of the library got tags they didn't have. */
    val songs: Int,
    /** How many places in the hierarchy were left out, as the tag would have come under itself. */
    val circles: Int,
    /** Tags with songs in the backup that are groups here, which can't have any. */
    val groups: List<String>,
)

data class RestoredPresets(
    val added: Int,
    /** Those that were there with another rule, and kept it. */
    val different: List<String>,
    /** Those left out, as they ask for tags that aren't there. */
    val incomplete: List<String>,
)

/** Makes backups of the app's own data, and puts them back by adding what is missing. */
class BackupRepository(
    private val db: AppDatabase,
    private val settings: SettingsBackup,
    private val plugins: Lazy<PluginBackup>,
) {
    private val dao = db.backupDao()

    suspend fun collect(sections: Set<BackupSection>, now: Long = System.currentTimeMillis()): BackupData {
        var presetNames = emptyMap<Long, String>()
        val data = db.withTransaction {
            val presets = dao.getPresets()
            presetNames = presets.associate { it.id to it.name }
            val data = BackupData(
                createdAt = now,
                tags = if (BackupSection.Tags in sections) collectTags() else null,
                appTags = if (BackupSection.Tags in sections) collectAppTags() else emptyList(),
                presets = if (BackupSection.Presets in sections) collectPresets(presets) else null,
                plays = if (BackupSection.Plays in sections) {
                    dao.getPlays().map { BackupPlay(it.songId, it.startedAt, it.listenedMs, it.durationMs, it.counted) }
                } else {
                    null
                },
                matches = if (BackupSection.Matches in sections) {
                    collectMatches()
                } else {
                    null
                },
                playlists = if (BackupSection.Playlists in sections) collectPlaylists() else null,
                artists = if (BackupSection.Artists in sections) collectArtists() else null,
            )
            if ((data.sections - BackupSection.Artists).isEmpty()) data else data.withSongs(dao.getTraits())
        }
        return data.copy(
            settings = if (BackupSection.Settings in sections) settings.collect(presetNames) else null,
            plugins = if (BackupSection.Plugins in sections) plugins.value.collect() else null,
        )
    }

    /** In parts: what the plugins gave can come to a hundred megabytes, so it is packed as it is read. */
    private suspend fun collectMatches(): List<BackupMatch> = dao.getMatchedSongIds().chunked(MATCHED_SONGS_AT_ONCE)
        .flatMap { part ->
            dao.getMatches(part).map {
                BackupMatch(
                    it.songId, it.platform, it.itemId, it.title, it.artist, it.album, it.durationMs, it.createdAt, PackedText.of(it.raw),
                )
            }
        }
        .sortedWith(compareBy({ it.createdAt }, { it.song }, { it.platform }))

    private suspend fun collectPlaylists(): List<BackupPlaylist> {
        val playlistDao = db.playlistDao()
        // The links alone wouldn't tell it any more on another phone.
        playlistDao.noticeTakenOff()
        val names = db.tagDao().getAllTags().associate { it.id to it.name }
        return playlistDao.getAll().map { playlist ->
            BackupPlaylist(
                playlist.link, playlist.platform, names[playlist.tagId] ?: playlist.tagName, playlist.songCount, playlist.createdAt,
                playlistDao.getSongs(playlist.id).map { BackupPlaylistSong(it.itemId, it.songId, ImportedState.of(it.state)) },
            )
        }
    }

    private suspend fun collectTags(): List<BackupTag> {
        val tags = db.tagDao().getAllTags().sortedWith(compareBy({ it.createdAt }, { it.id }))
        val names = tags.associate { it.id to it.name }
        val parents = db.tagDao().getTagEdges().groupBy({ it.childId }, { it.parentId })
        val songs = db.tagDao().getAllLinks().groupBy({ it.tagId }, { it.songId })
        return tags.map { tag ->
            BackupTag(tag.name, tag.isGroup, tag.createdAt, parents[tag.id].orEmpty().mapNotNull { names[it] }, songs[tag.id].orEmpty())
        }
    }

    /** The app's own tags that songs were given. */
    private suspend fun collectAppTags(): List<BackupAppTag> = AppTag.entries.filter { it.onSongs }
        .map { BackupAppTag(it.key, db.tagDao().getSongIdsOfTag(it.id)) }
        .filter { it.songs.isNotEmpty() }

    /** Those with several names. An artist that is only in a rule comes with that. */
    private suspend fun collectArtists(): List<BackupArtist> = db.artistDao().getAll().toArtists().filter { it.keys.size > 1 }
        .map { artist ->
            val shown = TitleText.key(artist.name)
            BackupArtist(artist.name, artist.names.filter { TitleText.key(it) != shown })
        }

    private suspend fun collectPresets(presets: List<Preset>): List<BackupPreset> {
        val names = db.tagDao().getAllTags().associate { it.id to it.name }
        val artists = db.artistDao().getAll().associate { it.id to it.name }
        val rules = db.presetDao().getAllPresetTags().groupBy { it.presetId }
        return presets.map { preset ->
            val rule = rules[preset.id].orEmpty().mapNotNull { row ->
                BackupRule(names[row.tagId], AppTag.of(row.tagId)?.key, TagFilterState.fromCode(row.state), artists[row.tagId])
                    .takeIf { it.state != TagFilterState.Neutral && (it.name ?: it.appKey ?: it.artist) != null }
            }
            BackupPreset(preset.name, preset.createdAt, preset.pinned, preset.coverSongId, rule)
        }
    }

    /** With the songs of [library], those that wait included, and numbers for them in place of the ids here. */
    private fun BackupData.withSongs(library: List<SongTraits>): BackupData {
        val songs = library.sortedWith(compareBy({ it.path }, { it.id }))
        val numbers = HashMap<Long, Long>()
        songs.forEachIndexed { i, song -> numbers[song.id] = i + 1L }
        return copy(
            songs = songs.map { it.copy(id = numbers.getValue(it.id)) },
            tags = tags?.map { tag -> tag.copy(songs = tag.songs.mapNotNull { numbers[it] }.sorted()) },
            appTags = appTags.map { tag -> tag.copy(songs = tag.songs.mapNotNull { numbers[it] }.sorted()) },
            // The song of a cover may be gone.
            presets = presets?.map { preset -> preset.copy(cover = preset.cover?.let { numbers[it] }) },
            plays = plays?.mapNotNull { play -> numbers[play.song]?.let { play.copy(song = it) } },
            matches = matches?.mapNotNull { match -> numbers[match.song]?.let { match.copy(song = it) } },
            playlists = playlists?.map { playlist ->
                playlist.copy(songs = playlist.songs.map { it.copy(song = it.song?.let(numbers::get)) }.filter { it.song != null || it.isDecision })
            },
        )
    }

    /**
     * Adds what [data] has in [sections] and isn't here. The songs' ids mustn't change meanwhile, see
     * `LibraryRepository.withSongsAtRest`. The plugins have [restorePlugins]. The settings come last and
     * on their own, as they are kept elsewhere: all the rest is there even if that fails.
     */
    suspend fun restore(data: BackupData, sections: Set<BackupSection>): RestoreReport {
        val report = db.withTransaction { Restoring(data, sections).run() }
        val stored = data.settings?.takeIf { BackupSection.Settings in sections } ?: return report
        val written = try {
            settings.restore(stored, dao.getPresets().associate { it.name to it.id })
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Restoring the settings failed", e)
            false
        }
        return report.copy(settings = written)
    }

    /** What [restorePlugins] would do. Nothing if that can't be told: the rest of the backup is fine then too. */
    suspend fun previewPlugins(data: BackupData): List<PluginPreview> = try {
        data.plugins?.let { plugins.value.preview(it) }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "The plugins here can't be read", e)
        emptyList()
    }

    /** Restores the plugins of [data], which concerns no songs. Null if there are none in it. */
    suspend fun restorePlugins(data: BackupData): RestoredPlugins? = data.plugins?.let { plugins.value.restore(it) }

    /**
     * Deletes what is kept for songs of restored backups that weren't found, see [WaitingSongs.forget].
     * To be run in `LibraryRepository.withSongsAtRest` too.
     */
    suspend fun forgetWaiting() = WaitingSongs(db).forget()

    /** One restore of the database's part. */
    private inner class Restoring(data: BackupData, sections: Set<BackupSection>) {
        private val songs = data.songs
        private val tags = data.tags.takeIf { BackupSection.Tags in sections }
        private val appTags = data.appTags
        private val artists = data.artists.takeIf { BackupSection.Artists in sections }
        private val presets = data.presets.takeIf { BackupSection.Presets in sections }
        private val plays = data.plays.takeIf { BackupSection.Plays in sections }
        private val matches = data.matches.takeIf { BackupSection.Matches in sections }
        private val playlists = data.playlists.takeIf { BackupSection.Playlists in sections }

        // What the backup has for each of its songs that is to be put here.
        private val newLinks = HashMap<Long, MutableSet<Long>>()
        private val newPlays = HashMap<Long, MutableList<BackupPlay>>()
        private val newCovers = HashMap<Long, MutableList<Long>>()

        /** The rows of the new playlists without their songs, which come with [placeSongs]. */
        private val newPlaylists = ArrayList<Pair<ImportedPlaylist, List<BackupPlaylistSong>>>()
        private val playlistSongs = HashSet<Long>()

        /** All of them: where a song has a match on the platform here, that one stays. */
        private val newMatches: Map<Long, List<BackupMatch>> = matches.orEmpty().groupBy { it.song }
            .mapValues { (_, matches) -> matches.takeLast(MatchRepository.MAX_PLATFORMS) }

        suspend fun run(): RestoreReport {
            // The tags this puts on mustn't hide what the user took off.
            db.playlistDao().noticeTakenOff()
            val restoredTags = tags?.let { restoreTags(it) }
            // Before the presets, whose rules are to have each artist once.
            val restoredNames = artists?.sumOf { restoreNames(it) }
            val restoredPresets = presets?.let { restorePresets(it) }
            val addedPlays = plays?.let { selectPlays(it) }
            playlists?.let { addPlaylists(it) }
            val placed = placeSongs()
            return RestoreReport(
                tags = restoredTags?.copy(songs = placed.tagged),
                presets = restoredPresets,
                plays = addedPlays,
                matches = matches?.let { placed.matched },
                playlists = playlists?.let { newPlaylists.size },
                waitingSongs = placed.waiting,
                artistNames = restoredNames,
            )
        }

        /**
         * Puts the names of [artist] together here, and returns how many there are more. What the user has put
         * together here stays, and so does the name it is shown as: a name that is with another artist is left there.
         */
        private suspend fun restoreNames(artist: BackupArtist): Int {
            val here = db.artistDao().getAll().toArtists()
            val several = here.filter { it.keys.size > 1 }
            val shown = TitleText.key(artist.name)
            val aliases = artist.names.mapTo(HashSet(), TitleText::key)
            val home = several.firstOrNull { shown in it.keys } ?: several.firstOrNull { TitleText.key(it.name) in aliases }
            val taken = several.filter { it != home }.flatMapTo(HashSet()) { it.keys }
            val names = (listOf(artist.name) + artist.names).distinctBy(TitleText::key)
                .filter { name -> TitleText.key(name).let { it.isNotEmpty() && it !in taken && home?.keys?.contains(it) != true } }
            // Without one here the first is the artist, and one name alone is nothing to keep.
            if (names.size < if (home == null) 2 else 1) return 0
            db.putNamesUnder(home?.id ?: db.artistDao().idOf(names.first()), names)
            return if (home == null) names.size - 1 else names.size
        }

        private suspend fun restoreTags(tags: List<BackupTag>): RestoredTags {
            val dao = db.tagDao()
            val byName = tagsByName()
            var added = 0
            tags.forEach { tag ->
                if (tag.name !in byName) {
                    val new = Tag(name = tag.name, createdAt = tag.createdAt, isGroup = tag.isGroup)
                    byName[tag.name] = new.copy(id = dao.insertTag(new))
                    added++
                }
            }

            val ids = byName.values.map { it.id }
            val edges = dao.getTagEdges().mapTo(LinkedHashSet()) { TagEdge(it.parentId, it.childId) }
            var graph = TagGraph(ids, edges)
            var circles = 0
            tags.forEach { tag ->
                tag.parents.forEach { parent ->
                    val edge = TagEdge(byName.getValue(parent).id, byName.getValue(tag.name).id)
                    when {
                        edge in edges -> Unit
                        graph.canLink(edge.parentId, edge.childId) -> {
                            dao.insertTagEdge(TagParent(edge.parentId, edge.childId))
                            edges += edge
                            graph = TagGraph(ids, edges)
                        }
                        else -> circles++
                    }
                }
            }

            val groups = ArrayList<String>()
            tags.filter { it.songs.isNotEmpty() }.forEach { tag ->
                val here = byName.getValue(tag.name)
                if (here.isGroup) groups += here.name else tag.songs.forEach { newLinks.getOrPut(it, ::LinkedHashSet) += here.id }
            }
            // The app's own are always here, by a fixed id. A tag of the user's with the name of one is
            // among those above, and stays apart from it.
            appTags.forEach { tag ->
                val id = tag.appTag?.id ?: return@forEach
                tag.songs.forEach { newLinks.getOrPut(it, ::LinkedHashSet) += id }
            }
            return RestoredTags(added, songs = 0, circles, groups)
        }

        private suspend fun restorePresets(presets: List<BackupPreset>): RestoredPresets {
            val dao = db.presetDao()
            val tagsByName = tagsByName()
            val here = TreeMap<String, Preset>(String.CASE_INSENSITIVE_ORDER)
            this@BackupRepository.dao.getPresets().associateByTo(here) { it.name }
            var added = 0
            val different = ArrayList<String>()
            val incomplete = ArrayList<String>()
            presets.forEach { preset ->
                // Null when a tag isn't here, such as when the tags were left out. Artists always are, with or without
                // songs: one that isn't stored yet has no id here, and gets one only for a preset that is added.
                // Two of its artists may be one here: then the state of the name that is shown counts.
                val (shown, others) = preset.rule.map { part -> part to part.artist?.let { db.artistDao().find(it) } }
                    .partition { (part, artist) -> artist != null && TitleText.key(artist.name) == TitleText.key(part.artist.orEmpty()) }
                val parts = (shown + others).map { (part, artist) ->
                    Triple(artist?.id ?: part.appTag?.id ?: part.name?.let { tagsByName[it]?.id }, part.artist, part.state)
                }.distinctBy { (id, artist) -> id ?: artist }
                val rule = parts.takeIf { all -> all.none { (id, artist) -> id == null && artist == null } }
                val existing = here[preset.name]
                when {
                    existing != null -> {
                        val own = dao.getTagsOfPreset(existing.id).associate { it.tagId to TagFilterState.fromCode(it.state) }
                        if (own.filterValues { it != TagFilterState.Neutral } != rule?.associate { (id, _, state) -> id to state }) {
                            different += preset.name
                        } else if (existing.coverSongId == null) {
                            // Such as one restored before whose cover's song the user stopped waiting for.
                            preset.cover?.let { newCovers.getOrPut(it, ::ArrayList) += existing.id }
                        }
                    }
                    rule == null -> incomplete += preset.name
                    else -> {
                        val new = Preset(name = preset.name, createdAt = preset.createdAt, pinned = preset.pinned)
                        val id = dao.insertPreset(new)
                        rule.forEach { (tagId, artist, state) ->
                            dao.restorePresetTag(id, tagId ?: db.artistDao().idOf(requireNotNull(artist)), state.code)
                        }
                        preset.cover?.let { newCovers.getOrPut(it, ::ArrayList) += id }
                        here[preset.name] = new.copy(id = id)
                        added++
                    }
                }
            }
            return RestoredPresets(added, different, incomplete)
        }

        /**
         * Leaves out the listens there are already. Only one song plays at a time, so the moment one
         * began tells it, even when its song's plays went to a copy of it since.
         */
        private suspend fun selectPlays(plays: List<BackupPlay>): Int {
            val times = dao.getPlayTimes().toHashSet()
            var added = 0
            plays.forEach { play ->
                if (times.add(play.startedAt)) {
                    newPlays.getOrPut(play.song, ::ArrayList) += play
                    added++
                }
            }
            return added
        }

        /** Leaves out those whose link is here already. Without its tag, one waits for the user to choose another. */
        private suspend fun addPlaylists(playlists: List<BackupPlaylist>) {
            val playlistDao = db.playlistDao()
            val tags = tagsByName()
            val here = playlistDao.getAll().mapTo(HashSet()) { it.plainLink to it.platform }
            playlists.forEach { playlist ->
                val link = PlaylistLinks.plain(playlist.link, playlist.platform)
                if (!here.add(link to playlist.platform)) return@forEach
                val tag = tags[playlist.tag]?.takeIf { !it.isGroup }
                val row = ImportedPlaylist(
                    link = PlaylistLinks.toStore(playlistDao, link, playlist.platform), platform = playlist.platform, tagId = tag?.id,
                    tagName = playlist.tag, songCount = playlist.songCount, createdAt = playlist.createdAt,
                )
                newPlaylists += row.copy(id = playlistDao.insert(row)) to playlist.songs
                playlist.songs.mapNotNullTo(playlistSongs) { it.song }
            }
        }

        /**
         * Gives the new playlists their songs, which are at [places] now. Only where the tag has [just] been put on
         * does it count as the playlist's: what was there before may be the user's own.
         */
        private suspend fun fillPlaylists(places: Map<Long, Long>, just: Set<SongTag>) = newPlaylists.forEach { (playlist, songs) ->
            val tagId = playlist.tagId
            val tagged = tagId?.let { db.tagDao().getSongIdsOfTag(it) }.orEmpty().toHashSet()
            val placedElsewhere = tagId?.let { db.playlistDao().getPlacedElsewhere(it, playlist.id) }.orEmpty().toHashSet()
            val rows = songs.mapNotNull { song ->
                val songId = song.song?.let(places::get)
                val state = when {
                    song.state != ImportedState.Placed && song.state != ImportedState.Own -> song.state
                    songId == null || tagId == null -> ImportedState.Open
                    songId !in tagged -> ImportedState.Open
                    song.state == ImportedState.Placed && (SongTag(songId, tagId) in just || songId in placedElsewhere) -> ImportedState.Placed
                    else -> ImportedState.Own
                }
                if (songId == null && !song.isDecision) null else ImportedSong(playlist.id, song.itemId, songId, state.code)
            }
            db.playlistDao().insertSongs(rows)
        }

        private suspend fun tagsByName(): TreeMap<String, Tag> =
            db.tagDao().getAllTags().associateByTo(TreeMap(String.CASE_INSENSITIVE_ORDER)) { it.name }

        /** Finds the backup's songs here, or lets them wait, and gives them what is theirs. */
        private suspend fun placeSongs(): Placed {
            val (waiting, library) = dao.getTraits().partition { it.id < 0 }
            // All of them, whatever is restored: it takes both of two copies to tell them apart.
            val inLibrary = SongMatcher.match(songs, library)
            val inWaiting = SongMatcher.match(songs, waiting)
            var nextId = minOf(0L, waiting.minOfOrNull { it.id } ?: 0L) - 1
            val links = ArrayList<SongTag>()
            val records = ArrayList<PlayRecord>()
            val newSongs = ArrayList<Song>()
            val covers = ArrayList<Pair<Long, Long>>()
            val placedMatches = ArrayList<Pair<Long, BackupMatch>>()
            val stillWaiting = HashSet<Long>()
            val places = HashMap<Long, Long>()
            songs.forEach { song ->
                val found = inLibrary[song.id]
                val kept = inWaiting[song.id]
                if (found != null && kept != null) {
                    db.handOver(kept, found)
                    db.songDao().deleteByIds(listOf(kept))
                }
                val hasNew = song.id in newLinks || song.id in newPlays || song.id in newMatches || song.id in newCovers ||
                    song.id in playlistSongs
                val target = found ?: kept ?: if (hasNew) nextId-- else return@forEach
                places[song.id] = target
                if (found == null) stillWaiting += target
                if (found == null && kept == null) newSongs += waitingSong(target, song)
                newLinks[song.id]?.mapTo(links) { SongTag(target, it) }
                newPlays[song.id]?.mapTo(records) {
                    PlayRecord(
                        songId = target,
                        startedAt = it.startedAt,
                        listenedMs = it.listenedMs,
                        durationMs = it.durationMs,
                        counted = it.counted,
                    )
                }
                newCovers[song.id]?.mapTo(covers) { it to target }
                newMatches[song.id]?.mapTo(placedMatches) { target to it }
            }
            newSongs.chunked(500).forEach { db.songDao().upsert(it) }
            val rows = links.chunked(1000).flatMap { dao.insertLinks(it) }
            records.chunked(1000).forEach { dao.insertPlays(it) }
            val matched = placedMatches.chunked(MATCHED_SONGS_AT_ONCE).sumOf { part ->
                val new = part.map { (songId, match) ->
                    SongMatch(
                        songId, match.platform, match.itemId, match.title, match.artist, match.album, match.durationMs, match.createdAt,
                        match.raw.text,
                    )
                }
                dao.insertMatches(new).count { it != -1L }
            }
            covers.forEach { (preset, song) -> db.presetDao().setCover(preset, song) }
            fillPlaylists(places, just = links.zip(rows).filter { it.second != -1L }.mapTo(HashSet()) { it.first })

            if (dao.hasWaiting()) dao.markRestored(inLibrary.values.map(::RestoredSong))
            // Which of several copies a song is can't be told, but all of them can be hidden from Tagi.
            val hidden = db.tagAllThatMayBeHidden()
            val withSomething = db.forgetWaitingIfEmpty()
            val tagged = links.zip(rows).filter { (link, row) -> row != -1L && link.songId > 0 }.mapTo(HashSet()) { it.first.songId }
            return Placed(
                tagged = (tagged + hidden).size,
                waiting = stillWaiting.count { it in withSomething },
                matched = matched,
            )
        }

        private fun waitingSong(id: Long, song: SongTraits) = Song(
            id = id,
            uri = "",
            path = song.path,
            filename = song.path.substringAfterLast('/'),
            inMusicDir = false,
            title = song.title,
            artist = song.artist,
            // Tells the versions of a song apart, see `SongMatcher`.
            album = song.album,
            durationMs = song.durationMs,
            size = song.size,
        )
    }

    /** [tagged]: songs of the library that got tags. [waiting]: songs that aren't in it. [matched]: matches that are new. */
    private class Placed(val tagged: Int, val waiting: Int, val matched: Int)

    /** What the user said about it, which is worth keeping without a song too. */
    private val BackupPlaylistSong.isDecision: Boolean get() = state == ImportedState.TakenOff || state == ImportedState.Rejected

    private companion object {
        const val TAG = "BackupRepository"
        const val MATCHED_SONGS_AT_ONCE = 100
    }
}
