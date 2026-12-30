package io.github.linnnnnn42.tagtunesa.data.library

import android.os.Build
import android.os.Environment
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.linnnnnn42.tagtunesa.data.db.SongStamp
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import java.io.File

enum class FileState { There, Gone, Unknown }

/** What tells whether songs' files are there, whatever MediaStore says. */
interface StorageCheck {
    fun fileAt(path: String): FileState

    /** Whether the storage volume with this root folder can be read now. */
    fun isMounted(volume: String): Boolean

    /** Whether the folder has a `.nomedia` file, which hides it and all below it from music apps. */
    fun hasNoMedia(folder: String): Boolean

    /** Those of [ids] MediaStore knows but doesn't count as music, null when it doesn't answer. */
    fun notMusic(ids: Collection<Long>): Set<Long>?

    /**
     * Where the files of the songs [ids] are, by their paths as MediaStore has them in [listed],
     * else as the database does in [stamps]. Unknown while the volume is out.
     */
    fun lookFor(ids: Collection<Long>, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>): Map<Long, FileState> {
        val states = ids.associateWith { id ->
            val path = listed[id]?.path ?: stamps[id]?.path
            if (path.isNullOrEmpty()) FileState.Gone else fileAt(path)
        }
        // Only now, as a card pulled out in the meantime takes its files along.
        val mounted = HashMap<String, Boolean>()
        return states.mapValues { (id, state) ->
            val volume = (listed[id]?.path ?: stamps[id]?.path)?.let(LibraryFolders::volumeOf)
            val known = state != FileState.Gone || volume == null || mounted.getOrPut(volume) { isMounted(volume) }
            if (known) state else FileState.Unknown
        }
    }

    /**
     * Checks that [removals] can be asked for: [listed] are MediaStore's files of all their songs.
     * Fails when any keeper's file isn't there, even with others left: those may be other versions,
     * and the song to delete the last copy of its recording. Also fails when MediaStore's id of a
     * song to delete stands for another file than the library's row does.
     */
    fun verify(removals: List<SongRemoval>, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>) {
        verifyFiles(removals.map { it.songId }, stamps, listed)
        val keepers = removals.flatMapTo(HashSet()) { it.keepers }
        check(
            removals.none { it.keepers.isEmpty() } &&
                keepers.all { isSamePath(it, stamps, listed) && fileAt(listed.getValue(it).path) == FileState.There },
        ) { "Not all copies to keep are there" }
    }

    /**
     * The part of [verify] about the songs to delete, [ids], alone: MediaStore's id of each stands for
     * the file the library has. Enough only for a song that is meant to go with its tags.
     */
    fun verifyFiles(ids: Collection<Long>, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>) {
        check(ids.all { isSameFile(it, stamps, listed) }) { "MediaStore has other files for the songs to delete" }
    }

    /**
     * Of the songs to delete with their tags (id -> the file of the song the user was shown), those that can be asked
     * for: the library still has the song under that id, and [verifyFiles] has nothing against it.
     */
    fun deletable(shown: Map<Long, String>, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>): List<Long> =
        shown.filter { (id, path) -> stamps[id]?.path.equals(path, ignoreCase = true) && isSameFile(id, stamps, listed) }.keys.toList()

    private fun isSameFile(id: Long, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>): Boolean =
        isSamePath(id, stamps, listed) && listed[id]?.size == stamps[id]?.size

    private fun isSamePath(id: Long, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>): Boolean =
        listed[id]?.path?.equals(stamps[id]?.path, ignoreCase = true) == true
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
 *
 * An id that is listed is taken to be the same song's as before, wherever its file is now. Known
 * limit: up to Android 12, MediaStore counts from the start again once its data is cleared, and may
 * give a song's id to another file, which then gets the song's tags.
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

        /**
         * Whether [file] is that of another song, [own], which has its id: renamed to the path of a
         * song that is gone, edited as well or not.
         */
        private fun tookOver(file: AudioFile, own: SongStamp?): Boolean =
            own != null && !own.path.equals(file.path, ignoreCase = true)

        /** Whether a `.nomedia` hides the file at [path] from music apps. [known] are folders looked at before. */
        internal fun isHidden(path: String, storage: StorageCheck, known: HashMap<String, Boolean> = HashMap()): Boolean {
            val volume = LibraryFolders.volumeOf(path) ?: return false
            return generateSequence(path.substringBeforeLast('/')) { it.substringBeforeLast('/') }
                .takeWhile { LibraryFolders.isUnder(it, volume) }
                .filter { canBeHidden(it, volume) }
                .any { folder -> known.getOrPut(folder) { storage.hasNoMedia(folder) } }
        }

        /**
         * Whether Android heeds a `.nomedia` in [folder]. It shows a whole [volume] whatever lies at
         * its root, and since Android 12 the standard folders there as well.
         */
        internal fun canBeHidden(folder: String, volume: String, sdk: Int = Build.VERSION.SDK_INT): Boolean {
            if (folder == volume) return false
            val top = folder.removePrefix("$volume/")
            return sdk < Build.VERSION_CODES.S || STANDARD_FOLDERS.none { it.equals(top, ignoreCase = true) }
        }

        private val STANDARD_FOLDERS = listOf(
            "Music", "Podcasts", "Ringtones", "Alarms", "Notifications", "Pictures", "Movies", "Download", "DCIM",
            "Documents", "Audiobooks", "Recordings",
        )
    }
}
