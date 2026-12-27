package io.github.linnnnnn42.tagtunesa.domain

/** The songs to move that lie in [folder] itself. */
data class MoveSource(val folder: String, val songIds: Set<Long>)

/** A folder songs can be moved to, with how many it holds, subfolders included. */
data class MoveTarget(val folder: String, val songCount: Int)

/**
 * What moving songs into a folder would do.
 *
 * @property sources the folders the songs come from, by name.
 * @property already songs that are in the target, or in a folder below it, and stay there.
 * @property elsewhere songs on another storage volume than the target, which can't be moved to it.
 */
data class MovePreview(val sources: List<MoveSource>, val already: Int, val elsewhere: Int)

/**
 * Moving songs into a folder inside `Music/`: where to, and which songs. Folders are absolute paths
 * without a slash at the end.
 */
object FolderMoving {
    private const val INTERNAL = "/storage/emulated/0"

    /** The longest name a file or folder can have, in bytes. */
    private const val MAX_NAME_BYTES = 255

    /** The folders at the top of a storage volume that MediaStore takes audio files into. */
    private val AUDIO_DIRS = setOf(
        "alarms", "audiobooks", "music", "notifications", "podcasts", "recordings", "ringtones",
    )

    /** Those that only take other kinds of files, or belong to other apps. */
    private val CLOSED_DIRS = setOf("android", "dcim", "movies", "pictures")

    /** Those Android gives audio files. */
    private val EXTENSIONS = listOf(
        "mp3", "flac", "m4a", "ogg", "oga", "opus", "wav", "aac", "wma", "ape", "amr", "mka", "aif", "aiff", "mid",
    )

    fun folderOf(path: String): String = path.substringBeforeLast('/', "")

    /** [folder] as seen from its storage volume ("Music/Voice"), empty for the volume itself. */
    fun relativeOf(folder: String): String {
        val volume = LibraryFolders.volumeOf("$folder/") ?: return folder.trim('/')
        return folder.removePrefix(volume).trim('/')
    }

    /**
     * [name] as a folder can have it, which is what MediaStore would make of it, without dots in
     * front (they hide a folder, its songs too) or at the end. Empty when nothing is left.
     */
    fun folderName(name: String): String {
        val valid = name.map { if (it < ' ' || it == '\u007F' || it in "\"*/:<>?\\|") '_' else it }.joinToString("")
        var result = valid.trim { it.isWhitespace() || it == '.' }
        while (result.toByteArray().size > MAX_NAME_BYTES) {
            result = result.substring(0, result.offsetByCodePoints(result.length, -1)).trimEnd { it.isWhitespace() || it == '.' }
        }
        return result
    }

    /** The volume to move the songs at [paths] on: the one most of them lie on, else the internal storage. */
    fun volumeFor(paths: List<String>): String =
        paths.mapNotNull(LibraryFolders::volumeOf).groupingBy { it }.eachCount().entries
            .maxWithOrNull(compareBy({ it.value }, { LibraryFolders.isInternal(it.key) }))?.key ?: INTERNAL

    /** The folders inside the `Music` folder of [volume] that hold songs, by path. [paths] are all songs'. */
    fun targets(volume: String, paths: List<String>): List<MoveTarget> {
        val music = "$volume/Music"
        val counts = HashMap<String, Int>()
        for (path in paths) {
            if (!path.startsWith("$music/", ignoreCase = true)) continue
            var folder = folderOf(path)
            while (folder.length > music.length) {
                counts[folder] = (counts[folder] ?: 0) + 1
                folder = folderOf(folder)
            }
        }
        return counts.map { (folder, count) -> MoveTarget(folder, count) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.folder })
    }

    /**
     * The folder called [name] in the `Music` folder of [volume], null when no folder can be called
     * that. One of [existing] with the same name but other capitals is taken as it is: to Android
     * they are the same.
     */
    fun target(volume: String, name: String, existing: List<MoveTarget>): String? {
        val clean = folderName(name).ifEmpty { return null }
        val folder = "$volume/Music/$clean"
        return existing.firstOrNull { it.folder.equals(folder, ignoreCase = true) }?.folder ?: folder
    }

    /** What moving [songs] to [target] would do. */
    fun preview(songs: List<SongLocation>, target: String): MovePreview {
        val volume = LibraryFolders.volumeOf(target)
        val (there, elsewhere) = songs.partition { LibraryFolders.volumeOf(it.path) == volume }
        val (already, moving) = there.partition { it.path.startsWith("$target/", ignoreCase = true) }
        return MovePreview(
            sources = moving.groupBy { folderOf(it.path) }
                .map { (folder, songs) -> MoveSource(folder, songs.mapTo(HashSet()) { it.id }) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.folder }),
            already = already.size,
            elsewhere = elsewhere.size,
        )
    }

    /** Whether MediaStore itself moves songs into [folder]. */
    fun isAudioFolder(folder: String): Boolean =
        relativeOf(folder).substringBefore('/').lowercase() in AUDIO_DIRS

    /**
     * Whether a song can be put back into [folder]. MediaStore only does so for its audio folders;
     * others take a file renamed by its path, where the system lets apps do that ([renames], from
     * Android 13 on), but never at the top of a volume.
     */
    fun canReturnTo(folder: String, renames: Boolean): Boolean {
        val top = relativeOf(folder).substringBefore('/').lowercase()
        return top in AUDIO_DIRS || (renames && top.isNotEmpty() && top !in CLOSED_DIRS)
    }

    /** [name], then the names to take when it is in use: "a.mp3", "a (1).mp3", … as MediaStore does. */
    fun numbered(name: String): Sequence<String> {
        val stem = name.substringBeforeLast('.')
        val extension = name.substring(stem.length)
        return sequenceOf(name) + (1..31).asSequence().map { "$stem ($it)$extension" }
    }

    /**
     * The names a file called [name] may get from a move, numbers aside. MediaStore adds the
     * extension of what is in the file when its own is another one's: a FLAC file called "a.mp3"
     * becomes "a.mp3.flac".
     */
    fun possibleNames(name: String): List<String> = listOf(name) + EXTENSIONS.map { "$name.$it" }

    /** Whether a file called [name] may have become one called [now] by a move. */
    fun mayBecome(name: String, now: String): Boolean = possibleNames(name).any { isNamed(it, now) }

    /** Whether [now] is [name], with or without a number (see [numbered]). */
    fun isNamed(name: String, now: String): Boolean = numbered(name).any { it.equals(now, ignoreCase = true) }

    /** Whether a file that was at [from] is back in its folder at [now], but under a name it got from a move. */
    fun isMisnamed(from: String, now: String): Boolean {
        val name = from.substringAfterLast('/')
        val nameNow = now.substringAfterLast('/')
        return folderOf(now).equals(folderOf(from), ignoreCase = true) && !isNamed(name, nameNow) && mayBecome(name, nameNow)
    }
}
