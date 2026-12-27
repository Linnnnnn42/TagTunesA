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
     * Songs MediaStore has given another id: old id -> new id. The library and the settings have
     * them already; whoever else holds on to ids, such as the player's queue, has to follow.
     */
    val renumbered: SharedFlow<Map<Long, Long>> = _renumbered.asSharedFlow()

    private val _trashed = MutableSharedFlow<Set<Long>>(extraBufferCapacity = 16)

    /**
     * Songs the user moved to the trash here that are gone from the library now, whether the answer
     * to the request or a later scan told. The player and Zen mode have to let go of them.
     */
    val trashed: SharedFlow<Set<Long>> = _trashed.asSharedFlow()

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

    /** Null when MediaStore doesn't answer: nothing has changed then, and the next scan sees to it. */
    suspend fun scan(): ScanResult? = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                doScan()
            } finally {
                _scanState.value = ScanState.Idle
            }
        }
    }

    private suspend fun doScan(): ScanResult? {
        val started = System.currentTimeMillis()
        val dao = db.songDao()
        val audio = source.queryAudio()
        val before = dao.getStamps()
        val missing = audio?.let { MissingSongs.sort(before, it, storage) }
        if (audio == null || missing == null) {
            Log.w(TAG, "MediaStore doesn't answer, scan skipped")
            return null
        }

        // Before any song gets one of the ids the settings may have brought from another phone.
        if (before.isEmpty()) settings.forgetSongs(alsoPresets = db.presetDao().getAllNames().isEmpty())
        if (missing.kept.isNotEmpty()) Log.i(TAG, "${missing.kept.size} songs aren't listed, but not gone either")

        var stamps = before.associateBy { it.id }
        if (missing.renumbered.isNotEmpty() || missing.gone.isNotEmpty()) {
            // New ids first, so that a deleted duplicate's copy is found under its own.
            remover.renumber(missing.renumbered)
            if (missing.renumbered.isNotEmpty()) _renumbered.tryEmit(missing.renumbered.mapValues { it.value.id })
            remover.removeGone(missing.gone).let { if (it.isNotEmpty()) _trashed.tryEmit(it) }
            stamps = dao.getStamps().associateBy { it.id }
            val covers = stamps.values.mapTo(HashSet()) { it.coverPath }
            before.mapNotNull { it.coverPath }.filter { it !in covers }.forEach { File(it).delete() }
        }
        _unlisted.value = missing.kept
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
                        buildSong(file, stamps[file.id]?.coverPath).also {
                            _scanState.value = ScanState.Scanning(done.incrementAndGet(), toParse.size)
                        }
                    }
                }.awaitAll()
            }
            dao.upsert(songs)
        }

        rebuildLyricsSearchText()
        val parsed = toParse.mapTo(HashSet()) { it.id }
        recheckAlbums(audio.filter { it.id !in parsed }, missing.kept)

        val result = ScanResult(added, toParse.size - added, missing.gone.size, audio.size)
        Log.i(TAG, "Scan finished in ${System.currentTimeMillis() - started} ms: $result")
        return result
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
        return scanMutex.withLock {
            withContext(Dispatchers.IO) {
                val dao = db.songDao()
                val stamps = dao.getStamps().associateBy { it.id }
                val songs = source.queryAudio(ids).orEmpty().map { file ->
                    // A fresh cover file name, so image caches don't keep showing the old cover.
                    buildSong(file, stamps[file.id]?.coverPath, coverStamp = System.currentTimeMillis())
                }
                dao.upsert(songs)
                songs
            }
        }
    }

    /**
     * Gets ready to move songs to the system's trash, and gives the request to show the user. The
     * answer goes to [finishTrashing]; until then nothing changes. Fails when a copy to keep isn't
     * there any more, or when MediaStore has other files than the library.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun startTrashing(removals: List<SongRemoval>): PendingIntent = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val ids = removals.flatMapTo(HashSet()) { it.keepers + it.songId }
            val listed = checkNotNull(source.queryAudio(ids)) { "MediaStore doesn't answer" }.associateBy { it.id }
            storage.verify(removals, db.songDao().getStamps().associateBy { it.id }, listed)
            val request = source.trashRequest(removals.map { it.songId })
            remover.begin(removals)
            request
        }
    }

    /** The request of [startTrashing] couldn't be shown. */
    suspend fun cancelTrashing() = scanMutex.withLock { remover.cancel() }

    /**
     * The request of [startTrashing] was answered, with a yes ([agreed]) or otherwise: takes the
     * songs that are gone out of the library, their tags and plays handed over. Null when it can't
     * be told which are; the next scan sees to them.
     */
    suspend fun finishTrashing(agreed: Boolean): RemovalOutcome? = scanMutex.withLock {
        withContext(NonCancellable + Dispatchers.IO) {
            val stamps = db.songDao().getStamps().associateBy { it.id }
            val outcome = remover.finish(agreed) { lookFor(it, stamps) }
            outcome?.removed?.forEach { id -> stamps[id]?.coverPath?.let { File(it).delete() } }
            if (outcome != null && outcome.removed.isNotEmpty()) _trashed.tryEmit(outcome.removed)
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

    private fun buildSong(file: AudioFile, oldCoverPath: String?, coverStamp: Long = file.dateModified): Song {
        val meta = reader.read(file)
        oldCoverPath?.let { File(it).delete() }
        val coverPath = meta.cover?.let { saveCover(file.id, coverStamp, it) }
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

    /** Stores the cover in app storage, downscaling very large artwork to keep the UI snappy. */
    private fun saveCover(id: Long, stamp: Long, bytes: ByteArray): String? = try {
        val target = File(coverDir, "${id}_$stamp.img")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null // not a decodable image
        } else if (maxOf(bounds.outWidth, bounds.outHeight) <= MAX_COVER_SIZE) {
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
