package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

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

class MediaStoreSource(private val context: Context) {

    private val collection: Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    /**
     * Every music file on shared storage: files flagged as music plus anything inside a `Music/`
     * folder. Whether a song is *shown* depends on the "only Music folder" setting.
     */
    @Suppress("DEPRECATION") // MediaStore DATA: still the only way to get a file path for jaudiotagger
    fun queryAudio(onlyIds: Collection<Long>? = null): List<AudioFile> {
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

        val (baseSelection, baseArgs) = if (hasRelativePath) {
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?)" to
                arrayOf("Music/%")
        } else {
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DATA} LIKE ?)" to
                arrayOf("%/Music/%")
        }
        val (selection, args) = if (onlyIds == null) {
            baseSelection to baseArgs
        } else {
            val ids = onlyIds.joinToString(",") { it.toString() } // numbers only, safe to inline
            "$baseSelection AND ${MediaStore.Audio.Media._ID} IN ($ids)" to baseArgs
        }

        val result = mutableListOf<AudioFile>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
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
        }
        return result
    }

    /** Those of [ids] MediaStore still lists; files in the trash aren't. Null when it doesn't answer. */
    fun existing(ids: Collection<Long>): Set<Long>? {
        val selection = "${MediaStore.Audio.Media._ID} IN (${ids.joinToString(",")})" // numbers only, safe to inline
        return context.contentResolver.query(collection, arrayOf(MediaStore.Audio.Media._ID), selection, null, null)?.use { c ->
            buildSet { while (c.moveToNext()) add(c.getLong(0)) }
        }
    }

    /**
     * A request for the system to ask the user whether to move the files of [ids], at most
     * [MAX_PER_REQUEST], to the trash. The answer comes once they are there, but it says yes even if
     * some couldn't be moved: see [existing].
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun trashRequest(ids: Collection<Long>): PendingIntent =
        MediaStore.createTrashRequest(context.contentResolver, ids.map { ContentUris.withAppendedId(collection, it) }, true)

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
