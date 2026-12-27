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

    /** The audio files MediaStore knows but doesn't count as music, their paths by id; null when it doesn't answer. */
    fun notMusic(): Map<Long, String>?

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
     * [removals] as they can be asked for: with those keepers only whose files are there. Fails when
     * one has none, or when MediaStore's id of a song to delete stands for another file than the
     * library's row does: [listed] are MediaStore's files of all of them.
     */
    fun verify(removals: List<SongRemoval>, stamps: Map<Long, SongStamp>, listed: Map<Long, AudioFile>): List<SongRemoval> {
        fun isSame(id: Long): Boolean = listed[id]?.path?.equals(stamps[id]?.path, ignoreCase = true) == true
        check(removals.all { isSame(it.songId) && listed[it.songId]?.size == stamps[it.songId]?.size }) {
            "MediaStore has other files for the songs to delete"
        }
        val checked = removals.map { removal ->
            removal.copy(keepers = removal.keepers.filter { isSame(it) && fileAt(listed.getValue(it).path) == FileState.There })
        }
        check(checked.none { it.keepers.isEmpty() }) { "The copies to keep are gone" }
        return checked
    }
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

    override fun notMusic(): Map<Long, String>? = source.notMusic()

    private companion object {
        val MOUNTED = setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
    }
}

/**
 * Whether MediaStore's ids still mean the files they meant when the songs were stored. When it
 * builds its database anew, it may count from the start again, and on another phone, which gets the
 * app's data from a backup, all its ids are others: then an id is that of one song here and of
 * another file there. `MediaStore.getVersion` tells, as it changes with every new database, though
 * at times without one too.
 */
enum class Numbering {
    /** The version is the one stored with the songs: an id means the same file, wherever it is now. */
    Same,

    /** The version is another one: an id has to prove itself. */
    Changed,

    /** No version was stored with the songs yet: an id is believed until something speaks against it. */
    Unrecorded,

    /** There is no version to tell, now or next time (before Android 10). Believed the same way. */
    Unknown;

    companion object {
        fun of(stored: String?, current: String?): Numbering = when (current) {
            null -> Unknown
            stored -> Same
            else -> if (stored == null) Unrecorded else Changed
        }
    }
}

/**
 * What became of the songs in the database whose ids MediaStore doesn't list, or lists for other
 * files. That alone doesn't mean that they are gone: their card may be out, or MediaStore may be
 * building its index anew. As the user's tags go with a song, one only counts as gone when its file
 * is, or when it is no longer meant to be in the library.
 *
 * All sets are by the songs' old ids; [newIds] has to be applied first.
 */
