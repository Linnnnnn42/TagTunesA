package io.github.linnnnnn42.tagtunesa.domain

/** A song as the folder picker sees it: where its file lies. */
data class SongLocation(val id: Long, val path: String)

/** How many of a folder's songs (subfolders included) carry a tag, directly or through a sub-tag. */
data class FolderTagCount(val tagged: Int, val total: Int)

/**
 * What adding or removing a tag for the songs of some folders would do.
 *
 * @property toAdd songs in the folders that don't carry the tag directly yet.
 * @property toRemove songs in the folders that carry the tag directly.
 * @property inheritedOnly songs in the folders that carry the tag only through a sub-tag:
 *   removing leaves them as they are.
 * @property keptThroughSubTag songs of [toRemove] that also carry the tag through a sub-tag: they
 *   lose the direct link but still carry the tag.
 */
data class FolderTagPlan(
    val songCount: Int,
    val toAdd: Set<Long>,
    val toRemove: Set<Long>,
    val inheritedOnly: Set<Long>,
    val keptThroughSubTag: Set<Long>,
)

/** The folders the picker offers, and how many of each one's songs carry the tag. */
data class FolderPicker(val tree: List<FolderNode>, val counts: Map<String, FolderTagCount>)

/**
 * Adding or removing one tag for every song in chosen folders (see the tag panel). Only the songs
 * passed in take part: the library's, so folders outside the library scope never show up.
 */
object FolderTagging {
    /** The folders holding [songs], with how many of their songs are among [carrying]. */
    fun picker(songs: List<SongLocation>, carrying: Set<Long>): FolderPicker {
        val tree = LibraryFolders.tree(songs.map { it.path })
        return FolderPicker(tree, counts(tree, songs, carrying))
    }

    /** The songs in [folders] or any folder below them. */
    fun songsIn(folders: Set<String>, songs: List<SongLocation>): Set<Long> =
        if (folders.isEmpty()) {
            emptySet()
        } else {
            songs.filter { LibraryFolders.contains(folders, it.path) }.mapTo(HashSet()) { it.id }
        }

    /**
     * folder path -> how many of its songs carry the tag, for every row of [tree]. [carrying] are
     * the songs that carry the tag, directly or through a sub-tag.
     */
    fun counts(tree: List<FolderNode>, songs: List<SongLocation>, carrying: Set<Long>): Map<String, FolderTagCount> {
        val total = HashMap<String, Int>()
        val tagged = HashMap<String, Int>()
        val rows = tree.mapTo(HashSet()) { it.path }
        for (song in songs) {
            val volume = LibraryFolders.volumeOf(song.path) ?: continue
            val has = song.id in carrying
            // Every folder above the file, up to its volume, holds the song.
            var folder = song.path.substringBeforeLast('/')
            while (true) {
                if (folder in rows) {
                    total[folder] = (total[folder] ?: 0) + 1
                    if (has) tagged[folder] = (tagged[folder] ?: 0) + 1
                }
                if (folder == volume || folder.length <= volume.length) break
                folder = folder.substringBeforeLast('/')
            }
        }
        return tree.associate { it.path to FolderTagCount(tagged[it.path] ?: 0, total[it.path] ?: 0) }
    }

    /**
     * What adding or removing the tag would do for the songs of [folders]. [direct] are the songs
     * carrying the tag directly; [viaSubTags] those carrying one of its sub-tags (some may carry
     * it directly too).
     */
    fun plan(folders: Set<String>, songs: List<SongLocation>, direct: Set<Long>, viaSubTags: Set<Long>): FolderTagPlan {
        val inFolders = songsIn(folders, songs)
        return FolderTagPlan(
            songCount = inFolders.size,
            toAdd = inFolders.filterTo(HashSet()) { it !in direct },
            toRemove = inFolders.filterTo(HashSet()) { it in direct },
            inheritedOnly = inFolders.filterTo(HashSet()) { it in viaSubTags && it !in direct },
            keptThroughSubTag = inFolders.filterTo(HashSet()) { it in viaSubTags && it in direct },
        )
    }
}
