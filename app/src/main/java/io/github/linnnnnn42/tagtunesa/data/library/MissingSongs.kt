package io.github.linnnnnn42.tagtunesa.data.library

import android.os.Environment
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.linnnnnn42.tagtunesa.data.db.SongStamp
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import java.io.File

enum class FileState { There, Gone, Unknown }

/** What [MissingSongs] asks about songs MediaStore didn't list. */
interface StorageCheck {
    fun fileAt(path: String): FileState

    /** Whether the storage volume with this root folder can be read now. */
    fun isMounted(volume: String): Boolean

    /** Whether the folder has a `.nomedia` file, which hides it and all below it from music apps. */
    fun hasNoMedia(folder: String): Boolean

    /** Those of [ids] MediaStore knows but doesn't count as music, null when it doesn't answer. */
    fun notMusic(ids: Collection<Long>): Set<Long>?
}

class PhoneStorage(private val source: MediaStoreSource) : StorageCheck {
    override fun fileAt(path: String): FileState = try {
        Os.stat(path)
        FileState.There
    } catch (e: ErrnoException) {
        // Any other error, e.g. from storage that has just stopped working, doesn't tell.
        if (e.errno == OsConstants.ENOENT) FileState.Gone else FileState.Unknown
    }

    override fun isMounted(volume: String): Boolean =
        Environment.getExternalStorageState(File(volume)) in MOUNTED

    override fun hasNoMedia(folder: String): Boolean = File(folder, ".nomedia").exists()

    override fun notMusic(ids: Collection<Long>): Set<Long>? = source.notMusic(ids)

    private companion object {
        val MOUNTED = setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
    }
}

/**
 * What became of the songs in the database that MediaStore didn't list. That alone doesn't mean
 * that they are gone: their card may be out, or MediaStore may be building its index anew. As the
 * user's tags go with a song, one only counts as gone when its file is, or when it is no longer
 * meant to be in the library.
 */
data class MissingSongs(
    /** Songs whose files are listed under another id now, with that listing. */
    val renumbered: Map<Long, AudioFile>,
    val gone: Set<Long>,
    /** Songs that stay as they are, until MediaStore lists them again or their files are gone. */
    val kept: Set<Long>,
) {
    companion object {
        /**
         * Sorts the songs of [stamps], the database's, that aren't among [listed], MediaStore's.
         * Looks at the files of those songs only. Null when MediaStore stops answering.
         */
        fun sort(stamps: Collection<SongStamp>, listed: List<AudioFile>, storage: StorageCheck): MissingSongs? {
            val listedIds = listed.mapTo(HashSet()) { it.id }
            val missing = stamps.filter { it.id !in listedIds }
            if (missing.isEmpty()) return MissingSongs(emptyMap(), emptySet(), emptySet())

            // Capitals don't tell files apart on Android's shared storage.
            val listedByPath = listed.associateBy { it.path.lowercase() }
            val stampsById = stamps.associateBy { it.id }
            val renumbered = LinkedHashMap<Long, AudioFile>()
            val gone = HashSet<Long>()
            val kept = HashSet<Long>()
            val fileGone = ArrayList<SongStamp>()
            val hiddenFolders = HashMap<String, Boolean>()

            for (song in missing) {
                val file = if (song.path.isEmpty()) null else listedByPath[song.path.lowercase()]
                when {
                    file != null ->
                        if (tookOver(file, stampsById[file.id])) gone += song.id else renumbered[song.id] = file

                    else -> when (storage.fileAt(song.path)) {
                        FileState.There -> if (isHidden(song.path, storage, hiddenFolders)) gone += song.id else kept += song.id
                        FileState.Gone -> fileGone += song
                        FileState.Unknown -> kept += song.id
                    }
                }
            }

            // Only now, as a card pulled out while the files were looked for takes them along.
            fileGone.groupBy { LibraryFolders.volumeOf(it.path) }.forEach { (volume, songs) ->
                val target = if (volume == null || storage.isMounted(volume)) gone else kept
                songs.mapTo(target) { it.id }
            }

            val present = renumbered.keys + kept
            if (present.isNotEmpty()) {
                val notMusic = storage.notMusic(present) ?: return null
                renumbered -= notMusic
                kept -= notMusic
                gone += notMusic
            }
            return MissingSongs(renumbered, gone, kept)
        }

        /** Whether [file] is the one of another song, [own], renamed to the path of a song that is gone. */
        private fun tookOver(file: AudioFile, own: SongStamp?): Boolean =
            own != null && !own.path.equals(file.path, ignoreCase = true) &&
                own.size == file.size && own.dateModified == file.dateModified

        private fun isHidden(path: String, storage: StorageCheck, known: HashMap<String, Boolean>): Boolean {
            val volume = LibraryFolders.volumeOf(path) ?: return false
            return generateSequence(path.substringBeforeLast('/')) { it.substringBeforeLast('/') }
                .takeWhile { LibraryFolders.isUnder(it, volume) }
                .any { folder -> known.getOrPut(folder) { storage.hasNoMedia(folder) } }
        }
    }
}
