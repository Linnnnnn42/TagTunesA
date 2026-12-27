package io.github.linnnnnn42.tagtunesa.domain

/**
 * A folder holding songs, as a row of the folder picker: its storage volume at depth 0, then the
 * folders below it. [songCount] counts the songs in the folder and all its subfolders.
 */
data class FolderNode(
    val path: String,
    val name: String,
    val depth: Int,
    val songCount: Int,
    val parent: String?,
    val hasChildren: Boolean,
    /** Songs lie in the folder itself, not only in its subfolders. */
    val hasOwnSongs: Boolean = false,
) {
    /** A whole storage volume (internal storage, an SD card), not a folder on it. */
    val isVolume: Boolean get() = depth == 0
}

/** The folders the library is limited to, worked out from the songs' file paths. */
object LibraryFolders {
    private val EMULATED_ROOT = Regex("""^/storage/emulated/\d+""")
    private val VOLUME_ROOT = Regex("""^/storage/[^/]+""")

    /** The storage volume [path] lies on (`/storage/emulated/0`, `/storage/1234-ABCD`), or null. */
    fun volumeOf(path: String): String? =
        (EMULATED_ROOT.find(path) ?: VOLUME_ROOT.find(path))?.value?.takeIf { path.length > it.length }

    /** Internal (shared, emulated) storage rather than an SD card or USB drive. */
    fun isInternal(volume: String): Boolean = EMULATED_ROOT.matches(volume)

    /** Whether the file at [path] lies in one of [folders] or a folder below it. */
    fun contains(folders: Set<String>, path: String): Boolean = folders.any { isUnder(path, it) }

    /** [path] is [folder] itself or lies below it. */
    fun isUnder(path: String, folder: String): Boolean = path == folder || path.startsWith("$folder/")

