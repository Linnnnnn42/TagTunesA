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
            result += FolderNode(path, names.joinToString("/"), depth, counts.getValue(path), parent, kids.isNotEmpty())
            kids.forEach { add(it, depth + 1, path) }
        }
        volumes.sortedWith(compareBy<String> { !isInternal(it) }.thenBy { it }).forEach { add(it, 0, null) }
        return result
    }

    /**
     * The folders chosen by default: the shared `Music` folder of every volume that has one, which
     * is what the library showed before folders could be chosen.
     */
    fun defaults(tree: List<FolderNode>): Set<String> =
        tree.filter { it.depth == 1 && it.path.substringAfterLast('/').equals("Music", ignoreCase = true) }
            .mapTo(HashSet()) { it.path }

    /** How a folder's checkbox shows [chosen]. */
    enum class Check { On, Inherited, Partial, Off }

    fun check(chosen: Set<String>, folder: String): Check = when {
        folder in chosen -> Check.On
        chosen.any { folder != it && isUnder(folder, it) } -> Check.Inherited
        chosen.any { isUnder(it, folder) } -> Check.Partial
        else -> Check.Off
    }

    /**
     * [chosen] after tapping [folder]: a chosen folder is dropped, unless it is the only one left;
     * any other is chosen, taking the place of the folders below it, which it now includes. A
     * folder included through a chosen parent can't be toggled on its own.
     */
    fun toggle(chosen: Set<String>, folder: String): Set<String> = when (check(chosen, folder)) {
        Check.On -> if (chosen.size > 1) chosen - folder else chosen
        Check.Inherited -> chosen
        Check.Partial, Check.Off -> chosen.filterNotTo(HashSet()) { isUnder(it, folder) } + folder
    }

    /** Whether tapping [folder] would change anything (see [toggle]). */
    fun canToggle(chosen: Set<String>, folder: String): Boolean = toggle(chosen, folder) != chosen
}
