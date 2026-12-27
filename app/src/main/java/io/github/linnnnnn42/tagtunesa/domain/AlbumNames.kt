package io.github.linnnnnn42.tagtunesa.domain

/** Which album name a song gets, from its file's tags and from what MediaStore reports. */
object AlbumNames {
    /** Bump when [choose] changes, so the stored albums of unchanged songs get checked again. */
    const val VERSION = 2

    /** `MediaStore.UNKNOWN_STRING`. */
    private const val UNKNOWN = "<unknown>"

    /**
     * The album named by the file's tags ([tagAlbum]) always counts, also when its folder has the
     * same name. MediaStore's only fills in when it isn't a stand-in (see [isStandIn]).
     */
    fun choose(tagAlbum: String?, mediaStoreAlbum: String?, path: String): String? =
        tagAlbum ?: mediaStoreAlbum?.takeUnless { isStandIn(it, path) }

    /**
     * Whether [album] may be no album at all: MediaStore reports the name of the parent folder for
     * a file without an album tag. Only the file's tags can tell it from an album folder's name.
     */
    fun isStandIn(album: String, path: String): Boolean =
        album.isBlank() || album == UNKNOWN || album == folderName(path)

    private fun folderName(path: String): String? =
        path.substringBeforeLast('/', "").substringAfterLast('/').ifEmpty { null }
}