    /**
     * Every folder (and volume) holding songs, as a tree flattened in display order: internal
     * storage first, then the others; folders by name. [paths] are the songs' file paths.
     */
    fun tree(paths: List<String>): List<FolderNode> {
        val counts = HashMap<String, Int>()
        val direct = HashMap<String, Int>()
        val children = HashMap<String, MutableSet<String>>()
        val volumes = HashSet<String>()
        for (path in paths) {
            val volume = volumeOf(path) ?: continue
            volumes += volume
            var folder = path.substringBeforeLast('/')
            direct[folder] = (direct[folder] ?: 0) + 1
            while (true) {
                counts[folder] = (counts[folder] ?: 0) + 1
                if (folder == volume) break
                val parent = folder.substringBeforeLast('/')
                children.getOrPut(parent) { HashSet() } += folder
                folder = parent
            }
        }
        fun childrenOf(path: String) =
            children[path].orEmpty().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.substringAfterLast('/') })

        val result = ArrayList<FolderNode>(counts.size)
        fun add(path: String, depth: Int, parent: String?) {
            // A folder with no songs of its own and a single subfolder is only a way through: it
            // shares a row with that subfolder ("Labs/lab01/out"), so deep paths don't pile up
            // indents. The row stands for the top folder, which holds the same songs.
            val names = mutableListOf(path.substringAfterLast('/'))
            var bottom = path
            if (depth > 0) {
                while ((direct[bottom] ?: 0) == 0) {
                    val only = children[bottom]?.singleOrNull() ?: break
                    names += only.substringAfterLast('/')
                    bottom = only
                }
            }
            val kids = childrenOf(bottom)
            result += FolderNode(
                path, names.joinToString("/"), depth, counts.getValue(path), parent, kids.isNotEmpty(),
                hasOwnSongs = (direct[bottom] ?: 0) > 0,
            )
            kids.forEach { add(it, depth + 1, path) }
        }
        volumes.sortedWith(compareBy<String> { !isInternal(it) }.thenBy { it }).forEach { add(it, 0, null) }
        return result
    }

    /**
     * The folders chosen by default: the shared `Music` folder of every volume that has songs in
     * one, which is what the library showed before folders could be chosen. With songs in no Music
     * folder at all, every volume, so that the library isn't empty. Matches [defaultSongs].
     */
    fun defaults(tree: List<FolderNode>): Set<String> =
        tree.filter { it.depth == 1 && it.path.substringAfterLast('/').equals("Music", ignoreCase = true) }
            .mapTo(HashSet()) { it.path }
            .ifEmpty { tree.filter { it.isVolume }.mapTo(HashSet()) { it.path } }

    /**
     * The songs shown before any folder is chosen ([defaults]): those in a Music folder
     * ([inMusicDir], as found while scanning), or all of them when none is.
     */
    fun <T> defaultSongs(songs: List<T>, inMusicDir: (T) -> Boolean): List<T> =
        songs.filter(inMusicDir).ifEmpty { songs }

    /**
     * The songs in the library, the ones the app shows: all of them with [all], else those in the
     * chosen [folders]. Not chosen yet, or none of the chosen folders holds a song any more: the
     * [defaultSongs], as the folder page shows.
     */
    fun <T> inLibrary(
        songs: List<T>,
        all: Boolean,
        folders: Set<String>?,
        path: (T) -> String,
        inMusicDir: (T) -> Boolean,
    ): List<T> = when {
        all -> songs
        folders == null -> defaultSongs(songs, inMusicDir)
        else -> songs.filter { contains(folders, path(it)) }.ifEmpty { defaultSongs(songs, inMusicDir) }
    }

    /**
     * The folders to choose so that songs in [target], a folder inside a `Music` folder, are in the
     * library too, beside those that are now ([inLibrary]); null when they would be anyway.
     */
    fun <T> scopeWith(
        target: String,
        songs: List<T>,
        all: Boolean,
        folders: Set<String>?,
        path: (T) -> String,
        inMusicDir: (T) -> Boolean,
    ): Set<String>? {
        if (all) return null
        val chosen = folders?.takeIf { songs.any { song -> contains(it, path(song)) } }
        return when {
            chosen != null -> (chosen + target).takeIf { !contains(chosen, target) }
            songs.isEmpty() || songs.any(inMusicDir) -> null
            // Nothing is in a Music folder, so everything shows. The first song in one would be
            // the only one left: the folders that show are chosen for good.
            else -> songs.mapNotNullTo(HashSet()) { volumeOf(path(it)) }.let { if (contains(it, target)) it else it + target }
        }
    }

    /** How a folder's checkbox shows [chosen]. */
    enum class Check { On, Inherited, Partial, Off }

    fun check(chosen: Set<String>, folder: String): Check = when {
        folder in chosen -> Check.On
        chosen.any { folder != it && isUnder(folder, it) } -> Check.Inherited
        chosen.any { isUnder(it, folder) } -> Check.Partial
        else -> Check.Off
    }

    /**
     * [chosen] after tapping [folder] in [tree]. A chosen folder is dropped. One included through
     * a chosen parent is dropped by choosing, in that parent's place, everything else under it:
     * the rows beside [folder] and beside each folder between them. Any other folder is chosen,
     * taking the place of the folders below it, which it now includes. With [keepOne], nothing
     * changes when that would leave no folder at all.
     */
    fun toggle(chosen: Set<String>, folder: String, tree: List<FolderNode>, keepOne: Boolean = true): Set<String> {
        val next = when (check(chosen, folder)) {
            Check.On -> chosen - folder
            Check.Inherited -> {
                val byPath = tree.associateBy { it.path }
                val ancestor = chosen.first { folder != it && isUnder(folder, it) }
                val result = HashSet(chosen - ancestor)
                var step = folder
                while (true) {
                    val parent = byPath[step]?.parent?.takeIf { isUnder(it, ancestor) } ?: break
                    // Its own songs can't be kept without its subfolders: choosing it takes them all.
                    if (byPath[parent]?.hasOwnSongs == true) return chosen
                    tree.filter { it.parent == parent && it.path != step }.mapTo(result) { it.path }
                    step = parent
                }
                result
            }
            Check.Partial, Check.Off -> chosen.filterNotTo(HashSet()) { isUnder(it, folder) } + folder
        }
        return if (keepOne) next.ifEmpty { chosen } else next
    }

    /** Whether tapping [folder] would change anything (see [toggle]). */
    fun canToggle(chosen: Set<String>, folder: String, tree: List<FolderNode>, keepOne: Boolean = true): Boolean =
        toggle(chosen, folder, tree, keepOne) != chosen
}
