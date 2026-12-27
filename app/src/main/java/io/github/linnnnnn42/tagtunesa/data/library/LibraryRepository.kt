package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongStamp
import io.github.linnnnnn42.tagtunesa.domain.AlbumNames
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricsText
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val done: Int, val total: Int) : ScanState
}

data class ScanResult(val added: Int, val changed: Int, val removed: Int, val total: Int) {
    val hasChanges: Boolean get() = added + changed + removed > 0
}

/**
 * Keeps the Room song table in sync with MediaStore. Scans are incremental: only new files and
 * files whose modification time / size / path changed are (re)parsed; vanished files are removed
 * together with their tag links, which a deleted duplicate hands over first (see [SongRemover]).
 * A song MediaStore merely doesn't list stays (see [MissingSongs]).
 */
class LibraryRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    private val source = MediaStoreSource(context)
    private val reader = MetadataReader(context)
    private val coverDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val scanMutex = Mutex()
    private val remover = SongRemover(db, settings)
    private val storage = PhoneStorage(source)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val parseDispatcher = Dispatchers.IO.limitedParallelism(4)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private val _renumbered = MutableSharedFlow<Map<Long, Long>>(extraBufferCapacity = 16)

    /**
     * Songs that got new ids: old id -> new id, to be applied all at once, as one song's new id may
     * be another's old one. The library and the settings have them already; whoever else holds on
     * to ids, such as the player's queue, has to follow.
     */
    val renumbered: SharedFlow<Map<Long, Long>> = _renumbered.asSharedFlow()

    /** Songs visible with the current library scope setting, unsorted. */
    val songs: Flow<List<Song>> = combine(db.songDao().observeAll(), settings.settings) { songs, s ->
        LibraryFolders.inLibrary(
            songs,
            all = s.libraryScope == LibraryScope.All,
            folders = s.libraryFolders,
            path = { it.path },
            inMusicDir = { it.inMusicDir },
        )
    }

    private val _unlisted = MutableStateFlow<Set<Long>>(emptySet())

    /** Songs of the library MediaStore doesn't list, as the last scan found: on a card that is out, say. */
    val unlisted: StateFlow<Set<Long>> = _unlisted.asStateFlow()

    /** Every scanned song's file path, whatever the library scope: what the folders are picked from. */
    val allPaths: Flow<List<String>> = db.songDao().observeAll().map { songs -> songs.map { it.path } }

    /** Emits when MediaStore reports changes to the audio collection. */
    fun mediaStoreChanges(): Flow<Unit> = source.changes()

    suspend fun hasCachedSongs(): Boolean = db.songDao().count() > 0

    /**
     * Whatever reads or changes the songs' ids goes through here: one at a time, and only once the
     * songs' new ids are everywhere, should the app have stopped while handing them out.
     */
    private suspend fun <T> exclusively(block: suspend () -> T): T = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            remover.settle()
            block()
        }
    }

    /** Call before anything goes by the ids stored in the settings, such as the last queue. */
    suspend fun settle() = exclusively {}

    /** Null when MediaStore doesn't answer: nothing has changed then, and the next scan sees to it. */
    suspend fun scan(): ScanResult? = exclusively { doScan()?.result }

    /** [newIds]: old id -> new id of the songs that got another one. */
    private class Scan(val result: ScanResult, val newIds: Map<Long, Long>)

    private suspend fun doScan(): Scan? = try {
        scanNow()
    } finally {
        _scanState.value = ScanState.Idle
    }

    private suspend fun scanNow(): Scan? {
        val started = System.currentTimeMillis()
        val dao = db.songDao()
        val version = source.version()
        val storedVersion = settings.mediaStoreVersion()
        // Not what was listed while the numbering changed.
        val audio = source.queryAudio()?.takeIf { source.version() == version }
        val before = dao.getStamps()
        val numbering = Numbering.of(storedVersion, version)
        val missing = audio?.let { MissingSongs.sort(before, it, storage, numbering) }
        if (audio == null || missing == null) {
            Log.w(TAG, "MediaStore doesn't answer, scan skipped")
            return null
        }

        val newIds = missing.newIds
        val gone = missing.gone.mapTo(HashSet()) { newIds[it] ?: it }
        val kept = missing.kept.mapTo(HashSet()) { newIds[it] ?: it }
        if (kept.isNotEmpty()) Log.i(TAG, "${kept.size} songs aren't listed, but not gone either")

        var stamps = before.associateBy { it.id }
        if (newIds.isNotEmpty() || gone.isNotEmpty()) {
            // New ids first, so that a deleted duplicate's copy is found under its own.
            remover.renumber(missing.renumbered, missing.parked)
            if (newIds.isNotEmpty()) {
                Log.i(TAG, "${newIds.size} songs got new ids, MediaStore's numbering: $numbering")
                _renumbered.tryEmit(newIds)
            }
            remover.removeGone(gone)
            stamps = dao.getStamps().associateBy { it.id }
        }
        _unlisted.value = kept
        val toParse = audio.filter { file ->
            val stamp = stamps[file.id]
            stamp == null ||
                stamp.dateModified != file.dateModified ||
                stamp.size != file.size ||
                stamp.path != file.path ||
                stamp.inMusicDir != file.inMusicDir
        }
        val added = toParse.count { stamps[it.id] == null }

        val done = AtomicInteger(0)
        _scanState.value = ScanState.Scanning(0, toParse.size)
        toParse.chunked(32).forEach { batch ->
            val songs = coroutineScope {
                batch.map { file ->
                    async(parseDispatcher) {
                        buildSong(file).also {
                            _scanState.value = ScanState.Scanning(done.incrementAndGet(), toParse.size)
                        }
                    }
                }.awaitAll()
            }
            dao.upsert(songs)
        }
        // Only now that the database has every song under the id of this version.
        if (version != null && version != storedVersion) settings.setMediaStoreVersion(version)
        if (toParse.isNotEmpty() || gone.isNotEmpty()) deleteUnusedCovers()

        rebuildLyricsSearchText()
        val parsed = toParse.mapTo(HashSet()) { it.id }
        recheckAlbums(audio.filter { it.id !in parsed }, kept)

        val result = ScanResult(added, toParse.size - added, gone.size, audio.size)
        Log.i(TAG, "Scan finished in ${System.currentTimeMillis() - started} ms: $result")
        return Scan(result, newIds)
    }

    /**
     * Rebuilds the stored lyrics search texts of unchanged songs from their stored lyrics once
     * after the lyrics parser changed (e.g. word-timed lyrics used to keep their time tags).
     */
    private suspend fun rebuildLyricsSearchText() {
        if (settings.lyricsSearchVersion() >= LyricsText.VERSION) return
        val dao = db.songDao()
        dao.getLyrics().forEach { song ->
            val text = LyricsText.searchText(LrcParser.parse(song.lyrics))
            if (text != song.lyricsSearchText) dao.setLyricsSearchText(song.id, text)
        }
        settings.setLyricsSearchVersion(LyricsText.VERSION)
    }

    /**
     * Checks the stored albums of [unchanged] songs once after the rule in [AlbumNames] changed
     * (folder names used to pass for albums). Only a file's tags tell an album from its folder's
     * name, so those of the songs in doubt are read again; nothing but their album is updated. Cut
     * short, it starts over with the next scan. Songs that aren't listed now ([unlisted]) are read
     * again when they are.
     */
    private suspend fun recheckAlbums(unchanged: List<AudioFile>, unlisted: Set<Long>) {
        if (settings.albumNamesVersion() >= AlbumNames.VERSION) return
        val dao = db.songDao()
        val inDoubt = dao.getAlbums().filter { AlbumNames.isStandIn(it.album, it.path) }.associate { it.id to it.album }
        unchanged.filter { it.id in inDoubt }.chunked(32).forEach { batch ->
            val albums = coroutineScope {
                batch.map { file ->
                    async(parseDispatcher) {
                        file.id to AlbumNames.choose(reader.read(file).album, file.album, file.path)
                    }
                }.awaitAll()
            }
            val corrected = albums.filter { (id, album) -> album != inDoubt[id] }.toMap()
            if (corrected.isNotEmpty()) dao.setAlbums(corrected)
        }
        inDoubt.keys.filter { it in unlisted }.chunked(500).forEach { dao.markOutdated(it) }
        settings.setAlbumNamesVersion(AlbumNames.VERSION)
    }

    /**
     * Reads the given songs again even if MediaStore doesn't report them as modified yet, e.g.
     * right after another app (Lyrico) edited their tags.
     */
    suspend fun refreshSongs(ids: Collection<Long>): List<Song> {
        if (ids.isEmpty()) return emptyList()
        return exclusively {
            val version = source.version()
            // The ids may be those of other files by now: it takes a whole scan to tell.
            val newIds = if (Numbering.of(settings.mediaStoreVersion(), version) == Numbering.Same) {
                emptyMap()
            } else {
                doScan()?.newIds ?: return@exclusively emptyList()
            }
            val files = source.queryAudio(ids.map { newIds[it] ?: it }).orEmpty()
            if (source.version() != version) return@exclusively emptyList()
            val songs = files.map(::buildSong)
            db.songDao().upsert(songs)
            deleteUnusedCovers()
            songs
        }
    }

    /**
     * Gets ready to move songs to the system's trash, and gives the request to show the user. The
     * answer goes to [finishTrashing]; until then nothing changes. Fails when a song has no copy
     * left, its file gone since the last scan, or when MediaStore has other files than the library.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun startTrashing(removals: List<SongRemoval>): PendingIntent = exclusively {
        val ids = removals.flatMapTo(HashSet()) { it.keepers + it.songId }
        val listed = checkNotNull(source.queryAudio(ids)) { "MediaStore doesn't answer" }.associateBy { it.id }
        val plan = storage.verify(removals, db.songDao().getStamps().associateBy { it.id }, listed)
        val request = source.trashRequest(plan.map { it.songId })
        remover.begin(plan)
        request
    }

    /** The request of [startTrashing] couldn't be shown. */
    suspend fun cancelTrashing() = exclusively { remover.cancel() }

    /**
     * The request of [startTrashing] was answered, with a yes ([agreed]) or otherwise: takes the
     * songs that are gone out of the library, their tags and plays handed over. Null when it can't
     * be told which are; the next scan sees to them.
     */
    suspend fun finishTrashing(agreed: Boolean): RemovalOutcome? = exclusively {
        withContext(NonCancellable) {
            val stamps = db.songDao().getStamps().associateBy { it.id }
            val outcome = remover.finish(agreed) { lookFor(it, stamps) }
            if (outcome != null && outcome.removed.isNotEmpty()) deleteUnusedCovers()
            outcome
        }
    }

    /** Where the files of the songs [ids] are now, null when MediaStore doesn't answer. */
    private suspend fun lookFor(ids: Set<Long>, stamps: Map<Long, SongStamp>): Map<Long, FileState>? {
        repeat(LOOKS) { look ->
            val listed = source.queryAudio(ids)?.associateBy { it.id } ?: return null
            val states = storage.lookFor(ids, stamps, listed)
            // The system may show a file at its old path for a moment after MediaStore moved it.
            val settled = states.none { (id, state) -> state == FileState.There && id !in listed }
            if (settled || look == LOOKS - 1) return states
            delay(LOOK_AGAIN_MS)
        }
        return null
    }

    private fun buildSong(file: AudioFile): Song {
        val meta = reader.read(file)
        val coverPath = meta.cover?.let { saveCover(file.id, it) }
        val lyrics = LrcParser.parse(meta.lyrics)
        val fallbackTitle = file.filename.substringBeforeLast('.').ifEmpty { file.filename }

        return Song(
            id = file.id,
            uri = file.uri.toString(),
            path = file.path,
            filename = file.filename,
            inMusicDir = file.inMusicDir,
            title = meta.title ?: fallbackTitle,
            artist = meta.artist ?: file.artist,
            artists = meta.artists,
            album = AlbumNames.choose(meta.album, file.album, file.path),
            albumId = file.albumId,
            durationMs = file.durationMs,
            dateModified = file.dateModified,
            dateAdded = file.dateAdded,
            size = file.size,
            coverPath = coverPath,
            lyrics = meta.lyrics,
            lyricsSearchText = LyricsText.searchText(lyrics),
            bpm = meta.bpm,
            grouping = meta.grouping,
        )
    }

    /** Deletes the covers no song has any more. Only when no song built is still to be stored. */
    private suspend fun deleteUnusedCovers() {
        val used = db.songDao().getStamps().mapNotNullTo(HashSet()) { stamp -> stamp.coverPath?.let { File(it).name } }
        coverDir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    /**
     * Where a new cover goes: a name no other has had, so that it takes no other song's place, even
     * one that had the same id before, and image caches don't keep showing the song's old cover.
     */
    private fun newCoverFile(id: Long): File = File.createTempFile("cover_${id}_", ".img", coverDir)

    /** Stores the cover in app storage, downscaling very large artwork to keep the UI snappy. */
    private fun saveCover(id: Long, bytes: ByteArray): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null // not a decodable image
        } else if (maxOf(bounds.outWidth, bounds.outHeight) <= MAX_COVER_SIZE) {
            val target = newCoverFile(id)
            target.writeBytes(bytes)
            target.absolutePath
        } else {
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_COVER_SIZE) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
            if (bitmap == null) {
                null
            } else {
                val target = newCoverFile(id)
                FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
                target.absolutePath
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to save cover for $id: ${t.message}")
        null
    }

    private companion object {
        const val TAG = "LibraryRepository"
        const val MAX_COVER_SIZE = 1200
        const val LOOKS = 5
        const val LOOK_AGAIN_MS = 200L
    }
}
