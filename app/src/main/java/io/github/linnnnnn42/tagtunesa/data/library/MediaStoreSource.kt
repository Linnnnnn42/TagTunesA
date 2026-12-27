package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import android.system.Os
import androidx.annotation.RequiresApi
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

/** An audio file as reported by MediaStore. */
data class AudioFile(
    val id: Long,
    val uri: Uri,
    val path: String,
    val filename: String,
    val inMusicDir: Boolean,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumId: Long?,
    val durationMs: Long,
    val dateModified: Long,
    val dateAdded: Long,
    val size: Long,
)

class MediaStoreSource(private val context: Context) : SongFiles {

    private val collection: Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    /** The column and pattern that find what lies in a `Music/` folder. */
    @Suppress("DEPRECATION") // DATA: there is no RELATIVE_PATH before Android 10
    private val inMusicFolder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH to "Music/%"
        } else {
            MediaStore.Audio.Media.DATA to "%/Music/%"
        }
    private val musicSelection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${inMusicFolder.first} LIKE ?)"
    private val musicArgs = arrayOf(inMusicFolder.second)

    /** The opposite of [musicSelection], with the same [musicArgs]: SQL's NOT leaves out rows without a value. */
    private val notMusicSelection = "((${MediaStore.Audio.Media.IS_MUSIC} IS NULL OR ${MediaStore.Audio.Media.IS_MUSIC} = 0) " +
        "AND (${inMusicFolder.first} IS NULL OR ${inMusicFolder.first} NOT LIKE ?))"

    /**
     * Every music file on shared storage: files flagged as music plus anything inside a `Music/`
     * folder. Whether a song is *shown* depends on the "only Music folder" setting. Only volumes
     * mounted now are covered. Null when MediaStore doesn't answer.
     */
    @Suppress("DEPRECATION") // MediaStore DATA: still the only way to get a file path for jaudiotagger
    fun queryAudio(onlyIds: Collection<Long>? = null): List<AudioFile>? {
        val hasRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATA)
            if (hasRelativePath) add(MediaStore.Audio.Media.RELATIVE_PATH)
        }.toTypedArray()

        val selection = if (onlyIds == null) {
            musicSelection
        } else {
            val ids = onlyIds.joinToString(",") { it.toString() } // numbers only, safe to inline
            "$musicSelection AND ${MediaStore.Audio.Media._ID} IN ($ids)"
        }

        return context.contentResolver.query(collection, projection, selection, musicArgs, null)?.use { c ->
            val result = mutableListOf<AudioFile>()
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val modifiedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val relCol = if (hasRelativePath) c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val path = c.getString(dataCol).orEmpty()
                val filename = c.getString(nameCol) ?: path.substringAfterLast('/')
                val inMusicDir = if (relCol >= 0) {
                    c.getString(relCol)?.startsWith("Music/", ignoreCase = true) == true
                } else {
                    MUSIC_DIR.containsMatchIn(path)
                }
                result += AudioFile(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    path = path,
                    filename = filename,
                    inMusicDir = inMusicDir,
                    title = c.getString(titleCol),
                    artist = c.getString(artistCol)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                    album = c.getString(albumCol),
                    albumId = if (c.isNull(albumIdCol)) null else c.getLong(albumIdCol),
                    durationMs = c.getLong(durationCol),
                    dateModified = c.getLong(modifiedCol),
                    dateAdded = c.getLong(addedCol),
                    size = c.getLong(sizeCol),
                )
            }
            result
        }
    }

    override fun find(ids: Collection<Long>): List<AudioFile>? = queryAudio(ids)

    override fun findAll(): List<AudioFile>? = queryAudio()

    /**
     * Those of [ids] MediaStore knows, but [queryAudio] leaves out. Asked in one query, as a song
     * may come to be listed between two. Null when MediaStore doesn't answer.
     */
    fun notMusic(ids: Collection<Long>): Set<Long>? {
        val found = HashSet<Long>()
        ids.chunked(1_000).forEach { chunk ->
            val selection = "$notMusicSelection AND ${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})"
            context.contentResolver.query(collection, arrayOf(MediaStore.Audio.Media._ID), selection, musicArgs, null)
                ?.use { c -> while (c.moveToNext()) found += c.getLong(0) }
                ?: return null
        }
        return found
    }

    /**
     * A request for the system to ask the user whether to move the files of [ids], at most
     * [MAX_PER_REQUEST], to the trash. A yes comes once they are there, but also if some couldn't be
     * moved, and any other answer doesn't prove that none was.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun trashRequest(ids: Collection<Long>): PendingIntent =
        MediaStore.createTrashRequest(context.contentResolver, ids.map { ContentUris.withAppendedId(collection, it) }, true)

    /**
     * The song's uri on the volume it lies on. MediaStore takes the collection of all volumes for
     * the internal storage when it moves files, in its older versions.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun volumeUri(file: AudioFile): Uri {
        val volume = LibraryFolders.volumeOf(file.path)
        val name = if (volume == null || LibraryFolders.isInternal(volume)) {
            MediaStore.VOLUME_EXTERNAL_PRIMARY
        } else {
            volume.substringAfterLast('/').lowercase()
        }
        return ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(name), file.id)
    }

    /** Whether the user has let the app change this file, which lasts until the phone restarts. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun isWritable(file: AudioFile): Boolean = context.checkUriPermission(
        volumeUri(file), Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    ) == PackageManager.PERMISSION_GRANTED

    /**
     * A request for the system to ask the user whether the app may change [files], at most
     * [MAX_PER_REQUEST]: to [move] them. Making another request takes back the one before, so it has
     * to be answered first.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun writeRequest(files: List<AudioFile>): PendingIntent =
        MediaStore.createWriteRequest(context.contentResolver, files.map(::volumeUri))

    /**
     * MediaStore moves a file when its row gets another folder, and gives it a number when its name
     * is taken there. It only takes songs into its audio folders though, even to put one back. Any
     * other folder needs the file renamed by its path, which goes through MediaStore too (it
     * changes the row, and asks for the same permission). Either way the row stays, with its id.
     */
    override fun move(file: AudioFile, folder: String, name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw UnsupportedOperationException("Moving files needs Android 11")
        if (FolderMoving.isAudioFolder(folder)) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.RELATIVE_PATH, FolderMoving.relativeOf(folder) + "/")
                if (name != file.filename) put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            }
            context.contentResolver.update(volumeUri(file), values, null, null)
        } else {
            val directory = File(folder)
            directory.mkdirs()
            // A rename takes the place of a file that is there.
            val free = FolderMoving.numbered(name).map { File(directory, it) }.first { !it.exists() }
            Os.rename(file.path, free.path)
        }
    }

    /** Older systems than Android 13 may not let the app do this, even for a file it may change. */
    override fun rename(file: AudioFile, name: String) {
        val folder = File(file.path).parentFile
        val free = FolderMoving.numbered(name).map { File(folder, it) }.first { !it.exists() }
        Os.rename(file.path, free.path)
    }

    /** Emits whenever the audio collection changes (files added, edited or removed). */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(collection, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    companion object {
        /** From Android 16 on, the system turns down requests for more files than this. */
        const val MAX_PER_REQUEST = 2_000

        private val MUSIC_DIR = Regex("""^/storage/[^/]+(?:/\d+)?/Music/""", RegexOption.IGNORE_CASE)
    }
}