data class MissingSongs(
    /** Songs whose files are listed under another id now, with that listing. */
    val renumbered: Map<Long, AudioFile> = emptyMap(),
    /**
     * Songs MediaStore gives no id, while their old one is another file's or may become so: they get
     * one it never gives (below zero) until their files are listed again, or they are deleted.
     */
    val parked: Map<Long, Long> = emptyMap(),
    val gone: Set<Long> = emptySet(),
    /** Songs that stay in the library, until MediaStore lists them again or their files are gone. */
    val kept: Set<Long> = emptySet(),
) {
    /** Old id -> new id of every song that gets another one. */
    val newIds: Map<Long, Long> get() = renumbered.mapValues { it.value.id } + parked

    companion object {
        /**
         * Sorts the songs of [stamps], the database's, that aren't among [listed], MediaStore's.
         * Looks at the files of those songs only. Null when MediaStore stops answering.
         */
        fun sort(
            stamps: Collection<SongStamp>,
            listed: List<AudioFile>,
            storage: StorageCheck,
            numbering: Numbering,
        ): MissingSongs? {
            val listedById = listed.associateBy { it.id }
            // Capitals don't tell files apart on Android's shared storage.
            val listedByPath by lazy(LazyThreadSafetyMode.NONE) {
                listed.filter { it.path.isNotEmpty() }.associateBy { it.path.lowercase() }
            }
            val (present, missing) = stamps.partition { song ->
                val file = listedById[song.id]
                when {
                    file == null -> false
                    numbering == Numbering.Same -> true
                    song.path.isNotEmpty() && song.path.equals(file.path, ignoreCase = true) -> true
                    else -> isRenamed(song, file, listedByPath[song.path.lowercase()], storage, numbering)
                }
            }
            if (missing.isEmpty()) return MissingSongs()

            // The files that have a song: one each.
            val taken = present.mapTo(HashSet()) { it.id }
            val renumbered = LinkedHashMap<Long, AudioFile>()
            val gone = HashSet<Long>()
            val kept = HashSet<Long>()
            val fileGone = ArrayList<SongStamp>()
            val hiddenFolders = HashMap<String, Boolean>()

            for (song in missing) {
                val file = listedByPath[song.path.lowercase()]
                when {
                    // The file at its path may also be that of another song, renamed: then its own is gone.
                    file != null -> if (taken.add(file.id)) renumbered[song.id] = file else gone += song.id

                    else -> when (storage.fileAt(song.path)) {
                        FileState.There -> if (isHidden(song.path, storage, hiddenFolders)) gone += song.id else kept += song.id
                        FileState.Gone -> fileGone += song
                        FileState.Unknown -> kept += song.id
                    }
                }
            }

            // Only now, as a card pulled out while the files were looked for takes them along.
            fileGone.groupBy { LibraryFolders.volumeOf(it.path) }.forEach { (volume, songs) ->
                // This is what drops songs whose files are gone, also from a phone the app's data has
                // just come to, before its music has: to wait for that, keep them when the numbering
                // has Changed.
                val target = if (volume == null || storage.isMounted(volume)) gone else kept
                songs.mapTo(target) { it.id }
            }

            if (renumbered.isNotEmpty() || kept.isNotEmpty()) {
                val notMusic = storage.notMusic() ?: return null
                val paths = notMusic.values.mapTo(HashSet()) { it.lowercase() }
                missing.filter { it.id !in gone }.forEach { song ->
                    if (song.path.lowercase() in paths || numbering == Numbering.Same && song.id in notMusic) {
                        renumbered -= song.id
                        kept -= song.id
                        gone += song.id
                    }
                }
            }

            // With a version stored after this, every id in the database will be believed.
            val believedNext = numbering == Numbering.Changed || numbering == Numbering.Unrecorded
            var free = minOf(0L, stamps.minOf { it.id })
            val parked = (kept + gone).filter { it in listedById || believedNext && it in kept && it > 0 }.associateWith { --free }
            return MissingSongs(renumbered, parked, gone, kept)
        }

        /**
         * Whether [file], which has the id of [song] but another path, is the song's file, renamed
         * or moved. [atPath] is what MediaStore lists at the song's path, under another id.
         */
        private fun isRenamed(
            song: SongStamp,
            file: AudioFile,
            atPath: AudioFile?,
            storage: StorageCheck,
            numbering: Numbering,
        ): Boolean = when {
            atPath != null && isUnchanged(song, atPath) -> false
            isUnchanged(song, file) -> true
            // Edited as well, then: that alone doesn't prove anything.
            numbering == Numbering.Changed || atPath != null -> false
            song.path.isEmpty() -> true
            // A file that is renamed or moved is no longer at its old path, nor on another volume.
            storage.fileAt(song.path) == FileState.There -> false
            else -> LibraryFolders.volumeOf(song.path)?.let(storage::isMounted) != false
        }

        private fun isUnchanged(song: SongStamp, file: AudioFile): Boolean =
            song.dateModified > 0 && song.dateModified == file.dateModified && song.size == file.size

        private fun isHidden(path: String, storage: StorageCheck, known: HashMap<String, Boolean>): Boolean {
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
